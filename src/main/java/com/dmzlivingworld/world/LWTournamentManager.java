package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.entity.FighterAlignment;
import com.dmzlivingworld.entity.FighterPersonality;
import com.dmzlivingworld.entity.FighterRank;
import com.dmzlivingworld.world.LWTournamentData.Entrant;
import com.dmzlivingworld.world.LWTournamentData.Pairing;
import com.dmzlivingworld.world.LWTournamentData.Phase;
import com.dragonminez.common.config.ConfigManager;
import com.dragonminez.common.config.TpSource;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Living World's tournament core (issue #14 A1): signup brackets whose
 * pairings race identical round fighters through the existing sanctioned
 * spar funnel - first win takes the pairing, the slower side is out, odd
 * fields get a bye. Mechanics parity with Sparking's brackets on LW's own
 * rails: no new tick handler (rides {@link SparManager}'s), no terrain
 * building, presentation is chat.
 *
 * <p>Restart safety is the parity bar: all state lives in
 * {@link LWTournamentData}; a restart mid-round resumes with fresh spawn
 * attempts because a pairing whose spar vanished resets to WAITING.</p>
 *
 * <p>Venue (issue #14 A2): each side's ring anchors where its spar started -
 * ring-out loses the pairing, and live rings reject block breaks, builds, and
 * fighter ki (event-scoped subscribers below; no tick handler).</p>
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWTournamentManager {

    /** One side's window: spawn retries plus a spar that itself caps at 3 minutes. */
    private static final long SIDE_TIMEOUT = 10L * 60L * 20L;
    private static final long SPAWN_RETRY = 20L * 20L;
    private static long lastTick;

    private LWTournamentManager() {
    }

    // ---------------------------------------------------------------- commands

    public static int open(ServerPlayer player, int size, int minutes) {
        if (!LivingWorldConfig.tournamentEnabled()) {
            message(player, "The tournament system is disabled (tournamentEnabled = false).", ChatFormatting.RED);
            return 0;
        }
        LWTournamentData data = data(player);
        if (data.phase == Phase.SIGNUP || data.phase == Phase.RUNNING) {
            message(player, "A tournament is already " + phaseWord(data.phase)
                    + "; finish or abort it first.", ChatFormatting.RED);
            return 0;
        }
        int target = Integer.highestOneBit(Math.max(2, Math.min(16, size)));
        data.reset();
        data.phase = Phase.SIGNUP;
        data.hostId = player.getUUID();
        data.hostName = player.getGameProfile().getName();
        data.targetSize = target;
        if (minutes > 0) {
            data.signupDeadline = player.serverLevel().getGameTime() + minutes * 60L * 20L;
            data.signupWarned = false;
        }
        data.setDirty();
        String deadline = minutes > 0 ? " Closing in " + minutes + " min (auto-begin)." : "";
        broadcast(player.getServer(), "Tournament signup open by " + data.hostName
                + " (field of " + target + ")." + deadline
                + " Enter with: /livingworld tournament enter");
        return 1;
    }

    public static int enter(ServerPlayer player) {
        LWTournamentData data = data(player);
        if (data.phase != Phase.SIGNUP) {
            message(player, "Signup is not open right now.", ChatFormatting.RED);
            return 0;
        }
        if (data.entrant(player.getUUID()) != null) {
            message(player, "You are already in this tournament.", ChatFormatting.GRAY);
            return 0;
        }
        if (data.entrants.size() >= data.targetSize) {
            message(player, "The field is full.", ChatFormatting.RED);
            return 0;
        }
        data.entrants.add(new Entrant(player.getUUID(), player.getGameProfile().getName()));
        data.setDirty();
        message(player, "You entered the tournament (" + data.entrants.size()
                + "/" + data.targetSize + ").", ChatFormatting.GREEN);
        if (data.entrants.size() == data.targetSize) {
            broadcast(player.getServer(), "The field is full. Host "
                    + data.hostName + " may begin: /livingworld tournament begin");
        }
        return 1;
    }

    public static int leave(ServerPlayer player) {
        LWTournamentData data = data(player);
        Entrant entrant = data.entrant(player.getUUID());
        if (entrant == null) {
            message(player, "You are not in a tournament.", ChatFormatting.GRAY);
            return 0;
        }
        if (data.phase == Phase.SIGNUP) {
            data.entrants.remove(entrant);
            data.setDirty();
            message(player, "You left the signup.", ChatFormatting.GRAY);
            return 1;
        }
        if (data.phase == Phase.RUNNING) {
            Pairing pairing = pairingFor(data, player.getUUID());
            if (pairing != null) {
                // Mark this side out first so resolveReadyPairings can hand the
                // round to the opponent instead of waiting on a fighter gone with them.
                setSide(pairing, pairing.onSide(player.getUUID()),
                        LWTournamentData.SIDE_OUT, player.serverLevel().getGameTime());
            }
            eliminate(player.getServer(), data, entrant, "withdrew");
            resolveReadyPairings(player.getServer(), data);
            return 1;
        }
        message(player, "Nothing to leave.", ChatFormatting.GRAY);
        return 0;
    }

    public static int begin(ServerPlayer player) {
        LWTournamentData data = data(player);
        if (data.phase != Phase.SIGNUP) {
            message(player, "No signup is open.", ChatFormatting.RED);
            return 0;
        }
        if (data.hostId != null && !data.hostId.equals(player.getUUID())
                && !player.hasPermissions(2)) {
            message(player, "Only the host (" + data.hostName + ") or an operator may begin.",
                    ChatFormatting.RED);
            return 0;
        }
        List<Entrant> entrants = data.entrants;
        if (entrants.size() < 2) {
            message(player, "At least two entrants are needed.", ChatFormatting.RED);
            return 0;
        }
        beginNow(player.getServer(), data, player.getRandom());
        return 1;
    }

    /** Shuffles the field and opens round 1 - host begin and the signup timer share it. */
    private static void beginNow(MinecraftServer server, LWTournamentData data,
            RandomSource random) {
        shuffle(data.entrants, random);
        data.phase = Phase.RUNNING;
        data.round = 1;
        data.setDirty();
        broadcast(server, "Tournament beginning with " + data.entrants.size() + " entrants.");
        startRound(server, data);
    }

    public static int status(ServerPlayer player) {
        LWTournamentData data = data(player);
        if (data.phase == Phase.NONE) {
            message(player, "No tournament has been held. Start one with:"
                    + " /livingworld tournament open <2-16>.", ChatFormatting.GRAY);
            return 0;
        }
        StringBuilder line = new StringBuilder("Tournament " + phaseWord(data.phase));
        if (data.phase != Phase.NONE) {
            line.append(", host ").append(data.hostName);
        }
        if (data.phase == Phase.SIGNUP) {
            line.append(", entrants ").append(data.entrants.size())
                    .append("/").append(data.targetSize);
        }
        if (data.phase == Phase.RUNNING) {
            line.append(", round ").append(data.round)
                    .append(", survivors ").append(data.alive().size())
                    .append("/").append(data.entrants.size());
        }
        if (data.phase == Phase.DONE) {
            line.append(", winner ").append(data.winnerName);
        }
        message(player, line.toString(), ChatFormatting.AQUA);
        if (data.phase == Phase.SIGNUP) {
            if (data.signupDeadline > 0) {
                long left = data.signupDeadline - player.serverLevel().getGameTime();
                message(player, left > 0
                        ? "Signup closes in " + ((left + 19L) / 20L) + "s (auto-begin)."
                        : "Signup is closing now.", ChatFormatting.GRAY);
            }
            message(player, "Field: " + joinNames(data.entrants, false), ChatFormatting.GRAY);
        }
        if (data.phase == Phase.RUNNING) {
            for (Pairing pairing : data.pairings) {
                message(player, "  " + nameOf(data, pairing.aId) + " [" + sideWord(pairing.aState)
                        + "] vs " + nameOf(data, pairing.bId) + " [" + sideWord(pairing.bState)
                        + "]", ChatFormatting.GRAY);
            }
            message(player, "  Field: " + joinNames(data.alive(), false), ChatFormatting.GRAY);
            String out = joinNames(data.entrants, true);
            if (!out.isEmpty()) message(player, "  Out: " + out, ChatFormatting.DARK_GRAY);
        }
        return 1;
    }

    private static String nameOf(LWTournamentData data, UUID id) {
        Entrant entrant = data.entrant(id);
        return entrant == null ? "?" : entrant.name;
    }

    private static String sideWord(int state) {
        return switch (state) {
            case LWTournamentData.SIDE_WAITING -> "readying";
            case LWTournamentData.SIDE_SPARING -> "fighting";
            case LWTournamentData.SIDE_WON -> "through";
            default -> "out";
        };
    }

    private static String joinNames(List<Entrant> entrants, boolean onlyOut) {
        StringBuilder out = new StringBuilder();
        for (Entrant entrant : entrants) {
            if (onlyOut != entrant.eliminated) continue;
            if (out.length() > 0) out.append(", ");
            out.append(entrant.name);
            if (onlyOut) out.append(" (r").append(entrant.eliminatedRound).append(')');
        }
        return out.toString();
    }

    public static int abort(ServerPlayer player) {
        LWTournamentData data = data(player);
        if (data.phase != Phase.SIGNUP && data.phase != Phase.RUNNING) {
            message(player, "No tournament is running.", ChatFormatting.GRAY);
            return 0;
        }
        if (data.hostId != null && !data.hostId.equals(player.getUUID())
                && !player.hasPermissions(2)) {
            message(player, "Only the host or an operator may abort.", ChatFormatting.RED);
            return 0;
        }
        discardTournamentFighters(player.getServer(), data);
        data.reset();
        data.setDirty();
        broadcast(player.getServer(), "Tournament aborted by "
                + player.getGameProfile().getName() + ".");
        return 1;
    }

    // ----------------------------------------------------------- lifecycle

    /** Rides SparManager's tick (no new global handler - census gate #3). */
    public static void tick(MinecraftServer server) {
        if (server == null) return;
        LWTournamentData data = LWTournamentData.of(server.overworld());
        long now = server.overworld().getGameTime();
        if (now == lastTick) return;
        lastTick = now;
        if (data.phase == Phase.SIGNUP) {
            tickSignup(server, data, now);
            return;
        }
        if (data.phase != Phase.RUNNING) return;
        for (Pairing pairing : List.copyOf(data.pairings)) {
            tickSide(server, data, pairing, true, now);
            tickSide(server, data, pairing, false, now);
        }
        resolveReadyPairings(server, data);
    }

    /** The signup timer: warns once, then auto-begins or cancels (issue #14 A3). */
    private static void tickSignup(MinecraftServer server, LWTournamentData data, long now) {
        if (data.signupDeadline <= 0L) return;
        long remaining = data.signupDeadline - now;
        if (remaining <= 0L) {
            if (data.entrants.size() >= 2) {
                beginNow(server, data, server.overworld().getRandom());
            } else {
                data.reset();
                data.setDirty();
                broadcast(server, "Signup closed without enough entrants.");
            }
            return;
        }
        if (!data.signupWarned && remaining <= 1200L) {
            data.signupWarned = true;
            data.setDirty();
            broadcast(server, "Signup closes in " + ((remaining + 19L) / 20L) + " seconds.");
        }
    }

    /** Every sanctioned spar outcome funnels through SparManager.end. */
    public static void onSparEnd(MinecraftServer server, UUID playerId, boolean playerWon,
            boolean decisive) {
        if (server == null || playerId == null) return;
        LWTournamentData data = LWTournamentData.of(server.overworld());
        if (data.phase != Phase.RUNNING) return;
        Pairing pairing = pairingFor(data, playerId);
        if (pairing == null) return;
        boolean sideA = pairing.onSide(playerId);
        int state = sideA ? pairing.aState : pairing.bState;
        if (state != LWTournamentData.SIDE_SPARING) return;
        long now = server.overworld().getGameTime();
        if (!decisive) {
            // A draw or safety-limit end restarts this side with a fresh fighter.
            setSide(pairing, sideA, LWTournamentData.SIDE_WAITING, 0L);
            if (sideA) {
                pairing.aFighter = null;
                pairing.aNext = now + SPAWN_RETRY;
            } else {
                pairing.bFighter = null;
                pairing.bNext = now + SPAWN_RETRY;
            }
        } else if (playerWon) {
            setSide(pairing, sideA, LWTournamentData.SIDE_WON, now);
        } else {
            setSide(pairing, sideA, LWTournamentData.SIDE_OUT, now);
        }
        data.setDirty();
        resolveReadyPairings(server, data);
    }

    // ------------------------------------------------------------- internals

    private static void tickSide(MinecraftServer server, LWTournamentData data,
            Pairing pairing, boolean sideA, long now) {
        UUID entrantId = sideA ? pairing.aId : pairing.bId;
        int state = sideA ? pairing.aState : pairing.bState;
        long next = sideA ? pairing.aNext : pairing.bNext;
        if (state == LWTournamentData.SIDE_WON || state == LWTournamentData.SIDE_OUT) return;
        ServerPlayer player = server.getPlayerList().getPlayer(entrantId);
        if (player == null) {
            setSide(pairing, sideA, LWTournamentData.SIDE_OUT, now);
            data.setDirty();
            return;
        }
        if (state == LWTournamentData.SIDE_WAITING) {
            if (now < next) return;
            if (SparManager.isPlayerInSpar(player)) {
                // Some other spar owns them; try again shortly.
                setNext(pairing, sideA, now + SPAWN_RETRY);
                data.setDirty();
                return;
            }
            AmbientFighterEntity fighter = AmbientFighterSpawner.spawnAroundAnchor(player,
                    player.blockPosition(), FighterAlignment.NEUTRAL, roundRank(data.round),
                    FighterPersonality.PROUD, 3, 8);
            if (fighter == null) {
                setNext(pairing, sideA, now + SPAWN_RETRY);
                data.setDirty();
                return;
            }
            if (SparManager.request(player, fighter)) {
                setFighter(pairing, sideA, fighter.getUUID());
                setSide(pairing, sideA, LWTournamentData.SIDE_SPARING, 0L);
                recordRing(pairing, sideA, player);
                data.setDirty();
            } else {
                fighter.discard();
                setNext(pairing, sideA, now + SPAWN_RETRY);
                data.setDirty();
            }
            return;
        }
        // SPARING: the match must stay live, or this side forfeits its window.
        AmbientFighterEntity fighter = find(server, sideA ? pairing.aFighter : pairing.bFighter);
        if (fighter == null || !fighter.isAlive()) {
            setSide(pairing, sideA, LWTournamentData.SIDE_OUT, now);
            data.setDirty();
            return;
        }
        if (LivingWorldConfig.tournamentRingOut()
                && outsideRing(pairing, sideA, sideA ? player : fighter)) {
            String who = sideA ? player.getGameProfile().getName() : fighter.getFighterName();
            broadcast(server, who + " left the ring.");
            setSide(pairing, sideA, LWTournamentData.SIDE_OUT, now);
            data.setDirty();
            return;
        }
        if (now - pairing.startedAt > SIDE_TIMEOUT) {
            setSide(pairing, sideA, LWTournamentData.SIDE_OUT, now);
            data.setDirty();
        }
    }

    /**
     * A pairing resolves when both sides have spoken: the earlier win takes
     * it, a side that fell out hands the round to the other, and two outs
     * (a double timeout) replay with a fresh window.
     */
    private static void resolveReadyPairings(MinecraftServer server, LWTournamentData data) {
        if (data.phase != Phase.RUNNING) return;
        long now = server.overworld().getGameTime();
        for (Pairing pairing : List.copyOf(data.pairings)) {
            boolean aDone = pairing.aState == LWTournamentData.SIDE_WON
                    || pairing.aState == LWTournamentData.SIDE_OUT;
            boolean bDone = pairing.bState == LWTournamentData.SIDE_WON
                    || pairing.bState == LWTournamentData.SIDE_OUT;
            // One side fell: the other takes the pairing whether it was still
            // waiting for its fighter or mid-spar - the fight is moot now.
            if (pairing.aState == LWTournamentData.SIDE_OUT
                    && (pairing.bState == LWTournamentData.SIDE_SPARING
                    || pairing.bState == LWTournamentData.SIDE_WAITING)) {
                pairing.bState = LWTournamentData.SIDE_WON;
                pairing.bWonAt = now;
                bDone = true;
            }
            if (pairing.bState == LWTournamentData.SIDE_OUT
                    && (pairing.aState == LWTournamentData.SIDE_SPARING
                    || pairing.aState == LWTournamentData.SIDE_WAITING)) {
                pairing.aState = LWTournamentData.SIDE_WON;
                pairing.aWonAt = now;
                aDone = true;
            }
            if (!aDone || !bDone) continue;
            if (pairing.aState == LWTournamentData.SIDE_OUT
                    && pairing.bState == LWTournamentData.SIDE_OUT) {
                // Both timed out together: replay, new window, fresh spawns.
                pairing.aState = LWTournamentData.SIDE_WAITING;
                pairing.bState = LWTournamentData.SIDE_WAITING;
                pairing.aFighter = null;
                pairing.bFighter = null;
                pairing.startedAt = now;
                pairing.aNext = now;
                pairing.bNext = now;
                data.setDirty();
                continue;
            }
            UUID winnerId = pairing.aState == LWTournamentData.SIDE_WON
                    && (pairing.bState != LWTournamentData.SIDE_WON
                    || pairing.aWonAt <= pairing.bWonAt)
                    ? pairing.aId : pairing.bId;
            UUID loserId = winnerId.equals(pairing.aId) ? pairing.bId : pairing.aId;
            discardPairingFighters(server, pairing);
            data.pairings.remove(pairing);
            Entrant loser = data.entrant(loserId);
            if (loser != null && !loser.eliminated) {
                eliminate(server, data, loser, "lost the pairing");
            }
            Entrant winner = data.entrant(winnerId);
            if (winner != null) {
                message(server, winner.name + " takes the round "
                        + data.round + " pairing.", ChatFormatting.GOLD);
            }
            data.setDirty();
        }
        checkRoundEnd(server, data);
    }

    private static void checkRoundEnd(MinecraftServer server, LWTournamentData data) {
        if (data.phase != Phase.RUNNING) return;
        List<Entrant> survivors = data.alive();
        if (survivors.size() == 1) {
            finish(server, data, survivors.get(0));
            return;
        }
        if (survivors.isEmpty()) {
            discardTournamentFighters(server, data);
            data.phase = Phase.DONE;
            data.winnerName = "";
            data.setDirty();
            broadcast(server, "The tournament ended with no survivor.");
            return;
        }
        if (data.pairings.isEmpty()) {
            data.round++;
            startRound(server, data);
        }
    }

    private static void startRound(MinecraftServer server, LWTournamentData data) {
        List<Entrant> survivors = data.alive();
        if (survivors.isEmpty()) {
            checkRoundEnd(server, data);
            return;
        }
        data.pairings.clear();
        long now = server.overworld().getGameTime();
        int index = 0;
        if (survivors.size() % 2 == 1) {
            Entrant bye = survivors.get(0);
            index = 1;
            message(server, bye.name + " sits out round " + data.round + " (bye).",
                    ChatFormatting.GRAY);
        }
        for (; index + 1 < survivors.size(); index += 2) {
            data.pairings.add(new Pairing(survivors.get(index).id,
                    survivors.get(index + 1).id, now));
        }
        data.setDirty();
        broadcast(server, "Round " + data.round + ": " + survivors.size()
                + " fighters remain, " + data.pairings.size() + " pairings set.");
    }

    private static void finish(MinecraftServer server, LWTournamentData data, Entrant winner) {
        discardTournamentFighters(server, data);
        data.phase = Phase.DONE;
        data.winnerName = winner.name;
        data.round++;
        data.setDirty();
        broadcast(server, winner.name + " wins the tournament!");
        awardPurse(server, winner);
    }

    /**
     * The winner's purse (issue #14 A4): paid at once when they are online,
     * recorded as a scale-debt when they were away - settled by
     * {@link LWTournamentDebts} on their next login.
     */
    private static void awardPurse(MinecraftServer server, Entrant winner) {
        double scale = LivingWorldConfig.tournamentPrizeScale();
        if (scale <= 0.0D) return;
        ServerPlayer player = server.getPlayerList().getPlayer(winner.id);
        if (player != null) {
            int purse = grantPurse(player, scale);
            if (purse > 0) {
                message(player, "Tournament purse: " + purse + " training points.",
                        ChatFormatting.GOLD);
            }
            return;
        }
        LWTournamentDebts.owe(server, winner.id, scale);
        broadcast(server, winner.name + "'s purse waits for their next login.");
    }

    /**
     * Training points on the spar-reward formula minus the matched-power factor
     * (there is no single opponent at tournament scale). Returns 0 when the
     * recipient's stats cannot take more.
     */
    static int grantPurse(ServerPlayer player, double scale) {
        int[] granted = {0};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(data -> {
            int maxStats = ConfigManager.getServerConfig().getGameplay().getMaxValue();
            int onePointCost = data.calculateRecursiveCost(1, maxStats);
            if (onePointCost <= 0 || onePointCost == Integer.MAX_VALUE) return;
            double releaseRatio = Math.max(0, data.getResources().getPowerRelease()) / 100.0D;
            int base = (int) Math.min(Integer.MAX_VALUE, onePointCost * 60.0D * scale * releaseRatio);
            int reward = data.applyTpBoosts(TpSource.TRAINING, Math.max(0, base));
            if (reward <= 0) return;
            data.getResources().addTrainingPoints(reward, false);
            granted[0] = reward;
            NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
        });
        return granted[0];
    }

    private static void eliminate(MinecraftServer server, LWTournamentData data,
            Entrant entrant, String reason) {
        entrant.eliminated = true;
        entrant.eliminatedRound = Math.max(1, data.round);
        broadcast(server, entrant.name + " is out (" + reason + ").");
        data.setDirty();
    }

    // --------------------------------------------------------------- helpers

    /** Anchors this side's ring where its spar started (issue #14 A2). */
    private static void recordRing(Pairing pairing, boolean sideA, ServerPlayer player) {
        String dim = player.level().dimension().location().toString();
        if (sideA) {
            if (pairing.aRingDim.isEmpty()) {
                pairing.aRingDim = dim;
                pairing.aRingX = player.getBlockX();
                pairing.aRingY = player.getBlockY();
                pairing.aRingZ = player.getBlockZ();
            }
        } else if (pairing.bRingDim.isEmpty()) {
            pairing.bRingDim = dim;
            pairing.bRingX = player.getBlockX();
            pairing.bRingY = player.getBlockY();
            pairing.bRingZ = player.getBlockZ();
        }
    }

    private static boolean outsideRing(Pairing pairing, boolean sideA, Entity subject) {
        String dim = sideA ? pairing.aRingDim : pairing.bRingDim;
        if (dim.isEmpty()) return false;
        if (!subject.level().dimension().location().toString().equals(dim)) return true;
        double cx = (sideA ? pairing.aRingX : pairing.bRingX) + 0.5D;
        double cy = (sideA ? pairing.aRingY : pairing.bRingY);
        double cz = (sideA ? pairing.aRingZ : pairing.bRingZ) + 0.5D;
        double dx = subject.getX() - cx;
        double dy = subject.getY() - cy;
        double dz = subject.getZ() - cz;
        double radius = LivingWorldConfig.tournamentRingRadius();
        return dx * dx + dy * dy + dz * dz > radius * radius;
    }

    /** True while a live pairing's ring covers the position (issue #14 A2). */
    public static boolean isInsideActiveRing(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return false;
        LWTournamentData data = LWTournamentData.of(level.getServer().overworld());
        if (data.phase != Phase.RUNNING || data.pairings.isEmpty()) return false;
        String dim = level.dimension().location().toString();
        double radius = LivingWorldConfig.tournamentRingRadius();
        for (Pairing pairing : data.pairings) {
            if (insideRing(pairing.aRingDim, pairing.aRingX, pairing.aRingY, pairing.aRingZ,
                    dim, pos, radius)
                    || insideRing(pairing.bRingDim, pairing.bRingX, pairing.bRingY,
                    pairing.bRingZ, dim, pos, radius)) {
                return true;
            }
        }
        return false;
    }

    private static boolean insideRing(String ringDim, int x, int y, int z, String dim,
            BlockPos pos, double radius) {
        if (ringDim.isEmpty() || !ringDim.equals(dim)) return false;
        double dx = pos.getX() + 0.5D - x;
        double dy = pos.getY() + 0.5D - y;
        double dz = pos.getZ() + 0.5D - z;
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    /** Arena protection: no breaking blocks inside a live ring. */
    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!LivingWorldConfig.tournamentRingProtection()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (isInsideActiveRing(level, event.getPos())) event.setCanceled(true);
    }

    /** Arena protection: no building inside a live ring. */
    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!LivingWorldConfig.tournamentRingProtection()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (isInsideActiveRing(level, event.getPos())) event.setCanceled(true);
    }

    private static LWTournamentData data(ServerPlayer player) {
        return LWTournamentData.of(player.serverLevel());
    }

    private static Pairing pairingFor(LWTournamentData data, UUID entrant) {
        for (Pairing pairing : data.pairings) {
            if (pairing.aId.equals(entrant) || pairing.bId.equals(entrant)) return pairing;
        }
        return null;
    }

    private static void setSide(Pairing pairing, boolean sideA, int state, long wonAt) {
        if (sideA) {
            pairing.aState = state;
            if (wonAt > 0L) pairing.aWonAt = wonAt;
        } else {
            pairing.bState = state;
            if (wonAt > 0L) pairing.bWonAt = wonAt;
        }
    }

    private static void setNext(Pairing pairing, boolean sideA, long next) {
        if (sideA) {
            pairing.aNext = next;
        } else {
            pairing.bNext = next;
        }
    }

    private static void setFighter(Pairing pairing, boolean sideA, UUID fighterId) {
        if (sideA) {
            pairing.aFighter = fighterId;
        } else {
            pairing.bFighter = fighterId;
        }
    }

    private static FighterRank roundRank(int round) {
        if (round <= 1) return FighterRank.ROOKIE;
        return round == 2 ? FighterRank.TRAINED : FighterRank.VETERAN;
    }

    private static AmbientFighterEntity find(MinecraftServer server, UUID id) {
        if (server == null || id == null) return null;
        for (var level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity instanceof AmbientFighterEntity fighter) return fighter;
        }
        return null;
    }

    private static void discardPairingFighters(MinecraftServer server, Pairing pairing) {
        for (UUID id : new UUID[] {pairing.aFighter, pairing.bFighter}) {
            AmbientFighterEntity fighter = find(server, id);
            if (fighter != null && fighter.isAlive()) {
                fighter.endSanctionedMatch();
                fighter.discard();
            }
        }
    }

    private static void discardTournamentFighters(MinecraftServer server, LWTournamentData data) {
        for (Pairing pairing : data.pairings) {
            discardPairingFighters(server, pairing);
        }
        data.pairings.clear();
    }

    private static void shuffle(List<Entrant> entrants, RandomSource random) {
        for (int i = entrants.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            Entrant swap = entrants.get(i);
            entrants.set(i, entrants.get(j));
            entrants.set(j, swap);
        }
    }

    private static String phaseWord(Phase phase) {
        return switch (phase) {
            case NONE -> "not held";
            case SIGNUP -> "in signup";
            case RUNNING -> "running";
            case DONE -> "finished";
        };
    }

    private static void message(ServerPlayer player, String text, ChatFormatting color) {
        player.displayClientMessage(Component.literal("[Living World] " + text)
                .withStyle(color), false);
    }

    private static void message(MinecraftServer server, String text, ChatFormatting color) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            message(player, text, color);
        }
    }

    private static void broadcast(MinecraftServer server, String text) {
        message(server, text, ChatFormatting.YELLOW);
    }
}
