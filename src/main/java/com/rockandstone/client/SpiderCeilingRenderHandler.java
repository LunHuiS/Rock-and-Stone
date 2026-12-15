package com.rockandstone.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rockandstone.RockAndStoneMod;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Spider;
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
 * The surface and the movement direction come from the server through {@link ClientSurfaceGrip},
 * because {@code Entity#isNoGravity()} is not synced to clients. The model is rotated so that:
 * <ul>
 *     <li>the belly faces the touched surface (floor, wall or ceiling),</li>
 *     <li>the head points along the movement direction inside that surface, so climbing a wall makes
 *     the body stand upright with the head up instead of sliding along.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class SpiderCeilingRenderHandler
{
    private SpiderCeilingRenderHandler()
    {
    }

    @SubscribeEvent
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event)
    {
        Entity entity = event.getEntity();
        Vec3 normal = ClientSurfaceGrip.surfaceNormal(entity);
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
        if (ClientSurfaceGrip.surfaceNormal(event.getEntity()) == null)
        {
            return;
        }
        event.getPoseStack().popPose();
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

        Vec3 motion = ClientSurfaceGrip.movementDirection(entity);
        Vector3f desired = new Vector3f((float) motion.x, (float) motion.y, (float) motion.z);
        desired.sub(surface.mul(desired.dot(surface), new Vector3f()));
        if (!(entity instanceof Spider) || desired.lengthSquared() < 1.0E-6F)
        {
            return belly;
        }
        desired.normalize();

        // Forward vector of the model after the renderer applied its own body rotation.
        float yawRadians = (float) Math.toRadians(entity.getYRot());
        Vector3f forward = new Vector3f(Mth.sin(yawRadians), 0.0F, Mth.cos(yawRadians));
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
}
