package com.rockandstone.entity;

import java.util.EnumSet;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Charge AI of vanilla spiders and cave spiders.
 * <p>
 * While the current target is farther away than {@link #CHARGE_DISTANCE} blocks the mob ignores its
 * melee goal and sprints toward the target; once the target is close enough the goal releases the
 * MOVE / LOOK flags again so that the vanilla melee goal takes over.
 * <p>
 * Surface mode: as soon as the mob touches a block surface (wall, ceiling, floor) while it cannot
 * reach the target by normal path finding, it sticks to that surface: gravity is disabled and the mob
 * crawls over the blocks. A ceiling is handled exactly like a floor - the mob hangs below it, climbs
 * up walls, crawls along ceilings and drops back down when it is above the target. The client renders
 * the model flipped while the mob hangs below a ceiling.
 */
public class SpiderChargeGoal extends Goal
{
    /** Beyond this distance the vanilla melee goal is suppressed. */
    private static final double CHARGE_DISTANCE = 16.0D;
    private static final double CHARGE_DISTANCE_SQR = CHARGE_DISTANCE * CHARGE_DISTANCE;

    /** Path recalculation interval while charging and crawling. */
    private static final int PATH_RECALC_TICKS = 10;

    /** Distance at which the mob lets go and the melee goal takes over. */
    private static final double DROP_DISTANCE = 2.5D;
    private static final double DROP_DISTANCE_SQR = DROP_DISTANCE * DROP_DISTANCE;

    /** Vertical speed while climbing a wall. */
    private static final double CLIMB_SPEED = 0.2D;

    /** Small upward speed that keeps the mob glued to a ceiling. */
    private static final double STICK_SPEED = 0.03D;

    /** Downward speed used to crawl down a wall or to drop onto the target. */
    private static final double DESCEND_SPEED = 0.2D;

    /** Surface mode is abandoned after this many ticks, so normal path finding gets a chance again. */
    private static final int MAX_SURFACE_TICKS = 600;

    /** Cooldown after surface mode before it may start again. */
    private static final int SURFACE_COOLDOWN_TICKS = 20;

    /** Ticks without any progress before the mob starts crawling over the blocking terrain. */
    private static final int STUCK_TICKS = 20;

    /** Vertical distance at which the mob starts climbing instead of crawling. */
    private static final double CLIMB_THRESHOLD = 0.8D;

    /** Distance used to probe for touching blocks. */
    private static final double CONTACT_OFFSET = 0.06D;

    /** Distance above the hitbox that is used to detect a ceiling in contact. */
    private static final double CEILING_PROBE_OFFSET = 0.06D;

    private final Mob mob;
    private final double speedModifier;
    private int recalcTimer;
    private boolean surfaceMode;
    private int surfaceTicks;
    private int surfaceCooldown;
    private int surfaceRecalc;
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
        if (distanceSqr <= DROP_DISTANCE_SQR)
        {
            return false;
        }

        if (this.surfaceMode)
        {
            return true;
        }

        if (distanceSqr > CHARGE_DISTANCE_SQR)
        {
            return true;
        }

        // Close range: only take over when the vanilla melee goal cannot reach the player.
        boolean blocked = this.mob.horizontalCollision || this.ceilingTouching();
        return blocked && this.mob.getNavigation().isDone();
    }

    @Override
    public boolean canContinueToUse()
    {
        LivingEntity target = this.mob.getTarget();
        return target != null && target.isAlive() && this.mob.distanceToSqr(target) > DROP_DISTANCE_SQR;
    }

    @Override
    public void start()
    {
        this.recalcTimer = 0;
        this.stuckTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.charge();
    }

    @Override
    public void stop()
    {
        this.endSurfaceMode();
    }

    @Override
    public void tick()
    {
        if (this.surfaceCooldown > 0)
        {
            this.surfaceCooldown--;
        }

        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }

        if (this.surfaceMode)
        {
            this.tickSurfaceMode(target);
            return;
        }

        // No progress over a short time means the mob is stuck (head bump, dead end, overhang).
        double distanceSqr = this.mob.distanceToSqr(target);
        if (distanceSqr < this.lastDistanceSqr - 0.25D)
        {
            this.stuckTicks = 0;
        }
        else
        {
            this.stuckTicks++;
        }
        this.lastDistanceSqr = distanceSqr;

        if (this.shouldEnterSurfaceMode())
        {
            this.beginSurfaceMode();
            this.tickSurfaceMode(target);
            return;
        }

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

    /**
     * @return {@code true} when the mob touches a wall or a ceiling, or when it made no progress
     */
    private boolean shouldEnterSurfaceMode()
    {
        if (this.surfaceCooldown > 0)
        {
            return false;
        }
        return this.ceilingTouching() || this.mob.horizontalCollision || this.stuckTicks >= STUCK_TICKS;
    }

    private void beginSurfaceMode()
    {
        this.surfaceMode = true;
        this.surfaceTicks = 0;
        this.surfaceRecalc = 0;
        this.stuckTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.mob.getNavigation().stop();
    }

    private void endSurfaceMode()
    {
        if (!this.surfaceMode)
        {
            return;
        }
        this.surfaceMode = false;
        this.surfaceTicks = 0;
        this.surfaceCooldown = SURFACE_COOLDOWN_TICKS;
        this.stuckTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.mob.setNoGravity(false);
        Vec3 motion = this.mob.getDeltaMovement();
        this.mob.setDeltaMovement(motion.x, -0.1D, motion.z);
    }

    private void tickSurfaceMode(LivingEntity target)
    {
        this.surfaceTicks++;

        if (this.surfaceTicks > MAX_SURFACE_TICKS)
        {
            this.endSurfaceMode();
            return;
        }

        // Sticky surface: while the mob touches any block it ignores gravity, so it can not slip off
        // a wall or a ceiling on its own.
        boolean attached = this.touchingBlock();
        this.mob.setNoGravity(attached);

        if (attached)
        {
            double dy = target.getY() - this.mob.getY();
            boolean ceiling = this.ceilingTouching();
            double vertical;

            if (dy > CLIMB_THRESHOLD && (this.mob.horizontalCollision || ceiling))
            {
                // Haul itself up the wall (or along the ceiling towards a higher target).
                vertical = CLIMB_SPEED;
            }
            else if (ceiling && this.horizontalDistanceSqr(target) > DROP_DISTANCE_SQR)
            {
                // Crawl along the ceiling, the ceiling is handled as the floor.
                vertical = STICK_SPEED;
            }
            else if (dy < -1.5D)
            {
                vertical = -DESCEND_SPEED;
            }
            else
            {
                vertical = 0.0D;
            }

            Vec3 motion = this.mob.getDeltaMovement();
            this.mob.setDeltaMovement(motion.x, vertical, motion.z);
        }

        if (--this.surfaceRecalc <= 0)
        {
            this.surfaceRecalc = PATH_RECALC_TICKS;
            this.mob.getNavigation().moveTo(target, this.speedModifier);
        }

        this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
        this.mob.getMoveControl().setWantedPosition(target.getX(), this.mob.getY(), target.getZ(), this.speedModifier);
    }

    /**
     * @return {@code true} while any block touches the hitbox (wall, ceiling or floor)
     */
    private boolean touchingBlock()
    {
        AABB box = this.mob.getBoundingBox();
        for (Direction direction : Direction.values())
        {
            AABB probe = box.move(direction.getStepX() * CONTACT_OFFSET,
                    direction.getStepY() * CONTACT_OFFSET,
                    direction.getStepZ() * CONTACT_OFFSET);
            if (this.mob.level().getBlockCollisions(this.mob, probe).iterator().hasNext())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * @return {@code true} when the head touches a block above, which is then treated as the floor
     */
    private boolean ceilingTouching()
    {
        AABB probe = this.mob.getBoundingBox().move(0.0D, CEILING_PROBE_OFFSET, 0.0D);
        return this.mob.level().getBlockCollisions(this.mob, probe).iterator().hasNext();
    }

    private double horizontalDistanceSqr(LivingEntity target)
    {
        double dx = this.mob.getX() - target.getX();
        double dz = this.mob.getZ() - target.getZ();
        return dx * dx + dz * dz;
    }
}
