package com.rockandstone.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common configuration of the swarm system.
 * <p>
 * Every value mirrors the authoritative design document {@code docs/swarm-design.md}.
 */
public final class RockAndStoneConfig
{
    public static final ForgeConfigSpec SPEC;

    // [general]
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue ONLY_OVERWORLD;
    public static final ForgeConfigSpec.IntValue MAX_Y;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_ROOF;
    public static final ForgeConfigSpec.BooleanValue EXCLUDE_CREATIVE_AND_SPECTATOR;

    // [timing]
    public static final ForgeConfigSpec.IntValue MIN_UNDERGROUND_SECONDS;
    public static final ForgeConfigSpec.IntValue FIRST_JUDGE_DELAY_SECONDS;
    public static final ForgeConfigSpec.IntValue JUDGE_INTERVAL_SECONDS;
    public static final ForgeConfigSpec.IntValue SCAN_INTERVAL_SECONDS;

    // [probability]
    public static final ForgeConfigSpec.DoubleValue BASE;
    public static final ForgeConfigSpec.BooleanValue ONE_SWARM_PER_GAME_DAY;
    public static final ForgeConfigSpec.IntValue COOLDOWN_SECONDS;

    // [spawn]
    public static final ForgeConfigSpec.DoubleValue WEIGHT_BUDGET_MIN;
    public static final ForgeConfigSpec.DoubleValue WEIGHT_BUDGET_MAX;
    public static final ForgeConfigSpec.DoubleValue SPIDER_WEIGHT;
    public static final ForgeConfigSpec.DoubleValue CAVE_SPIDER_WEIGHT;
    public static final ForgeConfigSpec.DoubleValue GUARD_SPIDER_WEIGHT;
    public static final ForgeConfigSpec.DoubleValue BLADE_SPIDER_WEIGHT;
    public static final ForgeConfigSpec.IntValue PATCHES_MIN;
    public static final ForgeConfigSpec.IntValue PATCHES_MAX;
    public static final ForgeConfigSpec.IntValue PATCH_SPREAD_BLOCKS;
    public static final ForgeConfigSpec.IntValue PATCH_MIN_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue MIN_WEIGHT_PER_PATCH;
    public static final ForgeConfigSpec.IntValue SPAWN_WINDOW_SECONDS;
    public static final ForgeConfigSpec.IntValue MIN_DISTANCE_FROM_PLAYER;
    public static final ForgeConfigSpec.IntValue MAX_DISTANCE_FROM_PLAYER;
    public static final ForgeConfigSpec.DoubleValue PLAYER_BONUS_PER_EXTRA;
    public static final ForgeConfigSpec.DoubleValue PLAYER_BONUS_CAP;
    public static final ForgeConfigSpec.IntValue SAME_SCREEN_CAP;
    public static final ForgeConfigSpec.IntValue PARTICLE_LEAD_SECONDS;

    // [waves]
    public static final ForgeConfigSpec.IntValue WAVES_MIN;
    public static final ForgeConfigSpec.IntValue WAVES_MAX;
    public static final ForgeConfigSpec.IntValue WAVE_INTERVAL_SECONDS;
    public static final ForgeConfigSpec.IntValue WAVE_CLEAR_THRESHOLD_PERCENT;
    public static final ForgeConfigSpec.IntValue WAVE_INTERVAL_SHORTEN_PERCENT;
    public static final ForgeConfigSpec.IntValue FINAL_WAVE_TIMEOUT_SECONDS;

    // [commands]
    public static final ForgeConfigSpec.IntValue PERMISSION_LEVEL;

    static
    {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("General swarm settings").push("general");
        ENABLED = builder
                .comment("Master switch of the swarm system.")
                .define("enabled", true);
        ONLY_OVERWORLD = builder
                .comment("Only the Overworld can hold a natural swarm event.")
                .define("onlyOverworld", true);
        MAX_Y = builder
                .comment("Players at or below this Y level count as underground.")
                .defineInRange("maxY", 40, -64, 320);
        REQUIRE_ROOF = builder
                .comment("Players must have a solid block above their head to count as underground.")
                .define("requireRoof", true);
        EXCLUDE_CREATIVE_AND_SPECTATOR = builder
                .comment("Keep creative and spectator players out of swarm anchoring. Off by default, so"
                        + " a swarm starts, announces and plays its music in every game mode.")
                .define("excludeCreativeAndSpectator", false);
        builder.pop();

        builder.comment("Timing of the underground judgement").push("timing");
        MIN_UNDERGROUND_SECONDS = builder
                .comment("Underground seconds required before judgement starts.")
                .defineInRange("minUndergroundSeconds", 180, 0, 86400);
        FIRST_JUDGE_DELAY_SECONDS = builder
                .comment("Delay before the very first judgement roll, counted from a fresh x.")
                .defineInRange("firstJudgeDelaySeconds", 60, 1, 86400);
        JUDGE_INTERVAL_SECONDS = builder
                .comment("Interval between two judgement rolls.")
                .defineInRange("judgeIntervalSeconds", 60, 1, 86400);
        SCAN_INTERVAL_SECONDS = builder
                .comment("Interval of the underground / anchor validity scan.")
                .defineInRange("scanIntervalSeconds", 10, 1, 3600);
        builder.pop();

        builder.comment("Trigger probability").push("probability");
        BASE = builder
                .comment("Probability base: chance(%) = base ^ x.")
                .defineInRange("base", 1.25D, 1.0D, 10.0D);
        ONE_SWARM_PER_GAME_DAY = builder
                .comment("At most one swarm per game day (20 minutes).")
                .define("oneSwarmPerGameDay", true);
        COOLDOWN_SECONDS = builder
                .comment("Seconds of cooldown counted from the final wave announcement.")
                .defineInRange("cooldownSeconds", 600, 0, 86400);
        builder.pop();

        builder.comment("Spawn budget and placement").push("spawn");
        WEIGHT_BUDGET_MIN = builder
                .comment("Minimum weight budget of one wave.")
                .defineInRange("weightBudgetMin", 8.0D, 1.0D, 1024.0D);
        WEIGHT_BUDGET_MAX = builder
                .comment("Maximum weight budget of one wave.")
                .defineInRange("weightBudgetMax", 12.0D, 1.0D, 1024.0D);
        SPIDER_WEIGHT = builder
                .comment("Weight cost of one spider.")
                .defineInRange("spiderWeight", 1.0D, 0.01D, 64.0D);
        CAVE_SPIDER_WEIGHT = builder
                .comment("Weight cost of one cave spider.")
                .defineInRange("caveSpiderWeight", 0.5D, 0.01D, 64.0D);
        GUARD_SPIDER_WEIGHT = builder
                .comment("Weight cost of one guard spider.")
                .defineInRange("guardSpiderWeight", 1.5D, 0.01D, 64.0D);
        BLADE_SPIDER_WEIGHT = builder
                .comment("Weight cost of one blade spider.")
                .defineInRange("bladeSpiderWeight", 1.5D, 0.01D, 64.0D);
        PATCHES_MIN = builder
                .comment("Minimum number of spawn patches per wave.")
                .defineInRange("patchesMin", 2, 1, 16);
        PATCHES_MAX = builder
                .comment("Maximum number of spawn patches per wave.")
                .defineInRange("patchesMax", 4, 1, 16);
        PATCH_SPREAD_BLOCKS = builder
                .comment("Edge length of the square area used to scatter one patch.")
                .defineInRange("patchSpreadBlocks", 6, 1, 32);
        PATCH_MIN_DISTANCE = builder
                .comment("Minimum distance between two patches.")
                .defineInRange("patchMinDistance", 8, 0, 256);
        MIN_WEIGHT_PER_PATCH = builder
                .comment("Minimum weight a patch has to consume to be created.")
                .defineInRange("minWeightPerPatch", 4.0D, 1.0D, 256.0D);
        SPAWN_WINDOW_SECONDS = builder
                .comment("Time window in which one wave has to be fully spawned.")
                .defineInRange("spawnWindowSeconds", 10, 1, 600);
        MIN_DISTANCE_FROM_PLAYER = builder
                .comment("Minimum spawn distance from the anchor player.")
                .defineInRange("minDistanceFromPlayer", 4, 0, 256);
        MAX_DISTANCE_FROM_PLAYER = builder
                .comment("Maximum spawn distance from the anchor player.")
                .defineInRange("maxDistanceFromPlayer", 128, 8, 512);
        PLAYER_BONUS_PER_EXTRA = builder
                .comment("Budget bonus per extra nearby player.")
                .defineInRange("playerBonusPerExtra", 0.25D, 0.0D, 4.0D);
        PLAYER_BONUS_CAP = builder
                .comment("Upper bound of the nearby player budget bonus.")
                .defineInRange("playerBonusCap", 1.75D, 1.0D, 8.0D);
        SAME_SCREEN_CAP = builder
                .comment("Maximum amount of living swarm creatures at the same time.")
                .defineInRange("sameScreenCap", 64, 1, 512);
        PARTICLE_LEAD_SECONDS = builder
                .comment("Particle telegraph time before a swarm creature spawns.")
                .defineInRange("particleLeadSeconds", 2, 0, 60);
        builder.pop();

        builder.comment("Wave flow").push("waves");
        WAVES_MIN = builder
                .comment("Minimum number of waves of one swarm.")
                .defineInRange("wavesMin", 3, 1, 16);
        WAVES_MAX = builder
                .comment("Maximum number of waves of one swarm.")
                .defineInRange("wavesMax", 5, 1, 16);
        WAVE_INTERVAL_SECONDS = builder
                .comment("Interval between two waves, counted from the end of the previous spawn window.")
                .defineInRange("waveIntervalSeconds", 20, 1, 600);
        WAVE_CLEAR_THRESHOLD_PERCENT = builder
                .comment("If the living creatures of the current wave drop below this percentage, the interval is shortened.")
                .defineInRange("waveClearThresholdPercent", 25, 1, 100);
        WAVE_INTERVAL_SHORTEN_PERCENT = builder
                .comment("Shortened interval, as a percentage of the normal interval.")
                .defineInRange("waveIntervalShortenPercent", 25, 1, 100);
        FINAL_WAVE_TIMEOUT_SECONDS = builder
                .comment("The swarm ends this many seconds after the final wave started, even when creatures are still alive.")
                .defineInRange("finalWaveTimeoutSeconds", 180, 1, 3600);
        builder.pop();

        builder.comment("Commands").push("commands");
        PERMISSION_LEVEL = builder
                .comment("Permission level required to run /deeprock wave ...")
                .defineInRange("permissionLevel", 2, 0, 4);
        builder.pop();

        SPEC = builder.build();
    }

    private RockAndStoneConfig()
    {
    }
}
