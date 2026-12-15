package com.rockandstone.network;

import com.rockandstone.client.ClientSwarmMessages;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Carries one swarm announcement to the client, which renders the typewriter effect in the language
 * of that client.
 */
public class SwarmMessagePacket
{
    private final String translationKey;
    private final int totalTicks;

    public SwarmMessagePacket(String translationKey, int totalTicks)
    {
        this.translationKey = translationKey;
        this.totalTicks = totalTicks;
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeUtf(this.translationKey);
        buffer.writeVarInt(this.totalTicks);
    }

    public static SwarmMessagePacket decode(FriendlyByteBuf buffer)
    {
        return new SwarmMessagePacket(buffer.readUtf(), buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientSwarmMessages.receive(this.translationKey, this.totalTicks)));
        ctx.setPacketHandled(true);
    }
}
