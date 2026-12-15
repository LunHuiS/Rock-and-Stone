package com.rockandstone.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rockandstone.RockAndStoneMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Renders a ceiling crawling spider upside down.
 * <p>
 * Crawling spiders have gravity disabled ({@link net.minecraft.world.entity.Entity#isNoGravity()}),
 * which is synced to the client, so the flipped model can be applied without any extra packet.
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
        if (!isCrawlingOnCeiling(event.getEntity()))
        {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(0.0D, event.getEntity().getBbHeight(), 0.0D);
        poseStack.scale(1.0F, -1.0F, 1.0F);
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event)
    {
        if (!isCrawlingOnCeiling(event.getEntity()))
        {
            return;
        }
        event.getPoseStack().popPose();
    }

    private static boolean isCrawlingOnCeiling(Entity entity)
    {
        if (!(entity instanceof Spider) || !entity.isNoGravity())
        {
            return false;
        }
        BlockPos pos = BlockPos.containing(entity.getX(), entity.getBoundingBox().maxY + 0.15D, entity.getZ());
        return !entity.level().getBlockState(pos).isAir();
    }
}
