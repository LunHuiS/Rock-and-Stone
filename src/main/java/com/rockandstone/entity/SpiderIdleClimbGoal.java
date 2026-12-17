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
 * Idle climbing of the crafted spiders, the same trick the vanilla cave spider uses.
 * <p>
 * With no target the spider walks to the foot of a wall, then keeps pushing into it. A spider is
 * climbable while it collides with a wall, so the vanilla movement lifts it up the face on its own and
 * the model looks like it is crawling. Half of the climbs stop somewhere on the wall, the other half go
 * up to the ceiling. At the end the spider is left hanging and the idle grip goal freezes it there.
 * <p>
 * Nothing is teleported: the position is only ever changed by the normal movement code.
 */
public class SpiderIdleClimbGoal extends Goal
{
    /** How far away a wall may be searched for. */
    private static final int WALL_SEARCH = 12;

    /** Retry delay after an attempt could not be prepared, three seconds. */
    private static final int RETRY_TICKS = 60;

    /** Walking speed towards the foot of the wall. */
    private static final double WALK_SPEED = 0.8D;

    /** Speed of the push into the wall, the climb itself comes from the collision. */
    private static final double PUSH_SPEED = 0.6D;

    /** A climb this long without gaining height is given up. */
    private static final int STUCK_TICKS = 40;

    /** Hard limit of one climb. */
    private static final int PRESS_TIMEOUT = 300;

    /** A climb that stopped this far above the ground ends hanging, lower ones just end. */
    private static final double HANG_MIN_HEIGHT = 0.4D;

    /** Break between two climbs, twenty to sixty seconds. */
    private static final int COOLDOWN_MIN = 20 * 20;
    private static final int COOLDOWN_MAX = 60 * 20;

    /** Wall climbs stop this many blocks above the start, chosen at random. */
    private static final int WALL_MIN_GAIN = 1;
    private static final int WALL_MAX_GAIN = 4;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private int cooldown;
    private int navigationTicks;
    private int pressTicks;
    private int stuckTicks;
    private boolean walking;
    private boolean pressing;
    private boolean ceilingMode;
    private double startY;
    private double stopY;
    private double lastY;
    @Nullable
    private Direction wallDirection;
    @Nullable
    private BlockPos wallColumn;
    @Nullable
    private Vec3 walkTarget;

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
        // Only claim movement when a reachable wall exists, otherwise the stroll has to keep running.
        return this.drawWall();
    }

    @Override
    public boolean canContinueToUse()
    {
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive())
        {
            return false;
        }
        return this.walking || this.pressing;
    }

    @Override
    public void start()
    {
        this.walking = true;
        this.pressing = false;
        this.navigationTicks = 0;
        this.ceilingMode = this.mob.getRandom().nextBoolean();
        if (this.walkTarget == null)
        {
            this.walking = false;
            this.cooldown = RETRY_TICKS;
            return;
        }
        this.mob.getNavigation().moveTo(this.walkTarget.x, this.walkTarget.y, this.walkTarget.z, WALK_SPEED);
    }

    @Override
    public void stop()
    {
        this.mob.getNavigation().stop();
        if (this.pressing)
        {
            this.mob.setNoGravity(false);
        }
        this.walking = false;
        this.pressing = false;
        this.cooldown = this.randomCooldown();
    }

    @Override
    public void tick()
    {
        if (this.walking)
        {
            if (this.mob.getNavigation().isInProgress() && ++this.navigationTicks <= 120)
            {
                return;
            }
            this.walking = false;
            this.startPress();
            return;
        }
        if (this.pressing)
        {
            this.pressTick();
        }
    }

    /**
     * Draws a wall column that has a free tile in front of it and stores it together with the walk
     * target.
     *
     * @return {@code true} when such a wall was found
     */
    private boolean drawWall()
    {
        Direction[] directions = HORIZONTALS.clone();
        for (int i = directions.length - 1; i > 0; i--)
        {
            int other = this.mob.getRandom().nextInt(i + 1);
            Direction swap = directions[i];
            directions[i] = directions[other];
            directions[other] = swap;
        }

        BlockPos base = this.mob.blockPosition();
        for (Direction direction : directions)
        {
            for (int distance = 2; distance <= WALL_SEARCH; distance++)
            {
                BlockPos column = base.relative(direction, distance);
                if (!this.solid(column, direction))
                {
                    continue;
                }
                BlockPos tile = column.relative(direction.getOpposite());
                if (!this.mob.level().isEmptyBlock(tile) || !this.mob.level().isEmptyBlock(tile.above()))
                {
                    continue;
                }
                // The spider has to be able to stand in front of the wall, otherwise the walk fails and
                // the spider would stand around doing nothing.
                BlockPos floor = tile.below();
                BlockState below = this.mob.level().getBlockState(floor);
                if (!below.isFaceSturdy(this.mob.level(), floor, Direction.UP))
                {
                    continue;
                }
                this.wallDirection = direction;
                this.wallColumn = column;
                this.walkTarget = Vec3.atBottomCenterOf(tile);
                return true;
            }
        }
        return false;
    }

    /**
     * Starts pushing into the wall. The collision with the wall makes the vanilla movement lift the
     * spider, exactly like a cave spider climbs.
     */
    private void startPress()
    {
        if (this.wallDirection == null || this.wallColumn == null || !this.wallBeside())
        {
            this.cooldown = RETRY_TICKS;
            return;
        }
        this.startY = this.mob.getY();
        this.lastY = this.startY;
        this.stuckTicks = 0;
        this.pressTicks = 0;
        this.stopY = this.ceilingMode
                ? startY
                : this.startY + WALL_MIN_GAIN
                        + this.mob.getRandom().nextInt(WALL_MAX_GAIN - WALL_MIN_GAIN + 1);
        this.pressing = true;
    }

    /**
     * Keeps the spider pressed into the wall. It stops at the chosen height, under a ceiling, when the
     * wall ends, or when it cannot gain any more height.
     */
    private void pressTick()
    {
        if (++this.pressTicks > PRESS_TIMEOUT || !this.wallBeside())
        {
            this.finish();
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
        this.walking = false;
        this.mob.getNavigation().stop();
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
        this.mob.setDeltaMovement(Vec3.ZERO);
        this.cooldown = this.randomCooldown();

        boolean high = this.mob.getY() > this.startY + HANG_MIN_HEIGHT;
        boolean touching = SurfaceProbe.anySurface(this.mob) != null;
        if (high && touching)
        {
            // Hanging: the idle grip goal freezes it on the surface from the next tick on.
            this.mob.setNoGravity(true);
        }
        else
        {
            this.mob.setNoGravity(false);
        }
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
