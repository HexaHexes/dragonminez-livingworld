package com.dmzlivingworld.training;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.network.LWGodKiActionPacket;
import com.dmzlivingworld.network.LWGodKiMenuPacket;
import com.dmzlivingworld.network.LWGodKiMenuPacket.Req;
import com.dmzlivingworld.network.LWGodKiMenuPacket.Row;
import com.dmzlivingworld.network.LWLessonBoardPacket;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.world.SparManager;
import com.dragonminez.common.racial.impl.GlindDivinity;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.util.TransformationsHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * God ki acquisition program (issue #16 T5), re-implemented on Living World's own surface
 * from Sparking's GodKiTraining/DivineTrainingRules: a per-player record of completion bits
 * and best scores, the ten-gate menu (eight in LW - origin and Guard queue have no subject),
 * and the release drills run against a frozen training master. The exercise engine folds
 * into the existing spar handler ({@link SparManager#onServerTick}) so no new global tick
 * exists (#3), and no world scan is ever performed - entities are resolved by id like T4.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWGodKiManager {
    /** Persistent-data record: mask, best scores and the one-time ritual head start. */
    private static final String RECORD = "lw_godki";
    private static final String MASK = "module";
    private static final String BEST = "best";
    private static final String RITUAL = "ritual";

    /** Menu panel lifetime and the action rate limit (Sparking's 1200t / 2t parity). */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 2L;
    /** Drill step granularity (5t) and board line cadence (10t). */
    private static final long STEP_INTERVAL_TICKS = 5L;
    private static final long HUD_INTERVAL_TICKS = 10L;
    private static final String DIVINE_SKILL = "divineki";
    private static final String APPLICATION_SKILL = "godkienhancement";

    /** Sub-phases land behind this set: T5a runs the contain drill only. */
    private static final Set<Integer> SUPPORTED = Set.of(LWGodKiRules.CONTAIN);

    private static final Map<UUID, Panel> PANELS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final Map<UUID, Exercise> RUNS = new HashMap<>();

    private LWGodKiManager() {}

    public static boolean isActive(ServerPlayer player) {
        return player != null && RUNS.containsKey(player.getUUID());
    }

    /** Join guard support: a marked proctor may only rejoin while its run owns it. */
    public static boolean ownsProctor(UUID owner, UUID entity) {
        Exercise run = owner == null ? null : RUNS.get(owner);
        return run != null && entity != null && entity.equals(run.teacher);
    }

    // ------------------------------------------------------------------ menu

    /** Opens the training menu ({@code /livingworld lesson menu}). */
    public static void openMenu(ServerPlayer player) {
        if (player == null) return;
        long now = player.serverLevel().getGameTime();
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            send(player, false, LWLang.text("godki.disabled"));
            return;
        }
        StatsData data = data(player);
        CompoundTag saved = record(player);
        noteRitual(player, data, saved);
        PANELS.put(player.getUUID(), new Panel(UUID.randomUUID(), now + PANEL_TICKS));
        Component notice = LWGodKiRules.ready(gates(player, data))
                ? Component.empty() : LWLang.text("godki.unavailable");
        send(player, true, notice);
    }

    /** Menu action: start a module, refresh the rows or pause the running exercise. */
    public static void action(ServerPlayer player, UUID token, int module) {
        if (player == null) return;
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        if (module < LWGodKiActionPacket.PAUSE || module > LWGodKiRules.ERRAND) return;
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        PANELS.put(player.getUUID(), new Panel(panel.token(), now + PANEL_TICKS));
        if (module == LWGodKiActionPacket.REFRESH) {
            send(player, true, Component.empty());
            return;
        }
        if (module == LWGodKiActionPacket.PAUSE) {
            if (RUNS.containsKey(player.getUUID())) {
                stop(player);
                send(player, true, LWLang.text("godki.paused"));
            } else {
                send(player, true, Component.empty());
            }
            return;
        }
        StatsData data = data(player);
        CompoundTag saved = record(player);
        noteRitual(player, data, saved);
        Component why = refuse(player, module, data, saved);
        if (why != null) {
            send(player, true, why.copy().withStyle(ChatFormatting.RED));
            return;
        }
        if (!start(player, data, module)) {
            send(player, true, LWLang.text("godki.failed.spawn").copy().withStyle(ChatFormatting.RED));
            return;
        }
        send(player, false, Component.empty());
    }

    /** Why a start may not happen, or null when it may (Sparking's refusal order). */
    private static Component refuse(ServerPlayer player, int module, StatsData data,
            CompoundTag saved) {
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            return LWLang.text("godki.disabled");
        }
        if (RUNS.containsKey(player.getUUID())) return LWLang.text("godki.busy");
        if (SparManager.isPlayerInSpar(player) || LWLessonManager.isLessonActive(player)) {
            return LWLang.text("godki.exclusive");
        }
        if (!LWGodKiRules.ready(gates(player, data))) return LWLang.text("godki.unavailable");
        int mask = saved.getInt(MASK);
        boolean divine = divine(data);
        boolean application = application(data);
        if (!LWGodKiRules.mayStart(module, mask, divine, application, false)) {
            return LWLang.text(LWGodKiRules.missing(module, mask, divine, application, false));
        }
        if (!SUPPORTED.contains(module)) return LWLang.text("godki.not_ready");
        // Drills run in base form on the ground; T5b moves this check under its own modules.
        if (!baseForm(data) || !player.onGround()) return LWLang.text("godki.base");
        return null;
    }

    // ------------------------------------------------------------------ record

    static CompoundTag record(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(RECORD, 10)) root.put(RECORD, new CompoundTag());
        return root.getCompound(RECORD);
    }

    private static void noteRitual(ServerPlayer player, StatsData data, CompoundTag saved) {
        if (data == null || data.getStatus() == null || data.getStatus().isFused()) return;
        com.dragonminez.common.stats.character.Character character = data.getCharacter();
        if (character == null || !character.hasActiveForm()) return;
        if (character.getRaceName() == null || character.getActiveFormGroup() == null) return;
        if (!TransformationsHelper.isGodRitualGroup(
                character.getRaceName(), character.getActiveFormGroup())) return;
        if (saved.getBoolean(RITUAL)) return;
        saved.putBoolean(RITUAL, true);
        saved.putInt(MASK, LWGodKiRules.ritualHeadStart(saved.getInt(MASK)));
        player.displayClientMessage(LWLang.text("godki.ritual"), false);
    }

    private static void rememberBest(CompoundTag saved, int module, int value) {
        String key = LWGodKiRules.key(module);
        if (key.isEmpty()) return;
        CompoundTag best = saved.getCompound(BEST);
        if (value > best.getInt(key)) {
            best.putInt(key, value);
            saved.put(BEST, best);
        }
    }

    // ------------------------------------------------------------------ view

    /** The eight LW gates in Sparking order (origin and Guard queue dropped, see rules). */
    static Map<String, Boolean> gates(ServerPlayer player, StatsData data) {
        if (data == null) {
            return LWGodKiRules.gates(false, false, false, false, false, false, false, false);
        }
        com.dragonminez.common.stats.character.Status status = data.getStatus();
        boolean busy = SparManager.isPlayerInSpar(player) || LWLessonManager.isLessonActive(player);
        boolean[] met = {
                status != null && status.isHasCreatedCharacter(),
                data.getSkills() != null && data.getSkills().getSkillLevel("kicontrol") >= 1,
                data.getMaxPowerRelease() >= 100,
                player.isAlive() && !player.isCreative() && !player.isSpectator(),
                status != null && !status.isFused() && status.getFusionPartnerUUID() == null,
                status != null && !status.isKnockedDown(),
                !busy,
                LivingWorldConfig.lwTrainingEnabled() && LivingWorldConfig.lwTrainingGodKiEnabled()
        };
        return LWGodKiRules.gates(met);
    }

    /** Shared requirement lines shown above the rows and copied into every row. */
    private static List<Req> basics(ServerPlayer player, StatsData data) {
        Map<String, Boolean> free = new LinkedHashMap<>(gates(player, data));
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

    private static List<Row> rows(ServerPlayer player, StatsData data, CompoundTag saved,
            List<Req> basics) {
        int mask = saved.getInt(MASK);
        boolean divine = divine(data);
        boolean application = application(data);
        boolean dodged = false;
        CompoundTag best = saved.getCompound(BEST);
        List<Row> out = new ArrayList<>();
        for (int module : LWGodKiRules.ORDER) {
            boolean chore = module == LWGodKiRules.TEA || module == LWGodKiRules.ERRAND;
            boolean done = module == LWGodKiRules.EXAM ? divine
                    : module == LWGodKiRules.APPLICATION ? application
                    : module == LWGodKiRules.FORM ? false
                    : LWGodKiRules.has(mask, module);
            boolean open = LWGodKiRules.mayStart(module, mask, divine, application, dodged);
            int status = chore ? (done ? Row.DONE : Row.OPTIONAL)
                    : (done ? Row.DONE : (open ? Row.READY : Row.LOCKED));
            out.add(new Row(module, LWLang.text("godki.row." + LWGodKiRules.key(module)), status,
                    best.getInt(LWGodKiRules.key(module)),
                    reqs(player, data, module, basics,
                            LWGodKiRules.prerequisites(module, mask, divine, application, dodged))));
        }
        return markCurrent(out);
    }

    private static List<Req> reqs(ServerPlayer player, StatsData data, int module,
            List<Req> basics, Map<String, Boolean> rules) {
        List<Req> out = new ArrayList<>(basics);
        rules.forEach((key, met) -> out.add(new Req(met, LWLang.text(key))));
        if (module != LWGodKiRules.FORM && module != LWGodKiRules.APPLICATION
                && module != LWGodKiRules.ERRAND) {
            out.add(new Req(baseForm(data) && player.onGround(), LWLang.text("req.base")));
        }
        return out;
    }

    /** The first ready row is the current one (Sparking's markCurrent). */
    private static List<Row> markCurrent(List<Row> rows) {
        List<Row> out = new ArrayList<>(rows);
        for (int i = 0; i < out.size(); i++) {
            Row row = out.get(i);
            if (row.status() != Row.READY) continue;
            out.set(i, new Row(row.module(), row.name(), Row.CURRENT, row.best(), row.reqs()));
            break;
        }
        return out;
    }

    private static void send(ServerPlayer player, boolean open, Component notice) {
        Panel panel = PANELS.get(player.getUUID());
        UUID token = panel == null ? new UUID(0L, 0L) : panel.token();
        List<Req> gateReqs = List.of();
        List<Row> rowList = List.of();
        if (open) {
            StatsData data = data(player);
            gateReqs = basics(player, data);
            rowList = rows(player, data, record(player), gateReqs);
        }
        LWNetwork.sendGodKiMenu(player, new LWGodKiMenuPacket(open, token, notice,
                RUNS.containsKey(player.getUUID()), gateReqs, rowList));
    }

    // ------------------------------------------------------------------ exercises

    private static boolean start(ServerPlayer player, StatsData data, int module) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        AmbientFighterEntity proctor = LWLessonManager.spawnTeacher(player, level);
        if (proctor == null) return false;
        Exercise run = new Exercise(player.getUUID(), proctor.getUUID(), module,
                LWGodKiRules.total(module), LWGodKiRules.budget(module));
        // Register before the marker lands so the join guard recognises this entity (T4 parity).
        RUNS.put(player.getUUID(), run);
        proctor.getPersistentData().putUUID(LWLessonManager.TEACHER_MARKER, player.getUUID());
        LWLessonManager.freeze(proctor, player);
        player.displayClientMessage(LWLang.text("godki.started"), false);
        hud(player, run);
        return true;
    }

    /** Cancels the caller's active exercise without reward (menu pause and {@code lesson stop}). */
    public static void stop(ServerPlayer player) {
        Exercise run = player == null ? null : RUNS.get(player.getUUID());
        if (run != null) end(player, run, false, "stopped");
    }

    /** Folded into the existing spar handler - no new global tick (#3). */
    public static void tick(MinecraftServer server) {
        if (RUNS.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Exercise run : List.copyOf(RUNS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(run.player);
            if (player == null) {
                cleanup(server, run);
                RUNS.remove(run.player, run);
                continue;
            }
            tickRun(server, player, run, now);
        }
    }

    private static void tickRun(MinecraftServer server, ServerPlayer player, Exercise run,
            long now) {
        if (!(player.level() instanceof ServerLevel level)) return;
        Entity proctor = LWLessonManager.findEntity(server, run.teacher);
        if (!(proctor instanceof AmbientFighterEntity teacher) || !teacher.isAlive()
                || !level.dimension().equals(teacher.level().dimension())) {
            end(player, run, false, "ended");
            return;
        }
        StatsData data = data(player);
        if (data == null || !LWGodKiRules.ready(gates(player, data)) || !baseForm(data)) {
            end(player, run, false, "gate");
            return;
        }
        if (LWGodKiRules.away(true, player.distanceToSqr(teacher))) {
            if (!run.away) {
                run.away = true;
                player.displayClientMessage(LWLang.text("godki.away"), true);
            }
            return;
        }
        if (run.away) {
            run.away = false;
            run.cued = -1;
            run.held = 0;
            run.elapsed = 0;
            player.displayClientMessage(LWLang.text("godki.resumed"), true);
        }
        if (now % STEP_INTERVAL_TICKS != 0L) return;
        int result = step(player, data, run);
        if (result < 0) {
            end(player, run, false, "retry");
            return;
        }
        if (result > 0) {
            end(player, run, true, null);
            return;
        }
        if (now % HUD_INTERVAL_TICKS == 0L) hud(player, run);
    }

    private static int step(ServerPlayer player, StatsData data, Exercise run) {
        return switch (run.module) {
            case LWGodKiRules.CONTAIN -> drill(player, data, run);
            default -> -1;
        };
    }

    private static int drill(ServerPlayer player, StatsData data, Exercise run) {
        int before = run.errors;
        int result = drillStep(player, data, run);
        if (run.errors > before) {
            player.displayClientMessage(LWLang.text("godki.mistake.release", run.errors,
                    run.budget + 1).copy().withStyle(ChatFormatting.RED), true);
        }
        return result;
    }

    /**
     * Contain drill: hold the power release inside the window of each table target for the
     * hold span, inside a shared mistake budget. Cues settle first; leaving the window after
     * the grace span costs one mistake (Sparking's drillStep, 5-tick granularity).
     */
    private static int drillStep(ServerPlayer player, StatsData data, Exercise run) {
        run.elapsed += 5;
        double release = data.getResources().getPowerRelease();
        int target = LWGodKiRules.RELEASES[run.task % LWGodKiRules.RELEASES.length];
        boolean correct = LWGodKiRules.controlled(release, target, true, player.onGround());
        if (run.cued != run.task) {
            run.cued = run.task;
            run.hold.cue(LWGodKiRules.settle(release, target));
        }
        run.held = correct ? run.held + 5 : 0;
        if (run.hold.slipped(correct, 5, LWGodKiRules.RELEASE_GRACE)) {
            run.errors++;
            run.hold.cue(LWGodKiRules.settle(release, target));
        }
        if (run.held >= LWGodKiRules.RELEASE_HOLD) {
            run.task++;
            run.held = 0;
            run.elapsed = 0;
        }
        if (run.errors > run.budget) return -1;
        return run.task >= run.total ? 1 : 0;
    }

    private static void end(ServerPlayer player, Exercise run, boolean goal, String failKey) {
        if (!RUNS.remove(run.player, run)) return;
        cleanup(player.getServer(), run);
        boardClear(player);
        if (goal) {
            CompoundTag saved = record(player);
            int mask = saved.getInt(MASK);
            boolean first = !LWGodKiRules.has(mask, run.module);
            saved.putInt(MASK, LWGodKiRules.completed(mask, run.module, true));
            rememberBest(saved, run.module, LWGodKiRules.score(run.errors, run.budget));
            player.displayClientMessage(LWLang.text("godki.passed"), false);
            if (first) {
                int reward = LWLessonManager.grantReward(player);
                if (reward > 0) {
                    player.displayClientMessage(LWLang.text("lesson.reward", reward), false);
                }
            }
        } else {
            player.displayClientMessage(
                    LWLang.text("godki.failed." + (failKey == null ? "ended" : failKey)), false);
        }
        send(player, false, Component.empty());
    }

    private static void cleanup(MinecraftServer server, Exercise run) {
        Entity proctor = LWLessonManager.findEntity(server, run.teacher);
        if (proctor != null) proctor.discard();
    }

    private static void hud(ServerPlayer player, Exercise run) {
        String line = LWLang.string("godki.live.contain", run.task + 1, run.total,
                LWGodKiRules.RELEASES[run.task % LWGodKiRules.RELEASES.length],
                run.errors, run.budget + 1);
        LWNetwork.sendLessonBoard(player, new LWLessonBoardPacket(true,
                LWLang.string("godki.board.title"), line, LWLessonBoardPacket.HOLD_TICKS));
    }

    private static void boardClear(ServerPlayer player) {
        LWNetwork.sendLessonBoard(player, new LWLessonBoardPacket(false, "", "", 0));
    }

    // ------------------------------------------------------------------ helpers

    private static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }

    private static boolean divine(StatsData data) {
        return data != null && data.getSkills() != null
                && (data.getSkills().getSkillLevel(DIVINE_SKILL) > 0
                        || GlindDivinity.hasDivineKi(data));
    }

    private static boolean application(StatsData data) {
        return data != null && data.getSkills() != null
                && data.getSkills().getSkillLevel(APPLICATION_SKILL) > 0;
    }

    private static boolean baseForm(StatsData data) {
        return data != null && data.getCharacter() != null
                && !data.getCharacter().hasActiveForm()
                && !data.getCharacter().hasActiveStackForm();
    }

    // ------------------------------------------------------------------ events

    /**
     * Folded into {@link LWLessonManager#onLogout} through the spar handler: the run ends
     * while the player connection is still open, so the board clears and the proctor dies.
     */
    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        Exercise run = RUNS.get(player.getUUID());
        if (run != null) end(player, run, false, "ended");
        PANELS.remove(player.getUUID());
        LAST_ACTION.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        RUNS.clear();
        PANELS.clear();
        LAST_ACTION.clear();
    }

    // ------------------------------------------------------------------ state

    private record Panel(UUID token, long expires) {}

    private static final class Exercise {
        final UUID player;
        final UUID teacher;
        final int module;
        final int total;
        final int budget;
        final LWGodKiRules.ReleaseHold hold = new LWGodKiRules.ReleaseHold();
        int task;
        int held;
        int elapsed;
        int errors;
        int cued = -1;
        boolean away;

        Exercise(UUID player, UUID teacher, int module, int total, int budget) {
            this.player = player;
            this.teacher = teacher;
            this.module = module;
            this.total = total;
            this.budget = budget;
        }
    }
}
