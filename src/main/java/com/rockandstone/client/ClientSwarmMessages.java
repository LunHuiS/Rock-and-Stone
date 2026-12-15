package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client side typewriter renderer of the swarm announcements.
 * <p>
 * The line is resolved with the language of the client, so a Chinese client sees the Chinese line and
 * an English client sees the English one.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class ClientSwarmMessages
{
    private static String translationKey;
    private static int totalTicks;
    private static int elapsed;

    private ClientSwarmMessages()
    {
    }

    /**
     * Starts (or restarts) the announcement currently displayed on the action bar.
     */
    public static void receive(String key, int ticks)
    {
        translationKey = key;
        totalTicks = Math.max(1, ticks);
        elapsed = 0;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || translationKey == null)
        {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null)
        {
            translationKey = null;
            return;
        }

        elapsed++;
        String full = Component.translatable(translationKey).getString();
        if (full.isEmpty())
        {
            translationKey = null;
            return;
        }

        int interval = Math.max(1, totalTicks / full.length());
        int visible = Math.min(full.length(), elapsed / interval + 1);
        minecraft.gui.setOverlayMessage(Component.literal(full.substring(0, visible)), false);

        if (elapsed >= totalTicks)
        {
            translationKey = null;
        }
    }
}
