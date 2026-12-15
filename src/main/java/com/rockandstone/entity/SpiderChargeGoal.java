package com.rockandstone.entity;

import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Charge AI of vanilla spiders and cave spiders.
 * <p>
 * While the current target is farther away than {@link #CHARGE_DISTANCE} blocks the mob ignores its
 * melee goal and sprints toward the target; once the target is close enough the goal releases the
 * MOVE / LOOK flags again so that the vanilla melee goal takes over.
 */
public class SpiderChargeGoal extends Goal
{
    /** Beyond this distance the vanilla melee goal is suppressed. */
    private static final double CHARGE_DISTANCE = 16.0D;
    private static final double CHARGE_DISTANCE_SQR = CHARGE_DISTANCE * CHARGE_DISTANCE;

    /** Path recalculation interval while charging. */
    private static final int PATH_RECALC_TICKS = 10;

    private final Mob mob;
    private final double speedModifier;
    private int recalcTimer;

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
        return target != null && target.isAlive() && this.mob.distanceToSqr(target) > CHARGE_DISTANCE_SQR;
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
        this.charge();
    }

    @Override
    public void tick()
    {
        if (--this.recalcTimer > 0)
        {
            return;
        }
        this.recalcTimer = PATH_RECALC_TICKS;
        this.charge();
    }

    private void charge()
    {
        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }
        this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
        this.mob.getNavigation().moveTo(target, this.speedModifier);
    }
}
