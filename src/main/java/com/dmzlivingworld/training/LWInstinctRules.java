package com.dmzlivingworld.training;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure decision math for the Ultra Instinct lessons and their evasion runtime
 * (issue #16 T6d), re-implemented from Sparking's InstinctRules. The lesson
 * ladder (dodge, sign, mastered) rides the same god ki gates; the evasion
 * roll the lessons unlock is the payoff.
 */
public final class LWInstinctRules {
    /** The lesson ladder; DONE marks the whole career complete. */
    public static final int DODGE = 0;
    public static final int SIGN = 1;
    public static final int MASTERED = 2;
    public static final int DONE = 3;

    /** Attack geometries (Sparking's TrainingPatterns kinds). */
    public static final int THRUST = 0;
    public static final int WHIRL = 1;
    public static final int VOLLEY = 2;
    public static final int GREAT = 3;
    public static final double THRUST_RADIUS = 1.3D;
    public static final double WHIRL_RADIUS = 2.6D;
    public static final double VOLLEY_RING = 2.0D;
    public static final double VOLLEY_RADIUS = 1.4D;
    public static final double GREAT_RADIUS = 6.0D;
    public static final int VOLLEY_SLOTS = 6;
    public static final double VOLLEY_GAP_FRACTION = 1.0D / 3.0D;
    /** The counter window the mastered lesson opens after each combo. */
    public static final int COUNTER_WINDOW = 60;
    public static final int COUNTER_TELL = 40;

    private LWInstinctRules() {}

    /** Old one-number records: 1 completed = dodge done, 2-3 = sign done, 4+ = all. */
    public static int migrate(int completed) {
        if (completed <= 0) return 0;
        if (completed == 1) return 1;
        return completed <= 3 ? 2 : 3;
    }

    /** The lesson a saved record offers, before the held-back adjustment. */
    public static int lesson(int completed) {
        return migrate(completed);
    }

    /** A reset Ultra Instinct skill holds the record back to its granting step. */
    public static int held(int lesson, int ui) {
        return Math.min(lesson, ui >= 2 ? 3 : (ui == 1 ? 2 : 1));
    }

    /** The record value a passed step writes (dodge 1, sign 2, mastered 4). */
    public static int after(int step) {
        return step == 0 ? 1 : (step == 1 ? 2 : 4);
    }

    /** The Ultra Instinct skill level a passed step grants (sign -> 1, mastered -> 2). */
    public static int grants(int step) {
        return step == 1 ? 1 : (step == 2 ? 2 : 0);
    }

    /** The step opens on divine ki plus the ladder's own gates. */
    public static boolean available(int step, boolean divine, boolean meditated, boolean heavy,
            int ui, double signMastery) {
        if (!divine || step < 0 || step > 2) return false;
        return switch (step) {
            case 0 -> meditated;
            case 1 -> heavy;
            default -> ui >= 1 && isFinite(signMastery) && signMastery >= 75.0D;
        };
    }

    /** Requirement lines for one menu row, in display order. */
    public static Map<String, Boolean> prerequisites(int step, boolean divine, boolean meditated,
            boolean heavy, int ui, double signMastery) {
        LinkedHashMap<String, Boolean> out = new LinkedHashMap<>();
        if (step < 0 || step > 2) return out;
        out.put("req.divine", divine);
        if (step == 0) out.put("req.m1", meditated);
        if (step == 1) out.put("req.m2", heavy);
        if (step == 2) {
            out.put("req.ui_sign", ui >= 1);
            out.put("req.ui_sign_mastery", isFinite(signMastery) && signMastery >= 75.0D);
        }
        return out;
    }

    /** Language key explaining why the step may not start; empty when it may. */
    public static String missing(int step, boolean divine, boolean meditated, boolean heavy,
            int ui, double signMastery) {
        if (step == 3) return "need.done";
        if (!divine) return "need.divine";
        if (step == 0 && !meditated) return "need.m1";
        if (step == 1 && !heavy) return "need.m2";
        if (step == 2 && ui < 1) return "need.sign";
        if (step == 2 && !(isFinite(signMastery) && signMastery >= 75.0D)) return "need.sign_mastery";
        return "";
    }

    /** The combo plan of a lesson (sections x combos, wind-up span, counters). */
    public static Plan plan(int step, int windupFirst, int windupLast) {
        return switch (step) {
            case 0 -> new Plan(1, 10, 1, 1, windupFirst, windupFirst, false);
            case 1 -> new Plan(3, 4, 2, 3, windupFirst, windupLast, false);
            default -> new Plan(5, 3, 2, 3, windupLast, windupLast, true);
        };
    }

    /**
     * The passive dodge chance: a base span by skill level scaled by the form
     * mastery, plus a per-lesson bonus, multiplied by the PvP factor and the
     * streak (consecutive dodges), clamped to 95%.
     */
    public static double dodgeChance(int level, double mastery, int whisLessons, boolean pvp,
            int streak, Dodge c) {
        if (level < 1 || level > 2 || c == null) return 0.0D;
        double m = isFinite(mastery) ? Math.max(0.0D, Math.min(100.0D, mastery)) / 100.0D : 0.0D;
        double base = level == 2 ? c.masteredMin() + (c.masteredMax() - c.masteredMin()) * m
                : c.signMin() + (c.signMax() - c.signMin()) * m;
        double chance = (base + Math.max(0, Math.min(3, whisLessons)) * c.whisPerLesson())
                * (pvp ? c.pvp() : 1.0D)
                * Math.pow(level == 2 ? c.masteredStreak() : c.signStreak(), Math.max(0, streak));
        return isFinite(chance) ? Math.max(0.0D, Math.min(0.95D, chance)) : 0.0D;
    }

    /** The ki cost of a dodge: a share of the player's max ki, at least 1. */
    public static float kiCost(int level, float maxKi, Dodge c) {
        if (c == null || maxKi <= 0.0F) return 0.0F;
        double share = level == 2 ? c.masteredKi() : c.signKi();
        if (!(share > 0.0D)) return 0.0F;
        return (float) Math.max(1.0D, maxKi * share);
    }

    /** Whether an incoming attack is readable by the instinct (the dodge gate). */
    public static boolean readable(boolean basicMelee, boolean kiBlast, boolean minor,
            String technique, boolean giantBall, boolean kiBlasts) {
        if (basicMelee) return true;
        return kiBlasts && kiBlast && minor && (technique == null || technique.isEmpty()) && !giantBall;
    }

    private static boolean isFinite(double v) {
        return Double.isFinite(v);
    }

    /** The dodge tuning (Sparking's Dodge config): spans, factors and ki shares. */
    public record Dodge(double signMin, double signMax, double masteredMin, double masteredMax,
            double whisPerLesson, double pvp, double signStreak, double masteredStreak,
            double signKi, double masteredKi) {
    }

    /** A point in the attack geometry (Sparking's P). */
    public record P(double x, double y, double z) {
        public P minus(P o) {
            return new P(x - o.x, y - o.y, z - o.z);
        }

        public P plus(P o) {
            return new P(x + o.x, y + o.y, z + o.z);
        }

        public P scale(double s) {
            return new P(x * s, y * s, z * s);
        }

        public double dot(P o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public double length() {
            return Math.sqrt(dot(this));
        }

        public double distanceTo(P o) {
            return minus(o).length();
        }
    }

    /** One telegraphed attack: thrust (line), whirl (radius), volley (ring + gap), great (blast). */
    public record Attack(int kind, P origin, P spot, int gap) {
        public boolean hits(P body) {
            if (body == null || !finite(body)) return true;
            return switch (kind) {
                case THRUST -> {
                    P axis = spot.minus(origin);
                    double reach = axis.length();
                    if (reach < 1.0E-6D) {
                        yield body.minus(origin).length() <= THRUST_RADIUS;
                    }
                    P dir = axis.scale(1.0D / reach);
                    double along = Math.max(0.0D, Math.min(reach + 4.0D, body.minus(origin).dot(dir)));
                    yield body.minus(origin.plus(dir.scale(along))).length() <= THRUST_RADIUS;
                }
                case WHIRL -> body.minus(spot).length() <= WHIRL_RADIUS;
                case GREAT -> body.minus(spot).length() <= GREAT_RADIUS;
                case VOLLEY -> {
                    for (P centre : volley(spot, gap)) {
                        if (body.minus(centre).length() <= VOLLEY_RADIUS) yield true;
                    }
                    yield false;
                }
                default -> true;
            };
        }
    }

    /** The volley ring: the impact centre plus six ring points, one slot open. */
    public static java.util.List<P> volley(P spot, int gap) {
        java.util.ArrayList<P> out = new java.util.ArrayList<>();
        out.add(spot);
        for (int i = 0; i < VOLLEY_SLOTS; i++) {
            if (i == Math.floorMod(gap, VOLLEY_SLOTS)) continue;
            double a = Math.PI * 2.0D * i / VOLLEY_SLOTS;
            out.add(new P(spot.x + Math.cos(a) * VOLLEY_RING, spot.y, spot.z + Math.sin(a) * VOLLEY_RING));
        }
        return out;
    }

    /** The one safe slot of a volley ring. */
    public static P gapPoint(P spot, int gap) {
        double a = Math.PI * 2.0D * Math.floorMod(gap, VOLLEY_SLOTS) / VOLLEY_SLOTS;
        return new P(spot.x + Math.cos(a) * VOLLEY_RING, spot.y, spot.z + Math.sin(a) * VOLLEY_RING);
    }

    private static boolean finite(P p) {
        return Double.isFinite(p.x()) && Double.isFinite(p.y()) && Double.isFinite(p.z());
    }

    /**
     * A combo plan: sections of combos, each combo a queue of 1-3 strikes with
     * a per-section wind-up span; the mastered plan opens counter windows.
     */
    public record Plan(int sections, int combos, int minLength, int maxLength, int windupFirst,
            int windupLast, boolean counters) {
        public int windup(int section) {
            if (sections <= 1) return tell(windupFirst);
            int s = Math.max(0, Math.min(sections - 1, section));
            return tell(Math.round(windupFirst + (windupLast - windupFirst) * s / (float) (sections - 1)));
        }

        /** A combo counts when it landed unhurt (no-counter plans) or was countered. */
        public boolean counted(boolean hit, boolean countered) {
            return counters ? countered : !hit;
        }
    }

    /** Never below 30 ticks (1.5 s) - the org-wide reaction floor. */
    public static int tell(int ticks) {
        return Math.max(30, ticks);
    }
}
