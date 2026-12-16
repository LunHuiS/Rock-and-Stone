package com.rockandstone.entity;

import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Spider;

/**
 * Size classes of the swarm units. Everything that depends on how heavy a unit is lives here, so a
 * behaviour never has to test the concrete entity type again.
 * <p>
 * The two vanilla spiders are the only units so far: the cave spider is a small unit, the spider a
 * medium one. Heavier units only have to be added to this enum and every behaviour that reads a tier
 * follows automatically.
 */
public enum SwarmUnitTier
{
    /** Cave spiders: small, one block tall, and light enough to leap at their target. */
    SMALL(0.7F, true),

    /** Spiders: medium, too heavy to leap, they crawl along the block surface instead. */
    MEDIUM(1.0F, false);

    /** Scale applied to the vanilla model, so the visual size of a tier is defined in one place. */
    private final float modelScale;

    /** Whether the unit is allowed to jump at its target. */
    private final boolean leaps;

    SwarmUnitTier(float modelScale, boolean leaps)
    {
        this.modelScale = modelScale;
        this.leaps = leaps;
    }

    public float modelScale()
    {
        return this.modelScale;
    }

    public boolean leaps()
    {
        return this.leaps;
    }

    /**
     * @return the tier the given spider belongs to
     */
    public static SwarmUnitTier of(Spider spider)
    {
        return spider instanceof CaveSpider ? SMALL : MEDIUM;
    }
}
