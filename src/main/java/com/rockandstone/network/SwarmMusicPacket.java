package com.rockandstone.network;

import com.rockandstone.client.ClientSwarmMusic;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Carries the music control of the swarm to the client.
 * <p>
 * The track is played by a client side sound instance, so the volume can be faded out instead of
 * being cut off by the sound engine.
 */
public class SwarmMusicPacket
{
    /** Starts the track from the beginning. */
    public static final byte START = 0;

    /** Fades the running track out over a few seconds. */
    public static final byte FADE_OUT = 1;

    private final byte action;

    public SwarmMusicPacket(byte action)
    {
        this.action = action;
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeByte(this.action);
    }

    public static SwarmMusicPacket decode(FriendlyByteBuf buffer)
    {
        return new SwarmMusicPacket(buffer.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientSwarmMusic.receive(this.action)));
        ctx.setPacketHandled(true);
    }
}
