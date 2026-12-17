package com.rockandstone.swarm;

import com.rockandstone.config.RockAndStoneConfig;
import com.rockandstone.event.EliteSpiderTrait;
import com.rockandstone.registry.ModEntities;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Patch based spawn logic of one wave.
 * <p>
 * A wave is not spawned in one go: several patches are selected around the anchor, every patch gets a
 * weight share of the wave budget and the individual creatures are spread over the configured spawn
 * window. Every creature is telegraphed by dust particles a couple of seconds before it appears.
 */
public final class SwarmSpawner
{
    private static final Vector3f PARTICLE_BLACK = new Vector3f(0.02F, 0.02F, 0.02F);
    private static final Vector3f PARTICLE_GRAY = new Vector3f(0.35F, 0.35F, 0.35F);
    private static final float PARTICLE_SCALE = 1.3F;
    private static final int PARTICLE_COUNT = 30;

    /** Particle modes: black only, gray only, black and gray mixed. */
    private static final int MODE_BLACK = 0;
    private static final int MODE_GRAY = 1;
    private static final int MODE_MIXED = 2;

    private static final double EPSILON = 1.0E-6D;

    /** Natural spiders can only be created below this Y coordinate. */
    public static final int NATURAL_SPAWN_Y_LIMIT = 40;

    /** Weight a natural patch is filled up to, a single spider may already exceed it. */
    private static final double NATURAL_PATCH_WEIGHT = 1.0D;

    /** Distance from the anchor where a patch is most likely to be placed. */
    private static final double SPAWN_DISTANCE_PEAK = 40.0D;

    /** Standard deviation of the spawn distance, so most patches land between roughly 16 and 64 blocks. */
    private static final double SPAWN_DISTANCE_SPREAD = 24.0D;

    /** Draws tried for a distance inside the configured ring before falling back to a uniform one. */
    private static final int DISTANCE_SAMPLE_ATTEMPTS = 8;

    /** Delay before a creature that could not reach a player appears again, five seconds. */
    private static final int REFRESH_DELAY_TICKS = 5 * 20;

    /** Ring around the player in which a refreshed creature reappears. */
    private static final double REFRESH_MIN_DISTANCE = 4.0D;
    private static final double REFRESH_MAX_DISTANCE = 32.0D;

    /** Distance the refresh ring is centred on, most creatures appear at a medium range. */
    private static final double REFRESH_DISTANCE_PEAK = 18.0D;

    /** Standard deviation of the refresh distance inside the ring. */
    private static final double REFRESH_DISTANCE_SPREAD = 8.0D;

    /** Height searched above and below the player for a block the creature can hold on to. */
    private static final int REFRESH_Y_SEARCH = 8;

    /** Draws tried to find a legal spot inside the refresh ring. */
    private static final int REFRESH_POSITION_ATTEMPTS = 24;

    /** A refresh that cannot be placed this long after it was due is dropped. */
    private static final int REFRESH_TIMEOUT_TICKS = 10 * 20;

    private final List<PlannedSpawn> planned = new ArrayList<>();

    private final List<Refresh> refreshes = new ArrayList<>();

    /**
     * @return {@code true} while creatures of the current wave are still waiting for their spawn tick
     */
    public boolean isGenerating()
    {
        return !this.planned.isEmpty();
    }

    /**
     * @return amount of creatures that are waiting to be spawned closer to a player
     */
    public int pendingRefreshes()
    {
        return this.refreshes.size();
    }

    /**
     * Drops the creatures that were waiting to be spawned closer to a player, used when the final
     * wave has been announced and the compensation is over.
     */
    public void cancelRefreshes()
    {
        this.refreshes.clear();
    }

    /**
     * Drops all pending spawns.
     */
    public void clear()
    {
        this.planned.clear();
        this.refreshes.clear();
    }

    /**
     * Schedules a creature that is cut off from the player to appear near it again, five seconds
     * later and telegraphed by particles. The saved data keeps the individual itself, with its health,
     * effects and tags.
     *
     * @param player the player the creature could not reach
     * @param data   saved data of that individual
     */
    public void planRefresh(ServerLevel level, Player player, EntityType<? extends Spider> type,
                            CompoundTag data, RandomSource random)
    {
        this.refreshes.add(new Refresh(level.getGameTime() + REFRESH_DELAY_TICKS, player.getUUID(),
                player.position(), type, data, random.nextInt(3)));
    }

    /**
     * Plans one wave.
     *
     * @param weightMultiplier multiplier applied to the weight budget of the wave, {@code 1} for normal
     * @param screenCap        maximum amount of living swarm creatures, {@code <= aliveSwarm} plans nothing
     * @return the amount of creatures that were scheduled (0 when the budget or the space is exhausted)
     */
    public int startWave(ServerLevel level, Vec3 center, ServerPlayer anchor, int aliveSwarm,
                         double weightMultiplier, int screenCap, RandomSource random)
    {
        double weightMin = RockAndStoneConfig.WEIGHT_BUDGET_MIN.get();
        double weightMax = RockAndStoneConfig.WEIGHT_BUDGET_MAX.get();
        double budget = weightMin + random.nextDouble() * Math.max(0.0D, weightMax - weightMin);

        int nearbyPlayers = countPlayers(level, center);
        double bonus = Math.min(
                1.0D + RockAndStoneConfig.PLAYER_BONUS_PER_EXTRA.get() * (nearbyPlayers - 1),
                RockAndStoneConfig.PLAYER_BONUS_CAP.get());
        double totalWeight = budget * bonus * Math.max(0.0D, weightMultiplier);

        int capLeft = screenCap - aliveSwarm;
        if (capLeft <= 0)
        {
            return 0;
        }

        int patchesMin = RockAndStoneConfig.PATCHES_MIN.get();
        int patchesMax = Math.max(patchesMin, RockAndStoneConfig.PATCHES_MAX.get());
        int requestedPatches = patchesMin + random.nextInt(patchesMax - patchesMin + 1);
        int affordablePatches = (int) Math.floor(totalWeight / RockAndStoneConfig.MIN_WEIGHT_PER_PATCH.get());
        int patchCount = Math.min(requestedPatches, Math.min(affordablePatches, capLeft));
        if (patchCount <= 0)
        {
            return 0;
        }

        List<Vec3> patchCenters = pickPatchCenters(level, center, anchor, patchCount, random);
        if (patchCenters.isEmpty())
        {
            return 0;
        }

        List<CreatureWeight> weights = List.of(
                new CreatureWeight(EntityType.SPIDER, RockAndStoneConfig.SPIDER_WEIGHT.get()),
                new CreatureWeight(EntityType.CAVE_SPIDER, RockAndStoneConfig.CAVE_SPIDER_WEIGHT.get()),
                new CreatureWeight(ModEntities.GUARD_SPIDER.get(), RockAndStoneConfig.GUARD_SPIDER_WEIGHT.get()),
                new CreatureWeight(ModEntities.BLADE_SPIDER.get(), RockAndStoneConfig.BLADE_SPIDER_WEIGHT.get()));
        double cheapest = weights.stream().mapToDouble(CreatureWeight::weight).min().orElse(1.0D);
        long spawnWindowTicks = RockAndStoneConfig.SPAWN_WINDOW_SECONDS.get() * 20L;
        long now = level.getGameTime();

        double remaining = totalWeight;
        int plannedCount = 0;

        for (int index = 0; index < patchCenters.size(); index++)
        {
            if (remaining < cheapest - EPSILON || plannedCount >= capLeft)
            {
                break;
            }

            double share = index == patchCenters.size() - 1
                    ? remaining
                    : Math.min(remaining, Math.max(RockAndStoneConfig.MIN_WEIGHT_PER_PATCH.get(), totalWeight / patchCenters.size()));
            if (share < cheapest - EPSILON)
            {
                continue;
            }

            double spent = 0.0D;
            while (spent < share - EPSILON && plannedCount < capLeft && remaining > EPSILON)
            {
                CreatureWeight pick = weights.get(random.nextInt(weights.size()));
                if (pick.weight() > share - spent + EPSILON)
                {
                    // The roll does not fit into the rest of this patch, spend it on the cheapest unit.
                    pick = cheapest(weights);
                    if (pick.weight() > share - spent + EPSILON)
                    {
                        break;
                    }
                }

                boolean ceiling = random.nextBoolean();
                Vec3 position = findSpawnPosition(level, patchCenters.get(index), pick.type(), ceiling, random);
                if (position == null)
                {
                    // No support of the requested kind here, try the other one before giving up.
                    position = findSpawnPosition(level, patchCenters.get(index), pick.type(), !ceiling, random);
                }
                spent += pick.weight();
                remaining -= pick.weight();

                if (position == null)
                {
                    // No legal position: the weight of this creature is discarded.
                    continue;
                }

                long spawnTick = now + random.nextInt((int) Math.max(1L, spawnWindowTicks));
                int particleMode = random.nextInt(3);
                this.planned.add(new PlannedSpawn(spawnTick, position, pick.type(), particleMode));
                plannedCount++;
            }
        }

        return plannedCount;
    }

    /**
     * Plans one natural mixed patch around a spider that passed the vanilla spawn checks.
     * <p>
     * The patch is built around a single rolled spider. A spider worth one weight or more is the whole
     * patch; a cheaper one is topped up with further cheap spiders until the patch reaches one weight.
     * So the total is at least one and may exceed it. Ceiling positions have weight two and floor
     * positions weight one; an unavailable preferred surface falls back to the other one.
     *
     * @return the amount of creatures scheduled, or zero when no creature could be placed
     */
    public int startNaturalPatch(ServerLevel level, Vec3 center, RandomSource random)
    {
        List<CreatureWeight> weights = List.of(
                new CreatureWeight(EntityType.SPIDER, RockAndStoneConfig.SPIDER_WEIGHT.get()),
                new CreatureWeight(EntityType.CAVE_SPIDER, RockAndStoneConfig.CAVE_SPIDER_WEIGHT.get()),
                new CreatureWeight(ModEntities.GUARD_SPIDER.get(), RockAndStoneConfig.GUARD_SPIDER_WEIGHT.get()),
                new CreatureWeight(ModEntities.BLADE_SPIDER.get(), RockAndStoneConfig.BLADE_SPIDER_WEIGHT.get()));

        List<CreatureWeight> picks = new ArrayList<>();
        CreatureWeight first = weights.get(random.nextInt(weights.size()));
        picks.add(first);
        double remaining = NATURAL_PATCH_WEIGHT - first.weight();
        while (remaining > EPSILON)
        {
            CreatureWeight filler = subUnit(weights, random);
            if (filler == null)
            {
                break;
            }
            picks.add(filler);
            remaining -= filler.weight();
        }

        long spawnWindowTicks = RockAndStoneConfig.SPAWN_WINDOW_SECONDS.get() * 20L;
        long now = level.getGameTime();
        int firstPlanned = this.planned.size();
        int plannedCount = 0;

        for (CreatureWeight pick : picks)
        {
            boolean ceiling = random.nextInt(3) < 2;
            boolean actualCeiling = ceiling;
            Vec3 position = findNaturalSpawnPosition(level, center, pick.type(), ceiling, random);
            if (position == null)
            {
                actualCeiling = !ceiling;
                position = findNaturalSpawnPosition(level, center, pick.type(), actualCeiling, random);
            }
            if (position == null)
            {
                continue;
            }

            long spawnTick = now + random.nextInt((int) Math.max(1L, spawnWindowTicks));
            int particleMode = random.nextInt(3);
            this.planned.add(new PlannedSpawn(spawnTick, position, pick.type(), particleMode,
                    actualCeiling, true));
            plannedCount++;
        }

        if (plannedCount == 0)
        {
            this.planned.subList(firstPlanned, this.planned.size()).clear();
        }
        return plannedCount;
    }

    /**
     * @return a creature worth less than one weight, used to top a small patch up, or {@code null}
     *         when every configured creature is worth one weight or more
     */
    private static CreatureWeight subUnit(List<CreatureWeight> weights, RandomSource random)
    {
        List<CreatureWeight> small = new ArrayList<>();
        for (CreatureWeight weight : weights)
        {
            if (weight.weight() < 1.0D)
            {
                small.add(weight);
            }
        }
        return small.isEmpty() ? null : small.get(random.nextInt(small.size()));
    }

    /**
     * Advances all pending spawns: emits the pre-warning particles and spawns the due creatures.
     */
    public void tick(ServerLevel level)
    {
        this.tickRefreshes(level);

        if (this.planned.isEmpty())
        {
            return;
        }

        long now = level.getGameTime();
        long lead = RockAndStoneConfig.PARTICLE_LEAD_SECONDS.get() * 20L;

        Iterator<PlannedSpawn> iterator = this.planned.iterator();
        while (iterator.hasNext())
        {
            PlannedSpawn spawn = iterator.next();

            if (!spawn.particlesSent && now >= spawn.spawnTick - lead)
            {
                this.emitParticles(level, spawn.position, spawn.particleMode);
                spawn.particlesSent = true;
            }

            if (now >= spawn.spawnTick)
            {
                if (!spawn.natural || spawnNaturalPositionAt(level, BlockPos.containing(spawn.position),
                        spawn.type, spawn.ceiling, level.getRandom()) != null)
                {
                    this.spawnCreature(level, spawn);
                }
                iterator.remove();
            }
        }
    }

    /**
     * Advances the creatures that were removed because they could not reach their player. The spot is
     * picked when the particles start, so it follows a player who moved in the meantime.
     */
    private void tickRefreshes(ServerLevel level)
    {
        if (this.refreshes.isEmpty())
        {
            return;
        }

        long now = level.getGameTime();
        long lead = RockAndStoneConfig.PARTICLE_LEAD_SECONDS.get() * 20L;
        Iterator<Refresh> iterator = this.refreshes.iterator();
        while (iterator.hasNext())
        {
            Refresh refresh = iterator.next();
            if (now > refresh.spawnTick + REFRESH_TIMEOUT_TICKS)
            {
                iterator.remove();
                continue;
            }

            if (refresh.position == null)
            {
                if (now < refresh.spawnTick - lead)
                {
                    continue;
                }
                Player player = level.getPlayerByUUID(refresh.player);
                if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level)
                {
                    // The player left or died, any other player in the area is fine as well.
                    player = level.getNearestPlayer(refresh.origin.x, refresh.origin.y, refresh.origin.z, 128.0D, false);
                }
                if (player == null)
                {
                    continue;
                }
                refresh.position = this.findRefreshPosition(level, player.position(), refresh.type, level.getRandom());
                if (refresh.position == null)
                {
                    continue;
                }
                this.emitParticles(level, refresh.position, refresh.particleMode);
            }

            if (now >= refresh.spawnTick)
            {
                this.spawnRefresh(level, refresh);
                iterator.remove();
            }
        }
    }

    /**
     * @return a legal spot four to thirty two blocks around the player, or {@code null} when none was
     * found
     */
    @Nullable
    private Vec3 findRefreshPosition(ServerLevel level, Vec3 center, EntityType<? extends Spider> type,
                                     RandomSource random)
    {
        for (int attempt = 0; attempt < REFRESH_POSITION_ATTEMPTS; attempt++)
        {
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double distance = sampleDistance(random, REFRESH_MIN_DISTANCE, REFRESH_MAX_DISTANCE,
                    REFRESH_DISTANCE_PEAK, REFRESH_DISTANCE_SPREAD);
            double x = center.x + Math.cos(angle) * distance;
            double z = center.z + Math.sin(angle) * distance;
            int baseY = Mth.floor(center.y);
            for (int offset = 0; offset <= REFRESH_Y_SEARCH * 2; offset++)
            {
                int y = baseY + (offset % 2 == 0 ? offset / 2 : -(offset + 1) / 2);
                BlockPos pos = BlockPos.containing(x, y, z);
                Vec3 position = spawnPositionAt(level, pos, type, false);
                if (position == null)
                {
                    position = spawnPositionAt(level, pos, type, true);
                }
                if (position != null)
                {
                    return position;
                }
            }
        }
        return null;
    }

    private void spawnRefresh(ServerLevel level, Refresh refresh)
    {
        Spider spider = refresh.type.create(level);
        if (spider == null)
        {
            return;
        }

        // The saved data restores the individual: health, effects, name and the swarm tag.
        spider.load(refresh.data);
        spider.moveTo(refresh.position.x, refresh.position.y, refresh.position.z,
                level.getRandom().nextFloat() * 360.0F, 0.0F);
        spider.setDeltaMovement(Vec3.ZERO);
        // A creature that was glued to a surface must fall freely at its new spot.
        spider.setNoGravity(false);
        spider.addTag(SwarmManager.SWARM_TAG);
        level.addFreshEntity(spider);
    }

    private void emitParticles(ServerLevel level, Vec3 position, int particleMode)
    {
        double x = position.x;
        double y = position.y + 0.5D;
        double z = position.z;

        if (particleMode == MODE_BLACK || particleMode == MODE_MIXED)
        {
            level.sendParticles(new DustParticleOptions(PARTICLE_BLACK, PARTICLE_SCALE),
                    x, y, z, PARTICLE_COUNT, 0.45D, 0.5D, 0.45D, 0.0D);
        }
        if (particleMode == MODE_GRAY || particleMode == MODE_MIXED)
        {
            level.sendParticles(new DustParticleOptions(PARTICLE_GRAY, PARTICLE_SCALE),
                    x, y, z, PARTICLE_COUNT, 0.45D, 0.5D, 0.45D, 0.0D);
        }
    }

    private void spawnCreature(ServerLevel level, PlannedSpawn spawn)
    {
        Spider spider = spawn.type.create(level);
        if (spider == null)
        {
            return;
        }

        spider.moveTo(spawn.position.x, spawn.position.y, spawn.position.z,
                level.getRandom().nextFloat() * 360.0F, 0.0F);
        if (!spawn.natural)
        {
            spider.addTag(SwarmManager.SWARM_TAG);
        }
        EliteSpiderTrait.tryMakeElite(spider, level.getRandom());
        level.addFreshEntity(spider);
    }

    /**
     * Selects the scatter centers of the wave. The first center is preferably outside of the anchor
     * view; when no such position can be found the restriction is dropped.
     */
    private List<Vec3> pickPatchCenters(ServerLevel level, Vec3 center, ServerPlayer anchor, int patches, RandomSource random)
    {
        List<Vec3> result = new ArrayList<>();
        double minPatchDistance = RockAndStoneConfig.PATCH_MIN_DISTANCE.get();

        for (int index = 0; index < patches; index++)
        {
            Vec3 chosen = null;
            boolean requireHidden = index == 0 && anchor != null;

            for (int attempt = 0; attempt < 40 && chosen == null; attempt++)
            {
                Vec3 candidate = randomPointAround(level, center, random);
                if (candidate == null || isTooClose(candidate, result, minPatchDistance))
                {
                    continue;
                }
                if (requireHidden && isInView(anchor, candidate))
                {
                    continue;
                }
                chosen = candidate;
            }

            if (chosen == null)
            {
                for (int attempt = 0; attempt < 60 && chosen == null; attempt++)
                {
                    Vec3 candidate = randomPointAround(level, center, random);
                    if (candidate == null || isTooClose(candidate, result, minPatchDistance))
                    {
                        continue;
                    }
                    chosen = candidate;
                }
            }

            if (chosen == null)
            {
                break;
            }
            result.add(chosen);
        }

        return result;
    }

    /**
     * Distance from the anchor of one patch center. The distance follows a normal distribution, so the
     * swarm mostly appears at a medium range instead of being spread evenly over the whole ring.
     * <p>
     * Draws outside of the configured ring are rejected instead of clamped, which would pile the patches
     * up on the borders. When the ring is narrower than the peak the uniform fallback is used.
     */
    private double sampleDistance(RandomSource random, double minDistance, double maxDistance)
    {
        return sampleDistance(random, minDistance, maxDistance, SPAWN_DISTANCE_PEAK, SPAWN_DISTANCE_SPREAD);
    }

    /**
     * Draws a distance from a normal distribution around the given peak. Draws outside of the ring are
     * rejected instead of clamped, so nothing piles up on the borders; the uniform fallback is only
     * used when the ring is narrower than the spread.
     */
    private double sampleDistance(RandomSource random, double minDistance, double maxDistance,
                                  double peak, double spread)
    {
        for (int attempt = 0; attempt < DISTANCE_SAMPLE_ATTEMPTS; attempt++)
        {
            double distance = peak + random.nextGaussian() * spread;
            if (distance >= minDistance && distance <= maxDistance)
            {
                return distance;
            }
        }
        return minDistance + random.nextDouble() * Math.max(0.0D, maxDistance - minDistance);
    }

    /**
     * @return a legal position in the ring around the anchor, or {@code null} when none was found
     */
    private Vec3 randomPointAround(ServerLevel level, Vec3 center, RandomSource random)
    {
        double minDistance = RockAndStoneConfig.MIN_DISTANCE_FROM_PLAYER.get();
        double maxDistance = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get();
        double distance = sampleDistance(random, minDistance, maxDistance);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double x = center.x + Math.cos(angle) * distance;
        double z = center.z + Math.sin(angle) * distance;

        if (!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(Mth.floor(x)), SectionPos.blockToSectionCoord(Mth.floor(z))))
        {
            return null;
        }

        int baseY = Mth.floor(center.y) + random.nextInt(17) - 8;
        for (int offset = 0; offset <= 12; offset++)
        {
            int y = baseY + (offset % 2 == 0 ? offset / 2 : -(offset + 1) / 2);
            BlockPos pos = BlockPos.containing(x, y, z);
            Vec3 point = spawnPositionAt(level, pos, EntityType.CAVE_SPIDER, false);
            if (point == null)
            {
                point = spawnPositionAt(level, pos, EntityType.CAVE_SPIDER, true);
            }
            if (point == null)
            {
                continue;
            }
            return point;
        }

        return null;
    }

    /**
     * @param ceiling {@code true} to hang under a ceiling instead of standing on a floor
     * @return a legal position inside the patch spread, or {@code null} when none was found
     */
    private Vec3 findSpawnPosition(ServerLevel level, Vec3 patchCenter, EntityType<? extends Spider> type,
                                   boolean ceiling, RandomSource random)
    {
        int spread = RockAndStoneConfig.PATCH_SPREAD_BLOCKS.get();
        int radius = spread / 2;

        for (int attempt = 0; attempt < 16; attempt++)
        {
            int x = Mth.floor(patchCenter.x) + random.nextInt(spread + 1) - radius;
            int z = Mth.floor(patchCenter.z) + random.nextInt(spread + 1) - radius;
            int y = Mth.floor(patchCenter.y) + random.nextInt(5) - 2;

            Vec3 position = spawnPositionAt(level, new BlockPos(x, y, z), type, ceiling);
            if (position != null)
            {
                return position;
            }
        }

        return null;
    }

    private Vec3 findNaturalSpawnPosition(ServerLevel level, Vec3 patchCenter,
                                          EntityType<? extends Spider> type, boolean ceiling,
                                          RandomSource random)
    {
        int spread = RockAndStoneConfig.PATCH_SPREAD_BLOCKS.get();
        int radius = spread / 2;

        for (int attempt = 0; attempt < 16; attempt++)
        {
            int x = Mth.floor(patchCenter.x) + random.nextInt(spread + 1) - radius;
            int z = Mth.floor(patchCenter.z) + random.nextInt(spread + 1) - radius;
            int y = Mth.floor(patchCenter.y) + random.nextInt(5) - 2;

            Vec3 position = spawnNaturalPositionAt(level, new BlockPos(x, y, z), type, ceiling, random);
            if (position != null)
            {
                return position;
            }
        }

        return null;
    }

    /**
     * A creature is always attached to a block, either standing on a floor or hanging under a ceiling,
     * so it never appears floating in the middle of a cave. The whole hitbox of the creature has to be
     * free as well: the footprint of a spider needs two blocks of width while a cave spider still fits
     * a single block tunnel.
     *
     * @param ceiling {@code true} to look for a solid ceiling above the position instead of a floor below
     * @return the bottom center of the hitbox, or {@code null} when the position does not fit
     */
    private Vec3 spawnPositionAt(ServerLevel level, BlockPos pos, EntityType<? extends Spider> type, boolean ceiling)
    {
        if (!level.hasChunkAt(pos))
        {
            return null;
        }

        EntityDimensions dimensions = type.getDimensions();
        double y;
        if (ceiling)
        {
            BlockPos above = pos.above();
            if (!level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN))
            {
                return null;
            }
            y = pos.getY() + 1.0D - dimensions.height;
        }
        else
        {
            BlockPos below = pos.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP))
            {
                return null;
            }
            y = pos.getY();
        }

        Vec3 position = new Vec3(pos.getX() + 0.5D, y, pos.getZ() + 0.5D);
        AABB box = dimensions.makeBoundingBox(position);
        return level.noCollision(null, box) ? position : null;
    }

    /**
     * Applies the normal natural-spawn rules in addition to the attachment and collision checks.
     * Floor spawns use the vanilla ground placement rules. Ceiling spawns keep the same darkness,
     * difficulty, world-border and fluid restrictions but use their solid overhead support instead.
     */
    private Vec3 spawnNaturalPositionAt(ServerLevel level, BlockPos pos, EntityType<? extends Spider> type,
                                        boolean ceiling, RandomSource random)
    {
        Vec3 position = spawnPositionAt(level, pos, type, ceiling);
        if (position == null || position.y >= NATURAL_SPAWN_Y_LIMIT)
        {
            return null;
        }

        AABB box = type.getDimensions().makeBoundingBox(position);
        if (ceiling)
        {
            if (level.getDifficulty() == Difficulty.PEACEFUL
                    || !Monster.isDarkEnoughToSpawn(level, pos, random)
                    || !level.getWorldBorder().isWithinBounds(pos)
                    || level.containsAnyLiquid(box))
            {
                return null;
            }
            return position;
        }

        if (!NaturalSpawner.isSpawnPositionOk(SpawnPlacements.Type.ON_GROUND, level, pos, type))
        {
            return null;
        }
        return Monster.checkMonsterSpawnRules(type, level, MobSpawnType.NATURAL, pos, random)
                ? position
                : null;
    }

    private boolean isTooClose(Vec3 candidate, List<Vec3> existing, double minDistance)
    {
        double minSqr = minDistance * minDistance;
        for (Vec3 other : existing)
        {
            if (candidate.distanceToSqr(other) < minSqr)
            {
                return true;
            }
        }
        return false;
    }

    private boolean isInView(ServerPlayer player, Vec3 point)
    {
        Vec3 toPoint = point.subtract(player.getEyePosition());
        if (toPoint.lengthSqr() < 1.0E-4D)
        {
            return true;
        }
        return toPoint.normalize().dot(player.getViewVector(1.0F)) > 0.4D;
    }

    private int countPlayers(ServerLevel level, Vec3 center)
    {
        double max = RockAndStoneConfig.MAX_DISTANCE_FROM_PLAYER.get();
        double maxSqr = max * max;
        int count = 0;
        for (ServerPlayer player : level.players())
        {
            if (player.position().distanceToSqr(center) <= maxSqr)
            {
                count++;
            }
        }
        return Math.max(1, count);
    }

    /** One swarm creature type together with its weight cost. */
    private record CreatureWeight(EntityType<? extends Spider> type, double weight)
    {
    }

    private static CreatureWeight cheapest(List<CreatureWeight> weights)
    {
        CreatureWeight cheapest = weights.get(0);
        for (CreatureWeight weight : weights)
        {
            if (weight.weight() < cheapest.weight())
            {
                cheapest = weight;
            }
        }
        return cheapest;
    }

    /**
     * One creature that was cut off from the fight and is spawned again near a player. The spawn spot
     * stays {@code null} until the particles start, so it follows the player.
     */
    private static final class Refresh
    {
        private final long spawnTick;
        private final UUID player;
        private final Vec3 origin;
        private final EntityType<? extends Spider> type;
        private final CompoundTag data;
        private final int particleMode;
        @Nullable
        private Vec3 position;

        private Refresh(long spawnTick, UUID player, Vec3 origin, EntityType<? extends Spider> type,
                        CompoundTag data, int particleMode)
        {
            this.spawnTick = spawnTick;
            this.player = player;
            this.origin = origin;
            this.type = type;
            this.data = data;
            this.particleMode = particleMode;
        }
    }

    private static final class PlannedSpawn
    {
        private final long spawnTick;
        private final Vec3 position;
        private final EntityType<? extends Spider> type;
        private final int particleMode;
        private final boolean ceiling;
        private final boolean natural;
        private boolean particlesSent;

        private PlannedSpawn(long spawnTick, Vec3 position, EntityType<? extends Spider> type, int particleMode)
        {
            this(spawnTick, position, type, particleMode, false, false);
        }

        private PlannedSpawn(long spawnTick, Vec3 position, EntityType<? extends Spider> type, int particleMode,
                             boolean ceiling, boolean natural)
        {
            this.spawnTick = spawnTick;
            this.position = position;
            this.type = type;
            this.particleMode = particleMode;
            this.ceiling = ceiling;
            this.natural = natural;
        }
    }
}
