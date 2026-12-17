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
 * Idle behaviour of every spider, split into two roles that are stored as tags on the entity:
 * <ul>
 *     <li>{@link #ROAM_TAG}: walks to random spots inside a 32x32x32 box. The first break lasts up to
 *     twenty seconds, every later one twenty to sixty seconds.</li>
 *     <li>{@link #CEILING_TAG}: climbs a wall towards the ceiling. Half of the climbs go all the way
 *     up, the other half stop once the remaining distance to the ceiling drops below a random
 *     threshold. A failed climb draws a new wall block and tries again until the spider comes to rest.</li>
 * </ul>
 * While climbing the spider is locked to the middle of the wall column, so it cannot slip off the
 * surface. Clinging is still owned by {@link SpiderIdleGripGoal}.
 */
public class SpiderRoamGoal extends Goal
{
    /** Tag of a spider that roams the ground. */
    public static final String ROAM_TAG = "rockandstone_roam";

    /** Tag of a spider that climbs towards the ceiling. */
    public static final String CEILING_TAG = "rockandstone_ceiling";

    /** Half size of the destination box, so the whole box is 32x32x32 blocks. */
    private static final int SEARCH_RADIUS = 16;

    /** Half size of the box a wall is looked for in, 32 blocks to every side. */
    private static final int WALL_SEARCH_RADIUS = 32;

    /** Draws tried for one roam destination before the spider waits again. */
    private static final int SPOT_ATTEMPTS = 8;

    /** Walking speed, the same value the vanilla stroll uses. */
    private static final double WALK_SPEED = 0.8D;

    /** First break of a roaming spider, up to twenty seconds. */
    private static final int FIRST_PAUSE_TICKS = 20 * 20;

    /** Later breaks of a roaming spider, twenty to sixty seconds. */
    private static final int PAUSE_MIN_TICKS = 20 * 20;
    private static final int PAUSE_MAX_TICKS = 60 * 20;

    /** Ticks a walk to a destination may last before it is dropped. */
    private static final int NAVIGATION_TIMEOUT_TICKS = 400;

    /** Rising speed while the spider climbs a wall. */
    private static final double CLIMB_SPEED = 0.12D;

    /** How far above the spider a ceiling is searched for. */
    private static final int CEILING_SCAN = 40;

    /** A spider wider than this needs a wall of at least two blocks and climbs their middle. */
    private static final double MEDIUM_WIDTH = 1.45D;

    /** How often a ceiling spider draws a new wall before it gives up for a while. */
    private static final int CLIMB_ATTEMPTS = 8;

    /** A drop this far below the highest point of the climb counts as falling off. */
    private static final double FALL_DROP = 4.0D;

    /** A spot counts as the foot of a wall when a solid block is this close next to it. */
    private static final int WALL_REACH = 1;

    /** Height searched next to a spot for a wall, measured from the floor up. */
    private static final int WALL_HEIGHT = 2;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private int pauseTicks;
    private int navigationTicks;
    private int attempts;
    private boolean firstBreak = true;
    private boolean walking;
    private boolean climbing;
    private boolean holding;
    private double holdX;
    private double holdY;
    private double holdZ;
    @Nullable
    private Vec3 walkTarget;
    @Nullable
    private Wall wall;
    private double climbStopY;
    private double climbTopY;
    private double climbCenter;
    private double climbNormal;
    private boolean centerAlongX;
    private boolean normalAlongX;

    public SpiderRoamGoal(Mob mob)
    {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse()
    {
        // Swarm creatures hunt, and a spider with a target does not idle.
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
            this.reset();
            return false;
        }
        return this.holding || this.mob.onGround();
    }

    @Override
    public boolean canContinueToUse()
    {
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive())
        {
            return false;
        }
        if (this.mob.getTags().contains(SwarmManager.SWARM_TAG))
        {
            return false;
        }
        // A climb or a finished climb keeps control while the spider is off the ground.
        return this.holding || this.climbing || this.canUse();
    }

    @Override
    public void start()
    {
        this.pauseTicks = this.nextPause();
        this.walking = false;
        this.climbing = false;
        this.navigationTicks = 0;
    }

    @Override
    public void stop()
    {
        this.mob.getNavigation().stop();
        this.walking = false;
        LivingEntity target = this.mob.getTarget();
        boolean hostile = (target != null && target.isAlive())
                || this.mob.getTags().contains(SwarmManager.SWARM_TAG);
        if (this.climbing)
        {
            this.climbing = false;
            this.mob.setNoGravity(false);
        }
        if (this.holding && hostile)
        {
            // A target showed up: drop off the surface and give the chase goal control.
            this.holding = false;
            this.mob.setNoGravity(false);
        }
    }

    @Override
    public void tick()
    {
        if (this.holding)
        {
            this.holdTick();
            return;
        }
        if (this.climbing)
        {
            this.climbTick();
            return;
        }

        if (this.walking)
        {
            if (this.mob.getNavigation().isInProgress() && ++this.navigationTicks <= NAVIGATION_TIMEOUT_TICKS)
            {
                return;
            }
            this.walking = false;
            this.navigationTicks = 0;
            if (this.isCeiling())
            {
                this.startClimb();
            }
            else
            {
                this.pauseTicks = this.nextPause();
            }
            return;
        }

        if (--this.pauseTicks > 0)
        {
            return;
        }
        if (this.isCeiling())
        {
            this.beginClimb();
        }
        else
        {
            this.beginRoam();
        }
    }

    // ------------------------------------------------------------------
    // Roaming
    // ------------------------------------------------------------------

    private void beginRoam()
    {
        this.pauseTicks = this.nextPause();
        Vec3 destination = this.pickRoamDestination();
        if (destination == null)
        {
            return;
        }
        this.walkTarget = destination;
        this.mob.getNavigation().moveTo(destination.x, destination.y, destination.z, WALK_SPEED);
        this.walking = true;
        this.navigationTicks = 0;
    }

    /**
     * Draws one point of the 32x32x32 box. Most of that box is solid rock, so the point is pulled back
     * towards the spider until it reaches open space, and the standing spot is taken from there.
     */
    @Nullable
    private Vec3 pickRoamDestination()
    {
        for (int attempt = 0; attempt < SPOT_ATTEMPTS; attempt++)
        {
            BlockPos point = this.mob.blockPosition().offset(
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS,
                    this.mob.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS);
            BlockPos found = this.spotTowards(point);
            if (found != null)
            {
                return Vec3.atBottomCenterOf(found);
            }
        }
        return null;
    }

    @Nullable
    private BlockPos spotTowards(BlockPos point)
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
            if (standing != null)
            {
                return standing;
            }
        }
        return null;
    }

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

    // ------------------------------------------------------------------
    // Climbing towards the ceiling
    // ------------------------------------------------------------------

    /**
     * Draws a wall block up to 32 blocks away, walks to its foot and then climbs.
     */
    private void beginClimb()
    {
        this.pauseTicks = this.nextPause();
        Wall found = this.findWall();
        if (found == null)
        {
            this.countFailure();
            return;
        }
        this.wall = found;
        this.walkTarget = Vec3.atBottomCenterOf(found.tile());
        this.mob.getNavigation().moveTo(this.walkTarget.x, this.walkTarget.y, this.walkTarget.z, WALK_SPEED);
        this.walking = true;
        this.navigationTicks = 0;
    }

    /**
     * @return a wall block with a free tile in front of it, or {@code null} when there is none
     */
    @Nullable
    private Wall findWall()
    {
        BlockPos base = this.mob.blockPosition();
        Direction[] directions = HORIZONTALS.clone();
        for (int i = directions.length - 1; i > 0; i--)
        {
            int other = this.mob.getRandom().nextInt(i + 1);
            Direction swap = directions[i];
            directions[i] = directions[other];
            directions[other] = swap;
        }

        for (Direction direction : directions)
        {
            // Start somewhere inside the radius so the nearest wall is not always taken first.
            int start = 2 + this.mob.getRandom().nextInt(WALL_SEARCH_RADIUS - 1);
            for (int step = 0; step < 2; step++)
            {
                int from = step == 0 ? start : start - 1;
                int to = step == 0 ? WALL_SEARCH_RADIUS : 2;
                int delta = step == 0 ? 1 : -1;
                for (int distance = from; step == 0 ? distance <= to : distance >= to; distance += delta)
                {
                    BlockPos column = base.relative(direction, distance);
                    if (!this.climbableColumn(column, direction))
                    {
                        continue;
                    }
                    BlockPos tile = column.relative(direction.getOpposite());
                    BlockPos standing = this.standingAt(tile);
                    if (standing != null)
                    {
                        return new Wall(column, direction, standing);
                    }
                }
            }
        }
        return null;
    }

    /**
     * A medium spider needs two adjacent blocks of the same wall face, a small one is fine with one.
     */
    private boolean climbableColumn(BlockPos column, Direction direction)
    {
        if (!this.solidAt(column, direction))
        {
            return false;
        }
        if (this.mob.getBbWidth() <= MEDIUM_WIDTH)
        {
            return true;
        }
        Direction tangent = direction.getClockWise();
        return this.solidAt(column.relative(tangent), direction);
    }

    /**
     * Starts the climb at the foot of the wall. Half of the climbs go to the ceiling, the other half
     * stop once the remaining distance to the ceiling drops below a random threshold.
     */
    private void startClimb()
    {
        if (this.wall == null || !this.nearWall())
        {
            this.countFailure();
            return;
        }
        // The ceiling and the top of the wall are both measured on the wall column itself, otherwise
        // the spider can climb past the end of its wall and stop in mid air.
        double ceiling = this.ceilingAbove(this.wall.column());
        double wallTop = this.wallTop(this.wall.column());
        double start = this.mob.getY();
        double top = Math.min(ceiling - this.mob.getBbHeight(), wallTop - this.mob.getBbHeight());
        if (Double.isNaN(ceiling) || top <= start + 0.5D)
        {
            this.countFailure();
            return;
        }

        this.climbStopY = this.mob.getRandom().nextBoolean()
                ? top
                : start + this.mob.getRandom().nextDouble() * (top - start);

        Direction tangent = this.wall.direction().getClockWise();
        this.centerAlongX = tangent.getAxis() == Direction.Axis.X;
        double center = (this.centerAlongX ? this.wall.column().getX() : this.wall.column().getZ()) + 0.5D;
        if (this.mob.getBbWidth() > MEDIUM_WIDTH)
        {
            BlockPos second = this.wall.column().relative(tangent);
            center = ((this.centerAlongX ? this.wall.column().getX() : this.wall.column().getZ())
                    + (this.centerAlongX ? second.getX() : second.getZ())) / 2.0D + 0.5D;
        }
        this.climbCenter = center;

        // Keep the hitbox flush against the wall face, otherwise the spider has no contact at all and
        // the idle grip can never take over after the climb.
        Direction wallDirection = this.wall.direction();
        double half = this.mob.getBbWidth() / 2.0D;
        this.normalAlongX = wallDirection.getAxis() == Direction.Axis.X;
        this.climbNormal = switch (wallDirection)
        {
            case EAST -> this.wall.column().getX() - half;
            case WEST -> this.wall.column().getX() + 1.0D + half;
            case SOUTH -> this.wall.column().getZ() - half;
            case NORTH -> this.wall.column().getZ() + 1.0D + half;
            default -> 0.0D;
        };

        this.climbTopY = start;
        this.climbing = true;
        this.holding = false;
        this.attempts = 0;
        this.mob.getNavigation().stop();
        this.mob.setNoGravity(true);
    }

    /**
     * Climbs straight up, locked to the middle of the wall column and flush against its face. A sudden
     * drop of more than four blocks counts as falling off.
     */
    private void climbTick()
    {
        double x = this.normalAlongX ? this.climbNormal : this.climbCenter;
        double z = this.normalAlongX ? this.climbCenter : this.climbNormal;

        // The wall ends here, hold at the top instead of climbing into empty air.
        BlockPos beside = this.wall.column().atY(this.mob.blockPosition().getY());
        if (!this.solidAt(beside, this.wall.direction()))
        {
            this.settle(x, z);
            return;
        }

        this.mob.setNoGravity(true);
        this.mob.getNavigation().stop();
        this.mob.setDeltaMovement(Vec3.ZERO);
        this.mob.setPos(this.mob.getX(), this.mob.getY() + CLIMB_SPEED, this.mob.getZ());
        this.mob.setPos(x, this.mob.getY(), z);
        this.climbTopY = Math.max(this.climbTopY, this.mob.getY());

        if (this.mob.getY() < this.climbTopY - FALL_DROP)
        {
            this.countFailure();
            this.mob.setNoGravity(false);
            return;
        }
        boolean atCeiling = SurfaceProbe.touching(this.mob, Direction.UP, SurfaceProbe.CONTACT_OFFSET);
        if (atCeiling || this.mob.getY() >= this.climbStopY)
        {
            this.settle(x, z);
        }
    }

    /**
     * Ends the climb and holds the exact position until a target shows up.
     */
    private void settle(double x, double z)
    {
        this.climbing = false;
        this.holding = true;
        this.attempts = 0;
        this.holdX = x;
        this.holdY = this.mob.getY();
        this.holdZ = z;
        this.mob.setDeltaMovement(Vec3.ZERO);
        this.mob.setNoGravity(true);
        this.mob.setPos(x, this.holdY, z);
    }

    /**
     * Keeps a finished climb exactly where it stopped, so a spider can never slide off the wall or the
     * ceiling on its own.
     */
    private void holdTick()
    {
        this.mob.getNavigation().stop();
        this.mob.setDeltaMovement(Vec3.ZERO);
        this.mob.setNoGravity(true);
        this.mob.setPos(this.holdX, this.holdY, this.holdZ);
    }

    /**
     * Counts a failed climb and, for a ceiling spider, keeps drawing a new wall until it comes to rest.
     */
    private void countFailure()
    {
        this.walking = false;
        this.climbing = false;
        this.wall = null;
        this.mob.setNoGravity(false);
        this.attempts++;
        this.pauseTicks = this.attempts < CLIMB_ATTEMPTS ? 20 : this.nextPause();
        if (this.attempts >= CLIMB_ATTEMPTS)
        {
            this.attempts = 0;
        }
    }

    /**
     * @return the height of the first solid ceiling above the given wall column, or {@code NaN} when
     * there is none
     */
    private double ceilingAbove(BlockPos column)
    {
        for (int height = 2; height <= CEILING_SCAN; height++)
        {
            BlockPos pos = column.above(height);
            BlockState state = this.mob.level().getBlockState(pos);
            if (state.isFaceSturdy(this.mob.level(), pos, Direction.DOWN))
            {
                return pos.getY();
            }
        }
        return Double.NaN;
    }

    /**
     * @return the height of the first block above the end of the wall column
     */
    private double wallTop(BlockPos column)
    {
        int height = 0;
        while (height < CEILING_SCAN && this.solidAt(column.above(height), this.wall.direction()))
        {
            height++;
        }
        return column.getY() + height;
    }

    /**
     * @return {@code true} when the spider ended its walk close enough to the drawn wall column
     */
    private boolean nearWall()
    {
        Vec3 face = Vec3.atCenterOf(this.wall.column());
        double gap = this.wall.direction().getAxis() == Direction.Axis.X
                ? Math.abs(this.mob.getX() - face.x)
                : Math.abs(this.mob.getZ() - face.z);
        return gap <= 2.5D;
    }

    private boolean solidAt(BlockPos pos, Direction direction)
    {
        BlockState state = this.mob.level().getBlockState(pos);
        return state.isFaceSturdy(this.mob.level(), pos, direction.getOpposite());
    }

    private boolean isCeiling()
    {
        return this.mob.getTags().contains(CEILING_TAG);
    }

    private int nextPause()
    {
        if (this.firstBreak)
        {
            this.firstBreak = false;
            return this.mob.getRandom().nextInt(FIRST_PAUSE_TICKS + 1);
        }
        return PAUSE_MIN_TICKS
                + this.mob.getRandom().nextInt(PAUSE_MAX_TICKS - PAUSE_MIN_TICKS + 1);
    }

    private void reset()
    {
        this.walking = false;
        this.climbing = false;
        this.holding = false;
        this.wall = null;
        this.mob.getNavigation().stop();
        this.mob.setNoGravity(false);
    }

    /**
     * @param column    the wall block the spider climbs
     * @param direction the direction from the spider into that block
     * @param tile      the free tile in front of the wall the spider walks to
     */
    private record Wall(BlockPos column, Direction direction, BlockPos tile)
    {
    }
}
