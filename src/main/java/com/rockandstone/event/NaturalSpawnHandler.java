package com.rockandstone.event;

import com.rockandstone.swarm.SwarmManager;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Suppresses natural mob spawns around the anchor while a swarm is running.
 */
public final class NaturalSpawnHandler
{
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
        if (manager == null || !manager.isActive())
        {
            return;
        }

        if (manager.isWithinSwarmArea(event.getLevel().getLevel(), event.getX(), event.getY(), event.getZ()))
        {
            event.setResult(Event.Result.DENY);
        }
    }
}
