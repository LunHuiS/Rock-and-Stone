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
 * Renders a surface climbing spider with its belly against the block it crawls on.
 * <p>
 * The touched surface is detected from the collision shapes of the hitbox, exactly like the server
 * does, so no extra packet is needed: floor keeps the normal orientation, a wall rolls the model by
 * 90 degrees and a ceiling flips it by 180 degrees. A climbing spider therefore looks like it really
 * crawls up the wall instead of sliding along it.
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
        Vec3 normal = surfaceNormal(event.getEntity());
        if (normal == null || normal.y < -0.5D)
        {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(0.0D, event.getEntity().getBbHeight() / 2.0D, 0.0D);
        poseStack.mulPose(rotationFor(normal));
        poseStack.translate(0.0D, -event.getEntity().getBbHeight() / 2.0D, 0.0D);
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event)
    {
        Vec3 normal = surfaceNormal(event.getEntity());
        if (normal == null || normal.y < -0.5D)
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

        if (touching(entity, Direction.UP))
        {
            return CEILING_NORMAL;
        }

        boolean climbing = entity.getDeltaMovement().y > 0.02D;
        boolean onFloor = touching(entity, Direction.DOWN);

        for (Direction direction : HORIZONTALS)
        {
            if (!touching(entity, direction))
            {
                continue;
            }
            if (climbing || !onFloor)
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
     * Builds the rotation that turns the local up axis of the model towards the opposite of the
     * surface normal, so that the belly faces the block.
     */
    private static Quaternionf rotationFor(Vec3 normal)
    {
        Vector3f from = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f to = new Vector3f((float) -normal.x, (float) -normal.y, (float) -normal.z);
        Vector3f axis = from.cross(to, new Vector3f());

        if (axis.lengthSquared() < 1.0E-6F)
        {
            // Already aligned (floor) or exactly opposite (ceiling).
            return to.y < 0.0F ? new Quaternionf().rotationAxis((float) Math.PI, 1.0F, 0.0F, 0.0F) : new Quaternionf();
        }

        float angle = (float) Math.acos(Mth.clamp(from.dot(to), -1.0F, 1.0F));
        axis.normalize();
        return new Quaternionf().rotationAxis(angle, axis.x, axis.y, axis.z);
    }
}
