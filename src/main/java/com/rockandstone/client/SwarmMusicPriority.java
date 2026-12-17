package com.rockandstone.client;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Gives the swarm track the highest music priority.
 * <p>
 * While the swarm music plays every other music start is refused, including the vanilla background
 * music and the tracks of other mods, so the swarm never plays over a second piece of music. The
 * swarm track itself and all non music sounds are untouched.
 */
@Mod.EventBusSubscriber(modid = RockAndStoneMod.MOD_ID, value = Dist.CLIENT)
public final class SwarmMusicPriority
{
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
        }
    }
}
