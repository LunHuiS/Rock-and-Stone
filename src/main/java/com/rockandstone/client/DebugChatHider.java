package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Temporary debugging helper: hides the chat right after the player sends a line, so the chat never
 * covers the view while testing.
 * <p>
 * REMOVE THIS CLASS once the debugging is done, it has no effect on the gameplay.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class DebugChatHider
{
    private DebugChatHider()
    {
    }

    @SubscribeEvent
    public static void onClientChat(ClientChatEvent event)
    {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.gui.getChat().clearMessages(true);
        minecraft.setScreen(null);
    }
}
