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
 * position history). The model is rotated so that:
 * <ul>
 *     <li>the belly faces the touched surface (floor, wall or ceiling),</li>
 *     <li>the head points along the movement direction inside that surface, so climbing a wall makes
 *     the body stand upright with the head up instead of sliding along.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class SpiderCeilingRenderHandler
{
    /** Same probe distance that the server uses to detect touching blocks. */
    private static final double CONTACT_OFFSET = 0.08D;

    private static final Vec3 FLOOR_NORMAL = new Vec3(0.0D, -1.0D, 0.0D);
    private static final Vec3 CEILING_NORMAL = new Vec3(0.0D, 1.0D, 0.0D);

    private static final Direction[] HORIZONTALS = {
            Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    /** Last sampled position per entity, used to derive the movement direction. */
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
        Vec3 motion = movement(entity);
        Vec3 normal = surfaceNormal(entity, motion);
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
        poseStack.mulPose(orientation(entity, normal, motion));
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
     * @return the direction from the mob to the surface it clings to, or {@code null} if it does not
     * cling to anything
     */
    private static Vec3 surfaceNormal(Entity entity, Vec3 motion)
    {
        if (!(entity instanceof Spider))
        {
            return null;
        }

        boolean onFloor = entity.onGround();
        boolean rising = motion.y > 0.02D;

        if (onFloor && !rising)
        {
            return FLOOR_NORMAL;
        }

        if (touching(entity, Direction.UP))
        {
            return CEILING_NORMAL;
        }

        for (Direction direction : HORIZONTALS)
        {
            if (touching(entity, direction))
            {
                return Vec3.atLowerCornerOf(direction.getNormal());
            }
        }

        return onFloor ? FLOOR_NORMAL : null;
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
     * Movement of the entity during the last tick, derived from the synced position so that no extra
     * packet is needed.
     */
    private static Vec3 movement(Entity entity)
    {
        Sample sample = SAMPLES.get(entity.getId());
        if (sample != null && sample.tick() == entity.tickCount)
        {
            return sample.motion();
        }

        Vec3 position = entity.position();
        Vec3 motion = sample == null ? Vec3.ZERO : position.subtract(sample.position());
        if (motion.lengthSqr() > 16.0D)
        {
            // Teleport or dimension change, not a movement we want to align to.
            motion = Vec3.ZERO;
        }
        SAMPLES.put(entity.getId(), new Sample(entity.tickCount, position, motion));
        return motion;
    }

    /**
     * Builds the rotation that puts the belly on the surface and the head along the movement
     * direction of the mob.
     */
    private static Quaternionf orientation(Entity entity, Vec3 normal, Vec3 motion)
    {
        Vector3f surface = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).normalize();
        // The model of a living entity is rendered upside down, so the local up axis has to point
        // away from the surface.
        Quaternionf belly = rotationFromUp(surface.negate(new Vector3f()));

        Vector3f forward = new Vector3f(Mth.sin((float) Math.toRadians(entity.getYRot())), 0.0F,
                Mth.cos((float) Math.toRadians(entity.getYRot())));
        belly.transform(forward);

        Vector3f desired = new Vector3f((float) motion.x, (float) motion.y, (float) motion.z);
        desired.sub(surface.mul(desired.dot(surface), new Vector3f()));
        if (desired.lengthSquared() < 1.0E-4F)
        {
            return belly;
        }
        desired.normalize();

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

    private record Sample(int tick, Vec3 position, Vec3 motion)
    {
    }
}
