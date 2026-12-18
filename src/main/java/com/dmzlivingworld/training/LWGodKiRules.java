package com.dmzlivingworld.training;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure decision math for the god ki acquisition program (issue #16 T5). Every rule here
 * mirrors Sparking's DivineTrainingRules mechanics re-implemented on Living World's own
 * surface: the Whis drill ladder, the completion mask, prerequisite chains, release control
 * windows and mistake-budget scoring. Server code owns all world mutation; this class only
 * answers questions so the whole ladder is unit testable without a Minecraft bootstrap.
 */
public final class LWGodKiRules {
    /** Module ids in the order the training menu presents them. */
    public static final int CONTAIN = 0;
    public static final int MOVE = 1;
    public static final int REACT = 2;
    public static final int EXAM = 3;
    public static final int FORM = 4;
    public static final int APPLICATION = 5;
    public static final int INSTINCT = 6;
    public static final int TARGETS = 7;
    public static final int MEDITATE = 8;
    public static final int HEAVY = 9;
    public static final int TEA = 10;
    public static final int ERRAND = 11;

    /**
     * Menu row order: drills in ladder order, chores always open, exam after the four drills.
     * Package-private because the array itself is mutable (spotbugs MS_PKGPROTECT).
     */
    static final int[] ORDER = {
            CONTAIN, MOVE, MEDITATE, REACT, TEA, TARGETS, EXAM, FORM, APPLICATION, HEAVY, ERRAND
    };

    /** Release targets for the contain drill and the move drill (Sparking parity). */
    static final int[] RELEASES = {20, 45, 30, 60, 25, 50, 35, 20};
    static final int[] MOVE_RELEASES = {40, 60, 30, 50, 45, 25, 55, 35};

    /** Release window tuning - Sparking's training.toml defaults, held as audit-exact constants. */
    public static final int RELEASE_TOLERANCE = 6;
    public static final int RELEASE_REACTION = 30;
    public static final int RELEASE_GRACE = 40;
    public static final int RELEASE_HOLD = 60;

    /** Walk-away distance for a running exercise (24 blocks, Sparking parity). */
    public static final double AWAY_DISTANCE_SQ = 576.0D;

    // T5b: move/react/meditation tuning - Sparking's training.toml defaults, audit-exact.
    /** Signal reaction windows shrink from the first cue to the last one (ticks). */
    public static final int SIGNAL_FIRST = 40;
    public static final int SIGNAL_LAST = 30;
    /** Ticks before the master issues his first cue and between cues. */
    public static final int SIGNAL_PAUSE = 20;
    /** Ticks the stand-still cue recalibrates the player's position. */
    public static final int SIGNAL_RECALIBRATE = 5;
    /** Run-drill reach (1.5 blocks), hold steps, slow timeout (Sparking parity). */
    public static final double MOVE_REACH_SQ = 2.25D;
    public static final int MOVE_HOLD_STEPS = 2;
    public static final int MOVE_SLOW_TICKS = 140;
    /** Ticks to sit down before the meditation lesson gives up. */
    public static final int MEDITATION_SIT_WAIT = 400;
    /** Meditation lengths: 120 s light, 300 s under gravity (Sparking parity). */
    public static final int MEDITATION_TICKS = 2400;
    public static final int HEAVY_TICKS = 6000;
    /** Gravity during the move drill and the three heavy-meditation stages. */
    public static final double RUN_GRAVITY = 3.0D;
    static final double[] MEDITATION_GRAVITY = {2.0D, 5.0D, 10.0D};
    /** A surge pushes the release 20 points off the calm value, energy floor for heavy. */
    public static final int SURGE_STEP = 20;
    public static final float HEAVY_ENERGY_FLOOR = 0.15F;
    /** Control-point ring radii and cross directions around the proctor (Sparking parity). */
    static final int[] CONTROL_RADII = {4, 6, 8, 10};
    static final int[][] CONTROL_DIRECTIONS = {{6, 0}, {0, 6}, {-6, 0}, {0, -6}};

    /**
     * LW gate keys. Sparking's {@code req.origin} (prologue state) and {@code req.no_queue}
     * (Guard queue) have no Living World subject and are dropped as documented adaptations.
     */
    static final String[] GATES = {
            "req.created", "req.kicontrol", "req.max_release", "req.survival",
            "req.unfused", "req.standing", "req.no_fight", "req.teacher"
    };

    /** Instinct combo wind-up spans: the first strikes and the fastest. */
    public static final int WINDUP_FIRST = 40;
    public static final int WINDUP_LAST = 30;

    private LWGodKiRules() {}

    /** Completion bit for a module; modules without a bit (exam/form/instinct) return 0. */
    public static int bit(int module) {
        return switch (module) {
            case CONTAIN -> 1;
            case MOVE -> 2;
            case REACT -> 4;
            case TARGETS -> 8;
            case MEDITATE -> 16;
            case HEAVY -> 32;
            case TEA -> 64;
            case ERRAND -> 128;
            default -> 0;
        };
    }

    public static boolean has(int mask, int module) {
        int bit = bit(module);
        return bit != 0 && (mask & bit) == bit;
    }

    /** Stable record key for a module: best-score tag and language row share it. */
    public static String key(int module) {
        return switch (module) {
            case CONTAIN -> "contain";
            case MOVE -> "move";
            case REACT -> "react";
            case TARGETS -> "targets";
            case EXAM -> "exam";
            case FORM -> "form";
            case APPLICATION -> "application";
            case MEDITATE -> "meditate";
            case HEAVY -> "heavy";
            case TEA -> "tea";
            case ERRAND -> "errand";
            default -> "";
        };
    }

    public static boolean mayStart(int module, int mask, boolean divine, boolean application) {
        return mayStart(module, mask, divine, application, false);
    }

    /** The drill ladder: each step opens on the previous drill, the exam on all four. */
    public static boolean mayStart(int module, int mask, boolean divine, boolean application,
            boolean dodged) {
        return switch (module) {
            case CONTAIN, TEA, ERRAND -> true;
            case MOVE, MEDITATE -> divine || has(mask, CONTAIN);
            case REACT -> divine || has(mask, MOVE);
            case TARGETS -> divine || has(mask, REACT);
            case EXAM -> divine || (mask & 0xF) == 15;
            case FORM -> divine;
            case APPLICATION -> divine && !application;
            case HEAVY -> has(mask, MEDITATE) && dodged;
            default -> false;
        };
    }

    /** Language key explaining why a module may not start; empty when it may. */
    public static String missing(int module, int mask, boolean divine, boolean application,
            boolean dodged) {
        if (mayStart(module, mask, divine, application, dodged)) {
            return "";
        }
        return switch (module) {
            case MOVE, MEDITATE -> "need.w0";
            case REACT -> "need.w1";
            case TARGETS -> "need.w2";
            case EXAM -> "need.drills";
            case FORM -> "need.divine";
            case APPLICATION -> divine ? "need.done" : "need.divine";
            case HEAVY -> has(mask, MEDITATE) ? "need.ui1" : "need.m1";
            default -> "need.none";
        };
    }

    /** Requirement lines for one menu row, in display order. */
    public static Map<String, Boolean> prerequisites(int module, int mask, boolean divine,
            boolean application, boolean dodged) {
        LinkedHashMap<String, Boolean> out = new LinkedHashMap<>();
        switch (module) {
            case MOVE, MEDITATE -> out.put("req.w0", divine || has(mask, CONTAIN));
            case REACT -> out.put("req.w1", divine || has(mask, MOVE));
            case TARGETS -> out.put("req.w2", divine || has(mask, REACT));
            case EXAM -> {
                out.put("req.w0", divine || has(mask, CONTAIN));
                out.put("req.w1", divine || has(mask, MOVE));
                out.put("req.w2", divine || has(mask, REACT));
                out.put("req.w3", divine || has(mask, TARGETS));
            }
            case FORM -> out.put("req.divine", divine);
            case APPLICATION -> {
                out.put("req.divine", divine);
                out.put("req.not_learned", !application);
            }
            case HEAVY -> {
                out.put("req.m1", has(mask, MEDITATE));
                out.put("req.ui1", dodged);
            }
            default -> { }
        }
        return out;
    }

    /** Release is controlled when the player is in base form, grounded and inside tolerance. */
    public static boolean controlled(double release, double target, boolean base, boolean grounded) {
        return controlled(release, target, base, grounded, RELEASE_TOLERANCE);
    }

    public static boolean controlled(double release, double target, boolean base, boolean grounded,
            int tolerance) {
        return base && grounded && Double.isFinite(release)
                && Math.abs(release - target) <= (double) tolerance;
    }

    /** Ticks the player gets to settle onto a new release target before mistakes count. */
    public static int settle(double release, int target) {
        return settle(release, target, RELEASE_TOLERANCE, RELEASE_REACTION);
    }

    public static int settle(double release, int target, int tolerance, int reaction) {
        double far = Math.abs(release - (double) target) - (double) tolerance;
        return reaction + (Double.isFinite(far) && far > 0.0 ? 2 * (int) Math.ceil(far) : 0);
    }

    /** Score line: 100 with no mistakes, clamped at 0 once the budget is blown. */
    public static int score(int errors, int budget) {
        return Math.max(0, Math.min(100,
                100 - Math.max(0, errors) * 100 / (Math.max(0, budget) + 1)));
    }

    /** The exercise pauses when the proctor is gone or the player walks beyond 24 blocks. */
    public static boolean away(boolean teacherHere, double distanceSqr) {
        return !teacherHere || distanceSqr > AWAY_DISTANCE_SQ;
    }

    // ----------------------------------------------------------- T5b: signals

    /** Never below 30 ticks (1.5 s) - Sparking's tell(). */
    static int tell(int ticks) {
        return Math.max(30, ticks);
    }

    /**
     * Reaction window for cue {@code task}: linear from {@link #SIGNAL_FIRST} at the first
     * cue down to {@link #SIGNAL_LAST} at the last one, always at least 30 ticks.
     */
    public static int signalWindow(int task, int total) {
        return signalWindow(task, total, SIGNAL_FIRST, SIGNAL_LAST);
    }

    public static int signalWindow(int task, int total, int first, int last) {
        if (total <= 1) {
            return tell(first);
        }
        int index = Math.max(0, Math.min(total - 1, task));
        return tell(Math.round(first + (last - first) * index / (float) (total - 1)));
    }

    /**
     * Cue answers: 0 run 1.5 blocks anywhere, 1 hold still (moved &lt; 0.6), 2 strafe at
     * least 1.2 blocks across the master's line, 3 raise the release by 3 points.
     */
    public static boolean signalDone(int signal, double dx, double dz, double towardX,
            double towardZ, double releaseDelta) {
        if (!(Double.isFinite(dx) && Double.isFinite(dz) && Double.isFinite(releaseDelta))) {
            return false;
        }
        double moved = Math.sqrt(dx * dx + dz * dz);
        return switch (signal) {
            case 0 -> moved >= 1.5D;
            case 1 -> moved < 0.6D;
            case 2 -> {
                double norm = Math.sqrt(towardX * towardX + towardZ * towardZ);
                yield norm > 1.0E-6D
                        && Math.abs((dx * -towardZ + dz * towardX) / norm) >= 1.2D;
            }
            case 3 -> releaseDelta >= 3.0D;
            default -> false;
        };
    }

    /** Only the hold-still cue is failed by moving - the others simply do not answer yet. */
    public static boolean signalBroken(int signal, double dx, double dz) {
        return signal == 1 && Math.sqrt(dx * dx + dz * dz) >= 0.6D;
    }

    // -------------------------------------------------------- T5b: meditation

    /** Ticks until the next surge: 40+30 r light, 25+15 r heavy, seconds times 20. */
    public static int surgeGap(double roll, boolean heavy) {
        double r = Math.max(0.0D, Math.min(1.0D, roll));
        return (int) Math.round((heavy ? 25.0D + 15.0D * r : 40.0D + 30.0D * r) * 20.0D);
    }

    /** Heavy meditation stage 0-2 over the run: thirds of the progress. */
    public static int gravityStage(int progress, int total) {
        if (total <= 0 || progress <= 0) {
            return 0;
        }
        return Math.min(2, progress * 3 / total);
    }

    /** Progress only accrues while no surge is live. */
    public static int meditated(int progress, boolean surging) {
        return surging ? progress : progress + 5;
    }

    /** Gravity of a heavy-meditation stage, clamped to the configured table. */
    public static double meditationGravity(int stage) {
        if (MEDITATION_GRAVITY.length == 0) {
            return 1.0D;
        }
        int index = Math.max(0, Math.min(MEDITATION_GRAVITY.length - 1, stage));
        return MEDITATION_GRAVITY[index];
    }

    /** Total tick budget of a meditation lesson. */
    public static int meditationTotal(boolean heavy) {
        return heavy ? HEAVY_TICKS : MEDITATION_TICKS;
    }

    /** Tasks per module: contain follows the release table, react has the most cues. */
    public static int total(int module) {
        return switch (module) {
            case CONTAIN -> RELEASES.length;
            case MOVE -> 8;
            case REACT -> 14;
            case TARGETS -> 4;
            default -> 1;
        };
    }

    /** Mistake budget: react and targets are the tight drills, everything else allows three. */
    public static int budget(int module) {
        return module == REACT || module == TARGETS ? 2 : 3;
    }

    // ----------------------------------------------------------- T5c: exam and tea

    /**
     * Per-run totals that differ from the drill table: the tea chore is two steps (kettle,
     * serve) and its mistakes cannot end it, so it scores against a 99 budget.
     */
    public static int runTotal(int module) {
        return module == TEA ? 2 : total(module);
    }

    public static int runBudget(int module) {
        return module == TEA ? 99 : budget(module);
    }

    /** Exam drill totals per phase: contain 4, move 4, react 8 cues. */
    static final int[] EXAM_TOTALS = {4, 4, 8};

    public static int examTotal(int phase) {
        if (phase < 0 || phase >= EXAM_TOTALS.length) {
            return 1;
        }
        return EXAM_TOTALS[phase];
    }

    /** Tea: steady release target, kettle hold, spill and serve distances (Sparking parity). */
    public static final int TEA_RELEASE = 35;
    public static final int TEA_STEADY_TICKS = 100;
    public static final double TEA_SPILL_SQ = 1.69D;
    public static final double TEA_SERVE_SQ = 6.25D;

    public static int completed(int mask, int module, boolean success) {
        return success ? mask | bit(module) : mask;
    }

    /** A god ritual form counts as the first three drills (Sparking parity). */
    public static int ritualHeadStart(int mask) {
        return mask | 7;
    }

    /** Stored exam phase survives a failed phase but clears on a pass (T5c resume). */
    public static int resumePhase(int stored) {
        return stored > 0 && stored < 4 ? stored : 0;
    }

    public static int keptPhase(boolean passed, int phase) {
        return passed ? 0 : resumePhase(phase);
    }

    /** Builds the gate map in declaration order; a short array yields a partial map. */
    public static Map<String, Boolean> gates(boolean... met) {
        LinkedHashMap<String, Boolean> out = new LinkedHashMap<>();
        for (int i = 0; i < met.length && i < GATES.length; i++) {
            out.put(GATES[i], met[i]);
        }
        return out;
    }

    public static boolean ready(Map<String, Boolean> gates) {
        return !gates.isEmpty() && !gates.containsValue(false);
    }

    /**
     * Release-window hold state: a mistake fires only after the grace span runs out while
     * outside the window, and never during the settle allowance for a fresh cue.
     */
    public static final class ReleaseHold {
        private int settle;
        private int outside;

        public void cue(int ticks) {
            this.settle = Math.max(0, ticks);
            this.outside = 0;
        }

        public boolean slipped(boolean inside, int ticks, int grace) {
            if (this.settle > 0) {
                this.settle -= ticks;
            }
            if (inside) {
                this.outside = 0;
                return false;
            }
            if (this.settle > 0 || (this.outside += ticks) <= grace) {
                return false;
            }
            this.outside = 0;
            return true;
        }

        public int settling() {
            return Math.max(0, this.settle);
        }

        public int outside() {
            return this.outside;
        }
    }
}
