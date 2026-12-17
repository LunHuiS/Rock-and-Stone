package com.rockandstone.event;

import com.rockandstone.swarm.SwarmManager;
import com.rockandstone.swarm.SwarmSpawner;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Controls natural spider patches and suppresses natural mob spawns around an active swarm.
 */
public final class NaturalSpawnHandler
{
    private static final Map<ServerLevel, NaturalPatchState> PATCHES = new HashMap<>();

    private NaturalSpawnHandler()
    {
    }

    @SubscribeEvent
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event)
    {
        if (event.getSpawnType() != MobSpawnType.NATURAL)
        {
            return;
        }

        SwarmManager manager = SwarmManager.get();
        if (manager != null && manager.isActive()
                && manager.isWithinSwarmArea(event.getLevel().getLevel(), event.getX(), event.getY(), event.getZ()))
        {
            event.setResult(Event.Result.DENY);
            return;
        }

        if (event.getEntity() instanceof Spider && event.getY() >= SwarmSpawner.NATURAL_SPAWN_Y_LIMIT)
        {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * One vanilla natural spider group either stays an ordinary single spider or is replaced by one
     * telegraphed mixed patch. Single spiders and patches come out two to one: only every third
     * spawned spider triggers a patch, the rest keep their vanilla spawn. The remaining members of a
     * group that turned into a patch are cancelled, so one group never creates several patches.
     */
    @SubscribeEvent
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event)
    {
        if (event.getSpawnType() != MobSpawnType.NATURAL || !(event.getEntity() instanceof Spider spider))
        {
            return;
        }

        if (event.getY() >= SwarmSpawner.NATURAL_SPAWN_Y_LIMIT)
        {
            event.setSpawnCancelled(true);
            return;
        }

        ServerLevel level = event.getLevel().getLevel();
        NaturalPatchState state = PATCHES.computeIfAbsent(level, ignored -> new NaturalPatchState());
        long gameTick = level.getGameTime();
        long chunk = ChunkPos.asLong(spider.blockPosition());

        if (state.groupTick == gameTick && state.groupChunk == chunk)
        {
            // A patch already took this group, every further member of it is cancelled.
            event.setSpawnCancelled(true);
            return;
        }

        if (level.getRandom().nextInt(3) != 0)
        {
            // Two out of three stay a plain single spider, nothing is replaced.
            return;
        }

        event.setSpawnCancelled(true);
        state.groupTick = gameTick;
        state.groupChunk = chunk;
        state.spawner.startNaturalPatch(level, spider.position(), level.getRandom());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level))
        {
            return;
        }

        NaturalPatchState state = PATCHES.get(level);
        if (state != null)
        {
            state.spawner.tick(level);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event)
    {
        if (event.getLevel() instanceof ServerLevel level)
        {
            NaturalPatchState state = PATCHES.remove(level);
            if (state != null)
            {
                state.spawner.clear();
            }
        }
    }

    private static final class NaturalPatchState
    {
        private final SwarmSpawner spawner = new SwarmSpawner();
        private long groupTick = Long.MIN_VALUE;
        private long groupChunk = Long.MIN_VALUE;
    }
}
