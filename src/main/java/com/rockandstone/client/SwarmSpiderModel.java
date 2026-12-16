package com.rockandstone.client;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;

/**
 * Spider model whose front legs act as arms: they are raised once a hostile target comes within four
 * blocks while the spider is not above it, and swing back down while the spider attacks.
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
        // A spider that is higher than its target keeps the vanilla pose.
        boolean atOrBelowTarget = target != null && target.getY() >= entity.getY() - SAME_LEVEL_TOLERANCE;
        float raised = this.updateRaise(entity, inRange && atOrBelowTarget);

        // Attacking swings the raised arms back down to their resting pose.
        float angle = RAISE_ANGLE * raised * (1.0F - this.attackTime);
        this.rightArm.zRot += angle;
        this.leftArm.zRot -= angle;
    }

    /**
     * The attack target is not synced to the client, so the renderer falls back to the closest player,
     * which is what a spider actually hunts. Creative and spectator players are never hunted, so they
     * must not make a spider raise its arms either.
     */
    private LivingEntity trackedTarget(T entity)
    {
        LivingEntity target = entity.getTarget();
        if (target != null)
        {
            return target;
        }

        Player player = entity.level().getNearestPlayer(entity, RAISE_RANGE);
        if (player == null || player.isCreative() || player.isSpectator())
        {
            return null;
        }
        return player;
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
