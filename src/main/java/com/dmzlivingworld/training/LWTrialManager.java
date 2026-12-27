package com.dmzlivingworld.training;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.compat.CharacterSlotsCompat;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWTrialActionPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket.Req;
import com.dmzlivingworld.network.LWTrialMenuPacket.Row;
import com.dmzlivingworld.network.LWNetwork;
import com.dragonminez.common.alignment.NpcDispositionService;
import com.dragonminez.common.combat.logic.player.PlayerAttackHelper;
import com.dragonminez.common.init.MainEntities;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The master trials' server side (issue #16 T7b): resolves the teacher, builds
 * the offered-kind rows with their earned/ready state and requirement lines,
 * and routes start requests. Panel state follows the god ki menu (token,
 * expiry, rate limit). Run state stays memory-only once the bodies land in
 * T7c+; this slice wires the full menu and the KIBITO instant grant, whose
 * Sparking body skips the bout entirely.
 */
@Mod.EventBusSubscriber(modid = com.dmzlivingworld.LivingWorldMod.MOD_ID)
public final class LWTrialManager {
    /** Panel lifetime and the action rate limit - the god ki menu's pacing. */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 4L;

    private static final Map<UUID, Panel> PANELS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();

    /** Trial run state - memory only (crash loses the trial, Sparking parity). */
    private static final Map<UUID, Run> RUNS = new HashMap<>();

    private record Panel(UUID token, long expires) {}

    /**
     * One running trial: the kind, the spawned opponent, the counters and the
     * kind-specific state (edge counts, the stance clock, the absorb hold).
     * Mutable in place - the map entry stays stable across counters. Memory
     * only: crash loses the trial (Sparking parity).
     */
    private static final class Run {
        final UUID playerId;
        final LWTrialRules.Kind kind;
        final UUID opponentId;
        final long startedAt;
        final int stage;
        int hits;
        int edgeHits;
        int bladeHits;
        long lastHit;
        // Stance dance (MAJUUB): the active stance, when it ends, what is
        // telegraphed next, the punished openings and the error count.
        int stance = -1;
        long stanceEnds;
        int coming = -1;
        int openings;
        int errors;
        boolean openUsed;
        // Absorb (CELL x2, SUPER17): crossed the damage floor, contact hold.
        boolean weakened;
        int absorbed;
        // Control (GOLDEN/BLACK): the ladder task, the hold inside tolerance
        // and the settle/slip bookkeeping - the T5 release engine drives it.
        int task;
        int held;
        final LWGodKiRules.ReleaseHold hold = new LWGodKiRules.ReleaseHold();

        Run(UUID playerId, LWTrialRules.Kind kind, UUID opponentId, long startedAt,
                int stage) {
            this.playerId = playerId;
            this.kind = kind;
            this.opponentId = opponentId;
            this.startedAt = startedAt;
            this.stage = stage;
        }
    }

    /**
     * The bout roster: the DMZ saga body each kind fights (audit section 2.3).
     * The blade bout rides {@code saga_shin} - the 2.2.1 pack build has no
     * {@code saga_zamasu} body (documented roster adaptation). The frost
     * sample's stage 2 rides {@code saga_freezer_second} - the build has no
     * RoF golden body (documented roster adaptation).
     */
    private static EntityType<? extends Mob> roster(LWTrialRules.Kind kind, int stage) {
        return switch (kind) {
            case BEAST, POTENTIAL -> MainEntities.SAGA_GOHAN_END_ULTIMATE.get();
            case SSJ5 -> MainEntities.SAGA_GOKU_GT_SSJ4.get();
            case XFACTOR3, XFACTOR4 -> MainEntities.SAGA_BROLY_LSSJ.get();
            case BLADE -> MainEntities.SAGA_SHIN.get();
            case CELL_NAMEK -> MainEntities.SAGA_PICCOLO_KAMI.get();
            case CELL_FROST -> stage >= 2 ? MainEntities.SAGA_FREEZER_SECOND.get()
                    : MainEntities.SAGA_FREEZER_FP.get();
            case SUPER17 -> switch (stage) {
                case 1 -> MainEntities.SAGA_A17.get();
                case 2 -> MainEntities.SAGA_A19.get();
                default -> MainEntities.SAGA_CELL_PERFECT.get();
            };
            case MAJUUB -> MainEntities.SAGA_MAJUUB.get();
            default -> null;
        };
    }

    /** The teacher keys the offer table knows, lower-case. */
    private static final List<String> TEACHERS = List.of("gohan", "frieza", "goku",
            "oldkai", "cell", "broly", "zamasu", "gero");

    /** Entity marker: this saga body is the player's trial opponent. */
    public static final String OPPONENT_MARKER = "lw_form_trial";
    /** Player persistent-data key: the stance snapshot taken at trial start. */
    public static final String STANCE_KEY = "lw_trial_stance";
    /** How far the player may stray from the bout before it is lost (blocks). */
    private static final double LEASH_SQ = 64.0D * 64.0D;
    /** HUD board cadence (Sparking: each second of the bout). */
    private static final long HUD_TICKS = 20L;

    private LWTrialManager() {}

    /** Opens the trial menu on the nearest resolvable master (the command path). */
    public static void openMenu(ServerPlayer player) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        if (!LivingWorldConfig.lwTrainingEnabled()
                || !LivingWorldConfig.lwTrainingTrialsEnabled()) {
            send(player, false, 0, "", LWLang.text("trial.disabled"));
            return;
        }
        Entity teacher = nearestTeacher(player);
        if (teacher == null) {
            player.displayClientMessage(LWLang.text("trial.no_teacher")
                    .copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        PANELS.put(player.getUUID(), new Panel(UUID.randomUUID(), now + PANEL_TICKS));
        send(player, true, teacher.getId(),
                teacherKey(teacher), Component.empty());
    }

    /** Menu action: refresh the rows or ask to start a kind at a stage. */
    public static void action(ServerPlayer player, UUID token, int entityId, int kind,
            int stage) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        if (kind < LWTrialActionPacket.REFRESH || kind >= LWTrialRules.Kind.values().length) {
            return;
        }
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        PANELS.put(player.getUUID(), new Panel(panel.token(), now + PANEL_TICKS));
        if (kind == LWTrialActionPacket.REFRESH) {
            Entity teacher = player.serverLevel().getEntity(entityId);
            if (teacher == null) {
                send(player, false, 0, "", Component.empty());
                return;
            }
            send(player, true, entityId, teacherKey(teacher), Component.empty());
            return;
        }
        start(player, entityId, kind, stage);
    }

    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        PANELS.remove(player.getUUID());
        LAST_ACTION.remove(player.getUUID());
        // A crash/logout loses the trial (memory-only run state, Sparking
        // parity): the opponent despawns so no marked body lingers.
        Run run = RUNS.remove(player.getUUID());
        if (run != null) {
            Mob opponent = findOpponent(player.server, run.opponentId);
            if (opponent != null) {
                opponent.getPersistentData().remove(OPPONENT_MARKER);
                opponent.discard();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PANELS.clear();
        LAST_ACTION.clear();
    }

    // ------------------------------------------------------------------ start

    private static void start(ServerPlayer player, int entityId, int kindOrdinal,
            int stage) {
        LWTrialRules.Kind kind = LWTrialRules.Kind.values()[kindOrdinal];
        Entity entity = player.serverLevel().getEntity(entityId);
        String teacher = entity == null ? "" : teacherKey(entity);
        if (teacher.isEmpty() || !LWTrialRules.kinds(teacher, raceKey(player))
                .contains(kind)) {
            reopen(player, entityId, teacher, LWLang.text("trial.refused"));
            return;
        }
        StatsData data = data(player);
        boolean gatesPass = LWGodKiRules.ready(gatesMap(player, data));
        int activeStage = activeStage(kind, data);
        if (activeStage <= 0) {
            reopen(player, entityId, teacher, LWLang.text("trial.earned"));
            return;
        }
        LWTrialRules.Stats stats = stats(player, data);
        List<LWTrialRules.Need> unmet = LWTrialRules.unmet(kind, activeStage, stats);
        if (!gatesPass || !unmet.isEmpty()) {
            reopen(player, entityId, teacher, LWLang.text("trial.refused"));
            return;
        }
        // The instant grant is the one body that needs no bout: Sparking's
        // KIBITO path is RUNS.put + finish(true) - the grant itself.
        if (LWTrialRules.family(kind) == LWTrialRules.Family.INSTANT) {
            grant(player, LWTrialRules.grant(kind, 0));
            reopen(player, entityId, teacher, LWLang.text("trial.won"));
            return;
        }
        // The limit breaker settles through the ritual lever: instant grant
        // when the lever is off, the donor circle when it is on (open call 3).
        if (LWTrialRules.family(kind) == LWTrialRules.Family.RITUAL) {
            if (!LivingWorldConfig.lwTrialLimitBreakerRitual()) {
                grant(player, LWTrialRules.grant(kind, 0));
                reopen(player, entityId, teacher, LWLang.text("trial.won"));
                return;
            }
            Component why = donorCircle(player);
            if (why != null) {
                reopen(player, entityId, teacher, why);
                return;
            }
            grant(player, LWTrialRules.grant(kind, 0));
            reopen(player, entityId, teacher, LWLang.text("trial.won"));
            return;
        }
        // The control trials hold the release ladder before the real master -
        // no opponent is spawned and any damage forfeits.
        if (LWTrialRules.family(kind) == LWTrialRules.Family.CONTROL) {
            String failure = startControl(player, kind, entityId);
            if (failure != null) {
                reopen(player, entityId, teacher,
                        LWLang.text("trial.failed." + failure));
                return;
            }
            send(player, false, 0, "", Component.empty());
            return;
        }
        // The edge, blade, stance-dance and absorb bodies are live.
        LWTrialRules.Family family = LWTrialRules.family(kind);
        if (family == LWTrialRules.Family.EDGE || family == LWTrialRules.Family.BLADE
                || family == LWTrialRules.Family.STANCE
                || family == LWTrialRules.Family.ABSORB) {
            if (kind == LWTrialRules.Kind.MAJUUB
                    && !LivingWorldConfig.lwTrialUubEnabled()) {
                reopen(player, entityId, teacher, LWLang.text("trial.refused"));
                return;
            }
            String failure = startBout(player, kind);
            if (failure != null) {
                reopen(player, entityId, teacher,
                        LWLang.text("trial.failed." + failure));
                return;
            }
            send(player, false, 0, "", Component.empty());
            return;
        }
        reopen(player, entityId, teacher, LWLang.text("trial.notwired"));
    }

    private static void reopen(ServerPlayer player, int entityId, String teacher,
            Component notice) {
        send(player, true, entityId, teacher,
                notice.copy().withStyle(ChatFormatting.RED));
    }

    private static void grant(ServerPlayer player, LWTrialRules.Grant grant) {
        StatsData data = data(player);
        if (data == null || data.getSkills() == null) return;
        if (data.getSkills().getMaxSkillLevel(grant.skill()) < grant.level()) {
            data.getSkills().registerDefaultSkill(grant.skill(), grant.level());
        }
        data.getSkills().setSkillLevel(grant.skill(), grant.level());
        NetworkHandler.sendToTrackingEntityAndSelf(new ProgressionSyncS2C(player), player);
        NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
        player.displayClientMessage(LWLang.text("trial.earned.granted",
                grant.skill(), grant.level()), false);
    }

    /**
     * The donor circle (the ritual lever's core condition): four distinct
     * other players within reach, each standing in one of the four donor god
     * forms. Returns the refusal line, or null when the circle stands. The
     * full SaiyanCircle presentation is the owner-call part - this is the
     * mechanical condition the trial settles on.
     */
    private static Component donorCircle(ServerPlayer player) {
        List<String> needed = new java.util.ArrayList<>(DONOR_FORMS);
        for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
            if (other == player || other.distanceToSqr(player) > CIRCLE_REACH_SQ) {
                continue;
            }
            StatsData data = data(other);
            if (data == null || data.getCharacter() == null
                    || !data.getCharacter().hasActiveForm()) continue;
            String form = data.getCharacter().getActiveForm();
            if (form == null) continue;
            if (needed.remove(norm(form))) {
                if (needed.isEmpty()) return null;
            }
        }
        return LWLang.text("trial.ritual.missing");
    }

    /** The donor god forms the circle asks for (Sparking's donorForms defaults). */
    private static final List<String> DONOR_FORMS = List.of("supersaiyangod",
            "supersaiyanblue", "supersaiyanblueevolved", "supersaiyanblueperfected");

    /** The circle's standing reach (blocks squared). */
    private static final double CIRCLE_REACH_SQ = 16.0D * 16.0D;

    // ------------------------------------------------------------------ bouts

    /**
     * Spawns the roster body six blocks ahead of the player and registers the
     * run. The opponent is unfrozen and fights back - the edge counters only
     * make sense under pressure. Returns the failure key suffix, or null.
     */
    private static String startBout(ServerPlayer player, LWTrialRules.Kind kind) {
        if (!(player.level() instanceof ServerLevel level)) return "spawn";
        StatsData data = data(player);
        int stage = activeStage(kind, data);
        EntityType<? extends Mob> type = roster(kind, stage);
        if (type == null) return "spawn";
        Mob opponent;
        try {
            opponent = type.create(level);
        } catch (RuntimeException t) {
            return "spawn";
        }
        if (opponent == null) return "spawn";
        Vec3 look = player.getLookAngle();
        Vec3 at = player.position().add(look.x * 6.0D, 0.0D, look.z * 6.0D);
        BlockPos ground = BlockPos.containing(at);
        opponent.moveTo(at.x, ground.getY(), at.z, player.getYRot(), 0.0F);
        opponent.setPersistenceRequired();
        if (!level.addFreshEntity(opponent)) return "spawn";
        opponent.setTarget(player);
        opponent.getPersistentData().putUUID(OPPONENT_MARKER, player.getUUID());
        snapshotStance(player);
        long now = level.getGameTime();
        Run run = new Run(player.getUUID(), kind, opponent.getUUID(), now, stage);
        if (LWTrialRules.family(kind) == LWTrialRules.Family.STANCE) {
            // The dance opens on guard with the next stance already telegraphed.
            run.stance = LWTrialRules.STANCE_GUARD;
            run.coming = LWTrialRules.nextStance(run.stance,
                    player.getRandom().nextDouble());
            run.stanceEnds = now + LWTrialRules.stanceTicks(run.stance)
                    + LWTrialRules.STANCE_TELEGRAPH_TICKS;
            player.displayClientMessage(LWLang.text("trial.majuub.greet"), false);
        }
        RUNS.put(player.getUUID(), run);
        player.displayClientMessage(LWLang.text("trial.started"), true);
        return null;
    }

    /** The stance snapshot at start; changing form mid-trial forfeits. */
    private static void snapshotStance(ServerPlayer player) {
        StatsData data = data(player);
        CompoundTag root = player.getPersistentData();
        if (data == null || data.getCharacter() == null) {
            root.putString(STANCE_KEY, "");
            return;
        }
        var character = data.getCharacter();
        String formGroup = character.getActiveFormGroup() == null
                ? "" : character.getActiveFormGroup();
        String form = !character.hasActiveForm() || character.getActiveForm() == null
                ? "" : character.getActiveForm();
        String stackGroup = character.getActiveStackFormGroup() == null
                ? "" : character.getActiveStackFormGroup();
        String stackForm = !character.hasActiveStackForm()
                || character.getActiveStackForm() == null
                ? "" : character.getActiveStackForm();
        root.putString(STANCE_KEY, formGroup + ":" + form + "|" + stackGroup + ":"
                + stackForm);
    }

    private static boolean stanceChanged(ServerPlayer player) {
        StatsData data = data(player);
        String saved = player.getPersistentData().getString(STANCE_KEY);
        if (data == null || data.getCharacter() == null) {
            return !saved.isEmpty();
        }
        var character = data.getCharacter();
        String formGroup = character.getActiveFormGroup() == null
                ? "" : character.getActiveFormGroup();
        String form = !character.hasActiveForm() || character.getActiveForm() == null
                ? "" : character.getActiveForm();
        String stackGroup = character.getActiveStackFormGroup() == null
                ? "" : character.getActiveStackFormGroup();
        String stackForm = !character.hasActiveStackForm()
                || character.getActiveStackForm() == null
                ? "" : character.getActiveStackForm();
        String now = formGroup + ":" + form + "|" + stackGroup + ":" + stackForm;
        return !now.equals(saved);
    }

    /**
     * The trial tick, folded from {@link SparManager#onServerTick} (5-t
     * cadence, no new global handler). Clock, opponent death, knockdown,
     * stance change, leash and re-aggro for every family; the stance clock and
     * the absorb contact for their families; the HUD board line every second.
     */
    public static void tick(MinecraftServer server) {
        if (RUNS.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Run run : List.copyOf(RUNS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(run.playerId);
            Mob opponent = findOpponent(server, run.opponentId);
            if (player == null || opponent == null || !opponent.isAlive()) {
                finish(server, run, false, "lost");
                continue;
            }
            StatsData stats = data(player);
            if (player.isDeadOrDying()
                    || (stats != null && stats.getStatus() != null
                            && stats.getStatus().isKnockedDown())) {
                finish(server, run, false, "downed");
                continue;
            }
            if (stanceChanged(player)) {
                // Transforming mid-trial forfeits (Sparking's trialChanged).
                finish(server, run, false, "stance");
                continue;
            }
            LWTrialRules.Family family = LWTrialRules.family(run.kind);
            double leash = family == LWTrialRules.Family.CONTROL
                    ? (double) LWTrialRules.CONTROL_LEASH
                            * LWTrialRules.CONTROL_LEASH : LEASH_SQ;
            if (player.distanceToSqr(opponent) > leash) {
                finish(server, run, false, "leash");
                continue;
            }
            if (family != LWTrialRules.Family.CONTROL
                    && opponent.getTarget() == null) {
                opponent.setTarget(player);
            }
            if (now - run.startedAt >= LWTrialRules.TRIAL_CLOCK_TICKS) {
                finish(server, run, false, "clock");
                continue;
            }
            if (family == LWTrialRules.Family.CONTROL) {
                tickControl(server, player, run, opponent, now);
            } else if (family == LWTrialRules.Family.STANCE) {
                if (stats != null && stats.getMaxEnergy() > 0.0F
                        && stats.getResources() != null
                        && stats.getResources().getCurrentEnergy()
                                < stats.getMaxEnergy() * LWTrialRules.MAJUUB_KI_FLOOR) {
                    finish(server, run, false, "spent");
                    continue;
                }
                tickStance(server, player, run, now);
            } else if (family == LWTrialRules.Family.ABSORB) {
                tickAbsorb(server, player, run, opponent, now);
            }
            if (RUNS.containsKey(run.playerId)
                    && now % (family == LWTrialRules.Family.CONTROL
                            ? 10L : HUD_TICKS) == 0L) {
                hud(player, run, opponent);
            }
        }
    }

    /**
     * Starts a control trial: no opponent - the run leashes to the master
     * entity itself (the 144-block window) and the release ladder drives the
     * body. The first cue grants the settle window for the current release.
     */
    private static String startControl(ServerPlayer player, LWTrialRules.Kind kind,
            int masterEntityId) {
        if (!(player.level() instanceof ServerLevel level)) return "spawn";
        Entity master = level.getEntity(masterEntityId);
        if (master == null || !master.isAlive()) return "spawn";
        snapshotStance(player);
        long now = level.getGameTime();
        Run run = new Run(player.getUUID(), kind, master.getUUID(), now, 0);
        double release = release(player);
        run.hold.cue(LWGodKiRules.settle((int) release, LWGodKiRules.RELEASES[0]));
        RUNS.put(player.getUUID(), run);
        player.displayClientMessage(LWLang.text("trial.control.started"), true);
        return null;
    }

    /** The player's current power release, or 0 when unreadable. */
    private static double release(ServerPlayer player) {
        StatsData data = data(player);
        return data == null || data.getResources() == null
                ? 0.0D : data.getResources().getPowerRelease();
    }

    /** Untransformed: no active form and no active stack form. */
    private static boolean inBase(ServerPlayer player) {
        StatsData data = data(player);
        return data == null || data.getCharacter() == null
                || (!data.getCharacter().hasActiveForm()
                        && !data.getCharacter().hasActiveStackForm());
    }

    /**
     * The control ladder: each task holds the release inside tolerance while
     * grounded and in base form for the hold length; a slip after the settle
     * grace costs an error and re-cues; any damage forfeits (the damage hook).
     */
    private static void tickControl(MinecraftServer server, ServerPlayer player,
            Run run, Entity master, long now) {
        int target = LWGodKiRules.RELEASES[run.task % LWGodKiRules.RELEASES.length];
        boolean inside = LWGodKiRules.controlled(release(player), target,
                inBase(player), player.onGround());
        if (inside) {
            run.held += 5;
            if (run.held >= LWGodKiRules.RELEASE_HOLD) {
                run.task++;
                run.held = 0;
                if (run.task >= LWGodKiRules.RELEASES.length) {
                    finish(server, run, true, "won");
                    return;
                }
                run.hold.cue(LWGodKiRules.settle((int) release(player),
                        LWGodKiRules.RELEASES[run.task]));
            }
            return;
        }
        if (run.hold.slipped(false, 5, LWGodKiRules.RELEASE_GRACE)) {
            run.errors++;
            if (run.errors > LWTrialRules.MAJUUB_ERRORS) {
                finish(server, run, false, "errors");
                return;
            }
            run.held = 0;
            run.hold.cue(LWGodKiRules.settle((int) release(player), target));
        }
    }

    /** Any damage forfeits a control trial (Sparking's non-sparring rule). */
    @SubscribeEvent
    public static void onControlHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || event.getAmount() <= 0.0F) {
            return;
        }
        Run run = RUNS.get(player.getUUID());
        if (run == null
                || LWTrialRules.family(run.kind) != LWTrialRules.Family.CONTROL) {
            return;
        }
        finish(player.server, run, false, "hurt");
    }

    /** The stance clock: the telegraphed next stance lands, then re-cues. */
    private static void tickStance(MinecraftServer server, ServerPlayer player,
            Run run, long now) {
        if (now < run.stanceEnds) return;
        run.stance = run.coming;
        run.openUsed = false;
        run.coming = LWTrialRules.nextStance(run.stance, player.getRandom().nextDouble());
        run.stanceEnds = now + LWTrialRules.stanceTicks(run.stance)
                + LWTrialRules.STANCE_TELEGRAPH_TICKS;
    }

    /**
     * The absorb contact: once the opponent is weakened to the floor, each 5-t
     * step of crouching within reach adds a step; any break resets the hold.
     */
    private static void tickAbsorb(MinecraftServer server, ServerPlayer player,
            Run run, Mob opponent, long now) {
        if (now % LWTrialRules.ABSORB_STEP_TICKS != 0L) return;
        boolean touching = player.isShiftKeyDown()
                && player.distanceToSqr(opponent) <= LWTrialRules.ABSORB_REACH_SQ;
        if (!run.weakened || !touching) {
            run.absorbed = 0;
            return;
        }
        run.absorbed = LWTrialRules.absorbStep(run.absorbed);
        if (LWTrialRules.absorbPassed(run.absorbed)) {
            finish(server, run, true, "won");
        }
    }

    private static Mob findOpponent(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) return mob;
        }
        return null;
    }

    private static void hud(ServerPlayer player, Run run, Mob opponent) {
        LWTrialRules.Family family = LWTrialRules.family(run.kind);
        String line;
        if (family == LWTrialRules.Family.CONTROL) {
            String phase = run.hold.settling() > 0
                    ? LWLang.string("trial.control.settling")
                    : LWLang.string("trial.control.holding");
            line = LWLang.string("trial.control.hud", run.task + 1,
                    LWGodKiRules.RELEASES[run.task % LWGodKiRules.RELEASES.length],
                    phase, run.errors, LWTrialRules.MAJUUB_ERRORS + 1);
        } else if (family == LWTrialRules.Family.BLADE) {
            line = LWLang.string("trial.blade.hud", run.bladeHits,
                    LWTrialRules.BLADE_HITS);
        } else if (family == LWTrialRules.Family.STANCE) {
            String stance = LWLang.string("trial.stance." + run.stance);
            String coming = LWLang.string("trial.stance." + run.coming);
            line = LWLang.string("trial.stance.hud", stance, coming,
                    run.openings, LWTrialRules.MAJUUB_OPENINGS,
                    run.errors, LWTrialRules.MAJUUB_ERRORS + 1);
        } else if (family == LWTrialRules.Family.ABSORB) {
            line = run.weakened
                    ? LWLang.string("trial.absorb.hud", run.absorbed,
                            LWTrialRules.ABSORB_HOLD_TICKS)
                    : LWLang.string("trial.absorb.health",
                            (int) (opponent.getHealth() * 100.0F
                                    / opponent.getMaxHealth()));
        } else {
            line = LWLang.string("trial.edge.hud", run.hits,
                    run.kind == LWTrialRules.Kind.SSJ5
                            ? LWTrialRules.SSJ5_HITS : LWTrialRules.BEAST_HITS,
                    run.edgeHits,
                    run.kind == LWTrialRules.Kind.SSJ5
                            ? LWTrialRules.SSJ5_EDGE_HITS
                            : LWTrialRules.BEAST_EDGE_HITS);
        }
        LWNetwork.sendLessonBoard(player, new com.dmzlivingworld.network.LWLessonBoardPacket(
                true, LWLang.string("trial.title"), line,
                com.dmzlivingworld.network.LWLessonBoardPacket.HOLD_TICKS));
    }

    /**
     * The trial's damage path (Sparking's onDamage, LivingDamageEvent): direct
     * player damage on the marked opponent. Edge bouts count hits past the
     * debounce with the edge check; the blade bout counts drawn-blade strikes;
     * the stance dance resolves OPEN/COUNTER/GUARD; the absorb trials clamp at
     * the 15% floor. The final-blow kill is blocked in every family - the
     * trial ends through its own conditions, not the opponent's death.
     */
    @SubscribeEvent
    public static void onTrialDamage(LivingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        Run run = RUNS.get(player.getUUID());
        if (run == null) return;
        if (!(event.getEntity() instanceof Mob opponent)
                || !run.opponentId.equals(opponent.getUUID())) return;
        float amount = event.getAmount();
        if (amount <= 0.0F) return;
        long now = player.serverLevel().getGameTime();
        LWTrialRules.Family family = LWTrialRules.family(run.kind);
        if (family == LWTrialRules.Family.ABSORB) {
            absorbDamage(event, player, run, opponent, now);
            return;
        }
        if (family == LWTrialRules.Family.STANCE) {
            stanceDamage(event, player, run, now);
            return;
        }
        // Edge and blade: the final blow is blocked, then the counters.
        float floor = opponent.getMaxHealth() * 0.15F;
        if (event.getEntity().getHealth() - amount <= floor) {
            event.setCanceled(true);
            return;
        }
        if (now - run.lastHit < LWTrialRules.HIT_DEBOUNCE_TICKS) return;
        if (family == LWTrialRules.Family.BLADE) {
            if (!bladeDrawn(player)) return;
            run.bladeHits++;
            run.hits++;
        } else {
            run.hits++;
            if (player.getHealth() <= player.getMaxHealth()
                    * LWTrialRules.EDGE_HEALTH_FRACTION) {
                run.edgeHits++;
            }
        }
        run.lastHit = now;
        boolean passed = family == LWTrialRules.Family.BLADE
                ? run.bladeHits >= LWTrialRules.BLADE_HITS
                : LWTrialRules.edgePassed(run.kind, run.hits, run.edgeHits);
        if (passed) {
            finish(player.server, run, true, "won");
        }
    }

    /** OPEN counts once per window; COUNTER reflects and errors; GUARD blocks. */
    private static void stanceDamage(LivingDamageEvent event, ServerPlayer player,
            Run run, long now) {
        int outcome = LWTrialRules.stanceOutcome(run.stance);
        if (outcome == LWTrialRules.OUTCOME_BLOCKED) {
            event.setCanceled(true);
            return;
        }
        if (outcome == LWTrialRules.OUTCOME_COUNTERED) {
            event.setCanceled(true);
            if (now - run.lastHit < LWTrialRules.HIT_DEBOUNCE_TICKS) return;
            run.lastHit = now;
            run.errors++;
            player.hurt(player.damageSources().generic(),
                    (float) LWTrialRules.stanceReflect(player.getMaxHealth()));
            return;
        }
        // OPEN: the first strike in the window lands and counts.
        if (run.openUsed) return;
        run.openUsed = true;
        run.openings++;
        event.setAmount(0.0F);
        if (LWTrialRules.stancePassed(run.openings, run.errors)) {
            finish(player.server, run, true, "won");
        }
    }

    /** The absorb floor: crossing it weakens the opponent, then the hold runs. */
    private static void absorbDamage(LivingDamageEvent event, ServerPlayer player,
            Run run, Mob opponent, long now) {
        float floor = (float) LWTrialRules.absorbFloor(opponent.getMaxHealth());
        float amount = event.getAmount();
        float health = opponent.getHealth();
        if (health - amount < floor) {
            event.setAmount(Math.max(0.0F, health - floor));
        }
        if (!run.weakened && opponent.getHealth() - event.getAmount() <= floor) {
            run.weakened = true;
            player.displayClientMessage(
                    LWLang.text("trial.absorb.weakened").copy()
                            .withStyle(ChatFormatting.GREEN), true);
        }
    }

    /** The ki blade drawn check (Sparking's DivineBlade.drawn re-implemented). */
    private static boolean bladeDrawn(ServerPlayer player) {
        StatsData data = data(player);
        if (data == null || data.getStatus() == null) return false;
        String type = data.getStatus().getKiWeaponType();
        return PlayerAttackHelper.isKiWeaponActive(player)
                && ("blade".equals(type) || "scythe".equals(type));
    }

    /** Shared teardown: the opponent despawns, the board clears, the grant pays. */
    private static void finish(MinecraftServer server, Run run, boolean won,
            String whyKey) {
        if (RUNS.remove(run.playerId) == null) return;
        ServerPlayer player = server.getPlayerList().getPlayer(run.playerId);
        Mob opponent = findOpponent(server, run.opponentId);
        if (opponent != null) {
            opponent.getPersistentData().remove(OPPONENT_MARKER);
            opponent.discard();
        }
        if (player == null) return;
        player.getPersistentData().remove(STANCE_KEY);
        LWNetwork.sendLessonBoard(player,
                new com.dmzlivingworld.network.LWLessonBoardPacket(false, "", "", 0));
        if (won) {
            grant(player, LWTrialRules.grant(run.kind, run.stage));
            player.displayClientMessage(LWLang.text("trial.won"), false);
        } else {
            player.displayClientMessage(
                    LWLang.text("trial.lost." + whyKey).copy()
                            .withStyle(ChatFormatting.RED), false);
        }
    }

    /** True while the player's own trial bout runs - the busy gate reads this. */
    public static boolean isRunning(ServerPlayer player) {
        return player != null && RUNS.containsKey(player.getUUID());
    }

    // ------------------------------------------------------------------ view

    private static void send(ServerPlayer player, boolean open, int entityId,
            String teacher, Component notice) {
        Panel panel = PANELS.get(player.getUUID());
        UUID token = panel == null ? new UUID(0L, 0L) : panel.token();
        List<Row> rows = List.of();
        if (open) {
            rows = rows(player, data(player), teacher);
        }
        LWNetwork.sendTrialMenu(player, new LWTrialMenuPacket(open, token, notice,
                entityId, teacher, rows));
    }

    private static List<Row> rows(ServerPlayer player, StatsData data, String teacher) {
        List<Row> rows = new ArrayList<>();
        if (data == null) return rows;
        String race = raceKey(player);
        List<Req> gates = gateReqs(player, data);
        boolean gatesPass = LWGodKiRules.ready(gatesMap(player, data));
        LWTrialRules.Stats stats = stats(player, data);
        for (LWTrialRules.Kind kind : LWTrialRules.kinds(teacher, race)) {
            int stage = activeStage(kind, data);
            boolean earned = stage <= 0;
            Component name = LWLang.text("trial.kind."
                    + kind.name().toLowerCase(Locale.ROOT));
            List<Req> reqs = new ArrayList<>(gates);
            if (!earned) {
                for (LWTrialRules.Need need : LWTrialRules.unmet(kind, stage, stats)) {
                    reqs.add(new Req(false,
                            LWLang.text("trial.need." + need.key())));
                }
            }
            int status = earned ? Row.DONE
                    : gatesPass && reqs.stream().allMatch(Req::met) ? Row.READY
                    : Row.LOCKED;
            rows.add(new Row(kind.ordinal(), stage, name, status, reqs));
        }
        return rows;
    }

    /**
     * The shared gate lines every trial row copies: ki control, the release
     * window, then whatever else is unmet - the god ki menu's basics logic on
     * the trial packet's own Req type.
     */
    private static List<Req> gateReqs(ServerPlayer player, StatsData data) {
        Map<String, Boolean> free = new java.util.LinkedHashMap<>(gatesMap(player, data));
        List<Req> out = new ArrayList<>();
        out.add(new Req(Boolean.TRUE.equals(free.remove("req.kicontrol")),
                LWLang.text("req.kicontrol")));
        out.add(new Req(Boolean.TRUE.equals(free.remove("req.max_release")),
                LWLang.text("req.max_release")));
        if (LWGodKiRules.ready(free)) {
            out.add(new Req(true, LWLang.text("req.free")));
        } else {
            free.forEach((key, met) -> {
                if (!met) out.add(new Req(false, LWLang.text(key)));
            });
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    /** The nearest entity within the window whose NPC key is a known teacher. */
    private static Entity nearestTeacher(ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(LWTrialRules.WINDOW_DISTANCE);
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : player.serverLevel().getEntitiesOfClass(Entity.class, box,
                e -> e != null && e.isAlive() && !e.isRemoved()
                        && e != player)) {
            String key = teacherKey(entity);
            if (key.isEmpty() || !TEACHERS.contains(key)) continue;
            double distance = entity.distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    /** The NPC key a live entity resolves to, lower-case ("" when unresolvable). */
    static String teacherKey(Entity entity) {
        if (entity == null) return "";
        try {
            String key = NpcDispositionService.resolveNpcKey(entity);
            return key == null ? "" : norm(key);
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String raceKey(ServerPlayer player) {
        StatsData data = data(player);
        if (data == null || data.getCharacter() == null) return "";
        String race = data.getCharacter().getRaceName();
        return race == null ? "" : norm(race);
    }

    /** The stage a kind currently offers (0 when earned or not stage-based). */
    static int activeStage(LWTrialRules.Kind kind, StatsData data) {
        if (data == null || data.getSkills() == null) return -1;
        return switch (kind) {
            case CELL_NAMEK -> LWTrialRules.sampleStage(
                    data.getSkills().getSkillLevel("piccolobiodata"));
            case CELL_FROST -> LWTrialRules.sampleStage(
                    data.getSkills().getSkillLevel("friezabiodata"));
            case SUPER17 -> LWTrialRules.hellStage(
                    data.getSkills().getSkillLevel("hellfusion"));
            case GOLDEN -> data.getSkills().getSkillLevel("frostgodforms") >= 1 ? 0 : 1;
            case BLACK -> data.getSkills().getSkillLevel("frostgodforms") >= 2 ? 0 : 1;
            default -> data.getSkills().getSkillLevel(
                    LWTrialRules.grant(kind, 0).skill()) >= LWTrialRules.grant(kind, 0).level()
                    ? 0 : 1;
        };
    }

    /** The pure stats view over DMZ's capability (the needs model's input). */
    static LWTrialRules.Stats stats(ServerPlayer player, StatsData data) {
        return new LWTrialRules.Stats() {
            @Override public int skill(String id) {
                return data != null && data.getSkills() != null
                        ? data.getSkills().getSkillLevel(id) : 0;
            }

            @Override public int mastery(String group, String form) {
                if (data == null || data.getCharacter() == null) return 0;
                return (int) data.getCharacter().getFormMasteries()
                        .getMastery(group, form);
            }

            @Override public boolean questDone(String questId) {
                return data != null && data.getPlayerQuestData() != null
                        && data.getPlayerQuestData().isQuestCompleted(questId);
            }

            @Override public String race() {
                return raceKey(player);
            }

            @Override public boolean hasTail() {
                return data != null && data.getCharacter() != null
                        && data.getCharacter().isHasSaiyanTail();
            }

            @Override public boolean hasDivineKi() {
                return LWGodKiManager.divine(data);
            }

            @Override public boolean androidUpgraded() {
                return data != null && data.getStatus() != null
                        && data.getStatus().isAndroidUpgraded();
            }

            @Override public String activeForm() {
                if (data == null || data.getCharacter() == null
                        || !data.getCharacter().hasActiveForm()) return "";
                String form = data.getCharacter().getActiveForm();
                return form == null ? "" : norm(form);
            }
        };
    }

    /** The gates as a plain map for the ready check. */
    private static Map<String, Boolean> gatesMap(ServerPlayer player, StatsData data) {
        return LWGodKiManager.gates(player, data);
    }

    private static String norm(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    /** The player's DMZ stats, or null. */
    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }
}
