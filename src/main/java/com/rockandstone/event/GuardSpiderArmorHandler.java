package com.rockandstone.event;

import com.rockandstone.entity.GuardSpider;
import com.rockandstone.entity.GuardSpiderHitbox;
import com.rockandstone.entity.GuardSpiderPart;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Resolves which part of a guard spider a hit struck and applies the armour rules:
 * <ul>
 *     <li>front legs are health based armour, most of the damage is absorbed until the sleeve breaks,</li>
 *     <li>thorax and abdomen shells and the leg plates break in a single hit and cost armour,</li>
 *     <li>an explosion hits every box inside its range, so it strips the whole plating at once.</li>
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
        if (source.is(DamageTypeTags.IS_EXPLOSION))
        {
            for (GuardSpiderPart part : GuardSpiderPart.values())
            {
                spider.breakArmor(part);
            }
            return;
        }

        GuardSpiderPart part = GuardSpiderHitbox.pick(spider, source);
        if (part == null || !spider.isArmorIntact(part))
        {
            return;
        }

        if (part.isFrontLeg())
        {
            event.setAmount(spider.absorbWithFrontLeg(part, amount));
        }
        else
        {
            spider.breakArmor(part);
        }
    }
}
