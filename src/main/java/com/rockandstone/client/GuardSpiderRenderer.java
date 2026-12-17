package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.GuardSpider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Renderer of the guard spider. The model carries the plating, the texture holds both the bare flesh
 * and the chitin, so a broken plate only has to be hidden to expose the body underneath.
 */
public class GuardSpiderRenderer extends MobRenderer<GuardSpider, GuardSpiderModel<GuardSpider>>
{
    private static final ResourceLocation TEXTURE =
            ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "textures/entity/guard_spider.png");

    public GuardSpiderRenderer(EntityRendererProvider.Context context)
    {
        super(context, new GuardSpiderModel<>(context.bakeLayer(GuardSpiderModel.LAYER)), 0.8F);
        this.addLayer(new GuardSpiderEyesLayer<>(this));
    }

    @Override
    public ResourceLocation getTextureLocation(GuardSpider entity)
    {
        return TEXTURE;
    }
}
