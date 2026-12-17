package com.rockandstone.entity;

import com.rockandstone.swarm.SwarmManager;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;

/**
 * Player sensing goal of spiders: players within the follow range are detected independent of light
 * level and daytime. The follow range attribute is 64 blocks for an ordinary spider and 128 blocks for
 * a swarm creature, so the sensing follows it automatically.
 * <p>
 * Walls stop the sense of an ordinary spider: outside of a swarm a player is only noticed when the
 * spider can actually see it. Swarm creatures keep the through wall sense, they hunt by pressure.
 * <p>
 * The distinct type is used as marker, so the goal is injected exactly once per entity.
 */
public class SwarmSenseGoal extends NearestAttackableTargetGoal<Player>
{
    private final Spider spider;

    public SwarmSenseGoal(Spider spider)
    {
        super(spider, Player.class, false);
        this.spider = spider;
    }

    @Override
    public boolean canUse()
    {
        double range = this.getFollowDistance();
        this.targetConditions = this.spider.getTags().contains(SwarmManager.SWARM_TAG)
                ? TargetingConditions.forCombat().range(range).ignoreLineOfSight()
                : TargetingConditions.forCombat().range(range);
        return super.canUse();
    }
}
