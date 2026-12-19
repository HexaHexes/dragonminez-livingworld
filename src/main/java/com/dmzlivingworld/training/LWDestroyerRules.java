package com.dmzlivingworld.training;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure decision math for the Beerus destroyer career (issue #16 T6). Every rule here mirrors
 * Sparking's DestroyerRules mechanics re-implemented on Living World's own surface: the stage
 * ladder ue1-ue3 and z1-z4, the Ultra Ego mastery gates, the judgment shortcuts and the
 * technique lock of the UE target drill. Server code owns all world mutation; this class only
 * answers questions so the ladder is unit testable without a Minecraft bootstrap.
 */
public final class LWDestroyerRules {
    /** Career steps in order; the appointment (7) ends the ladder. */
    public static final int UE_TARGETS = 0;
    public static final int UE_SIGN = 1;
    public static final int UE_MASTERY = 2;
    public static final int OBSERVE = 3;
    public static final int INTERVENE = 4;
    public static final int JUDGE = 5;
    public static final int FINAL = 6;
    public static final int APPOINTED = 7;

    /** The UE target drill: four red machines plus pillars, two waves of four hits. */
    public static final int TARGET_COUNT = 4;
    public static final int TARGET_HITS = 8;
    public static final int TARGET_BUDGET = 2;

    private LWDestroyerRules() {}

    /** Old one-number records migrate: steps 0-2 keep, 3-4 become the missions, 5+ appointed. */
    public static int migrate(int completed) {
        if (completed <= 0) return 0;
        if (completed <= 2) return completed;
        return completed <= 4 ? 3 : 7;
    }

    public static int stage(boolean hasStage, int stage, int oldCompleted) {
        if (hasStage) return stage >= 0 && stage <= 7 ? stage : 0;
        return migrate(oldCompleted);
    }

    /** The Ultra Ego skill level a passed step grants (ue2 -> 1, ue3 -> 2). */
    public static int grants(int step) {
        return step == 1 ? 1 : (step == 2 ? 2 : 0);
    }

    /** A reset Ultra Ego skill holds the record back to the step that grants it again. */
    public static int held(int stage, int ego) {
        return Math.min(stage, ego >= 2 ? 7 : (ego == 1 ? 2 : 1));
    }

    /** Candidacy for the missions: divine ki and the three UE lessons done. */
    public static boolean candidate(int stage, boolean divine) {
        return divine && stage >= 3;
    }

    /** The step under way opens on divine ki plus the Ultra Ego mastery gates. */
    public static boolean available(int step, int stage, boolean divine, int ego,
            double signMastery, double masteredMastery) {
        if (!divine || step != stage || step < 0 || step > 6) return false;
        return switch (step) {
            case 0, 1 -> true;
            case 2 -> ego >= 1 && signMastery >= 50.0D;
            default -> ego >= 2 && masteredMastery >= 50.0D;
        };
    }

    /** Language key explaining why the step may not start; empty when it may. */
    public static String missing(int step, int stage, boolean divine, int ego,
            double signMastery, double masteredMastery) {
        if (stage >= 7) return "need.done";
        if (!divine) return "need.divine";
        if (step == 2 && ego < 1) return "need.ue_sign";
        if (step == 2 && !(signMastery >= 50.0D)) return "need.ue_sign_mastery";
        if (step >= 3 && ego < 2) return "need.ue_mastered";
        if (step >= 3 && !(masteredMastery >= 50.0D)) return "need.ue_mastered_mastery";
        return "";
    }

    /** Requirement lines for one menu row, in display order. */
    public static Map<String, Boolean> prerequisites(int step, int stage, boolean divine,
            int ego, double signMastery, double masteredMastery) {
        LinkedHashMap<String, Boolean> out = new LinkedHashMap<>();
        if (step < stage || stage >= 7 || step < 0 || step > 6) return out;
        out.put("req.divine", divine);
        if (step > stage) {
            out.put("req.previous", false);
            return out;
        }
        if (step == 2) {
            out.put("req.ue_sign", ego >= 1);
            out.put("req.ue_sign_mastery", signMastery >= 50.0D);
        }
        if (step >= 3) {
            out.put("req.ue_mastered", ego >= 2);
            out.put("req.ue_mastered_mastery", masteredMastery >= 50.0D);
        }
        return out;
    }

    /** A passed current step advances the stage; the appointment is final. */
    public static int finish(int stage, int step, boolean success) {
        return success && step == stage && stage >= 0 && stage < 7 ? stage + 1 : stage;
    }

    /** The judgment missions: z1 and z3 (a passed z2 with judgment pending skips z3). */
    public static boolean judgment(int step) {
        return step == 3 || step == 5;
    }

    /** Next stage after a result: a judged z2 jumps straight to FINAL. */
    public static int next(int stage, int step, boolean success, boolean judged) {
        int after = finish(stage, step, success);
        return after == 5 && step == 4 && judged ? 6 : after;
    }

    /** The UE target drill locks one non-melee technique for all its hits. */
    public static boolean techniqueOk(String locked, String used) {
        return used != null && !"melee".equals(used) && (locked == null || locked.equals(used));
    }

    // --------------------------------------------------- T6b: the ego meter

    /** The meter fills to 100, holds between the mastery window, drains past it. */
    public static final double EGO_FULL = 100.0D;
    public static final double EGO_WINDOW_MIN = 50.0D;
    public static final double EGO_WINDOW_MAX = 85.0D;
    /** The mastery lesson: hold the meter in the window, near Beerus, for 20 s. */
    public static final int EGO_HOLD_TICKS = 400;
    /** Distance (blocks) at which Beerus counts as "close" for the hold. */
    public static final double CLOSE_DISTANCE = 36.0D;
    /** Ticks of distance before the meter starts retreating, and its per-tick step. */
    public static final int RETREAT_GRACE = 60;
    public static final double RETREAT_STEP = 0.5D;
    /** Venting: each point of released power drains the meter by this much. */
    public static final double VENT_PER_POINT = 1.5D;
    /** The reading lesson: each point of damage-per-max-health fills this much. */
    public static final double FILL_PER_DAMAGE_FRACTION = 250.0D;
    /** The bar's floor: Beerus's health bar reads 0 at 15% health. */
    public static final double BAR_FLOOR = 0.15D;
    /** The pass floor for the FINAL bout: the hit that crosses 15% passes. */
    public static final double FINAL_PASS_FLOOR = 0.15D;

    // ------------------------------------------------- T6e: the FINAL bout

    /** Beerus at factor 1.5: factor x Jiren ToP 35 on each value (health, melee, ki). */
    public static final double BEERUS_FACTOR = 1.5D;
    public static final double BEERUS_BASE_HEALTH = 4032731.0D;
    public static final double BEERUS_BASE_MELEE = 61473.4D;
    public static final double BEERUS_BASE_KI = 55864.9D;

    /** Attack wind-ups: great blasts tell for 40 ticks, everything else 30. */
    public static final int FINAL_WINDUP = 30;
    public static final int GREAT_WINDUP = 40;
    /** Damage shares of the player's max health per landed strike. */
    public static final double SHARE_GREAT = 0.40D;
    public static final double SHARE_THRUST = 0.12D;
    public static final double SHARE_OTHER = 0.15D;
    /** Phase cadence: ticks between attacks per phase. */
    public static final int PHASE1_GAP = 160;
    public static final int PHASE2_GAP = 140;
    public static final int PHASE3_GAP = 120;
    /** The counter stance: tell 40t before, held 40t, every 200t, punish 15%. */
    public static final int COUNTER_PERIOD = 200;
    public static final int COUNTER_TELL_TICKS = 40;
    public static final int COUNTER_HOLD = 40;
    public static final double COUNTER_PUNISH = 0.15D;
    public static final int COUNTER_PUNISH_COOLDOWN = 10;

    /** Beerus's scaled stats at a factor (factor x Jiren ToP 35 on each value). */
    public static double[] beerus(double factor) {
        double f = isFinite(factor) && factor > 0.0D ? factor : BEERUS_FACTOR;
        return new double[] {BEERUS_BASE_HEALTH * f, BEERUS_BASE_MELEE * f, BEERUS_BASE_KI * f};
    }

    /** The attack wind-up of a FINAL strike kind. */
    public static int finalWindup(int kind) {
        return kind == LWInstinctRules.GREAT ? LWDestroyerRules.GREAT_WINDUP : LWDestroyerRules.FINAL_WINDUP;
    }

    /** The damage share of a FINAL strike kind (of the player's max health). */
    public static double finalShare(int kind) {
        return kind == LWInstinctRules.GREAT ? SHARE_GREAT : (kind == LWInstinctRules.THRUST ? SHARE_THRUST : SHARE_OTHER);
    }

    /** The strike kind of a FINAL phase: 1: thrust; 2: whirl/volley alternating; 3: great/thrust. */
    public static int finalStrikeKind(int phase, int round) {
        return phase == 1 ? LWInstinctRules.THRUST
                : (phase == 2 ? (round % 2 == 0 ? LWInstinctRules.WHIRL : LWInstinctRules.VOLLEY)
                : (round % 2 == 0 ? LWInstinctRules.GREAT : LWInstinctRules.THRUST));
    }

    /** The ticks between FINAL attacks per phase. */
    public static int finalGap(int phase) {
        return phase == 1 ? PHASE1_GAP : (phase == 2 ? PHASE2_GAP : PHASE3_GAP);
    }

    /** The FINAL pass: a hit that would cross the 15% floor is the winning blow. */
    public static boolean finalPass(double incoming, double health, double maxHealth) {
        return incoming >= health - maxHealth * FINAL_PASS_FLOOR;
    }

    /**
     * A hit from Beerus fills the meter proportionally to the damage taken
     * against the player's own max health (10 damage on a 100-max player = 25).
     */
    public static double egoHit(double fill, double damage, double playerMaxHealth) {
        if (!isFinite(fill) || !isFinite(damage) || !isFinite(playerMaxHealth) || playerMaxHealth <= 0.0D) {
            return clampMeter(fill);
        }
        return clampMeter(fill + damage / playerMaxHealth * FILL_PER_DAMAGE_FRACTION);
    }

    /** Away from Beerus past the grace ticks the meter drains half a point per tick. */
    public static double egoRetreat(double fill, int farTicks) {
        return farTicks > RETREAT_GRACE ? Math.max(0.0D, fill - RETREAT_STEP) : clampMeter(fill);
    }

    /** The reading pass target: one third of the bar below where the meter filled. */
    public static double egoTarget(double bar) {
        if (!isFinite(bar)) return 0.0D;
        return Math.max(0.0D, bar - 1.0D / 3.0D);
    }

    /** Lowering the power release vents the meter: 1.5 points per release point. */
    public static double egoVent(double fill, int releaseDrop) {
        if (!isFinite(fill) || releaseDrop <= 0) return clampMeter(fill);
        return Math.max(0.0D, fill - releaseDrop * VENT_PER_POINT);
    }

    /**
     * The mastery hold: inside the 50-85 window and near Beerus the hold
     * counter climbs; above the window it drains twice as fast as it builds.
     */
    public static int egoHold(int held, double fill, boolean close) {
        if (!isFinite(fill)) return held;
        if (fill > EGO_WINDOW_MAX) return Math.max(0, held - 2);
        return fill >= EGO_WINDOW_MIN && close ? held + 1 : held;
    }

    /** Beerus's health bar: 0 at the 15% floor, 1 at full, clamped. */
    public static double bar(double health, double maxHealth) {
        if (!isFinite(health) || !isFinite(maxHealth) || maxHealth <= 0.0D) return 0.0D;
        return Math.max(0.0D, Math.min(1.0D, (health - maxHealth * BAR_FLOOR) / (maxHealth * (1.0D - BAR_FLOOR))));
    }

    /** The bar's phase: 1 above two thirds, 2 above one third, 3 below. */
    public static int barPhase(double bar) {
        return bar > 2.0D / 3.0D ? 1 : (bar > 1.0D / 3.0D ? 2 : 3);
    }

    // ------------------------------------------------ T6c: the z-missions

    /** The mission failure budget: two mistakes fail a mission stage. */
    public static final int MISSION_ERRORS = 2;
    /** The judgment scenarios and their correct choices (Sparking's z3). */
    public static final int Z3_SCENARIOS = 3;
    /** The observation goal: ticks near an active menace (5-tick steps). */
    public static final int MISSION_OBSERVE_TICKS = 600;

    /** The correct choice for a judgment scenario (0 -> 2, 1 -> 1, 2 -> 0). */
    public static int z3Answer(int scenario) {
        return scenario == 0 ? 2 : (scenario == 1 ? 1 : 0);
    }

    /** Whether a judgment choice answers the scenario correctly. */
    public static boolean judged(int scenario, int choice) {
        return scenario >= 0 && scenario < Z3_SCENARIOS && choice == z3Answer(scenario);
    }

    /**
     * The intervene violation: the candidate (the destroyer trainee) struck the
     * protected target. Both must hold for the mission to register the error.
     */
    public static boolean violation(boolean byCandidate, boolean protectedTarget) {
        return byCandidate && protectedTarget;
    }

    private static boolean isFinite(double v) {
        return Double.isFinite(v);
    }

    private static double clampMeter(double fill) {
        if (!isFinite(fill)) return 0.0D;
        return Math.max(0.0D, Math.min(EGO_FULL, fill));
    }
}
