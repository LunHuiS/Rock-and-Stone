package com.rockandstone.entity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.CaveSpider;import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Surface climbing pursuit AI of vanilla spiders and cave spiders.
 * <p>
 * The mob is moved directly instead of trusting the vanilla path finder: every tick the surface it
 * touches (floor, wall or ceiling) is detected through the collision shapes of its hitbox, the
 * movement direction is flattened onto that surface and a small adhesion is applied along the surface
 * normal. A grip lock additionally snaps the mob back onto the surface, so it cannot drift off while
 * climbing, cannot be pushed off by other entities and can hang below ceilings or overhangs.
 * Gravity is only restored when the mob releases the surface on purpose (dropping onto the target) or
 * when no surface is reachable any more.
 */
public class SpiderChargeGoal extends Goal
{
    /**
     * Distance at which the charge speed drops to the normal movement speed. The movement itself is
     * the same on both sides, only the speed differs; the attack is done by this goal as well.
     */
    private static final double ATTACK_DISTANCE_SQR = 8.0D * 8.0D;

    /** Ticks between two attacks, the same delay the vanilla melee goal uses. */
    private static final int ATTACK_COOLDOWN_TICKS = 20;

    /** Walking speed of a player, 4.317 blocks per second. */
    private static final double PLAYER_WALK_SPEED = 4.317D;

    /**
     * Close range movement is 1.25 times the walking speed of a player, about 5.4 blocks per second
     * for a vanilla spider. The modifier is derived from the speed baseline, so a slower spider
     * such as the guard stays proportionally slower.
     */
    private static final double MELEE_SPEED_MODIFIER =
            1.25D * PLAYER_WALK_SPEED / (GuardSpider.BASE_SPEED * 20.0D);

    /** Squared distance at which the attack lands, measured between the hitbox centres. */
    private static final double ATTACK_REACH_SQR = 4.0D;

    /** Speed of the adhesion that presses the mob onto the surface. */
    private static final double ADHESION_SPEED = 0.09D;

    /** If the target hangs this far below a ceiling the mob looks for the next edge to climb down. */
    private static final double DESCEND_DEPTH = 1.5D;

    /** The mob only descends when the target is at most this far away horizontally. */
    private static final double DESCEND_HORIZONTAL_SQR = 4.0D;

    /** How far the mob looks for a place where the ceiling ends and it can climb down. */
    private static final double CEILING_EXIT_RANGE = 4.0D;

    /** The grip lock pulls the mob back onto its surface inside this range. */
    private static final double SNAP_RANGE = 0.4D;

    /** Step size of the grip lock. */
    private static final double SNAP_STEP = 0.08D;

    /** Sideways speed that pulls the mob towards the middle of its supporting block near edges. */
    private static final double EDGE_CENTER_SPEED = 0.05D;

    /** The mob counts as off-centre once it is this far away from the centre of its block. */
    private static final double EDGE_CENTER_THRESHOLD_SQR = 0.09D;

    /** Fraction of the hitbox width that is cut away on each side when probing the floor. */
    private static final double FLOOR_FOOTPRINT_INSET = 0.25D;

    /** Shortest distance at which a small unit leaps at its target. */
    private static final double LEAP_MIN_DISTANCE_SQR = 4.0D;

    /** Longest distance at which a small unit leaps at its target. */
    private static final double LEAP_MAX_DISTANCE_SQR = 16.0D;

    /** Upward impulse of a leap. */
    private static final double LEAP_UPWARD_SPEED = 0.42D;

    /** Horizontal speed of a leap. */
    private static final double LEAP_HORIZONTAL_SPEED = 0.4D;

    /** Ticks the ballistic leap owns the movement, so the hop is not flattened by the surface glue. */
    private static final int LEAP_TICKS = 10;

    /** Ticks before the unit may leap again. */
    private static final int LEAP_COOLDOWN_TICKS = 30;

    /** Ticks without getting closer to the target before the mob tries the ceiling route. */
    private static final int STALL_TICKS = 20;

    /** Ticks without getting closer before the mob tries to walk out of a tight spot (ten seconds). */
    private static final int UNSTICK_TICKS = 200;

    /** Ticks the charge out of a tight spot lasts before the chase is planned again. */
    private static final int UNSTICK_DURATION_TICKS = 40;

    /** The charge out of a tight spot only happens further away than this, {@code 32} blocks. */
    private static final double UNSTICK_MIN_DISTANCE_SQR = 32.0D * 32.0D;

    /** How far above the mob a ceiling is searched for the ceiling route. */
    private static final int CEILING_SEARCH_HEIGHT = 6;

    /** Surface score bonus that makes the mob climb onto the ceiling once the route is chosen. */
    private static final double CEILING_BIAS = 1.5D;

    /** Ticks the ceiling bias stays active after the route was chosen. */
    private static final int CEILING_BIAS_TICKS = 120;

    /** Radius of the cached fire and lava scan around the mob, fire and lava repel it. */
    private static final int FEAR_RADIUS = 4;

    /** Height of the cached hazard scan, one block above and below the mob. */
    private static final int FEAR_HEIGHT = 1;

    /** Ticks between two hazard scans. Lava does not move, half a second is plenty. */
    private static final int FEAR_REFRESH_TICKS = 10;

    /** Squared distance up to which a hazard pushes the mob away. */
    private static final double FEAR_RANGE_SQR = (double) FEAR_RADIUS * FEAR_RADIUS;

    /** Weight of the repulsion against the direction toward the target. */
    private static final double FEAR_WEIGHT = 1.5D;

    /** Below this dot product a detour leads away from the target, so the hazard is unavoidable. */
    private static final double FEAR_MIN_FORWARD = 0.2D;

    /** Ticks a charge through fire or lava lasts before it is judged again. */
    private static final int CHARGE_TICKS = 20;

    /** Step size of the path scan. */
    private static final double PATH_STEP = 0.5D;

    /** Half width of the mob, checked to both sides of the path. */
    private static final double SIDE_PROBE = 0.7D;

    /** Directions tested when the mob has to leave fire or lava. */
    private static final int ESCAPE_STEPS = 16;

    /** How far the escape scan looks for safe ground. */
    private static final double ESCAPE_SCAN_RANGE = 6.0D;

    /** Ticks the mob keeps escaping after it took fire or lava damage. */
    private static final int ESCAPE_TICKS = 60;

    /** Radius and height of the hazard scan used to increase the distance while escaping. */
    private static final int HAZARD_SCAN_RADIUS = 4;
    private static final int HAZARD_SCAN_HEIGHT = 2;

    /** Ring radius and height searched for the nearest block that is free of fire and lava. */
    private static final int SAFE_SEARCH_RADIUS = 8;
    private static final int SAFE_SEARCH_HEIGHT = 2;

    /** Range and height searched for water to put the burning mob out. */
    private static final int WATER_SEARCH_RADIUS = 32;
    private static final int WATER_SEARCH_HEIGHT = 4;

    /** Lava halves the horizontal movement every tick, so the escape speed is scaled up inversely. */
    private static final double LAVA_SPEED_COMPENSATION = 2.0D;

    /** Weight of the direction toward the target when the upward bias is applied. */
    private static final double PATH_WEIGHT = 2.0D;

    /** Weight of the upward direction of the surface, so climbing is preferred at a ratio of 2:1. */
    private static final double UP_BIAS_WEIGHT = 1.0D;

    /** Water physics multiplies the movement by 0.8 per tick, so the speed is scaled up inversely. */
    private static final double WATER_SPEED_COMPENSATION = 1.25D;

    /** Hysteresis that keeps the current surface at corners. */
    private static final double SURFACE_HYSTERESIS = 0.25D;

    /** Score bonus of a vertical wall, so walls are preferred over ceiling and floor at a ratio of 2:1. */
    private static final double WALL_PREFERENCE = 0.5D;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private static final Direction[] PROBE_ORDER = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Mob mob;
    private final double speedModifier;
    private Direction grip;
    private int stallTicks;
    private double lastDistanceSqr = Double.MAX_VALUE;
    private int ceilingBias;
    private int escapeTicks;
    private BlockPos escapeTarget;
    private BlockPos waterTarget;
    private boolean waterSearched;
    private final boolean leaps;
    private int leapTicks;
    private int leapCooldown;
    private final List<BlockPos> hazards = new ArrayList<>();
    private int fearRefresh;
    private int chargeTicks;
    private int attackCooldown;
    private double currentSpeedModifier;
    private boolean guarding;
    private int unstickTicks;
    private Vec3 unstickDirection = Vec3.ZERO;

    /**
     * @param mob           the spider the goal belongs to
     * @param speedModifier multiplier applied to the movement speed attribute
     */
    public SpiderChargeGoal(Mob mob, double speedModifier)
    {
        this.mob = mob;
        // Cave spiders may jump, spiders never leave the surface.
        this.leaps = mob instanceof CaveSpider;
        this.speedModifier = speedModifier;
        this.currentSpeedModifier = speedModifier;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse()
    {
        // Also runs without a target, fire and lava have to be escaped at any time.
        if (this.needsEscape())
        {
            return true;
        }
        LivingEntity target = this.mob.getTarget();
        return target != null && target.isAlive();
    }

    /**
     * Marks the mob for an immediate escape, used when it takes damage from fire or lava.
     */
    public void forceEscape()
    {
        this.escapeTicks = ESCAPE_TICKS;
    }

    private boolean needsEscape()
    {
        // A spider that is chasing its prey ignores fire and lava, it never flees from them.
        if (this.mob.getTarget() != null)
        {
            return false;
        }
        if (this.escapeTicks > 0)
        {
            // Damaged by fire or lava while idle: flee, with or without a target.
            return true;
        }
        return needsEscape(this.mob);
    }

    /**
     * @return {@code true} while the mob stands in fire or lava; also used by the idle goal so both
     * goals never fight over the same mob
     */
    public static boolean needsEscape(Mob mob)
    {
        if (mob.isInLava() || mob.isOnFire())
        {
            return true;
        }
        BlockPos pos = mob.blockPosition();
        return isHazardBlock(mob.level().getBlockState(pos))
                || isHazardBlock(mob.level().getBlockState(pos.above()));
    }

    @Override
    public boolean canContinueToUse()
    {
        return this.canUse();
    }

    @Override
    public void start()
    {
        this.grip = null;
        this.stallTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.ceilingBias = 0;
        this.escapeTarget = null;
        this.waterTarget = null;
        this.waterSearched = false;
        this.leapTicks = 0;
        this.leapCooldown = 0;
        this.chargeTicks = 0;
        this.attackCooldown = 0;
        this.unstickTicks = 0;
        this.unstickDirection = Vec3.ZERO;
        this.hazards.clear();
        this.fearRefresh = FEAR_REFRESH_TICKS;
        this.mob.getNavigation().stop();
    }

    @Override
    public void stop()
    {
        // Never leave a floating mob behind, unless it is still glued to a surface. Standing on a
        // floor counts as released as well: keeping the gravity off there used to leave the spider
        // hovering on the spot, which the idle goals read as clinging and froze it forever.
        if (this.mob.onGround() || !this.touchingAnyBlock())
        {
            this.mob.setNoGravity(false);
        }
        this.grip = null;
    }

    @Override
    public void tick()
    {
        this.mob.getNavigation().stop();
        // Keep the vanilla move control quiet: its forward push would drag the mob off the surface.
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
        // A spider never jumps: the move control would lift it off the surface.
        if (!this.leaps && !this.mob.isInWater() && !this.mob.isInLava())
        {
            this.mob.setJumping(false);
        }
        this.snapToGrip();

        if (this.escapeTicks > 0)
        {
            this.escapeTicks--;
        }
        if (this.chargeTicks == 0 && this.needsEscape())
        {
            if (this.escape())
            {
                // Leaving fire or lava comes before everything else, even before having a target.
                return;
            }
            // No escape route: never leave the mob hovering in the air.
            if (!this.touchingAnyBlock())
            {
                this.mob.setNoGravity(false);
            }
        }

        LivingEntity target = this.mob.getTarget();
        if (target == null)
        {
            return;
        }

        if (this.leapTicks > 0)
        {
            // Airborne after a leap: the ballistic hop owns the movement until the unit lands.
            this.leapTicks--;
            return;
        }

        if (this.chargeTicks > 0)
        {
            // A charge is judged once per second: a mob that is still inside fire or lava keeps going.
            if (--this.chargeTicks == 0 && this.standingInHazard())
            {
                this.chargeTicks = CHARGE_TICKS;
            }
        }
        else if (this.escapeTicks == 0 && this.standingInHazard())
        {
            // Already in the fire: nothing left to evade, charge straight at the target instead.
            this.chargeTicks = CHARGE_TICKS;
        }

        if (this.ceilingBias > 0)
        {
            this.ceilingBias--;
        }

        Vec3 toTarget = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D)
                .subtract(this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D));

        double distanceSqr = toTarget.lengthSqr();
        if (distanceSqr < this.lastDistanceSqr - 0.25D)
        {
            this.stallTicks = 0;
        }
        else
        {
            this.stallTicks++;
        }
        this.lastDistanceSqr = distanceSqr;

        if (this.leapCooldown > 0)
        {
            this.leapCooldown--;
        }
        if (this.tryLeap(toTarget, distanceSqr))
        {
            return;
        }

        // Same movement at every distance: the charge speed drops to the normal one as soon as the
        // target is close enough, and this goal does the attack itself. A guard with its face shield
        // up never charges, it keeps the melee speed and still strikes once the target is in reach.
        this.guarding = this.mob instanceof GuardSpider guard && guard.isGuarding();
        this.currentSpeedModifier = this.guarding || distanceSqr <= ATTACK_DISTANCE_SQR
                ? MELEE_SPEED_MODIFIER
                : this.speedModifier;
        this.tryAttack(target, distanceSqr);

        Direction surface = this.findSurface(toTarget);
        if (surface == null)
        {
            // Nothing to hold on to: fall back to gravity, but swim towards the target in water so
            // the mob does not lose speed there.
            this.mob.setNoGravity(false);
            this.grip = null;
            if (this.mob.isInWater() && toTarget.lengthSqr() > 1.0E-6D)
            {
                double swimSpeed = this.currentSpeedModifier
                        * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
                this.mob.setDeltaMovement(toTarget.normalize().scale(swimSpeed * WATER_SPEED_COMPENSATION));
                return;
            }
            this.walkOnGround(toTarget);
            return;
        }
        this.grip = surface;

        Vec3 normal = Vec3.atLowerCornerOf(surface.getNormal());
        double horizontalSqr = toTarget.x * toTarget.x + toTarget.z * toTarget.z;

        this.mob.setNoGravity(true);

        // Treat the touched surface as the floor: move along it, never away from it.
        Vec3 tangent = toTarget.subtract(normal.scale(toTarget.dot(normal)));
        if (surface == Direction.UP && toTarget.y < -DESCEND_DEPTH && horizontalSqr < DESCEND_HORIZONTAL_SQR)
        {
            // Hanging on a ceiling right above the target: crawl to the next edge and climb down a
            // wall instead of dropping straight off the ceiling.
            Vec3 exit = this.ceilingExitDirection();
            if (exit != null)
            {
                tangent = exit;
            }
        }
        else if (tangent.lengthSqr() < 1.0E-6D)
        {
            tangent = new Vec3(toTarget.x, 0.0D, toTarget.z);
        }
        if (tangent.lengthSqr() < 1.0E-6D)
        {
            return;
        }

        // The straight way to the target along the surface, used both for chasing and for a charge.
        Vec3 shortest = tangent.normalize();
        if (this.chargeTicks == 0 && this.unstickTicks == 0 && this.stallTicks > UNSTICK_TICKS
                && distanceSqr > UNSTICK_MIN_DISTANCE_SQR)
        {
            // No progress for ten seconds: charge out of the spot along another axis first.
            this.startUnstick(shortest, normal);
        }

        Vec3 direction = shortest;
        if (this.chargeTicks == 0 && this.unstickTicks > 0)
        {
            if (--this.unstickTicks <= 0)
            {
                // The charge out is over: drop the old data and plan the way to the target again.
                this.lastDistanceSqr = Double.MAX_VALUE;
                this.stallTicks = 0;
                this.ceilingBias = 0;
            }
            else
            {
                Vec3 along = this.unstickDirection.subtract(normal.scale(this.unstickDirection.dot(normal)));
                direction = along.lengthSqr() > 1.0E-6D ? along.normalize() : shortest;
                // Getting out of the spot is a charge, not a normal walk, unless the guard is up.
                this.currentSpeedModifier = this.guarding ? MELEE_SPEED_MODIFIER : this.speedModifier;
                // It moves away from the target on purpose, so it must not count as a stall.
                this.stallTicks = 0;
            }
        }
        else if (this.chargeTicks == 0)
        {
            if (surface.getAxis().isHorizontal() && this.shouldClimbCeiling(toTarget, normal))
            {
                // The wall blocks the way: climb up and take the ceiling route over the obstacle.
                direction = new Vec3(0.0D, 1.0D, 0.0D);
                this.ceilingBias = CEILING_BIAS_TICKS;
            }
            direction = this.applyUpwardBias(direction, normal);
            if (this.mob.getTarget() == null)
            {
                // Only a spider without a target avoids fire and lava; a chasing one walks through.
                Vec3 steered = this.steerAroundHazards(direction, normal);
                if (steered == null)
                {
                    // Fire or lava blocks every detour: charge straight at the target.
                    this.chargeTicks = CHARGE_TICKS;
                    steered = shortest;
                }
                direction = steered;
            }
        }
        if (direction.lengthSqr() < 1.0E-6D)
        {
            this.mob.setZza(0.0F);
            this.mob.setXxa(0.0F);
            this.mob.setSpeed(0.0F);
            this.mob.setDeltaMovement(normal.scale(ADHESION_SPEED));
            return;
        }
        double speed = this.currentSpeedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);

        this.mob.setZza(0.0F);
        this.mob.setXxa(0.0F);
        this.mob.setSpeed(0.0F);
        Vec3 motion = direction.scale(speed)
                .add(normal.scale(ADHESION_SPEED))
                .add(this.edgeCentering(normal));
        if (this.mob.isInWater())
        {
            // Fluid physics damp every axis by 0.8 per tick, compensate so the mob keeps its speed.
            motion = motion.scale(WATER_SPEED_COMPENSATION);
        }
        else if (this.mob.isInLava())
        {
            // Lava halves the horizontal speed every tick: compensate, escaping must be as fast as a charge.
            motion = new Vec3(motion.x * LAVA_SPEED_COMPENSATION, motion.y, motion.z * LAVA_SPEED_COMPENSATION);
        }
        this.mob.setDeltaMovement(motion);

        this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
    }

    /**
     * Picks a direction along the surface that is perpendicular to the way to the target, so a mob
     * that is stuck in a tight spot walks out of it sideways and then chases again. The side is
     * random, a mob that keeps getting stuck tries both over time.
     */
    private void startUnstick(Vec3 shortest, Vec3 normal)
    {
        Vec3 side = normal.cross(shortest);
        if (side.lengthSqr() < 1.0E-6D)
        {
            side = shortest.reverse();
        }
        side = side.normalize();
        this.unstickDirection = this.mob.getRandom().nextBoolean() ? side : side.reverse();
        this.unstickTicks = UNSTICK_DURATION_TICKS;
        this.stallTicks = 0;
    }

    /**
     * Attacks the target with the vanilla cooldown. This goal owns the move flag, so the vanilla melee
     * goal never runs and the attack has to be performed here.
     *
     * @param distanceSqr squared distance between the centres of both hitboxes
     */
    private void tryAttack(LivingEntity target, double distanceSqr)
    {
        if (this.attackCooldown > 0)
        {
            this.attackCooldown--;
        }
        if (this.attackCooldown > 0 || distanceSqr > ATTACK_REACH_SQR)
        {
            return;
        }

        this.attackCooldown = ATTACK_COOLDOWN_TICKS;
        this.mob.swing(InteractionHand.MAIN_HAND);
        this.mob.doHurtTarget(target);
    }

    /**
     * Walks a mob towards the target although no surface was found under its centre. A mob whose hitbox
     * spans two blocks of different height is carried by the lower one: gravity alone cannot move it
     * and the mob would stay at the edge forever, so it keeps walking until the step is left behind.
     */
    private void walkOnGround(Vec3 toTarget)
    {
        Vec3 flat = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (!this.mob.onGround() || flat.lengthSqr() < 1.0E-6D)
        {
            return;
        }

        double speed = this.currentSpeedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        flat = flat.normalize().scale(speed);
        this.mob.setZza(0.0F);
        this.mob.setXxa(0.0F);
        this.mob.setSpeed(0.0F);
        this.mob.setDeltaMovement(flat.x, 0.0D, flat.z);
    }

    /**
     * Cave spiders leap at a target that is two to four blocks away. The hop is a real ballistic jump
     * instead of a glued surface slide, so {@link #tick()} leaves the movement alone while it lasts.
     *
     * @return {@code true} when a leap was started
     */
    private boolean tryLeap(Vec3 toTarget, double distanceSqr)
    {
        if (!this.leaps || this.leapCooldown > 0 || !this.mob.onGround())
        {
            return false;
        }
        if (distanceSqr < LEAP_MIN_DISTANCE_SQR || distanceSqr > LEAP_MAX_DISTANCE_SQR)
        {
            return false;
        }

        Vec3 horizontal = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (horizontal.lengthSqr() < 1.0E-4D)
        {
            return false;
        }

        horizontal = horizontal.normalize().scale(LEAP_HORIZONTAL_SPEED);
        this.mob.setNoGravity(false);
        this.grip = null;
        this.mob.setZza(0.0F);
        this.mob.setXxa(0.0F);
        this.mob.setSpeed(0.0F);
        this.mob.setDeltaMovement(horizontal.x, LEAP_UPWARD_SPEED, horizontal.z);
        this.leapTicks = LEAP_TICKS;
        this.leapCooldown = LEAP_COOLDOWN_TICKS;
        return true;
    }

    /**
     * Grip lock: while the surface the mob clings to is still there, pull it back onto that surface.
     * A mob that was pushed off by another entity or that lost contact at an edge therefore keeps
     * hanging instead of falling.
     */
    private void snapToGrip()
    {
        if (this.grip == null || SurfaceProbe.touching(this.mob, this.grip, SurfaceProbe.CONTACT_OFFSET))
        {
            return;
        }

        for (double offset = SurfaceProbe.CONTACT_OFFSET; offset <= SNAP_RANGE; offset += SNAP_STEP)
        {
            if (SurfaceProbe.touching(this.mob, this.grip, offset))
            {
                this.mob.move(MoverType.SELF, Vec3.atLowerCornerOf(this.grip.getNormal()).scale(SNAP_STEP));
                return;
            }
        }

        // The surface ended here, the mob has to find a new one or fall.
        this.grip = null;
    }

    /**
     * Selects the surface the mob is glued to. The contact that points most toward the target wins,
     * which makes the mob climb a wall as soon as it touches one, while the current surface is kept
     * at corners through a small hysteresis.
     */
    private Direction findSurface(Vec3 toTarget)
    {
        Direction best = null;
        double bestScore = -Double.MAX_VALUE;
        Vec3 normalize = toTarget.lengthSqr() < 1.0E-6D ? Vec3.ZERO : toTarget.normalize();

        for (Direction direction : PROBE_ORDER)
        {
            if (!this.touchingSurface(direction))
            {
                continue;
            }
            double score = normalize.dot(Vec3.atLowerCornerOf(direction.getNormal()));
            if (direction.getAxis().isHorizontal())
            {
                // Vertical walls are preferred over the ceiling and the floor at a ratio of 2:1.
                score += WALL_PREFERENCE;
            }
            if (direction == this.grip)
            {
                score += SURFACE_HYSTERESIS;
            }
            if (direction == Direction.UP && this.ceilingBias > 0)
            {
                score += CEILING_BIAS;
            }
            if (score > bestScore)
            {
                bestScore = score;
                best = direction;
            }
        }
        return best;
    }

    /**
     * @return {@code true} when the mob touches a block on the given side. The floor is probed with a
     * footprint narrower than the hitbox, so a mob that walks over the edge of a step starts to
     * descend at the edge instead of hovering past it and dropping late.
     */
    private boolean touchingSurface(Direction direction)
    {
        if (direction != Direction.DOWN)
        {
            return SurfaceProbe.touching(this.mob, direction, SurfaceProbe.CONTACT_OFFSET);
        }

        AABB box = this.mob.getBoundingBox();
        double insetX = box.getXsize() * FLOOR_FOOTPRINT_INSET;
        double insetZ = box.getZsize() * FLOOR_FOOTPRINT_INSET;
        AABB probe = new AABB(
                box.minX + insetX, box.minY - SurfaceProbe.CONTACT_OFFSET, box.minZ + insetZ,
                box.maxX - insetX, box.minY + 0.01D, box.maxZ - insetZ);
        return this.mob.level().getBlockCollisions(this.mob, probe).iterator().hasNext();
    }

    /**
     * Finds the shortest way off a ceiling: the direction in which the ceiling block above the mob
     * ends first. The mob crawls there and climbs down the wall behind it instead of dropping off.
     *
     * @return the direction to the nearest ceiling edge, or {@code null} when the ceiling continues
     * further than {@value #CEILING_EXIT_RANGE} blocks
     */
    private Vec3 ceilingExitDirection()
    {
        double ceilingY = this.mob.getBoundingBox().maxY + 0.1D;
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;

        for (Direction direction : HORIZONTALS)
        {
            Vec3 step = Vec3.atLowerCornerOf(direction.getNormal());
            for (double distance = 0.5D; distance <= CEILING_EXIT_RANGE; distance += 0.5D)
            {
                Vec3 point = this.mob.position().add(step.scale(distance));
                BlockPos pos = BlockPos.containing(point.x, ceilingY, point.z);
                if (this.mob.level().getBlockState(pos).isAir())
                {
                    if (distance < bestDistance)
                    {
                        bestDistance = distance;
                        best = step;
                    }
                    break;
                }
            }
        }
        return best;
    }

    /**
     * @return {@code true} when the wall in front blocks the way and a ceiling above allows a faster
     * route over the obstacle
     */
    private boolean shouldClimbCeiling(Vec3 toTarget, Vec3 normal)
    {
        if (toTarget.lengthSqr() < 1.0E-6D)
        {
            return false;
        }
        boolean blockedByWall = toTarget.normalize().dot(normal) > 0.5D;
        if (!blockedByWall && this.stallTicks < STALL_TICKS)
        {
            return false;
        }

        BlockPos head = BlockPos.containing(this.mob.getX(), this.mob.getBoundingBox().maxY + 0.1D, this.mob.getZ());
        for (int i = 0; i < CEILING_SEARCH_HEIGHT; i++)
        {
            if (!this.mob.level().getBlockState(head.above(i)).isAir())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps the mob near the middle of the block it climbs on when the surface ends next to it.
     * Without this, a spider that clings to the last block of a wall face hangs at the border and
     * drops off; with it, the mob moves towards the centre of its supporting block instead.
     */
    private Vec3 edgeCentering(Vec3 normal)
    {
        Vec3 center = this.mob.getBoundingBox().getCenter();
        BlockPos support = BlockPos.containing(center.add(normal.scale(SurfaceProbe.CONTACT_OFFSET + 0.04D)));
        Vec3 offset = Vec3.atCenterOf(support).subtract(center);
        offset = offset.subtract(normal.scale(offset.dot(normal)));
        if (offset.lengthSqr() < EDGE_CENTER_THRESHOLD_SQR)
        {
            return Vec3.ZERO;
        }

        Direction side = Math.abs(offset.x) > Math.abs(offset.z)
                ? (offset.x > 0.0D ? Direction.EAST : Direction.WEST)
                : (offset.z > 0.0D ? Direction.SOUTH : Direction.NORTH);
        if (!this.mob.level().getBlockState(support.relative(side)).isAir())
        {
            // The surface continues, no need to move away from the border.
            return Vec3.ZERO;
        }
        return offset.normalize().scale(EDGE_CENTER_SPEED);
    }

    /**
     * Two step escape: while the mob stands in fire or lava the nearest block that is free of both is
     * walked to directly, once it is out of them it keeps moving away from them.
     *
     * @return {@code true} when an escape route was found and is being followed
     */
    private boolean escape()
    {
        Direction surface = this.grip != null ? this.grip : SurfaceProbe.anySurface(this.mob);
        if (surface == null)
        {
            return false;
        }
        this.grip = surface;

        Vec3 normal = Vec3.atLowerCornerOf(surface.getNormal());

        if (!this.standingInHazard())
        {
            // Out of the fire, now increase the distance to every hazard.
            this.escapeTarget = null;
            this.waterTarget = null;
            this.waterSearched = false;
            Vec3 away = this.awayFromHazards(normal);
            if (away != null)
            {
                return this.moveAlong(away, normal);
            }
            if (!this.touchingAnyBlock())
            {
                this.mob.setNoGravity(false);
            }
            return false;
        }

        // Burning spiders without a target prefer the nearest water, it puts them out on arrival.
        if (this.mob.getTarget() == null && (this.mob.isOnFire() || this.mob.isInLava()))
        {
            if (!this.waterSearched)
            {
                this.waterSearched = true;
                BlockPos water = this.findNearestWater();
                this.waterTarget = water != null && this.canReach(water) ? water : null;
            }
            if (this.waterTarget != null)
            {
                Vec3 toWater = this.directionTo(this.waterTarget, normal);
                if (toWater != null)
                {
                    return this.moveAlong(toWater, normal);
                }
            }
        }

        if (this.escapeTarget == null)
        {
            this.escapeTarget = this.findNearestSafeBlock();
        }
        Vec3 direction = this.escapeTarget != null
                ? this.directionTo(this.escapeTarget, normal)
                : this.escapeDirection(normal);
        return direction != null && this.moveAlong(direction, normal);
    }

    private boolean moveAlong(Vec3 direction, Vec3 normal)
    {
        this.mob.setNoGravity(true);
        this.mob.setZza(0.0F);
        this.mob.setXxa(0.0F);
        this.mob.setSpeed(0.0F);

        double speed = this.speedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Vec3 motion = direction.scale(speed).add(normal.scale(ADHESION_SPEED));
        if (this.mob.isInWater())
        {
            motion = motion.scale(WATER_SPEED_COMPENSATION);
        }
        else if (this.mob.isInLava())
        {
            motion = new Vec3(motion.x * LAVA_SPEED_COMPENSATION, motion.y, motion.z * LAVA_SPEED_COMPENSATION);
        }
        this.mob.setDeltaMovement(motion);
        return true;
    }

    private boolean standingInHazard()
    {
        return this.mob.isInLava() || this.isHazardAt(this.mob.position())
                || this.isHazardAt(this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D));
    }

    /**
     * @return the direction along the current surface that leads away from the nearest hazard, or
     * {@code null} when no hazard is close
     */
    private Vec3 awayFromHazards(Vec3 normal)
    {
        BlockPos center = this.mob.blockPosition();
        BlockPos nearest = null;
        double nearestSqr = Double.MAX_VALUE;
        for (int dx = -HAZARD_SCAN_RADIUS; dx <= HAZARD_SCAN_RADIUS; dx++)
        {
            for (int dy = -HAZARD_SCAN_HEIGHT; dy <= HAZARD_SCAN_HEIGHT; dy++)
            {
                for (int dz = -HAZARD_SCAN_RADIUS; dz <= HAZARD_SCAN_RADIUS; dz++)
                {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!this.isHazard(pos))
                    {
                        continue;
                    }
                    double sqr = this.mob.position().distanceToSqr(Vec3.atCenterOf(pos));
                    if (sqr < nearestSqr)
                    {
                        nearestSqr = sqr;
                        nearest = pos;
                    }
                }
            }
        }
        if (nearest == null)
        {
            return null;
        }

        Vec3 away = this.mob.position().subtract(Vec3.atCenterOf(nearest));
        Vec3 tangent = away.subtract(normal.scale(away.dot(normal)));
        return tangent.lengthSqr() < 1.0E-4D ? null : tangent.normalize();
    }

    /**
     * @return the nearest water block within {@value #WATER_SEARCH_RADIUS} blocks, or {@code null}
     */
    private BlockPos findNearestWater()
    {
        BlockPos center = this.mob.blockPosition();
        BlockPos best = null;
        double bestSqr = Double.MAX_VALUE;
        for (int dx = -WATER_SEARCH_RADIUS; dx <= WATER_SEARCH_RADIUS; dx++)
        {
            for (int dz = -WATER_SEARCH_RADIUS; dz <= WATER_SEARCH_RADIUS; dz++)
            {
                if (dx * dx + dz * dz > WATER_SEARCH_RADIUS * WATER_SEARCH_RADIUS)
                {
                    continue;
                }
                for (int dy = -WATER_SEARCH_HEIGHT; dy <= WATER_SEARCH_HEIGHT; dy++)
                {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!this.mob.level().getFluidState(pos).is(FluidTags.WATER))
                    {
                        continue;
                    }
                    double sqr = center.distSqr(pos);
                    if (sqr < bestSqr)
                    {
                        bestSqr = sqr;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Cheap line of sight test: the straight path to the target must not run through solid blocks.
     */
    private boolean canReach(BlockPos target)
    {
        Vec3 from = this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D);
        Vec3 delta = Vec3.atCenterOf(target).subtract(from);
        int steps = (int) Math.ceil(delta.length());
        for (int i = 1; i < steps; i++)
        {
            BlockPos pos = BlockPos.containing(from.add(delta.scale((double) i / steps)));
            BlockState state = this.mob.level().getBlockState(pos);
            if (!state.getCollisionShape(this.mob.level(), pos).isEmpty() && !state.isAir())
            {
                return false;
            }
        }
        return true;
    }

    /**
     * Ring search around the mob for the closest block that is free of fire and lava and can be stood
     * on.
     *
     * @return the nearest safe block, or {@code null} when none is close
     */
    private BlockPos findNearestSafeBlock()
    {
        BlockPos center = this.mob.blockPosition();
        for (int radius = 1; radius <= SAFE_SEARCH_RADIUS; radius++)
        {
            for (int dx = -radius; dx <= radius; dx++)
            {
                for (int dz = -radius; dz <= radius; dz++)
                {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius)
                    {
                        continue;
                    }
                    for (int dy = -SAFE_SEARCH_HEIGHT; dy <= SAFE_SEARCH_HEIGHT; dy++)
                    {
                        BlockPos pos = center.offset(dx, dy, dz);
                        if (this.isSafeStand(pos))
                        {
                            return pos;
                        }
                    }
                }
            }
        }
        return null;
    }

    private boolean isSafeStand(BlockPos pos)
    {
        return this.mob.level().getBlockState(pos).isAir()
                && this.mob.level().getBlockState(pos.above()).isAir()
                && !this.mob.level().getBlockState(pos.below()).getCollisionShape(this.mob.level(), pos.below()).isEmpty()
                && !this.isHazard(pos)
                && !this.isHazard(pos.above());
    }

    /**
     * @return the direction along the current surface toward the given block, or {@code null} when it
     * lies outside of the surface
     */
    private Vec3 directionTo(BlockPos target, Vec3 normal)
    {
        Vec3 delta = Vec3.atCenterOf(target).subtract(
                this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D));
        Vec3 tangent = delta.subtract(normal.scale(delta.dot(normal)));
        return tangent.lengthSqr() < 1.0E-4D ? null : tangent.normalize();
    }

    /**
     * Tests a full circle on the current surface and returns the direction that reaches safe ground
     * first, i.e. the nearest escape route.
     *
     * @return the escape direction, or {@code null} when no route reaches safety
     */
    private Vec3 escapeDirection(Vec3 normal)
    {
        Vec3 reference = Math.abs(normal.y) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 axis = normal.cross(reference);
        if (axis.lengthSqr() < 1.0E-4D)
        {
            return null;
        }
        axis = axis.normalize();

        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < ESCAPE_STEPS; i++)
        {
            Vec3 candidate = rotateAround(axis, normal, Math.PI * 2.0D * i / ESCAPE_STEPS);
            double distance = this.distanceToSafety(candidate, normal);
            if (distance < bestDistance)
            {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * @return the distance at which the given direction leaves fire and lava, or
     * {@link Double#MAX_VALUE} when it never does within {@value #ESCAPE_SCAN_RANGE} blocks
     */
    private double distanceToSafety(Vec3 direction, Vec3 normal)
    {
        Vec3 start = this.mob.position();
        Vec3 side = normal.cross(direction);
        side = side.lengthSqr() < 1.0E-4D ? Vec3.ZERO : side.normalize().scale(SIDE_PROBE);

        for (double step = PATH_STEP; step <= ESCAPE_SCAN_RANGE; step += PATH_STEP)
        {
            Vec3 center = start.add(direction.scale(step));
            if (!this.isHazardAt(center) && !this.isHazardAt(center.add(side)) && !this.isHazardAt(center.subtract(side)))
            {
                return step;
            }
        }
        return Double.MAX_VALUE;
    }

    /**
     * Fire and lava act as a repelling field: every hazard close to the mob pushes the direction away
     * from it, so the mob keeps a distance of a few blocks instead of walking along the edge. The
     * hazard list is cached and refreshed every {@value #FEAR_REFRESH_TICKS} ticks, which costs a few
     * block lookups per tick instead of a path scan.
     *
     * @return the detour direction, or {@code null} when the hazard cannot be avoided
     */
    private Vec3 steerAroundHazards(Vec3 direction, Vec3 normal)
    {
        this.refreshHazards();
        if (this.hazards.isEmpty())
        {
            return direction;
        }

        Vec3 push = this.fearPush(normal);
        if (push.lengthSqr() < 1.0E-4D)
        {
            return direction;
        }

        Vec3 detour = direction.add(push.normalize().scale(FEAR_WEIGHT)).normalize();
        return detour.dot(direction) < FEAR_MIN_FORWARD ? null : detour;
    }

    /** Rebuilds the cached hazard list, at most once every {@value #FEAR_REFRESH_TICKS} ticks. */
    private void refreshHazards()
    {
        if (++this.fearRefresh < FEAR_REFRESH_TICKS)
        {
            return;
        }
        this.fearRefresh = 0;
        this.hazards.clear();

        BlockPos center = this.mob.blockPosition();
        for (int dx = -FEAR_RADIUS; dx <= FEAR_RADIUS; dx++)
        {
            for (int dz = -FEAR_RADIUS; dz <= FEAR_RADIUS; dz++)
            {
                if (dx * dx + dz * dz > FEAR_RANGE_SQR)
                {
                    continue;
                }
                for (int dy = -FEAR_HEIGHT; dy <= FEAR_HEIGHT; dy++)
                {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (this.isHazard(pos))
                    {
                        this.hazards.add(pos);
                    }
                }
            }
        }
    }

    /**
     * @return the direction along the current surface that points away from every nearby hazard, or a
     * zero vector when no hazard is close enough to matter
     */
    private Vec3 fearPush(Vec3 normal)
    {
        Vec3 center = this.mob.position().add(0.0D, this.mob.getBbHeight() * 0.5D, 0.0D);
        Vec3 push = Vec3.ZERO;
        for (BlockPos hazard : this.hazards)
        {
            Vec3 away = center.subtract(Vec3.atCenterOf(hazard));
            double distanceSqr = away.lengthSqr();
            if (distanceSqr > FEAR_RANGE_SQR || distanceSqr < 1.0E-4D)
            {
                continue;
            }
            push = push.add(away.scale(1.0D / distanceSqr));
        }
        return push.subtract(normal.scale(push.dot(normal)));
    }

    private boolean isHazardAt(Vec3 position)
    {
        BlockPos pos = BlockPos.containing(position);
        return this.isHazard(pos) || this.isHazard(pos.above());
    }

    private boolean isHazard(BlockPos pos)
    {
        return isHazardBlock(this.mob.level().getBlockState(pos));
    }

    private static boolean isHazardBlock(BlockState state)
    {
        return state.is(Blocks.LAVA)
                || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE);
    }

    /**
     * Bias towards climbing: the direction toward the target is weighted {@value #PATH_WEIGHT}, the
     * upward direction of the surface {@value #UP_BIAS_WEIGHT}, so the mob prefers the higher route at
     * a ratio of 2:1 while still heading for the player.
     */
    private Vec3 applyUpwardBias(Vec3 direction, Vec3 normal)
    {
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 upward = up.subtract(normal.scale(up.dot(normal)));
        if (upward.lengthSqr() < 1.0E-4D)
        {
            return direction;
        }
        return direction.scale(PATH_WEIGHT).add(upward.normalize().scale(UP_BIAS_WEIGHT)).normalize();
    }

    private static Vec3 rotateAround(Vec3 vector, Vec3 axis, double radians)
    {
        Vec3 perpendicular = axis.cross(vector);
        return vector.scale(Math.cos(radians)).add(perpendicular.scale(Math.sin(radians)));
    }

    private boolean touchingAnyBlock()
    {
        return SurfaceProbe.anySurface(this.mob) != null;
    }
}
