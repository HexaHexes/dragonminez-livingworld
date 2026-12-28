package com.dmzlivingworld.config;

import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

/** World-specific Living World settings. Registered as a Forge SERVER config. */
public final class LivingWorldConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.IntValue NEARBY_FIGHTER_CAP;
    public static final ForgeConfigSpec.IntValue NEARBY_HOSTILE_CAP;
    public static final ForgeConfigSpec.IntValue MAX_REMEMBERED_DEAD_FIGHTERS;
    public static final ForgeConfigSpec.BooleanValue FACTION_ENCOUNTERS;
    public static final ForgeConfigSpec.BooleanValue DYNAMIC_ENCOUNTERS;
    public static final ForgeConfigSpec.BooleanValue RECURRING_FIGHTERS;
    public static final ForgeConfigSpec.IntValue LIVING_PRESENCE_TARGET;
    public static final ForgeConfigSpec.IntValue LIVING_PRESENCE_RADIUS;
    public static final ForgeConfigSpec.IntValue NPC_DESPAWN_PROTECTION_RADIUS;
    public static final ForgeConfigSpec.IntValue FACTION_RESIDENT_CAP;
    public static final ForgeConfigSpec.BooleanValue AUTOMATIC_POWER_SENSING;
    public static final ForgeConfigSpec.BooleanValue WORLD_INCIDENTS;
    public static final ForgeConfigSpec.BooleanValue WORLD_EVENT_ALERTS;
    public static final ForgeConfigSpec.IntValue WORLD_EVENT_ALERT_RADIUS;
    public static final ForgeConfigSpec.BooleanValue SOCIAL_TALK;
    public static final ForgeConfigSpec.IntValue TALK_BASE_GAIN;
    public static final ForgeConfigSpec.IntValue TALK_RELATIONSHIP_CAP;
    public static final ForgeConfigSpec.IntValue TALK_COOLDOWN_MIN_SECONDS;
    public static final ForgeConfigSpec.IntValue TALK_COOLDOWN_MAX_SECONDS;
    public static final ForgeConfigSpec.BooleanValue NPC_SOCIALIZING;
    public static final ForgeConfigSpec.IntValue NPC_CHAT_FREQUENCY_PERCENT;
    public static final ForgeConfigSpec.IntValue NPC_CHAOS_PERCENT;
    public static final ForgeConfigSpec.IntValue NPC_STRENGTH_PERCENT;
    public static final ForgeConfigSpec.DoubleValue LEVEL_MULTIPLIER_PER_SAGA;
    public static final ForgeConfigSpec.DoubleValue MAX_DEFENSE_MITIGATION;
    public static final ForgeConfigSpec.DoubleValue BP_VISUAL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue NPC_POWER_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue CAN_MEDITATION_PROC_SKILL_PROGRESSION;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WORLD_MENACES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_NPCS_ON_CREATIVE_MODE;
    public static final ForgeConfigSpec.IntValue WANTED_PRESSURE_DECAY_MINUTES;
    public static final ForgeConfigSpec.IntValue NPC_COMBAT_LIVES;
    public static final ForgeConfigSpec.IntValue MAX_COMPANIONS;
    public static final ForgeConfigSpec.IntValue COMPANION_RECRUIT_SCORE;
    public static final ForgeConfigSpec.IntValue RACIAL_SKILL_MINIMUM_ERA;
    public static final ForgeConfigSpec.IntValue MIN_SAGA_AGGRO_PLAYER;
    public static final ForgeConfigSpec.DoubleValue BRAWLER_MELEE_SHARE, BRAWLER_DEFENSE_SHARE, BRAWLER_KI_SHARE, BRAWLER_HEALTH_SHARE;
    public static final ForgeConfigSpec.DoubleValue MARTIAL_ARTIST_MELEE_SHARE, MARTIAL_ARTIST_DEFENSE_SHARE, MARTIAL_ARTIST_KI_SHARE, MARTIAL_ARTIST_HEALTH_SHARE;
    public static final ForgeConfigSpec.DoubleValue SPEED_FIGHTER_MELEE_SHARE, SPEED_FIGHTER_DEFENSE_SHARE, SPEED_FIGHTER_KI_SHARE, SPEED_FIGHTER_HEALTH_SHARE;
    public static final ForgeConfigSpec.DoubleValue GUARDIAN_MELEE_SHARE, GUARDIAN_DEFENSE_SHARE, GUARDIAN_KI_SHARE, GUARDIAN_HEALTH_SHARE;
    public static final ForgeConfigSpec.DoubleValue KI_SPECIALIST_MELEE_SHARE, KI_SPECIALIST_DEFENSE_SHARE, KI_SPECIALIST_KI_SHARE, KI_SPECIALIST_HEALTH_SHARE;
    public static final ForgeConfigSpec.IntValue NPC_GROWTH_PERCENT;
    public static final ForgeConfigSpec.BooleanValue ATTACK_MINECRAFT_MOBS;
    public static final ForgeConfigSpec.BooleanValue COMPANION_SAGA_HELP;
    public static final ForgeConfigSpec.BooleanValue IT_CARRIES_COMPANIONS;
    public static final ForgeConfigSpec.BooleanValue SENZU_SHARES_WITH_COMPANIONS;
    public static final ForgeConfigSpec.BooleanValue COMPANION_BEDTIME;
    public static final ForgeConfigSpec.BooleanValue POPO_HAIRCUT;
    public static final ForgeConfigSpec.IntValue COMPANION_GROWTH_CAP_SHARE;
    public static final ForgeConfigSpec.BooleanValue SPARKING_COMPANIONS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SPARKING_TOURNAMENTS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue TOURNAMENT_ENABLED;
    public static final ForgeConfigSpec.BooleanValue TOURNAMENT_RING_OUT;
    public static final ForgeConfigSpec.IntValue TOURNAMENT_RING_RADIUS;
    public static final ForgeConfigSpec.BooleanValue TOURNAMENT_RING_PROTECTION;
    public static final ForgeConfigSpec.DoubleValue TOURNAMENT_PRIZE_SCALE;
    public static final ForgeConfigSpec.BooleanValue LW_QUEST_TRACKER_ENABLED;
    public static final ForgeConfigSpec.BooleanValue LW_TRAINING_ENABLED;
    public static final ForgeConfigSpec.BooleanValue LW_TRAINING_CHAMBER_ENABLED;
    public static final ForgeConfigSpec.DoubleValue LW_TRAINING_CHAMBER_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue LW_TRAINING_LESSONS_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<String> LW_TRAINING_LESSON_TEACHER_NAME;
    public static final ForgeConfigSpec.IntValue LW_TRAINING_LESSON_REWARD_TP;
    public static final ForgeConfigSpec.IntValue LW_TRAINING_LESSON_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.BooleanValue LW_TRAINING_GODKI_ENABLED;
    public static final ForgeConfigSpec.BooleanValue WISH_SCREEN_ENABLED;
    public static final ForgeConfigSpec.BooleanValue LW_TRAINING_TRIALS_ENABLED;
    public static final ForgeConfigSpec.BooleanValue LW_TRIAL_UUB_ENABLED;
    public static final ForgeConfigSpec.BooleanValue LW_TRIAL_LIMIT_BREAKER_RITUAL;
    public static final ForgeConfigSpec.BooleanValue SPARKING_TRAINING_ENABLED;
    public static final ForgeConfigSpec.IntValue EARTH_GUARDIAN_RESPONSE_PERCENT;
    public static final ForgeConfigSpec.IntValue NPC_KI_MODE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> NPC_RACE_BLACKLIST;
    public static final ForgeConfigSpec.BooleanValue TREAT_RACE_BLACKLIST_AS_WHITELIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CAN_USE_CLOTHES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DIMENSION_WHITELIST;
    public static final ForgeConfigSpec.BooleanValue TREAT_DIMENSION_WHITELIST_AS_BLACKLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> COMPANION_DIMENSION_BLACKLIST;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment(
                "Dragon Mine Z: Living World — per-world/server settings.",
                "Most important options are also available from L -> Settings. Advanced values remain editable here.")
                .push("world");

        builder.push("population");
        NPC_RACE_BLACKLIST = builder.comment("DMZ race ids excluded from natural Living World NPC generation.")
                .defineListAllowEmpty(List.of("npcRaceBlacklist"), List.of(), LivingWorldConfig::isNonBlankId);
        TREAT_RACE_BLACKLIST_AS_WHITELIST = builder.comment("When true, npcRaceBlacklist becomes the exclusive allowed-race list.")
                .define("treatBlacklistAsWhitelist", false);
        CAN_USE_CLOTHES = builder.comment("Race ids whose NPC appearance may use the shared 22-outfit pool.")
                .defineListAllowEmpty(List.of("canUseClothes"), List.of("human", "saiyan", "namekian", "majin"), LivingWorldConfig::isNonBlankId);
        DIMENSION_WHITELIST = builder.comment("Dimension ids where natural Living World spawning is allowed.")
                .defineListAllowEmpty(List.of("dimensionWhitelist"), List.of("minecraft:overworld", "dragonminez:namek"), LivingWorldConfig::isNonBlankId);
        TREAT_DIMENSION_WHITELIST_AS_BLACKLIST = builder.comment("When true, dimensionWhitelist is treated as a blacklist instead.")
                .define("treatDimensionWhitelistAsBlacklist", false);
        COMPANION_DIMENSION_BLACKLIST = builder.comment("Dimensions companions will not follow their player into.")
                .defineListAllowEmpty(List.of("companionDimensionBlacklist"), List.of(
                        "dmzplus:cereal_orbit", "dmzplus:earth_orbit", "dmzplus:hell_planet_orbit",
                        "dmzplus:namek_orbit", "dmzplus:vampa_orbit", "dmzplus:vegeta_orbit",
                        "dmzplus:yardrat_orbit", "dmzplus:otherworld_space",
                        "dmzplus:universe_7_deep_space", "dragonminez:otherworld"), LivingWorldConfig::isNonBlankId);
        NEARBY_FIGHTER_CAP = builder.comment(
                        "Maximum Living World fighters naturally maintained near each player.",
                        "Large values increase active fighter AI cost; lowering this does not remove fighters who already exist.")
                .defineInRange("nearbyFighterCap", 20, 0, 4096);
        NEARBY_HOSTILE_CAP = builder.comment("Maximum naturally generated hostile Living World fighters near each player.")
                .defineInRange("nearbyHostileCap", 6, 0, 4096);
        MAX_REMEMBERED_DEAD_FIGHTERS = builder.comment(
                        "Maximum number of dead fighter profiles retained for afterlife spawning and Dragon Ball wishes.",
                        "When the limit is exceeded, the oldest retained death is forgotten first.")
                .defineInRange("maxRememberedDeadFighters", 20, 0, 4096);
        MAX_COMPANIONS = builder.comment("Maximum number of Living World companions a player may have.")
                .defineInRange("maxCompanions", 5, 0, 64);
                COMPANION_RECRUIT_SCORE = builder.comment("Minimum relationship score before a fighter accepts a travel invitation. 0 = anyone; 15 is the original Familiar gate.")
                .defineInRange("companionRecruitScore", 15, -100, 100);
        FACTION_RESIDENT_CAP = builder.comment("Maximum physical resident cell size that one faction territory can request. Still bounded by the local fighter cap.")
                .defineInRange("factionResidentCap", 15, 4, 512);
        builder.pop();

        builder.push("livingPresence");
        RECURRING_FIGHTERS = builder.comment(
                        "Allow persistent remembered fighters whose simulated lives are nearby to become real loaded NPCs.",
                        "No chunks are force-loaded and the normal local population cap still applies.")
                .define("enabled", true);
        LIVING_PRESENCE_TARGET = builder.comment(
                        "Preferred number of remembered people physically present near a player.",
                        "0 disables natural materialization without deleting memories.")
                .defineInRange("targetRememberedPeople", 2, 0, 128);
        LIVING_PRESENCE_RADIUS = builder.comment("Maximum approximate distance in blocks for a simulated remembered life to qualify for materialization.")
                .defineInRange("materializationRadius", 256, 96, 8192);
        NPC_DESPAWN_PROTECTION_RADIUS = builder.comment(
                        "Distance in blocks around a non-spectator player where loaded Living World fighters are protected from native despawn.",
                        "RC8 default is 288 blocks (3x the former hard-coded 96-block protection).")
                .defineInRange("npcDespawnProtectionRadius", 288, 96, 4096);
        builder.pop();

        builder.push("encounters");
        FACTION_ENCOUNTERS = builder.comment("Allow natural faction patrols/parties and regional faction presence.")
                .define("factionEncounters", true);
        DYNAMIC_ENCOUNTERS = builder.comment("Allow small scenes such as duels, clashes, rescues and ambushes.")
                .define("dynamicEncounters", true);
        WORLD_INCIDENTS = builder.comment("Allow slow history-driven incidents between fighters who already exist.")
                .define("worldIncidents", true);
        WORLD_EVENT_ALERTS = builder.comment("Notify nearby players when a noteworthy physical world event is happening so they can travel to its coordinates.")
                .define("eventAlerts", true);
        WORLD_EVENT_ALERT_RADIUS = builder.comment("Maximum distance in blocks for Living World coordinate/event alerts.")
                .defineInRange("eventAlertRadius", 1400, 128, 32768);
        builder.pop();

        builder.push("social");
        SOCIAL_TALK = builder.comment("Enable the low-pressure Talk interaction that lets strangers naturally become Familiar.")
                .define("talkEnabled", true);
        TALK_BASE_GAIN = builder.comment("Base relationship gain from a successful Talk before personality/social-nature adjustment.")
                .defineInRange("talkBaseGain", 2, 0, 50);
        TALK_RELATIONSHIP_CAP = builder.comment("Maximum personal relationship Talk alone can reach. Shared experiences are required above this value.")
                .defineInRange("talkRelationshipCap", 20, 0, 100);
        TALK_COOLDOWN_MIN_SECONDS = builder.comment("Minimum real gameplay seconds before the same persistent person can grant Talk progress again.")
                .defineInRange("talkCooldownMinSeconds", 120, 10, 86400);
        TALK_COOLDOWN_MAX_SECONDS = builder.comment("Maximum Talk cooldown. Values below the minimum are clamped at runtime.")
                .defineInRange("talkCooldownMaxSeconds", 240, 10, 86400);
        NPC_SOCIALIZING = builder.comment(
                        "Allow idle Living World fighters to have sparse, situation-aware conversations and build lightweight bonds with each other.",
                        "This also allows compatible NPC pairs to occasionally meditate together. It does not create chat spam or a second player relationship currency.")
                .define("npcSocializing", true);
        NPC_CHAT_FREQUENCY_PERCENT = builder.comment(
                        "How often autonomous Living World NPC conversations are attempted.",
                        "100 = the established normal cadence; 0 suppresses autonomous NPC chatter without disabling explicit Talk or authored scene dialogue; higher values make social chatter more frequent.")
                .defineInRange("npcChatFrequencyPercent", 100, 0, 500);
        builder.pop();

        builder.push("behavior");
        NPC_CHAOS_PERCENT = builder.comment(
                        "World activity: controls the pace of ambient NPC life and optional spontaneous fights.",
                        "100 = normal activity; lower values are calmer, higher values are busier.",
                        "Self-defense, explicit duels and intentional story/faction conflicts are unaffected.")
                .defineInRange("npcChaosPercent", 100, 0, 1000);
        NPC_STRENGTH_PERCENT = builder.comment(
                        "Living World fighter strength/difficulty baseline.",
                        "100 = normal current balance; lower values create a weaker population, higher values a stronger one.",
                        "This scales the world-era anchor used for NEW fighters and future earned progression ceilings.",
                        "Changing it does not rewrite the current BP of fighters who already exist and never directly matches NPC BP to the player.")
                .defineInRange("npcStrengthPercent", 100, 25, 1000);
        LEVEL_MULTIPLIER_PER_SAGA = builder.comment(
                        "Amount added to the Reference divisor for each completed saga.",
                        "With a positive value, the divisor is 1 + completed sagas times this value.",
                        "Zero disables saga divisor growth and restores the native divisor 2. Default: 1.5.")
                .defineInRange("levelMultiplierPerSaga", 1.5D, 0.0D, 1000.0D);
        MAX_DEFENSE_MITIGATION = builder.comment(
                        "Maximum fraction of one incoming hit that an NPC's flat Defense can remove.",
                        "0.7 means Defense can absorb at most 70%, so at least 30% always passes through.",
                        "Adaptive defense is not used by Living World NPCs.")
                .defineInRange("maxDefenseMitigation", 0.7D, 0.0D, 0.99D);
        BP_VISUAL_MULTIPLIER = builder.comment(
                        "Visual-only multiplier for Living World NPC Battle Power readings.",
                        "Affects scouters, Ki Sense, the fighter interaction menu and BP comparisons used by fusion.",
                        "Does not affect stats, effective/reference budgets, AI, training or real NPC BP.")
                .defineInRange("BpVisualMultiplier", 1.0D, 0.0D, 1_000_000.0D);
        NPC_POWER_MULTIPLIER = builder.comment(
                        "Final multiplier applied to the calculated world-era NPC Reference.",
                        "This changes natural NPC stat budgets, unlike the visual BP multiplier.")
                .defineInRange("npcPowerMultiplier", 1.0D, 0.0D, 1_000_000.0D);
        CAN_MEDITATION_PROC_SKILL_PROGRESSION = builder.comment(
                        "Allow Living World's integrated player meditation to trigger DMZ Skill Progression's mob-defeat skill roll every 10 seconds.",
                        "Each meditation stage uses its configured TP multiplier as the number of reward-roll opportunities.")
                .define("canMeditationProcSkillProgression", true);
        ENABLE_WORLD_MENACES = builder.comment("Enable World Menace spawning, activity and related faction content.")
                .define("enableWorldMenaces", true);
        ENABLE_NPCS_ON_CREATIVE_MODE = builder.comment(
                        "Allow natural Living World NPC spawning around players in Creative mode.",
                        "Disabled by default; spectator players never trigger natural NPC spawning.")
                .define("enableNpcsOnCreativeMode", false);
        WANTED_PRESSURE_DECAY_MINUTES = builder.comment(
                        "Minutes without a new unlawful action before player Wanted pressure falls by one star.",
                        "Set to 0 to disable natural Wanted decay.")
                .defineInRange("wantedPressureDecayMinutes", 60, 0, 10080);
        NPC_COMBAT_LIVES = builder.comment("How many combat defeats an ordinary NPC may survive before permanent death.")
                .defineInRange("npcCombatLives", 3, 1, 100);
        RACIAL_SKILL_MINIMUM_ERA = builder.comment(
                        "Minimum numeric world era required for newly spawned NPCs to have a racial skill above zero.",
                        "Era 0 means no saga is complete; default 1 unlocks racial skills after the first completed saga.")
                .defineInRange("racialSkillMinimumEra", 1, 0, 10000);
        MIN_SAGA_AGGRO_PLAYER = builder.comment(
                        "Minimum number of non-Movies sagas a player must complete before Living World NPCs may target that player first.",
                        "Self-defense, Spar and player-initiated combat are not blocked by this setting.")
                .defineInRange("minSagaAggroPlayer", 1, 0, 10000);
        builder.push("archetypeStatDistribution");
        builder.comment(
                "Fraction of the effective stat budget assigned to each real combat attribute.",
                "0.20 means 20%. Values are intentionally not normalized, so their sum may be below or above 1.0.",
                "Health share is added above the vanilla 20 HP baseline.");
        BRAWLER_MELEE_SHARE = share(builder, "brawlerMelee", .40D);
        BRAWLER_DEFENSE_SHARE = share(builder, "brawlerDefense", .20D);
        BRAWLER_KI_SHARE = share(builder, "brawlerKi", .20D);
        BRAWLER_HEALTH_SHARE = share(builder, "brawlerHealth", .20D);
        MARTIAL_ARTIST_MELEE_SHARE = share(builder, "martialArtistMelee", .275D);
        MARTIAL_ARTIST_DEFENSE_SHARE = share(builder, "martialArtistDefense", .25D);
        MARTIAL_ARTIST_KI_SHARE = share(builder, "martialArtistKi", .275D);
        MARTIAL_ARTIST_HEALTH_SHARE = share(builder, "martialArtistHealth", .20D);
        SPEED_FIGHTER_MELEE_SHARE = share(builder, "speedFighterMelee", .25D);
        SPEED_FIGHTER_DEFENSE_SHARE = share(builder, "speedFighterDefense", .25D);
        SPEED_FIGHTER_KI_SHARE = share(builder, "speedFighterKi", .25D);
        SPEED_FIGHTER_HEALTH_SHARE = share(builder, "speedFighterHealth", .25D);
        GUARDIAN_MELEE_SHARE = share(builder, "guardianMelee", .20D);
        GUARDIAN_DEFENSE_SHARE = share(builder, "guardianDefense", .30D);
        GUARDIAN_KI_SHARE = share(builder, "guardianKi", .20D);
        GUARDIAN_HEALTH_SHARE = share(builder, "guardianHealth", .30D);
        KI_SPECIALIST_MELEE_SHARE = share(builder, "kiSpecialistMelee", .20D);
        KI_SPECIALIST_DEFENSE_SHARE = share(builder, "kiSpecialistDefense", .20D);
        KI_SPECIALIST_KI_SHARE = share(builder, "kiSpecialistKi", .40D);
        KI_SPECIALIST_HEALTH_SHARE = share(builder, "kiSpecialistHealth", .20D);
        builder.pop();
        NPC_GROWTH_PERCENT = builder.comment(
                        "Living World fighter earned growth speed.",
                        "100 = normal progression; 0 freezes earned BP/legacy growth; values above 100 accelerate earned progression.",
                        "Applies to training, meditation, jogging and meaningful fights without directly matching NPC BP to the player.")
                .defineInRange("npcGrowthPercent", 100, 0, 1000);
        ATTACK_MINECRAFT_MOBS = builder.comment(
                        "Allow ordinary Living World fighters to initiate combat against Minecraft entities outside authored Living World conflicts.",
                        "Turning this off protects ordinary animals, pets, villagers and monsters from proactive LW combat. A registered companion can still defend its player from a Minecraft attacker; authored LW/faction/story conflicts remain intact.")
                .define("attackMinecraftMobs", true);
        COMPANION_SAGA_HELP = builder.comment(
                        "Allow a fighter travelling with the player to help against Dragon Mine Z saga enemies.",
                        "When disabled, companions still protect the player from Living World fighters and ordinary Minecraft threats.")
                .define("companionSagaHelp", true);
                IT_CARRIES_COMPANIONS = builder.comment("Instant Transmission brings travelling companions along immediately instead of waiting for the regroup catch-up.")
                .define("itCarriesCompanions", true);
                SENZU_SHARES_WITH_COMPANIONS = builder.comment("Right-clicking your travelling companion with a senzu bean heals them.")
                .define("senzuSharesWithCompanions", true);
        COMPANION_BEDTIME = builder.comment("At night a companion on the home order sleeps at the bed recorded with its home.")
                .define("companionBedtime", true);
        POPO_HAIRCUT = builder.comment("Mr. Popo gives your travelling companion a haircut when he stands within 8 blocks.")
                .define("popoHaircut", true);
        COMPANION_GROWTH_CAP_SHARE = builder.comment(
                        "Companion growth cap in percent of the owner's battle power; companion earned growth stops there while the world ceiling keeps applying.")
                .defineInRange("companionGrowthCapShare", 50, 10, 100);
        SPARKING_COMPANIONS_ENABLED = builder.comment(
                        "Sparking's companion system. Living World is the pack standard (issue #7 P6), so this defaults to false and the stand-down mixins idle Sparking's recruitment and companion tick. Set true to bring Sparking's companions back.")
                .define("sparkingCompanionsEnabled", false);
        SPARKING_TOURNAMENTS_ENABLED = builder.comment(
                        "Sparking's arena and tournament system. Living World's tournament is the pack standard (issue #14 A5), so this defaults to false and the stand-down mixins refuse its actions and stop its four tick drivers. Set true to bring Sparking's arena back.")
                .define("sparkingTournamentsEnabled", false);
        TOURNAMENT_ENABLED = builder.comment(
                        "Living World's tournament system (issue #14): signup brackets where each pairing races identical round fighters through sanctioned spars.")
                .define("tournamentEnabled", true);
        TOURNAMENT_RING_OUT = builder.comment(
                        "Leaving your ring during a tournament pairing loses it (Sparking's ring-out parity). false = only the normal distance draw applies.")
                .define("tournamentRingOut", true);
        TOURNAMENT_RING_RADIUS = builder.comment(
                        "Blocks around the spot a tournament pairing started at that count as its ring.")
                .defineInRange("tournamentRingRadius", 32, 8, 128);
        TOURNAMENT_RING_PROTECTION = builder.comment(
                        "Blocks inside a live tournament ring cannot be broken or built on - by fighters' ki, explosions, or players (Sparking's arena protection parity).")
                .define("tournamentRingProtection", true);
        TOURNAMENT_PRIZE_SCALE = builder.comment(
                        "Winner's tournament purse as a multiple of the base training-point formula (2.0 = four normal even-power battles); 0 = no purse. Paid on login when the winner was away (issue #14 A4).")
                .defineInRange("tournamentPrizeScale", 2.0, 0.0, 10.0);
        LW_QUEST_TRACKER_ENABLED = builder.comment(
                        "Living World faction requests become quest records in DragonMineZ's shared quest engine (issue #15 Q2): accept, completion and abandonment mirror into PlayerQuestData, the Now menu tracks them, and completion claims through the engine reward path.")
                .define("lwQuestTrackerEnabled", true);
        EARTH_GUARDIAN_RESPONSE_PERCENT = builder.comment(
                        "How frequently the Earth Guardian Corps responds to violence, crime and player-targeted emergencies when its existing response rules otherwise qualify.",
                        "100 = the established normal response frequency; 0 disables optional Corps response rolls; higher values make eligible responses more likely without changing faction reputation requirements or authored conflicts.")
                .defineInRange("earthGuardianResponsePercent", 100, 0, 500);
        builder.pop();

        builder.push("awareness");
        AUTOMATIC_POWER_SENSING = builder.comment("Show automatic nearby-power sensing notifications. Manual /lw sense is unaffected.")
                .define("automaticPowerSensing", true);
        builder.pop();

        builder.push("kiSecurity");
        NPC_KI_MODE = builder.comment(
                        "How Living World NPC Ki attacks interact with blocks. Player damage is unchanged in every Ki-enabled mode.",
                        "GUI order: Normal -> Player Blocks -> Player + World -> Ki Off.",
                        "Stored values preserve older worlds: 0 = Normal; 1 = Player + World; 2 = Ki Off; 3 = Player Blocks.",
                        "Player Blocks protects tracked player-placed blocks but still allows natural terrain destruction.",
                        "Player + World protects all blocks while NPC Ki can still hurt players.")
                .defineInRange("npcKiMode", 1, 0, 3);
        builder.pop();

        builder.push("training");
        LW_TRAINING_ENABLED = builder.comment(
                        "Master switch for Living World's training parity system (issue #16): time chamber, lessons, god ki and trials stand in for Sparking's overlapping training features.")
                .define("lwTrainingEnabled", true);
        LW_TRAINING_CHAMBER_ENABLED = builder.comment(
                        "Time chamber mastery accrual (issue #16 T3): while a player stands in dragonminez:time_chamber, grant the configured multiple of DragonMine Z's native passive form mastery rate; the base 1x rate keeps being granted everywhere.")
                .define("lwTrainingChamberEnabled", true);
        LW_TRAINING_CHAMBER_MULTIPLIER = builder.comment(
                        "Total in-chamber passive mastery rate as a multiple of the native rate; 10.0 = parity value (the chamber adds rate * (multiplier - 1) on top of the everywhere base).")
                .defineInRange("lwTrainingChamberMultiplier", 10.0, 1.0, 10.0);
        LW_TRAINING_LESSONS_ENABLED = builder.comment(
                        "Whis/Beerus lesson runs (issue #16 T4): strike-the-target drills run against a summoned training master. Requires lwTrainingEnabled.")
                .define("lwTrainingLessonsEnabled", true);
        LW_TRAINING_LESSON_TEACHER_NAME = builder.comment(
                        "Display name given to the summoned training master.")
                .define("lwTrainingLessonTeacherName", "Whis");
        LW_TRAINING_LESSON_REWARD_TP = builder.comment(
                        "DragonMine Z training points granted for passing a lesson; 0 disables the reward.")
                .defineInRange("lwTrainingLessonRewardTp", 25, 0, 100000);
        LW_TRAINING_LESSON_COOLDOWN_TICKS = builder.comment(
                        "Ticks before a player may start another lesson after passing one; prevents reward farming.")
                .defineInRange("lwTrainingLessonCooldownTicks", 6000, 0, 72000);
        LW_TRAINING_GODKI_ENABLED = builder.comment(
                        "God ki acquisition training (issue #16 T5): the Whis training menu, release drills,",
                        "meditations, chores, the exam and the divine ki grant. Requires lwTrainingEnabled.")
                .define("lwTrainingGodKiEnabled", true);
        WISH_SCREEN_ENABLED = builder
                .comment("Living World's wish screen replaces DMZ's own wish screen.")
                .define("lwWishScreenEnabled", true);
        LW_TRAINING_TRIALS_ENABLED = builder.comment(
                        "Master trials (issue #16 T7): the teachers' earned-skill trials - edge",
                        "bouts, the stance dance, the absorb trials and the release-control trials.",
                        "Requires lwTrainingEnabled.")
                .define("lwTrainingTrialsEnabled", true);
        LW_TRIAL_UUB_ENABLED = builder.comment(
                        "The Uub stance-dance trial (Majuub style). Requires lwTrainingTrialsEnabled.")
                .define("lwTrialUubEnabled", true);
        LW_TRIAL_LIMIT_BREAKER_RITUAL = builder.comment(
                        "The limit-breaker trial runs the donor ritual (true) or grants instantly",
                        "when the other needs are met (false).")
                .define("lwTrialLimitBreakerRitual", true);
        SPARKING_TRAINING_ENABLED = builder.comment(
                        "Sparking's own training entry (Whis/Beerus dialogue, the master trials)",
                        "stays reachable while true. Living World's trials are the pack standard;",
                        "flip this false at the stand-down to fence Sparking's trainers off (T8).")
                .define("sparkingTrainingEnabled", true);
        builder.pop();

        builder.pop();
        SPEC = builder.build();
    }

    private LivingWorldConfig() {}

    private static ForgeConfigSpec.DoubleValue share(ForgeConfigSpec.Builder builder, String name, double defaultValue) {
        return builder.defineInRange(name, defaultValue, 0.0D, 10.0D);
    }

    private static boolean isNonBlankId(Object value) { return value instanceof String s && !s.isBlank(); }
    public static List<String> npcRaceBlacklist() { return NPC_RACE_BLACKLIST.get().stream().map(String::valueOf).map(s -> s.toLowerCase(java.util.Locale.ROOT)).toList(); }
    public static boolean npcRaceListContains(String... ids) {
        if (ids == null) return false;
        for (String id : ids) if (containsId(NPC_RACE_BLACKLIST.get(), id)) return true;
        return false;
    }
    public static boolean treatRaceBlacklistAsWhitelist() { return TREAT_RACE_BLACKLIST_AS_WHITELIST.get(); }
    public static List<String> canUseClothes() { return CAN_USE_CLOTHES.get().stream().map(String::valueOf).map(s -> s.toLowerCase(java.util.Locale.ROOT)).toList(); }
    public static boolean raceCanUseClothes(String id) { return containsId(CAN_USE_CLOTHES.get(), id); }
    public static List<String> dimensionWhitelist() { return DIMENSION_WHITELIST.get().stream().map(String::valueOf).map(s -> s.toLowerCase(java.util.Locale.ROOT)).toList(); }
    /** Allocation-free hot-path membership check; config lists can still change live. */
    public static boolean dimensionListContains(String id) {
        return containsId(DIMENSION_WHITELIST.get(), id);
    }
    public static boolean treatDimensionWhitelistAsBlacklist() { return TREAT_DIMENSION_WHITELIST_AS_BLACKLIST.get(); }
    public static List<String> companionDimensionBlacklist() { return COMPANION_DIMENSION_BLACKLIST.get().stream()
            .map(String::valueOf).map(s -> s.toLowerCase(java.util.Locale.ROOT)).toList(); }
    /** Allocation-free hot-path membership check; config lists can still change live. */
    public static boolean companionDimensionBlacklistContains(String id) {
        return containsId(COMPANION_DIMENSION_BLACKLIST.get(), id);
    }

    private static boolean containsId(List<? extends Object> configured, String sought) {
        if (configured == null || configured.isEmpty() || sought == null) return false;
        for (Object value : configured) {
            if (value != null && sought.equalsIgnoreCase(String.valueOf(value).trim())) return true;
        }
        return false;
    }

    /** Retained in the network snapshot for compatibility with older 1.9 release candidates. */
    public static int activityPreset() { return 2; }
    public static int nearbyFighterCap() { return NEARBY_FIGHTER_CAP.get(); }
    public static int nearbyHostileCap() { return Math.min(NEARBY_HOSTILE_CAP.get(), nearbyFighterCap()); }
    public static boolean factionEncounters() { return FACTION_ENCOUNTERS.get(); }
    public static boolean dynamicEncounters() { return DYNAMIC_ENCOUNTERS.get(); }
    public static boolean recurringFighters() { return RECURRING_FIGHTERS.get(); }
    public static int livingPresenceTarget() {
        return LIVING_PRESENCE_TARGET.get();
    }
    public static int livingPresenceRadius() { return LIVING_PRESENCE_RADIUS.get(); }
    public static int npcDespawnProtectionRadius() { return NPC_DESPAWN_PROTECTION_RADIUS.get(); }
    public static int factionResidentCap() { return FACTION_RESIDENT_CAP.get(); }
    public static boolean automaticPowerSensing() { return AUTOMATIC_POWER_SENSING.get(); }
    public static boolean worldIncidents() { return WORLD_INCIDENTS.get(); }
    public static boolean worldEventAlerts() { return WORLD_EVENT_ALERTS.get(); }
    public static int worldEventAlertRadius() { return WORLD_EVENT_ALERT_RADIUS.get(); }
    public static boolean socialTalk() { return SOCIAL_TALK.get(); }
    public static int talkBaseGain() { return TALK_BASE_GAIN.get(); }
    public static int talkRelationshipCap() { return TALK_RELATIONSHIP_CAP.get(); }
    public static int talkCooldownMinSeconds() { return TALK_COOLDOWN_MIN_SECONDS.get(); }
    public static int talkCooldownMaxSeconds() { return Math.max(talkCooldownMinSeconds(), TALK_COOLDOWN_MAX_SECONDS.get()); }
    public static boolean npcSocializing() { return NPC_SOCIALIZING.get(); }
    public static int npcChatFrequencyPercent() { return NPC_CHAT_FREQUENCY_PERCENT.get(); }
    public static double npcChatFrequencyScale() { return npcChatFrequencyPercent() / 100.0D; }

    /**
     * Scale an autonomous chatter probability while preserving the established DEV4 cadence at 100%.
     * Authored/explicit dialogue does not call this helper.
     */
    public static float scaledNpcChatChance(float baseChance) {
        if (baseChance <= 0.0F) return 0.0F;
        double scale = npcChatFrequencyScale();
        if (scale <= 0.0D) return 0.0F;
        return (float)Math.min(1.0D, baseChance * scale);
    }

    /**
     * Scale autonomous chatter cooldowns inversely with the configured frequency.
     * 100% returns the exact pre-2.1 delay; 50% doubles it; 200% halves it.
     */
    public static long scaledNpcChatDelay(long baseDelayTicks) {
        if (baseDelayTicks <= 0L) return 0L;
        double scale = npcChatFrequencyScale();
        if (scale <= 0.0D) return Long.MAX_VALUE / 4L;
        return Math.max(1L, Math.round(baseDelayTicks / scale));
    }
    public static int npcChaosPercent() { return NPC_CHAOS_PERCENT.get(); }
    public static int npcStrengthPercent() { return NPC_STRENGTH_PERCENT.get(); }
    public static double levelMultiplierPerSaga() { return LEVEL_MULTIPLIER_PER_SAGA.get(); }
    public static double maxDefenseMitigation() { return MAX_DEFENSE_MITIGATION.get(); }
    public static double bpVisualMultiplier() { return BP_VISUAL_MULTIPLIER.get(); }
    public static double npcPowerMultiplier() { return NPC_POWER_MULTIPLIER.get(); }
    public static int maxRememberedDeadFighters() { return MAX_REMEMBERED_DEAD_FIGHTERS.get(); }
    public static int maxCompanions() { return MAX_COMPANIONS.get(); }
    public static int companionRecruitScore() { return COMPANION_RECRUIT_SCORE.get(); }
    public static boolean itCarriesCompanions() { return IT_CARRIES_COMPANIONS.get(); }
    public static boolean senzuSharesWithCompanions() { return SENZU_SHARES_WITH_COMPANIONS.get(); }
    public static boolean companionBedtime() { return COMPANION_BEDTIME.get(); }
    public static boolean popoHaircut() { return POPO_HAIRCUT.get(); }
    public static int companionGrowthCapShare() { return COMPANION_GROWTH_CAP_SHARE.get(); }
    public static boolean sparkingCompanionsEnabled() { return SPARKING_COMPANIONS_ENABLED.get(); }
    public static boolean sparkingTournamentsEnabled() { return SPARKING_TOURNAMENTS_ENABLED.get(); }
    public static boolean tournamentEnabled() { return TOURNAMENT_ENABLED.get(); }
    public static boolean tournamentRingOut() { return TOURNAMENT_RING_OUT.get(); }
    public static int tournamentRingRadius() { return TOURNAMENT_RING_RADIUS.get(); }
    public static boolean tournamentRingProtection() { return TOURNAMENT_RING_PROTECTION.get(); }
    public static double tournamentPrizeScale() { return TOURNAMENT_PRIZE_SCALE.get(); }
    public static boolean lwQuestTrackerEnabled() { return LW_QUEST_TRACKER_ENABLED.get(); }
    public static boolean lwTrainingEnabled() { return LW_TRAINING_ENABLED.get(); }
    public static boolean lwTrainingChamberEnabled() { return LW_TRAINING_CHAMBER_ENABLED.get(); }
    public static double lwTrainingChamberMultiplier() { return LW_TRAINING_CHAMBER_MULTIPLIER.get(); }
    public static boolean lwTrainingLessonsEnabled() { return LW_TRAINING_LESSONS_ENABLED.get(); }
    public static String lwTrainingLessonTeacherName() { return LW_TRAINING_LESSON_TEACHER_NAME.get(); }
    public static int lwTrainingLessonRewardTp() { return LW_TRAINING_LESSON_REWARD_TP.get(); }
    public static int lwTrainingLessonCooldownTicks() { return LW_TRAINING_LESSON_COOLDOWN_TICKS.get(); }
    public static boolean lwTrainingGodKiEnabled() { return LW_TRAINING_GODKI_ENABLED.get(); }
    public static boolean lwWishScreenEnabled() { return WISH_SCREEN_ENABLED.get(); }
    public static boolean lwTrainingTrialsEnabled() { return LW_TRAINING_TRIALS_ENABLED.get(); }
    public static boolean lwTrialUubEnabled() { return LW_TRIAL_UUB_ENABLED.get(); }
    public static boolean lwTrialLimitBreakerRitual() { return LW_TRIAL_LIMIT_BREAKER_RITUAL.get(); }
    public static boolean sparkingTrainingEnabled() { return SPARKING_TRAINING_ENABLED.get(); }
    public static boolean canMeditationProcSkillProgression() { return CAN_MEDITATION_PROC_SKILL_PROGRESSION.get(); }
    public static boolean worldMenacesEnabled() { return ENABLE_WORLD_MENACES.get(); }
    public static boolean npcsEnabledOnCreativeMode() { return ENABLE_NPCS_ON_CREATIVE_MODE.get(); }
    public static int wantedPressureDecayMinutes() { return WANTED_PRESSURE_DECAY_MINUTES.get(); }
    public static int npcCombatLives() { return NPC_COMBAT_LIVES.get(); }
    public static int racialSkillMinimumEra() { return RACIAL_SKILL_MINIMUM_ERA.get(); }
    public static int minSagaAggroPlayer() { return MIN_SAGA_AGGRO_PLAYER.get(); }
    public static double npcStrengthScale() { return npcStrengthPercent() / 100.0D; }
    public static int npcGrowthPercent() { return NPC_GROWTH_PERCENT.get(); }
    public static double npcGrowthScale() { return npcGrowthPercent() / 100.0D; }
    public static boolean attackMinecraftMobs() { return ATTACK_MINECRAFT_MOBS.get(); }
    public static boolean companionSagaHelp() { return COMPANION_SAGA_HELP.get(); }
    public static int earthGuardianResponsePercent() { return EARTH_GUARDIAN_RESPONSE_PERCENT.get(); }
    public static double earthGuardianResponseScale() { return earthGuardianResponsePercent() / 100.0D; }
    public static double ambientConflictRoll() {
        // 100% is the normal frequency. This multiplier gates optional free-roaming
        // aggression; explicit targets, self-defense and intentional conflicts bypass it.
        return 0.002D * (npcChaosPercent() / 100.0D);
    }
    public static int npcKiMode() { return NPC_KI_MODE.get(); }

    public static int naturalCheckIntervalTicks() {
        // Below 100%, fewer population opportunities are evaluated. At and above 100%,
        // keep a stable cadence and scale the NUMBER of opportunities instead of squeezing
        // one probability toward 100%; this makes 500% genuinely feel about five times busier.
        int chaos = npcChaosPercent();
        if (chaos <= 0) return 1200;
        if (chaos >= 100) return 400;
        return clamp((int)Math.round(400.0D * 100.0D / Math.max(10, chaos)), 400, 4000);
    }

    public static int naturalActivityAttempts() {
        int chaos = npcChaosPercent();
        if (chaos <= 0) return 0;
        return clamp((int)Math.ceil(chaos / 100.0D), 1, 10);
    }

    public static double naturalSpawnRoll() {
        int chaos = npcChaosPercent();
        if (chaos <= 0) return 0.0D;
        // Each opportunity uses the 100% baseline roll. Higher activity is represented by
        // additional opportunities rather than a saturated single roll.
        return 0.40D * Math.min(1.0D, chaos / 100.0D);
    }

    public static double ambientActivityStartChance() {
        int chaos = npcChaosPercent();
        if (chaos <= 0) return 0.0D;
        return Math.min(0.90D, 0.20D * Math.max(0.10D, chaos / 100.0D));
    }

    public static int ambientActivityDelay(int normalTicks) {
        int chaos = npcChaosPercent();
        if (chaos <= 0) return Math.max(normalTicks, 2400);
        double scale = Math.max(0.10D, chaos / 100.0D);
        return clamp((int)Math.round(normalTicks / scale), 120, 12000);
    }

    public static Snapshot snapshot() {
        return new Snapshot(activityPreset(), nearbyFighterCap(), nearbyHostileCap(), factionEncounters(),
                dynamicEncounters(), recurringFighters(), LIVING_PRESENCE_TARGET.get(), livingPresenceRadius(), factionResidentCap(),
                automaticPowerSensing(), worldIncidents(), worldEventAlerts(), worldEventAlertRadius(),
                socialTalk(), talkBaseGain(), talkRelationshipCap(), talkCooldownMinSeconds(), talkCooldownMaxSeconds(),
                npcSocializing(), npcChaosPercent(), companionSagaHelp(), npcKiMode(), npcStrengthPercent(), npcGrowthPercent(), attackMinecraftMobs(),
                npcChatFrequencyPercent(), earthGuardianResponsePercent(), maxRememberedDeadFighters(), maxCompanions(), npcDespawnProtectionRadius(),
                levelMultiplierPerSaga(), maxDefenseMitigation(), bpVisualMultiplier(), npcPowerMultiplier(), canMeditationProcSkillProgression(),
                npcRaceBlacklist(), treatRaceBlacklistAsWhitelist(), canUseClothes(), dimensionWhitelist(), treatDimensionWhitelistAsBlacklist(), companionDimensionBlacklist(),
                archetypeShares(), worldMenacesEnabled(), wantedPressureDecayMinutes(), npcCombatLives(), racialSkillMinimumEra(), npcsEnabledOnCreativeMode());
    }

    public static void apply(Snapshot value) {
        if (value == null) return;
        int nearby = clamp(value.nearbyFighterCap(), 0, 4096);
        NEARBY_FIGHTER_CAP.set(nearby);
        NEARBY_HOSTILE_CAP.set(clamp(value.nearbyHostileCap(), 0, nearby));
        FACTION_ENCOUNTERS.set(value.factionEncounters());
        DYNAMIC_ENCOUNTERS.set(value.dynamicEncounters());
        RECURRING_FIGHTERS.set(value.recurringFighters());
        LIVING_PRESENCE_TARGET.set(clamp(value.livingPresenceTargetBase(), 0, 128));
        LIVING_PRESENCE_RADIUS.set(clamp(value.livingPresenceRadius(), 96, 8192));
        FACTION_RESIDENT_CAP.set(clamp(value.factionResidentCap(), 4, 512));
        AUTOMATIC_POWER_SENSING.set(value.automaticPowerSensing());
        WORLD_INCIDENTS.set(value.worldIncidents());
        WORLD_EVENT_ALERTS.set(value.worldEventAlerts());
        WORLD_EVENT_ALERT_RADIUS.set(clamp(value.worldEventAlertRadius(), 128, 32768));
        SOCIAL_TALK.set(value.socialTalk());
        TALK_BASE_GAIN.set(clamp(value.talkBaseGain(), 0, 50));
        TALK_RELATIONSHIP_CAP.set(clamp(value.talkRelationshipCap(), 0, 100));
        int min = clamp(value.talkCooldownMinSeconds(), 10, 86400);
        TALK_COOLDOWN_MIN_SECONDS.set(min);
        TALK_COOLDOWN_MAX_SECONDS.set(clamp(value.talkCooldownMaxSeconds(), min, 86400));
        NPC_SOCIALIZING.set(value.npcSocializing());
        NPC_CHAT_FREQUENCY_PERCENT.set(clamp(value.npcChatFrequencyPercent(), 0, 500));
        NPC_CHAOS_PERCENT.set(clamp(value.npcChaosPercent(), 0, 1000));
        NPC_STRENGTH_PERCENT.set(clamp(value.npcStrengthPercent(), 25, 1000));
        NPC_GROWTH_PERCENT.set(clamp(value.npcGrowthPercent(), 0, 1000));
        ATTACK_MINECRAFT_MOBS.set(value.attackMinecraftMobs());
        COMPANION_SAGA_HELP.set(value.companionSagaHelp());
        EARTH_GUARDIAN_RESPONSE_PERCENT.set(clamp(value.earthGuardianResponsePercent(), 0, 500));
        NPC_KI_MODE.set(clamp(value.npcKiMode(), 0, 3));
        MAX_REMEMBERED_DEAD_FIGHTERS.set(clamp(value.maxRememberedDeadFighters(), 0, 4096));
        MAX_COMPANIONS.set(clamp(value.maxCompanions(), 0, 64));
        NPC_DESPAWN_PROTECTION_RADIUS.set(clamp(value.npcDespawnProtectionRadius(), 96, 4096));
        LEVEL_MULTIPLIER_PER_SAGA.set(clamp(value.levelMultiplierPerSaga(), 0D, 1000D));
        MAX_DEFENSE_MITIGATION.set(clamp(value.maxDefenseMitigation(), 0D, .99D));
        BP_VISUAL_MULTIPLIER.set(clamp(value.bpVisualMultiplier(), 0D, 1_000_000D));
        NPC_POWER_MULTIPLIER.set(clamp(value.npcPowerMultiplier(), 0D, 1_000_000D));
        CAN_MEDITATION_PROC_SKILL_PROGRESSION.set(value.canMeditationProcSkillProgression());
        ENABLE_WORLD_MENACES.set(value.worldMenacesEnabled());
        ENABLE_NPCS_ON_CREATIVE_MODE.set(value.npcsEnabledOnCreativeMode());
        WANTED_PRESSURE_DECAY_MINUTES.set(clamp(value.wantedPressureDecayMinutes(), 0, 10080));
        NPC_COMBAT_LIVES.set(clamp(value.npcCombatLives(), 1, 100));
        RACIAL_SKILL_MINIMUM_ERA.set(clamp(value.racialSkillMinimumEra(), 0, 10000));
        NPC_RACE_BLACKLIST.set(List.copyOf(value.npcRaceBlacklist()));
        TREAT_RACE_BLACKLIST_AS_WHITELIST.set(value.treatRaceBlacklistAsWhitelist());
        CAN_USE_CLOTHES.set(List.copyOf(value.canUseClothes()));
        DIMENSION_WHITELIST.set(List.copyOf(value.dimensionWhitelist()));
        TREAT_DIMENSION_WHITELIST_AS_BLACKLIST.set(value.treatDimensionWhitelistAsBlacklist());
        COMPANION_DIMENSION_BLACKLIST.set(List.copyOf(value.companionDimensionBlacklist()));
        applyArchetypeShares(value.archetypeShares());
        // ConfigValue#set updates the loaded Forge config in memory; explicitly save the
        // shared SERVER config after a GUI edit so world settings survive a restart.
        NEARBY_FIGHTER_CAP.save();
    }

    public static Snapshot defaults() {
        return new Snapshot(2, 20, 6, true, true, true, 2, 256, 15,
                true, true, true, 1400, true, 2, 20, 120, 240, true, 100, true, 1, 100, 100, true, 100, 100,
                20, 5, 288, 5D, .7D, 1D, 1D, true, List.of(), false,
                List.of("human", "saiyan", "namekian", "majin"), List.of("minecraft:overworld", "dragonminez:namek"), false,
                List.of("dmzplus:cereal_orbit", "dmzplus:earth_orbit", "dmzplus:hell_planet_orbit", "dmzplus:namek_orbit", "dmzplus:vampa_orbit", "dmzplus:vegeta_orbit", "dmzplus:yardrat_orbit", "dmzplus:otherworld_space", "dmzplus:universe_7_deep_space", "dragonminez:otherworld"),
                List.of(.20,.10,.06,.64, .17,.14,.17,.52, .15,.08,.15,.62, .10,.20,.10,.60, .06,.10,.20,.64), true, 60, 3, 1, false);
    }

    private static List<Double> archetypeShares() {
        return List.of(BRAWLER_MELEE_SHARE.get(), BRAWLER_DEFENSE_SHARE.get(), BRAWLER_KI_SHARE.get(), BRAWLER_HEALTH_SHARE.get(),
                MARTIAL_ARTIST_MELEE_SHARE.get(), MARTIAL_ARTIST_DEFENSE_SHARE.get(), MARTIAL_ARTIST_KI_SHARE.get(), MARTIAL_ARTIST_HEALTH_SHARE.get(),
                SPEED_FIGHTER_MELEE_SHARE.get(), SPEED_FIGHTER_DEFENSE_SHARE.get(), SPEED_FIGHTER_KI_SHARE.get(), SPEED_FIGHTER_HEALTH_SHARE.get(),
                GUARDIAN_MELEE_SHARE.get(), GUARDIAN_DEFENSE_SHARE.get(), GUARDIAN_KI_SHARE.get(), GUARDIAN_HEALTH_SHARE.get(),
                KI_SPECIALIST_MELEE_SHARE.get(), KI_SPECIALIST_DEFENSE_SHARE.get(), KI_SPECIALIST_KI_SHARE.get(), KI_SPECIALIST_HEALTH_SHARE.get());
    }

    private static void applyArchetypeShares(List<Double> values) {
        if (values == null || values.size() != 20) return;
        ForgeConfigSpec.DoubleValue[] targets = {BRAWLER_MELEE_SHARE,BRAWLER_DEFENSE_SHARE,BRAWLER_KI_SHARE,BRAWLER_HEALTH_SHARE,
                MARTIAL_ARTIST_MELEE_SHARE,MARTIAL_ARTIST_DEFENSE_SHARE,MARTIAL_ARTIST_KI_SHARE,MARTIAL_ARTIST_HEALTH_SHARE,
                SPEED_FIGHTER_MELEE_SHARE,SPEED_FIGHTER_DEFENSE_SHARE,SPEED_FIGHTER_KI_SHARE,SPEED_FIGHTER_HEALTH_SHARE,
                GUARDIAN_MELEE_SHARE,GUARDIAN_DEFENSE_SHARE,GUARDIAN_KI_SHARE,GUARDIAN_HEALTH_SHARE,
                KI_SPECIALIST_MELEE_SHARE,KI_SPECIALIST_DEFENSE_SHARE,KI_SPECIALIST_KI_SHARE,KI_SPECIALIST_HEALTH_SHARE};
        for (int i=0;i<targets.length;i++) targets[i].set(clamp(values.get(i), 0D, 10D));
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }

    public record Snapshot(int activityPreset, int nearbyFighterCap, int nearbyHostileCap,
                           boolean factionEncounters, boolean dynamicEncounters, boolean recurringFighters,
                           int livingPresenceTargetBase, int livingPresenceRadius, int factionResidentCap,
                           boolean automaticPowerSensing, boolean worldIncidents,
                           boolean worldEventAlerts, int worldEventAlertRadius,
                           boolean socialTalk, int talkBaseGain, int talkRelationshipCap,
                           int talkCooldownMinSeconds, int talkCooldownMaxSeconds,
                           boolean npcSocializing, int npcChaosPercent, boolean companionSagaHelp, int npcKiMode,
                           int npcStrengthPercent, int npcGrowthPercent, boolean attackMinecraftMobs,
                           int npcChatFrequencyPercent, int earthGuardianResponsePercent,
                           int maxRememberedDeadFighters, int maxCompanions, int npcDespawnProtectionRadius,
                           double levelMultiplierPerSaga, double maxDefenseMitigation, double bpVisualMultiplier, double npcPowerMultiplier,
                           boolean canMeditationProcSkillProgression, List<String> npcRaceBlacklist,
                           boolean treatRaceBlacklistAsWhitelist, List<String> canUseClothes,
                           List<String> dimensionWhitelist, boolean treatDimensionWhitelistAsBlacklist, List<String> companionDimensionBlacklist,
                           List<Double> archetypeShares, boolean worldMenacesEnabled, int wantedPressureDecayMinutes, int npcCombatLives,
                           int racialSkillMinimumEra, boolean npcsEnabledOnCreativeMode) {}
}
