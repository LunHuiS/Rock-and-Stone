package com.rockandstone.event;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Spider;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Elite spiders: one quarter of the randomly spawned spiders carries a permanent potion effect.
 * <p>
 * Every effect level is its own entry with the same weight, so a level three spider is as likely as a
 * level one spider of the same effect.
 * <p>
 * Only random spawns are affected. Spawn eggs do go through {@code finalizeSpawn} but with their own
 * spawn type, and the swarm rolls the trait itself inside {@code SwarmSpawner}.
 */
public final class EliteSpiderTrait
{
    /** Share of the randomly spawned spiders that becomes elite. */
    private static final float ELITE_CHANCE = 0.25F;

    /** Flat weight table, one entry per effect and level. */
    private static final List<EliteEffect> EFFECTS = List.of(
            new EliteEffect(MobEffects.MOVEMENT_SPEED, 0),
            new EliteEffect(MobEffects.MOVEMENT_SPEED, 1),
            new EliteEffect(MobEffects.MOVEMENT_SPEED, 2),
            new EliteEffect(MobEffects.DAMAGE_RESISTANCE, 0),
            new EliteEffect(MobEffects.DAMAGE_RESISTANCE, 1),
            new EliteEffect(MobEffects.DAMAGE_RESISTANCE, 2),
            new EliteEffect(MobEffects.INVISIBILITY, 0),
            new EliteEffect(MobEffects.DAMAGE_BOOST, 0),
            new EliteEffect(MobEffects.DAMAGE_BOOST, 1),
            new EliteEffect(MobEffects.DAMAGE_BOOST, 2),
            new EliteEffect(MobEffects.REGENERATION, 0),
            new EliteEffect(MobEffects.REGENERATION, 1),
            new EliteEffect(MobEffects.REGENERATION, 2),
            new EliteEffect(MobEffects.ABSORPTION, 0),
            new EliteEffect(MobEffects.ABSORPTION, 1),
            new EliteEffect(MobEffects.ABSORPTION, 2));

    private EliteSpiderTrait()
    {
    }

    @SubscribeEvent
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event)
    {
        if (!(event.getEntity() instanceof Spider spider) || !isRandomSpawn(event.getSpawnType()))
        {
            return;
        }
        ServerLevel level = event.getLevel().getLevel();
        tryMakeElite(spider, level.getRandom());
    }

    /**
     * Rolls the elite trait for one spider. The effect lasts forever and is not visible, so an
     * invisible elite is really invisible and no particle cloud gives it away.
     */
    public static void tryMakeElite(Spider spider, RandomSource random)
    {
        if (random.nextFloat() >= ELITE_CHANCE)
        {
            return;
        }

        EliteEffect pick = EFFECTS.get(random.nextInt(EFFECTS.size()));
        spider.addEffect(new MobEffectInstance(pick.effect(), MobEffectInstance.INFINITE_DURATION,
                pick.amplifier(), false, false, true));
    }

    private static boolean isRandomSpawn(MobSpawnType type)
    {
        return type == MobSpawnType.NATURAL
                || type == MobSpawnType.CHUNK_GENERATION
                || type == MobSpawnType.SPAWNER
                || type == MobSpawnType.STRUCTURE;
    }

    private record EliteEffect(MobEffect effect, int amplifier)
    {
    }
}
