package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.BladeSpider;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * Spider model of the blade spider: the vanilla chassis, white fur over the armoured parts and two
 * long blades instead of front legs.
 * <p>
 * The fur sits in children named exactly like the armour of the {@link GuardSpiderModel}, so the
 * inherited animation hides the fur of a part as soon as its armour breaks. The blades and their fur
 * live on the unbreakable front legs and therefore never disappear.
 */
public class BladeSpiderModel<T extends BladeSpider> extends GuardSpiderModel<T>
{
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(new ResourceLocation(RockAndStoneMod.MOD_ID, "blade_spider"), "main");

    public BladeSpiderModel(ModelPart root)
    {
        super(root);
    }

    public static LayerDefinition createBodyLayer()
    {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The head and the chassis stay bare, they carry neither fur nor armour.
        root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -4.0F, -8.0F, 8.0F, 8.0F, 8.0F),
                PartPose.offset(0.0F, 15.0F, -3.0F));

        PartDefinition body0 = root.addOrReplaceChild("body0",
                CubeListBuilder.create().texOffs(32, 0).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));

        PartDefinition body1 = root.addOrReplaceChild("body1",
                CubeListBuilder.create().texOffs(64, 0).addBox(-5.0F, -4.0F, -6.0F, 10.0F, 8.0F, 12.0F),
                PartPose.offset(0.0F, 15.0F, 9.0F));

        CubeListBuilder rightLeg = CubeListBuilder.create().texOffs(0, 24)
                .addBox(-15.0F, -1.0F, -1.0F, 16.0F, 2.0F, 2.0F);
        CubeListBuilder leftLeg = CubeListBuilder.create().texOffs(0, 24).mirror()
                .addBox(-1.0F, -1.0F, -1.0F, 16.0F, 2.0F, 2.0F);

        PartDefinition rightHind = root.addOrReplaceChild("right_hind_leg", rightLeg,
                PartPose.offset(-4.0F, 15.0F, 2.0F));
        PartDefinition leftHind = root.addOrReplaceChild("left_hind_leg", leftLeg,
                PartPose.offset(4.0F, 15.0F, 2.0F));
        PartDefinition rightMiddleHind = root.addOrReplaceChild("right_middle_hind_leg", rightLeg,
                PartPose.offset(-4.0F, 15.0F, 1.0F));
        PartDefinition leftMiddleHind = root.addOrReplaceChild("left_middle_hind_leg", leftLeg,
                PartPose.offset(4.0F, 15.0F, 1.0F));
        PartDefinition rightMiddleFront = root.addOrReplaceChild("right_middle_front_leg", rightLeg,
                PartPose.offset(-4.0F, 15.0F, 0.0F));
        PartDefinition leftMiddleFront = root.addOrReplaceChild("left_middle_front_leg", leftLeg,
                PartPose.offset(4.0F, 15.0F, 0.0F));
        PartDefinition rightFront = root.addOrReplaceChild("right_front_leg", rightLeg,
                PartPose.offset(-4.0F, 15.0F, -1.0F));
        PartDefinition leftFront = root.addOrReplaceChild("left_front_leg", leftLeg,
                PartPose.offset(4.0F, 15.0F, -1.0F));

        body0.addOrReplaceChild("shell", thoraxFur(), PartPose.ZERO);
        body1.addOrReplaceChild("shell", abdomenFur(), PartPose.ZERO);

        // The fur of a regular leg is its armour: once the plate breaks the fur is gone as well.
        for (PartDefinition leg : new PartDefinition[] {rightMiddleFront, rightMiddleHind, rightHind})
        {
            leg.addOrReplaceChild("armor", legFur(-5.0F, -10.0F), PartPose.ZERO);
        }
        for (PartDefinition leg : new PartDefinition[] {leftMiddleFront, leftMiddleHind, leftHind})
        {
            leg.addOrReplaceChild("armor", legFur(3.0F, 8.0F), PartPose.ZERO);
        }

        blade(rightFront, -1.0F);
        blade(leftFront, 1.0F);

        return LayerDefinition.create(mesh, 128, 128);
    }

    /**
     * Adds the unbreakable front limb: a blue grey blade that reaches past the leg and white fur on
     * the upper arm.
     *
     * @param side {@code -1} for the right leg, {@code 1} for the left one
     */
    private static void blade(PartDefinition leg, float side)
    {
        PartDefinition armor = leg.addOrReplaceChild("armor", CubeListBuilder.create(), PartPose.ZERO);

        float bladeX = side < 0.0F ? -24.0F : 12.0F;
        float tipX = side < 0.0F ? -27.0F : 24.0F;
        armor.addOrReplaceChild("blade", CubeListBuilder.create().texOffs(64, 64)
                        .addBox(bladeX, -0.5F, -2.0F, 12.0F, 1.0F, 4.0F)
                        .addBox(tipX, -0.5F, -1.0F, 3.0F, 1.0F, 2.0F),
                PartPose.ZERO);

        float first = side < 0.0F ? -5.0F : 3.0F;
        float second = side < 0.0F ? -10.0F : 8.0F;
        armor.addOrReplaceChild("fur", legFur(first, second), PartPose.ZERO);
    }

    /** Short bristles along the back of the thorax. */
    private static CubeListBuilder thoraxFur()
    {
        CubeListBuilder fur = CubeListBuilder.create().texOffs(0, 64);
        spike(fur, -2.5F, -3.0F, -2.5F, 2.0F, 2.5F);
        spike(fur, 0.5F, -3.0F, -2.5F, 2.0F, 3.5F);
        spike(fur, -2.5F, -3.0F, 0.5F, 2.0F, 3.0F);
        spike(fur, 0.5F, -3.0F, 0.5F, 2.0F, 2.5F);
        spike(fur, -1.0F, -3.0F, -1.0F, 2.0F, 4.0F);
        return fur;
    }

    /** A coat of bristles over the abdomen, the brown chitin still shows between the spikes. */
    private static CubeListBuilder abdomenFur()
    {
        CubeListBuilder fur = CubeListBuilder.create().texOffs(0, 64);
        fur.addBox(-5.5F, -5.0F, -6.5F, 11.0F, 1.5F, 13.0F);
        for (int row = 0; row < 4; row++)
        {
            float z = -5.5F + row * 3.0F;
            spike(fur, -4.0F, -5.0F, z, 2.5F, 3.0F + row * 0.5F);
            spike(fur, -1.0F, -5.0F, z, 2.5F, 4.0F);
            spike(fur, 2.0F, -5.0F, z, 2.5F, 3.0F + row * 0.5F);
        }
        fur.addBox(-6.0F, -3.0F, -4.0F, 1.0F, 3.0F, 8.0F);
        fur.addBox(5.0F, -3.0F, -4.0F, 1.0F, 3.0F, 8.0F);
        return fur;
    }

    /** Two tufts of white fur on a leg. */
    private static CubeListBuilder legFur(float firstX, float secondX)
    {
        CubeListBuilder fur = CubeListBuilder.create().texOffs(0, 64);
        spike(fur, firstX, -1.0F, -1.0F, 2.0F, 2.5F);
        spike(fur, secondX, -1.0F, -1.0F, 2.0F, 3.0F);
        return fur;
    }

    /**
     * One bristle: a base cube and a smaller tip above it. The model space points down, so a spike
     * grows into negative Y.
     *
     * @param baseY lower end of the bristle, the surface it grows from
     */
    private static void spike(CubeListBuilder builder, float x, float baseY, float z, float size, float height)
    {
        builder.addBox(x, baseY - height, z, size, height, size);
        float tip = size * 0.5F;
        builder.addBox(x + (size - tip) * 0.5F, baseY - height * 1.5F, z + (size - tip) * 0.5F,
                tip, height * 0.5F, tip);
    }
}
