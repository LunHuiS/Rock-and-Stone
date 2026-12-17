package com.rockandstone.client;

import com.mojang.logging.LogUtils;
import com.rockandstone.network.SwarmMusicPacket;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.slf4j.Logger;

/**
 * Client side holder of the swarm music track.
 * <p>
 * The track is played through {@link SwarmMusicSound} instead of a plain sound event, which is what
 * makes the fade out possible.
 */
@OnlyIn(Dist.CLIENT)
public final class ClientSwarmMusic
{
    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static SwarmMusicSound sound;

    private ClientSwarmMusic()
    {
    }

    /**
     * @return {@code true} while the swarm track is playing or fading out, so other music has to stay
     *         silent
     */
    public static boolean isPlaying()
    {
        return sound != null && !sound.isStopped();
    }

    public static void receive(byte action)
    {
        LOGGER.info("Swarm music action {} received", action);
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
        // The swarm track owns the music channel: whatever vanilla or another mod is playing right now
        // is cut, and everything that tries to start later is refused by SwarmMusicPriority.
        Minecraft.getInstance().getSoundManager().stop(null, SoundSource.MUSIC);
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
