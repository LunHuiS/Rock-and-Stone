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
            new ModelLayerLocation(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "guard_spider"), "main");

    /** Roll that raises the short shin of the bent foreleg, the apex of the inverted V. */
    private static final float FORELEG_KNEE_ROLL = 0.55F;

    /** Fixed roll of the armoured arm hanging down from the knee of the inverted V. */
    private static final float FORELEG_ARM_ROLL = 1.0F;

    /** Forward tilt of the whole inverted V, always on so the legs never sit behind the body. */
    private static final float GUARD_FORWARD_YAW = 1.1F;

    /** Additional forward swing while guarding, which carries the knee clear of the head. */
    private static final float GUARD_EXTRA_YAW = 0.42F;

    /** Extra lift of the movable joint while guarding, thirty degrees above the resting pose. */
    private static final float GUARD_KNEE_LIFT = 0.524F;

    /** Roll that turns the armoured arm from the resting V down to vertical while guarding. */
    private static final float GUARD_ARM_STRAIGHTEN = 1.774F;

    /** Yaw of each armoured leg, 45 degrees off vertical, so the pair opens into a 90 degree V. */
    private static final float GUARD_ARM_TILT = 0.785F;

    /** How fast the guard pose is blended in and out per frame. */
    private static final float GUARD_STEP = 0.25F;

    /** Upper bound of tracked spiders, only there to keep the cache small. */
    private static final int MAX_TRACKED = 512;

    private final ModelPart bodyShell;
    private final ModelPart abdomenShell;
    private final ModelPart head;
    private final ModelPart rightPlate;
    private final ModelPart leftPlate;
    private final ModelPart rightArmor;
    private final ModelPart leftArmor;
    private final ModelPart rightJointShell;
    private final ModelPart leftJointShell;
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
        this.rightArmor = root.getChild("right_front_leg").getChild("armor");
        this.leftArmor = root.getChild("left_front_leg").getChild("armor");
        this.rightPlate = this.rightArmor.getChild("plate");
        this.leftPlate = this.leftArmor.getChild("plate");
        this.rightFrontLeg = root.getChild("right_front_leg");
        this.leftFrontLeg = root.getChild("left_front_leg");
        this.rightJointShell = this.rightFrontLeg.getChild("shell");
        this.leftJointShell = this.leftFrontLeg.getChild("shell");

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

        // The guard's foreleg is bent: a shin leaves the body, the long armoured arm hangs from the
        // knee, so the two pieces form an inverted V. Both pieces are equally long.
        CubeListBuilder rightForeLeg = CubeListBuilder.create().texOffs(0, 16)
                .addBox(-13.0F, -1.0F, -1.0F, 14.0F, 2.0F, 2.0F);
        CubeListBuilder leftForeLeg = CubeListBuilder.create().texOffs(0, 16).mirror()
                .addBox(-1.0F, -1.0F, -1.0F, 14.0F, 2.0F, 2.0F);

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
        PartDefinition rightFront = root.addOrReplaceChild("right_front_leg", rightForeLeg,
                PartPose.offset(-4.0F, 15.0F, -1.0F));
        PartDefinition leftFront = root.addOrReplaceChild("left_front_leg", leftForeLeg,
                PartPose.offset(4.0F, 15.0F, -1.0F));

        // Thick chitin over thorax and abdomen, one unit of extra plating all around.
        body0.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(0, 24).addBox(-4.0F, -4.0F, -4.0F, 8.0F, 8.0F, 8.0F),
                PartPose.ZERO);
        body1.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(0, 44).addBox(-6.0F, -5.0F, -7.0F, 12.0F, 10.0F, 14.0F),
                PartPose.ZERO);

        // The long armoured arm of the inverted V. It hangs from the knee of the short shin, so the
        // whole foreleg reads as a bent limb from the front and the flesh inside follows the same
        // bend. Only the dark plate is breakable, the flesh underneath stays.
        PartDefinition rightArmor = rightFront.addOrReplaceChild("armor", CubeListBuilder.create(),
                PartPose.offsetAndRotation(-13.0F, 0.0F, 0.0F, 0.0F, 0.0F, -FORELEG_ARM_ROLL));
        rightArmor.addOrReplaceChild("flesh",
                CubeListBuilder.create().texOffs(0, 16)
                        .addBox(-13.5F, -1.2F, -1.2F, 13.5F, 2.4F, 2.4F),
                PartPose.ZERO);
        rightArmor.addOrReplaceChild("plate",
                CubeListBuilder.create().texOffs(64, 72)
                        .addBox(-14.0F, -2.25F, -2.25F, 14.0F, 4.5F, 4.5F),
                PartPose.ZERO);

        PartDefinition leftArmor = leftFront.addOrReplaceChild("armor", CubeListBuilder.create(),
                PartPose.offsetAndRotation(13.0F, 0.0F, 0.0F, 0.0F, 0.0F, FORELEG_ARM_ROLL));
        leftArmor.addOrReplaceChild("flesh",
                CubeListBuilder.create().texOffs(0, 16).mirror()
                        .addBox(-0.5F, -1.2F, -1.2F, 13.5F, 2.4F, 2.4F),
                PartPose.ZERO);
        leftArmor.addOrReplaceChild("plate",
                CubeListBuilder.create().texOffs(64, 72).mirror()
                        .addBox(-0.5F, -2.25F, -2.25F, 14.0F, 4.5F, 4.5F),
                PartPose.ZERO);

        // The movable joint carries a shell of its own, with the very same look as the armoured arm.
        // It shares the armour health of the front leg, so a hit on the joint or on the arm wears the
        // same pool down and both turn bare together.
        rightFront.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(64, 72)
                        .addBox(-13.0F, -2.25F, -2.25F, 14.0F, 4.5F, 4.5F),
                PartPose.ZERO);
        leftFront.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(64, 72).mirror()
                        .addBox(-0.5F, -2.25F, -2.25F, 14.0F, 4.5F, 4.5F),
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
        this.rightPlate.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_RIGHT);
        this.leftPlate.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_LEFT);
        this.rightJointShell.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_RIGHT);
        this.leftJointShell.visible = entity.isArmorIntact(GuardSpiderPart.FRONT_LEG_LEFT);

        for (Map.Entry<GuardSpiderPart, ModelPart> entry : this.legArmors.entrySet())
        {
            entry.getValue().visible = entity.isArmorIntact(entry.getKey());
        }

        // The bent foreleg keeps its inverted V at all times: the short shin rises and the armoured
        // arm hangs from the knee, reaching as far out as the original straight leg so the foot keeps
        // its old spot. The whole V is already swung forward, so it never sits behind the body.
        // Guarding straightens it: the shin swings up and the armoured arm hangs straight down in
        // front of the head, like the long white stripe of the blade. The blade spider keeps the
        // vanilla pose.
        float guard = this.updateGuard(entity);
        if (entity.canGuardFace())
        {
            float strike = 1.0F - this.attackTime * 0.3F;
            // The whole leg swings forward by yaw alone: a vertical arm is not affected by yaw, so the
            // knee moves in front of the head while the armoured leg simply drops to vertical with a
            // small roll. Nothing rotates through the body any more.
            float yaw = (GUARD_FORWARD_YAW + GUARD_EXTRA_YAW * guard) * strike;
            float knee = (FORELEG_KNEE_ROLL + GUARD_KNEE_LIFT * guard) * strike;
            float straighten = GUARD_ARM_STRAIGHTEN * guard * strike;
            this.rightFrontLeg.yRot = -yaw;
            this.leftFrontLeg.yRot = yaw;
            this.rightFrontLeg.zRot = knee;
            this.leftFrontLeg.zRot = -knee;
            this.rightArmor.zRot = -FORELEG_ARM_ROLL - straighten;
            this.leftArmor.zRot = FORELEG_ARM_ROLL + straighten;
            // The roll above is a pitch once the leg is yawed to the front, it only moves the plate up
            // and down. The side to side tilt towards the middle of the head is the yaw of the plate.
            float tilt = GUARD_ARM_TILT * guard * strike;
            this.rightArmor.yRot = -tilt;
            this.leftArmor.yRot = tilt;
        }

        // The head tucks down behind the shields.
        this.head.xRot += 0.22F * guard;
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
