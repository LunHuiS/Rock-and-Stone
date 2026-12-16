package com.rockandstone.entity;

import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

/**
 * Blade spider, the fast variant of the swarm.
 * <p>
 * It shares the armour system of the {@link GuardSpider}: thorax, abdomen and the six regular legs
 * carry a basic fur covered armour that halves a hit and breaks in one hit, taking the fur with it.
 * The two front legs are blades instead of sleeves: their armour can never be broken, a hit that
 * lands on a blade is simply halved forever, and their white fur stays as well. There is no sleeve
 * pool, so the halved damage always reaches the body.
 * <p>
 * Head and chassis carry no fur and no armour, exactly like the guard.
 */
public class BladeSpider extends GuardSpider
{
    /** Health of the blade, rounded down from 1.4 times the vanilla spider's sixteen points. */
    private static final double MAX_HEALTH = 22.0D;

    /** Armour of the blade, 1.4 times the single armour point of a vanilla spider. */
    private static final double BASE_ARMOR = 1.0D * 1.4D;

    /** Attack of the blade, 2.5 times the vanilla spider's attack. */
    private static final double BASE_ATTACK_DAMAGE = VANILLA_ATTACK_DAMAGE * 2.5D;

    /** The blade is lighter and faster than the vanilla spider. */
    public static final double SPEED_FACTOR = 1.25D;

    /** Every successful hit slows the victim: amplifier two is Slowness III, for five seconds. */
    private static final int SLOW_EFFECT_AMPLIFIER = 2;
    private static final int SLOW_EFFECT_DURATION_TICKS = 100;

    public BladeSpider(EntityType<? extends BladeSpider> type, Level level)
    {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes()
    {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE)
                .add(Attributes.MOVEMENT_SPEED, BASE_SPEED * SPEED_FACTOR)
                .add(Attributes.ARMOR, BASE_ARMOR);
    }

    /**
     * Every landed hit leaves Slowness III on the victim for five seconds, the signature move of the
     * blade. The slow is applied only after the attack actually connected.
     */
    @Override
    public boolean doHurtTarget(Entity target)
    {
        boolean hit = this.hurtWithCompensatedDamage(target);
        if (hit && target instanceof LivingEntity living)
        {
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    SLOW_EFFECT_DURATION_TICKS, SLOW_EFFECT_AMPLIFIER), this);
        }
        return hit;
    }

    /**
     * Easy mode reduces player damage to {@code raw / 2 + 1}. Compensate this one attack so the
     * blade's final damage is exactly 2.5 times the vanilla spider's on every difficulty: 5 / 5 / 7.5
     * on Easy / Normal / Hard. Attribute modifiers and weapon enchantments are included in the
     * calculation, and the attribute base value is restored immediately afterwards.
     */
    private boolean hurtWithCompensatedDamage(Entity target)
    {
        if (this.level().getDifficulty() != Difficulty.EASY || !(target instanceof Player player))
        {
            return super.doHurtTarget(target);
        }

        AttributeInstance attack = this.getAttribute(Attributes.ATTACK_DAMAGE);
        double normalDamage = this.getAttributeValue(Attributes.ATTACK_DAMAGE)
                + EnchantmentHelper.getDamageBonus(this.getMainHandItem(), player.getMobType());
        if (normalDamage <= 2.0D)
        {
            return super.doHurtTarget(target);
        }

        double baseDamage = attack.getBaseValue();
        attack.setBaseValue(baseDamage + normalDamage - 2.0D);
        try
        {
            return super.doHurtTarget(target);
        }
        finally
        {
            attack.setBaseValue(baseDamage);
        }
    }

    @Override
    protected double baseArmor()
    {
        return BASE_ARMOR;
    }

    /**
     * The blade has no face guard: its front legs are weapons, so it never folds them up to block.
     */
    @Override
    public boolean canGuardFace()
    {
        return false;
    }

    /**
     * Blades have no armour pool: a blade never tears, so a hit on it is simply halved forever and the
     * halved damage always reaches the body.
     */
    @Override
    public boolean usesFrontLegArmorPool()
    {
        return false;
    }

    /**
     * Not even an explosion strips a blade, only the fur of the breakable parts is torn off.
     */
    @Override
    public void breakArmor(GuardSpiderPart part)
    {
        if (part.isFrontLeg())
        {
            return;
        }
        super.breakArmor(part);
    }
}
