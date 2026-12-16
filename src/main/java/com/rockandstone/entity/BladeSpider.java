package com.rockandstone.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/**
 * Blade spider, the fast variant of the swarm.
 * <p>
 * It shares the armour system of the {@link GuardSpider}: thorax, abdomen and the six regular legs
 * carry a basic fur covered armour that halves a hit and breaks in one hit, taking the fur with it.
 * The two front legs are blades instead of sleeves: their armour can never be broken, a hit that
 * lands on a blade is simply halved forever, and their white fur stays as well.
 * <p>
 * Head and chassis carry no fur and no armour, exactly like the guard.
 */
public class BladeSpider extends GuardSpider
{
    /** Health of the blade, 1.4 times the sixteen points of a vanilla spider. */
    private static final double MAX_HEALTH = 16.0D * 1.4D;

    /** Armour of the blade, 1.4 times the single armour point of a vanilla spider. */
    private static final double BASE_ARMOR = 1.0D * 1.4D;

    /** The blade is lighter and faster than the vanilla spider. */
    public static final double SPEED_FACTOR = 1.25D;

    public BladeSpider(EntityType<? extends BladeSpider> type, Level level)
    {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes()
    {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, BASE_SPEED * SPEED_FACTOR)
                .add(Attributes.ARMOR, BASE_ARMOR);
    }

    @Override
    protected double baseArmor()
    {
        return BASE_ARMOR;
    }

    /**
     * Blades have no armour health, the damage reduction of a front leg never wears off.
     */
    @Override
    public void accumulateFrontLegDamage(GuardSpiderPart part, float damage)
    {
        // Intentionally empty: an unbreakable blade does not track damage.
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
