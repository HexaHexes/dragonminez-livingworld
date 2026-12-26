package com.dmzlivingworld.training;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.client.particle.LWKiTrainingParticles;
import com.dmzlivingworld.compat.CharacterSlotsCompat;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.network.LWGodKiActionPacket;
import com.dmzlivingworld.network.LWGodKiMenuPacket;
import com.dmzlivingworld.network.LWGodKiMenuPacket.Req;
import com.dmzlivingworld.network.LWGodKiMenuPacket.Row;
import com.dmzlivingworld.network.LWLessonBoardPacket;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.world.SparManager;
import com.dragonminez.common.config.ConfigManager;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.racial.impl.GlindDivinity;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.util.TransformationsHelper;
import com.dragonminez.server.util.GravityDeviceManager;
import com.dragonminez.server.util.GravityLogic;
import com.kunyo.dbzmeditation.MeditationIntegrationApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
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
    /** Persistent-data record: mask, best scores, ritual head start and the exam phase. */
    private static final String RECORD = "lw_godki";
    private static final String MASK = "module";
    private static final String BEST = "best";
    private static final String RITUAL = "ritual";
    private static final String PHASE = "exam_phase";
    private static final String WISH = "wish";

    /** The errand dishes Whis asks for, rotating with the wish counter (Sparking parity). */
    private static final Item[] DISHES = {
            Items.PUMPKIN_PIE, Items.RABBIT_STEW, Items.CAKE, Items.MUSHROOM_STEW
    };

    /** Menu panel lifetime and the action rate limit (Sparking's 1200t / 2t parity). */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 2L;
    /** Drill step granularity (5t) and board line cadence (10t). */
    private static final long STEP_INTERVAL_TICKS = 5L;
    private static final long HUD_INTERVAL_TICKS = 10L;
    private static final String DIVINE_SKILL = "divineki";
    private static final String APPLICATION_SKILL = "godkienhancement";

    /** Sub-phases land behind this set: T5c adds the exam and the two chores. */
    private static final Set<Integer> SUPPORTED = Set.of(LWGodKiRules.CONTAIN, LWGodKiRules.MOVE,
            LWGodKiRules.REACT, LWGodKiRules.MEDITATE, LWGodKiRules.HEAVY, LWGodKiRules.EXAM,
            LWGodKiRules.TEA, LWGodKiRules.ERRAND);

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
        CharacterSlotsCompat.sync(player);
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
        CharacterSlotsCompat.sync(player);
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        if (module < LWGodKiActionPacket.PAUSE || (module > LWGodKiRules.ERRAND && (module < 100 || module > 102))) return;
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
        if (module == LWGodKiRules.ERRAND) {
            errand(player, saved);
            return;
        }
        if (module == LWGodKiRules.EXAM) {
            Component refusal = LWLessonManager.start(player, LWLessonManager.Kind.EXAM);
            if (refusal != null) {
                send(player, true, refusal.copy().withStyle(ChatFormatting.RED));
                return;
            }
            send(player, false, Component.empty());
            return;
        }
        if (module >= 100 && module <= 102) {
            instinctStart(player, module - 100, data, saved);
            return;
        }
        String failure = start(player, data, module);
        if (failure != null) {
            send(player, true, LWLang.text("godki.failed." + failure)
                    .copy().withStyle(ChatFormatting.RED));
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
        // Every exercise but the errand runs in base form on the ground (the tick loop
        // re-checks it; the errand only needs the dish in hand, any form).
        if (module != LWGodKiRules.ERRAND && (!baseForm(data) || !player.onGround())) {
            return LWLang.text("godki.base");
        }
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
        boolean busy = SparManager.isPlayerInSpar(player) || LWLessonManager.isLessonActive(player)
                || LWTrialManager.isRunning(player);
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
                RUNS.containsKey(player.getUUID()) || LWLessonManager.isLessonActive(player),
                gateReqs, rowList));
    }

    // ------------------------------------------------------------------ exercises

    /** Starts an exercise; returns the failure key suffix, or null when it started. */
    private static String start(ServerPlayer player, StatsData data, int module) {
        if (!(player.level() instanceof ServerLevel level)) return "spawn";
        if (module == LWGodKiRules.TEA && !takeWater(player)) return "tea_water";
        AmbientFighterEntity proctor = LWLessonManager.spawnTeacher(player, level);
        if (proctor == null) return "spawn";
        boolean placed = module != LWGodKiRules.CONTAIN && module != LWGodKiRules.MEDITATE
                && module != LWGodKiRules.HEAVY;
        List<Vec3> points = placed ? controlPoints(player, proctor) : List.of();
        if (placed && points.size() != LWGodKiRules.CONTROL_DIRECTIONS.length) {
            proctor.discard();
            return "ground";
        }
        Exercise run = new Exercise(player.getUUID(), proctor.getUUID(), module,
                LWGodKiRules.runTotal(module), LWGodKiRules.runBudget(module), points);
        run.originalRelease = data.getResources().getPowerRelease();
        // Register before the marker lands so the join guard recognises this entity (T4 parity).
        RUNS.put(player.getUUID(), run);
        proctor.getPersistentData().putUUID(LWLessonManager.TEACHER_MARKER, player.getUUID());
        LWLessonManager.freeze(proctor, player);
        if (module == LWGodKiRules.MOVE) {
            applyRunGravity(player, run, level, proctor.blockPosition());
        }
        boolean meditation = module == LWGodKiRules.MEDITATE || module == LWGodKiRules.HEAVY;
        player.displayClientMessage(
                LWLang.text(meditation ? "godki.started.meditate" : "godki.started"), false);
        hud(player, run);
        return null;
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
                clearGravity(player.getServer(), run);
                player.displayClientMessage(LWLang.text("godki.away"), true);
            }
            return;
        }
        if (run.away) {
            run.away = false;
            run.cued = -1;
            run.held = 0;
            run.elapsed = 0;
            run.signal = -1;
            if (run.module == LWGodKiRules.MOVE) {
                applyRunGravity(player, run, level, teacher.blockPosition());
            }
            player.displayClientMessage(LWLang.text("godki.resumed"), true);
        }
        if (now % STEP_INTERVAL_TICKS != 0L) return;
        int result = step(player, data, run, teacher);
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

    private static int step(ServerPlayer player, StatsData data, Exercise run, Entity proctor) {
        return switch (run.module) {
            case LWGodKiRules.CONTAIN, LWGodKiRules.MOVE, LWGodKiRules.REACT
                    -> drill(player, data, run, proctor);
            case LWGodKiRules.MEDITATE, LWGodKiRules.HEAVY -> meditate(player, data, run);
            case LWGodKiRules.TEA -> teaStep(player, data, run, proctor);
            default -> -1;
        };
    }

    /** -1 blown budget, 1 all tasks done, 0 continue (Sparking's drillStep tail). */
    private static int evaluate(Exercise run) {
        if (run.errors > run.budget) return -1;
        return run.task >= run.total ? 1 : 0;
    }

    /** The exam's drill phases reuse this engine directly (Sparking's nested Exercise). */
    static int drill(ServerPlayer player, StatsData data, Exercise run, Entity proctor) {
        int before = run.errors;
        int result = drillStep(player, data, run, proctor);
        if (run.errors > before) {
            String why = run.mistake.isEmpty() ? "release" : run.mistake;
            player.displayClientMessage(LWLang.text("godki.mistake." + why, run.errors,
                    run.budget + 1).copy().withStyle(ChatFormatting.RED), true);
            run.mistake = "";
        }
        return result;
    }

    private static int drillStep(ServerPlayer player, StatsData data, Exercise run,
            Entity proctor) {
        run.elapsed += 5;
        return switch (run.module) {
            case LWGodKiRules.CONTAIN -> containStep(player, data, run);
            case LWGodKiRules.MOVE -> moveStep(player, data, run);
            default -> signalStep(player, data, run, proctor);
        };
    }

    /**
     * Contain drill: hold the power release inside the window of each table target for the
     * hold span, inside a shared mistake budget. Cues settle first; leaving the window after
     * the grace span costs one mistake (Sparking's drillStep, 5-tick granularity).
     */
    private static int containStep(ServerPlayer player, StatsData data, Exercise run) {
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
        return evaluate(run);
    }

    /**
     * Move drill: keep each table target while walking to the marked control point - two
     * grounded steps inside the reach complete a leg, dawdling past the span costs a
     * mistake (Sparking's run under load, 5-tick granularity, run gravity applied outside).
     */
    private static int moveStep(ServerPlayer player, StatsData data, Exercise run) {
        double release = data.getResources().getPowerRelease();
        Vec3 target = run.points.get(run.task % LWGodKiRules.CONTROL_DIRECTIONS.length);
        markPoint(player, target);
        int releaseTarget = LWGodKiRules.MOVE_RELEASES[
                run.task % LWGodKiRules.MOVE_RELEASES.length];
        boolean held = LWGodKiRules.controlled(release, releaseTarget, true, true);
        if (run.cued != run.task) {
            run.cued = run.task;
            run.hold.cue(LWGodKiRules.settle(release, releaseTarget));
        }
        if (run.hold.slipped(held, 5, LWGodKiRules.RELEASE_GRACE)) {
            run.errors++;
            run.hold.cue(LWGodKiRules.settle(release, releaseTarget));
        }
        boolean correct = held && player.onGround()
                && player.position().distanceToSqr(target) <= LWGodKiRules.MOVE_REACH_SQ;
        if (correct && ++run.held >= LWGodKiRules.MOVE_HOLD_STEPS) {
            run.task++;
            run.elapsed = 0;
            run.held = 0;
        } else if (!correct) {
            run.held = 0;
        }
        if (run.elapsed > LWGodKiRules.MOVE_SLOW_TICKS) {
            run.errors++;
            run.mistake = "slow";
            run.elapsed = 0;
            run.held = 0;
        }
        return evaluate(run);
    }

    /**
     * React drill: the master cues one of four signals and the window shrinks over the run -
     * run away, hold still, strafe across his line, or raise the release. A late answer is
     * uncounted, breaking the hold-still costs a mistake (Sparking's signal, 5-tick steps).
     */
    private static int signalStep(ServerPlayer player, StatsData data, Exercise run,
            Entity proctor) {
        double release = data.getResources().getPowerRelease();
        if (run.signal < 0) {
            if (run.elapsed < LWGodKiRules.SIGNAL_PAUSE) return 0;
            Random random = new Random(player.getRandom().nextLong());
            int next;
            do {
                next = random.nextInt(4);
            } while (next == run.lastSignal || next == 3 && release > 80.0D);
            run.signal = next;
            run.lastSignal = next;
            run.cuePos = player.position();
            run.cueRelease = (int) release;
            run.elapsed = 0;
            run.window = LWGodKiRules.signalWindow(run.task, run.total);
            cueSignal(player, proctor, next);
            return 0;
        }
        if (run.signal == 1 && run.elapsed <= LWGodKiRules.SIGNAL_RECALIBRATE) {
            run.cuePos = player.position();
            return 0;
        }
        double dx = player.getX() - run.cuePos.x;
        double dz = player.getZ() - run.cuePos.z;
        double towardX = run.cuePos.x - proctor.getX();
        double towardZ = run.cuePos.z - proctor.getZ();
        boolean done = LWGodKiRules.signalDone(run.signal, dx, dz, towardX, towardZ,
                release - run.cueRelease);
        if (LWGodKiRules.signalBroken(run.signal, dx, dz)) {
            run.errors++;
            run.mistake = "signal_moved";
            run.signal = -1;
            run.elapsed = 0;
            return evaluate(run);
        }
        if (done && run.signal != 1) {
            run.task++;
            run.signal = -1;
            run.elapsed = 0;
            return evaluate(run);
        }
        if (run.elapsed >= run.window) {
            if (done) {
                run.task++;
            } else {
                player.displayClientMessage(LWLang.text("godki.uncounted." + run.signal)
                        .copy().withStyle(ChatFormatting.GOLD), true);
            }
            run.signal = -1;
            run.elapsed = 0;
        }
        return evaluate(run);
    }

    /** The cue announces itself at the master: one of four particles plus a pitched bell. */
    private static void cueSignal(ServerPlayer player, Entity proctor, int signal) {
        if (!(player.level() instanceof ServerLevel level)) return;
        var particle = switch (signal) {
            case 0 -> ParticleTypes.END_ROD;
            case 1 -> ParticleTypes.SNOWFLAKE;
            case 2 -> ParticleTypes.SWEEP_ATTACK;
            default -> ParticleTypes.FLAME;
        };
        level.sendParticles(particle, proctor.getX(), proctor.getY() + proctor.getBbHeight() * 0.7D,
                proctor.getZ(), 12, 0.4D, 0.4D, 0.4D, 0.02D);
        float[] pitches = {1.4F, 0.7F, 1.0F, 1.8F};
        level.playSound(null, proctor.getX(), proctor.getY(), proctor.getZ(),
                SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.0F, pitches[signal]);
    }

    /** Rings the active control point so the run has a visible target (LW particle). */
    private static void markPoint(ServerPlayer player, Vec3 at) {
        if (!(player.level() instanceof ServerLevel level)) return;
        double turn = player.tickCount * 0.15D;
        for (int i = 0; i < 3; i++) {
            double angle = turn + Math.PI * 2.0D * i / 3.0D;
            level.sendParticles(player, LWKiTrainingParticles.FOCUS.get(), false,
                    at.x + Math.cos(angle) * 0.6D, at.y + 0.1D, at.z + Math.sin(angle) * 0.6D,
                    0, 0.55D, 0.8D, 1.0D, 1.0D);
        }
    }

    /**
     * Meditation: sit within the wait span, then hold a calm release through surges that
     * push it 20 points off; the heavy lesson stacks gravity stages while seated (Sparking's
     * meditate, 5-tick steps). Standing up or running dry ends the lesson with the progress
     * remembered.
     */
    private static int meditate(ServerPlayer player, StatsData data, Exercise run) {
        boolean heavy = run.module == LWGodKiRules.HEAVY;
        int total = LWGodKiRules.meditationTotal(heavy);
        boolean sitting = MeditationIntegrationApi.isMeditating(player);
        if (!run.seated) {
            if (sitting) {
                run.seated = true;
                run.calm = data.getResources().getPowerRelease();
                run.nextSurge = LWGodKiRules.surgeGap(player.getRandom().nextDouble(), heavy);
            } else if ((run.elapsed += 5) > LWGodKiRules.MEDITATION_SIT_WAIT) {
                return -1;
            }
            return 0;
        }
        if (!sitting) {
            recordMeditation(player, run, total);
            endNotice(player, run, "godki.notice.stood");
            return 0;
        }
        if (heavy && data.getMaxEnergy() > 0.0F && data.getResources().getCurrentEnergy()
                / data.getMaxEnergy() < LWGodKiRules.HEAVY_ENERGY_FLOOR) {
            recordMeditation(player, run, total);
            endNotice(player, run, "godki.notice.spent");
            return 0;
        }
        run.progress = LWGodKiRules.meditated(run.progress, run.surgeAge >= 0);
        if (heavy) {
            applyMeditationGravity(player, run,
                    LWGodKiRules.meditationGravity(LWGodKiRules.gravityStage(run.progress, total)));
        }
        int release = data.getResources().getPowerRelease();
        if (run.surgeAge < 0 && run.progress >= run.nextSurge) {
            surge(player, data, run);
        } else if (run.surgeAge >= 0) {
            run.surgeAge += 5;
            if (Math.abs(release - run.calm) <= LWGodKiRules.RELEASE_TOLERANCE) {
                run.surgeAge = -1;
                run.nextSurge = run.progress
                        + LWGodKiRules.surgeGap(player.getRandom().nextDouble(), heavy);
                player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.2F);
            } else if (run.surgeAge % 60 == 0) {
                player.displayClientMessage(LWLang.text("godki.surge_wait", run.calm)
                        .copy().withStyle(ChatFormatting.GOLD), true);
            }
        }
        run.task = run.progress * 100 / Math.max(1, total);
        return run.progress >= total ? 1 : 0;
    }

    /** A surge kicks the release off the calm value and shows itself (Sparking parity). */
    private static void surge(ServerPlayer player, StatsData data, Exercise run) {
        int max = data.getMaxPowerRelease();
        int surge = run.calm + LWGodKiRules.SURGE_STEP <= max
                ? run.calm + LWGodKiRules.SURGE_STEP
                : Math.max(0, run.calm - LWGodKiRules.SURGE_STEP);
        data.getResources().setPowerRelease(surge);
        NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
        run.surgeAge = 0;
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                player.getY() + 1.0D, player.getZ(), 20, 0.5D, 0.6D, 0.5D, 0.05D);
        player.serverLevel().playSound(null, player.blockPosition(),
                SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.8F);
    }

    /** Best score for an unfinished meditation: progress percent, capped under 100. */
    private static void recordMeditation(ServerPlayer player, Exercise run, int total) {
        rememberBest(record(player), run.module,
                Math.min(99, run.progress * 100 / Math.max(1, total)));
    }

    /**
     * Tea chore: steady the release at 35% beside the kettle (steam marks it), then carry it
     * to the master without sprinting, jumping or rushing. Spills cost no budget - the chore
     * simply restarts (Sparking's tea, 5-tick steps, budget 99).
     */
    private static int teaStep(ServerPlayer player, StatsData data, Exercise run, Entity proctor) {
        Vec3 kettle = run.points.get(0);
        Vec3 moved = run.lastPosition == null ? Vec3.ZERO
                : player.position().subtract(run.lastPosition);
        run.lastPosition = player.position();
        if (run.task == 0) {
            player.serverLevel().sendParticles(player, ParticleTypes.CLOUD, false,
                    kettle.x, kettle.y + 0.5D, kettle.z, 2, 0.1D, 0.1D, 0.1D, 0.01D);
            boolean at = player.position().distanceToSqr(kettle) <= LWGodKiRules.MOVE_REACH_SQ;
            boolean steady = at && LWGodKiRules.controlled(
                    data.getResources().getPowerRelease(), LWGodKiRules.TEA_RELEASE,
                    true, player.onGround());
            if (steady) {
                run.held += 5;
                run.cued = 1;
            } else {
                run.held = 0;
            }
            if (run.cued == 1 && run.hold.slipped(steady, 5, LWGodKiRules.RELEASE_GRACE)) {
                run.errors++;
                run.cued = -1;
            }
            if (run.held >= LWGodKiRules.TEA_STEADY_TICKS) {
                run.task = 1;
                run.held = 0;
                player.displayClientMessage(LWLang.text("godki.tea.serve"), false);
            }
        } else if (player.isSprinting() || !player.onGround()
                || moved.horizontalDistanceSqr() > LWGodKiRules.TEA_SPILL_SQ) {
            run.task = 0;
            run.errors++;
            run.cued = -1;
            player.displayClientMessage(LWLang.text("godki.tea.spilled"), false);
        } else if (player.distanceToSqr(proctor) <= LWGodKiRules.TEA_SERVE_SQ) {
            return 1;
        }
        return evaluate(run);
    }

    /** Whis' tea wants water: a filled bucket becomes empty, a water bottle becomes glass. */
    private static boolean takeWater(ServerPlayer player) {
        ItemStack hand = player.getMainHandItem();
        if (hand.is(Items.WATER_BUCKET)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
            return true;
        }
        if (hand.is(Items.POTION) && PotionUtils.getPotion(hand) == Potions.WATER) {
            hand.shrink(1);
            ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
            if (!player.getInventory().add(bottle)) player.drop(bottle, false);
            return true;
        }
        return false;
    }

    /** The errand is instant: bring the dish Whis wishes for in the main hand. */
    private static void errand(ServerPlayer player, CompoundTag saved) {
        Item dish = DISHES[Math.floorMod(saved.getInt(WISH), DISHES.length)];
        ItemStack hand = player.getMainHandItem();
        if (!hand.is(dish)) {
            send(player, true, LWLang.text("godki.errand.wish",
                    new ItemStack(dish).getHoverName()).copy().withStyle(ChatFormatting.RED));
            return;
        }
        hand.shrink(1);
        saved.putInt(WISH, saved.getInt(WISH) + 1);
        saved.putInt(MASK, LWGodKiRules.completed(saved.getInt(MASK), LWGodKiRules.ERRAND, true));
        rememberBest(saved, LWGodKiRules.ERRAND, 100);
        player.serverLevel().playSound(null, player.blockPosition(),
                SoundEvents.PLAYER_BURP, SoundSource.NEUTRAL, 0.6F, 1.2F);
        send(player, true, LWLang.text("godki.errand.thanks"));
    }

    private static void end(ServerPlayer player, Exercise run, boolean goal, String failKey) {
        if (!RUNS.remove(run.player, run)) return;
        finish(player, run);
        if (goal) {
            CompoundTag saved = record(player);
            int mask = saved.getInt(MASK);
            boolean first = !LWGodKiRules.has(mask, run.module);
            saved.putInt(MASK, LWGodKiRules.completed(mask, run.module, true));
            rememberBest(saved, run.module, LWGodKiRules.score(run.errors, run.budget));
            if (run.module == LWGodKiRules.TEA) {
                player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.6F);
                player.displayClientMessage(LWLang.text("godki.tea.thanks"), false);
            } else {
                player.displayClientMessage(LWLang.text("godki.passed"), false);
            }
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

    /** Meditation ends without completion when the player stands or runs out of energy. */
    private static void endNotice(ServerPlayer player, Exercise run, String key) {
        if (!RUNS.remove(run.player, run)) return;
        finish(player, run);
        player.displayClientMessage(LWLang.text(key), false);
        send(player, false, Component.empty());
    }

    /** Shared teardown: proctor, board, gravity zone and the meditation release restore. */
    private static void finish(ServerPlayer player, Exercise run) {
        MinecraftServer server = player.getServer();
        cleanup(server, run);
        boardClear(player);
        clearGravity(server, run);
        if ((run.module == LWGodKiRules.MEDITATE || run.module == LWGodKiRules.HEAVY)
                && run.originalRelease >= 0) {
            StatsData data = data(player);
            if (data != null && data.getResources().getPowerRelease() != run.originalRelease) {
                data.getResources().setPowerRelease(run.originalRelease);
                NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
            }
        }
    }

    private static void cleanup(MinecraftServer server, Exercise run) {
        Entity proctor = LWLessonManager.findEntity(server, run.teacher);
        if (proctor != null) proctor.discard();
    }

    // ------------------------------------------------------------------ gravity

    private static AABB zone(BlockPos center, double x, double y, double z) {
        return new AABB(center).inflate(x, y, z);
    }

    static void applyRunGravity(ServerPlayer player, Exercise run, ServerLevel level,
            BlockPos center) {
        applyGravity(player, run, level, center, zone(center, 12.0D, 8.0D, 12.0D),
                LWGodKiRules.RUN_GRAVITY);
    }

    private static void applyMeditationGravity(ServerPlayer player, Exercise run, double lesson) {
        if (!(player.level() instanceof ServerLevel level)) return;
        BlockPos center = player.blockPosition();
        if (run.zoneDim != null
                && (run.zoneDim != level.dimension() || !run.zonePos.equals(center))) {
            clearGravity(player.getServer(), run);
        }
        applyGravity(player, run, level, center, zone(center, 8.0D, 4.0D, 8.0D), lesson);
    }

    /**
     * Registers a temporary zone whose value makes DragonMineZ' effective gravity equal
     * {@code lesson}: Sparking takes the heavier of ambient and lesson gravity, and the zone
     * path adds machine gravity on top of ambient, so the zone value is lesson - ambient + 1.
     * Our own zone is cleared first so it never inflates the ambient reading.
     */
    private static void applyGravity(ServerPlayer player, Exercise run, ServerLevel level,
            BlockPos center, AABB box, double lesson) {
        if (lesson <= 1.0D) return;
        Boolean enabled = ConfigManager.getServerConfig().getGravity().isEnabled();
        if (enabled == null || !enabled) return;
        clearGravity(player.getServer(), run);
        double effective = GravityLogic.getGravityMultiplier(player);
        if (lesson <= effective) return;
        double machine = GravityDeviceManager.getGravityFor(player);
        double ambient = effective - Math.max(0.0D, machine - 1.0D);
        double value = lesson - ambient + 1.0D;
        if (value <= 1.0D) return;
        GravityDeviceManager.register(level, center, box, value);
        run.zoneDim = level.dimension();
        run.zonePos = center;
    }

    static void clearGravity(MinecraftServer server, Exercise run) {
        if (run.zoneDim == null || run.zonePos == null) return;
        ServerLevel level = server.getLevel(run.zoneDim);
        if (level != null) GravityDeviceManager.unregister(level, run.zonePos);
        run.zoneDim = null;
        run.zonePos = null;
    }

    // ----------------------------------------------------------- control points

    /**
     * Four dry standing spots in a cross around the master at growing radii - Sparking's
     * control points, so every leg of the run lands on solid, liquid-free ground.
     */
    static List<Vec3> controlPoints(ServerPlayer player, Entity master) {
        List<Vec3> found = new ArrayList<>();
        if (!(player.level() instanceof ServerLevel level)) return found;
        for (int radius : LWGodKiRules.CONTROL_RADII) {
            for (int[] direction : LWGodKiRules.CONTROL_DIRECTIONS) {
                BlockPos raw = master.blockPosition().offset(
                        Integer.signum(direction[0]) * radius, 0,
                        Integer.signum(direction[1]) * radius);
                if (!level.hasChunkAt(raw) || !level.getWorldBorder().isWithinBounds(raw)) {
                    continue;
                }
                BlockPos top = level.getHeightmapPos(
                        Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, raw);
                for (BlockPos feet : List.of(raw, top)) {
                    if (!standingSpot(level, master, feet)) continue;
                    Vec3 target = Vec3.atBottomCenterOf(feet);
                    if (found.stream().noneMatch(other -> other.distanceToSqr(target) < 4.0D)) {
                        found.add(target);
                        break;
                    }
                }
                if (found.size() == LWGodKiRules.CONTROL_DIRECTIONS.length) return found;
            }
        }
        return found;
    }

    /** Dry three-block column with a solid floor and two free blocks above. */
    private static boolean standingSpot(ServerLevel level, Entity master, BlockPos feet) {
        if (Math.abs(feet.getY() - master.getY()) > 6.0D) return false;
        if (!level.getFluidState(feet.below()).isEmpty()) return false;
        if (!level.getFluidState(feet).isEmpty()) return false;
        if (!level.getFluidState(feet.above()).isEmpty()) return false;
        if (level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) {
            return false;
        }
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) return false;
        return level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }

    /** The live board line of one exercise (shared with the exam's drill phases). */
    static String liveLine(Exercise run) {
        return switch (run.module) {
            case LWGodKiRules.CONTAIN -> LWLang.string("godki.live.contain", run.task + 1,
                    run.total, LWGodKiRules.RELEASES[run.task % LWGodKiRules.RELEASES.length],
                    run.errors, run.budget + 1);
            case LWGodKiRules.MOVE -> LWLang.string("godki.live.move", run.task + 1, run.total,
                    LWGodKiRules.MOVE_RELEASES[run.task % LWGodKiRules.MOVE_RELEASES.length],
                    run.errors, run.budget + 1);
            case LWGodKiRules.REACT -> {
                String cue = run.signal < 0 ? LWLang.string("godki.signal.wait")
                        : LWLang.string("godki.signal." + run.signal);
                yield LWLang.string("godki.live.react", run.task + 1, run.total, cue,
                        run.errors, run.budget + 1);
            }
            case LWGodKiRules.TEA -> run.task == 0 ? LWLang.string("godki.tea.kettle")
                    : LWLang.string("godki.tea.serve");
            default -> {
                String state = !run.seated ? LWLang.string("godki.meditate.sit")
                        : run.surgeAge >= 0 ? LWLang.string("godki.meditate.surge")
                        : LWLang.string("godki.meditate.calm");
                yield LWLang.string("godki.live.meditate", run.task, state);
            }
        };
    }

    private static void hud(ServerPlayer player, Exercise run) {
        LWNetwork.sendLessonBoard(player, new LWLessonBoardPacket(true,
                LWLang.string("godki.board.title"), liveLine(run), LWLessonBoardPacket.HOLD_TICKS));
    }

    private static void boardClear(ServerPlayer player) {
        LWNetwork.sendLessonBoard(player, new LWLessonBoardPacket(false, "", "", 0));
    }

    // -------------------------------------------------------------- instinct

    private static final String INSTINCT = "instinct";
    private static final String UI_SKILL = "ultrainstinct";

    static int instinctLesson(ServerPlayer player) {
        StatsData data = data(player);
        int saved = LWInstinctRules.migrate(record(player).getInt(INSTINCT));
        return data == null ? saved
                : LWInstinctRules.held(saved, data.getSkills().getSkillLevel(UI_SKILL));
    }

    static boolean instinctDodged(ServerPlayer player) {
        return instinctLesson(player) > 0;
    }

    private static int uiLevel(StatsData data) {
        return data == null || data.getSkills() == null
                ? 0 : data.getSkills().getSkillLevel(UI_SKILL);
    }

    private static boolean instinctMeditated(ServerPlayer player) {
        return LWGodKiRules.has(record(player).getInt(MASK), LWGodKiRules.MEDITATE);
    }

    private static boolean instinctHeavy(ServerPlayer player) {
        return LWGodKiRules.has(record(player).getInt(MASK), LWGodKiRules.HEAVY);
    }

    private static double instinctSignMastery(StatsData data) {
        if (data == null || data.getCharacter() == null) return 0.0D;
        return Math.max(
                data.getCharacter().getStackFormMasteries().getMastery("ultrainstinct", "sign"),
                data.getCharacter().getFormMasteries().getMastery("ultrainstinct", "sign"));
    }

    /** Starts an instinct lesson (modules 100-102); the gates mirror Beerus'. */
    private static void instinctStart(ServerPlayer player, int step, StatsData data,
            CompoundTag saved) {
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            send(player, true, LWLang.text("godki.disabled").copy().withStyle(ChatFormatting.RED));
            return;
        }
        if (LWLessonManager.isLessonActive(player) || SparManager.isPlayerInSpar(player)) {
            send(player, true, LWLang.text("godki.busy").copy().withStyle(ChatFormatting.RED));
            return;
        }
        boolean divine = divine(data);
        if (!LWInstinctRules.available(step, divine, instinctMeditated(player),
                instinctHeavy(player), uiLevel(data), instinctSignMastery(data))) {
            send(player, true, LWLang.text("need." + LWInstinctRules.missing(step, divine,
                    instinctMeditated(player), instinctHeavy(player), uiLevel(data),
                    instinctSignMastery(data))).copy().withStyle(ChatFormatting.RED));
            return;
        }
        if (step >= 1) {
            String form = step == 1 ? "sign" : "mastered";
            com.dragonminez.common.config.FormConfig.FormData native_ =
                    ConfigManager.getStackForm("ultrainstinct", form);
            var lock = native_ == null ? null
                    : com.dragonminez.common.util.FormRequisites.check(data, native_, false);
            if (lock == null || lock.isLocked()) {
                send(player, true, LWLang.text("destroyer.need.native")
                        .copy().withStyle(ChatFormatting.RED));
                return;
            }
        }
        if (step == 2) {
            var character = data.getCharacter();
            boolean inSign = character != null
                    && "ultrainstinct".equals(character.getActiveStackFormGroup())
                    && "sign".equals(character.getActiveStackForm());
            if (!inSign) {
                send(player, true, LWLang.text("destroyer.need.stance")
                        .copy().withStyle(ChatFormatting.RED));
                return;
            }
        }
        if (!baseForm(data) || !player.onGround()) {
            send(player, true, LWLang.text("godki.base").copy().withStyle(ChatFormatting.RED));
            return;
        }
        LWLessonManager.Kind kind = step == 0 ? LWLessonManager.Kind.DODGE
                : (step == 1 ? LWLessonManager.Kind.UI_SIGN : LWLessonManager.Kind.UI_MASTERED);
        Component refusal = LWLessonManager.start(player, kind);
        if (refusal != null) {
            send(player, true, refusal.copy().withStyle(ChatFormatting.RED));
        }
    }

    /** The instinct outcome: record values, bests and the {@code ultrainstinct} grants. */
    static void instinctResult(ServerPlayer player, int step, boolean success, int score) {
        if (!success) {
            player.displayClientMessage(LWLang.text("destroyer.failed"), false);
            send(player, false, Component.empty());
            return;
        }
        CompoundTag saved = record(player);
        saved.putInt(INSTINCT, Math.max(saved.getInt(INSTINCT), LWInstinctRules.after(step)));
        rememberBest(saved, 100 + step, score);
        StatsData data = data(player);
        int level = LWInstinctRules.grants(step);
        if (level > 0 && data != null && data.getSkills() != null
                && level > data.getSkills().getSkillLevel(UI_SKILL)) {
            if (data.getSkills().getMaxSkillLevel(UI_SKILL) < level) {
                data.getSkills().registerDefaultSkill(UI_SKILL, 2);
            }
            data.getSkills().setSkillLevel(UI_SKILL, level);
            NetworkHandler.sendToTrackingEntityAndSelf(new ProgressionSyncS2C(player), player);
        }
        player.displayClientMessage(LWLang.text("destroyer.passed"), false);
        send(player, false, Component.empty());
    }

    // ------------------------------------------------------------------ exam record

    /** The phase a failed exam resumes from (0 = fresh run, Sparking's keptPhase). */
    static int examPhase(ServerPlayer player) {
        return LWGodKiRules.resumePhase(record(player).getInt(PHASE));
    }

    /**
     * Exam outcome (Sparking's examEnded + lessonResult): a failure keeps the phase for the
     * next attempt, a pass clears it, records the score and - once - teaches {@code divineki}.
     */
    static void examResult(ServerPlayer player, boolean success, int phase, int score) {
        CompoundTag saved = record(player);
        int keep = LWGodKiRules.keptPhase(success, phase);
        if (keep == 0) saved.remove(PHASE); else saved.putInt(PHASE, keep);
        if (!success) {
            player.displayClientMessage(LWLang.text("godki.failed.exam_budget"), false);
            send(player, false, Component.empty());
            return;
        }
        rememberBest(saved, LWGodKiRules.EXAM, score);
        StatsData data = data(player);
        if (data == null) {
            player.displayClientMessage(LWLang.text("godki.failed.ended"), false);
            send(player, false, Component.empty());
            return;
        }
        com.dragonminez.common.stats.character.Status status = data.getStatus();
        boolean fused = status == null || status.isFused()
                || status.getFusionPartnerUUID() != null;
        if (divine(data) || fused) {
            player.displayClientMessage(LWLang.text("godki.passed"), false);
            send(player, false, Component.empty());
            return;
        }
        grant(data, DIVINE_SKILL);
        NetworkHandler.sendToTrackingEntityAndSelf(new ProgressionSyncS2C(player), player);
        NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
        player.displayClientMessage(LWLang.text("godki.earned"), false);
        int reward = LWLessonManager.grantReward(player);
        if (reward > 0) player.displayClientMessage(LWLang.text("lesson.reward", reward), false);
        send(player, false, Component.empty());
    }

    private static void grant(StatsData data, String skill) {
        if (data.getSkills().getMaxSkillLevel(skill) < 1) {
            data.getSkills().registerDefaultSkill(skill, 1);
        }
        data.getSkills().setSkillLevel(skill, 1);
    }

    // ------------------------------------------------------------------ helpers

    /** The player's DMZ stats, or null; the exam's drill phases read it through this too. */
    static StatsData data(ServerPlayer player) {
        StatsData[] holder = {null};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(d -> holder[0] = d);
        return holder[0];
    }

    /** Divine ki: the learned skill or Glind divinity - shared with the destroyer career. */
    static boolean divine(StatsData data) {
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

    /** Any damage interrupts the exercise - a hit breaks the stance (Sparking's event). */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0.0F) {
            return;
        }
        Exercise run = RUNS.get(player.getUUID());
        if (run != null) end(player, run, false, "stopped");
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (Exercise run : List.copyOf(RUNS.values())) {
            clearGravity(event.getServer(), run);
        }
        RUNS.clear();
        PANELS.clear();
        LAST_ACTION.clear();
    }

    // ------------------------------------------------------------------ state

    private record Panel(UUID token, long expires) {}

    /** One running exercise; the exam's drill phases reuse it with a phase module. */
    static final class Exercise {
        final UUID player;
        final UUID teacher;
        final int module;
        final int total;
        final int budget;
        final List<Vec3> points;
        final LWGodKiRules.ReleaseHold hold = new LWGodKiRules.ReleaseHold();
        int task;
        int held;
        int elapsed;
        int errors;
        int cued = -1;
        boolean away;
        int signal = -1;
        int lastSignal = -1;
        int cueRelease;
        int window;
        Vec3 cuePos;
        Vec3 lastPosition;
        String mistake = "";
        int originalRelease = -1;
        int calm;
        int progress;
        int nextSurge;
        int surgeAge = -1;
        boolean seated;
        ResourceKey<Level> zoneDim;
        BlockPos zonePos;

        Exercise(UUID player, UUID teacher, int module, int total, int budget,
                List<Vec3> points) {
            this.player = player;
            this.teacher = teacher;
            this.module = module;
            this.total = total;
            this.budget = budget;
            this.points = points;
        }
    }
}
