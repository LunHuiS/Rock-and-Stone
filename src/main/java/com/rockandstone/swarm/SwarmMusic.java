package com.rockandstone.swarm;

import com.rockandstone.registry.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

/**
 * Background music of a swarm.
 * <p>
 * The track is not played at a world position: every player of the level receives it at their own
 * position, so it is not attenuated when the swarm spreads over a hundred blocks. The track is longer
 * than most swarms, but when it ends while the swarm is still running it is replayed after a short gap.
 */
public final class SwarmMusic
{
    /** Length of {@code run.ogg} in ticks (148.5 seconds). */
    private static final int TRACK_TICKS = 2970;

    /** Gap between the end of the track and its next playback. */
    private static final int RESTART_GAP_TICKS = 100;

    private static final float VOLUME = 1.0F;

    private boolean playing;
    private int ticksLeft;
    private int gapLeft;

    /**
     * @return {@code true} while the track or the gap before its repeat is running
     */
    public boolean isPlaying()
    {
        return this.playing;
    }

    public void start(ServerLevel level)
    {
        this.playing = true;
        this.gapLeft = 0;
        this.ticksLeft = TRACK_TICKS;
        this.play(level);
    }

    public void tick(ServerLevel level)
    {
        if (!this.playing)
        {
            return;
        }

        if (this.gapLeft > 0)
        {
            if (--this.gapLeft <= 0)
            {
                this.ticksLeft = TRACK_TICKS;
                this.play(level);
            }
            return;
        }

        if (--this.ticksLeft <= 0)
        {
            this.gapLeft = RESTART_GAP_TICKS;
        }
    }

    /**
     * Stops the track for every player of the level.
     *
     * @param level the swarm level, {@code null} when it is already gone and only the state is reset
     */
    public void stop(@Nullable ServerLevel level)
    {
        if (!this.playing)
        {
            return;
        }

        this.playing = false;
        this.gapLeft = 0;
        this.ticksLeft = 0;

        if (level == null)
        {
            return;
        }

        for (ServerPlayer player : level.players())
        {
            player.connection.send(new ClientboundStopSoundPacket(
                    ModSounds.SWARM_MUSIC.get().getLocation(), SoundSource.MUSIC));
        }
    }

    private void play(ServerLevel level)
    {
        for (ServerPlayer player : level.players())
        {
            player.playNotifySound(ModSounds.SWARM_MUSIC.get(), SoundSource.MUSIC, VOLUME, 1.0F);
        }
    }
}
