package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.GuardSpider;
import com.rockandstone.entity.GuardSpiderPart;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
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
import net.minecraft.util.Mth;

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

    /** Forward tilt of the raised front legs. */
    private static final float GUARD_FORWARD_YAW = 1.0F;

    /** Roll that lifts the upper front leg to the horizontal bar of the guard silhouette. */
    private static final float GUARD_LIFT_ROLL = 0.22F;

    /** Roll that folds the big forearm plate down at the elbow, the falling slash of the silhouette. */
    private static final float GUARD_FOREARM_ROLL = 2.15F;

    /** How fast the guard pose is blended in and out per frame. */
    private static final float GUARD_STEP = 0.25F;

    /** Upper bound of tracked spiders, only there to keep the cache small. */
    private static final int MAX_TRACKED = 512;

    private final ModelPart bodyShell;
    private final ModelPart abdomenShell;
    private final ModelPart head;
    private final ModelPart rightFrontArmor;
    private final ModelPart leftFrontArmor;
    private final ModelPart rightForearm;
    private final ModelPart leftForearm;
    private final ModelPart rightFrontLeg;
    private final ModelPart leftFrontLeg;
    private final Map<GuardSpiderPart, ModelPart> legArmors = new EnumMap<>(GuardSpiderPart.class);

    /** Blend amount (0 = arms down, 1 = guarding) per entity, so the pose changes smoothly. */
    private final Int2FloatOpenHashMap guardAmounts = new Int2FloatOpenHashMap();

    public GuardSpiderModel(ModelPart root)
    {
        super(root);
        this.bodyShell = root.getChild("body0").getChild("shell");
        this.abdomenShell = root.getChild("body1").getChild("shell");
        this.head = root.getChild("head");
        this.rightFrontArmor = root.getChild("right_front_leg").getChild("armor");
        this.leftFrontArmor = root.getChild("left_front_leg").getChild("armor");
        this.rightForearm = this.rightFrontArmor.getChild("forearm");
        this.leftForearm = this.leftFrontArmor.getChild("forearm");
        this.rightFrontLeg = root.getChild("right_front_leg");
        this.leftFrontLeg = root.getChild("left_front_leg");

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

        // Heavy segmented sleeves over the two front legs: a casing that follows the upper leg and a
        // broad forearm plate hinged at the elbow, which folds down into the guard silhouette. Both
        // parts fully enclose the flesh of the leg, nothing of the leg bar stays visible.
        PartDefinition rightArmor = rightFront.addOrReplaceChild("armor",
                CubeListBuilder.create(), PartPose.ZERO);
        rightArmor.addOrReplaceChild("upper",
                CubeListBuilder.create().texOffs(0, 72)
                        .addBox(-7.5F, -2.0F, -2.0F, 9.0F, 4.0F, 4.0F),
                PartPose.ZERO);
        PartDefinition rightForearm = rightArmor.addOrReplaceChild("forearm",
                CubeListBuilder.create().texOffs(28, 84)
                        .addBox(-11.5F, -3.5F, -1.2F, 11.5F, 7.0F, 2.4F),
                PartPose.offset(-7.5F, 0.0F, 0.0F));
        rightForearm.addOrReplaceChild("tip",
                CubeListBuilder.create().texOffs(0, 84)
                        .addBox(-3.5F, -2.0F, -1.0F, 3.5F, 4.0F, 2.0F),
                PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.55F));

        PartDefinition leftArmor = leftFront.addOrReplaceChild("armor",
                CubeListBuilder.create(), PartPose.ZERO);
        leftArmor.addOrReplaceChild("upper",
                CubeListBuilder.create().texOffs(0, 72).mirror()
                        .addBox(-1.5F, -2.0F, -2.0F, 9.0F, 4.0F, 4.0F),
                PartPose.ZERO);
        PartDefinition leftForearm = leftArmor.addOrReplaceChild("forearm",
                CubeListBuilder.create().texOffs(28, 84).mirror()
                        .addBox(0.0F, -3.5F, -1.2F, 11.5F, 7.0F, 2.4F),
                PartPose.offset(7.5F, 0.0F, 0.0F));
        leftForearm.addOrReplaceChild("tip",
                CubeListBuilder.create().texOffs(0, 84).mirror()
                        .addBox(0.0F, -2.0F, -1.0F, 3.5F, 4.0F, 2.0F),
                PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.55F));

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

        float guard = this.updateGuard(entity);
        if (guard <= 0.0F)
        {
            this.resetForearms();
            return;
        }

        // Guard silhouette: the upper leg turns into the horizontal bar in front of the face and the
        // broad forearm plate folds down at the elbow into the falling slash hanging in front of the
        // face, the "厂" shape of the reference guard. A strike unfolds the forearm a little so the
        // attack animation still reads while the guard is up.
        float strike = 1.0F - this.attackTime * 0.35F;
        float forward = GUARD_FORWARD_YAW * guard;
        float lift = GUARD_LIFT_ROLL * strike * guard;
        float fold = GUARD_FOREARM_ROLL * strike * guard;
        this.rightFrontLeg.yRot = -forward;
        this.rightFrontLeg.zRot = lift;
        this.leftFrontLeg.yRot = forward;
        this.leftFrontLeg.zRot = -lift;
        if (this.rightForearm != null)
        {
            this.rightForearm.zRot = -fold;
            this.leftForearm.zRot = fold;
        }

        // The head tucks down behind the shields.
        this.head.xRot += 0.22F * guard;
    }

    private void resetForearms()
    {
        this.rightForearm.zRot = 0.0F;
        this.leftForearm.zRot = 0.0F;
    }

    private float updateGuard(T entity)
    {
        if (this.guardAmounts.size() > MAX_TRACKED)
        {
            this.guardAmounts.clear();
        }

        int id = entity.getId();
        float current = this.guardAmounts.getOrDefault(id, 0.0F);
        current = Mth.approach(current, entity.isGuarding() ? 1.0F : 0.0F, GUARD_STEP);
        this.guardAmounts.put(id, current);
        return current;
    }
}
