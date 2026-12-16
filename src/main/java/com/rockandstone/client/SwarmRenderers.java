package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces the vanilla spider renderers with the arm animated variants.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SwarmRenderers
{
    private SwarmRenderers()
    {
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event)
    {
        event.registerEntityRenderer(EntityType.SPIDER, SwarmSpiderRenderer::new);
        event.registerEntityRenderer(EntityType.CAVE_SPIDER, SwarmCaveSpiderRenderer::new);
    }
}
