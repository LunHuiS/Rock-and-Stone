package com.rockandstone.client;

import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.SpiderEyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.Spider;

/**
 * Spider renderer that uses {@link SwarmSpiderModel}, so the front legs can be raised like arms.
 */
public class SwarmSpiderRenderer extends MobRenderer<Spider, SpiderModel<Spider>>
{
    private static final ResourceLocation TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/spider/spider.png");

    public SwarmSpiderRenderer(EntityRendererProvider.Context context)
    {
        super(context, new SwarmSpiderModel<>(context.bakeLayer(ModelLayers.SPIDER)), 0.8F);
        this.addLayer(new SpiderEyesLayer<>(this));
    }

    @Override
    public ResourceLocation getTextureLocation(Spider entity)
    {
        return TEXTURE;
    }
}
