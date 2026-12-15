package com.rockandstone.network;

import com.rockandstone.client.ClientSurfaceGrip;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Carries the surface a spider clings to together with its movement direction.
 * <p>
 * {@code net.minecraft.world.entity.Entity#isNoGravity()} is not synced to clients in 1.20.1, so the
 * renderer has no way to know that a spider crawls on a surface. This packet supplies that state, and
 * it is only sent when the state actually changes.
 */
public class SurfaceGripPacket
{
    /** No surface at all, the spider is falling or idle. */
    public static final int NO_SURFACE = -1;

    private final int entityId;
    private final int surfaceId;
    private final float dirX;
    private final float dirY;
    private final float dirZ;

    public SurfaceGripPacket(int entityId, int surfaceId, float dirX, float dirY, float dirZ)
    {
        this.entityId = entityId;
        this.surfaceId = surfaceId;
        this.dirX = dirX;
        this.dirY = dirY;
        this.dirZ = dirZ;
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeVarInt(this.entityId);
        buffer.writeByte(this.surfaceId);
        buffer.writeFloat(this.dirX);
        buffer.writeFloat(this.dirY);
        buffer.writeFloat(this.dirZ);
    }

    public static SurfaceGripPacket decode(FriendlyByteBuf buffer)
    {
        return new SurfaceGripPacket(buffer.readVarInt(), buffer.readByte(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientSurfaceGrip.receive(this.entityId, this.surfaceId, this.dirX, this.dirY, this.dirZ)));
        ctx.setPacketHandled(true);
    }
}
