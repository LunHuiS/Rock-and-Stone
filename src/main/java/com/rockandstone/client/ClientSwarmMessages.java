package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client side typewriter state of the swarm announcements.
 * <p>
 * The line is resolved with the language of the client, so a Chinese client sees the Chinese line and
 * an English client sees the English one. Rendering is done by {@link SwarmAnnouncerOverlay}, which
 * draws the announcer portrait next to the text.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class ClientSwarmMessages
{
    private static String translationKey;
    private static String visible = "";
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

    /**
     * @return the part of the announcement that has been typed out, empty while nothing is running
     */
    public static String visibleText()
    {
        return translationKey == null ? "" : visible;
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
            visible = "";
            return;
        }

        elapsed++;
        String full = Component.translatable(translationKey).getString();
        if (full.isEmpty())
        {
            translationKey = null;
            visible = "";
            return;
        }

        int interval = Math.max(1, totalTicks / full.length());
        int shown = Math.min(full.length(), elapsed / interval + 1);
        visible = full.substring(0, shown);

        if (elapsed >= totalTicks)
        {
            translationKey = null;
            visible = "";
        }
    }
}
