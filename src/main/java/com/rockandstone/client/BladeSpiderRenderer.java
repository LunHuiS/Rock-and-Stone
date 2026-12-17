package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.BladeSpider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Renderer of the blade spider. Hiding the fur of a broken part exposes the brown chitin underneath,
 * the blades on the front legs always stay.
 */
public class BladeSpiderRenderer extends MobRenderer<BladeSpider, GuardSpiderModel<BladeSpider>>
{
    private static final ResourceLocation TEXTURE =
            ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "textures/entity/blade_spider.png");

    public BladeSpiderRenderer(EntityRendererProvider.Context context)
    {
        super(context, new BladeSpiderModel<>(context.bakeLayer(BladeSpiderModel.LAYER)), 0.8F);
        this.addLayer(new BladeSpiderEyesLayer<>(this));
    }

    @Override
    public ResourceLocation getTextureLocation(BladeSpider entity)
    {
        return TEXTURE;
    }
}
