package com.dmzlivingworld.training;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.compat.CharacterSlotsCompat;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWDestroyerActionPacket;
import com.dmzlivingworld.network.LWDestroyerMenuPacket;
import com.dmzlivingworld.network.LWDestroyerMenuPacket.Req;
import com.dmzlivingworld.network.LWDestroyerMenuPacket.Row;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.world.SparManager;
import com.dragonminez.common.config.ConfigManager;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Beerus destroyer career (issue #16 T6), re-implemented on Living World's own surface from
 * Sparking's DestroyerCareer: a per-player record of stages, bests and flags, the career
 * menu over its own packets, and the UE target drill delegated to the lesson engine. The
 * run state folds into the existing spar handler ({@link SparManager#onServerTick}) so no
 * new global tick exists (#3), and no world scan is ever performed.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWDestroyerManager {
    /** Persistent-data record: stage, bests and the career flags. */
    private static final String RECORD = "lw_destroyer";
    private static final String STAGE = "stage";
    private static final String BEST = "best";
    private static final String BEATEN = "beaten";
    private static final String JUDGED = "judged";
    private static final String MISSION = "mission";
    private static final String MISSION_ERRORS_KEY = "mission_errors";
    private static final String MISSION_TICKS = "mission_ticks";
    private static final String MISSION_CASE = "mission_case";
    private static final String MISSION_DONE = "mission_done";
    private static final String SEAT_CONFIRM = "seat_confirm";

    /** Best-score keys per step (Sparking's ue1..z4). */
    static final String[] KEYS = {"ue1", "ue2", "ue3", "z1", "z2", "z3", "z4"};

    /** Menu panel lifetime and the action rate limit (Sparking's 1200t / 4t parity). */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 4L;
    private static final String ULTRA_EGO_SKILL = "ultraego";

    /** Sub-phases land behind this set: T6b adds the ego-meter fights. */
    private static final Set<Integer> SUPPORTED = Set.of(LWDestroyerRules.UE_TARGETS,
            LWDestroyerRules.UE_SIGN, LWDestroyerRules.UE_MASTERY, LWDestroyerRules.FINAL);

    private static final Map<UUID, Panel> PANELS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();

    private LWDestroyerManager() {}

    // ------------------------------------------------------------------ menu

    /** Opens the career menu ({@code /livingworld destroyer menu}). */
    public static void openMenu(ServerPlayer player) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            send(player, false, LWLang.text("destroyer.disabled"));
            return;
        }
        PANELS.put(player.getUUID(), new Panel(UUID.randomUUID(), now + PANEL_TICKS));
        Component notice = ready(player) ? Component.empty() : LWLang.text("destroyer.unavailable");
        send(player, true, notice);
    }

    /** Menu action: start a stage, refresh the rows or pause the running lesson. */
    public static void action(ServerPlayer player, UUID token, int step) {
        if (player == null) return;
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        if (step < LWDestroyerActionPacket.PAUSE
                || (step > LWDestroyerRules.FINAL && (step < 10 || step > 12))) return;
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        PANELS.put(player.getUUID(), new Panel(panel.token(), now + PANEL_TICKS));
        if (step == LWDestroyerActionPacket.REFRESH) {
            send(player, true, Component.empty());
            return;
        }
        if (step == LWDestroyerActionPacket.PAUSE) {
            if (LWLessonManager.isLessonActive(player)) {
                LWLessonManager.stop(player);
                send(player, true, LWLang.text("destroyer.paused"));
            } else {
                send(player, true, Component.empty());
            }
            return;
        }
        Component why = refuse(player, step);
        if (why != null) {
            send(player, true, why.copy().withStyle(ChatFormatting.RED));
            return;
        }
        // A won FINAL bout offers the commission instead of a rematch: the first
        // press asks for confirmation, the second takes the seat and appoints.
        if (step == LWDestroyerRules.FINAL && record(player).getBoolean(BEATEN)) {
            commission(player);
            return;
        }
        // The z-missions are menu-driven: the row action begins/abandons, the
        // world goal completes them, and the judgment answers are actions 10-12.
        if (step >= LWDestroyerRules.OBSERVE && step <= LWDestroyerRules.JUDGE) {
            mission(player, step, 0);
            return;
        }
        if (step >= 10 && step <= 12 && judgmentStep(record(player)) >= 0) {
            judgmentAnswer(player, step - 10);
            return;
        }
        LWLessonManager.Kind kind = switch (step) {
            case LWDestroyerRules.UE_TARGETS -> LWLessonManager.Kind.UE_TARGETS;
            case LWDestroyerRules.UE_SIGN -> LWLessonManager.Kind.UE_SIGN;
            case LWDestroyerRules.UE_MASTERY -> LWLessonManager.Kind.UE_MASTERY;
            case LWDestroyerRules.FINAL -> LWLessonManager.Kind.FINAL;
            default -> null;
        };
        if (kind == null) {
            send(player, true, LWLang.text("destroyer.not_ready").copy().withStyle(ChatFormatting.RED));
            return;
        }
        Component refusal = LWLessonManager.start(player, kind);
        if (refusal != null) {
            send(player, true, refusal.copy().withStyle(ChatFormatting.RED));
            return;
        }
        send(player, false, Component.empty());
    }

    private static boolean ready(ServerPlayer player) {
        StatsData data = data(player);
        return LWGodKiRules.ready(LWGodKiManager.gates(player, data))
                && available(player, data);
    }

    /** Why a start may not happen, or null when it may (Sparking's refusal order). */
    private static Component refuse(ServerPlayer player, int step) {
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            return LWLang.text("destroyer.disabled");
        }
        if (LWLessonManager.isLessonActive(player) || LWGodKiManager.isActive(player)) {
            return LWLang.text("destroyer.busy");
        }
        if (SparManager.isPlayerInSpar(player)) return LWLang.text("destroyer.spar");
        StatsData data = data(player);
        if (!LWGodKiRules.ready(LWGodKiManager.gates(player, data))) {
            return LWLang.text("destroyer.unavailable");
        }
        int held = lessonStage(player);
        if (!LWDestroyerRules.available(held, held, divine(data), ego(data),
                mastery(data, "sign"), mastery(data, "mastered"))) {
            return LWLang.text("destroyer." + LWDestroyerRules.missing(step, held,
                    divine(data), ego(data), mastery(data, "sign"),
                    mastery(data, "mastered")));
        }
        // Sparking's DestroyerCareer.start: the native UE stack form must be
        // unlocked (FormRequisites), the release must sit at 100, and the
        // mastery lesson additionally requires the Sign form to be ACTIVE.
        if (step == LWDestroyerRules.UE_SIGN || step == LWDestroyerRules.UE_MASTERY
                || step == LWDestroyerRules.FINAL) {
            String form = step == LWDestroyerRules.UE_SIGN ? "sign" : "mastered";
            com.dragonminez.common.config.FormConfig.FormData native_ =
                    ConfigManager.getStackForm("ultraego", form);
            var lock = native_ == null ? null
                    : com.dragonminez.common.util.FormRequisites.check(data, native_, false);
            if (lock == null || lock.isLocked()) return LWLang.text("destroyer.need.native");
            if (data.getResources().getPowerRelease() < 100) {
                return LWLang.text("destroyer.need.release");
            }
        }
        if (step == LWDestroyerRules.UE_MASTERY) {
            var character = data.getCharacter();
            boolean inSign = character != null
                    && "ultraego".equals(character.getActiveStackFormGroup())
                    && "sign".equals(character.getActiveStackForm());
            if (!inSign) return LWLang.text("destroyer.need.stance");
        }
        if (!SUPPORTED.contains(step)) return LWLang.text("destroyer.not_ready");
        return null;
    }

    private static boolean available(ServerPlayer player, StatsData data) {
        int held = lessonStage(player);
        return LWDestroyerRules.available(held, held, LWGodKiManager.divine(data), ego(data),
                mastery(data, "sign"), mastery(data, "mastered"));
    }

    // -------------------------------------------------------------- z-missions

    private static int missionAccepted(CompoundTag saved) {
        return saved.contains(MISSION) ? saved.getInt(MISSION) : -1;
    }

    private static int judgmentStep(CompoundTag saved) {
        int accepted = missionAccepted(saved);
        return LWDestroyerRules.judgment(accepted) ? accepted : -1;
    }

    /** Begins a mission stage (the row action on an unaccepted stage). */
    private static void mission(ServerPlayer player, int step, int choice) {
        CompoundTag saved = record(player);
        if (missionAccepted(saved) == step) {
            if (goalMet(player, step, saved)) {
                saved.putInt(MISSION, -1);
                lessonResult(player, step, true, 100);
            } else {
                send(player, true, LWLang.text("destroyer.mission.status",
                        missionStatus(player, step)).copy().withStyle(ChatFormatting.YELLOW));
            }
            return;
        }
        saved.putInt(MISSION, step);
        saved.putInt(MISSION_ERRORS_KEY, 0);
        saved.putInt(MISSION_TICKS, 0);
        saved.putInt(MISSION_CASE, 0);
        saved.putBoolean(MISSION_DONE, false);
        player.displayClientMessage(
                LWLang.text("destroyer.mission.accepted." + step), false);
        if (step == LWDestroyerRules.JUDGE) presentCase(player, saved.getInt(MISSION_CASE));
        send(player, true, Component.empty());
    }

    private static boolean goalMet(ServerPlayer player, int step, CompoundTag saved) {
        if (step == LWDestroyerRules.OBSERVE) {
            return saved.getInt(MISSION_TICKS) >= LWDestroyerRules.MISSION_OBSERVE_TICKS;
        }
        if (step == LWDestroyerRules.INTERVENE) {
            return saved.getBoolean(MISSION_DONE);
        }
        return false;
    }

    private static String missionStatus(ServerPlayer player, int step) {
        CompoundTag saved = record(player);
        if (step == LWDestroyerRules.OBSERVE) {
            return LWLang.string("destroyer.mission.observe",
                    saved.getInt(MISSION_TICKS) * 100 / LWDestroyerRules.MISSION_OBSERVE_TICKS);
        }
        if (step == LWDestroyerRules.INTERVENE) {
            return LWLang.string("destroyer.mission.intervene",
                    saved.getInt(MISSION_ERRORS_KEY));
        }
        return LWLang.string("destroyer.mission.judge", saved.getInt(MISSION_CASE) + 1,
                LWDestroyerRules.Z3_SCENARIOS);
    }

    /** The judgment answer flow: a right answer advances, all right sets judged. */
    private static void judgmentAnswer(ServerPlayer player, int choice) {
        CompoundTag saved = record(player);
        int step = judgmentStep(saved);
        int scenario = saved.getInt(MISSION_CASE);
        if (LWDestroyerRules.judged(scenario, choice)) {
            if (scenario + 1 < LWDestroyerRules.Z3_SCENARIOS) {
                saved.putInt(MISSION_CASE, scenario + 1);
                player.displayClientMessage(
                        LWLang.text("destroyer.mission.judgment.right"), false);
                presentCase(player, scenario + 1);
            } else {
                saved.putBoolean(JUDGED, true);
                saved.putInt(MISSION, -1);
                lessonResult(player, step, true, 100);
            }
        } else {
            player.displayClientMessage(
                    LWLang.text("destroyer.mission.judgment.recheck"), false);
        }
        send(player, true, Component.empty());
    }

    /** The staff shows the case: its header line, then the scenario text. */
    private static void presentCase(ServerPlayer player, int scenario) {
        player.displayClientMessage(LWLang.text("destroyer.mission.judge",
                scenario + 1, LWDestroyerRules.Z3_SCENARIOS), false);
        player.displayClientMessage(caseText(scenario), false);
    }

    /** The localized judgment case for a scenario (Sparking's z3.clue lore). */
    private static Component caseText(int scenario) {
        return LWLang.text("destroyer.mission.judge.case." + scenario + ".text");
    }

    /** A menace death during an intervene mission marks its goal met. */
    public static void onMenaceDefeated(ServerPlayer player) {
        CompoundTag saved = record(player);
        if (missionAccepted(saved) == LWDestroyerRules.INTERVENE) {
            saved.putBoolean(MISSION_DONE, true);
        }
    }

    /** The z-mission tick, folded into the menace handler - no new tick handler (#3). */
    /** The z-mission tick, folded into the menace handler - no new tick handler (#3). */
    public static void tickMissions(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickPlayerMissions(player);
        }
    }

    private static void tickPlayerMissions(ServerPlayer player) {
        CompoundTag saved = record(player);
        if (missionAccepted(saved) != LWDestroyerRules.OBSERVE) return;
        if (!player.isAlive() || player.isCreative()) return;
        boolean near = false;
        for (var entity : player.level().getEntities(player, player.getBoundingBox().inflate(48.0D))) {
            if (entity instanceof com.dmzlivingworld.entity.AmbientFighterEntity fighter
                    && com.dmzlivingworld.world.WorldMenaceManager.isWorldMenace(fighter)) {
                near = true;
                break;
            }
        }
        if (!near) return;
        int ticks = saved.getInt(MISSION_TICKS) + 5;
        saved.putInt(MISSION_TICKS, ticks);
        if (ticks % 100 == 0) {
            player.displayClientMessage(LWLang.text("destroyer.mission.observe.progress",
                    ticks * 100 / LWDestroyerRules.MISSION_OBSERVE_TICKS), true);
        }
    }

    // ------------------------------------------------------------------ seat

    /**
     * The commission (Sparking's DestroyerCareer commission): a won FINAL bout
     * takes Beerus' seat - open, or the holder's own - and appoints stage 7.
     * The first press only asks for confirmation; taking the seat is final.
     */
    private static void commission(ServerPlayer player) {
        CompoundTag saved = record(player);
        LWDestroyerSeatData seat = LWDestroyerSeatData.get(player.serverLevel());
        if (!seat.mayTake(player.getUUID())) {
            send(player, true, LWLang.text("destroyer.seat.held", seat.holderName()));
            return;
        }
        if (!saved.getBoolean(SEAT_CONFIRM)) {
            saved.putBoolean(SEAT_CONFIRM, true);
            send(player, true, LWLang.text("destroyer.confirm"));
            return;
        }
        saved.putBoolean(SEAT_CONFIRM, false);
        seat.claim(player.getUUID(), player.getGameProfile().getName());
        saved.putInt(STAGE, LWDestroyerRules.APPOINTED);
        player.displayClientMessage(LWLang.text("destroyer.commissioned"), false);
        send(player, false, Component.empty());
    }

    // ------------------------------------------------------------------ record

    static CompoundTag record(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(RECORD, 10)) root.put(RECORD, new CompoundTag());
        return root.getCompound(RECORD);
    }

    static int stage(ServerPlayer player) {
        CompoundTag saved = record(player);
        return LWDestroyerRules.stage(saved.contains(STAGE), saved.getInt(STAGE), 0);
    }

    /** The stage as held: a reset Ultra Ego skill offers its granting step again. */
    static int lessonStage(ServerPlayer player) {
        return LWDestroyerRules.held(stage(player), ego(data(player)));
    }

    private static void rememberBest(CompoundTag saved, int step, int value) {
        if (step < 0 || step >= KEYS.length) return;
        CompoundTag best = saved.getCompound(BEST);
        if (value > best.getInt(KEYS[step])) {
            best.putInt(KEYS[step], value);
            saved.put(BEST, best);
        }
    }

    /** Lesson outcome (Sparking's lessonResult): bests, stage advance, Ultra Ego grants. */
    static void lessonResult(ServerPlayer player, int step, boolean success, int score) {
        if (!success) {
            player.displayClientMessage(LWLang.text("destroyer.failed"), false);
            send(player, false, Component.empty());
            return;
        }
        CompoundTag saved = record(player);
        rememberBest(saved, step, score);
        int stage = stage(player);
        if (step == LWDestroyerRules.FINAL) {
            saved.putBoolean(BEATEN, true);
            player.displayClientMessage(LWLang.text("destroyer.final.won"), false);
            send(player, false, Component.empty());
            return;
        }
        saved.putInt(STAGE, Math.max(stage, LWDestroyerRules.next(stage, step, true,
                saved.getBoolean(JUDGED))));
        int level = LWDestroyerRules.grants(step);
        StatsData data = data(player);
        if (level > 0 && data != null && data.getSkills() != null
                && level > data.getSkills().getSkillLevel(ULTRA_EGO_SKILL)) {
            if (data.getSkills().getMaxSkillLevel(ULTRA_EGO_SKILL) < level) {
                data.getSkills().registerDefaultSkill(ULTRA_EGO_SKILL, 2);
            }
            data.getSkills().setSkillLevel(ULTRA_EGO_SKILL, level);
            com.dragonminez.common.network.NetworkHandler.sendToTrackingEntityAndSelf(
                    new com.dragonminez.common.network.S2C.ProgressionSyncS2C(player), player);
        }
        player.displayClientMessage(LWLang.text("destroyer.passed"), false);
        send(player, false, Component.empty());
    }

    // ------------------------------------------------------------------ view

    /** Shared gate lines shown above the rows and copied into the current row. */
    private static List<Req> basics(ServerPlayer player, StatsData data) {
        Map<String, Boolean> gates = LWGodKiManager.gates(player, data);
        List<Req> out = new ArrayList<>();
        gates.forEach((key, met) -> out.add(new Req(met, LWLang.text(key))));
        return out;
    }

    private static List<Row> rows(ServerPlayer player, StatsData data, CompoundTag saved,
            List<Req> shared) {
        int stage = lessonStage(player);
        boolean divine = divine(data);
        CompoundTag best = saved.getCompound(BEST);
        List<Row> out = new ArrayList<>();
        for (int s = 0; s <= LWDestroyerRules.FINAL; s++) {
            if (s == LWDestroyerRules.JUDGE && (saved.getBoolean(JUDGED) || stage < 5)) continue;
            if (s == LWDestroyerRules.OBSERVE) {
                boolean candidate = LWDestroyerRules.candidate(stage, divine);
                List<Req> reqs = new ArrayList<>();
                if (!candidate) {
                    reqs.add(new Req(divine, LWLang.text("req.divine")));
                    reqs.add(new Req(stage >= 3, LWLang.text("destroyer.req.ue3")));
                }
                out.add(new Row(100, LWLang.text("destroyer.row.candidate"),
                        candidate ? Row.DONE : Row.LOCKED, 0, reqs));
            }
            // A won FINAL bout stays selectable: its action is the commission,
            // not a rematch - only the appointment closes the ladder.
            boolean done = s < stage || stage == LWDestroyerRules.APPOINTED;
            boolean current = s == stage && s == lessonStage(player)
                    && LWDestroyerRules.missing(s, stage, divine, ego(data),
                            mastery(data, "sign"), mastery(data, "mastered")).isEmpty();
            int status = done ? Row.DONE : (current ? Row.READY : Row.LOCKED);
            List<Req> reqs = new ArrayList<>();
            if (!done) {
                if (s == stage) reqs.addAll(shared);
                LWDestroyerRules.prerequisites(s, stage, divine, ego(data),
                        mastery(data, "sign"), mastery(data, "mastered"))
                        .forEach((key, met) -> reqs.add(new Req(met, LWLang.text(key))));
                if (s == LWDestroyerRules.FINAL) reqs.add(seatReq(player));
                if (s == LWDestroyerRules.JUDGE && judgmentStep(saved) == LWDestroyerRules.JUDGE) {
                    reqs.add(new Req(true, caseText(saved.getInt(MISSION_CASE))));
                }
            }
            out.add(new Row(s, LWLang.text("destroyer.row." + KEYS[s]), status,
                    best.getInt(KEYS[s]), reqs));
        }
        appendJudgmentAnswers(saved, out);
        return out;
    }

    /** The seat line on the FINAL row: the commission needs an open seat. */
    private static Req seatReq(ServerPlayer player) {
        LWDestroyerSeatData seat = LWDestroyerSeatData.get(player.serverLevel());
        boolean open = seat.mayTake(player.getUUID());
        return new Req(open, LWLang.text(open ? "destroyer.seat.free" : "destroyer.seat.held",
                seat.holderName()));
    }

    /**
     * A pending judgment shows Whis' staff cases: the answer rows carry ids
     * 10-12, which the action handler routes into {@link #judgmentAnswer}.
     */
    private static void appendJudgmentAnswers(CompoundTag saved, List<Row> out) {
        if (judgmentStep(saved) != LWDestroyerRules.JUDGE) return;
        int scenario = saved.getInt(MISSION_CASE);
        for (int choice = 0; choice < 3; choice++) {
            out.add(new Row(10 + choice, LWLang.text("destroyer.mission.judge.case."
                    + scenario + ".choice." + choice), Row.READY, 0,
                    List.of(new Req(true, caseText(scenario)))));
        }
    }

    private static void send(ServerPlayer player, boolean open, Component notice) {
        Panel panel = PANELS.get(player.getUUID());
        UUID token = panel == null ? new UUID(0L, 0L) : panel.token();
        List<Req> shared = List.of();
        List<Row> rowList = List.of();
        if (open) {
            StatsData data = data(player);
            shared = basics(player, data);
            rowList = rows(player, data, record(player), shared);
        }
        LWNetwork.sendDestroyerMenu(player, new LWDestroyerMenuPacket(open, token, notice,
                LWLessonManager.isLessonActive(player), shared, rowList));
    }

    // ------------------------------------------------------------------ helpers

    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }

    private static boolean divine(StatsData data) {
        return LWGodKiManager.divine(data);
    }

    private static int ego(StatsData data) {
        return data == null || data.getSkills() == null
                ? 0 : data.getSkills().getSkillLevel(ULTRA_EGO_SKILL);
    }

    private static double mastery(StatsData data, String form) {
        if (data == null || data.getCharacter() == null) return 0.0D;
        double sign = data.getCharacter().getStackFormMasteries() == null ? 0.0D
                : data.getCharacter().getStackFormMasteries().getMastery("ultraego", form);
        double base = data.getCharacter().getFormMasteries() == null ? 0.0D
                : data.getCharacter().getFormMasteries().getMastery("ultraego", form);
        return Math.max(sign, base);
    }

    // ------------------------------------------------------------------ events

    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        PANELS.remove(player.getUUID());
        LAST_ACTION.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PANELS.clear();
        LAST_ACTION.clear();
    }

    // ------------------------------------------------------------------ state

    private record Panel(UUID token, long expires) {}
}
