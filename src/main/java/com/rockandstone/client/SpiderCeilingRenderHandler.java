package com.rockandstone.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rockandstone.RockAndStoneMod;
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
 * Orients a surface climbing spider so that its belly lies flat on the block it crawls on.
 * <p>
 * The touched surface is detected from the collision shapes of the hitbox, exactly like the server
 * does, so no extra packet is needed. The model is rotated so that:
 * <ul>
 *     <li>the belly faces the touched surface (floor, wall or ceiling),</li>
 *     <li>the head points along the movement direction inside that surface plane, which makes a wall
 *     climb look like really crawling up the wall instead of sliding along it.</li>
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
        // Rotate around the centre of the hitbox so the model stays inside its own collision box.
        poseStack.translate(0.0D, height / 2.0D, 0.0D);
        poseStack.mulPose(orientation(entity, normal));
        poseStack.translate(0.0D, -height / 2.0D, 0.0D);
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event)
    {
        if (surfaceNormal(event.getEntity()) == null)
        {
            return;
        }
        event.getPoseStack().popPose();
    }

    /**
     * @return the direction from the mob to the surface it clings to, or {@code null} if it does not
     * cling to anything
     */
    private static Vec3 surfaceNormal(Entity entity)
    {
        if (!(entity instanceof Spider) || !entity.isNoGravity())
        {
            return null;
        }

        boolean climbing = entity.getDeltaMovement().y > 0.02D;
        boolean onFloor = touching(entity, Direction.DOWN);

        if (touching(entity, Direction.UP))
        {
            return CEILING_NORMAL;
        }

        for (Direction direction : HORIZONTALS)
        {
            if (touching(entity, direction) && (climbing || !onFloor))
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
     * Builds the rotation that puts the belly on the surface and the head along the movement
     * direction of the mob.
     */
    private static Quaternionf orientation(Entity entity, Vec3 normal)
    {
        Vector3f surface = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z).normalize();
        // The model of a living entity is rendered upside down, so the local up axis has to point
        // away from the surface.
        Quaternionf belly = rotationFromUp(surface.negate(new Vector3f()));

        // Forward vector of the model after the renderer applied its own body rotation.
        float yawRadians = (float) Math.toRadians(entity.getYRot());
        Vector3f forward = new Vector3f(Mth.sin(yawRadians), 0.0F, Mth.cos(yawRadians));
        belly.transform(forward);

        // Movement direction inside the surface plane.
        Vec3 motion = entity.getDeltaMovement();
        Vector3f desired = new Vector3f((float) motion.x, (float) motion.y, (float) motion.z);
        desired.sub(surface.mul(desired.dot(surface), new Vector3f()));
        if (desired.lengthSquared() < 1.0E-6F)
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
}
