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
 * Idle climbing of the crafted spiders, built on the vanilla climb a spider already has.
 * <p>
 * The goal only ever acts when the spider already touches a wall with its own body, so the normal walk
 * and stroll stay completely untouched. Once a wall is beside it the spider is pushed into that wall,
 * the collision makes the vanilla movement lift it upwards and the model crawls up the face. Half of the
 * climbs stop somewhere on the wall, the other half go up to the ceiling. At the end the spider is left
 * hanging and the idle grip goal freezes it there.
 * <p>
 * Nothing is teleported and the position is only changed by the normal movement code.
 */
public class SpiderIdleClimbGoal extends Goal
{
    /** A wall has to be this close for the goal to take over, the spider is already touching it. */
    private static final int WALL_REACH = 1;

    /** Speed of the push into the wall, the climb itself comes from the collision. */
    private static final double PUSH_SPEED = 0.6D;

    /** Downward speed of the crawl back down a wall. */
    private static final double DESCEND_SPEED = 0.1D;

    /** How strongly a descent pulls the spider back onto the wall face. */
    private static final double CENTER_GAIN = 0.25D;

    /** A climb this long without gaining height is given up. */
    private static final int STUCK_TICKS = 40;

    /** Hard limit of one climb. */
    private static final int PRESS_TIMEOUT = 300;

    /** A climb that stopped this far above the ground ends hanging, lower ones just end. */
    private static final double HANG_MIN_HEIGHT = 0.4D;

    /** Break between two climbs, twenty to sixty seconds. */
    private static final int COOLDOWN_MIN = 20 * 20;
    private static final int COOLDOWN_MAX = 60 * 20;

    /** Retry delay after a climb failed, three seconds. */
    private static final int RETRY_TICKS = 60;

    /** Wall climbs stop this many blocks above the start, chosen at random. */
    private static final int WALL_MIN_GAIN = 1;
    private static final int WALL_MAX_GAIN = 4;

    /** Height of the wall next to the spider that is checked, so a one block ledge is no wall. */
    private static final int WALL_CHECK_HEIGHT = 1;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private int cooldown;
    private int pressTicks;
    private int stuckTicks;
    private boolean pressing;
    private boolean descending;
    private boolean ceilingMode;
    private double startY;
    private double stopY;
    private double lastY;
    @Nullable
    private Direction wallDirection;
    @Nullable
    private BlockPos wallColumn;

    public SpiderIdleClimbGoal(Mob mob)
    {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse()
    {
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
        if (!this.mob.onGround())
        {
            return false;
        }
        if (this.cooldown > 0)
        {
            this.cooldown--;
            return false;
        }
        // Only a wall the spider is already standing next to is used, the stroll is never interrupted
        // somewhere in the open.
        return this.findWallBeside();
    }

    @Override
    public boolean canContinueToUse()
    {
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive())
        {
            return false;
        }
        return this.pressing;
    }

    @Override
    public void start()
    {
        this.pressing = true;
        this.descending = false;
        this.pressTicks = 0;
        this.stuckTicks = 0;
        this.startY = this.mob.getY();
        this.lastY = this.startY;
        this.ceilingMode = this.mob.getRandom().nextBoolean();
        this.stopY = this.startY + WALL_MIN_GAIN
                + this.mob.getRandom().nextInt(WALL_MAX_GAIN - WALL_MIN_GAIN + 1);
        this.mob.getNavigation().stop();
    }

    @Override
    public void stop()
    {
        this.mob.getNavigation().stop();
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
        if (this.pressing)
        {
            this.mob.setNoGravity(false);
        }
        this.pressing = false;
        this.descending = false;
    }

    /**
     * Turns the climb around at the top of the wall: the spider crawls back down the same face instead
     * of stepping into the air.
     *
     * @return {@code true} when the descent was started
     */
    private boolean startDescend()
    {
        if (this.wallDirection == null || this.wallColumn == null || this.mob.onGround())
        {
            return false;
        }
        this.descending = true;
        this.pressTicks = 0;
        this.stuckTicks = 0;
        this.mob.setNoGravity(true);
        this.mob.getNavigation().stop();
        return true;
    }

    /**
     * Crawls back down the wall face at a steady speed, staying pressed against the wall, until the
     * ground or the end of the wall is reached.
     */
    private void descendTick()
    {
        if (this.mob.onGround() || !this.wallBeside())
        {
            this.descending = false;
            this.finish();
            return;
        }
        if (++this.pressTicks > PRESS_TIMEOUT)
        {
            this.descending = false;
            this.finish();
            return;
        }

        this.mob.setNoGravity(true);
        this.mob.getNavigation().stop();
        BlockPos body = this.wallColumn.atY(this.mob.blockPosition().getY());
        Vec3 toWall = Vec3.atCenterOf(body).subtract(this.mob.position());
        this.mob.setDeltaMovement(toWall.x * CENTER_GAIN, -DESCEND_SPEED, toWall.z * CENTER_GAIN);
    }

    @Override
    public void tick()
    {
        if (this.descending)
        {
            this.descendTick();
            return;
        }
        if (++this.pressTicks > PRESS_TIMEOUT || !this.wallBeside())
        {
            // The wall ends here. A spider on top of a one block wide wall has nowhere to go, so it
            // crawls back down the same face instead of stepping into the air and falling.
            if (this.wallBeside() || !this.startDescend())
            {
                this.finish();
            }
            return;
        }

        boolean reached = this.ceilingMode
                ? SurfaceProbe.touching(this.mob, Direction.UP, SurfaceProbe.CONTACT_OFFSET)
                : this.mob.getY() >= this.stopY;
        if (reached)
        {
            this.finish();
            return;
        }

        double y = this.mob.getY();
        if (y > this.lastY + 1.0E-3D)
        {
            this.stuckTicks = 0;
            this.lastY = y;
        }
        else if (++this.stuckTicks > STUCK_TICKS)
        {
            this.finish();
            return;
        }

        // Push into the wall: the collision with it makes the vanilla climb lift the spider, so the
        // whole climb is done by the normal movement code and looks like a cave spider crawling.
        BlockPos body = this.wallColumn.atY(this.mob.blockPosition().getY());
        Vec3 into = Vec3.atCenterOf(body);
        this.mob.getMoveControl().setWantedPosition(into.x, this.mob.getY(), into.z, PUSH_SPEED);
    }

    /**
     * Ends the climb. A spider that got high enough is left in place for the idle grip goal, all others
     * simply drop back down.
     */
    private void finish()
    {
        this.pressing = false;
        this.mob.getNavigation().stop();
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
        this.mob.setDeltaMovement(Vec3.ZERO);

        boolean high = this.mob.getY() > this.startY + HANG_MIN_HEIGHT;
        Direction surface = SurfaceProbe.anySurface(this.mob);
        // Only a wall or a ceiling may be hung on. Standing on top of the wall (a floor below the
        // spider) must never keep the gravity off, otherwise the spider floats above the block.
        boolean hang = high && !this.mob.onGround() && surface != null && surface != Direction.DOWN;
        if (hang)
        {
            // Hanging: the idle grip goal freezes it on the surface from the next tick on.
            this.mob.setNoGravity(true);
            this.cooldown = this.randomCooldown();
        }
        else
        {
            this.mob.setNoGravity(false);
            this.cooldown = RETRY_TICKS;
        }
    }

    /**
     * @return {@code true} when a wall of at least two blocks stands right next to the spider
     */
    private boolean findWallBeside()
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
            BlockPos column = base.relative(direction, WALL_REACH);
            if (!this.solid(column, direction))
            {
                continue;
            }
            // The wall has to continue upwards, otherwise there is nothing to climb.
            if (!this.solid(column.above(WALL_CHECK_HEIGHT), direction))
            {
                continue;
            }
            this.wallDirection = direction;
            this.wallColumn = column;
            return true;
        }
        return false;
    }

    /**
     * @return {@code true} while the drawn wall column is still solid next to the spider
     */
    private boolean wallBeside()
    {
        if (this.wallDirection == null || this.wallColumn == null)
        {
            return false;
        }
        BlockPos body = this.wallColumn.atY(this.mob.blockPosition().getY());
        return this.solid(body, this.wallDirection);
    }

    private boolean solid(BlockPos pos, Direction direction)
    {
        BlockState state = this.mob.level().getBlockState(pos);
        return state.isFaceSturdy(this.mob.level(), pos, direction.getOpposite());
    }

    private int randomCooldown()
    {
        return COOLDOWN_MIN + this.mob.getRandom().nextInt(COOLDOWN_MAX - COOLDOWN_MIN + 1);
    }
}
