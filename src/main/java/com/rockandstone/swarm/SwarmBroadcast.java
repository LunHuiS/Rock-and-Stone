package com.rockandstone.swarm;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * Action bar announcements of the swarm system.
 * <p>
 * Every line is typed character by character (typewriter effect) and the whole sentence is
 * displayed within {@link #MESSAGE_TICKS} ticks (3 seconds).
 * <p>
 * The text is resolved on the server side, because a typewriter effect needs substrings of the
 * rendered sentence - which a translation component cannot provide. All in-game text is therefore
 * English, as required by the English-first rule.
 */
public final class SwarmBroadcast
{
    private static final String WARNING_1 = ChatFormatting.RED + "Warning: Glyphid Swarm detected. Prepare for contact!";
    private static final String WARNING_2 = ChatFormatting.GOLD + "Motion sensors are going wild - Glyphids are heading your way!";
    private static final String WARNING_3 = ChatFormatting.RED + "Heads up, miners. A swarm is inbound.";
    private static final String FINAL_WAVE = ChatFormatting.GOLD + "Final wave incoming. Hold the line!";

    private static final List<String> WARNINGS = List.of(WARNING_1, WARNING_2, WARNING_3);

    /** Duration of one line, in ticks. */
    private static final int MESSAGE_TICKS = 60;

    private static final List<ActiveMessage> ACTIVE = new ArrayList<>();

    private SwarmBroadcast()
    {
    }

    /**
     * @return a random pre-warning line
     */
    public static String randomWarning(RandomSource random)
    {
        return WARNINGS.get(random.nextInt(WARNINGS.size()));
    }

    /**
     * @return the announcement played when the last wave starts
     */
    public static String finalWave()
    {
        return FINAL_WAVE;
    }

    /**
     * Queues a typewriter announcement for every player of the given level.
     */
    public static void send(ServerLevel level, String text)
    {
        ACTIVE.add(new ActiveMessage(level.dimension(), text));
    }

    /**
     * Advances all queued announcements. Called once per server tick.
     */
    public static void tick(MinecraftServer server)
    {
        if (ACTIVE.isEmpty())
        {
            return;
        }

        Iterator<ActiveMessage> iterator = ACTIVE.iterator();
        while (iterator.hasNext())
        {
            ActiveMessage message = iterator.next();
            ServerLevel level = server.getLevel(message.dimension);
            if (level == null)
            {
                iterator.remove();
                continue;
            }

            message.elapsed++;
            int length = message.text.length();
            int total = Math.max(MESSAGE_TICKS, length);
            int interval = Math.max(1, total / length);
            int visible = Math.min(length, message.elapsed / interval + 1);
            Component component = Component.literal(message.text.substring(0, visible));

            for (ServerPlayer player : level.players())
            {
                player.displayClientMessage(component, true);
            }

            if (message.elapsed >= total)
            {
                iterator.remove();
            }
        }
    }

    /**
     * Drops every queued announcement, used when the server stops.
     */
    public static void clear()
    {
        ACTIVE.clear();
    }

    private static final class ActiveMessage
    {
        private final ResourceKey<Level> dimension;
        private final String text;
        private int elapsed;

        private ActiveMessage(ResourceKey<Level> dimension, String text)
        {
            this.dimension = dimension;
            this.text = text;
        }
    }
}
