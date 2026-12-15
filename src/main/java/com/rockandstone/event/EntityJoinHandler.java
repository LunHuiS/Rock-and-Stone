package com.rockandstone.event;

import com.rockandstone.entity.SpiderChargeGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Injects the charge AI into every vanilla spider and cave spider that joins a level.
 * <p>
 * The goal is injected through {@link EntityJoinLevelEvent} instead of a Mixin. A marker tag is
 * stored on the entity so that the goal is added exactly once, even after a save / load cycle.
 */
public final class EntityJoinHandler
{
    /** Marker tag: the charge goal has already been injected. */
    public static final String AI_INJECTED_TAG = "rockandstone_charge_ai";

    /** Spider attribute 0.3 × 1.2 ≈ 7 blocks per second (player sprint × 1.25). */
    private static final double CHARGE_SPEED_MODIFIER = 1.2D;

    /** Highest priority, so it wins over the vanilla melee goal while far away. */
    private static final int CHARGE_GOAL_PRIORITY = 0;

    private EntityJoinHandler()
    {
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event)
    {
        if (event.getLevel().isClientSide())
        {
            return;
        }

        Entity entity = event.getEntity();
        if (!(entity instanceof Spider spider))
        {
            return;
        }

        if (spider.getTags().contains(AI_INJECTED_TAG))
        {
            return;
        }

        spider.addTag(AI_INJECTED_TAG);
        spider.goalSelector.addGoal(CHARGE_GOAL_PRIORITY, new SpiderChargeGoal(spider, CHARGE_SPEED_MODIFIER));
    }
}
