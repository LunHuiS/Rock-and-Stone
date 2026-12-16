package com.rockandstone.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.Vec3;

/**
 * Single owner of the body heading of spiders, so the head never ends up pointing away from what the
 * spider is doing. Two rules, in this order:
 * <ol>
 *     <li>while the spider moves, the head points where it moves,</li>
 *     <li>while it stands still, the head points at its attack target.</li>
 * </ol>
 * A purely vertical move, e.g. climbing a wall straight up, has no horizontal heading of its own, so
 * the second rule takes over and the spider keeps looking at the target instead of turning around.
 */
public final class SpiderFacing
{
    /** Horizontal speed above which the spider counts as moving, in blocks per tick. */
    private static final double MOVING_SPEED = 0.15D;

    private static final double MOVING_SPEED_SQR = MOVING_SPEED * MOVING_SPEED;

    private SpiderFacing()
    {
    }

    /**
     * Applies the two heading rules. Only the server calls this, the yaw is synced to the clients.
     */
    public static void tick(Spider spider)
    {
        Vec3 motion = spider.getDeltaMovement();
        double horizontalSqr = motion.x * motion.x + motion.z * motion.z;

        Vec3 heading;
        if (horizontalSqr > MOVING_SPEED_SQR)
        {
            heading = new Vec3(motion.x, 0.0D, motion.z);
        }
        else
        {
            LivingEntity target = spider.getTarget();
            if (target == null)
            {
                return;
            }
            Vec3 toTarget = target.position().subtract(spider.position());
            heading = new Vec3(toTarget.x, 0.0D, toTarget.z);
        }

        if (heading.lengthSqr() < 1.0E-6D)
        {
            return;
        }

        float yaw = (float) (Mth.atan2(heading.z, heading.x) * (180.0D / Math.PI)) - 90.0F;
        spider.setYRot(yaw);
        spider.yBodyRot = yaw;
    }
}
