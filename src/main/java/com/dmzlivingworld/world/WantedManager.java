package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.entity.FighterAlignment;
import com.dmzlivingworld.entity.LWEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Npc;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 1.5 factual wanted system. It never invents criminals, crimes or bonus power.
 * A Living World fighter enters the registry only after an unlawful act that really
 * occurred in-world, and a respawn uses that same fighter's saved profile.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WantedManager {
    private static final String TRACK_KEY = "DMZLivingWorldWantedTrack";
    private static final String PLAYER_WANTED = "DMZLivingWorldPlayerWanted";
    private static final String PLAYER_KILLS = "UnlawfulKills";
    private static final String PLAYER_CIVILIANS = "UnlawfulCivilianKills";
    private static final String PLAYER_ALLIES = "UnlawfulAllyKills";
    private static final String PLAYER_NEUTRALS = "UnlawfulNeutralKills";
    private static final String PLAYER_LEVEL = "WantedLevel";
    private static final String PLAYER_CRIME = "Crime";
    private static final String NON_FIGHTER_AGGRESSOR = "DMZLWNonFighterAggressor";
    private static final String NON_FIGHTER_STARTED = "DMZLWNonFighterStarted";
    private static final String NON_FIGHTER_AGGRESSOR_UNTIL = "DMZLWNonFighterAggressorUntil";
    private static final long NON_FIGHTER_AGGRESSION_TICKS = 20L * 120L;
    private static final int PLAYER_WANTED_THRESHOLD = 6;
    private WantedManager() {}

    /**
     * Preserve first-hand self-defense provenance for civilian-like, non-LW entities. Their
     * target can be cleared before death, so inspecting only the fighter's current target in
     * {@link #onDeath(LivingDeathEvent)} would incorrectly turn retaliation into a crime.
     */
    @SubscribeEvent
    public static void onFighterNonFighterDamage(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled()) return;
        Entity source = event.getSource().getEntity();
        LivingEntity hurtEntity = event.getEntity();
        if (event.getEntity() instanceof AmbientFighterEntity fighter
                && source instanceof LivingEntity aggressor
                && !(aggressor instanceof AmbientFighterEntity)
                && !(aggressor instanceof ServerPlayer)) {
            recordFirstNonFighterAggression(fighter, aggressor, true);
            return;
        }
        if (source instanceof AmbientFighterEntity fighter
                && !(hurtEntity instanceof AmbientFighterEntity)
                && !(hurtEntity instanceof ServerPlayer)) {
            recordFirstNonFighterAggression(fighter, hurtEntity, false);
        }
    }

    private static void recordFirstNonFighterAggression(AmbientFighterEntity fighter,
                                                         LivingEntity other,
                                                         boolean otherStarted) {
        CompoundTag data = fighter.getPersistentData();
        long now = fighter.level().getGameTime();
        boolean sameActiveEncounter = data.hasUUID(NON_FIGHTER_AGGRESSOR)
                && other.getUUID().equals(data.getUUID(NON_FIGHTER_AGGRESSOR))
                && data.getLong(NON_FIGHTER_AGGRESSOR_UNTIL) >= now;
        if (!sameActiveEncounter) {
            data.putUUID(NON_FIGHTER_AGGRESSOR, other.getUUID());
            data.putBoolean(NON_FIGHTER_STARTED, otherStarted);
        }
        data.putLong(NON_FIGHTER_AGGRESSOR_UNTIL,
                now + NON_FIGHTER_AGGRESSION_TICKS);
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (!(event.getOriginal() instanceof ServerPlayer original) || !(event.getEntity() instanceof ServerPlayer clone)) return;
        if (original.getPersistentData().contains(PLAYER_WANTED, net.minecraft.nbt.Tag.TAG_COMPOUND))
            clone.getPersistentData().put(PLAYER_WANTED, original.getPersistentData().getCompound(PLAYER_WANTED).copy());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long overworldTime = event.getServer().overworld().getGameTime();
        if (overworldTime % 200L == 0L) WantedWorldData.get(event.getServer().overworld()).purgeWorldMenaces();
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (overworldTime % 20L == 0L) tickPlayerWantedDecay(player, overworldTime);
            if (!(player.level() instanceof ServerLevel level) || !LivingWorldDimensions.isSupported(level)) continue;
            if (player.isCreative() || player.isSpectator()) continue;
            long time = level.getGameTime();
            if (Math.floorMod(time + player.getUUID().hashCode(), 80) == 0) {
                tickTracker(player, WantedWorldData.get(level));
            }
        }
    }


    public static boolean isPlayerWanted(ServerPlayer player) {
        return player != null && player.getPersistentData().getCompound(PLAYER_WANTED).getInt(PLAYER_LEVEL) > 0;
    }

    public static int playerWantedSeverity(ServerPlayer player) {
        return player == null ? 0 : Math.max(0, Math.min(5, player.getPersistentData().getCompound(PLAYER_WANTED).getInt(PLAYER_LEVEL)));
    }

    public static int playerUnlawfulKills(ServerPlayer player) {
        return player == null ? 0 : Math.max(0, player.getPersistentData().getCompound(PLAYER_WANTED).getInt(PLAYER_KILLS));
    }

    public static String playerWantedCrime(ServerPlayer player) {
        if (player == null) return "";
        return player.getPersistentData().getCompound(PLAYER_WANTED).getString(PLAYER_CRIME);
    }

    /** Converts persisted factual crime summaries, including old saves, into client-localized payloads. */
    public static String localizedCrime(String crime) {
        if (crime == null || crime.isBlank() || com.dmzlivingworld.client.LWLang.isSpeechKey(crime)) return crime == null ? "" : crime;
        java.util.regex.Matcher count = java.util.regex.Pattern.compile("killing (\\d+) (non-combatants?|non-hostile fighters?|all(?:y|ies))", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(crime);
        if (count.matches()) {
            String kind = count.group(2).toLowerCase(java.util.Locale.ROOT);
            String key = kind.startsWith("non-combatant") ? "non_combatant" : kind.startsWith("non-hostile") ? "non_hostile" : "ally";
            return com.dmzlivingworld.client.LWLang.speechKey("label.wanted_crime." + key, crime, count.group(1));
        }
        java.util.regex.Matcher player = java.util.regex.Pattern.compile("killing the player (\\d+) times?", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(crime);
        if (player.matches()) return com.dmzlivingworld.client.LWLang.speechKey("label.wanted_crime.player", crime, player.group(1));
        return crime;
    }

    public static boolean shouldFactionPursuePlayer(WorldFaction faction, ServerPlayer player) {
        if (faction == null || player == null || !isPlayerWanted(player)) return false;
        return faction.alignment() == FighterAlignment.GOOD
                || faction.structure() == FactionStructure.GUARD
                || faction.structure() == FactionStructure.ORDER
                || faction.ethos() == FactionEthos.WANDERING_GUARD
                || faction.ethos() == FactionEthos.NAMEK_WARDENS;
    }

    private static void recordPlayerCrime(ServerPlayer player, AmbientFighterEntity victim, boolean ally) {
        CompoundTag root = player.getPersistentData().getCompound(PLAYER_WANTED);
        int weight = victim.isNonCombatant() ? 2 : ally ? 2 : 1;
        root.putInt(PLAYER_KILLS, Math.min(Integer.MAX_VALUE, Math.max(0, root.getInt(PLAYER_KILLS)) + weight));
        if (victim.isNonCombatant()) root.putInt(PLAYER_CIVILIANS, root.getInt(PLAYER_CIVILIANS) + 1);
        else if (ally) root.putInt(PLAYER_ALLIES, root.getInt(PLAYER_ALLIES) + 1);
        else root.putInt(PLAYER_NEUTRALS, root.getInt(PLAYER_NEUTRALS) + 1);

        int acts = root.getInt(PLAYER_KILLS);
        int severity = severityForPressure(acts);
        int old = root.getInt(PLAYER_LEVEL);
        root.putInt(PLAYER_LEVEL, severity);
        String crime = root.getInt(PLAYER_CIVILIANS) > 0
                ? "repeated unlawful killings, including " + root.getInt(PLAYER_CIVILIANS) + " non-combatant" + (root.getInt(PLAYER_CIVILIANS) == 1 ? "" : "s")
                : root.getInt(PLAYER_ALLIES) > 0
                ? "repeated killings of allies and non-hostile fighters"
                : "repeated killings of non-hostile fighters";
        root.putString(PLAYER_CRIME, crime);
        root.putLong("LastCrime", player.getServer().overworld().getGameTime());
        player.getPersistentData().put(PLAYER_WANTED, root);
        if (severity > old && severity > 0) {
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.gained",
                    "★".repeat(severity), crime), false);
        } else if (severity == 0 && acts > 0) {
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.pressure", acts, PLAYER_WANTED_THRESHOLD), true);
        }
    }

    /** Assimilation without consent has the same social consequence as an unlawful kill. */
    public static void recordAssimilationCrime(ServerPlayer player, AmbientFighterEntity victim) {
        if (player != null && victim != null) recordPlayerCrime(player, victim, false);
    }

    private static int severityForPressure(int pressure) {
        return pressure >= 45 ? 5 : pressure >= 30 ? 4 : pressure >= 20 ? 3 : pressure >= 12 ? 2 : pressure >= PLAYER_WANTED_THRESHOLD ? 1 : 0;
    }

    public static void debugAddPlayerWantedPressure(ServerPlayer player, int amount) {
        if (player == null || amount <= 0) return;
        CompoundTag root = player.getPersistentData().getCompound(PLAYER_WANTED);
        int pressure = Math.min(Integer.MAX_VALUE, Math.max(0, root.getInt(PLAYER_KILLS)) + amount);
        root.putInt(PLAYER_KILLS, pressure);
        root.putInt(PLAYER_LEVEL, severityForPressure(pressure));
        if (root.getString(PLAYER_CRIME).isBlank()) root.putString(PLAYER_CRIME, "repeated unlawful killings of non-hostile fighters");
        root.putLong("LastCrime", player.getServer().overworld().getGameTime());
        player.getPersistentData().put(PLAYER_WANTED, root);
    }

    public static void clearPlayerWanted(ServerPlayer player) {
        if (player != null) player.getPersistentData().remove(PLAYER_WANTED);
    }

    /** Lowers Wanted by whole stars, never merely subtracting an arbitrary kill counter. */
    public static void reducePlayerWantedPressure(ServerPlayer player, int stars) {
        if (player == null || stars <= 0 || playerUnlawfulKills(player) <= 0) return;
        CompoundTag root = player.getPersistentData().getCompound(PLAYER_WANTED);
        int target = Math.max(0, playerWantedSeverity(player) - stars);
        int pressure = switch (target) { case 4 -> 44; case 3 -> 29; case 2 -> 19; case 1 -> 11; default -> 0; };
        if (pressure <= 0) { clearPlayerWanted(player); return; }
        root.putInt(PLAYER_KILLS, pressure);
        root.putInt(PLAYER_LEVEL, severityForPressure(pressure));
        root.putLong("LastCrime", player.getServer().overworld().getGameTime());
        player.getPersistentData().put(PLAYER_WANTED, root);
    }

    /** Reduces the factual Wanted-pressure counter while preserving its current crime record. */
    public static void reducePlayerWantedPressurePoints(ServerPlayer player, int points) {
        if (player == null || points <= 0 || playerUnlawfulKills(player) <= 0) return;
        CompoundTag root = player.getPersistentData().getCompound(PLAYER_WANTED);
        int pressure = Math.max(0, root.getInt(PLAYER_KILLS) - points);
        int severity = severityForPressure(pressure);
        if (severity <= 0) { clearPlayerWanted(player); return; }
        root.putInt(PLAYER_KILLS, pressure);
        root.putInt(PLAYER_LEVEL, severity);
        player.getPersistentData().put(PLAYER_WANTED, root);
    }

    private static void tickPlayerWantedDecay(ServerPlayer player, long now) {
        int minutes = LivingWorldConfig.wantedPressureDecayMinutes();
        if (player == null || minutes <= 0 || playerUnlawfulKills(player) <= 0) return;
        CompoundTag root = player.getPersistentData().getCompound(PLAYER_WANTED);
        long lastCrime = root.getLong("LastCrime");
        if (lastCrime <= 0L) { root.putLong("LastCrime", now); player.getPersistentData().put(PLAYER_WANTED, root); return; }
        if (now - lastCrime < Math.max(1L, minutes) * 60L * 20L) return;
        reducePlayerWantedPressure(player, 1);
    }

    private static boolean isLawfulSelfDefense(ServerPlayer player, AmbientFighterEntity victim) {
        if (player == null || victim == null || !(victim.level() instanceof ServerLevel level)) return false;
        long now = level.getServer().overworld().getGameTime();
        return PeacekeeperManager.isNpcAggressorFor(victim, player, now);
    }

    /** Evaluate a loaded fighter from factual counters only. */
    public static void evaluate(AmbientFighterEntity fighter) {
        if (fighter == null || fighter.level().isClientSide || !(fighter.level() instanceof ServerLevel level)) return;
        if (WorldMenaceManager.isWorldMenace(fighter)) {
            if (fighter.isWanted()) fighter.markWanted("", 0, "");
            WantedWorldData.get(level).purgeWorldMenaces();
            return;
        }
        CompoundTag legacy = fighter.getLegacyData();
        int civilian = Math.max(0, legacy.getInt("UnlawfulCivilianKills"));
        int betrayal = Math.max(0, legacy.getInt("UnlawfulAllyKills"));
        int player = Math.max(0, legacy.getInt("UnlawfulPlayerKills"));
        int neutral = Math.max(0, legacy.getInt("UnlawfulNeutralKills"));
        int acts = civilian + betrayal + player + neutral;
        if (acts <= 0 && !fighter.isWanted()) return;

        int severity = Math.min(5, 1 + civilian * 2 + betrayal * 2 + player + neutral / 2);
        String crime = crimeSummary(civilian, betrayal, player, neutral);
        String id = stableWantedId(fighter);
        fighter.markWanted(id, severity, crime);
        WantedWorldData.get(level).registerOrUpdate(fighter, severity, crime);
        if (!legacy.getBoolean("WantedRecorded")) {
            legacy.putBoolean("WantedRecorded", true);
            fighter.recordLegacyEvent("Became wanted after " + crime);
        }
    }

    public static void update(AmbientFighterEntity fighter) {
        if (fighter == null || WorldMenaceManager.isWorldMenace(fighter) || !fighter.isWanted()
                || !(fighter.level() instanceof ServerLevel level)) return;
        WantedWorldData data = WantedWorldData.get(level);
        WantedWorldData.WantedProfile profile = data.byId(fighter.getWantedId());
        if (profile != null && !profile.eliminated) data.updateFromFighter(profile, fighter);
    }

    public static boolean track(ServerPlayer player, WantedWorldData.WantedProfile profile) {
        if (player == null || profile == null || profile.eliminated) return false;
        player.getPersistentData().putInt(TRACK_KEY, profile.slot);
        tickTracker(player, WantedWorldData.get(player.serverLevel()));
        return true;
    }

    public static void clearTrack(ServerPlayer player) {
        if (player != null) player.getPersistentData().remove(TRACK_KEY);
    }

    public static int trackedSlot(ServerPlayer player) {
        return player == null ? 0 : player.getPersistentData().getInt(TRACK_KEY);
    }

    private static void tickTracker(ServerPlayer player, WantedWorldData data) {
        int slot = trackedSlot(player);
        if (slot <= 0) return;
        WantedWorldData.WantedProfile profile = data.bySlot(slot);
        if (profile == null || profile.eliminated) {
            clearTrack(player);
            if (profile != null) player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.track_eliminated", profile.name), true);
            return;
        }
        if (!(player.level() instanceof ServerLevel current) || LivingWorldDimensions.realm(current) != profile.realm) {
            player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.track_realm",
                    profile.name, profile.realm.displayName(), "★".repeat(profile.severity)), true);
            return;
        }
        int x = profile.lastX != 0 ? profile.lastX : profile.anchorX;
        int z = profile.lastZ != 0 ? profile.lastZ : profile.anchorZ;
        int distance = (int)Math.round(Math.hypot(x - player.getX(), z - player.getZ()));
        String direction = FactionManager.direction(player.getX(), player.getZ(), x, z);
        player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.track_position",
                profile.name, direction, distance, "★".repeat(profile.severity)), true);
    }

    /**
     * Debug/manual materialization of the SAME factual criminal. No rerolling and no
     * wanted power multiplier: the saved profile is the source of truth.
     */
    public static AmbientFighterEntity spawn(ServerPlayer player, WantedWorldData.WantedProfile profile, boolean debug) {
        if (!(player.level() instanceof ServerLevel level) || profile == null || profile.eliminated) return null;
        if (profile.realm != LivingWorldDimensions.realm(level)) return null;
        BlockPos center = debug ? player.blockPosition()
                : new BlockPos(profile.lastX != 0 ? profile.lastX : profile.anchorX,
                player.blockPosition().getY(), profile.lastZ != 0 ? profile.lastZ : profile.anchorZ);
        BlockPos pos = AmbientFighterSpawner.findSafeGroundAround(level, center, player.getRandom(), debug ? 8 : 0,
                debug ? 16 : 28, 36);
        if (pos == null) return null;
        AmbientFighterEntity fighter = LWEntities.AMBIENT_FIGHTER.get().create(level);
        if (fighter == null) return null;
        fighter.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, player.getRandom().nextFloat() * 360.0F, 0.0F);
        fighter.initializeFromMemory(profile.profile.copy());
        fighter.markWanted(profile.id, profile.severity, profile.crime);
        fighter.setPersistenceRequired();
        if (!level.noCollision(fighter)) return null;
        level.addFreshEntity(fighter);
        WantedWorldData.get(level).markSpawned(profile, fighter.blockPosition());
        return fighter;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        Entity attacker = event.getSource().getEntity();

        // Close an existing factual wanted record regardless of who finally defeated them.
        if (event.getEntity() instanceof AmbientFighterEntity wanted && wanted.isWanted()
                && wanted.level() instanceof ServerLevel wantedLevel) {
            WantedWorldData data = WantedWorldData.get(wantedLevel);
            WantedWorldData.WantedProfile profile = data.byId(wanted.getWantedId());
            if (profile != null && !profile.eliminated) {
                data.markEliminated(profile, wantedLevel.getServer().overworld().getGameTime());
                if (attacker instanceof ServerPlayer player) {
                    if (trackedSlot(player) == profile.slot) clearTrack(player);
                    player.displayClientMessage(Component.translatable("dmzlivingworld.message.wanted.eliminated",
                            profile.name, profile.crime), false);
                    PlayerWorldManager.recordWantedElimination(player);
                    List<WorldFaction> factions = FactionManager.factionsForRealm(wantedLevel);
                    for (WorldFaction faction : factions) {
                        if (faction.alignment() == FighterAlignment.GOOD
                                && (faction.structure() == FactionStructure.GUARD
                                || faction.ethos() == FactionEthos.WANDERING_GUARD
                                || faction.ethos() == FactionEthos.NAMEK_WARDENS)) {
                            FactionManager.adjustReputation(player, faction, 2 + profile.severity);
                        }
                    }
                }
            }
        }

        // Players now enter the same factual crime loop after repeated unsanctioned Living World kills.
        // Contracts, sanctioned matches, wanted targets and actual self-defense remain lawful.
        if (event.getEntity() instanceof AmbientFighterEntity victim && attacker instanceof ServerPlayer playerKiller) {
            if (!playerKiller.isCreative() && !playerKiller.isSpectator()
                    && !victim.isWanted()
                    && !victim.isSanctionedMatchParticipant()
                    && !victim.isDuelOpponent(playerKiller)
                    && !FactionRequestManager.isAuthorizedPlayerKill(playerKiller, victim)
                    && !isLawfulSelfDefense(playerKiller, victim)) {
                boolean ally = false;
                if (victim.isFactionMember() && victim.level() instanceof ServerLevel level) {
                    WorldFaction vf = FactionManager.byId(level, victim.getFactionId());
                    ally = vf != null && FactionManager.getReputation(playerKiller, vf) >= FactionManager.FRIENDLY_REP;
                }
                boolean nonHostile = victim.isNonCombatant() || ally || victim.getAlignment() != FighterAlignment.BAD
                        || victim.getTarget() != playerKiller;
                if (nonHostile) recordPlayerCrime(playerKiller, victim, ally);
            }
        }

        // An actual LW fighter killed another LW person outside sanctioned combat.
        if (event.getEntity() instanceof AmbientFighterEntity victim
                && attacker instanceof AmbientFighterEntity killer
                && killer.level() instanceof ServerLevel level) {
            if (WorldMenaceManager.isWorldMenace(killer)) return;
            if (killer.isSanctionedMatchParticipant() || victim.isSanctionedMatchParticipant()
                    || killer.isDuelOpponent(victim) || victim.isDuelOpponent(killer)) return;
            boolean enemyWar = false;
            if (killer.isFactionMember() && victim.isFactionMember()) {
                WorldFaction kf = FactionManager.byId(level, killer.getFactionId());
                WorldFaction vf = FactionManager.byId(level, victim.getFactionId());
                if (kf != null && vf != null) {
                    enemyWar = FactionWorldData.get(level).isAtWar(kf, vf, level.getServer().overworld().getGameTime());
                }
            }
            boolean ally = killer.isFactionMember() && victim.isFactionMember()
                    && (killer.getFactionId().equals(victim.getFactionId()) || FactionManager.areAllies(killer, victim));
            if (enemyWar) return; // legitimate faction-war casualty, not a crime.

            CompoundTag legacy = killer.getLegacyData();
            if (victim.isNonCombatant()) {
                increment(legacy, "UnlawfulCivilianKills");
                killer.recordLegacyEvent("Killed non-combatant " + victim.getFighterName());
            } else if (ally) {
                increment(legacy, "UnlawfulAllyKills");
                killer.recordLegacyEvent("Killed ally " + victim.getFighterName());
            } else if (victim.getAlignment() != FighterAlignment.BAD
                    && killer.getAlignment() == FighterAlignment.BAD) {
                increment(legacy, "UnlawfulNeutralKills");
                killer.recordLegacyEvent("Killed " + victim.getFighterName() + " outside a faction war");
            } else {
                return;
            }
            evaluate(killer);
            return;
        }

        // Hostile mobs are legitimate combat targets and can never create Wanted pressure.
        // Among every other non-fighter type, only Minecraft's villager-like NPC contract is a
        // protected civilian, and even that kill is lawful when that exact entity attacked first.
        LivingEntity nonFighterVictim = event.getEntity();
        if (!(nonFighterVictim instanceof AmbientFighterEntity)
                && !(nonFighterVictim instanceof ServerPlayer)
                && attacker instanceof AmbientFighterEntity killer) {
            if (WorldMenaceManager.isWorldMenace(killer)
                    || nonFighterVictim instanceof Enemy || nonFighterVictim instanceof Monster
                    || !(nonFighterVictim instanceof Npc)
                    || wasAttackedFirstBy(killer, nonFighterVictim)) return;
            increment(killer.getLegacyData(), "UnlawfulCivilianKills");
            killer.recordLegacyEvent("Killed non-combatant " + nonFighterVictim.getName().getString());
            evaluate(killer);
            return;
        }

        // Killing the player is only treated as criminal behavior for an already hostile/bad
        // unsanctioned fighter; losing a fight the player started does not manufacture a crime.
        if (event.getEntity() instanceof ServerPlayer player && attacker instanceof AmbientFighterEntity killer) {
            if (WorldMenaceManager.isWorldMenace(killer)) return;
            long now = player.serverLevel().getServer().overworld().getGameTime();
            if (PeacekeeperManager.isPlayerAggressorFor(killer, player, now)) return;
            if (killer.isSanctionedMatchParticipant() || killer.isDuelOpponent(player) || killer.getAlignment() != FighterAlignment.BAD) return;
            increment(killer.getLegacyData(), "UnlawfulPlayerKills");
            killer.recordLegacyEvent("Killed " + player.getGameProfile().getName() + " outside sanctioned combat");
            evaluate(killer);
            return;
        }


    }

    private static String stableWantedId(AmbientFighterEntity fighter) {
        // Once an entity has entered the registry its wanted id is part of that person's identity.
        // Do not recompute it later when a memory record is created, or the same criminal can appear twice.
        if (fighter.isWanted() && fighter.getWantedId() != null && !fighter.getWantedId().isBlank())
            return fighter.getWantedId();
        CompoundTag legacy = fighter.getLegacyData();
        if (!legacy.hasUUID("NpcSocialIdentity")) legacy.putUUID("NpcSocialIdentity", fighter.getUUID());
        return "fighter_" + legacy.getUUID("NpcSocialIdentity");
    }

    private static void increment(CompoundTag tag, String key) {
        int value = Math.max(0, tag.getInt(key));
        if (value < Integer.MAX_VALUE) tag.putInt(key, value + 1);
    }

    private static boolean wasAttackedFirstBy(AmbientFighterEntity fighter, LivingEntity victim) {
        if (fighter == null || victim == null) return false;
        CompoundTag data = fighter.getPersistentData();
        return data.hasUUID(NON_FIGHTER_AGGRESSOR)
                && victim.getUUID().equals(data.getUUID(NON_FIGHTER_AGGRESSOR))
                && data.getLong(NON_FIGHTER_AGGRESSOR_UNTIL) >= fighter.level().getGameTime()
                && data.getBoolean(NON_FIGHTER_STARTED);
    }

    private static String crimeSummary(int civilian, int betrayal, int player, int neutral) {
        if (civilian > 0) return "killing " + civilian + " non-combatant" + (civilian == 1 ? "" : "s");
        if (betrayal > 0) return "killing " + betrayal + " " + (betrayal == 1 ? "ally" : "allies");
        if (player > 0) return "killing the player " + player + " time" + (player == 1 ? "" : "s");
        return "killing " + Math.max(1, neutral) + " non-hostile fighter" + (neutral == 1 ? "" : "s");
    }
}
