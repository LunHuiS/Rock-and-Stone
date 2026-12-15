package com.rockandstone.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Stops spiders from shoving each other around.
 * <p>
 * A swarm spawns dozens of spiders on a tiny patch, and their hitboxes push each other out of every
 * gap, so they get stuck in their own crowd and fall off walls. All spiders join a scoreboard team
 * with the collision rule {@code NEVER}, which makes the vanilla push logic ignore them completely;
 * blocks and players are unaffected.
 */
public final class SpiderCollisionHandler
{
    private static final String TEAM_NAME = "rockandstone_spiders";

    private SpiderCollisionHandler()
    {
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event)
    {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Spider spider))
        {
            return;
        }

        Scoreboard scoreboard = level.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(TEAM_NAME);
        if (team == null)
        {
            team = scoreboard.addPlayerTeam(TEAM_NAME);
            team.setCollisionRule(Team.CollisionRule.NEVER);
        }
        scoreboard.addPlayerToTeam(spider.getStringUUID(), team);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event)
    {
        remove(event.getEntity());
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event)
    {
        remove(event.getEntity());
    }

    private static void remove(Entity entity)
    {
        if (!(entity instanceof Spider spider) || !(spider.level() instanceof ServerLevel level))
        {
            return;
        }
        Scoreboard scoreboard = level.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(TEAM_NAME);
        String id = spider.getStringUUID();
        // The entity may already have been removed (death followed by an unload), and removing an
        // entry that is not part of the team throws.
        if (team != null && team.getPlayers().contains(id))
        {
            scoreboard.removePlayerFromTeam(id, team);
        }
    }
}
