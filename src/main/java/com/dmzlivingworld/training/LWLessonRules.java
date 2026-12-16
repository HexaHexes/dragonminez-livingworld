package com.dmzlivingworld.training;

/**
 * Pure decision math for the lesson engine (issue #16 T4). Every rule here mirrors Sparking's
 * TARGETS lesson constants and outcomes so the run state machine can be unit tested without a
 * Minecraft bootstrap. Server code owns all world mutation; this class only answers questions.
 */
public final class LWLessonRules {
    /** Six machines are placed: three red strike targets plus blue decoys (Sparking parity). */
    public static final int TARGET_COUNT = 6;
    public static final int TARGET_REDS = 3;
    /** Passing hits: red targets destroyed before the mistake budget runs out. */
    public static final int NEEDED = 4;
    public static final int BUDGET = 2;
    /** Teacher stands ready for four seconds before targets are placed. */
    public static final long BEGIN_DELAY_TICKS = 80L;
    /** One random red/blue role swap every ten seconds, with a grace window on both. */
    public static final long SWAP_INTERVAL_TICKS = 200L;
    public static final long SWAP_GRACE_TICKS = 15L;
    /** A single machine cannot be re-hit faster than this (repeat-hit guard on blue decoys). */
    public static final long HIT_COOLDOWN_TICKS = 10L;
    /** Hard lesson cap (five minutes) and the walk-away distance, mirroring spar session limits. */
    public static final long MAX_LESSON_TICKS = 6000L;
    public static final double MAX_DISTANCE_SQ = 160.0D * 160.0D;
    /** Board line refresh cadence (Sparking pushed the HUD every 5 ticks). */
    public static final long HUD_INTERVAL_TICKS = 5L;

    private LWLessonRules() {}

    /** Sparking failed a run when errors exceeded the budget (budget 2 = third mistake fails). */
    public static boolean budgetExceeded(int errors, int budget) {
        return errors > budget;
    }

    public static boolean passed(int done, int needed) {
        return done >= needed;
    }

    /** Success requires both an explicit goal end and a completed objective (Sparking's rule). */
    public static boolean success(boolean goal, boolean passed) {
        return goal && passed;
    }

    /**
     * When the remaining red targets fall short of the remaining hits needed, a blue decoy is
     * promoted to red so the run stays completable.
     */
    public static boolean promotionDue(int needed, int done, int redsRemaining) {
        return needed - done > redsRemaining;
    }

    /** A role swap needs at least one red and one blue on the field. */
    public static boolean swapEligible(boolean hasReds, boolean hasBlues) {
        return hasReds && hasBlues;
    }

    /** Per-machine hit cooldown: the first hit (lastHitAt == null) always counts. */
    public static boolean hitAllowed(long now, Long lastHitAt) {
        return lastHitAt == null || now - lastHitAt >= HIT_COOLDOWN_TICKS;
    }

    /** Grace windows suppress hits on machines whose role just changed. */
    public static boolean inGrace(long now, Long graceUntil) {
        return graceUntil != null && now < graceUntil;
    }

    public static boolean cooldownReady(long now, long readyAt) {
        return now >= readyAt;
    }

    /** Role 0 = red strike target, role 1 = blue decoy (pillars are a later Ultra Ego mode). */
    public static int initialRole(int index, int reds, boolean pillars) {
        return pillars || index < reds ? 0 : 1;
    }

    /**
     * Ring placement candidates around the player: three laps of {@code count} slots at radius
     * 5/6/7 blocks, each lap rotated by 0.3 radians so laps never overlap. Mirrors Sparking's
     * spot search; the caller checks each offset for standable ground.
     */
    public static Spot ringCandidate(int i, int count) {
        int lap = i / count;
        double angle = Math.PI * 2.0D * i / count + (i >= count ? 0.3D * lap : 0.0D);
        double radius = 5 + lap;
        return new Spot((int) Math.round(Math.cos(angle) * radius), (int) Math.round(Math.sin(angle) * radius));
    }

    /** Candidate offsets for the training master spawn (four short arcs around the player). */
    static final int[][] TEACHER_OFFSETS = {
            {4, 0}, {-4, 0}, {0, 4}, {0, -4}, {3, 3}, {-3, 3}, {3, -3}, {-3, -3}
    };

    /** A placement offset in blocks from the player's block position. */
    public record Spot(int dx, int dz) {}
}
