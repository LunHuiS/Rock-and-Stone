package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.registry.ModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces the vanilla spider renderers with the arm animated variants and adds the guard spider.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SwarmRenderers
{
    private SwarmRenderers()
    {
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event)
    {
        event.registerLayerDefinition(GuardSpiderModel.LAYER, GuardSpiderModel::createBodyLayer);
        event.registerLayerDefinition(BladeSpiderModel.LAYER, BladeSpiderModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event)
    {
        event.registerEntityRenderer(EntityType.SPIDER, SwarmSpiderRenderer::new);
        event.registerEntityRenderer(EntityType.CAVE_SPIDER, SwarmCaveSpiderRenderer::new);
        event.registerEntityRenderer(ModEntities.GUARD_SPIDER.get(), GuardSpiderRenderer::new);
        event.registerEntityRenderer(ModEntities.BLADE_SPIDER.get(), BladeSpiderRenderer::new);
    }
}
