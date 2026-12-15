package com.rockandstone.command;

import com.mojang.brigadier.context.CommandContext;
import com.rockandstone.config.RockAndStoneConfig;
import com.rockandstone.swarm.SwarmManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * {@code /deeprock wave start|end|status}.
 * <p>
 * Requires permission level 2 (operator / creative command rights) by default. Only one swarm may
 * exist at a time, further start attempts are rejected with a chat message.
 */
public final class DeepRockCommand
{
    private static final String ONLY_ONE_SWARM = "Only one swarm can be active at a time.";

    private DeepRockCommand()
    {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event)
    {
        int permission = RockAndStoneConfig.PERMISSION_LEVEL.get();
        event.getDispatcher().register(Commands.literal("deeprock")
                .requires(source -> source.hasPermission(permission))
                .then(Commands.literal("wave")
                        .then(Commands.literal("start").executes(DeepRockCommand::start))
                        .then(Commands.literal("end").executes(DeepRockCommand::end))
                        .then(Commands.literal("status").executes(DeepRockCommand::status))));
    }

    private static int start(CommandContext<CommandSourceStack> context)
    {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null)
        {
            context.getSource().sendFailure(Component.literal("This command has to be run by a player."));
            return 0;
        }

        SwarmManager manager = SwarmManager.of(context.getSource().getServer());
        if (!manager.startForced(player))
        {
            context.getSource().sendSuccess(() -> Component.literal(ONLY_ONE_SWARM), false);
            return 0;
        }

        context.getSource().sendSuccess(() -> Component.literal("Swarm started."), true);
        return 1;
    }

    private static int end(CommandContext<CommandSourceStack> context)
    {
        SwarmManager manager = SwarmManager.of(context.getSource().getServer());
        int killed = manager.endForced();
        context.getSource().sendSuccess(
                () -> Component.literal("Swarm ended. Swarm creatures eliminated: " + killed), true);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> context)
    {
        SwarmManager manager = SwarmManager.of(context.getSource().getServer());
        context.getSource().sendSuccess(() -> Component.literal(manager.statusText()), false);
        return 1;
    }
}
