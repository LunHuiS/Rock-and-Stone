package com.rockandstone.entity;

import net.minecraft.world.phys.AABB;

/**
 * Armoured body parts of the guard spider.
 * <p>
 * The boxes live in the coordinate space of the spider model, the same space the vanilla geometry is
 * built in: one unit is 1/16 block, +X points to the model right, +Y points down and +Z points to the
 * rear. {@link GuardSpiderHitbox} maps a world ray into this space, so the boxes never have to be
 * rotated by hand and always line up with the rendered model.
 */
public enum GuardSpiderPart
{
    /** Unarmoured head, a hit here always goes through. */
    HEAD(Armor.NONE, 0, new AABB(-4.0D, 11.0D, -11.0D, 4.0D, 19.0D, -3.0D)),

    /** Thorax, covered by the thick chest shell. */
    BODY(Armor.SHELL, 1 << 0, new AABB(-3.0D, 12.0D, -3.0D, 3.0D, 18.0D, 3.0D)),

    /** Abdomen, covered by the thick rear shell. */
    ABDOMEN(Armor.SHELL, 1 << 1, new AABB(-5.0D, 11.0D, 3.0D, 5.0D, 19.0D, 15.0D)),

    /** Front legs carry the health based armour, the heavy black sleeves of a guard. */
    FRONT_LEG_RIGHT(Armor.HEALTH, 1 << 2, new AABB(-19.0D, 14.0D, -2.0D, -3.0D, 16.0D, 0.0D)),
    FRONT_LEG_LEFT(Armor.HEALTH, 1 << 3, new AABB(3.0D, 14.0D, -2.0D, 19.0D, 16.0D, 0.0D)),

    /** The remaining six legs carry a single use plate. */
    MIDDLE_FRONT_LEG_RIGHT(Armor.PLATE, 1 << 4, new AABB(-19.0D, 14.0D, -1.0D, -3.0D, 16.0D, 1.0D)),
    MIDDLE_FRONT_LEG_LEFT(Armor.PLATE, 1 << 5, new AABB(3.0D, 14.0D, -1.0D, 19.0D, 16.0D, 1.0D)),
    MIDDLE_HIND_LEG_RIGHT(Armor.PLATE, 1 << 6, new AABB(-19.0D, 14.0D, 0.0D, -3.0D, 16.0D, 2.0D)),
    MIDDLE_HIND_LEG_LEFT(Armor.PLATE, 1 << 7, new AABB(3.0D, 14.0D, 0.0D, 19.0D, 16.0D, 2.0D)),
    HIND_LEG_RIGHT(Armor.PLATE, 1 << 8, new AABB(-19.0D, 14.0D, 1.0D, -3.0D, 16.0D, 3.0D)),
    HIND_LEG_LEFT(Armor.PLATE, 1 << 9, new AABB(3.0D, 14.0D, 1.0D, 19.0D, 16.0D, 3.0D));

    /**
     * Kind of protection a part carries.
     */
    public enum Armor
    {
        /** No protection at all. */
        NONE(0.0F),
        /** Thick shell over thorax and abdomen, breaks in one hit and costs one armour point. */
        SHELL(1.0F),
        /** Thin plate over a regular leg, breaks in one hit and costs half an armour point. */
        PLATE(0.5F),
        /** Absorbs most of the damage and only breaks once enough damage piled up. */
        HEALTH(0.0F);

        private final float armorCost;

        Armor(float armorCost)
        {
            this.armorCost = armorCost;
        }

        /**
         * @return how much of the armour attribute is lost when this protection breaks
         */
        public float armorCost()
        {
            return this.armorCost;
        }
    }

    private final Armor armor;
    private final int mask;
    private final AABB box;

    GuardSpiderPart(Armor armor, int mask, AABB box)
    {
        this.armor = armor;
        this.mask = mask;
        this.box = box;
    }

    public Armor armor()
    {
        return this.armor;
    }

    /**
     * @return bit that marks this part as stripped in the synced armour mask, 0 for unarmoured parts
     */
    public int mask()
    {
        return this.mask;
    }

    public AABB box()
    {
        return this.box;
    }

    public boolean isFrontLeg()
    {
        return this.armor == Armor.HEALTH;
    }
}
