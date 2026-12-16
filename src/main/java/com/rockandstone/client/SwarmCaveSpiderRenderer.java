package com.rockandstone.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.SpiderEyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.CaveSpider;

/**
 * Cave spider renderer that uses {@link SwarmSpiderModel}, so the front legs can be raised like arms.
 */
public class SwarmCaveSpiderRenderer extends MobRenderer<CaveSpider, SpiderModel<CaveSpider>>
{
    private static final ResourceLocation TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/spider/cave_spider.png");

    public SwarmCaveSpiderRenderer(EntityRendererProvider.Context context)
    {
        super(context, new SwarmSpiderModel<>(context.bakeLayer(ModelLayers.SPIDER)), 0.8F);
        this.addLayer(new SpiderEyesLayer<>(this));
    }

    @Override
    protected void scale(CaveSpider entity, PoseStack poseStack, float partialTicks)
    {
        poseStack.scale(0.7F, 0.7F, 0.7F);
    }

    @Override
    public ResourceLocation getTextureLocation(CaveSpider entity)
    {
        return TEXTURE;
    }
}
