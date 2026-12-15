package com.rockandstone;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * Rock and Stone — 深岩银河粉丝模组主类。
 * <p>
 * Minecraft 1.20.1 / Forge 47.x
 * <p>
 * ⚠️ 本模组为非官方粉丝作品，与 Ghost Ship Games 无任何隶属或授权关系。
 * Deep Rock Galactic 及其所有相关知识产权归 Ghost Ship Games 所有。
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
