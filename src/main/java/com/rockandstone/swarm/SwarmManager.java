package com.rockandstone.swarm;

import com.mojang.logging.LogUtils;
import com.rockandstone.event.SpiderTraitHandler;
import com.rockandstone.config.RockAndStoneConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

/**
 * State machine of the swarm event.
 * <p>
 * One instance per running server, dropped as soon as the server stops (a swarm never survives a
 * restart). Only one swarm may exist at a time; the judgement keeps a single globally shared
 * {@code x} value and inherits it to the next anchor when the current anchor becomes invalid.
 */
public final class SwarmManager
{
    /** Tag of every creature that belongs to the swarm. */
    public static final String SWARM_TAG = "rockandstone_swarm";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TICKS_PER_SECOND = 20;
    private static final int ALIVE_CACHE_TICKS = 10;
    private static final long DAY_LENGTH = 24000L;

    /** Weight budget multiplier of a forced start, indexed by the huge level of the command. */
    private static final double[] HUGE_WEIGHT_MULTIPLIER = {1.0D, 1.5D, 2.0D};

    /** Extra same screen capacity per huge level. */
    private static final int HUGE_CAP_PER_LEVEL = 16;

    /** Hard upper bound of the same screen capacity, reached at huge 2. */
    private static final int HUGE_CAP_LIMIT = 96;

    /** The music starts this long before the first wave appears. */
    private static final int MUSIC_LEAD_TICKS = 3 * TICKS_PER_SECOND;

    /** How far a swarm creature looks for a player before it heads for the anchor instead. */
    private static final double HUNT_RANGE = 128.0D;

    /** Ticks between two target assignments, the creatures do not need a new one every tick. */
    private static final int HUNT_INTERVAL_TICKS = 10;

    /** A creature that made no progress for this long is shoved into a dash, five seconds. */
    private static final int STALL_TICKS = 100;

    /** A creature this close to a player is allowed to stand still, it is already fighting. */
    private static final double STALL_SAFE_RANGE = 32.0D;

    /** Squared movement below which a creature counts as not moving. */
    private static final double STALL_EPSILON_SQR = 1.0E-4D;

    /** Speed of the dash that frees a stuck creature. */
    private static final double DASH_SPEED = 0.6D;

    /** Dashes without closing in on the player before a creature is spawned closer instead. */
    private static final int REFRESH_DASH_LIMIT = 3;

    /** Distance gained towards the player that counts as progress and resets the dash counter. */
    private static final double REFRESH_PROGRESS = 1.0D;

    /** A creature closer than this dot product to a player's view direction is seen by that player. */
    private static final double REFRESH_VIEW_DOT = 0.0D;    /** The music keeps playing this long after the final wave announcement has been displayed. */
    private static final int MUSIC_TAIL_TICKS = 20 * TICKS_PER_SECOND;

    @Nullable
    private static SwarmManager instance;

    private final MinecraftServer server;
    private final SwarmSpawner spawner = new SwarmSpawner();
    private final SwarmMusic music = new SwarmMusic();
    private final Map<UUID, Integer> undergroundTicks = new HashMap<>();
    private final Map<UUID, Integer> judgeTicks = new HashMap<>();
    private final RandomSource random = RandomSource.create();

    /** Globally shared judgement counter. */
    private int x;
    @Nullable
    private UUID anchor;
    private boolean active;
    private State state = State.IDLE;
    private int stateTimer;
    private int scanTimer;
    private int currentWave;
    private int totalWaves;
    private int waveAliveAtStart;
    private int finalWaveStartTick;
    @Nullable
    private ResourceKey<Level> levelKey;
    private Vec3 center = Vec3.ZERO;
    private int lastSwarmEndTick = Integer.MIN_VALUE / 4;
    private long lastSwarmDay = Long.MIN_VALUE;
    private int cachedAlive;
    private long aliveCacheUntil;

    /** Tick at which the swarm music starts, {@code -1} when it is not scheduled. */
    private long musicStartTick = -1L;

    /** Tick at which the swarm music is stopped at the latest, {@code -1} when it is not scheduled. */
    private long musicStopAtTick = -1L;

    /** Countdown of the hunting target refresh. */
    private int huntTimer;

    /** Last seen position and stall time of every swarm creature, keyed by entity id. */
    private final Map<UUID, Stall> stalls = new HashMap<>();

    /**
     * Players that were counted in the swarm area when the event started. Only they may inherit the
     * anchor when the anchor player dies.
     */
    private final Set<UUID> participants = new HashSet<>();

    /** Huge level of the running swarm, {@code 0} for a normal one. */
    private int huge;

    private SwarmManager(MinecraftServer server)
    {
        this.server = server;
    }

    // ------------------------------------------------------------------
    // Event wiring
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END)
        {
            return;
        }

        if (!RockAndStoneConfig.ENABLED.get())
        {
            return;
        }
        of(event.getServer()).tick();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event)
    {
        instance = null;
    }

    /**
     * @return the manager of the running server, or {@code null} before the first server tick
     */
    @Nullable
    public static SwarmManager get()
    {
        return instance;
    }

    /**
     * @return the manager of the given server, created on demand
     */
    public static SwarmManager of(MinecraftServer server)
    {
        if (instance == null || instance.server != server)
        {
            instance = new SwarmManager(server);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // Queries used by commands and other handlers
    // ------------------------------------------------------------------

    public boolean isActive()
    {
        return this.active;
    }

    /**
     * Forced start centred on the given player, independent of dimension and underground state.
     *
     * @param huge huge level, {@code 0} for the normal weight budget, {@code 1} or {@code 2} to scale it
     * @return {@code false} when another swarm is already running
     */
    public boolean startForced(ServerPlayer player, int huge)
    {
        if (this.active)
        {
            return false;
        }
        int clamped = Math.max(0, Math.min(huge, HUGE_WEIGHT_MULTIPLIER.length - 1));
        this.startSwarm(player.serverLevel(), player.position(), player.getUUID(), true, clamped);
        return true;
    }

    /**
     * Forced end: kills every swarm creature and stops the event.
     *
     * @return the amount of killed creatures
     */
    public int endForced()
    {
        int killed = killSwarmCreatures(this.server);
        if (this.active)
        {
            this.lastSwarmEndTick = this.server.getTickCount();
            LOGGER.info("Glyphid swarm force ended");
        }
        this.active = false;
        this.state = State.IDLE;
        this.stateTimer = 0;
        this.huge = 0;
        this.music.stop(this.swarmLevel());
        this.musicStartTick = -1L;
        this.musicStopAtTick = -1L;
        this.spawner.clear();
        this.judgeTicks.clear();
        this.stalls.clear();
        this.participants.clear();
        this.x = 0;
        this.cachedAlive = 0;
        return killed;
    }

    public String statusText()
    {
        if (!this.active)
        {
            return "Swarm inactive | x=" + this.x;
        }
        ServerLevel level = this.swarmLevel();
        int alive = level == null ? 0 : this.aliveCount(level);
        String hugeText = this.huge > 0 ? " | huge " + this.huge + " (x" + hugeWeightMultiplier() + ")" : "";
        return "Swarm active | wave " + this.currentWave + "/" + this.totalWaves
                + " | remaining " + alive + " | x=" + this.x + hugeText;
    }

    /**
     * @return the weight budget multiplier of the running swarm, {@code 1} for a normal one
     */
    private double hugeWeightMultiplier()
    {
        return HUGE_WEIGHT_MULTIPLIER[this.huge];
    }

    /**
     * @return the same screen capacity of the running swarm, raised by the huge level and capped so a
     * huge 2 swarm tops out at {@link #HUGE_CAP_LIMIT} creatures
     */
    private int screenCap()
    {
        int configured = RockAndStoneConfig.SAME_SCREEN_CAP.get();
        if (this.huge <= 0)
        {
            return configured;
        }
        return Math.max(configured, Math.min(HUGE_CAP_LIMIT, configured + HUGE_CAP_PER_LEVEL * this.huge));
    }

    /**
     * @return {@code true} when the given position is inside the area in which natural spawns are
     * suppressed while the swarm is running
     */
    public boolean isWithinSwarmArea(Level level, double px, double py, double pz)
    {
        if (!this.active || this.levelKey == null || !level.dimension().equals(this.levelKey))
        {
            return false;
        }
        double max = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get();
        return this.center.distanceToSqr(px, py, pz) <= max * max;
    }

    // ------------------------------------------------------------------
    // Tick flow
    // ------------------------------------------------------------------

    private void tick()
    {
        if (this.active)
        {
            this.tickActive();
        }
        else
        {
            this.tickIdle();
        }
    }

    private void tickIdle()
    {
        this.scanTimer++;
        if (this.scanTimer < scanIntervalTicks())
        {
            return;
        }
        this.scanTimer = 0;
        this.scan();
    }

    private void scan()
    {
        int scanTicks = scanIntervalTicks();
        for (ServerPlayer player : this.server.getPlayerList().getPlayers())
        {
            if (this.isUnderground(player))
            {
                this.undergroundTicks.merge(player.getUUID(), scanTicks, Integer::sum);
            }
        }

        if (!this.canJudgeNow())
        {
            return;
        }

        UUID candidate = this.pickAnchor();
        if (candidate == null)
        {
            return;
        }
        this.anchor = candidate;

        ServerPlayer player = this.server.getPlayerList().getPlayer(candidate);
        if (player == null)
        {
            return;
        }

        if (this.undergroundTicks.getOrDefault(candidate, 0) < minUndergroundTicks())
        {
            return;
        }

        int required = this.x == 0 ? firstJudgeDelayTicks() : judgeIntervalTicks();
        int elapsed = this.judgeTicks.merge(candidate, scanTicks, Integer::sum);
        if (elapsed < required)
        {
            return;
        }
        this.judgeTicks.put(candidate, elapsed - required);

        this.x++;
        double chance = Math.pow(RockAndStoneConfig.BASE.get(), this.x);
        if (chance >= 100.0D || this.random.nextDouble() * 100.0D < chance)
        {
            this.startSwarm(player.serverLevel(), player.position(), player.getUUID(), false, 0);
        }
    }

    /**
     * Keeps every swarm creature running at a player, whether it has aggro or not: the nearest player
     * within {@value #HUNT_RANGE} blocks, else the anchor player. Only when neither can be found does
     * the creature fall back to roaming on its own.
     */
    private void tickHunting(ServerLevel level)
    {
        if (++this.huntTimer < HUNT_INTERVAL_TICKS)
        {
            return;
        }
        this.huntTimer = 0;

        double radius = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get() + 64.0D;
        AABB area = new AABB(this.center, this.center).inflate(radius);
        ServerPlayer anchor = this.anchorPlayer();

        for (Spider spider : level.getEntitiesOfClass(Spider.class, area,
                spider -> spider.isAlive() && spider.getTags().contains(SWARM_TAG)))
        {
            Player nearest = level.getNearestPlayer(spider, HUNT_RANGE);
            if (nearest != null && nearest.isAlive() && !nearest.isSpectator())
            {
                spider.setTarget(nearest);
            }
            else if (anchor != null && anchor.isAlive())
            {
                spider.getNavigation().moveTo(anchor, 1.0D);
            }
            this.checkStall(spider, nearest);
        }

        this.rallyHostiles(level, anchor);
    }

    /**
     * Other hostile creatures around the swarm join the hunt while the event runs: they pick the same
     * players the swarm runs at, so the whole area moves towards the players instead of only the
     * spiders. Bosses keep their own behaviour.
     */
    private void rallyHostiles(ServerLevel level, @Nullable ServerPlayer anchor)
    {
        AABB area = new AABB(this.center, this.center).inflate(HUNT_RANGE);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, this::joinsSwarmHunt))
        {
            Player nearest = level.getNearestPlayer(mob, HUNT_RANGE);
            if (nearest != null && nearest.isAlive() && !nearest.isSpectator())
            {
                mob.setTarget(nearest);
            }
            else if (anchor != null && anchor.isAlive() && anchor.level() == level)
            {
                mob.getNavigation().moveTo(anchor, 1.0D);
            }
        }
    }

    /**
     * @return {@code true} for a non boss hostile creature that is not a swarm spider itself, so a
     * creature that temporarily shares the aggro and approach logic of the swarm
     */
    private boolean joinsSwarmHunt(Mob mob)
    {
        if (!(mob instanceof Enemy) || mob instanceof Spider || !mob.isAlive())
        {
            return false;
        }
        EntityType<?> type = mob.getType();
        return type != EntityType.ENDER_DRAGON && type != EntityType.WITHER && type != EntityType.WARDEN
                && !type.is(Tags.EntityTypes.BOSSES);
    }

    /**
     * The rallied creatures do not fight each other while the swarm runs: a target that is a hostile
     * creature itself is rejected, so the whole area stays focused on the players. Harmless targets
     * and mobs outside of the swarm area keep their normal behaviour.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event)
    {
        SwarmManager manager = get();
        if (manager == null || !manager.active || manager.levelKey == null)
        {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide())
        {
            return;
        }
        if (!(event.getNewTarget() instanceof Enemy) || !manager.joinsSwarmHunt(mob))
        {
            return;
        }
        if (!mob.level().dimension().equals(manager.levelKey)
                || mob.position().distanceToSqr(manager.center) > HUNT_RANGE * HUNT_RANGE)
        {
            return;
        }
        event.setCanceled(true);
    }

    /**
     * A creature that made no progress for five seconds and is not within thirty two blocks of a
     * player is stuck on an edge it cannot path around: it dashes into a random direction and asks for
     * a fresh path at once, so it never stays frozen far away from the fight.
     * <p>
     * A creature that needed {@value #REFRESH_DASH_LIMIT} such dashes without getting any closer to
     * its player is truly cut off. It is removed and reappears near the player five seconds later,
     * unless a player is watching it at that moment.
     */
    private void checkStall(Spider spider, @Nullable Player nearest)
    {
        Vec3 position = spider.position();
        Stall stall = this.stalls.computeIfAbsent(spider.getUUID(), ignored -> new Stall(position));
        if (stall.position.distanceToSqr(position) > STALL_EPSILON_SQR)
        {
            stall.position = position;
            stall.ticks = 0;
            return;
        }

        stall.ticks += HUNT_INTERVAL_TICKS;
        if (stall.ticks < STALL_TICKS)
        {
            return;
        }
        if (nearest != null && nearest.distanceToSqr(spider) <= STALL_SAFE_RANGE * STALL_SAFE_RANGE)
        {
            return;
        }

        stall.ticks = 0;
        stall.position = position;

        double distance = nearest == null ? Double.MAX_VALUE : Math.sqrt(nearest.distanceToSqr(spider));
        if (stall.dashes == 0 || distance < stall.referenceDistance - REFRESH_PROGRESS)
        {
            // Everything that was tried so far brought the creature closer, count from here again.
            stall.dashes = 0;
            stall.referenceDistance = distance;
        }
        stall.dashes++;

        if (stall.dashes >= REFRESH_DASH_LIMIT && nearest != null && !this.isFinalWave()
                && !isSeenByAnyPlayer(spider))
        {
            this.refreshStuckCreature(spider, nearest);
            return;
        }

        double angle = spider.getRandom().nextDouble() * Math.PI * 2.0D;
        spider.setDeltaMovement(Math.cos(angle) * DASH_SPEED, 0.25D, Math.sin(angle) * DASH_SPEED);
        spider.getNavigation().recomputePath();
    }

    /**
     * @return {@code true} from the final wave announcement on; the creatures left at that point are
     * the last ones of the event and are no longer spawned closer to a player
     */
    private boolean isFinalWave()
    {
        return this.currentWave >= this.totalWaves;
    }

    /**
     * Removes a creature that cannot reach its player and hands it to the spawner, which brings the
     * same individual back near the player after a short delay and telegraphs it with particles.
     */
    private void refreshStuckCreature(Spider spider, Player nearest)
    {
        Level level = spider.level();
        if (!(level instanceof ServerLevel))
        {
            return;
        }

        Player target = nearest.isAlive() && !nearest.isSpectator() ? nearest : this.anchorPlayer();
        if (target == null || target.level() != level)
        {
            return;
        }

        CompoundTag data = spider.saveWithoutId(new CompoundTag());
        @SuppressWarnings("unchecked")
        EntityType<? extends Spider> type = (EntityType<? extends Spider>) spider.getType();
        this.spawner.planRefresh((ServerLevel) level, target, type, data, this.random);

        this.stalls.remove(spider.getUUID());
        LOGGER.info("Glyphid stuck for {} dashes removed and refreshed near {}", REFRESH_DASH_LIMIT, target.getName().getString());
        spider.discard();
    }

    /**
     * @return {@code true} when a player can see the creature, either in the front of their view or
     * through the block in between
     */
    private static boolean isSeenByAnyPlayer(Spider spider)
    {
        Vec3 centre = spider.position().add(0.0D, spider.getBbHeight() * 0.5D, 0.0D);
        for (Player player : spider.level().players())
        {
            if (!player.isAlive() || player.isSpectator() || !player.hasLineOfSight(spider))
            {
                continue;
            }
            Vec3 toSpider = centre.subtract(player.getEyePosition());
            if (toSpider.lengthSqr() < 1.0E-4D
                    || toSpider.normalize().dot(player.getViewVector(1.0F)) > REFRESH_VIEW_DOT)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Position, stall counter and dash history of one swarm creature.
     */
    private static final class Stall
    {
        private Vec3 position;
        private int ticks;
        private int dashes;

        /** Distance to the player at the first dash of the current run, {@code +inf} before that. */
        private double referenceDistance = Double.MAX_VALUE;

        private Stall(Vec3 position)
        {
            this.position = position;
        }
    }

    /**
     * Runs the swarm music: starts it shortly before the first wave, repeats it while the swarm is
     * still going and stops it as soon as the last wave is almost dead or the final announcement is
     * over for a while.
     */
    private void tickMusic(ServerLevel level)
    {
        long now = this.server.getTickCount();

        if (this.musicStartTick >= 0L && now >= this.musicStartTick)
        {
            this.musicStartTick = -1L;
            this.music.start(level);
        }

        if (this.musicStopAtTick >= 0L && now >= this.musicStopAtTick)
        {
            this.musicStopAtTick = -1L;
            this.music.stop(level);
        }

        if (this.isFinalWaveWearingDown(level))
        {
            this.music.stop(level);
        }

        this.music.tick(level);
    }

    /**
     * @return {@code true} once the last wave dropped below the clear threshold, which ends the music
     * before the final announcement tail is over
     */
    private boolean isFinalWaveWearingDown(ServerLevel level)
    {
        if (!this.music.isPlaying() || this.state != State.WAITING_CLEAR || this.waveAliveAtStart <= 0)
        {
            return false;
        }
        int threshold = RockAndStoneConfig.WAVE_CLEAR_THRESHOLD_PERCENT.get();
        int alive = this.aliveCount(level);
        return alive > 0 && alive * 100 < this.waveAliveAtStart * threshold;
    }

    private void tickActive()
    {
        ServerLevel level = this.swarmLevel();
        if (level == null)
        {
            this.cancelSwarm();
            return;
        }

        if (!this.refreshAnchor(level))
        {
            return;
        }

        this.tickMusic(level);
        this.tickHunting(level);
        // Also advances the creatures that are waiting to be spawned closer, independent of the wave
        // state the swarm is currently in.
        this.spawner.tick(level);

        switch (this.state)
        {
            case WARNING:
                if (--this.stateTimer <= 0)
                {
                    this.beginWave(1);
                }
                break;
            case GENERATING:
                if (!this.spawner.isGenerating())
                {
                    this.onWaveSpawned(level);
                }
                break;
            case WAVE_INTERVAL:
                this.updateWaveInterval(level);
                if (--this.stateTimer <= 0)
                {
                    this.beginWave(this.currentWave + 1);
                }
                break;
            case WAITING_CLEAR:
                if (this.aliveCount(level) <= 0 || --this.stateTimer <= 0)
                {
                    this.finishSwarm();
                }
                break;
            default:
                break;
        }
    }

    /**
     * Keeps the spawn centre on the anchor and inherits the event when the anchor logs off, changes
     * dimension or dies. A dead anchor in a single player world cancels the swarm; in a multiplayer
     * world the event moves to one of the players that were counted when it started, and ends when
     * nobody is left to take it.
     *
     * @return {@code false} when the event was cancelled
     */
    private boolean refreshAnchor(ServerLevel level)
    {
        ServerPlayer anchorPlayer = this.anchorPlayer();
        if (anchorPlayer != null && anchorPlayer.level() == level && anchorPlayer.isAlive())
        {
            this.center = anchorPlayer.position();
            return true;
        }

        boolean died = anchorPlayer != null && !anchorPlayer.isAlive();
        // A dead anchor only hands the event to the players that were part of the swarm from the start.
        UUID heir = this.findInheritor(level, died ? this.participants : null);
        if (heir == null)
        {
            if (died && this.server.getPlayerList().getPlayerCount() > 1)
            {
                LOGGER.info("The anchor died and no other participant is left, the swarm ends");
                this.finishSwarm();
            }
            else
            {
                LOGGER.info("No valid player within range, the swarm is cancelled");
                this.cancelSwarm();
            }
            return false;
        }

        this.anchor = heir;
        ServerPlayer heirPlayer = this.anchorPlayer();
        if (heirPlayer != null)
        {
            this.center = heirPlayer.position();
        }
        return true;
    }

    /**
     * @param allowed players that may take over the event, {@code null} to accept every player
     * @return the nearest valid player to the swarm centre, or {@code null} when there is none
     */
    @Nullable
    private UUID findInheritor(ServerLevel level, @Nullable Set<UUID> allowed)
    {
        double max = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get();
        double maxSqr = max * max;
        UUID best = null;
        double bestDistance = Double.MAX_VALUE;

        for (ServerPlayer player : level.players())
        {
            if (!player.isAlive() || (allowed != null && !allowed.contains(player.getUUID())))
            {
                continue;
            }
            if (RockAndStoneConfig.EXCLUDE_CREATIVE_AND_SPECTATOR.get() && (player.isCreative() || player.isSpectator()))
            {
                continue;
            }
            double distance = player.position().distanceToSqr(this.center);
            if (distance > maxSqr || distance >= bestDistance)
            {
                continue;
            }
            bestDistance = distance;
            best = player.getUUID();
        }
        return best;
    }

    private void beginWave(int wave)
    {
        ServerLevel level = this.swarmLevel();
        if (level == null)
        {
            this.cancelSwarm();
            return;
        }

        this.currentWave = wave;
        if (wave >= this.totalWaves)
        {
            // The cooldown starts when the "almost done" announcement is played.
            this.lastSwarmEndTick = this.server.getTickCount();
            this.finalWaveStartTick = this.server.getTickCount();
            // No creature is spawned closer once the final wave has been announced.
            this.spawner.cancelRefreshes();
            SwarmBroadcast.send(level, SwarmBroadcast.finalWave());
            this.musicStopAtTick = this.server.getTickCount()
                    + SwarmBroadcast.MESSAGE_TICKS + MUSIC_TAIL_TICKS;
        }

        this.state = State.GENERATING;
        int planned = this.spawner.startWave(level, this.center, this.anchorPlayer(), this.aliveCount(level),
                hugeWeightMultiplier(), screenCap(), this.random);
        LOGGER.info("Swarm wave {}/{} planned {} creatures (huge: {})", wave, this.totalWaves, planned, this.huge);

        if (!this.spawner.isGenerating())
        {
            this.onWaveSpawned(level);
        }
    }

    private void onWaveSpawned(ServerLevel level)
    {
        this.waveAliveAtStart = this.aliveCount(level);
        if (this.currentWave >= this.totalWaves)
        {
            // The event ends at the latest this long after the final wave started, survivors included.
            long elapsed = this.server.getTickCount() - this.finalWaveStartTick;
            this.state = State.WAITING_CLEAR;
            this.stateTimer = (int) Math.max(1L, finalWaveTimeoutTicks() - elapsed);
            return;
        }
        this.state = State.WAVE_INTERVAL;
        this.stateTimer = waveIntervalTicks();
    }

    private void updateWaveInterval(ServerLevel level)
    {
        if (this.waveAliveAtStart <= 0)
        {
            return;
        }
        int alive = this.aliveCount(level);
        int threshold = RockAndStoneConfig.WAVE_CLEAR_THRESHOLD_PERCENT.get();
        if (alive > 0 && alive * 100 < this.waveAliveAtStart * threshold)
        {
            int shortened = Math.max(1, waveIntervalTicks() * RockAndStoneConfig.WAVE_INTERVAL_SHORTEN_PERCENT.get() / 100);
            if (this.stateTimer > shortened)
            {
                this.stateTimer = shortened;
            }
        }
    }

    private void startSwarm(ServerLevel level, Vec3 center, UUID anchorId, boolean forced, int huge)
    {
        int warningTicks = forced ? 0 : this.randomBetween(10, 15) * TICKS_PER_SECOND;

        this.huge = huge;
        this.active = true;
        this.state = State.WARNING;
        this.stateTimer = warningTicks;
        this.currentWave = 0;
        this.totalWaves = this.randomBetween(RockAndStoneConfig.WAVES_MIN.get(), RockAndStoneConfig.WAVES_MAX.get());
        this.waveAliveAtStart = 0;
        this.finalWaveStartTick = 0;
        this.levelKey = level.dimension();
        this.center = center;
        this.anchor = anchorId;
        this.spawner.clear();
        this.lastSwarmDay = this.server.overworld().getDayTime() / DAY_LENGTH;
        this.aliveCacheUntil = 0L;
        this.stalls.clear();

        // Remember who was counted for this swarm, only those players may inherit it later.
        this.participants.clear();
        double participantRange = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get();
        double participantRangeSqr = participantRange * participantRange;
        for (ServerPlayer player : level.players())
        {
            if (!player.isSpectator() && player.position().distanceToSqr(center) <= participantRangeSqr)
            {
                this.participants.add(player.getUUID());
            }
        }

        // The music has to be audible before the first creature shows up, a forced swarm starts at once.
        this.music.stop(null);
        this.musicStartTick = this.server.getTickCount() + Math.max(0, warningTicks - MUSIC_LEAD_TICKS);
        this.musicStopAtTick = -1L;

        SwarmBroadcast.send(level, SwarmBroadcast.randomWarning(this.random));
        level.playSound(null, center.x, center.y, center.z, SoundEvents.RAID_HORN.get(), SoundSource.HOSTILE, 1.0F, 1.0F);

        LOGGER.info("Glyphid swarm started in {} with {} waves (forced: {}, huge: {})",
                level.dimension().location(), this.totalWaves, forced, this.huge);
    }

    private void finishSwarm()
    {
        this.active = false;
        this.state = State.IDLE;
        this.huge = 0;
        this.music.stop(this.swarmLevel());
        this.musicStartTick = -1L;
        this.musicStopAtTick = -1L;
        this.spawner.clear();
        this.judgeTicks.clear();
        this.stalls.clear();
        this.participants.clear();
        this.x = 0;
        this.releaseSurvivors();
        LOGGER.info("Glyphid swarm finished");
    }

    /**
     * Survivors of a finished event become ordinary spiders again: they lose the swarm tag and their
     * aggro range drops back to the normal one.
     */
    private void releaseSurvivors()
    {
        ServerLevel level = this.swarmLevel();
        if (level == null)
        {
            return;
        }
        double radius = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get() + 64.0D;
        AABB area = new AABB(this.center, this.center).inflate(radius);
        for (Spider spider : level.getEntitiesOfClass(Spider.class, area,
                spider -> spider.getTags().contains(SWARM_TAG)))
        {
            spider.removeTag(SWARM_TAG);
            SpiderTraitHandler.applyAggroRange(spider);
        }
    }

    /**
     * Cancels the event and removes the creatures that were already spawned, so that no persistent
     * leftovers stay in the world.
     */
    private void cancelSwarm()
    {
        int cleaned = killSwarmCreatures(this.server);
        this.active = false;
        this.state = State.IDLE;
        this.huge = 0;
        this.music.stop(this.swarmLevel());
        this.musicStartTick = -1L;
        this.musicStopAtTick = -1L;
        this.spawner.clear();
        this.judgeTicks.clear();
        this.stalls.clear();
        this.participants.clear();
        this.x = 0;
        this.lastSwarmEndTick = this.server.getTickCount();
        LOGGER.info("Glyphid swarm cancelled, {} creatures removed", cleaned);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    @Nullable
    private ServerLevel swarmLevel()
    {
        return this.levelKey == null ? null : this.server.getLevel(this.levelKey);
    }

    @Nullable
    private ServerPlayer anchorPlayer()
    {
        return this.anchor == null ? null : this.server.getPlayerList().getPlayer(this.anchor);
    }

    private int aliveCount(ServerLevel level)
    {
        long now = this.server.getTickCount();
        // A creature that is waiting to be spawned closer still belongs to the swarm, so its wave is
        // not over yet either.
        int waiting = this.spawner.pendingRefreshes();
        if (now < this.aliveCacheUntil)
        {
            return this.cachedAlive + waiting;
        }

        double radius = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get() + 64.0D;
        AABB area = new AABB(this.center, this.center).inflate(radius);
        this.cachedAlive = level
                .getEntitiesOfClass(Spider.class, area, spider -> spider.isAlive() && spider.getTags().contains(SWARM_TAG))
                .size();
        this.aliveCacheUntil = now + ALIVE_CACHE_TICKS;
        return this.cachedAlive + waiting;
    }

    private static int killSwarmCreatures(MinecraftServer server)
    {
        List<Spider> targets = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels())
        {
            for (Entity entity : level.getAllEntities())
            {
                if (entity instanceof Spider spider && spider.getTags().contains(SWARM_TAG))
                {
                    targets.add(spider);
                }
            }
        }
        for (Spider spider : targets)
        {
            spider.kill();
        }
        return targets.size();
    }

    private boolean canJudgeNow()
    {
        if (RockAndStoneConfig.ONE_SWARM_PER_GAME_DAY.get())
        {
            long day = this.server.overworld().getDayTime() / DAY_LENGTH;
            if (day == this.lastSwarmDay)
            {
                return false;
            }
        }
        return this.server.getTickCount() - this.lastSwarmEndTick >= cooldownTicks();
    }

    /**
     * @return the anchor that should keep the shared {@code x}, or the best new candidate
     */
    @Nullable
    private UUID pickAnchor()
    {
        if (this.anchor != null)
        {
            ServerPlayer current = this.anchorPlayer();
            if (current != null && this.isUnderground(current)
                    && this.undergroundTicks.getOrDefault(this.anchor, 0) >= minUndergroundTicks())
            {
                return this.anchor;
            }
        }

        UUID best = null;
        int bestTicks = -1;
        for (ServerPlayer player : this.server.getPlayerList().getPlayers())
        {
            if (!this.isUnderground(player))
            {
                continue;
            }
            int ticks = this.undergroundTicks.getOrDefault(player.getUUID(), 0);
            if (ticks < minUndergroundTicks() || ticks <= bestTicks)
            {
                continue;
            }
            bestTicks = ticks;
            best = player.getUUID();
        }
        return best;
    }

    private boolean isUnderground(ServerPlayer player)
    {
        if (RockAndStoneConfig.ONLY_OVERWORLD.get() && player.level().dimension() != Level.OVERWORLD)
        {
            return false;
        }
        if (player.getY() >= RockAndStoneConfig.MAX_Y.get())
        {
            return false;
        }
        if (RockAndStoneConfig.EXCLUDE_CREATIVE_AND_SPECTATOR.get() && (player.isCreative() || player.isSpectator()))
        {
            return false;
        }
        return !RockAndStoneConfig.REQUIRE_ROOF.get() || this.hasRoof(player);
    }

    private boolean hasRoof(ServerPlayer player)
    {
        ServerLevel level = player.serverLevel();
        int top = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos pos = player.blockPosition().mutable();

        for (int y = pos.getY() + 1; y < top; y++)
        {
            pos.setY(y);
            if (!level.getBlockState(pos).isAir())
            {
                return true;
            }
        }
        return false;
    }

    private int randomBetween(int min, int max)
    {
        return min >= max ? min : min + this.random.nextInt(max - min + 1);
    }

    private static int scanIntervalTicks()
    {
        return RockAndStoneConfig.SCAN_INTERVAL_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int minUndergroundTicks()
    {
        return RockAndStoneConfig.MIN_UNDERGROUND_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int firstJudgeDelayTicks()
    {
        return RockAndStoneConfig.FIRST_JUDGE_DELAY_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int judgeIntervalTicks()
    {
        return RockAndStoneConfig.JUDGE_INTERVAL_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int cooldownTicks()
    {
        return RockAndStoneConfig.COOLDOWN_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int waveIntervalTicks()
    {
        return RockAndStoneConfig.WAVE_INTERVAL_SECONDS.get() * TICKS_PER_SECOND;
    }

    private static int finalWaveTimeoutTicks()
    {
        return RockAndStoneConfig.FINAL_WAVE_TIMEOUT_SECONDS.get() * TICKS_PER_SECOND;
    }

    private enum State
    {
        IDLE,
        WARNING,
        GENERATING,
        WAVE_INTERVAL,
        WAITING_CLEAR
    }
}
