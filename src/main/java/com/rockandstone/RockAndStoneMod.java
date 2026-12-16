package com.rockandstone;

import com.mojang.logging.LogUtils;
import com.rockandstone.command.DeepRockCommand;
import com.rockandstone.config.RockAndStoneConfig;
import com.rockandstone.event.EliteSpiderTrait;
import com.rockandstone.event.GuardSpiderArmorHandler;
import com.rockandstone.event.NaturalSpawnHandler;
import com.rockandstone.event.SpiderCollisionHandler;
import com.rockandstone.event.SpiderTraitHandler;
import com.rockandstone.network.SwarmNetwork;
import com.rockandstone.registry.ModEntities;
import com.rockandstone.registry.ModSounds;
import com.rockandstone.swarm.SwarmManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Rock and Stone — Deep Rock Galactic fan mod main class.
 * <p>
 * Minecraft 1.20.1 / Forge 47.x
 * <p>
 * ⚠️ This mod is an unofficial fan work and is not affiliated with or endorsed by Ghost Ship Games.
 * Deep Rock Galactic and all related intellectual property belong to Ghost Ship Games.
 */
@Mod(RockAndStoneMod.MOD_ID)
public class RockAndStoneMod
{
    public static final String MOD_ID = "rockandstone";

    private static final Logger LOGGER = LogUtils.getLogger();

    public RockAndStoneMod()
    {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, RockAndStoneConfig.SPEC);
        SwarmNetwork.register();
        // Forge 1.20.1 only instantiates a mod through its no-argument constructor, so the mod event
        // bus is fetched from the loading context instead of being injected.
        ModEntities.register(FMLJavaModLoadingContext.get().getModEventBus());
        ModSounds.register(FMLJavaModLoadingContext.get().getModEventBus());

        MinecraftForge.EVENT_BUS.register(SpiderTraitHandler.class);
        MinecraftForge.EVENT_BUS.register(SpiderCollisionHandler.class);
        MinecraftForge.EVENT_BUS.register(NaturalSpawnHandler.class);
        MinecraftForge.EVENT_BUS.register(GuardSpiderArmorHandler.class);
        MinecraftForge.EVENT_BUS.register(EliteSpiderTrait.class);
        MinecraftForge.EVENT_BUS.register(SwarmManager.class);
        MinecraftForge.EVENT_BUS.register(DeepRockCommand.class);

        LOGGER.info("Rock and Stone loaded!");
    }
}
