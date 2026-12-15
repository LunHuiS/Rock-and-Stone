package com.rockandstone.client;

import com.rockandstone.network.SurfaceGripPacket;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Client side cache of the surface each spider clings to, filled from {@link SurfaceGripPacket}.
 */
public final class ClientSurfaceGrip
{
    /** State is dropped when the server did not refresh it for this many ticks. */
    private static final long EXPIRE_TICKS = 60L;

    private static final Map<Integer, Grip> GRIPS = new HashMap<>();

    private ClientSurfaceGrip()
    {
    }

    public static void receive(int entityId, int surfaceId, float dirX, float dirY, float dirZ)
    {
        if (surfaceId < 0)
        {
            GRIPS.remove(entityId);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null)
        {
            return;
        }
        Direction surface = Direction.values()[surfaceId];
        GRIPS.put(entityId, new Grip(Vec3.atLowerCornerOf(surface.getNormal()),
                new Vec3(dirX, dirY, dirZ), minecraft.level.getGameTime()));
    }

    /**
     * @return direction from the entity to the surface it clings to, or {@code null} if it does not
     * cling to anything
     */
    public static Vec3 surfaceNormal(Entity entity)
    {
        Grip grip = current(entity);
        return grip == null ? null : grip.normal();
    }

    /**
     * @return movement direction of the entity inside the surface plane, a zero vector if unknown
     */
    public static Vec3 movementDirection(Entity entity)
    {
        Grip grip = current(entity);
        return grip == null ? Vec3.ZERO : grip.direction();
    }

    private static Grip current(Entity entity)
    {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null)
        {
            return null;
        }
        Grip grip = GRIPS.get(entity.getId());
        if (grip == null)
        {
            return null;
        }
        if (minecraft.level.getGameTime() - grip.tick() > EXPIRE_TICKS)
        {
            GRIPS.remove(entity.getId());
            return null;
        }
        return grip;
    }

    private record Grip(Vec3 normal, Vec3 direction, long tick)
    {
    }
}
