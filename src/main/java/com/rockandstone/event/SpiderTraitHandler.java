package com.rockandstone.event;

import com.rockandstone.entity.SpiderChargeGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Spider;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Global traits of the two vanilla spider types ({@code minecraft:spider} and
 * {@code minecraft:cave_spider}).
 * <ul>
 *     <li>charge AI, injected through {@link EntityJoinLevelEvent} instead of a Mixin</li>
 *     <li>follow range widened to 120 blocks so that a swarm does not lose its target</li>
 *     <li>fall damage immunity</li>
 * </ul>
 */
public final class SpiderTraitHandler
{
    /** Marker tag: the charge goal has already been injected. */
    public static final String AI_INJECTED_TAG = "rockandstone_charge_ai";

    /** Spider attribute 0.3 × 1.2 ≈ 7 blocks per second (player sprint × 1.25). */
    private static final double CHARGE_SPEED_MODIFIER = 1.2D;

    /** Highest priority, so it wins over the vanilla melee goal while far away. */
    private static final int CHARGE_GOAL_PRIORITY = 0;

    /** Vanilla spiders only follow their target for 16 blocks, far too short for a swarm charge. */
    private static final double AGGRO_RANGE = 120.0D;

    private SpiderTraitHandler()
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

        AttributeInstance followRange = spider.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null)
        {
            followRange.setBaseValue(AGGRO_RANGE);
        }

        if (spider.getTags().contains(AI_INJECTED_TAG))
        {
            return;
        }

        spider.addTag(AI_INJECTED_TAG);
        spider.goalSelector.addGoal(CHARGE_GOAL_PRIORITY, new SpiderChargeGoal(spider, CHARGE_SPEED_MODIFIER));
    }

    /**
     * Swarm creatures very often spawn on cave ceilings, so vanilla spiders must not take fall damage.
     */
    @SubscribeEvent
    public static void onLivingFall(LivingFallEvent event)
    {
        if (event.getEntity() instanceof Spider)
        {
            event.setCanceled(true);
        }
    }
}
