package com.rockandstone.registry;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Sound events of the mod.
 */
public final class ModSounds
{
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RockAndStoneMod.MOD_ID);

    /** Music track that plays while a swarm is running. */
    public static final RegistryObject<SoundEvent> SWARM_MUSIC = register("swarm.music");

    private ModSounds()
    {
    }

    public static void register(IEventBus bus)
    {
        SOUND_EVENTS.register(bus);
    }

    private static RegistryObject<SoundEvent> register(String name)
    {
        return SOUND_EVENTS.register(name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, name)));
    }
}
