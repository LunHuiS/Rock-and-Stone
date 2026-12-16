package com.rockandstone.entity;

import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;

/**
 * Player sensing goal of spiders: players within the follow range are detected through walls,
 * independent of light level and daytime. The follow range attribute is 64 blocks for an ordinary
 * spider and 128 blocks for a swarm creature, so the sensing follows it automatically.
 * <p>
 * The distinct type is used as marker, so the goal is injected exactly once per entity.
 */
public class SwarmSenseGoal extends NearestAttackableTargetGoal<Player>
{
    public SwarmSenseGoal(Spider spider)
    {
        super(spider, Player.class, false);
    }
}
