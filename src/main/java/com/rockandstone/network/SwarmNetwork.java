package com.rockandstone.network;

import com.rockandstone.RockAndStoneMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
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
            .named(new ResourceLocation(RockAndStoneMod.MOD_ID, "swarm"))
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
        CHANNEL.messageBuilder(SurfaceGripPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SurfaceGripPacket::encode)
                .decoder(SurfaceGripPacket::decode)
                .consumerMainThread(SurfaceGripPacket::handle)
                .add();
    }

    /**
     * Sends the surface state of a crawling spider to every player that can see it.
     *
     * @param surfaceId ordinal of the {@link net.minecraft.core.Direction} the spider clings to, or
     *                  {@link SurfaceGripPacket#NO_SURFACE}
     * @param direction movement direction inside the surface plane, a zero vector if unknown
     */
    public static void sendGrip(Entity entity, int surfaceId, Vec3 direction)
    {
        if (!(entity.level() instanceof ServerLevel))
        {
            return;
        }
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity),
                new SurfaceGripPacket(entity.getId(), surfaceId,
                        (float) direction.x, (float) direction.y, (float) direction.z));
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
