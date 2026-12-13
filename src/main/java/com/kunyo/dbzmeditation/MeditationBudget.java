package com.kunyo.dbzmeditation;

/**
 * Pure reward-budget math for meditation (issue #6, parity phase P1): a
 * rewarded day, a rewarded session, and the gap that separates two sessions.
 * Caps are minutes; a cap of zero disables rewards entirely, matching the
 * budget semantics Sparking documents. Kept free of Minecraft types so the
 * rules unit-test without a game.
 */
public final class MeditationBudget {

    private MeditationBudget() {
    }

    /** False once either cap is spent; caps of 0 mean "no rewards at all". */
    public static boolean allows(int dailySeconds, int sessionSeconds,
            int dailyCapMinutes, int sessionCapMinutes) {
        if (dailyCapMinutes <= 0 || sessionCapMinutes <= 0) {
            return false;
        }
        return dailySeconds < dailyCapMinutes * 60
                && sessionSeconds < sessionCapMinutes * 60;
    }

    /** Restarting inside the cooldown continues the old session's counters. */
    public static boolean continuesSession(long lastEnd, long now, int cooldownMinutes) {
        if (cooldownMinutes <= 0 || lastEnd <= 0) {
            return false;
        }
        return now - lastEnd < cooldownMinutes * 60L * 20L;
    }

    /**
     * The stored reward-day start after rolling to now. dayTicks <= 0, a
     * first use, or a backwards clock all pin the day to now.
     */
    public static long rollDay(long dayStart, long now, int dayTicks) {
        if (dayTicks <= 0 || dayStart <= 0 || now < dayStart) {
            return now;
        }
        return dayStart + ((now - dayStart) / dayTicks) * dayTicks;
    }
}
