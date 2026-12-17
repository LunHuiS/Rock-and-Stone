package com.rockandstone.client;

import com.mojang.logging.LogUtils;
import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Gives the swarm track the highest music priority.
 * <p>
 * Two layers do the work while the swarm music plays: every other music start is refused at the sound
 * engine, and the vanilla music manager is stopped on every client tick, which also covers a vanilla
 * track that is already running or that the manager restarts on its own schedule. The swarm track
 * itself and all non music sounds are untouched.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class SwarmMusicPriority
{
    private static final Logger LOGGER = LogUtils.getLogger();

    /** One log line per swarm, so a missing block can be traced without flooding the log. */
    private static boolean reported;

    private SwarmMusicPriority()
    {
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event)
    {
        if (!ClientSwarmMusic.isPlaying())
        {
            return;
        }

        SoundInstance instance = event.getSound();
        if (instance == null || instance instanceof SwarmMusicSound)
        {
            return;
        }

        if (instance.getSource() == SoundSource.MUSIC)
        {
            event.setResult(Event.Result.DENY);
            if (!reported)
            {
                reported = true;
                LOGGER.info("Swarm music blocked another track: {}", event.getName());
            }
        }
    }

    /**
     * Vanilla keeps its own handle on the current track, so stopping the manager is what actually
     * silences a song that slipped in before the swarm track started. The tick also advances the
     * music window of the swarm track.
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END)
        {
            return;
        }

        ClientSwarmMusic.tick();
        if (!ClientSwarmMusic.isPlaying())
        {
            reported = false;
            return;
        }

        Minecraft.getInstance().getMusicManager().stopPlaying();
    }
}
