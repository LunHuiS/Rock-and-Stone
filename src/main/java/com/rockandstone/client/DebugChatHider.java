package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Temporary debugging helper: hides the whole chat of the client, so nothing typed or received shows up
 * in the chat bar while testing.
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
    public static void onChatReceived(ClientChatReceivedEvent event)
    {
        // Every line, including the echo of what the player sent, is dropped before it reaches the chat.
        event.setCanceled(true);
    }
}
