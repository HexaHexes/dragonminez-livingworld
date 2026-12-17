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
}
