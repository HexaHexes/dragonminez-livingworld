package com.dmzlivingworld.training;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.compat.CharacterSlotsCompat;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import com.dmzlivingworld.entity.FighterAlignment;
import com.dmzlivingworld.entity.FighterPersonality;
import com.dmzlivingworld.entity.FighterRank;
import com.dmzlivingworld.network.LWLessonBoardPacket;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.world.AmbientFighterSpawner;
import com.dmzlivingworld.world.FighterAmbientActivityManager;
import com.dmzlivingworld.world.FighterCombatDirector;
import com.dmzlivingworld.world.SparManager;
import com.dragonminez.common.config.TpSource;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

/**
 * Whis/Beerus lesson engine (issue #16 T4), re-implemented on Living World's own surface from
 * Sparking's lesson mechanics: a summoned training master freezes as a proctor, red strike
 * targets and blue decoys are placed on standable ground around the player, and the run passes
 * when the hit goal is met inside the mistake budget. The run state machine ticks from the
 * existing spar handler ({@link SparManager#onServerTick}) so no new global tick exists (#3),
 * and target hits arrive through a single minimal DMZ mixin because
 * {@code PunchMachineEntity.hurt} returns before any Forge damage hook.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWLessonManager {
    /** Persistent-data markers that make orphaned lesson entities self-identifying. */
    public static final String TARGET_MARKER = "lw_lesson_target";
    public static final String TEACHER_MARKER = "lw_lesson_teacher";

    static final int ROLE_RED = 0;
    static final int ROLE_BLUE = 1;
    /** UE target drill: pillars guard each machine and may never be struck. */
    static final int ROLE_PILLAR = 2;
    private static final ResourceLocation MACHINE =
            ResourceLocation.fromNamespaceAndPath("dragonminez", "punch_machine");
    private static final Vector3f DUST_RED = new Vector3f(1.0F, 0.15F, 0.1F);
    private static final Vector3f DUST_BLUE = new Vector3f(0.2F, 0.45F, 1.0F);
    private static final Vector3f DUST_PILLAR = new Vector3f(0.3F, 1.0F, 0.9F);

    private static final Map<UUID, Run> RUNS = new HashMap<>();
    private static final Map<UUID, Long> READY_AT = new HashMap<>();

    private LWLessonManager() {}

    /** Lesson kinds. TARGETS is the T4 core; EXAM joins in T5c, the UE fights and instinct in T6. */
    public enum Kind {
        TARGETS(7), EXAM(3), UE_TARGETS(0), UE_SIGN(1), UE_MASTERY(2),
        DODGE(-1), UI_SIGN(-1), UI_MASTERED(-1), FINAL(6);

        /** The destroyer-career stage this kind drives (-1 for god ki/instinct kinds). */
        private final int careerStep;

        Kind(int careerStep) {
            this.careerStep = careerStep;
        }

        /** The stage handed to {@code LWDestroyerManager.lessonResult}; -1 for non-career kinds. */
        public int careerStep() {
            return careerStep;
        }

        /** The UE ego-meter lessons: the proctor fights and the meter is the mechanic. */
        public boolean egoFight() {
            return this == UE_SIGN || this == UE_MASTERY;
        }

        /** The instinct lessons: telegraphed combos the player must survive. */
        public boolean instinct() {
            return this == DODGE || this == UI_SIGN || this == UI_MASTERED;
        }
    }

    public static boolean isLessonActive(ServerPlayer player) {
        return player != null && RUNS.containsKey(player.getUUID());
    }

    /** Spar requests must refuse a frozen lesson proctor (mutual exclusion, #16 design). */
    public static boolean isLessonTeacher(Entity entity) {
        return entity != null && entity.getPersistentData().hasUUID(TEACHER_MARKER);
    }

    /**
     * Starts a lesson run. Returns null on success, or a refusal component the caller shows.
     */
    public static Component start(ServerPlayer player, Kind kind) {
        CharacterSlotsCompat.sync(player);
        if (!LivingWorldConfig.lwTrainingEnabled() || !LivingWorldConfig.lwTrainingLessonsEnabled()) {
            return LWLang.text("lesson.disabled");
        }
        boolean exam = kind == Kind.EXAM;
        boolean ue = kind == Kind.UE_TARGETS;
        if (exam && !LivingWorldConfig.lwTrainingGodKiEnabled()) {
            return LWLang.text("godki.disabled");
        }
        if (RUNS.containsKey(player.getUUID())) return LWLang.text("lesson.busy");
        if (LWGodKiManager.isActive(player)) return LWLang.text("lesson.busy");
        if (SparManager.isPlayerInSpar(player)) return LWLang.text("lesson.spar");
        if (!(player.level() instanceof ServerLevel level)) return LWLang.text("lesson.failed.spawn");
        MinecraftServer server = player.getServer();
        long now = server.overworld().getGameTime();
        int needed = LWLessonRules.NEEDED;
        int budget = LWLessonRules.BUDGET;
        List<Vec3> marks = List.of();
        if (exam) {
            needed = LWGodKiRules.EXAM_TOTALS.length;
            budget = 3;
        } else if (ue) {
            needed = LWDestroyerRules.TARGET_HITS;
            budget = LWDestroyerRules.TARGET_BUDGET;
        } else if (kind == Kind.FINAL) {
            needed = 1;
            budget = Integer.MAX_VALUE;
        } else {
            Long readyAt = READY_AT.get(player.getUUID());
            if (readyAt != null && !LWLessonRules.cooldownReady(now, readyAt)) {
                return LWLang.text("lesson.cooldown", (readyAt - now + 19L) / 20L);
            }
        }
        AmbientFighterEntity teacher = spawnTeacher(player, level);
        if (teacher == null) return LWLang.text("lesson.failed.spawn");
        if (exam) {
            marks = LWGodKiManager.controlPoints(player, teacher);
            if (marks.size() != LWGodKiRules.CONTROL_DIRECTIONS.length) {
                teacher.discard();
                return LWLang.text("godki.failed.ground");
            }
        }
        Run run = new Run(kind, player.getUUID(), teacher.getUUID(),
                now + LWLessonRules.BEGIN_DELAY_TICKS, now, needed, budget);
        run.marks = marks;
        run.phase = exam ? LWGodKiManager.examPhase(player) : 0;
        RUNS.put(player.getUUID(), run);
        if (run.kind == Kind.FINAL) prepareFinalProctor(teacher);
        // The marker lands after the run exists so the join guard recognises this entity.
        teacher.getPersistentData().putUUID(TEACHER_MARKER, player.getUUID());
        freeze(teacher, player);
        if (exam && run.phase > 0) {
            player.displayClientMessage(LWLang.text("godki.exam.resume", run.phase + 1)
                    .copy().withStyle(ChatFormatting.YELLOW), false);
        }
        player.displayClientMessage(
                LWLang.text("lesson.started", LivingWorldConfig.lwTrainingLessonTeacherName()), false);
        board(player, LWLang.string("lesson.board.title"), LWLang.string("lesson.countdown"));
        return null;
    }

    /** Cancels the caller's active lesson without reward or cooldown. */
    public static void stop(ServerPlayer player) {
        CharacterSlotsCompat.sync(player);
        Run run = player == null ? null : RUNS.get(player.getUUID());
        if (run == null) {
            if (player != null) player.displayClientMessage(LWLang.text("lesson.none"), true);
            return;
        }
        end(player, run, false, "stopped");
    }

    /** Folded into the existing spar handler - no new global tick (#3). */
    public static void tick(MinecraftServer server) {
        if (RUNS.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Run run : List.copyOf(RUNS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(run.player);
            if (player == null) {
                // Normally unreachable: the logout handler ends runs first. Safety net so a
                // stale run can never keep orphaned entities referenced after a crash path.
                cleanup(server, run);
                RUNS.remove(run.player, run);
                continue;
            }
            tickRun(server, player, run, now);
        }
    }

    private static void tickRun(MinecraftServer server, ServerPlayer player, Run run, long now) {
        if (!(player.level() instanceof ServerLevel level)) return;
        Entity teacherEntity = findEntity(server, run.teacher);
        if (!(teacherEntity instanceof AmbientFighterEntity teacher) || !teacher.isAlive()) {
            end(player, run, false, "ended");
            return;
        }
        if (!level.dimension().equals(teacher.level().dimension())
                || player.distanceToSqr(teacher) > LWLessonRules.MAX_DISTANCE_SQ) {
            end(player, run, false, "left");
            return;
        }
        if (now - run.startedAt > LWLessonRules.MAX_LESSON_TICKS) {
            end(player, run, false, "timeout");
            return;
        }
        if (!player.isAlive()) {
            end(player, run, false, "ended");
            return;
        }
        // Proctor state every tick: for the target drills the proctor freezes
        // (goals off, directors cancelled, facing the player); for the UE fights
        // it unfreezes and fights - the meter is fed by its hits.
        if (run.kind.egoFight() || run.kind == Kind.FINAL) {
            if (now < run.begins) return;
        } else {
            freeze(teacher, player);
            if (now < run.begins) return;
        }

        switch (run.kind) {
            case TARGETS -> tickTargets(player, run, level, now);
            case EXAM -> tickExam(player, run, level, now, teacher);
            case UE_TARGETS -> tickTargets(player, run, level, now);
            case UE_SIGN, UE_MASTERY -> tickEgo(player, run, level, now, teacher);
            case DODGE, UI_SIGN, UI_MASTERED -> tickPatterns(player, run, level, now, teacher);
            case FINAL -> tickFinal(player, run, level, now, teacher);
            default -> end(player, run, false, "ended");
        }
    }

    /** Scales the FINAL proctor to Beerus at the configured factor and heals it. */
    private static void prepareFinalProctor(AmbientFighterEntity teacher) {
        double[] stats = LWDestroyerRules.beerus(LWDestroyerRules.BEERUS_FACTOR);
        var health = teacher.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(stats[0]);
        var damage = teacher.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.setBaseValue(stats[1]);
        teacher.setHealth((float) stats[0]);
    }

    /**
     * The instinct lessons: telegraphed strike combos the player must survive.
     * Each strike is a telegraphed {@code Attack} - the player must move out of
     * its shape before it lands. A combo counts when the player took no hit
     * (dodge/sign) or countered during the window (mastered).
     */
    private static void tickPatterns(ServerPlayer player, Run run, ServerLevel level, long now,
            AmbientFighterEntity teacher) {
        if (run.plan == null) {
            int step = run.kind == Kind.DODGE ? 0 : (run.kind == Kind.UI_SIGN ? 1 : 2);
            run.plan = LWInstinctRules.plan(step, LWGodKiRules.WINDUP_FIRST, LWGodKiRules.WINDUP_LAST);
        }
        if (run.attack != null) {
            strike(player, run, teacher, now, 0.06F);
            return;
        }
        if (run.windowUntil >= 0L) {
            if (now <= run.windowUntil) return;
            run.windowUntil = -1L;
            if (run.plan.counted(false, run.windowUsed)) {
                run.combo++;
            } else {
                player.displayClientMessage(
                        LWLang.text("destroyer.uncounted.counter").copy().withStyle(ChatFormatting.GOLD), true);
            }
        }
        if (now < run.nextAt) return;
        if (run.queue.isEmpty()) {
            if (run.combo >= run.plan.combos()) {
                run.section++;
                run.combo = 0;
                run.counters = 0;
                if (run.section >= run.plan.sections()) {
                    run.passed = true;
                    end(player, run, true, null);
                    return;
                }
                run.nextAt = now + 40L;
                hud(player, run);
                return;
            }
            run.comboHit = false;
            int length = run.plan.minLength()
                    + run.random.nextInt(run.plan.maxLength() - run.plan.minLength() + 1);
            for (int i = 0; i < length; i++) {
                int next;
                while ((next = run.random.nextInt(3)) == run.lastPattern) { }
                run.lastPattern = next;
                run.queue.add(next);
            }
        }
        windup(player, run, teacher, run.queue.poll(), now, run.plan.windup(run.section));
    }

    /** Telegraphs one strike: sound, attack message, the shape fixed at wind-up. */
    private static void windup(ServerPlayer player, Run run, Entity teacher, int kind, long now,
            int ticks) {
        run.attack = new LWInstinctRules.Attack(kind,
                new LWInstinctRules.P(teacher.getX(), teacher.getY(), teacher.getZ()),
                new LWInstinctRules.P(player.getX(), player.getY(), player.getZ()),
                run.random.nextInt(6));
        run.strikeAt = now + ticks;
        level(player).playSound(null, teacher.getX(), teacher.getY(), teacher.getZ(),
                SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 1.2F,
                kind == 0 ? 1.6F : (kind == 1 ? 0.6F : 1.0F));
        player.displayClientMessage(LWLang.text("destroyer.attack." + kind)
                .copy().withStyle(ChatFormatting.YELLOW), true);
    }

    /** Resolves the telegraphed strike: telegraph particles, then the hit check. */
    private static void strike(ServerPlayer player, Run run, Mob teacher, long now, float share) {
        ServerLevel level = player.serverLevel();
        if ((now - run.strikeAt) % 3L == 0L) telegraphAttack(level, run.attack);
        if (now < run.strikeAt) return;
        LWInstinctRules.Attack a = run.attack;
        run.attack = null;
        boolean auto = run.plan.counters();
        boolean hit = !auto && a.hits(body(player));
        if (auto) {
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 1.0F, 1.2F);
        }
        if (hit) {
            run.comboHit = true;
            run.errors++;
            player.displayClientMessage(
                    LWLang.text("destroyer.mistake.hit").copy().withStyle(ChatFormatting.RED), true);
            level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 1.0D,
                    player.getZ(), 20, 0.4D, 0.5D, 0.4D, 0.2D);
            level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_HURT,
                    SoundSource.HOSTILE, 1.0F, 0.9F);
            player.hurt(player.damageSources().mobAttack(teacher),
                    Math.max(1.0F, player.getMaxHealth() * share));
        } else {
            run.done++;
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, a.spot().x(), a.spot().y(), a.spot().z(),
                    3, 0.5D, 0.2D, 0.5D, 0.0D);
            level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_SNARE.value(),
                    SoundSource.HOSTILE, 0.7F, 1.3F);
        }
        if (!run.queue.isEmpty()) {
            run.nextAt = now + 6L;
            return;
        }
        if (run.plan.counters()) {
            run.windowFrom = now + 2L;
            run.windowUntil = now + LWInstinctRules.COUNTER_WINDOW;
            run.windowUsed = false;
            run.nextAt = run.windowUntil + 10L;
            level.playSound(null, teacher.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.NEUTRAL, 1.2F, 2.0F);
            player.displayClientMessage(
                    LWLang.text("destroyer.counter.now").copy().withStyle(ChatFormatting.GOLD), true);
        } else {
            if (run.plan.counted(run.comboHit, false)) {
                run.combo++;
            } else {
                player.displayClientMessage(LWLang.text("destroyer.uncounted.hit")
                        .copy().withStyle(ChatFormatting.GOLD), true);
            }
            run.nextAt = now + 20L;
        }
    }

    /** The attack-shape particles: thrust line, whirl/great ring, volley ring. */
    private static void telegraphAttack(ServerLevel level, LWInstinctRules.Attack a) {
        switch (a.kind()) {
            case LWInstinctRules.THRUST -> {
                LWInstinctRules.P o = a.origin();
                LWInstinctRules.P s = a.spot();
                LWInstinctRules.P axis = s.minus(o);
                double reach = axis.length();
                if (reach < 1.0E-6D) return;
                for (double t = 0.0D; t <= reach + 4.0D; t += 0.7D) {
                    level.sendParticles(ParticleTypes.CRIT,
                            o.x() + axis.x() / reach * t, o.y() + axis.y() / reach * t,
                            o.z() + axis.z() / reach * t, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
            case LWInstinctRules.WHIRL, LWInstinctRules.GREAT -> {
                double radius = a.kind() == LWInstinctRules.WHIRL
                        ? LWInstinctRules.WHIRL_RADIUS : LWInstinctRules.GREAT_RADIUS;
                int n = a.kind() == LWInstinctRules.WHIRL ? 14 : 28;
                for (int i = 0; i < n; i++) {
                    double ang = Math.PI * 2.0D * i / n;
                    level.sendParticles(ParticleTypes.CLOUD,
                            a.spot().x() + Math.cos(ang) * radius, a.spot().y() - 0.5D,
                            a.spot().z() + Math.sin(ang) * radius, 1, 0.0D, 0.4D, 0.0D, 0.0D);
                }
            }
            default -> {
                for (LWInstinctRules.P c : LWInstinctRules.volley(a.spot(), a.gap())) {
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x(), c.y(), c.z(),
                            3, 0.4D, 0.4D, 0.4D, 0.0D);
                }
            }
        }
    }

    /** The player's body centre for the attack-shape checks. */
    /** The node's level for effects (the run's level, not the player's). */
    private static ServerLevel level(ServerPlayer player) {
        return player.serverLevel();
    }

    private static LWInstinctRules.P body(ServerPlayer player) {
        return new LWInstinctRules.P(player.getX(),
                player.getY() + player.getBbHeight() * 0.5D, player.getZ());
    }

    /**
     * The FINAL bout: three attack phases by Beerus's health bar, a 200-t
     * counter stance the player must respect (attacks during it are punished),
     * and the pass at the hit that would cross the 15% floor. Beerus is
     * unfrozen and scaled to factor 1.5.
     */
    private static void tickFinal(ServerPlayer player, Run run, ServerLevel level, long now,
            AmbientFighterEntity teacher) {
        double bar = LWDestroyerRules.bar(teacher.getHealth(), teacher.getMaxHealth());
        int phase = LWDestroyerRules.barPhase(bar);
        if (phase != run.phase) {
            run.phase = phase;
            run.nextAt = Math.max(run.nextAt, now + 40L);
            player.displayClientMessage(LWLang.text("destroyer.final.phase." + phase)
                    .copy().withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
        if (run.attack != null) {
            strike(player, run, teacher, now,
                    (float) LWDestroyerRules.finalShare(run.attack.kind()));
            return;
        }
        if (phase >= 2) {
            tickCounterStance(player, run, level, now, teacher);
        } else {
            run.stance = 1;
        }
        if (now < run.nextAt) return;
        int kind = LWDestroyerRules.finalStrikeKind(phase, run.round++);
        windup(player, run, teacher, kind, now, LWDestroyerRules.finalWindup(kind));
        run.nextAt = now + LWDestroyerRules.finalGap(phase);
    }

    /** The counter-stance cadence: a bell tell 40t ahead, then 40t of counters. */
    private static void tickCounterStance(ServerPlayer player, Run run, ServerLevel level,
            long now, AmbientFighterEntity teacher) {
        if (run.stance == 2) {
            if (now >= run.stanceEnds) {
                run.stance = 1;
                run.counterAt = now + LWInstinctRules.COUNTER_WINDOW + 140L;
            }
        } else {
            if (run.counterAt == 0L) run.counterAt = now + LWInstinctRules.COUNTER_WINDOW + 140L;
            if (!run.counterTold && now >= run.counterAt - LWInstinctRules.COUNTER_TELL) {
                run.counterTold = true;
                level.playSound(null, teacher.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(),
                        SoundSource.HOSTILE, 1.0F, 0.5F);
                board(player, LWLang.string("destroyer.board.title"),
                        LWLang.string("destroyer.stance.coming"));
            } else if (run.counterTold && now >= run.counterAt) {
                run.counterTold = false;
                run.stance = 2;
                run.stanceEnds = now + LWInstinctRules.COUNTER_TELL;
                board(player, LWLang.string("destroyer.board.title"),
                        LWLang.string("destroyer.stance.counter"));
            }
        }
        if (run.stance == 2 && now % 4L == 0L) {
            level.sendParticles(ParticleTypes.FLAME, teacher.getX(), teacher.getY() + 1.2D,
                    teacher.getZ(), 6, 0.5D, 0.7D, 0.5D, 0.01D);
        }
    }

    /**
     * The UE ego-meter lessons: the proctor is unfrozen and fights (Sparking's
     * {@code frozen = false}), and the meter is the whole mechanic - Beerus's
     * hits fill it (reading), distance drains it, and lowering the power
     * release vents it (mastery).
     */
    private static void tickEgo(ServerPlayer player, Run run, ServerLevel level, long now,
            AmbientFighterEntity teacher) {
        if (teacher.isNoAi()) teacher.setNoAi(false);
        teacher.setTarget(player);
        StatsData data = LWGodKiManager.data(player);
        if (data == null) return;

        boolean close = player.distanceToSqr(teacher) <= LWDestroyerRules.CLOSE_DISTANCE
                * LWDestroyerRules.CLOSE_DISTANCE;
        run.far = close ? 0 : run.far + 1;
        if (run.far == LWDestroyerRules.RETREAT_GRACE + 1) {
            player.displayClientMessage(
                    LWLang.text("destroyer.ego.retreat").copy().withStyle(ChatFormatting.GOLD), true);
        }
        run.ego = LWDestroyerRules.egoRetreat(run.ego, run.far);

        if (run.kind == Kind.UE_SIGN) {
            double bar = LWDestroyerRules.bar(teacher.getHealth(), teacher.getMaxHealth());
            if (run.barTarget < 0.0D && run.ego >= LWDestroyerRules.EGO_FULL) {
                run.barTarget = LWDestroyerRules.egoTarget(bar);
                level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                        SoundSource.PLAYERS, 1.0F, 1.0F);
                board(player, LWLang.string("destroyer.board.title"),
                        LWLang.string("destroyer.ego.full", (int) Math.round(100.0D * run.barTarget)));
            } else if (run.barTarget >= 0.0D && run.ego < LWDestroyerRules.EGO_FULL) {
                run.barTarget = -1.0D;
                board(player, LWLang.string("destroyer.board.title"), LWLang.string("destroyer.ego.lost"));
            }
        } else {
            int release = data.getResources().getPowerRelease();
            if (run.lastRelease >= 0 && release < run.lastRelease) {
                run.ego = LWDestroyerRules.egoVent(run.ego, run.lastRelease - release);
            }
            run.lastRelease = release;
            run.held = LWDestroyerRules.egoHold(run.held, run.ego, close);
            boolean frenzy = run.ego > LWDestroyerRules.EGO_WINDOW_MAX;
            if (frenzy != run.frenzy) {
                run.frenzy = frenzy;
                board(player, LWLang.string("destroyer.board.title"), LWLang.string(frenzy ? "destroyer.ego.frenzy" : "destroyer.ego.calm"));
            }
            if (run.held >= LWDestroyerRules.EGO_HOLD_TICKS) {
                run.passed = true;
                end(player, run, true, null);
                return;
            }
        }
        egoAura(player, run, level);
        if (now % LWLessonRules.HUD_INTERVAL_TICKS == 0) hud(player, run);
    }

    /** The meter's aura: dust rings around the player, white past the full mark. */
    private static void egoAura(ServerPlayer player, Run run, ServerLevel level) {
        int n = 1 + (int) (run.ego / 20.0D);
        Vector3f colour = run.ego >= LWDestroyerRules.EGO_FULL || run.frenzy ? DUST_BLUE : DUST_PILLAR;
        Random random = run.random;
        for (int i = 0; i < n; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double rad = 0.35D + random.nextDouble() * 0.25D;
            level.sendParticles(new DustParticleOptions(colour, 1.0F),
                    player.getX() + Math.cos(angle) * rad,
                    player.getY() + 0.2D + random.nextDouble() * 1.6D,
                    player.getZ() + Math.sin(angle) * rad, 0, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    /**
     * Exam run (Sparking's TrainingLessons.exam): four phases on one shared mistake budget -
     * contain, move on the start's control marks under run gravity, react, then the T4 target
     * field with three hits needed. A phase failure keeps the phase for the next attempt.
     */
    private static void tickExam(ServerPlayer player, Run run, ServerLevel level, long now,
            AmbientFighterEntity teacher) {
        if (run.phase == 3) {
            if (!run.placed) {
                if (now % 20L != 0L) return;
                if (!player.onGround()
                        || spots(player, LWLessonRules.TARGET_COUNT).size() < LWLessonRules.TARGET_COUNT) {
                    player.displayClientMessage(
                            LWLang.text("godki.exam.wait").copy().withStyle(ChatFormatting.YELLOW), true);
                    return;
                }
            }
            tickTargets(player, run, level, now);
            return;
        }
        if (now % 5L != 0L) return;
        if (run.drill == null) {
            int module = run.phase == 0 ? LWGodKiRules.CONTAIN
                    : run.phase == 1 ? LWGodKiRules.MOVE : LWGodKiRules.REACT;
            run.drill = new LWGodKiManager.Exercise(run.player, run.teacher, module,
                    LWGodKiRules.examTotal(run.phase), run.budget,
                    run.phase == 1 ? run.marks : List.of());
            run.drill.errors = run.errors;
            if (module == LWGodKiRules.MOVE) {
                LWGodKiManager.applyRunGravity(player, run.drill, level, teacher.blockPosition());
            }
            player.displayClientMessage(LWLang.text("godki.exam.phase." + run.phase)
                    .copy().withStyle(ChatFormatting.AQUA), false);
            board(player, LWLang.string("lesson.board.title"),
                    LWLang.string("godki.exam.phase." + run.phase));
        }
        int result = LWGodKiManager.drill(player, LWGodKiManager.data(player), run.drill, teacher);
        run.errors = run.drill.errors;
        if (result < 0) {
            end(player, run, false, "exam_budget");
            return;
        }
        if (result > 0) {
            LWGodKiManager.clearGravity(player.getServer(), run.drill);
            run.drill = null;
            run.phase++;
            run.done = 0;
            if (run.phase == 3) {
                player.displayClientMessage(LWLang.text("godki.exam.phase.3")
                        .copy().withStyle(ChatFormatting.AQUA), false);
                board(player, LWLang.string("lesson.board.title"),
                        LWLang.string("godki.exam.phase.3"));
            }
            return;
        }
        if (now % LWLessonRules.HUD_INTERVAL_TICKS == 0) hud(player, run);
    }

    private static void tickTargets(ServerPlayer player, Run run, ServerLevel level, long now) {
        if (!run.placed) {
            if (!placeTargets(player, run, level)) {
                end(player, run, false, "ground");
                return;
            }
            player.displayClientMessage(LWLang.text("lesson.go"), true);
        }
        if (run.kind != Kind.UE_TARGETS) swapRoles(player, run, level, now);
        emitDust(run, level, now);
        if (LWLessonRules.passed(run.done, run.needed)) {
            run.passed = true;
            end(player, run, true, null);
            return;
        }
        if (LWLessonRules.budgetExceeded(run.errors, run.budget)) {
            end(player, run, false, "budget");
            return;
        }
        if (now % LWLessonRules.HUD_INTERVAL_TICKS == 0) hud(player, run);
    }

    /**
     * Strike hook called from the punch-machine mixin at the head of {@code hurt}. Returns true
     * when the lesson engine consumed the hit (the caller must cancel the vanilla behaviour).
     */
    public static boolean hitTarget(Entity machine, DamageSource source) {
        if (machine == null || !machine.getPersistentData().hasUUID(TARGET_MARKER)) return false;
        if (machine.level().isClientSide) return true;
        UUID owner = machine.getPersistentData().getUUID(TARGET_MARKER);
        Run run = RUNS.get(owner);
        if (run == null || !run.roles.containsKey(machine.getUUID())) {
            // Orphan from a crashed/finished run: remove it on contact (Sparking parity).
            machine.discard();
            return true;
        }
        if (!(source.getEntity() instanceof ServerPlayer player)
                || !player.getUUID().equals(owner)) return true;
        long now = player.serverLevel().getGameTime();
        UUID machineId = machine.getUUID();
        Long last = run.lastHitOn.get(machineId);
        if (!LWLessonRules.hitAllowed(now, last)) return true;
        run.lastHitOn.put(machineId, now);
        if (LWLessonRules.inGrace(now, run.grace.get(machineId))) return true;
        if (!(machine.level() instanceof ServerLevel level)) return true;

        int role = run.roles.get(machineId);
        boolean ue = run.kind == Kind.UE_TARGETS;
        if (role == ROLE_RED) {
            if (ue) {
                String used = technique(source, player);
                if (!LWDestroyerRules.techniqueOk(run.technique, used)) {
                    run.errors++;
                    player.displayClientMessage(
                            LWLang.text("lesson.mistake.technique").copy().withStyle(ChatFormatting.RED), true);
                    return true;
                }
                if (run.technique == null) run.technique = used;
            }
            double mx = machine.getX();
            double my = machine.getY() + 0.8D;
            double mz = machine.getZ();
            run.roles.remove(machineId);
            run.lastHitOn.remove(machineId);
            run.grace.remove(machineId);
            machine.discard();
            level.sendParticles(ParticleTypes.POOF, mx, my, mz, 16, 0.3D, 0.5D, 0.3D, 0.02D);
            level.playSound(null, mx, my, mz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
            run.done++;
            if (!ue) {
                int reds = byRole(run, ROLE_RED).size();
                if (LWLessonRules.promotionDue(run.needed, run.done, reds)) {
                    List<UUID> blues = byRole(run, ROLE_BLUE);
                    if (!blues.isEmpty()) {
                        UUID turn = blues.get(run.random.nextInt(blues.size()));
                        setRole(level, run, turn, ROLE_RED);
                        run.grace.put(turn, now + LWLessonRules.SWAP_GRACE_TICKS);
                    }
                }
            } else if (byRole(run, ROLE_RED).isEmpty()) {
                // Wave clear: the pillars fall with the machines and a fresh wave places.
                for (UUID pillarId : List.copyOf(run.pillarOf.values())) {
                    Entity pillar = findEntity(player.getServer(), pillarId);
                    if (pillar != null) pillar.discard();
                    run.roles.remove(pillarId);
                }
                run.pillarOf.clear();
                run.placed = false;
            }
        } else {
            run.errors++;
            player.displayClientMessage(LWLang.text(role == ROLE_PILLAR
                            ? "lesson.mistake.pillar" : "lesson.mistake.spared")
                    .copy().withStyle(ChatFormatting.RED), true);
            level.playSound(null, machine.getX(), machine.getY(), machine.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 0.8F);
        }
        return true;
    }

    /** The technique of a strike: the direct projectile's type, or plain melee. */
    private static String technique(DamageSource source, ServerPlayer player) {
        Entity direct = source.getDirectEntity();
        if (direct == null || direct == player) return "melee";
        return direct.getType().toString();
    }

    /**
     * The UE fights' damage seam: Beerus's hits fill the player's ego meter
     * (both lessons), and in the reading lesson the player's hit that brings
     * the proctor down to the stored bar target is cancelled and passes the
     * run. Direct proctor damage in the target drills is cancelled - only the
     * punch-machine hook scores there.
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        if (event.isCanceled() || RUNS.isEmpty()) return;
        if (event.getEntity() instanceof ServerPlayer hurt) {
            Entity attacker = event.getSource().getEntity();
            if (attacker == null) return;
            Run run = RUNS.get(hurt.getUUID());
            if (run == null || !run.teacher.equals(attacker.getUUID())) return;
            if (run.kind.egoFight()) {
                run.ego = LWDestroyerRules.egoHit(run.ego, event.getAmount(), hurt.getMaxHealth());
            }
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        Run run = RUNS.get(player.getUUID());
        if (run == null || !event.getEntity().getUUID().equals(run.teacher)) return;
        switch (run.kind) {
            case UE_SIGN -> {
                if (run.barTarget < 0.0D) return;
                double bar = LWDestroyerRules.bar(
                        event.getEntity().getHealth() - event.getAmount(),
                        event.getEntity().getMaxHealth());
                if (bar > run.barTarget + 1.0E-9D) return;
                event.setCanceled(true);
                run.passed = true;
                end(player, run, true, null);
            }
            case UI_MASTERED -> {
                // The counter window: the player's hit during the window counts.
                event.setCanceled(true);
                if (now0(event) < run.windowFrom || now0(event) > run.windowUntil || run.windowUsed) return;
                run.windowUsed = true;
                run.counters++;
                level(player).playSound(null, player.blockPosition(),
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.2F);
            }
            case FINAL -> {
                // The counter stance: attacks are punished, not merely absorbed.
                if (run.stance == 2) {
                    event.setCanceled(true);
                    if (now0(event) - run.lastError < LWDestroyerRules.COUNTER_PUNISH_COOLDOWN) return;
                    run.lastError = now0(event);
                    player.displayClientMessage(LWLang.text("destroyer.mistake.counter")
                            .copy().withStyle(ChatFormatting.RED), true);
                    player.hurt(player.damageSources().mobAttack(event.getEntity()),
                            (float) Math.max(1.0D, player.getMaxHealth()
                                    * LWDestroyerRules.COUNTER_PUNISH));
                    return;
                }
                if (!LWDestroyerRules.finalPass(event.getAmount(), event.getEntity().getHealth(),
                        event.getEntity().getMaxHealth())) return;
                event.setCanceled(true);
                run.passed = true;
                end(player, run, true, null);
            }
            case TARGETS, EXAM, UE_TARGETS, DODGE, UI_SIGN -> event.setCanceled(true);
            default -> { }
        }
    }

    /** The game time of the damage event's level (the counter-window clock). */
    private static long now0(LivingDamageEvent event) {
        return event.getEntity().level().getGameTime();
    }

    private static void end(ServerPlayer player, Run run, boolean goal, String failKey) {
        if (!RUNS.remove(run.player, run)) return;
        MinecraftServer server = player.getServer();
        cleanup(server, run);
        boardClear(player);
        if (run.drill != null) LWGodKiManager.clearGravity(server, run.drill);
        if (run.kind == Kind.UE_TARGETS) {
            LWDestroyerManager.lessonResult(player, 0, LWLessonRules.success(goal, run.passed),
                    LWGodKiRules.score(run.errors, run.budget));
            return;
        }
        if (run.kind.egoFight() || run.kind == Kind.FINAL) {
            int survival = (int) Math.round(100.0D * player.getHealth()
                    / Math.max(1.0D, player.getMaxHealth()));
            LWDestroyerManager.lessonResult(player, run.kind.careerStep(),
                    LWLessonRules.success(goal, run.passed), survival);
            return;
        }
        if (run.kind.instinct()) {
            int step = run.kind == Kind.DODGE ? 0 : (run.kind == Kind.UI_SIGN ? 1 : 2);
            int survival = (int) Math.round(100.0D * player.getHealth()
                    / Math.max(1.0D, player.getMaxHealth()));
            LWGodKiManager.instinctResult(player, step,
                    LWLessonRules.success(goal, run.passed), survival);
            return;
        }
        if (run.kind == Kind.EXAM) {
            LWGodKiManager.examResult(player, LWLessonRules.success(goal, run.passed),
                    run.phase, LWGodKiRules.score(run.errors, run.budget));
            return;
        }
        if (LWLessonRules.success(goal, run.passed)) {
            long now = server.overworld().getGameTime();
            int cooldown = LivingWorldConfig.lwTrainingLessonCooldownTicks();
            if (cooldown > 0) READY_AT.put(run.player, now + cooldown);
            player.displayClientMessage(LWLang.text("lesson.passed"), false);
            int reward = grantReward(player);
            if (reward > 0) player.displayClientMessage(LWLang.text("lesson.reward", reward), false);
        } else {
            player.displayClientMessage(
                    LWLang.text("lesson.failed." + (failKey == null ? "ended" : failKey)), false);
        }
    }

    private static void cleanup(MinecraftServer server, Run run) {
        for (UUID id : run.roles.keySet()) {
            Entity target = findEntity(server, id);
            if (target != null) target.discard();
        }
        run.roles.clear();
        run.lastHitOn.clear();
        run.grace.clear();
        Entity teacher = findEntity(server, run.teacher);
        if (teacher != null) teacher.discard();
    }

    static int grantReward(ServerPlayer player) {
        int configured = LivingWorldConfig.lwTrainingLessonRewardTp();
        if (configured <= 0) return 0;
        int[] granted = {0};
        player.getCapability(StatsCapability.INSTANCE).ifPresent(data -> {
            int reward = data.applyTpBoosts(TpSource.TRAINING, Math.max(0, configured));
            data.getResources().addTrainingPoints(reward, false);
            NetworkHandler.sendToTrackingEntityAndSelf(new StatsSyncS2C(player), player);
            granted[0] = reward;
        });
        return granted[0];
    }

    // ------------------------------------------------------------------ world helpers

    static AmbientFighterEntity spawnTeacher(ServerPlayer player, ServerLevel level) {
        for (int[] offset : LWLessonRules.TEACHER_OFFSETS) {
            BlockPos pos = player.blockPosition().offset(offset[0], 0, offset[1]);
            AmbientFighterEntity teacher = AmbientFighterSpawner.spawnAt(player, level, pos,
                    FighterAlignment.GOOD, FighterRank.VETERAN, FighterPersonality.CALM, null, null,
                    player.getRandom());
            if (teacher != null) {
                String name = LivingWorldConfig.lwTrainingLessonTeacherName();
                if (name != null && !name.isBlank()) teacher.setFighterName(name.trim());
                return teacher;
            }
        }
        return null;
    }

    static void freeze(AmbientFighterEntity teacher, ServerPlayer player) {
        teacher.setNoAi(true);
        teacher.setTarget(null);
        teacher.getNavigation().stop();
        teacher.setDeltaMovement(Vec3.ZERO);
        FighterAmbientActivityManager.cancel(teacher);
        FighterCombatDirector.reset(teacher);
        teacher.getLookControl().setLookAt(player);
    }

    private static boolean placeTargets(ServerPlayer player, Run run, ServerLevel level) {
        boolean ue = run.kind == Kind.UE_TARGETS;
        int count = ue ? LWDestroyerRules.TARGET_COUNT : LWLessonRules.TARGET_COUNT;
        int wanted = ue ? count * 2 : count;
        List<BlockPos> spots = spots(player, wanted);
        if (spots.size() < wanted) return false;
        for (int i = 0; i < count; i++) {
            int role = ue ? ROLE_RED : LWLessonRules.initialRole(i, LWLessonRules.TARGET_REDS, false);
            UUID id = spawnTarget(level, spots.get(ue ? i * 2 : i), player, role, run);
            if (id == null) return false;
            if (!ue) continue;
            UUID pillar = spawnTarget(level, spots.get(i * 2 + 1), player, ROLE_PILLAR, run);
            if (pillar == null) return false;
            run.pillarOf.put(id, pillar);
        }
        run.placed = true;
        run.swapAt = run.startedAt + (LWLessonRules.BEGIN_DELAY_TICKS + LWLessonRules.SWAP_INTERVAL_TICKS);
        hud(player, run);
        return true;
    }

    private static UUID spawnTarget(ServerLevel level, BlockPos at, ServerPlayer owner, int role, Run run) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(MACHINE);
        if (type == null) return null;
        Entity entity = type.create(level);
        if (!(entity instanceof Mob mob)) return null;
        mob.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, owner.getYRot() + 180.0F, 0.0F);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.getPersistentData().putUUID(TARGET_MARKER, owner.getUUID());
        mob.setCustomName(targetName(role));
        mob.setCustomNameVisible(true);
        // Register before the join so the join guard recognises this entity (Sparking parity).
        run.roles.put(mob.getUUID(), role);
        if (level.addFreshEntity(mob)) return mob.getUUID();
        run.roles.remove(mob.getUUID());
        return null;
    }

    private static Component targetName(int role) {
        return switch (role) {
            case ROLE_RED -> LWLang.text("lesson.target.hit").copy().withStyle(ChatFormatting.RED);
            case ROLE_PILLAR -> LWLang.text("lesson.target.pillar").copy().withStyle(ChatFormatting.AQUA);
            default -> LWLang.text("lesson.target.spare").copy().withStyle(ChatFormatting.BLUE);
        };
    }

    private static List<BlockPos> spots(ServerPlayer player, int count) {
        ServerLevel level = player.serverLevel();
        BlockPos centre = player.blockPosition();
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < count * 3 && out.size() < count; i++) {
            LWLessonRules.Spot spot = LWLessonRules.ringCandidate(i, count);
            BlockPos feet = centre.offset(spot.dx(), 0, spot.dz());
            boolean standable = !level.getBlockState(feet.below())
                            .getCollisionShape(level, feet.below()).isEmpty()
                    && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
            if (standable) out.add(feet);
        }
        return out;
    }

    private static void swapRoles(ServerPlayer player, Run run, ServerLevel level, long now) {
        if (now < run.swapAt) return;
        run.swapAt = now + LWLessonRules.SWAP_INTERVAL_TICKS;
        List<UUID> reds = byRole(run, ROLE_RED);
        List<UUID> blues = byRole(run, ROLE_BLUE);
        if (!LWLessonRules.swapEligible(!reds.isEmpty(), !blues.isEmpty())) return;
        UUID red = reds.get(run.random.nextInt(reds.size()));
        UUID blue = blues.get(run.random.nextInt(blues.size()));
        setRole(level, run, red, ROLE_BLUE);
        setRole(level, run, blue, ROLE_RED);
        run.grace.put(red, now + LWLessonRules.SWAP_GRACE_TICKS);
        run.grace.put(blue, now + LWLessonRules.SWAP_GRACE_TICKS);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.NEUTRAL, 1.0F, 1.5F);
    }

    private static void setRole(ServerLevel level, Run run, UUID id, int role) {
        run.roles.put(id, role);
        Entity entity = level.getEntity(id);
        if (entity != null) entity.setCustomName(targetName(role));
    }

    private static void emitDust(Run run, ServerLevel level, long now) {
        if (now % 10L != 0L) return;
        for (Map.Entry<UUID, Integer> entry : run.roles.entrySet()) {
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null) continue;
            Vector3f dust = entry.getValue() == ROLE_RED ? DUST_RED
                    : entry.getValue() == ROLE_PILLAR ? DUST_PILLAR : DUST_BLUE;
            level.sendParticles(new DustParticleOptions(dust, 1.0F),
                    entity.getX(), entity.getY() + entity.getBbHeight() + 0.4D, entity.getZ(),
                    4, 0.2D, 0.5D, 0.2D, 0.0D);
        }
    }

    private static List<UUID> byRole(Run run, int role) {
        List<UUID> out = new ArrayList<>();
        run.roles.forEach((id, value) -> {
            if (value == role) out.add(id);
        });
        return out;
    }

    static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) return entity;
        }
        return null;
    }

    private static void hud(ServerPlayer player, Run run) {
        String line = run.kind == Kind.EXAM && run.phase < 3
                ? (run.drill == null
                        ? LWLang.string("godki.live.exam", run.phase + 1,
                                LWGodKiRules.EXAM_TOTALS.length + 1, run.errors, run.budget + 1)
                        : LWGodKiManager.liveLine(run.drill))
                : LWLang.string("lesson.live.targets", run.done, run.needed, run.errors,
                        run.budget + 1);
        board(player, LWLang.string("lesson.board.title"), line);
    }

    private static void board(ServerPlayer player, String title, String line) {
        LWNetwork.sendLessonBoard(player,
                new LWLessonBoardPacket(true, title, line, LWLessonBoardPacket.HOLD_TICKS));
    }

    private static void boardClear(ServerPlayer player) {
        LWNetwork.sendLessonBoard(player, new LWLessonBoardPacket(false, "", "", 0));
    }

    // ------------------------------------------------------------------ events

    /**
     * Orphan guard: lesson entities carry markers, and any marker whose run no longer exists
     * (crash, logout race, failed cleanup) must never rejoin the world.
     */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        CompoundTag data = entity.getPersistentData();
        if (data.hasUUID(TARGET_MARKER)) {
            Run run = RUNS.get(data.getUUID(TARGET_MARKER));
            if (run == null || !run.roles.containsKey(entity.getUUID())) event.setCanceled(true);
        } else if (data.hasUUID(TEACHER_MARKER)) {
            UUID owner = data.getUUID(TEACHER_MARKER);
            Run run = RUNS.get(owner);
            if (run == null || !entity.getUUID().equals(run.teacher)) {
                // God ki proctors share the marker: allow only while their run owns it (#16 T5).
                if (!LWGodKiManager.ownsProctor(owner, entity.getUUID())) event.setCanceled(true);
            }
        }
    }

    /**
     * Folded into {@link SparManager#onLogout}: ending the run before the session teardown
     * keeps the board clear and the entities discarded while the player is still connected.
     */
    public static void onLogout(ServerPlayer player) {
        Run run = player == null ? null : RUNS.get(player.getUUID());
        if (run != null) end(player, run, false, "ended");
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        RUNS.clear();
    }

    // ------------------------------------------------------------------ state

    private static final class Run {
        final Kind kind;
        final UUID player;
        final UUID teacher;
        final long begins;
        final long startedAt;
        final Random random;
        final Map<UUID, Integer> roles = new HashMap<>();
        final Map<UUID, Long> lastHitOn = new HashMap<>();
        final Map<UUID, Long> grace = new HashMap<>();
        // Assigned per kind in start() (TARGETS 4/2; god ki kinds vary in T5), so the
        // values stay instance reads instead of compile-time constants.
        final int needed;
        final int budget;
        boolean placed;
        boolean passed;
        int done;
        int errors;
        long swapAt;
        // Exam state: the phase under way, its control marks and its live drill.
        List<Vec3> marks = List.of();
        LWGodKiManager.Exercise drill;
        // UE target drill: the technique locked by the first hit and each machine's pillar.
        String technique;
        final Map<UUID, UUID> pillarOf = new HashMap<>();
        // UE ego-meter lessons: the meter, the distance counter, the reading
        // target, the last seen power release (venting) and the mastery hold.
        double ego;
        int far;
        double barTarget = -1.0D;
        int lastRelease = -1;
        int held;
        boolean frenzy;
        // Instinct lessons: the combo plan, the strike queue, section/combo
        // progress, the counter window and the telegraphed attack in flight.
        LWInstinctRules.Plan plan;
        final java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        int section;
        int combo;
        int counters;
        int lastPattern = -1;
        boolean comboHit;
        boolean windowUsed;
        long windowFrom;
        long windowUntil = -1L;
        LWInstinctRules.Attack attack;
        long strikeAt;
        long nextAt;
        // FINAL: the bout phase (by Beerus's health bar), the counter stance and
        // the attack round counter.
        int phase;
        int stance = 1;
        long stanceEnds;
        long counterAt;
        boolean counterTold;
        int round;
        long lastError;

        Run(Kind kind, UUID player, UUID teacher, long begins, long startedAt, int needed, int budget) {
            this.kind = kind;
            this.player = player;
            this.teacher = teacher;
            this.begins = begins;
            this.startedAt = startedAt;
            this.needed = needed;
            this.budget = budget;
            this.random = new Random(player.getLeastSignificantBits() ^ startedAt);
        }
    }
}
