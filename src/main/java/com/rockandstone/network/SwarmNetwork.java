package com.rockandstone.network;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Network channel of the mod.
 * <p>
 * Only used for the swarm announcements: the typewriter effect has to be rendered on the client so
 * that every player sees the line in their own language.
 */
public final class SwarmNetwork
{
    private static final String PROTOCOL = "1";

    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "swarm"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    private SwarmNetwork()
    {
    }

    /**
     * Registers every packet of this channel. Called from the mod constructor on both sides.
     */
    public static void register()
    {
        int id = 0;
        CHANNEL.messageBuilder(SwarmMessagePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SwarmMessagePacket::encode)
                .decoder(SwarmMessagePacket::decode)
                .consumerMainThread(SwarmMessagePacket::handle)
                .add();
        CHANNEL.messageBuilder(SwarmMusicPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SwarmMusicPacket::encode)
                .decoder(SwarmMusicPacket::decode)
                .consumerMainThread(SwarmMusicPacket::handle)
                .add();
    }

    /**
     * Sends one music command to a single player.
     *
     * @param action {@link SwarmMusicPacket#START} or {@link SwarmMusicPacket#FADE_OUT}
     */
    public static void sendMusic(ServerPlayer player, byte action)
    {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SwarmMusicPacket(action));
    }

    /**
     * Sends one announcement to a single player.
     *
     * @param translationKey language key of the line
     * @param totalTicks     duration of the typewriter animation
     */
    public static void send(ServerPlayer player, String translationKey, int totalTicks)
    {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SwarmMessagePacket(translationKey, totalTicks));
    }
}
