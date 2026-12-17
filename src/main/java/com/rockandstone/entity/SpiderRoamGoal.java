package com.rockandstone.entity;

import com.rockandstone.swarm.SwarmManager;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Idle roaming of every spider.
 * <p>
 * Every destination is drawn uniformly from a 32x32x32 box around the spider, no gaussian and no
 * nearest-first. The spot the spider wants to stand on is a plain floor, the foot of a vertical wall
 * or a place under a low ceiling at a ratio of one to one to one. Everything else, the clinging and
 * the charge AI, is left untouched.
 */
public class SpiderRoamGoal extends Goal
{
    /** Half size of the destination box, so the whole box is 32x32x32 blocks. */
    private static final int SEARCH_RADIUS = 16;

    /** Draws tried for one destination before the spider waits again. */
    private static final int SPOT_ATTEMPTS = 24;

    /** Walking speed, the same value the vanilla stroll uses. */
    private static final double SPEED = 0.8D;

    /** Shortest and longest pause between two destinations. */
    private static final int PAUSE_MIN_TICKS = 20;
    private static final int PAUSE_MAX_TICKS = 120;

    /** Ticks a walk to a destination may last before it is dropped. */
    private static final int NAVIGATION_TIMEOUT_TICKS = 400;

    /** A spot counts as the foot of a wall when a solid block is this close next to it. */
    private static final int WALL_REACH = 1;

    /** Height searched next to a spot for a wall, measured from the floor up. */
    private static final int WALL_HEIGHT = 2;

    /** A ceiling this low above the spot counts as the ceiling variant. */
    private static final int LOW_CEILING_HEIGHT = 3;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private enum Spot
    {
        FLOOR,
        WALL,
        CEILING
    }

    private final Mob mob;
    private int pauseTicks;
    private int navigationTicks;
    private boolean moving;

    public SpiderRoamGoal(Mob mob)
    {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse()
    {
        // Swarm creatures hunt, and a spider with a target does not roam.
        if (this.mob.getTags().contains(SwarmManager.SWARM_TAG))
        {
            return false;
        }
        if (SpiderChargeGoal.needsEscape(this.mob) || this.mob.isInWater() || this.mob.isInLava())
        {
            return false;
        }
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive())
        {
            return false;
        }
        return this.mob.onGround();
    }

    @Override
    public boolean canContinueToUse()
    {
        return this.canUse();
    }

    @Override
    public void start()
    {
        this.pauseTicks = this.randomPause();
        this.moving = false;
        this.navigationTicks = 0;
    }

    @Override
    public void stop()
    {
        this.mob.getNavigation().stop();
        this.moving = false;
    }

    @Override
    public void tick()
    {
        if (this.moving)
        {
            if (!this.mob.getNavigation().isInProgress() || ++this.navigationTicks > NAVIGATION_TIMEOUT_TICKS)
            {
                this.moving = false;
                this.navigationTicks = 0;
                this.pauseTicks = this.randomPause();
            }
            return;
        }

        if (--this.pauseTicks > 0)
        {
            return;
        }
        this.pauseTicks = this.randomPause();

        Vec3 destination = this.pickDestination();
        if (destination == null)
        {
            return;
        }
        this.mob.getNavigation().moveTo(destination.x, destination.y, destination.z, SPEED);
        this.moving = true;
        this.navigationTicks = 0;
    }

    private int randomPause()
    {
        return PAUSE_MIN_TICKS + this.mob.getRandom().nextInt(PAUSE_MAX_TICKS - PAUSE_MIN_TICKS + 1);
    }

    /**
     * Draws one point of the 32x32x32 box and one surface kind at a ratio of one to one to one, then
     * looks for a standing spot of that kind around the drawn point.
     */
    @Nullable
    private Vec3 pickDestination()
    {
        Spot spot = Spot.values()[this.mob.getRandom().nextInt(Spot.values().length)];
        BlockPos center = this.mob.blockPosition().offset(
                this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS);

        for (int attempt = 0; attempt < SPOT_ATTEMPTS; attempt++)
        {
            BlockPos pos = center.offset(
                    this.mob.getRandom().nextInt(3) - 1,
                    this.mob.getRandom().nextInt(3) - 1,
                    this.mob.getRandom().nextInt(3) - 1);
            if (this.matches(pos, spot))
            {
                return Vec3.atBottomCenterOf(pos);
            }
        }
        return null;
    }

    /**
     * @return {@code true} when the given block is a free standing spot of the requested kind
     */
    private boolean matches(BlockPos pos, Spot spot)
    {
        if (!this.mob.level().isEmptyBlock(pos) || !this.mob.level().isEmptyBlock(pos.above()))
        {
            return false;
        }
        BlockPos below = pos.below();
        if (!this.mob.level().getBlockState(below).isFaceSturdy(this.mob.level(), below, Direction.UP))
        {
            return false;
        }
        return switch (spot)
        {
            case FLOOR -> true;
            case WALL -> this.wallBeside(pos);
            case CEILING -> this.lowCeiling(pos);
        };
    }

    private boolean wallBeside(BlockPos pos)
    {
        for (Direction direction : HORIZONTALS)
        {
            for (int height = 0; height <= WALL_HEIGHT; height++)
            {
                BlockPos side = pos.above(height).relative(direction, WALL_REACH);
                BlockState state = this.mob.level().getBlockState(side);
                if (state.isFaceSturdy(this.mob.level(), side, direction.getOpposite()))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean lowCeiling(BlockPos pos)
    {
        for (int height = 1; height <= LOW_CEILING_HEIGHT; height++)
        {
            BlockPos above = pos.above(height);
            BlockState state = this.mob.level().getBlockState(above);
            if (state.isFaceSturdy(this.mob.level(), above, Direction.DOWN))
            {
                return true;
            }
        }
        return false;
    }
}
