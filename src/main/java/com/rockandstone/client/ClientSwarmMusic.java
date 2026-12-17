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
 * <p>
 * The music window is tracked separately from the sound instance: it opens when the server starts the
 * track and closes a fade out length after the server asks for the fade. Other music is blocked for
 * that whole window, even if the sound instance itself failed to start.
 */
@OnlyIn(Dist.CLIENT)
public final class ClientSwarmMusic
{
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Length of the fade out, the same value {@link SwarmMusicSound} uses. */
    private static final int FADE_TICKS = 100;

    @Nullable
    private static SwarmMusicSound sound;

    /** {@code true} while the swarm owns the music channel. */
    private static boolean blocking;

    /** Ticks left of the window, {@code -1} while the track is still running. */
    private static int blockTicksLeft = -1;

    private ClientSwarmMusic()
    {
    }

    /**
     * @return {@code true} while the swarm track owns the music channel, so other music has to stay
     *         silent
     */
    public static boolean isPlaying()
    {
        return blocking;
    }

    /**
     * Advances the music window, called once per client tick.
     */
    public static void tick()
    {
        if (blocking && blockTicksLeft > 0 && --blockTicksLeft <= 0)
        {
            blocking = false;
            blockTicksLeft = -1;
            LOGGER.info("Swarm music window closed, other music may play again");
        }
    }

    public static void receive(byte action)
    {
        LOGGER.info("Swarm music action {} received", action);
        if (action == SwarmMusicPacket.START)
        {
            blocking = true;
            blockTicksLeft = -1;
            start();
        }
        else if (action == SwarmMusicPacket.FADE_OUT)
        {
            if (blocking)
            {
                blockTicksLeft = FADE_TICKS;
            }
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
