package com.rockandstone.client;

import com.rockandstone.network.SwarmMusicPacket;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Client side holder of the swarm music track.
 * <p>
 * The track is played through {@link SwarmMusicSound} instead of a plain sound event, which is what
 * makes the fade out possible.
 */
@OnlyIn(Dist.CLIENT)
public final class ClientSwarmMusic
{
    @Nullable
    private static SwarmMusicSound sound;

    private ClientSwarmMusic()
    {
    }

    public static void receive(byte action)
    {
        if (action == SwarmMusicPacket.START)
        {
            start();
        }
        else if (action == SwarmMusicPacket.FADE_OUT)
        {
            fadeOut();
        }
    }

    private static void start()
    {
        stopNow();
        SwarmMusicSound instance = new SwarmMusicSound();
        sound = instance;
        Minecraft.getInstance().getSoundManager().play(instance);
    }

    private static void fadeOut()
    {
        if (sound != null)
        {
            sound.fadeOut();
        }
    }

    private static void stopNow()
    {
        if (sound != null)
        {
            sound.stopNow();
            sound = null;
        }
    }
}
