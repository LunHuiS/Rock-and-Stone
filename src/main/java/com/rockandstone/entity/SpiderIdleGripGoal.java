package com.rockandstone.entity;

import com.rockandstone.swarm.SwarmManager;
import java.util.EnumSet;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps idle spiders glued to the surface they are standing on.
 * <p>
 * A spider that is not on the ground but touches a wall or a ceiling (for example one that spawned
 * under a ceiling or finished a climb) stays attached instead of dropping down, and waits there exactly
 * like a spider idling on flat ground. As soon as a target appears the charge goal takes over again.
 */
public class SpiderIdleGripGoal extends Goal
{
    /** Velocity is damped to this fraction every tick, so the mob comes to a rest on its surface. */
    private static final double HOLD_DAMPING = 0.2D;

    private final Mob mob;

    public SpiderIdleGripGoal(Mob mob)
    {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse()
    {
        // Swarm creatures never idle on a surface: they always keep running at a player.
        if (this.mob.getTags().contains(SwarmManager.SWARM_TAG))
        {
            return false;
        }
        // The charge goal owns the mob while it escapes fire or lava, both goals must not fight.
        if (SpiderChargeGoal.needsEscape(this.mob))
        {
            return false;
        }
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive())
        {
            return false;
        }
        // A spider standing on a floor is never idle-clinging, even when a leaked gravity flag made it
        // report that it is not on the ground. This used to freeze spiders in place.
        if (this.mob.onGround()
                || SurfaceProbe.touching(this.mob, Direction.DOWN, SurfaceProbe.CONTACT_OFFSET))
        {
            return false;
        }
        return SurfaceProbe.anySurface(this.mob) != null;
    }

    @Override
    public boolean canContinueToUse()
    {
        return this.canUse();
    }

    @Override
    public void start()
    {
        this.mob.getNavigation().stop();
    }

    @Override
    public void stop()
    {
        // The gravity is switched off again by tick() on the very next cling, so it is always safe to
        // hand it back here. Keeping it off used to leave spiders floating in the air.
        this.mob.setNoGravity(false);
    }

    @Override
    public void tick()
    {
        this.mob.setNoGravity(true);
        this.mob.getNavigation().stop();
        this.mob.getMoveControl().setWantedPosition(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);

        Vec3 motion = this.mob.getDeltaMovement();
        this.mob.setDeltaMovement(motion.x * HOLD_DAMPING, motion.y * HOLD_DAMPING, motion.z * HOLD_DAMPING);
    }
}
