package com.rockandstone.event;

import com.rockandstone.entity.GuardSpider;
import com.rockandstone.entity.SpiderChargeGoal;
import com.rockandstone.entity.SpiderFacing;
import com.rockandstone.entity.SpiderIdleGripGoal;
import com.rockandstone.entity.SurfaceProbe;
import com.rockandstone.entity.SwarmSenseGoal;
import com.rockandstone.swarm.SwarmManager;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Global traits of the two vanilla spider types ({@code minecraft:spider} and
 * {@code minecraft:cave_spider}).
 * <ul>
 *     <li>charge AI, injected through {@link EntityJoinLevelEvent} instead of a Mixin</li>
 *     <li>follow range widened to 128 blocks so that a swarm does not lose its target</li>
 *     <li>sensing AI: players within 128 blocks are detected through walls, independent of light
 *     level, daytime and swarm state</li>
 *     <li>fall damage immunity</li>
 *     <li>knockback immunity, so a spider is never knocked off the surface it clings to</li>
 * </ul>
 * <p>
 * The goals are detected by their type instead of a persistent tag: the goal selector is rebuilt
 * from scratch every time an entity is loaded from disk, while an NBT tag would survive and silently
 * skip the injection.
 */
public final class SpiderTraitHandler
{
    /**
     * Multiplier applied to the movement speed attribute of each spider, so a slower spider is slower
     * while charging as well. Vanilla spider 0.3 × 1.25 ≈ 7.5 blocks per second, a little more than a
     * sprint jumping player at about 7.1; the guard spider 0.225 × 1.25 ≈ 5.6 blocks per second.
     */
    private static final double CHARGE_SPEED_MODIFIER = 1.25D;

    /** Highest priority, so it wins over the vanilla melee goal while far away. */
    private static final int CHARGE_GOAL_PRIORITY = 0;

    /** Highest priority, so it overrides the light dependent vanilla target goal. */
    private static final int SENSE_GOAL_PRIORITY = 0;

    /** Vanilla spiders only follow their target for 16 blocks, far too short for a swarm charge. */
    private static final double SWARM_AGGRO_RANGE = 128.0D;

    /** Outside of a swarm the spiders keep a shorter aggro range. */
    private static final double DEFAULT_AGGRO_RANGE = 64.0D;

    /**
     * Applies the aggro range that matches the spider: 128 blocks while it belongs to a swarm,
     * 64 blocks otherwise. The sensing goal reads the same attribute, so both follow together.
     */
    public static void applyAggroRange(Spider spider)
    {
        AttributeInstance followRange = spider.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null)
        {
            followRange.setBaseValue(spider.getTags().contains(SwarmManager.SWARM_TAG)
                    ? SWARM_AGGRO_RANGE
                    : DEFAULT_AGGRO_RANGE);
        }
    }

    /** Armour of a regular spider. Cave spiders stay unarmoured, the guard brings its own value. */
    private static final double SPIDER_ARMOR = 1.0D;

    /** Radius in blocks in which a spider that found prey rallies the spiders around it. */
    private static final double GROUP_AGGRO_RANGE = 16.0D;

    /** Stroll speed of an idle spider, the same value the vanilla goal uses. */
    private static final double STROLL_SPEED = 0.8D;

    /** Priority of the stroll goal, the slot the vanilla spider uses for it as well. */
    private static final int STROLL_GOAL_PRIORITY = 6;

    /** Set while this handler hands out targets, so the resulting events do not rally again. */
    private static boolean rallying;

    /** Fraction of the sideways motion that survives a tick while a spider hangs on a ceiling. */
    private static final double CEILING_HOLD_DAMPING = 0.2D;

    /**
     * Ceiling plane every spider is currently glued to, keyed by the entity. The value remembers the
     * height of the ceiling contact and the last position that was below a ceiling block, so a spider
     * can neither fall off the ceiling nor float away from it: the only way down is a vertical wall.
     */
    private static final Map<Spider, CeilingHold> CEILING_HOLDS = new WeakHashMap<>();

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

        applyAggroRange(spider);

        if (!(spider instanceof CaveSpider) && !(spider instanceof GuardSpider))
        {
            AttributeInstance armor = spider.getAttribute(Attributes.ARMOR);
            if (armor != null)
            {
                armor.setBaseValue(SPIDER_ARMOR);
            }
        }

        if (!hasGoal(spider, SpiderChargeGoal.class))
        {
            spider.goalSelector.addGoal(CHARGE_GOAL_PRIORITY, new SpiderChargeGoal(spider, CHARGE_SPEED_MODIFIER));
        }

        if (!hasGoal(spider, SpiderIdleGripGoal.class))
        {
            spider.goalSelector.addGoal(CHARGE_GOAL_PRIORITY, new SpiderIdleGripGoal(spider));
        }

        if (!hasGoal(spider, SwarmSenseGoal.class))
        {
            spider.targetSelector.addGoal(SENSE_GOAL_PRIORITY, new SwarmSenseGoal(spider));
        }

        // With no target a spider wanders around on its own, the vanilla goal is kept or added when a
        // subclass dropped it. Clinging to a wall or a ceiling freezes the walk, see SpiderIdleGripGoal.
        if (!hasGoal(spider, WaterAvoidingRandomStrollGoal.class))
        {
            spider.goalSelector.addGoal(STROLL_GOAL_PRIORITY, new WaterAvoidingRandomStrollGoal(spider, STROLL_SPEED));
        }

        // A spider must crawl along the blocks and never jump, so its leap goal is dropped. Cave
        // spiders keep it and may still hop at their target.
        if (!(spider instanceof CaveSpider))
        {
            spider.goalSelector.removeAllGoals(goal -> goal instanceof LeapAtTargetGoal);
        }
    }

    /**
     * Group aggro of the pack: as soon as one spider picks a target, every spider within
     * {@value #GROUP_AGGRO_RANGE} blocks that has no target of its own locks onto the same prey.
     * Handing out those targets fires the event again, which the {@link #rallying} flag swallows.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event)
    {
        if (rallying || !(event.getEntity() instanceof Spider spider) || spider.level().isClientSide())
        {
            return;
        }

        LivingEntity target = event.getNewTarget();
        if (target == null || !target.isAlive())
        {
            return;
        }

        List<Spider> pack = spider.level().getEntitiesOfClass(Spider.class,
                spider.getBoundingBox().inflate(GROUP_AGGRO_RANGE),
                other -> other != spider && other.getTarget() == null);
        if (pack.isEmpty())
        {
            return;
        }

        rallying = true;
        try
        {
            for (Spider other : pack)
            {
                // A spider outside of a swarm never picks up prey it cannot see, not even from a rally.
                if (other.getTags().contains(SwarmManager.SWARM_TAG) || other.hasLineOfSight(target))
                {
                    other.setTarget(target);
                }
            }
        }
        finally
        {
            rallying = false;
        }
    }

    /**
     * Body heading of every spider is owned by {@link SpiderFacing}: movement direction while moving,
     * target direction while standing still. Doing it here instead of in a goal keeps the melee goal
     * and the charge goal from fighting over the look flag.
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event)
    {
        if (event.getEntity().level().isClientSide())
        {
            return;
        }
        if (event.getEntity() instanceof Spider spider)
        {
            holdOnSurface(spider);
            SpiderFacing.tick(spider);
        }
    }

    /**
     * A ceiling is the mirror image of a floor for a spider: it walks along the plane and only leaves
     * it at a vertical wall. This runs before the AI, so gravity is already switched off when the mob
     * moves, and the ground path finder cannot drag it off the block it hangs on.
     */
    private static void holdOnSurface(Spider spider)
    {
        if (spider.isRemoved() || spider.isPassenger() || spider.isInWater() || spider.isInLava())
        {
            CEILING_HOLDS.remove(spider);
            return;
        }

        if (spider.onGround())
        {
            if (CEILING_HOLDS.remove(spider) != null && spider.isNoGravity())
            {
                spider.setNoGravity(false);
            }
            return;
        }

        if (SurfaceProbe.touching(spider, Direction.UP, SurfaceProbe.CONTACT_OFFSET))
        {
            CEILING_HOLDS.put(spider, new CeilingHold(spider.getBoundingBox().maxY, spider.getX(), spider.getZ()));
        }
        else if (!CEILING_HOLDS.containsKey(spider))
        {
            // Nothing above and not attached to a ceiling: a normal mob that is falling.
            if (spider.isNoGravity() && SurfaceProbe.anySurface(spider) == null)
            {
                spider.setNoGravity(false);
            }
            return;
        }

        if (SurfaceProbe.touchingWall(spider))
        {
            // A vertical wall is the only way down: the climbing goals take over from here.
            CEILING_HOLDS.remove(spider);
            return;
        }

        spider.setNoGravity(true);
        spider.getNavigation().stop();
        Vec3 motion = spider.getDeltaMovement();
        spider.setDeltaMovement(motion.x * CEILING_HOLD_DAMPING, 0.0D, motion.z * CEILING_HOLD_DAMPING);
    }

    /**
     * Enforces the ceiling plane after all AI and movement of the tick. A spider below a ceiling block
     * keeps the height of that block no matter what pushes it, a spider that reached the end of the
     * ceiling slides down a vertical wall, and a spider at an edge without a wall stays on the plane
     * instead of dropping off.
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.level.isClientSide() || CEILING_HOLDS.isEmpty())
        {
            return;
        }

        Iterator<Map.Entry<Spider, CeilingHold>> iterator = CEILING_HOLDS.entrySet().iterator();
        while (iterator.hasNext())
        {
            Map.Entry<Spider, CeilingHold> entry = iterator.next();
            Spider spider = entry.getKey();
            if (spider.level() != event.level)
            {
                continue;
            }
            if (spider.isRemoved() || !spider.isAlive() || spider.onGround())
            {
                iterator.remove();
                continue;
            }
            if (SurfaceProbe.touchingWall(spider))
            {
                // The ceiling ends at a wall: the climbing goals take the spider down the wall.
                iterator.remove();
                continue;
            }

            CeilingHold hold = entry.getValue();
            if (SurfaceProbe.touching(spider, Direction.UP, SurfaceProbe.CONTACT_OFFSET))
            {
                AABB box = spider.getBoundingBox();
                if (box.maxY < hold.planeY())
                {
                    spider.setPos(spider.getX(), spider.getY() + (hold.planeY() - box.maxY), spider.getZ());
                }
            }
            else
            {
                // No ceiling and no wall: stay on the plane instead of falling into open air.
                spider.setPos(hold.x(), hold.planeY() - spider.getBbHeight(), hold.z());
            }

            spider.setNoGravity(true);
            Vec3 motion = spider.getDeltaMovement();
            if (motion.y < 0.0D)
            {
                spider.setDeltaMovement(motion.x, 0.0D, motion.z);
            }
        }
    }

    /** Ceiling contact height and last position below a ceiling block of one glued spider. */
    private record CeilingHold(double planeY, double x, double z)
    {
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

    /**
     * Spiders cling to the block surface and must not be knocked off by attacks or explosions.
     */
    @SubscribeEvent
    public static void onLivingKnockBack(LivingKnockBackEvent event)
    {
        if (event.getEntity() instanceof Spider)
        {
            event.setCanceled(true);
        }
    }

    /**
     * Fire and lava damage makes an idle spider drop what it is doing and take the nearest escape
     * route. A spider with a target ignores the hazard and keeps charging.
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event)
    {
        if (!(event.getEntity() instanceof Spider spider))
        {
            return;
        }
        if (!event.getSource().is(DamageTypeTags.IS_FIRE))
        {
            return;
        }
        // A spider that is chasing its prey ignores fire and lava: it charges through instead of
        // fleeing, which is what the hazard scan of the charge goal then does.
        if (spider.getTarget() != null)
        {
            return;
        }
        for (WrappedGoal goal : spider.goalSelector.getAvailableGoals())
        {
            if (goal.getGoal() instanceof SpiderChargeGoal chargeGoal)
            {
                chargeGoal.forceEscape();
                return;
            }
        }
    }

    /**
     * Vanilla spiders already reject poison. Denying the Forge event as well keeps that rule absolute
     * for vanilla spiders, cave spiders and every mod subclass, even if another mod tries to allow it.
     */
    @SubscribeEvent
    public static void onMobEffectApplicable(MobEffectEvent.Applicable event)
    {
        if (event.getEntity() instanceof Spider
                && event.getEffectInstance().getEffect() == MobEffects.POISON)
        {
            event.setResult(Event.Result.DENY);
        }
    }

    private static boolean hasGoal(Spider spider, Class<?> goalType)
    {
        for (WrappedGoal goal : spider.goalSelector.getAvailableGoals())
        {
            if (goalType.isInstance(goal.getGoal()))
            {
                return true;
            }
        }
        for (WrappedGoal goal : spider.targetSelector.getAvailableGoals())
        {
            if (goalType.isInstance(goal.getGoal()))
            {
                return true;
            }
        }
        return false;
    }
}
