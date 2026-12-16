package com.rockandstone.client;

import com.rockandstone.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * Client side playback of the swarm music track.
 * <p>
 * Vanilla has no way to change the volume of a playing sound from the server, so the track is played
 * by this instance and the fade out is done here, one step per client tick.
 */
public final class SwarmMusicSound extends AbstractSoundInstance implements TickableSoundInstance
{
    /** Length of the fade out in ticks (five seconds). */
    private static final int FADE_TICKS = 100;

    /** Ticks left of the fade out, {@code -1} while the track plays at full volume. */
    private int fadeLeft = -1;

    private boolean stopped;

    public SwarmMusicSound()
    {
        super(ModSounds.SWARM_MUSIC.get(), SoundSource.MUSIC, RandomSource.create());
        this.volume = 1.0F;
        this.relative = true;
        this.attenuation = Attenuation.NONE;
    }

    /**
     * Starts a fade out; the instance stops itself when the volume reached zero.
     */
    public void fadeOut()
    {
        if (this.fadeLeft < 0)
        {
            this.fadeLeft = FADE_TICKS;
        }
    }

    public void stopNow()
    {
        this.stopped = true;
    }

    @Override
    public boolean isStopped()
    {
        return this.stopped;
    }

    @Override
    public void tick()
    {
        if (this.fadeLeft < 0)
        {
            return;
        }
        if (this.fadeLeft <= 0)
        {
            this.volume = 0.0F;
            this.stopped = true;
            return;
        }

        this.volume = (float) this.fadeLeft / FADE_TICKS;
        this.fadeLeft--;
    }
}
