package com.rockandstone;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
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
        LOGGER.info("Rock and Stone loaded!");
    }
}
