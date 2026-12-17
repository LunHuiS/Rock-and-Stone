package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.BladeSpider;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * Glowing eyes of the blade spider, same 128×128 layout as the skin.
 */
public class BladeSpiderEyesLayer<T extends BladeSpider> extends EyesLayer<T, GuardSpiderModel<T>>
{
    private static final RenderType EYES = RenderType.eyes(
            ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "textures/entity/blade_spider_eyes.png"));

    public BladeSpiderEyesLayer(RenderLayerParent<T, GuardSpiderModel<T>> parent)
    {
        super(parent);
    }

    @Override
    public RenderType renderType()
    {
        return EYES;
    }
}
