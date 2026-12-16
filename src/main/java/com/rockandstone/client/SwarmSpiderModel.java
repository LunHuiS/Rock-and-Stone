package com.rockandstone.client;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.phys.AABB;

/**
 * Spider model whose front legs act as arms: they are raised once a hostile target comes within four
 * blocks and swing back down while the spider attacks.
 * <p>
 * The front legs of the vanilla model point sideways, so rotating them around their local Z axis by
 * ninety degrees makes them stand up like raised arms.
 */
public class SwarmSpiderModel<T extends Spider> extends SpiderModel<T>
{
    /** Distance at which the front legs are raised. */
    private static final double RAISE_RANGE = 4.0D;

    /** Distance at which the front legs are raised, squared. */
    private static final double RAISE_RANGE_SQR = RAISE_RANGE * RAISE_RANGE;

    /** Raise angle in radians (ninety degrees). */
    private static final float RAISE_ANGLE = (float) Math.PI / 2.0F;

    /** How fast the raise amount changes per frame, so the arms lift smoothly. */
    private static final float RAISE_STEP = 0.2F;

    /** Upper bound of tracked spiders, only there to keep the cache small. */
    private static final int MAX_TRACKED = 512;

    /** Height difference below which the target counts as being on the same level as the spider. */
    private static final double SAME_LEVEL_TOLERANCE = 0.25D;

    /** Probe distance used to detect the block above the hitbox. */
    private static final double CONTACT_OFFSET = 0.08D;

    private static final String RIGHT_FRONT_LEG = "right_front_leg";
    private static final String LEFT_FRONT_LEG = "left_front_leg";

    private final ModelPart rightArm;
    private final ModelPart leftArm;

    /** Raise amount (0 = lowered, 1 = raised) per entity, so the transition is smooth. */
    private final Int2FloatOpenHashMap raiseAmounts = new Int2FloatOpenHashMap();

    public SwarmSpiderModel(ModelPart root)
    {
        super(root);
        this.rightArm = root.hasChild(RIGHT_FRONT_LEG) ? root.getChild(RIGHT_FRONT_LEG) : null;
        this.leftArm = root.hasChild(LEFT_FRONT_LEG) ? root.getChild(LEFT_FRONT_LEG) : null;
    }

    @Override
    public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch)
    {
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        if (this.rightArm == null || this.leftArm == null)
        {
            return;
        }

        LivingEntity target = this.trackedTarget(entity);
        boolean inRange = target != null && entity.distanceToSqr(target) <= RAISE_RANGE_SQR;
        float raised = this.updateRaise(entity, inRange);

        // The arms point towards the target along the world Y axis: up while the target is level with
        // or above the spider, down while the spider is higher, e.g. hanging from a ceiling.
        float up = target == null ? 1.0F : verticalSign(entity, target);

        // Attacking swings the raised arms back down to their resting pose.
        float angle = RAISE_ANGLE * raised * up * (1.0F - this.attackTime);
        this.rightArm.zRot += angle;
        this.leftArm.zRot -= angle;
    }

    /**
     * The attack target is not synced to the client, so the renderer falls back to the closest player,
     * which is what a spider actually hunts.
     */
    private LivingEntity trackedTarget(T entity)
    {
        LivingEntity target = entity.getTarget();
        if (target != null)
        {
            return target;
        }
        return entity.level().getNearestPlayer(entity, RAISE_RANGE);
    }

    /**
     * @return {@code 1} when the arms have to point up along the world Y axis, {@code -1} for down,
     * converted into model space (the model is rendered upside down while crawling on a ceiling)
     */
    private static float verticalSign(Spider entity, LivingEntity target)
    {
        float world = target.getY() >= entity.getY() - SAME_LEVEL_TOLERANCE ? 1.0F : -1.0F;
        return isUpsideDown(entity) ? -world : world;
    }

    private static boolean isUpsideDown(Spider entity)
    {
        if (!entity.isNoGravity())
        {
            return false;
        }
        AABB probe = entity.getBoundingBox().move(0.0D, CONTACT_OFFSET, 0.0D);
        return entity.level().getBlockCollisions(entity, probe).iterator().hasNext();
    }

    private float updateRaise(T entity, boolean inRange)
    {
        if (this.raiseAmounts.size() > MAX_TRACKED)
        {
            this.raiseAmounts.clear();
        }

        int id = entity.getId();
        float current = this.raiseAmounts.getOrDefault(id, 0.0F);
        current = Mth.approach(current, inRange ? 1.0F : 0.0F, RAISE_STEP);
        this.raiseAmounts.put(id, current);
        return current;
    }
}
