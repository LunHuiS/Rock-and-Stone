package com.rockandstone.entity;

import java.util.EnumSet;
import com.rockandstone.network.SurfaceGripPacket;
import com.rockandstone.network.SwarmNetwork;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Surface climbing pursuit AI of vanilla spiders and cave spiders.
 * <p>
 * Instead of trusting the vanilla path finder the mob is moved directly: every tick the surface it
 * touches (floor, wall or ceiling) is detected through the collision shapes of its hitbox, the
 * movement direction is flattened onto that surface and a small adhesion is applied along the surface
 * normal. The belly therefore always stays glued to the blocks - the mob walks up walls and across
 * ceilings just like on a floor and cannot slide off on its own. Gravity is only restored when no
 * surface is touched at all (the mob then falls until it lands again).
 * <p>
 * The target is chased in a straight line over the connected block surface; when the mob is close
 * enough the goal releases the MOVE / LOOK flags so that the vanilla melee goal takes over.
 */
public class SpiderChargeGoal extends Goal
{
    /** Distance at which the mob lets go and the melee goal takes over. */
    private static final double DROP_DISTANCE_SQR = 2.5D * 2.5D;

    /** Distance used to probe for touching blocks. */
    private static final double CONTACT_OFFSET = 0.08D;

    /** Speed of the adhesion that presses the mob onto the surface. */
    private static final double ADHESION_SPEED = 0.09D;

    /** If the target is this far below, the mob lets go of the surface and falls. */
    private static final double RELEASE_DEPTH = 1.5D;

    /** Hysteresis that keeps the current surface at corners. */
    private static final double SURFACE_HYSTERESIS = 0.25D;

    /** The surface state is refreshed for the clients at least this often. */
    private static final int GRIP_REFRESH_TICKS = 40;

    private static final Direction[] PROBE_ORDER = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private final double speedModifier;
    private Vec3 currentNormal;
    private int recalcTimer;
    private int gripTimer;
    private int lastSurfaceId = SurfaceGripPacket.NO_SURFACE;
    private Vec3 lastDirection = Vec3.ZERO;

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
        this.recalcTimer = 0;
        this.gripTimer = 0;
        this.currentNormal = null;
        this.mob.getNavigation().stop();
    }

    @Override
    public void stop()
    {
        // Never leave a floating mob behind, unless it is still glued to a surface.
        if (!this.touchingBlock())
        {
            this.mob.setNoGravity(false);
        }
        this.sendGrip(SurfaceGripPacket.NO_SURFACE, Vec3.ZERO);
        this.lastSurfaceId = SurfaceGripPacket.NO_SURFACE;
        this.lastDirection = Vec3.ZERO;
    }

    /**
     * Keeps the clients informed about the surface the mob clings to, which is needed for the model
     * orientation. Only sent when the state actually changed to keep the traffic small.
     */
    private void sendGrip(int surfaceId, Vec3 direction)
    {
        this.gripTimer++;
        boolean surfaceChanged = surfaceId != this.lastSurfaceId;
        boolean directionChanged = direction.dot(this.lastDirection) < 0.985D;
        if (!surfaceChanged && !directionChanged && this.gripTimer < GRIP_REFRESH_TICKS)
        {
            return;
        }
        this.gripTimer = 0;
        this.lastSurfaceId = surfaceId;
        this.lastDirection = direction;
        SwarmNetwork.sendGrip(this.mob, surfaceId, direction);
    }

    private static int surfaceId(Vec3 normal)
    {
        for (Direction direction : PROBE_ORDER)
        {
            Vec3 candidate = Vec3.atLowerCornerOf(direction.getNormal());
            if (candidate.equals(normal))
            {
                return direction.ordinal();
            }
        }
        return SurfaceGripPacket.NO_SURFACE;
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

        Vec3 toTarget = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D)
                .subtract(this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D));

        // Target clearly below the current surface: let go and fall onto it.
        if (toTarget.y < -RELEASE_DEPTH)
        {
            this.mob.setNoGravity(false);
            return;
        }

        Vec3 normal = this.findSurfaceNormal(toTarget);
        if (normal == null)
        {
            // Nothing to hold on to, fall back to gravity.
            this.mob.setNoGravity(false);
            this.currentNormal = null;
            this.sendGrip(SurfaceGripPacket.NO_SURFACE, Vec3.ZERO);
            return;
        }
        this.currentNormal = normal;

        // Treat the touched surface as the floor: move along it, never away from it.
        this.mob.setNoGravity(true);
        Vec3 tangent = toTarget.subtract(normal.scale(toTarget.dot(normal)));
        if (tangent.lengthSqr() < 1.0E-6D)
        {
            tangent = new Vec3(toTarget.x, 0.0D, toTarget.z);
        }
        if (tangent.lengthSqr() < 1.0E-6D)
        {
            this.sendGrip(surfaceId(normal), Vec3.ZERO);
            return;
        }

        Vec3 direction = tangent.normalize();
        this.sendGrip(surfaceId(normal), direction);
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

        if (--this.recalcTimer <= 0)
        {
            this.recalcTimer = 20;
            // Keep the vanilla path alive for the moments the mob is not stuck to a surface.
            this.mob.getNavigation().moveTo(target, this.speedModifier);
        }
    }

    /**
     * Selects the surface the mob is glued to. The contact that points most toward the target wins,
     * which makes the mob climb a wall as soon as it touches one, while the current surface is kept
     * at corners through a small hysteresis.
     */
    private Vec3 findSurfaceNormal(Vec3 toTarget)
    {
        Vec3 best = null;
        double bestScore = -Double.MAX_VALUE;

        for (Direction direction : PROBE_ORDER)
        {
            if (!this.touching(direction))
            {
                continue;
            }
            Vec3 normal = Vec3.atLowerCornerOf(direction.getNormal());
            double score = toTarget.normalize().dot(normal);
            if (this.currentNormal != null && this.currentNormal.equals(normal))
            {
                score += SURFACE_HYSTERESIS;
            }
            if (score > bestScore)
            {
                bestScore = score;
                best = normal;
            }
        }
        return best;
    }

    private boolean touchingBlock()
    {
        for (Direction direction : PROBE_ORDER)
        {
            if (this.touching(direction))
            {
                return true;
            }
        }
        return false;
    }

    private boolean touching(Direction direction)
    {
        AABB probe = this.mob.getBoundingBox().move(
                direction.getStepX() * CONTACT_OFFSET,
                direction.getStepY() * CONTACT_OFFSET,
                direction.getStepZ() * CONTACT_OFFSET);
        return this.mob.level().getBlockCollisions(this.mob, probe).iterator().hasNext();
    }
}
