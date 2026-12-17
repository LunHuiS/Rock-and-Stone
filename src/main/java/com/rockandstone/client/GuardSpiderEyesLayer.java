package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.GuardSpider;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * Glowing eyes of the guard spider. The eyes texture uses the same 128×128 layout as the skin, so the
 * vanilla eye layer cannot be reused and the emissive texture is bound here instead.
 */
public class GuardSpiderEyesLayer<T extends GuardSpider> extends EyesLayer<T, GuardSpiderModel<T>>
{
    private static final RenderType EYES = RenderType.eyes(
            ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "textures/entity/guard_spider_eyes.png"));

    public GuardSpiderEyesLayer(RenderLayerParent<T, GuardSpiderModel<T>> parent)
    {
        super(parent);
    }

    @Override
    public RenderType renderType()
    {
        return EYES;
    }
}
