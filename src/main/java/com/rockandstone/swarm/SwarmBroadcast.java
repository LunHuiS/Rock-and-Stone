package com.rockandstone.swarm;

import com.rockandstone.network.SwarmNetwork;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * Action bar announcements of the swarm system.
 * <p>
 * Only the language key is sent to the clients; the typewriter effect is rendered client side, so
 * every player sees the line in the language of their own client (English / Chinese).
 */
public final class SwarmBroadcast
{
    public static final String WARNING_1 = "rockandstone.swarm.warning1";
    public static final String WARNING_2 = "rockandstone.swarm.warning2";
    public static final String WARNING_3 = "rockandstone.swarm.warning3";
    public static final String FINAL_WAVE = "rockandstone.swarm.final";

    private static final List<String> WARNINGS = List.of(WARNING_1, WARNING_2, WARNING_3);

    /** Duration of one line, in ticks (3 seconds). */
    private static final int MESSAGE_TICKS = 60;

    private SwarmBroadcast()
    {
    }

    /**
     * @return a random pre-warning line key
     */
    public static String randomWarning(RandomSource random)
    {
        return WARNINGS.get(random.nextInt(WARNINGS.size()));
    }

    /**
     * @return the announcement key played when the last wave starts
     */
    public static String finalWave()
    {
        return FINAL_WAVE;
    }

    /**
     * Sends a typed announcement to every player of the given level.
     */
    public static void send(ServerLevel level, String translationKey)
    {
        for (ServerPlayer player : level.players())
        {
            SwarmNetwork.send(player, translationKey, MESSAGE_TICKS);
        }
    }
}
