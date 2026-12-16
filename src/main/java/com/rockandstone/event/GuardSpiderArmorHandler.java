package com.rockandstone.event;

import com.rockandstone.entity.GuardSpider;
import com.rockandstone.entity.GuardSpiderHitbox;
import com.rockandstone.entity.GuardSpiderPart;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Resolves which part of a guard spider a hit struck and applies the armour rules:
 * <ul>
 *     <li>a hit on a part that still carries its armour is halved,</li>
 *     <li>shells and leg plates break in a single hit,</li>
 *     <li>front leg sleeves have eight points of armour health and only tear once that is gone,</li>
 *     <li>every broken piece costs armour, the guard gets squishier the more it loses,</li>
 *     <li>an explosion hits every box inside its range, so it strips the whole plating at once and is
 *     halved a single time.</li>
 * </ul>
 * Damage without a direction, e.g. fire or poison, is left alone.
 */
public final class GuardSpiderArmorHandler
{
    private GuardSpiderArmorHandler()
    {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event)
    {
        if (!(event.getEntity() instanceof GuardSpider spider) || spider.level().isClientSide())
        {
            return;
        }

        float amount = event.getAmount();
        if (amount <= 0.0F)
        {
            return;
        }

        DamageSource source = event.getSource();
        // A hit answered while the guard has aggro makes it raise its front legs, if the skill is ready.
        spider.triggerFaceGuard(source);

        if (source.is(DamageTypeTags.IS_EXPLOSION))
        {
            boolean armored = false;
            for (GuardSpiderPart part : GuardSpiderPart.values())
            {
                if (part.armor() != GuardSpiderPart.Armor.NONE && spider.isArmorIntact(part))
                {
                    armored = true;
                }
            }
            for (GuardSpiderPart part : GuardSpiderPart.values())
            {
                spider.breakArmor(part);
            }
            if (armored)
            {
                event.setAmount(amount * GuardSpider.ARMOR_DAMAGE_MULTIPLIER);
            }
            return;
        }

        GuardSpiderPart part = GuardSpiderHitbox.pick(spider, source);
        if (part == null)
        {
            return;
        }

        // While the guard is up, a hit on the bare face is caught by the front leg of that side and
        // follows the sleeve rules from there: halved, soaked up, only the excess reaches the body.
        // Creative and spectator players bypass the shield completely.
        if (part == GuardSpiderPart.HEAD && spider.isGuarding() && !isUntouchablePlayer(source))
        {
            part = GuardSpiderHitbox.guardingLeg(spider, source);
        }

        // The head is the bare vanilla spider head: it carries no plating, so it takes the full hit
        // and never loses armour.
        if (part.armor() == GuardSpiderPart.Armor.NONE || !spider.isArmorIntact(part))
        {
            return;
        }

        float taken = amount * GuardSpider.ARMOR_DAMAGE_MULTIPLIER;
        if (part.isFrontLeg())
        {
            // A guard sleeve soaks the hit first: only the damage beyond its remaining armour health
            // reaches the body. A blade has no such pool, it just keeps the half damage forever.
            spider.spawnFrontLegHitEffect(part);
            event.setAmount(spider.usesFrontLegArmorPool()
                    ? spider.absorbFrontLegDamage(part, taken)
                    : taken);
            return;
        }

        event.setAmount(taken);
        spider.breakArmor(part);
    }

    /**
     * @return {@code true} for damage dealt by a creative or spectator player, which never interacts
     *         with the guard skill
     */
    private static boolean isUntouchablePlayer(DamageSource source)
    {
        return source.getEntity() instanceof Player player
                && (player.isCreative() || player.isSpectator());
    }
}
