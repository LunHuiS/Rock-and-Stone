package com.rockandstone.entity;

import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Guard spider, the heavy variant of the swarm.
 * <p>
 * It uses the same AI, movement and hitbox as the vanilla spider and only adds armour on top: thick
 * shells over thorax and abdomen, heavy black sleeves over the front legs and thin plates over the
 * remaining six legs. While a part still carries its armour a hit on it is halved; breaking the armour
 * costs a little of the armour attribute and throws chitin debris, so a guard becomes easier to kill
 * the more of its plating the player breaks off. The front sleeves are the only armour with health:
 * they soak up eight points of (already halved) damage, and while a sleeve still has health the body
 * behind it takes nothing. Only damage beyond the remaining sleeve health reaches the body; once the
 * sleeve is used up it tears and loses its damage reduction.
 * <p>
 * Taking any damage triggers the face guard: both front legs fold up in front of the face, the guard
 * walks at half speed and stops charging, and every hit that lands on the bare face is taken by the
 * front leg of the struck side instead. The skill lasts five seconds and can only trigger again after
 * five seconds.
 * <p>
 * The armour state is a bit mask in the synced entity data, the model hides exactly the plates that
 * were broken. Shells never grow back.
 */
public class GuardSpider extends Spider
{
    /** Share of a hit that reaches the body while the struck part still carries its armour. */
    public static final float ARMOR_DAMAGE_MULTIPLIER = 0.5F;

    /** Armour health of a front leg sleeve, counted in damage taken after the cut. */
    private static final float FRONT_LEG_ARMOR_HEALTH = 8.0F;

    /** Ticks the face guard stays up before it ends. */
    private static final int GUARD_DURATION_TICKS = 100;

    /** Ticks before the face guard can be triggered again, counted from the end of the skill. */
    private static final int GUARD_COOLDOWN_TICKS = 100;

    /** Halves the movement speed while the front legs shield the face. */
    private static final UUID GUARD_SPEED_MODIFIER_ID = UUID.fromString("8b1d4f6e-3a2c-4f7b-9d61-2c5e8a0b4d17");

    private static final AttributeModifier GUARD_SPEED_MODIFIER = new AttributeModifier(
            GUARD_SPEED_MODIFIER_ID, "Face guard", -0.5D, AttributeModifier.Operation.MULTIPLY_TOTAL);

    /** Armour the guard starts with, so a reloaded spider can rebuild its current value. */
    private static final double BASE_ARMOR = 2.5D;

    private static final EntityDataAccessor<Integer> DATA_ARMOR_MASK =
            SynchedEntityData.defineId(GuardSpider.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Boolean> DATA_GUARDING =
            SynchedEntityData.defineId(GuardSpider.class, EntityDataSerializers.BOOLEAN);

    private static final String ARMOR_MASK_TAG = "GuardArmorMask";
    private static final String RIGHT_FRONT_LEG_DAMAGE_TAG = "GuardRightFrontLegDamage";
    private static final String LEFT_FRONT_LEG_DAMAGE_TAG = "GuardLeftFrontLegDamage";
    private static final Vector3f SHELL_PARTICLE_COLOR = new Vector3f(0.27F, 0.19F, 0.11F);
    private static final Vector3f FLESH_PARTICLE_COLOR = new Vector3f(0.85F, 0.79F, 0.45F);
    private static final float SHELL_PARTICLE_SCALE = 1.1F;
    private static final float FLESH_PARTICLE_SCALE = 0.8F;

    /** Damage each front leg has soaked up, index 0 is the right leg. */
    private final float[] frontLegDamage = new float[2];

    /** Ticks the face guard is still raised, zero when it is down. */
    private int guardTicks;

    /** Ticks until the face guard may be raised again. */
    private int guardCooldown;

    public GuardSpider(EntityType<? extends GuardSpider> type, Level level)
    {
        super(type, level);
    }

    /**
     * Vanilla spider movement speed. It is the baseline of every spider of this mod: change it here
     * and all scaled speeds follow.
     */
    public static final double BASE_SPEED = 0.3D;

    /** Vanilla spider attack damage before the player's difficulty scaling is applied. */
    public static final double VANILLA_ATTACK_DAMAGE = 2.0D;

    /** The guard is heavier and slower than the vanilla spider. */
    public static final double SPEED_FACTOR = 0.75D;

    public static AttributeSupplier.Builder createAttributes()
    {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.ATTACK_DAMAGE, VANILLA_ATTACK_DAMAGE)
                .add(Attributes.MOVEMENT_SPEED, BASE_SPEED * SPEED_FACTOR)
                .add(Attributes.ARMOR, BASE_ARMOR);
    }

    @Override
    protected void defineSynchedData()
    {
        super.defineSynchedData();
        this.entityData.define(DATA_ARMOR_MASK, 0);
        this.entityData.define(DATA_GUARDING, false);
    }

    @Override
    public void tick()
    {
        super.tick();
        if (this.level().isClientSide())
        {
            return;
        }

        if (this.guardCooldown > 0)
        {
            this.guardCooldown--;
        }
        if (this.guardTicks > 0 && --this.guardTicks <= 0)
        {
            this.stopFaceGuard();
        }
    }

    /**
     * @return {@code true} while the front legs are folded up in front of the face
     */
    public boolean isGuarding()
    {
        return this.entityData.get(DATA_GUARDING);
    }

    /**
     * Raises the face guard after taking a hit. The shield is a combat reflex, so the guard needs an
     * aggro target and is never raised against a creative or spectator player.
     */
    public void triggerFaceGuard(DamageSource source)
    {
        if (this.level().isClientSide() || this.guardTicks > 0 || this.guardCooldown > 0
                || !this.canGuardFace() || !this.hasAggro(source))
        {
            return;
        }

        this.guardTicks = GUARD_DURATION_TICKS;
        this.entityData.set(DATA_GUARDING, true);

        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(GUARD_SPEED_MODIFIER_ID) == null)
        {
            speed.addTransientModifier(GUARD_SPEED_MODIFIER);
        }
    }

    /**
     * @return {@code true} when the guard is fighting something, or was just attacked by a survival
     *         player, who is only assigned as the target after the hurt event has run
     */
    private boolean hasAggro(DamageSource source)
    {
        Entity attacker = source.getEntity();
        if (attacker instanceof Player player && (player.isCreative() || player.isSpectator()))
        {
            return false;
        }
        if (this.getTarget() != null)
        {
            return true;
        }
        return attacker instanceof Player player && player.isAlive();
    }

    /**
     * @return whether this spider has the face guard skill, the blade keeps its blades free instead
     */
    public boolean canGuardFace()
    {
        return true;
    }

    private void stopFaceGuard()
    {
        this.entityData.set(DATA_GUARDING, false);
        // The cooldown only starts once the shield is down, so the skill is unavailable for another
        // five seconds after it ends.
        this.guardCooldown = GUARD_COOLDOWN_TICKS;
        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null)
        {
            speed.removeModifier(GUARD_SPEED_MODIFIER_ID);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        tag.putInt(ARMOR_MASK_TAG, this.getArmorMask());
        tag.putFloat(RIGHT_FRONT_LEG_DAMAGE_TAG, this.frontLegDamage[0]);
        tag.putFloat(LEFT_FRONT_LEG_DAMAGE_TAG, this.frontLegDamage[1]);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        this.entityData.set(DATA_ARMOR_MASK, tag.getInt(ARMOR_MASK_TAG));
        this.frontLegDamage[0] = tag.getFloat(RIGHT_FRONT_LEG_DAMAGE_TAG);
        this.frontLegDamage[1] = tag.getFloat(LEFT_FRONT_LEG_DAMAGE_TAG);
        this.restoreArmor();
    }

    public int getArmorMask()
    {
        return this.entityData.get(DATA_ARMOR_MASK);
    }

    /**
     * @return {@code true} while the shell or plate of the part is still in place
     */
    public boolean isArmorIntact(GuardSpiderPart part)
    {
        return (this.getArmorMask() & part.mask()) == 0;
    }

    /**
     * Strips the armour of one part: the plate disappears, the armour attribute drops and the broken
     * chitin is thrown off the body.
     */
    public void breakArmor(GuardSpiderPart part)
    {
        if (part.armor() == GuardSpiderPart.Armor.NONE || !this.isArmorIntact(part))
        {
            return;
        }

        this.entityData.set(DATA_ARMOR_MASK, this.getArmorMask() | part.mask());
        this.reduceArmor(part.armor().armorCost());
        this.spawnShellDebris(part);
    }

    /**
     * @return damage the sleeve of one front leg can still soak up, counted after the armour cut
     */
    public float frontLegArmorHealth(GuardSpiderPart part)
    {
        int index = part == GuardSpiderPart.FRONT_LEG_LEFT ? 1 : 0;
        return Math.max(0.0F, FRONT_LEG_ARMOR_HEALTH - this.frontLegDamage[index]);
    }

    /**
     * Lets the sleeve of a front leg take the whole hit. While the sleeve still has armour health the
     * body is untouched; only damage beyond the remaining health reaches it. The sleeve tears once its
     * health is used up and loses its damage reduction with it.
     *
     * @param damage damage of the hit, already cut by {@link #ARMOR_DAMAGE_MULTIPLIER}
     * @return damage that overflows onto the body
     */
    public float absorbFrontLegDamage(GuardSpiderPart part, float damage)
    {
        int index = part == GuardSpiderPart.FRONT_LEG_LEFT ? 1 : 0;
        float absorbed = Math.min(this.frontLegArmorHealth(part), Math.max(0.0F, damage));
        this.frontLegDamage[index] += absorbed;
        if (this.frontLegArmorHealth(part) <= 1.0E-4F)
        {
            this.breakArmor(part);
        }
        return Math.max(0.0F, damage - absorbed);
    }

    /**
     * @return whether the front legs have a breakable sleeve that soaks up damage before the body
     */
    public boolean usesFrontLegArmorPool()
    {
        return true;
    }

    private void reduceArmor(float cost)
    {
        if (cost <= 0.0F)
        {
            return;
        }
        AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
        if (armor != null)
        {
            armor.setBaseValue(Math.max(0.0D, armor.getBaseValue() - cost));
        }
    }

    /**
     * The attribute value itself is not part of the save data, it is derived from the broken parts, so
     * a guard reloaded from disk keeps its reduced armour.
     */
    private void restoreArmor()
    {
        double broken = 0.0D;
        for (GuardSpiderPart part : GuardSpiderPart.values())
        {
            if (!this.isArmorIntact(part))
            {
                broken += part.armor().armorCost();
            }
        }

        AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
        if (armor != null)
        {
            armor.setBaseValue(Math.max(0.0D, this.baseArmor() - broken));
        }
    }

    /**
     * Armour this spider starts with. Variants such as the blade spider have their own value, the
     * armour restored after a reload has to use it as well.
     */
    protected double baseArmor()
    {
        return BASE_ARMOR;
    }

    /**
     * Throws a short burst of chitin and sparks where an armoured front leg took a hit. While the
     * shield is up the burst sits on the arm in front of the head, so a hit on the face reads as a hit
     * on the arm that caught it.
     */
    public void spawnFrontLegHitEffect(GuardSpiderPart part)
    {
        if (!(this.level() instanceof ServerLevel level))
        {
            return;
        }

        Vec3 center = this.isGuarding()
                ? GuardSpiderHitbox.guardingArmCenter(this, part)
                : GuardSpiderHitbox.center(this, part);
        level.sendParticles(new DustParticleOptions(SHELL_PARTICLE_COLOR, SHELL_PARTICLE_SCALE),
                center.x, center.y, center.z, 8, 0.16D, 0.16D, 0.16D, 0.02D);
        level.sendParticles(ParticleTypes.CRIT,
                center.x, center.y, center.z, 4, 0.12D, 0.12D, 0.12D, 0.0D);
    }

    private void spawnShellDebris(GuardSpiderPart part)
    {
        if (!(this.level() instanceof ServerLevel level))
        {
            return;
        }

        Vec3 center = GuardSpiderHitbox.center(this, part);
        level.sendParticles(new DustParticleOptions(SHELL_PARTICLE_COLOR, SHELL_PARTICLE_SCALE),
                center.x, center.y, center.z, 12, 0.25D, 0.2D, 0.25D, 0.12D);
        level.sendParticles(new DustParticleOptions(FLESH_PARTICLE_COLOR, FLESH_PARTICLE_SCALE),
                center.x, center.y, center.z, 6, 0.2D, 0.2D, 0.2D, 0.08D);
    }
}
