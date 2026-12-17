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

    /** Ticks the spider pushes into a wall at a wall or ceiling destination, the vanilla climb does the rest. */
    private static final int PUSH_MAX_TICKS = 100;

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
    private int pushTicks;
    private boolean moving;
    private boolean pushing;
    @Nullable
    private Spot destinationKind;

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
        // Keep control while the spider climbs the wall, the walk itself starts from the ground.
        return this.pushing || this.canUse();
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
        this.pushing = false;
    }

    @Override
    public void tick()
    {
        if (this.pushing)
        {
            this.pushTick();
            return;
        }

        if (this.moving)
        {
            if (!this.mob.getNavigation().isInProgress() || ++this.navigationTicks > NAVIGATION_TIMEOUT_TICKS)
            {
                this.moving = false;
                this.navigationTicks = 0;
                // Arrived at the foot of a wall or under a ceiling: push into the wall so the vanilla
                // climbing carries the spider up, then the grip goal freezes it there.
                if (this.destinationKind != Spot.FLOOR && this.startPush())
                {
                    return;
                }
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
     * Draws one point of the 32x32x32 box and one surface kind at a ratio of one to one to one. Most
     * of that box is solid rock, so the point is pulled back towards the spider until it reaches open
     * space, and the standing spot is taken from there.
     */
    @Nullable
    private Vec3 pickDestination()
    {
        Spot spot = Spot.values()[this.mob.getRandom().nextInt(Spot.values().length)];
        for (int attempt = 0; attempt < SPOT_ATTEMPTS; attempt++)
        {
            BlockPos point = this.mob.blockPosition().offset(
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS);
            BlockPos found = this.spotTowards(point, spot);
            if (found != null)
            {
                this.destinationKind = spot;
                return Vec3.atBottomCenterOf(found);
            }
        }
        return null;
    }

    /**
     * Walks from the drawn point back towards the spider and returns the first standing spot of the
     * requested kind. The spider itself stands in open space, so this always finds a reachable place
     * instead of a spot buried in stone.
     */
    @Nullable
    private BlockPos spotTowards(BlockPos point, Spot spot)
    {
        Vec3 from = Vec3.atCenterOf(point);
        Vec3 direction = this.mob.position().subtract(from);
        double length = direction.length();
        if (length < 1.0E-4D)
        {
            return null;
        }
        direction = direction.scale(1.0D / length);
        for (double travelled = 0.0D; travelled < length; travelled += 1.0D)
        {
            BlockPos standing = this.standingAt(BlockPos.containing(from.add(direction.scale(travelled))));
            if (standing != null && this.matches(standing, spot))
            {
                return standing;
            }
        }
        return null;
    }

    /**
     * @return the standing spot closest to the given block, or {@code null} when it is buried
     */
    @Nullable
    private BlockPos standingAt(BlockPos pos)
    {
        for (int offset = 1; offset >= -2; offset--)
        {
            BlockPos candidate = pos.above(offset);
            if (!this.mob.level().isEmptyBlock(candidate) || !this.mob.level().isEmptyBlock(candidate.above()))
            {
                continue;
            }
            BlockPos below = candidate.below();
            if (this.mob.level().getBlockState(below).isFaceSturdy(this.mob.level(), below, Direction.UP))
            {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Starts pushing into the wall next to the spider, the vanilla climbing of a spider does the rest.
     *
     * @return {@code true} when a wall was found and the push started
     */
    private boolean startPush()
    {
        if (this.wallSide() == null)
        {
            return false;
        }
        this.pushing = true;
        this.pushTicks = 0;
        this.mob.getNavigation().stop();
        return true;
    }

    /**
     * Drives the spider into the wall until the ceiling stops it or the push times out. Once the climb
     * ends the idle grip goal takes over and freezes the spider on the surface.
     */
    private void pushTick()
    {
        Direction wall = this.wallSide();
        if (wall == null || ++this.pushTicks > PUSH_MAX_TICKS
                || SurfaceProbe.touching(this.mob, Direction.UP, SurfaceProbe.CONTACT_OFFSET))
        {
            this.pushing = false;
            this.pauseTicks = this.randomPause();
            return;
        }
        Vec3 into = this.mob.position().add(Vec3.atLowerCornerOf(wall.getNormal()));
        this.mob.getMoveControl().setWantedPosition(into.x, this.mob.getY(), into.z, SPEED);
    }

    /**
     * @return the horizontal direction of a wall right next to the spider, or {@code null}
     */
    @Nullable
    private Direction wallSide()
    {
        BlockPos base = this.mob.blockPosition();
        for (Direction direction : HORIZONTALS)
        {
            for (int height = 0; height <= WALL_HEIGHT; height++)
            {
                BlockPos side = base.above(height).relative(direction, WALL_REACH);
                BlockState state = this.mob.level().getBlockState(side);
                if (state.isFaceSturdy(this.mob.level(), side, direction.getOpposite()))
                {
                    return direction;
                }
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
