package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.GuardSpider;
import com.rockandstone.entity.GuardSpiderPart;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * Spider model with the guard plating on top.
 * <p>
 * The chassis is the vanilla spider, unchanged: same boxes, same animation, same raised front legs.
 * Added are the thick shells over thorax and abdomen, the heavy sleeves over the front legs and the
 * thin plates over the remaining six legs. Every plate is a child of the part it sits on, so it
 * follows the leg swing for free, and it is hidden as soon as the server reports it as broken, which
 * uncovers the bare flesh underneath.
 */
public class GuardSpiderModel<T extends GuardSpider> extends SwarmSpiderModel<T>
{
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(new ResourceLocation(RockAndStoneMod.MOD_ID, "guard_spider"), "main");

    private final ModelPart bodyShell;
    private final ModelPart abdomenShell;
    private final ModelPart rightFrontArmor;
    private final ModelPart leftFrontArmor;
    private final Map<GuardSpiderPart, ModelPart> legArmors = new EnumMap<>(GuardSpiderPart.class);

    public GuardSpiderModel(ModelPart root)
    {
        super(root);
        this.bodyShell = root.getChild("body0").getChild("shell");
        this.abdomenShell = root.getChild("body1").getChild("shell");
        this.rightFrontArmor = root.getChild("right_front_leg").getChild("armor");
        this.leftFrontArmor = root.getChild("left_front_leg").getChild("armor");

        this.legArmors.put(GuardSpiderPart.MIDDLE_FRONT_LEG_RIGHT,
                root.getChild("right_middle_front_leg").getChild("armor"));
        this.legArmors.put(GuardSpiderPart.MIDDLE_FRONT_LEG_LEFT,
                root.getChild("left_middle_front_leg").getChild("armor"));
        this.legArmors.put(GuardSpiderPart.MIDDLE_HIND_LEG_RIGHT,
                root.getChild("right_middle_hind_leg").getChild("armor"));
        this.legArmors.put(GuardSpiderPart.MIDDLE_HIND_LEG_LEFT,
                root.getChild("left_middle_hind_leg").getChild("armor"));
        this.legArmors.put(GuardSpiderPart.HIND_LEG_RIGHT,
                root.getChild("right_hind_leg").getChild("armor"));
        this.legArmors.put(GuardSpiderPart.HIND_LEG_LEFT,
                root.getChild("left_hind_leg").getChild("armor"));
    }

    public static LayerDefinition createBodyLayer()
    {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -4.0F, -8.0F, 8.0F, 8.0F, 8.0F),
                PartPose.offset(0.0F, 15.0F, -3.0F));

        PartDefinition body0 = root.addOrReplaceChild("body0",
                CubeListBuilder.create().texOffs(32, 0).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F),
                PartPose.offset(0.0F, 15.0F, 0.0F));

        PartDefinition body1 = root.addOrReplaceChild("body1",
                CubeListBuilder.create().texOffs(56, 0).addBox(-5.0F, -4.0F, -6.0F, 10.0F, 8.0F, 12.0F),
                PartPose.offset(0.0F, 15.0F, 9.0F));

        CubeListBuilder rightLeg = CubeListBuilder.create().texOffs(0, 16)
                .addBox(-15.0F, -1.0F, -1.0F, 16.0F, 2.0F, 2.0F);
        CubeListBuilder leftLeg = CubeListBuilder.create().texOffs(0, 16).mirror()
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

        // Thick chitin over thorax and abdomen, one unit of extra plating all around.
        body0.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(0, 24).addBox(-4.0F, -4.0F, -4.0F, 8.0F, 8.0F, 8.0F),
                PartPose.ZERO);
        body1.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(0, 44).addBox(-6.0F, -5.0F, -7.0F, 12.0F, 10.0F, 14.0F),
                PartPose.ZERO);

        // Heavy black sleeves over the two front legs.
        rightFront.addOrReplaceChild("armor",
                CubeListBuilder.create().texOffs(56, 24).addBox(-15.0F, -2.0F, -2.0F, 16.0F, 4.0F, 4.0F),
                PartPose.ZERO);
        leftFront.addOrReplaceChild("armor",
                CubeListBuilder.create().texOffs(56, 24).mirror()
                        .addBox(-1.0F, -2.0F, -2.0F, 16.0F, 4.0F, 4.0F),
                PartPose.ZERO);

        // Thin plates over the remaining six legs, each one breaks on its own.
        CubeListBuilder rightPlate = CubeListBuilder.create().texOffs(56, 40)
                .addBox(-15.0F, -1.5F, -1.5F, 16.0F, 3.0F, 3.0F);
        CubeListBuilder leftPlate = CubeListBuilder.create().texOffs(56, 40).mirror()
                .addBox(-1.0F, -1.5F, -1.5F, 16.0F, 3.0F, 3.0F);

        rightMiddleFront.addOrReplaceChild("armor", rightPlate, PartPose.ZERO);
        leftMiddleFront.addOrReplaceChild("armor", leftPlate, PartPose.ZERO);
        rightMiddleHind.addOrReplaceChild("armor", rightPlate, PartPose.ZERO);
        leftMiddleHind.addOrReplaceChild("armor", leftPlate, PartPose.ZERO);
        rightHind.addOrReplaceChild("armor", rightPlate, PartPose.ZERO);
        leftHind.addOrReplaceChild("armor", leftPlate, PartPose.ZERO);

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch)
    {
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        this.bodyShell.visible = entity.isArmorIntact(GuardSpiderPart.BODY);
        this.abdomenShell.visible = entity.isArmorIntact(GuardSpiderPart.ABDOMEN);
        this.rightFrontArmor.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_RIGHT);
        this.leftFrontArmor.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_LEFT);

        for (Map.Entry<GuardSpiderPart, ModelPart> entry : this.legArmors.entrySet())
        {
            entry.getValue().visible = entity.isArmorIntact(entry.getKey());
        }
    }
}
