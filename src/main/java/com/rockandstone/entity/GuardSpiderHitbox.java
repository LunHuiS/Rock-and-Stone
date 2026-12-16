package com.rockandstone.entity;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Turns a hit into the body part it actually struck.
 * <p>
 * The guard spider is a single entity with a hand full of part boxes, no part entities, so a hit is
 * resolved by clipping the ray of the attack against the boxes in model space: the ray is pulled into
 * the frame the model is drawn in, where the boxes are axis aligned and cheap to test.
 * <p>
 * The frame is the same one the client renderer builds: model units are flipped, lifted by 1.501 and
 * scaled by 1/16, turned by the body yaw and, while the spider clings to a wall or a ceiling, tilted
 * onto that surface. The tilt mirrors {@code SpiderCeilingRenderHandler}, otherwise the front legs of
 * a spider that crawls up a wall would be looked for at the wrong side of its body.
 */
public final class GuardSpiderHitbox
{
    /** Model units to blocks. */
    private static final float MODEL_SCALE = 1.0F / 16.0F;

    /** Lift the living entity renderer applies to the model, in blocks. */
    private static final float MODEL_LIFT = 1.501F;

    /** Boxes are grown a little so a hit never slips through a gap between two parts. */
    private static final double PICK_INFLATE = 1.0D;

    /** Same probe distance the renderer uses to detect the touched block. */
    private static final double CONTACT_OFFSET = 0.08D;

    /** Movement below this length is treated as standing still. */
    private static final double MOVEMENT_EPSILON_SQR = 1.0E-4D;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private GuardSpiderHitbox()
    {
    }

    /**
     * @return the part the damage source struck, or {@code null} when the source has no direction, for
     * example poison or fire, in which case the shells do not matter
     */
    public static GuardSpiderPart pick(GuardSpider spider, DamageSource source)
    {
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity living && living != spider)
        {
            return pick(spider, living.getEyePosition(), living.getViewVector(1.0F));
        }
        if (direct != null && direct != spider)
        {
            Vec3 motion = direct.getDeltaMovement();
            if (motion.lengthSqr() > MOVEMENT_EPSILON_SQR)
            {
                Vec3 origin = direct.position().add(0.0D, direct.getBbHeight() * 0.5D, 0.0D);
                return pick(spider, origin, motion);
            }
        }

        Entity attacker = source.getEntity();
        if (attacker != null && attacker != spider)
        {
            return pick(spider, attacker.getEyePosition(), attacker.getViewVector(1.0F));
        }
        return null;
    }

    /**
     * Clips a world ray against all part boxes.
     *
     * @return the closest part, falling back to the part closest to the line of the hit
     */
    public static GuardSpiderPart pick(GuardSpider spider, Vec3 from, Vec3 direction)
    {
        Vector3f directionModel = new Vector3f((float) direction.x, (float) direction.y, (float) direction.z);
        if (directionModel.lengthSquared() < 1.0E-8F)
        {
            return GuardSpiderPart.BODY;
        }

        Matrix4f inverse = modelToWorld(spider).invert();
        Vector3f origin = inverse.transformPosition(new Vector3f((float) from.x, (float) from.y, (float) from.z));
        inverse.transformDirection(directionModel).normalize();

        GuardSpiderPart closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (GuardSpiderPart part : GuardSpiderPart.values())
        {
            double distance = distanceToBox(origin, directionModel, part.box().inflate(PICK_INFLATE));
            if (distance >= 0.0D && distance < closestDistance)
            {
                closestDistance = distance;
                closest = part;
            }
        }
        if (closest != null)
        {
            return closest;
        }

        // The ray slipped between two boxes, e.g. through the gap next to a leg, so the part whose
        // centre is closest to the line of the hit wins.
        double nearestCenter = Double.MAX_VALUE;
        for (GuardSpiderPart part : GuardSpiderPart.values())
        {
            double distance = distanceToLine(origin, directionModel, part.box().getCenter());
            if (distance < nearestCenter)
            {
                nearestCenter = distance;
                closest = part;
            }
        }
        return closest == null ? GuardSpiderPart.BODY : closest;
    }

    /**
     * Picks the front leg that shields the face against a hit. Model space keeps the vanilla naming,
     * so -X is the spider's right side: a hit that comes from its right is caught by the right leg.
     *
     * @return the front leg on the side the hit came from
     */
    public static GuardSpiderPart guardingLeg(GuardSpider spider, DamageSource source)
    {
        Vec3 point = sourcePoint(spider, source);
        if (point == null)
        {
            return spider.getRandom().nextBoolean()
                    ? GuardSpiderPart.FRONT_LEG_LEFT
                    : GuardSpiderPart.FRONT_LEG_RIGHT;
        }

        Matrix4f inverse = modelToWorld(spider).invert();
        Vector3f local = inverse.transformPosition(
                new Vector3f((float) point.x, (float) point.y, (float) point.z));
        return local.x >= 0.0F ? GuardSpiderPart.FRONT_LEG_LEFT : GuardSpiderPart.FRONT_LEG_RIGHT;
    }

    /**
     * @return a world point that describes where the hit came from, or {@code null} for sourceless damage
     */
    private static Vec3 sourcePoint(GuardSpider spider, DamageSource source)
    {
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity living && living != spider)
        {
            return living.getEyePosition();
        }
        if (direct != null && direct != spider)
        {
            return direct.position();
        }

        Entity attacker = source.getEntity();
        return attacker == null ? null : attacker.getEyePosition();
    }

    /**
     * @return the centre of a part in world space, used for the shell debris
     */
    public static Vec3 center(GuardSpider spider, GuardSpiderPart part)
    {
        Vec3 center = part.box().getCenter();
        Vector3f point = modelToWorld(spider).transformPosition(
                new Vector3f((float) center.x, (float) center.y, (float) center.z));
        return new Vec3(point.x, point.y, point.z);
    }

    /**
     * @return mid point of the armoured arm of a front leg, which is held in front of the head while
     *         the face guard is up, used for the hit sparks
     */
    public static Vec3 guardingArmCenter(GuardSpider spider, GuardSpiderPart part)
    {
        float x = part == GuardSpiderPart.FRONT_LEG_LEFT ? 3.5F : -3.5F;
        Vector3f point = modelToWorld(spider).transformPosition(new Vector3f(x, 14.0F, -13.0F));
        return new Vec3(point.x, point.y, point.z);
    }

    /**
     * Builds the full model to world transform, in the same order the living entity renderer applies
     * it: yaw, then the tilt around the centre of the hitbox, then the flip and the lift.
     */
    private static Matrix4f modelToWorld(GuardSpider spider)
    {
        Vec3 normal = surfaceNormal(spider);
        float halfHeight = (float) (spider.getBbHeight() / 2.0D);

        return new Matrix4f()
                .translation((float) spider.getX(), (float) spider.getY(), (float) spider.getZ())
                .rotateY((float) Math.toRadians(180.0F - spider.yBodyRot))
                .translate(0.0F, halfHeight, 0.0F)
                .rotate(normal == null ? new Quaternionf() : tilt(spider, normal))
                .translate(0.0F, -halfHeight, 0.0F)
                .translate(0.0F, MODEL_LIFT, 0.0F)
                .scale(-MODEL_SCALE, -MODEL_SCALE, MODEL_SCALE);
    }

    /**
     * @return the direction from the spider towards the surface it clings to, or {@code null} when it
     * stands on a floor and the model is not tilted
     */
    private static Vec3 surfaceNormal(GuardSpider spider)
    {
        if (spider.onGround() || touching(spider, Direction.DOWN))
        {
            return null;
        }
        if (touching(spider, Direction.UP))
        {
            return new Vec3(0.0D, 1.0D, 0.0D);
        }
        for (Direction direction : HORIZONTALS)
        {
            if (touching(spider, direction))
            {
                return Vec3.atLowerCornerOf(direction.getNormal());
            }
        }
        return null;
    }

    private static boolean touching(GuardSpider spider, Direction direction)
    {
        AABB probe = spider.getBoundingBox().move(
                direction.getStepX() * CONTACT_OFFSET,
                direction.getStepY() * CONTACT_OFFSET,
                direction.getStepZ() * CONTACT_OFFSET);
        return spider.level().getBlockCollisions(spider, probe).iterator().hasNext();
    }

    /**
     * Same orientation the renderer builds: the belly is pressed onto the surface and the head follows
     * the movement direction, so climbing a wall looks like crawling up it.
     */
    private static Quaternionf tilt(GuardSpider spider, Vec3 normal)
    {
        Vector3f surface = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).normalize();
        Quaternionf belly = rotationFromUp(surface.negate(new Vector3f()));

        Vec3 movement = spider.getDeltaMovement();
        Vector3f desired = new Vector3f((float) movement.x, (float) movement.y, (float) movement.z);
        desired.sub(surface.mul(desired.dot(surface), new Vector3f()));
        if (desired.lengthSquared() < (float) MOVEMENT_EPSILON_SQR)
        {
            return belly;
        }
        desired.normalize();

        float yaw = (float) Math.toRadians(spider.yBodyRot);
        Vector3f forward = new Vector3f(-Mth.sin(yaw), 0.0F, Mth.cos(yaw));
        belly.transform(forward);

        Vector3f cross = forward.cross(desired, new Vector3f());
        float sin = cross.dot(surface);
        float dot = forward.dot(desired);
        if (dot < 0.0F)
        {
            return belly;
        }

        float angle = (float) Math.atan2(sin, Mth.clamp(dot, -1.0F, 1.0F));
        return new Quaternionf().rotationAxis(angle, surface.x, surface.y, surface.z);
    }

    private static Quaternionf rotationFromUp(Vector3f target)
    {
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f axis = up.cross(target, new Vector3f());

        if (axis.lengthSquared() < 1.0E-6F)
        {
            return target.y > 0.0F
                    ? new Quaternionf()
                    : new Quaternionf().rotationAxis((float) Math.PI, 1.0F, 0.0F, 0.0F);
        }

        float angle = (float) Math.acos(Mth.clamp(up.dot(target), -1.0F, 1.0F));
        axis.normalize();
        return new Quaternionf().rotationAxis(angle, axis.x, axis.y, axis.z);
    }

    /**
     * @return distance along the ray to the first box face, or -1 when the ray misses the box
     */
    private static double distanceToBox(Vector3f origin, Vector3f direction, AABB box)
    {
        double[] from = {origin.x, origin.y, origin.z};
        double[] delta = {direction.x, direction.y, direction.z};
        double[] low = {box.minX, box.minY, box.minZ};
        double[] high = {box.maxX, box.maxY, box.maxZ};

        double enter = 0.0D;
        double exit = Double.MAX_VALUE;
        for (int axis = 0; axis < 3; axis++)
        {
            if (Math.abs(delta[axis]) < 1.0E-8D)
            {
                if (from[axis] < low[axis] || from[axis] > high[axis])
                {
                    return -1.0D;
                }
                continue;
            }
            double first = (low[axis] - from[axis]) / delta[axis];
            double second = (high[axis] - from[axis]) / delta[axis];
            if (first > second)
            {
                double swap = first;
                first = second;
                second = swap;
            }
            enter = Math.max(enter, first);
            exit = Math.min(exit, second);
            if (enter > exit)
            {
                return -1.0D;
            }
        }
        return enter;
    }

    /**
     * @return distance from the ray to a point, used when the ray misses every box
     */
    private static double distanceToLine(Vector3f origin, Vector3f direction, Vec3 point)
    {
        Vector3f target = new Vector3f((float) point.x, (float) point.y, (float) point.z);
        Vector3f offset = target.sub(origin, new Vector3f());
        float along = Math.max(0.0F, offset.dot(direction));
        Vector3f closest = new Vector3f(direction).mul(along).add(origin);
        return closest.distance(target);
    }
}
