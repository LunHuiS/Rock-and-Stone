package com.rockandstone.entity;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Shared helpers that detect which block surface a mob touches, used by the climbing goals and by the
 * client renderer (which mirrors the same probing logic).
 */
public final class SurfaceProbe
{
    /** Distance used to probe for touching blocks. */
    public static final double CONTACT_OFFSET = 0.08D;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private SurfaceProbe()
    {
    }

    public static boolean touching(Mob mob, Direction direction, double offset)
    {
        AABB probe = mob.getBoundingBox().move(
                direction.getStepX() * offset,
                direction.getStepY() * offset,
                direction.getStepZ() * offset);
        return mob.level().getBlockCollisions(mob, probe).iterator().hasNext();
    }

    /**
     * @return {@code true} when the mob touches a vertical wall, the surface a ceiling spider uses to
     * get down
     */
    public static boolean touchingWall(Mob mob)
    {
        for (Direction direction : HORIZONTALS)
        {
            if (touching(mob, direction, CONTACT_OFFSET))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the surface the mob is in contact with, ceilings and walls preferred over the floor, or
     * {@code null} if it touches nothing
     */
    public static Direction anySurface(Mob mob)
    {
        if (touching(mob, Direction.UP, CONTACT_OFFSET))
        {
            return Direction.UP;
        }
        for (Direction direction : HORIZONTALS)
        {
            if (touching(mob, direction, CONTACT_OFFSET))
            {
                return direction;
            }
        }
        return touching(mob, Direction.DOWN, CONTACT_OFFSET) ? Direction.DOWN : null;
    }
}
