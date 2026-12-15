package com.rockandstone.entity;

import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.Vec3;

/**
 * Charge and climb AI of vanilla spiders and cave spiders.
 * <p>
 * While the current target is farther away than {@link #CHARGE_DISTANCE} blocks the mob ignores its
 * melee goal and sprints toward the target; once the target is close enough the goal releases the
 * MOVE / LOOK flags again so that the vanilla melee goal takes over.
 * <p>
 * In addition the goal detects "blocked" situations: when the mob presses against a wall (or cannot
 * make any progress for a few ticks) it keeps driving into the obstacle and climbs along the blocks,
 * so a spider that ran into a dead end or an overhang crawls over it instead of standing still.
 */
public class SpiderChargeGoal extends Goal
{
    /** Beyond this distance the vanilla melee goal is suppressed. */
    private static final double CHARGE_DISTANCE = 16.0D;
    private static final double CHARGE_DISTANCE_SQR = CHARGE_DISTANCE * CHARGE_DISTANCE;

    /** Below this distance the climb assist stops, so that the melee goal can land hits. */
    private static final double CLIMB_MIN_DISTANCE_SQR = 6.25D;

    /** Path recalculation interval while charging. */
    private static final int PATH_RECALC_TICKS = 10;

    /** Ticks without any progress before the climb assist kicks in. */
    private static final int STUCK_TICKS = 6;

    /** Climb assist budget, after which normal pathing gets another chance. */
    private static final int CLIMB_MAX_TICKS = 100;

    /** Upward speed of the climb assist, matches the vanilla wall climbing speed. */
    private static final double CLIMB_SPEED = 0.24D;

    private final Mob mob;
    private final double speedModifier;
    private int recalcTimer;
    private int stuckTicks;
    private double lastDistanceSqr = Double.MAX_VALUE;

    /**
     * @param mob           the spider the goal belongs to
     * @param speedModifier speed multiplier applied to the mob movement speed while charging
     *                      (1.2 ≈ 7 blocks per second, player sprint × 1.25)
     */
    public SpiderChargeGoal(Mob mob, double speedModifier)
    {
        this.mob = mob;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse()
    {
        LivingEntity target = this.mob.getTarget();
        if (target == null || !target.isAlive())
        {
            return false;
        }
        double distanceSqr = this.mob.distanceToSqr(target);
        if (distanceSqr <= CLIMB_MIN_DISTANCE_SQR)
        {
            return false;
        }
        // Charge while far away, or keep going while pressed against an obstacle.
        return distanceSqr > CHARGE_DISTANCE_SQR || this.mob.horizontalCollision;
    }

    @Override
    public boolean canContinueToUse()
    {
        return this.canUse();
    }

    @Override
    public void start()
    {
        this.recalcTimer = 0;
        this.stuckTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.move();
    }

    @Override
    public void stop()
    {
        this.stuckTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        if (this.mob instanceof Spider spider)
        {
            spider.setClimbing(false);
        }
    }

    @Override
    public void tick()
    {
        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }

        double distanceSqr = this.mob.distanceToSqr(target);
        if (distanceSqr < this.lastDistanceSqr - 0.5D)
        {
            this.stuckTicks = 0;
        }
        else
        {
            this.stuckTicks++;
        }
        this.lastDistanceSqr = distanceSqr;

        if (--this.recalcTimer <= 0)
        {
            this.recalcTimer = PATH_RECALC_TICKS;
            this.move();
        }

        this.climbIfBlocked(distanceSqr);
    }

    private void move()
    {
        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }
        this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
        this.mob.getNavigation().moveTo(target, this.speedModifier);
    }

    /**
     * Keeps pushing into the obstacle and climbs along it so dead ends and overhangs can be passed.
     */
    private void climbIfBlocked(double distanceSqr)
    {
        if (distanceSqr <= CLIMB_MIN_DISTANCE_SQR)
        {
            return;
        }

        if (this.stuckTicks >= CLIMB_MAX_TICKS)
        {
            // Give the path finder another chance instead of climbing forever.
            this.stuckTicks = 0;
            return;
        }

        if (this.stuckTicks < STUCK_TICKS || !this.mob.horizontalCollision)
        {
            return;
        }

        if (this.mob instanceof Spider spider)
        {
            spider.setClimbing(true);
        }

        Vec3 motion = this.mob.getDeltaMovement();
        this.mob.setDeltaMovement(motion.x, CLIMB_SPEED, motion.z);
    }
}
