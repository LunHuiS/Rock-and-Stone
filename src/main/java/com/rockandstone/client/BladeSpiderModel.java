package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.BladeSpider;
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
 * Spider model of the blade spider: the vanilla chassis, a white cross on the abdomen, a bristled
 * stripe running towards the thorax, a white rear face and two long blades instead of front legs.
 * <p>
 * The six regular legs carry no white and no fur. The white parts sit in children named exactly like
 * the armour of the {@link GuardSpiderModel}, so the inherited animation hides them as soon as the
 * armour of their part breaks and uncovers the yellow flesh underneath. The blades and their fur live
 * on the unbreakable front legs and therefore never disappear.
 */
public class BladeSpiderModel<T extends BladeSpider> extends GuardSpiderModel<T>
{
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "blade_spider"), "main");

    private final Map<GuardSpiderPart, ModelPart> legFlesh = new EnumMap<>(GuardSpiderPart.class);

    public BladeSpiderModel(ModelPart root)
    {
        super(root);

        this.legFlesh.put(GuardSpiderPart.MIDDLE_FRONT_LEG_RIGHT,
                root.getChild("right_middle_front_leg").getChild("flesh"));
        this.legFlesh.put(GuardSpiderPart.MIDDLE_FRONT_LEG_LEFT,
                root.getChild("left_middle_front_leg").getChild("flesh"));
        this.legFlesh.put(GuardSpiderPart.MIDDLE_HIND_LEG_RIGHT,
                root.getChild("right_middle_hind_leg").getChild("flesh"));
        this.legFlesh.put(GuardSpiderPart.MIDDLE_HIND_LEG_LEFT,
                root.getChild("left_middle_hind_leg").getChild("flesh"));
        this.legFlesh.put(GuardSpiderPart.HIND_LEG_RIGHT,
                root.getChild("right_hind_leg").getChild("flesh"));
        this.legFlesh.put(GuardSpiderPart.HIND_LEG_LEFT,
                root.getChild("left_hind_leg").getChild("flesh"));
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

        // Dark chitin hides the full flesh bodies until the shell and its white fur break together.
        PartDefinition bodyShell = body0.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(0, 32)
                        .addBox(-3.25F, -3.25F, -3.25F, 6.5F, 6.5F, 6.5F),
                PartPose.ZERO);
        bodyShell.addOrReplaceChild("fur", thoraxFur(), PartPose.ZERO);
        PartDefinition abdomenShell = body1.addOrReplaceChild("shell",
                CubeListBuilder.create().texOffs(64, 24)
                        .addBox(-5.25F, -4.25F, -6.25F, 10.5F, 8.5F, 12.5F),
                PartPose.ZERO);
        abdomenShell.addOrReplaceChild("fur", abdomenFur(), PartPose.ZERO);

        // The six regular legs carry no white and no fur at all. Their thin plate has no visual of its
        // own, the empty armor child only keeps the inherited hide-on-break lookup working. Once the
        // plate is broken the plain flesh sleeve below appears and covers the dark chitin leg.
        CubeListBuilder rightFlesh = CubeListBuilder.create().texOffs(0, 46)
                .addBox(-15.0F, -1.15F, -1.15F, 16.0F, 2.3F, 2.3F);
        CubeListBuilder leftFlesh = CubeListBuilder.create().texOffs(0, 46).mirror()
                .addBox(-1.0F, -1.15F, -1.15F, 16.0F, 2.3F, 2.3F);

        addLegFlesh(rightMiddleFront, rightFlesh);
        addLegFlesh(rightMiddleHind, rightFlesh);
        addLegFlesh(rightHind, rightFlesh);
        addLegFlesh(leftMiddleFront, leftFlesh);
        addLegFlesh(leftMiddleHind, leftFlesh);
        addLegFlesh(leftHind, leftFlesh);

        blade(rightFront, -1.0F);
        blade(leftFront, 1.0F);

        return LayerDefinition.create(mesh, 128, 128);
    }

    /**
     * Adds the armoured and the hidden flesh layer of one regular leg.
     */
    private static void addLegFlesh(PartDefinition leg, CubeListBuilder flesh)
    {
        leg.addOrReplaceChild("armor", CubeListBuilder.create(), PartPose.ZERO);
        leg.addOrReplaceChild("flesh", flesh, PartPose.ZERO);
    }

    @Override
    public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch)
    {
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        for (Map.Entry<GuardSpiderPart, ModelPart> entry : this.legFlesh.entrySet())
        {
            entry.getValue().visible = !entity.isArmorIntact(entry.getKey());
        }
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

        // The blade has no breakable plate, but the shared guard model expects the part.
        armor.addOrReplaceChild("plate", CubeListBuilder.create(), PartPose.ZERO);
        // Same for the joint shell: a blade is unbreakable, so the shell is never drawn.
        leg.addOrReplaceChild("shell", CubeListBuilder.create(), PartPose.ZERO);
    }

    /** The thorax continues the abdomen's longitudinal stripe and its bristles, without a crossbar. */
    private static CubeListBuilder thoraxFur()
    {
        CubeListBuilder fur = CubeListBuilder.create().texOffs(0, 64);
        fur.addBox(-1.0F, -3.5F, -4.0F, 2.0F, 0.5F, 8.0F);
        spike(fur, -1.0F, -3.5F, -3.0F, 2.0F, 2.5F);
        spike(fur, -1.0F, -3.5F, 0.0F, 2.0F, 3.0F);
        return fur;
    }

    /**
     * A white cross on top of the abdomen and a fully white rear face. Only the longitudinal arm
     * carries bristles; the rest of the abdomen stays flat. The transverse arm is the shorter one and
     * wraps down both side faces, stopping well above the belly.
     */
    private static CubeListBuilder abdomenFur()
    {
        CubeListBuilder fur = CubeListBuilder.create().texOffs(0, 64);
        fur.addBox(-1.0F, -4.5F, -6.5F, 2.0F, 0.5F, 13.0F);
        fur.addBox(-5.5F, -4.5F, -1.0F, 4.5F, 0.5F, 2.0F);
        fur.addBox(1.0F, -4.5F, -1.0F, 4.5F, 0.5F, 2.0F);
        fur.addBox(-5.75F, -4.5F, -1.0F, 0.5F, 4.0F, 2.0F);
        fur.addBox(5.25F, -4.5F, -1.0F, 0.5F, 4.0F, 2.0F);
        fur.addBox(-5.5F, -4.5F, 5.5F, 11.0F, 9.0F, 1.0F);
        spike(fur, -1.0F, -4.5F, -5.0F, 2.0F, 2.5F);
        spike(fur, -1.0F, -4.5F, -1.0F, 2.0F, 3.0F);
        spike(fur, -1.0F, -4.5F, 3.0F, 2.0F, 2.5F);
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
