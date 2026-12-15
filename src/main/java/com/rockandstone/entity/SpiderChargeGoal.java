package com.rockandstone.entity;

import java.util.EnumSet;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Surface climbing pursuit AI of vanilla spiders and cave spiders.
 * <p>
 * The mob is moved directly instead of trusting the vanilla path finder: every tick the surface it
 * touches (floor, wall or ceiling) is detected through the collision shapes of its hitbox, the
 * movement direction is flattened onto that surface and a small adhesion is applied along the surface
 * normal. A grip lock additionally snaps the mob back onto the surface, so it cannot drift off while
 * climbing, cannot be pushed off by other entities and can hang below ceilings or overhangs.
 * Gravity is only restored when the mob releases the surface on purpose (dropping onto the target) or
 * when no surface is reachable any more.
 */
public class SpiderChargeGoal extends Goal
{
    /** Distance at which the mob lets go and the melee goal takes over. */
    private static final double DROP_DISTANCE_SQR = 2.5D * 2.5D;

    /** Distance used to probe for touching blocks. */
    private static final double CONTACT_OFFSET = 0.08D;

    /** Speed of the adhesion that presses the mob onto the surface. */
    private static final double ADHESION_SPEED = 0.09D;

    /** If the target is this far below, the mob lets go of the surface and falls onto it. */
    private static final double RELEASE_DEPTH = 1.5D;

    /** The mob only drops when the target is at most this far away horizontally. */
    private static final double RELEASE_HORIZONTAL_SQR = 4.0D;

    /** The grip lock pulls the mob back onto its surface inside this range. */
    private static final double SNAP_RANGE = 0.4D;

    /** Step size of the grip lock. */
    private static final double SNAP_STEP = 0.08D;

    /** Hysteresis that keeps the current surface at corners. */
    private static final double SURFACE_HYSTERESIS = 0.25D;

    private static final Direction[] PROBE_ORDER = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private final double speedModifier;
    private Direction grip;

    /**
     * @param mob           the spider the goal belongs to
     * @param speedModifier multiplier applied to the movement speed attribute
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
        return target != null && target.isAlive() && this.mob.distanceToSqr(target) > DROP_DISTANCE_SQR;
    }

    @Override
    public boolean canContinueToUse()
    {
        return this.canUse();
    }

    @Override
    public void start()
    {
        this.grip = null;
        this.mob.getNavigation().stop();
    }

    @Override
    public void stop()
    {
        // Never leave a floating mob behind, unless it is still glued to a surface.
        if (!this.touchingAnyBlock())
        {
            this.mob.setNoGravity(false);
        }
        this.grip = null;
    }

    @Override
    public void tick()
    {
        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }

        this.mob.getNavigation().stop();
        // Keep the vanilla move control quiet: its forward push would drag the mob off the surface.
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);

        this.snapToGrip();

        Vec3 toTarget = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D)
                .subtract(this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D));

        Direction surface = this.findSurface(toTarget);
        if (surface == null)
        {
            // Nothing to hold on to: fall back to gravity.
            this.mob.setNoGravity(false);
            this.grip = null;
            return;
        }
        this.grip = surface;

        Vec3 normal = Vec3.atLowerCornerOf(surface.getNormal());
        double horizontalSqr = toTarget.x * toTarget.x + toTarget.z * toTarget.z;
        if (toTarget.y < -RELEASE_DEPTH && horizontalSqr < RELEASE_HORIZONTAL_SQR)
        {
            // The target is right below: let go and drop onto it.
            this.mob.setNoGravity(false);
            return;
        }

        this.mob.setNoGravity(true);

        // Treat the touched surface as the floor: move along it, never away from it.
        Vec3 tangent = toTarget.subtract(normal.scale(toTarget.dot(normal)));
        if (tangent.lengthSqr() < 1.0E-6D)
        {
            tangent = new Vec3(toTarget.x, 0.0D, toTarget.z);
        }
        if (tangent.lengthSqr() < 1.0E-6D)
        {
            return;
        }

        Vec3 direction = tangent.normalize();
        double speed = this.speedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);

        this.mob.setZza(0.0F);
        this.mob.setXxa(0.0F);
        this.mob.setSpeed(0.0F);
        this.mob.setDeltaMovement(direction.scale(speed).add(normal.scale(ADHESION_SPEED)));

        if (direction.x != 0.0D || direction.z != 0.0D)
        {
            float yaw = (float) (Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F;
            this.mob.setYRot(yaw);
            this.mob.yBodyRot = yaw;
        }
        this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
    }

    /**
     * Grip lock: while the surface the mob clings to is still there, pull it back onto that surface.
     * A mob that was pushed off by another entity or that lost contact at an edge therefore keeps
     * hanging instead of falling.
     */
    private void snapToGrip()
    {
        if (this.grip == null || this.touching(this.grip, CONTACT_OFFSET))
        {
            return;
        }

        for (double offset = CONTACT_OFFSET; offset <= SNAP_RANGE; offset += SNAP_STEP)
        {
            if (this.touching(this.grip, offset))
            {
                this.mob.move(MoverType.SELF, Vec3.atLowerCornerOf(this.grip.getNormal()).scale(SNAP_STEP));
                return;
            }
        }

        // The surface ended here, the mob has to find a new one or fall.
        this.grip = null;
    }

    /**
     * Selects the surface the mob is glued to. The contact that points most toward the target wins,
     * which makes the mob climb a wall as soon as it touches one, while the current surface is kept
     * at corners through a small hysteresis.
     */
    private Direction findSurface(Vec3 toTarget)
    {
        Direction best = null;
        double bestScore = -Double.MAX_VALUE;
        Vec3 normalize = toTarget.lengthSqr() < 1.0E-6D ? Vec3.ZERO : toTarget.normalize();

        for (Direction direction : PROBE_ORDER)
        {
            if (!this.touching(direction, CONTACT_OFFSET))
            {
                continue;
            }
            double score = normalize.dot(Vec3.atLowerCornerOf(direction.getNormal()));
            if (direction == this.grip)
            {
                score += SURFACE_HYSTERESIS;
            }
            if (score > bestScore)
            {
                bestScore = score;
                best = direction;
            }
        }
        return best;
    }

    private boolean touchingAnyBlock()
    {
        for (Direction direction : PROBE_ORDER)
        {
            if (this.touching(direction, CONTACT_OFFSET))
            {
                return true;
            }
        }
        return false;
    }

    private boolean touching(Direction direction, double offset)
    {
        AABB probe = this.mob.getBoundingBox().move(
                direction.getStepX() * offset,
                direction.getStepY() * offset,
                direction.getStepZ() * offset);
        return this.mob.level().getBlockCollisions(this.mob, probe).iterator().hasNext();
    }
}
