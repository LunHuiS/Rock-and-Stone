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

    /** Ticks the spider pushes into a wall, the vanilla climb does the rest. */
    private static final int PUSH_MAX_TICKS = 240;

    /** How far above the spider a ceiling is searched for. */
    private static final int CEILING_SCAN = 40;

    /** A spot counts as the foot of a wall when a solid block is this close next to it. */
    private static final int WALL_REACH = 1;

    /** Height searched next to a spot for a wall, measured from the floor up. */
    private static final int WALL_HEIGHT = 2;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private enum Spot
    {
        FLOOR,
        CEILING
    }

    private final Mob mob;
    private int pauseTicks;
    private int navigationTicks;
    private int pushTicks;
    private double pushStopY;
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
     * Draws one point of the 32x32x32 box. Two out of three destinations are a climb towards the
     * ceiling, one out of three stays on the floor. Most of that box is solid rock, so the point is
     * pulled back towards the spider until it reaches open space, and the standing spot is taken there.
     */
    @Nullable
    private Vec3 pickDestination()
    {
        Spot spot = this.mob.getRandom().nextInt(3) == 0 ? Spot.FLOOR : Spot.CEILING;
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
     * Starts climbing towards the ceiling. Half of the climbs stop at a fully random height below the
     * ceiling, the other half go all the way up.
     *
     * @return {@code true} when a wall and a ceiling were found and the climb started
     */
    private boolean startPush()
    {
        if (this.wallSide() == null)
        {
            return false;
        }
        double ceiling = this.ceilingAbove();
        double start = this.mob.getY();
        double top = ceiling - this.mob.getBbHeight();
        if (Double.isNaN(ceiling) || top <= start + 0.5D)
        {
            return false;
        }
        this.pushStopY = this.mob.getRandom().nextBoolean()
                ? start + this.mob.getRandom().nextDouble() * (top - start)
                : top;
        this.pushing = true;
        this.pushTicks = 0;
        this.mob.getNavigation().stop();
        return true;
    }

    /**
     * Drives the spider into the wall until it reaches its stop height or the ceiling stops it. The
     * spider is then held in place and the idle grip goal keeps it hanging there.
     */
    private void pushTick()
    {
        Direction wall = this.wallSide();
        boolean reached = this.mob.getY() >= this.pushStopY
                || SurfaceProbe.touching(this.mob, Direction.UP, SurfaceProbe.CONTACT_OFFSET);
        if (wall == null || reached || ++this.pushTicks > PUSH_MAX_TICKS)
        {
            this.pushing = false;
            if (reached && wall != null)
            {
                this.mob.setDeltaMovement(Vec3.ZERO);
                this.mob.setNoGravity(true);
            }
            this.pauseTicks = this.randomPause();
            return;
        }
        Vec3 into = this.mob.position().add(Vec3.atLowerCornerOf(wall.getNormal()));
        this.mob.getMoveControl().setWantedPosition(into.x, this.mob.getY(), into.z, SPEED);
    }

    /**
     * @return the height of the first solid ceiling above the spider, or {@code NaN} when there is none
     */
    private double ceilingAbove()
    {
        BlockPos base = this.mob.blockPosition().above(2);
        for (int height = 0; height <= CEILING_SCAN; height++)
        {
            BlockPos pos = base.above(height);
            BlockState state = this.mob.level().getBlockState(pos);
            if (state.isFaceSturdy(this.mob.level(), pos, Direction.DOWN))
            {
                return pos.getY();
            }
        }
        return Double.NaN;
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
            case CEILING -> this.wallBeside(pos);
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
}
