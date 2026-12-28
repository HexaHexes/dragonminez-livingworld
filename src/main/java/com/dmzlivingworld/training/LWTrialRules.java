package com.dmzlivingworld.training;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure decision math for the master trials (issue #16 T7), re-implemented from
 * Sparking's {@code MasterTrials}/{@code FormPathRules}/{@code TrainingPatterns}
 * on Living World's own surface. A trial converts a DMZ skill level from
 * purchasable into earned: an offer table picks what a teacher offers a race, a
 * per-kind needs row gates the start, one of the mechanical families runs the
 * body, and a win grants the skill level. Run state stays memory-only (crash
 * loses the trial, Sparking parity); this class only answers questions so the
 * whole offer table, every pass threshold and the stage ladders are unit
 * testable without a Minecraft bootstrap. The release-control ladder is the
 * T5 engine's ({@link LWGodKiRules} constants), not a copy.
 */
public final class LWTrialRules {
    /** The fourteen trial kinds in Sparking's offer-table order. */
    public enum Kind {
        BEAST, GOLDEN, BLACK, MAJUUB, SSJ5, LB, POTENTIAL,
        CELL_NAMEK, CELL_FROST, XFACTOR3, XFACTOR4, BLADE, KIBITO, SUPER17
    }

    /** The mechanical body a kind runs (audit section 2.4). */
    public enum Family {
        EDGE, BLADE, STANCE, ABSORB, CONTROL, INSTANT, RITUAL
    }

    // ---------------------------------------------------------- constants

    /** Edge bouts: hits and edge hits (health at or below half our own). */
    public static final int BEAST_HITS = 15;
    public static final int BEAST_EDGE_HITS = 6;
    public static final int SSJ5_HITS = 20;
    public static final int SSJ5_EDGE_HITS = 8;
    public static final int BLADE_HITS = 12;
    /** An edge hit is a strike taken while our own health is at or below half. */
    public static final double EDGE_HEALTH_FRACTION = 0.5D;
    /** Ticks between two counted hits, and the trial clock (4 minutes). */
    public static final int HIT_DEBOUNCE_TICKS = 10;
    public static final int TRIAL_CLOCK_TICKS = 4800;

    /** Stance dance (MAJUUB): stance lengths, telegraph, budgets and floors. */
    public static final int STANCE_GUARD_TICKS = 60;
    public static final int STANCE_OPEN_TICKS = 80;
    public static final int STANCE_COUNTER_TICKS = 50;
    public static final int STANCE_TELEGRAPH_TICKS = 40;
    public static final int MAJUUB_OPENINGS = 8;
    public static final int MAJUUB_ERRORS = 3;
    public static final double MAJUUB_KI_FLOOR = 0.2D;
    public static final double MAJUUB_REFLECT_FRACTION = 0.12D;
    public static final int MAJUUB_LEVEL = 3;
    public static final int MAJUUB_MASTERY = 50;

    /** Absorb trials: the floor the opponent cannot be hit below, the reach,
     * the crouch-contact hold in ticks and the per-tick step. */
    public static final double ABSORB_AT = 0.15D;
    public static final double ABSORB_REACH_SQ = 4.0D * 4.0D;
    public static final int ABSORB_HOLD_TICKS = 40;
    public static final int ABSORB_STEP_TICKS = 5;

    /** Mastery gates reused across kinds (Sparking's MASTERED and GURU values). */
    public static final int MASTERED = 50;
    public static final int GURU_POTENTIAL = 11;

    /** Entry windows: the dialogue window, the start re-check and the control leash. */
    public static final int WINDOW_DISTANCE = 36;
    public static final int START_DISTANCE = 100;
    public static final int CONTROL_LEASH = 144;

    /** Menu refresh cadence (ticks) while the trial window is open. */
    public static final int REFRESH_TICKS = 20;

    private LWTrialRules() {}

    /** Teacher and race keys are lower-case ids; blank reads as unknown. */
    private static String norm(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------- offer table

    /**
     * What a teacher offers a race (audit table 2.1). Unknown races get an
     * empty list; zamasu offers the blade to every race.
     */
    public static List<Kind> kinds(String teacher, String race) {
        String t = norm(teacher);
        String r = norm(race);
        if (t.isEmpty()) return List.of();
        return switch (t) {
            case "gohan" -> "saiyan".equals(r) ? List.of(Kind.BEAST) : List.of();
            case "frieza" -> "frostdemon".equals(r)
                    ? List.of(Kind.GOLDEN, Kind.BLACK) : List.of();
            case "goku" -> {
                if ("saiyan".equals(r)) yield List.of(Kind.LB, Kind.SSJ5);
                if ("human".equals(r)) yield List.of(Kind.MAJUUB);
                yield List.of();
            }
            case "oldkai" -> {
                if ("namekian".equals(r)) yield List.of(Kind.POTENTIAL);
                if ("glind".equals(r)) yield List.of(Kind.KIBITO);
                yield List.of();
            }
            case "gero" -> "human".equals(r) ? List.of(Kind.SUPER17) : List.of();
            case "cell" -> "bioandroid".equals(r)
                    ? List.of(Kind.CELL_NAMEK, Kind.CELL_FROST) : List.of();
            case "broly" -> "saiyan".equals(r)
                    ? List.of(Kind.XFACTOR3, Kind.XFACTOR4) : List.of();
            case "zamasu" -> r.isEmpty() ? List.of() : List.of(Kind.BLADE);
            default -> List.of();
        };
    }

    /** The menu group a kind files under (the lang suffix after {@code trial.group.}). */
    public static String group(Kind kind) {
        return switch (kind) {
            case BEAST, POTENTIAL -> "potential";
            case GOLDEN, BLACK -> "frost";
            case MAJUUB -> "majuub";
            case SSJ5, LB -> "limit";
            case CELL_NAMEK -> "sample_namek";
            case CELL_FROST -> "sample_frost";
            case XFACTOR3, XFACTOR4 -> "xfactor";
            case BLADE -> "divine_blade";
            case KIBITO -> "kaioshin";
            case SUPER17 -> "android";
        };
    }

    /** The mechanical body a kind runs. */
    public static Family family(Kind kind) {
        return switch (kind) {
            case BEAST, POTENTIAL, XFACTOR3, XFACTOR4, SSJ5 -> Family.EDGE;
            case BLADE -> Family.BLADE;
            case MAJUUB -> Family.STANCE;
            case CELL_NAMEK, CELL_FROST, SUPER17 -> Family.ABSORB;
            case GOLDEN, BLACK -> Family.CONTROL;
            case KIBITO -> Family.INSTANT;
            case LB -> Family.RITUAL;
        };
    }

    /** True when the kind fights in a sanctioned spar (control/instant/ritual do not). */
    public static boolean sparring(Kind kind) {
        Family f = family(kind);
        return f == Family.EDGE || f == Family.BLADE || f == Family.STANCE
                || f == Family.ABSORB;
    }

    // ---------------------------------------------------------- purchase gate

    /**
     * The first level of a trial skill that can only be earned at a master's
     * side, or 0 when every level of the skill is buyable (T7g). Everything the
     * trials grant is earned-only from its first level; {@code superforms} is
     * the one split skill - buyable up to the SSJ4 Full Power ceiling, earned
     * beyond it by the limit breaker.
     */
    public static int earnedFrom(String skill) {
        return switch (skill == null ? "" : skill.toLowerCase(Locale.ROOT)) {
            case "beastforms", "frostgodforms", "dmzsparking_af", "divineblade",
                    "majuubstyle", "godforms", "hellfusion", "piccolobiodata",
                    "friezabiodata" -> 1;
            case "legendaryforms" -> 4;
            case "superforms" -> LIMIT_BREAKER_FP_LEVEL + 1;
            default -> 0;
        };
    }

    /**
     * True when buying this skill's next level would skip a trial: the next
     * level is earned-only. Purchases below the earned boundary stay legal.
     */
    public static boolean purchaseSkipsTrial(String skill, int currentLevel) {
        int earnedFrom = earnedFrom(skill);
        return earnedFrom > 0 && currentLevel + 1 >= earnedFrom;
    }

    // ---------------------------------------------------------- stages

    /** The hell-fusion stage a level maps to: 0 -> 1, 1 -> 2, 2 -> 3, 3+ -> done (0). */
    public static int hellStage(int hellfusionLevel) {
        if (hellfusionLevel <= 0) return 1;
        if (hellfusionLevel >= 3) return 0;
        return hellfusionLevel + 1;
    }

    /** The bio-sample stage a level maps to: 0 -> 1, 1 -> 2, 2+ -> done (0). */
    public static int sampleStage(int biodataLevel) {
        if (biodataLevel <= 0) return 1;
        if (biodataLevel >= 2) return 0;
        return 2;
    }

    /** The frost target a level maps to: 1 -> golden, 2 -> black. */
    public static int frostTarget(int frostgodformsLevel) {
        return frostgodformsLevel + 1;
    }

    /** The wiki/menu page a kind presents at a stage ({@code kind} or {@code kind.stage}). */
    public static String page(Kind kind, int stage) {
        return stage > 0 ? kind.name().toLowerCase(Locale.ROOT) + "." + stage
                : kind.name().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------- grants

    /** The skill a win grants: the DMZ skill id and the level it reaches. */
    public record Grant(String skill, int level) {}

    /** The grant a kind pays at a stage (stage 0 for the single-stage kinds). */
    public static Grant grant(Kind kind, int stage) {
        return switch (kind) {
            case BEAST -> new Grant("beastforms", 1);
            case GOLDEN -> new Grant("frostgodforms", 1);
            case BLACK -> new Grant("frostgodforms", 2);
            case MAJUUB -> new Grant("majuubstyle", 1);
            case SSJ5 -> new Grant("dmzsparking_af", 1);
            case POTENTIAL -> new Grant("godforms", 1);
            case CELL_NAMEK -> new Grant("piccolobiodata", stage);
            case CELL_FROST -> new Grant("friezabiodata", stage);
            case XFACTOR3 -> new Grant("legendaryforms", 4);
            case XFACTOR4 -> new Grant("legendaryforms", 5);
            case BLADE -> new Grant("divineblade", 1);
            case KIBITO -> new Grant("godforms", 2);
            case SUPER17 -> new Grant("hellfusion", stage);
            case LB -> new Grant("superforms", LIMIT_BREAKER_FP_LEVEL + 1);
        };
    }

    /** The supersaiyan4fp unlock level the LB trial builds on (Overhaul profile: 8). */
    public static final int LIMIT_BREAKER_FP_LEVEL = 9;

    /** The stance a kind demands while the trial runs, or null when free-form. */
    public record Stance(String group, String form, int minMastery) {}

    public static Stance requiredStance(Kind kind) {
        return switch (kind) {
            case GOLDEN -> new Stance("evolutionforms", null, MASTERED);
            case BLACK -> new Stance("frostgodforms", "golden", MASTERED);
            case SSJ5 -> new Stance("oozaru", "supersaiyan4lb", 100);
            case LB -> new Stance("oozaru", "supersaiyan4fp", 100);
            case XFACTOR3 -> new Stance("legendaryforms", "ssjfullpower", 100);
            case XFACTOR4 -> new Stance("legendaryforms", "ssjlegendary3", 100);
            default -> null;
        };
    }

    /** The DMZ form lock each kind rides for its menu row ({@code group:form}). */
    public static String nativeLock(Kind kind) {
        return switch (kind) {
            case BEAST -> "saiyan/beastforms:beast";
            case GOLDEN -> "frostgodforms:golden";
            case BLACK -> "frostgodforms:black";
            case MAJUUB -> "superforms/majuubstyle";
            case SSJ5 -> "dmzsparking_af:ssj5";
            case KIBITO -> "kaioshinforms:kibitokai";
            default -> null;
        };
    }

    // ---------------------------------------------------------- bodies

    /** An edge bout's pass: the hit floor, the edge floor, no edge without a hit. */
    public static boolean edgePassed(Kind kind, int hits, int edgeHits) {
        if (kind == Kind.BEAST) return hits >= BEAST_HITS && edgeHits >= BEAST_EDGE_HITS
                && edgeHits <= hits;
        if (kind == Kind.SSJ5) return hits >= SSJ5_HITS && edgeHits >= SSJ5_EDGE_HITS
                && edgeHits <= hits;
        return false;
    }

    /** The stance-dance pass: eight punished openings inside the error budget. */
    public static boolean stancePassed(int openings, int errors) {
        return openings >= MAJUUB_OPENINGS && errors <= MAJUUB_ERRORS;
    }

    // ------------------------------------------------- stance dance (T7d)

    /** The three Uub stances and what a hit against each one does. */
    public static final int STANCE_GUARD = 0;
    public static final int STANCE_OPEN = 1;
    public static final int STANCE_COUNTER = 2;
    public static final int OUTCOME_COUNTS = 0;
    public static final int OUTCOME_BLOCKED = 1;
    public static final int OUTCOME_COUNTERED = 2;

    /** What striking the opponent in this stance does (Sparking's outcome). */
    public static int stanceOutcome(int stance) {
        return stance == STANCE_OPEN ? OUTCOME_COUNTS
                : stance == STANCE_COUNTER ? OUTCOME_COUNTERED : OUTCOME_BLOCKED;
    }

    /**
     * The next stance after one ends: guard breaks to open or counter, counter
     * always reopens, open returns to guard or counter (Sparking's nextStance,
     * the roll being the opponent's random draw).
     */
    public static int nextStance(int previous, double roll) {
        return switch (previous) {
            case STANCE_GUARD -> roll < 0.5 ? STANCE_OPEN : STANCE_COUNTER;
            case STANCE_COUNTER -> STANCE_OPEN;
            default -> roll < 0.5 ? STANCE_GUARD : STANCE_COUNTER;
        };
    }

    /** How long a stance holds: open 80, counter 50, guard 60 (audit 2.4b). */
    public static int stanceTicks(int stance) {
        return stance == STANCE_OPEN ? STANCE_OPEN_TICKS
                : stance == STANCE_COUNTER ? STANCE_COUNTER_TICKS : STANCE_GUARD_TICKS;
    }

    /** The reflected damage a countered strike costs (min 1, 12% of own max). */
    public static double stanceReflect(double maxHealth) {
        return Math.max(1.0D, maxHealth * MAJUUB_REFLECT_FRACTION);
    }

    /** The absorb pass: the crouch-contact hold completed. */
    public static boolean absorbPassed(int absorbed) {
        return absorbed >= ABSORB_HOLD_TICKS;
    }

    /** Progress one 5-t contact step adds toward the hold (clamped at the hold). */
    public static int absorbStep(int absorbed) {
        return Math.min(ABSORB_HOLD_TICKS, absorbed + ABSORB_STEP_TICKS);
    }

    /** The health floor absorb opponents cannot be hit below. */
    public static double absorbFloor(double maxHealth) {
        return maxHealth * ABSORB_AT;
    }

    // ---------------------------------------------------------- needs

    /** The per-kind needs row, evaluated against a pure stats view. */
    public interface Stats {
        int skill(String id);

        int mastery(String group, String form);

        boolean questDone(String questId);

        String race();

        boolean hasTail();

        boolean hasDivineKi();

        boolean androidUpgraded();

        /** The player's active form id within its stack group ("" when none). */
        String activeForm();
    }

    /** One missing-need line: the lang key suffix and whether it reads as a gate. */
    public record Need(String key) {}

    /** Sparking's legacy quest ids, kept as fallbacks for older saves. */
    private static final Map<String, String> LEGACY = Map.of(
            "dmzsparking_s6_broly:5", "movies_saga:105",
            "dmzsparking_s4_black:12", "black_saga:12",
            "dmzsparking_s7_superhero:5", "movies_saga:109",
            "dmzsparking_s2_rof:8", "rof_saga:7");

    /** A quest check with the legacy-id fallback (audit section 2.2). */
    public static boolean questDone(Stats stats, String questId) {
        return stats.questDone(questId) || stats.questDone(LEGACY.getOrDefault(questId, ""));
    }

    /** The per-kind needs beyond the shared gates, quoted from Sparking's needs(). */
    public static List<Need> kindNeeds(Kind kind) {
        return switch (kind) {
            case BEAST -> List.of(new Need("race_saiyan"), new Need("guru_potential"),
                    new Need("beast_ultimate"), new Need("beast_not_earned"));
            case GOLDEN -> List.of(new Need("frost_golden_target"),
                    new Need("frost_golden_stance"), new Need("frost_golden_not_earned"));
            case BLACK -> List.of(new Need("frost_black_target"),
                    new Need("frost_black_stance"), new Need("frost_black_not_earned"));
            case MAJUUB -> List.of(new Need("race_human_plain"), new Need("gt_majuub_done"),
                    new Need("majuub_superforms"), new Need("majuub_not_earned"),
                    new Need("majuub_stance"));
            case SSJ5 -> List.of(new Need("race_saiyan"), new Need("tail"),
                    new Need("ssj5_mastery"), new Need("gt_saga_done"),
                    new Need("ssj5_not_earned"), new Need("ssj5_stance"));
            case LB -> List.of(new Need("race_saiyan"), new Need("tail"),
                    new Need("lb_superforms"), new Need("lb_fp_mastery"),
                    new Need("lb_story"), new Need("lb_stance"));
            case POTENTIAL -> List.of(new Need("race_namekian"), new Need("guru_potential"),
                    new Need("potential_supernamekian"), new Need("buu_saga_done"),
                    new Need("potential_not_earned"));
            case CELL_NAMEK, CELL_FROST -> List.of(new Need("race_bioandroid"),
                    new Need("sample_next"), new Need("sample_mastery"),
                    new Need("sample_story"));
            case XFACTOR3 -> List.of(new Need("race_saiyan"), new Need("xf3_forms"),
                    new Need("xf3_mastery"), new Need("xf3_story"),
                    new Need("xf3_stance"));
            case XFACTOR4 -> List.of(new Need("race_saiyan"), new Need("xf4_forms"),
                    new Need("xf4_mastery"), new Need("tail"), new Need("gt_saga_done"),
                    new Need("xf4_stance"));
            case BLADE -> List.of(new Need("divine_ki"), new Need("kimanipulation"),
                    new Need("blade_not_earned"), new Need("blade_drawn"));
            case KIBITO -> List.of(new Need("race_glind"), new Need("kibito_godforms"),
                    new Need("kibito_mastery"), new Need("buu_saga_done"),
                    new Need("kibito_not_earned"));
            case SUPER17 -> List.of(new Need("race_human_android"),
                    new Need("super17_next"), new Need("super17_mastery"),
                    new Need("super17_story"));
        };
    }

    /**
     * Which per-kind needs are unmet, as the lang suffixes under
     * {@code trial.need.}. The shared gates (character, ki control, release,
     * survival, fusion, standing, busy, teacher) stay with the manager - they
     * are the T5 gate row, not trial data.
     */
    public static List<Need> unmet(Kind kind, int stage, Stats stats) {
        List<Need> unmet = new java.util.ArrayList<>();
        for (Need need : kindNeeds(kind)) {
            if (!met(kind, stage, need, stats)) unmet.add(need);
        }
        return List.copyOf(unmet);
    }

    private static boolean met(Kind kind, int stage, Need need, Stats stats) {
        String k = need.key();
        return switch (k) {
            case "race_saiyan" -> "saiyan".equals(stats.race());
            case "race_human_plain" -> "human".equals(stats.race()) && !stats.androidUpgraded();
            case "race_human_android" -> "human".equals(stats.race()) && stats.androidUpgraded();
            case "race_namekian" -> "namekian".equals(stats.race());
            case "race_glind" -> "glind".equals(stats.race());
            case "race_bioandroid" -> "bioandroid".equals(stats.race());
            case "tail" -> stats.hasTail();
            case "divine_ki" -> stats.hasDivineKi() || "glind".equals(stats.race());
            case "guru_potential" -> stats.skill("potentialunlock") >= GURU_POTENTIAL;
            case "beast_ultimate" -> stats.mastery("saiyan", "ultimate") >= 1;
            case "kimanipulation" -> stats.skill("kimanipulation") >= 1;
            case "blade_not_earned" -> stats.skill("divineblade") < 1;
            case "blade_drawn" -> true; // the drawn check is world state, not stats
            case "beast_not_earned" -> stats.skill("beastforms") < 1;
            case "frost_golden_target" -> frostTarget(stats.skill("frostgodforms")) == 1;
            case "frost_black_target" -> frostTarget(stats.skill("frostgodforms")) == 2;
            case "frost_golden_not_earned" -> stats.skill("frostgodforms") < 1;
            case "frost_black_not_earned" -> stats.skill("frostgodforms") < 2;
            case "frost_golden_stance" -> stats.mastery("evolutionforms", activeForm(stats)) >= MASTERED;
            case "frost_black_stance" -> stats.mastery("frostgodforms", "golden") >= MASTERED;
            case "gt_majuub_done" -> questDone(stats, "gt_saga:17");
            case "gt_saga_done" -> questDone(stats, "gt_saga");
            case "buu_saga_done" -> questDone(stats, "buu_saga");
            case "majuub_superforms" -> stats.skill("superforms") >= MAJUUB_LEVEL
                    && stats.mastery("superforms", activeForm(stats)) >= MAJUUB_MASTERY;
            case "majuub_not_earned" -> stats.skill("majuubstyle") < 1;
            case "majuub_stance" -> stats.skill("superforms") >= MAJUUB_LEVEL;
            case "ssj5_mastery" -> stats.mastery("oozaru", "supersaiyan4lb") >= 100;
            case "ssj5_not_earned" -> stats.skill("dmzsparking_af") < 1;
            case "ssj5_stance", "lb_stance", "xf3_stance", "xf4_stance" ->
                    stanceMet(kind, stats);
            case "lb_superforms" -> stats.skill("superforms") >= LIMIT_BREAKER_FP_LEVEL;
            case "lb_fp_mastery" -> stats.mastery("oozaru", "supersaiyan4fp") >= 100
                    || stats.mastery("supersaiyan", "supersaiyan4fp") >= 100;
            case "lb_story" -> questDone(stats, "dmzsparking_s5_top:35");
            case "potential_supernamekian" -> stats.mastery("superforms", "supernamekian") >= 100;
            case "potential_not_earned" -> stats.skill("godforms") < 1;
            case "xf3_forms" -> stats.skill("legendaryforms") == 3;
            case "xf3_mastery" -> stats.mastery("legendaryforms", "ssjfullpower") >= 100;
            case "xf3_story" -> questDone(stats, "dmzsparking_s6_broly:5");
            case "xf4_forms" -> stats.skill("legendaryforms") == 4;
            case "xf4_mastery" -> stats.mastery("legendaryforms", "ssjlegendary3") >= 100;
            case "sample_next" -> sampleNext(kind, stats);
            case "sample_mastery" -> sampleMastery(kind, stage, stats);
            case "sample_story" -> sampleStory(kind, stage, stats);
            case "kibito_godforms" -> stats.skill("godforms") >= 1;
            case "kibito_mastery" -> stats.mastery("kaioshinforms", "consecrated") >= MASTERED;
            case "kibito_not_earned" -> stats.skill("godforms") < 2;
            case "super17_next" -> hellStage(stats.skill("hellfusion")) > 0;
            case "super17_mastery" -> super17Mastery(stage, stats);
            case "super17_story" -> super17Story(stage, stats);
            default -> true;
        };
    }

    /** The active form id straight from the stats view ("" when untransformed). */
    private static String activeForm(Stats stats) {
        return stats.activeForm();
    }

    private static boolean stanceMet(Kind kind, Stats stats) {
        Stance stance = requiredStance(kind);
        if (stance == null) return true;
        String form = stance.form() == null ? activeForm(stats) : stance.form();
        return stats.mastery(stance.group(), form) >= stance.minMastery();
    }

    private static boolean sampleNext(Kind kind, Stats stats) {
        String skill = kind == Kind.CELL_NAMEK ? "piccolobiodata" : "friezabiodata";
        return sampleStage(stats.skill(skill)) > 0;
    }

    private static boolean sampleMastery(Kind kind, int stage, Stats stats) {
        if (kind == Kind.CELL_NAMEK) {
            return stage == 1
                    ? stats.mastery("bioevolution", "ultraperfect") >= 100
                    : stats.mastery("orangebioandroid", activeForm(stats)) >= 100;
        }
        return stage == 1
                ? stats.mastery("bioevolution", "ultraperfect") >= 100
                : stats.mastery("goldenbioandroid", activeForm(stats)) >= 100;
    }

    private static boolean sampleStory(Kind kind, int stage, Stats stats) {
        if (kind == Kind.CELL_NAMEK) {
            return stage == 1 ? questDone(stats, "buu_saga")
                    : questDone(stats, "dmzsparking_s7_superhero:5");
        }
        // Frost: stage 1 rides the RoF saga, stage 2 the quest inside it.
        return stage == 1 ? questDone(stats, "dmzsparking_s2_rof")
                : questDone(stats, "dmzsparking_s2_rof:8");
    }

    private static boolean super17Mastery(int stage, Stats stats) {
        if (stage == 1) return stats.skill("androidforms") >= 2
                && stats.mastery("fusedandroid", activeForm(stats)) >= 50;
        if (stage == 2) return stats.mastery("hellfusion", "hellfusion1") >= 50;
        return stats.mastery("hellfusion", "hellfusion2") >= 50;
    }

    private static boolean super17Story(int stage, Stats stats) {
        if (stage == 1) return questDone(stats, "gt_saga:30");
        if (stage == 2) return questDone(stats, "dmzsparking_s4_black:12");
        return questDone(stats, "dmzsparking_s5_top:35");
    }
}
