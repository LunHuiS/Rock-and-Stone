package com.rockandstone.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rockandstone.RockAndStoneMod;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Orients a crawling spider so that its belly lies flat on the block it crawls on.
 * <p>
 * Everything is computed on the client from data that is actually synced (hitbox, collision shapes,
 * position history). On a floor the vanilla orientation is kept, because the server already turns the
 * mob towards its movement direction. On walls and ceilings the model is rotated so that:
 * <ul>
 *     <li>the belly faces the touched surface,</li>
 *     <li>the head points where the mob moves, so climbing up looks like crawling up and climbing down
 *     looks like crawling down.</li>
 * </ul>
 * The heading is smoothed, otherwise the small differences between ticks would make the model jitter.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class SpiderCeilingRenderHandler
{
    /** Same probe distance that the server uses to detect touching blocks. */
    private static final double CONTACT_OFFSET = 0.08D;

    /** Movement below this length is treated as standing still. */
    private static final double MOVEMENT_EPSILON_SQR = 1.0E-4D;

    /** Weight of a new movement direction when smoothing the heading. */
    private static final double HEADING_SMOOTHING = 0.35D;

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    /** Last sampled position and smoothed heading per entity. */
    private static final Map<Integer, Sample> SAMPLES = new HashMap<>();

    /** Entities whose pose stack was pushed, so that the matching post event pops it again. */
    private static final Set<Integer> PUSHED = new HashSet<>();

    private SpiderCeilingRenderHandler()
    {
    }

    @SubscribeEvent
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event)
    {
        Entity entity = event.getEntity();
        Vec3 normal = surfaceNormal(entity);
        if (normal == null)
        {
            return;
        }

        double height = entity.getBbHeight();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        PUSHED.add(entity.getId());
        // Rotate around the centre of the hitbox so the model stays inside its own collision box.
        poseStack.translate(0.0D, height / 2.0D, 0.0D);
        poseStack.mulPose(orientation(entity, normal));
        poseStack.translate(0.0D, -height / 2.0D, 0.0D);
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event)
    {
        if (!PUSHED.remove(event.getEntity().getId()))
        {
            return;
        }
        event.getPoseStack().popPose();
    }

    /**
     * @return the direction from the mob to the surface it clings to, or {@code null} when the model
     * needs no correction (floor or not crawling at all)
     */
    private static Vec3 surfaceNormal(Entity entity)
    {
        if (!(entity instanceof Spider))
        {
            return null;
        }

        // On the floor the vanilla orientation is already correct.
        if (entity.onGround())
        {
            return null;
        }

        if (touching(entity, Direction.UP))
        {
            return new Vec3(0.0D, 1.0D, 0.0D);
        }

        for (Direction direction : HORIZONTALS)
        {
            if (touching(entity, direction))
            {
                return Vec3.atLowerCornerOf(direction.getNormal());
            }
        }
        return null;
    }

    private static boolean touching(Entity entity, Direction direction)
    {
        AABB probe = entity.getBoundingBox().move(
                direction.getStepX() * CONTACT_OFFSET,
                direction.getStepY() * CONTACT_OFFSET,
                direction.getStepZ() * CONTACT_OFFSET);
        return entity.level().getBlockCollisions(entity, probe).iterator().hasNext();
    }

    /**
     * Movement of the entity during the last tick together with a smoothed heading, derived from the
     * synced position so that no extra packet is needed.
     */
    private static Sample sample(Entity entity)
    {
        Sample sample = SAMPLES.get(entity.getId());
        if (sample != null && sample.tick() == entity.tickCount)
        {
            return sample;
        }

        Vec3 position = entity.position();
        Vec3 motion = sample == null ? Vec3.ZERO : position.subtract(sample.position());
        if (motion.lengthSqr() > 16.0D)
        {
            // Teleport or dimension change, not a movement we want to align to.
            motion = Vec3.ZERO;
        }

        Vec3 heading = sample == null ? Vec3.ZERO : sample.heading();
        Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
        if (horizontal.lengthSqr() > MOVEMENT_EPSILON_SQR)
        {
            if (heading.lengthSqr() < MOVEMENT_EPSILON_SQR)
            {
                heading = horizontal.normalize();
            }
            else
            {
                Vec3 blended = heading.scale(1.0D - HEADING_SMOOTHING).add(horizontal.normalize().scale(HEADING_SMOOTHING));
                heading = blended.lengthSqr() < MOVEMENT_EPSILON_SQR ? heading : blended.normalize();
            }
        }

        sample = new Sample(entity.tickCount, position, motion, heading);
        SAMPLES.put(entity.getId(), sample);
        return sample;
    }

    /**
     * Builds the rotation that puts the belly on the surface and the head along the movement
     * direction of the mob.
     */
    private static Quaternionf orientation(Entity entity, Vec3 normal)
    {
        Vector3f surface = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).normalize();
        // The model of a living entity is rendered upside down, so the local up axis has to point
        // away from the surface.
        Quaternionf belly = rotationFromUp(surface.negate(new Vector3f()));

        Sample sample = sample(entity);
        Vector3f desired = new Vector3f((float) sample.motion().x, (float) sample.motion().y,
                (float) sample.motion().z);
        desired.sub(surface.mul(desired.dot(surface), new Vector3f()));
        if (desired.lengthSquared() < (float) MOVEMENT_EPSILON_SQR)
        {
            // Standing still: keep the last heading, or the body direction if there is none yet.
            Vec3 heading = sample.heading();
            Vector3f fallback = heading.lengthSqr() < MOVEMENT_EPSILON_SQR
                    ? new Vector3f(Mth.sin((float) Math.toRadians(entity.getYRot())), 0.0F,
                    Mth.cos((float) Math.toRadians(entity.getYRot())))
                    : new Vector3f((float) heading.x, 0.0F, (float) heading.z);
            fallback.sub(surface.mul(fallback.dot(surface), new Vector3f()));
            if (fallback.lengthSquared() < (float) MOVEMENT_EPSILON_SQR)
            {
                return belly;
            }
            desired = fallback;
        }
        desired.normalize();

        Vector3f forward = new Vector3f(Mth.sin((float) Math.toRadians(entity.getYRot())), 0.0F,
                Mth.cos((float) Math.toRadians(entity.getYRot())));
        belly.transform(forward);

        Vector3f cross = forward.cross(desired, new Vector3f());
        float sin = cross.dot(surface);
        float cos = Mth.clamp(forward.dot(desired), -1.0F, 1.0F);
        float angle = (float) Math.atan2(sin, cos);

        Quaternionf spin = new Quaternionf().rotationAxis(angle, surface.x, surface.y, surface.z);
        return spin.mul(belly);
    }

    private static Quaternionf rotationFromUp(Vector3f target)
    {
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f axis = up.cross(target, new Vector3f());

        if (axis.lengthSquared() < 1.0E-6F)
        {
            return target.y > 0.0F
                    ? new Quaternionf()
                    : new Quaternionf().rotationAxis((float) Math.PI, 1.0F, 0.0F, 0.0F);
        }

        float angle = (float) Math.acos(Mth.clamp(up.dot(target), -1.0F, 1.0F));
        axis.normalize();
        return new Quaternionf().rotationAxis(angle, axis.x, axis.y, axis.z);
    }

    private record Sample(int tick, Vec3 position, Vec3 motion, Vec3 heading)
    {
    }
}
