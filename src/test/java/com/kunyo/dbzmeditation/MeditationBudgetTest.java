package com.kunyo.dbzmeditation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The meditation reward budgets (issue #6 P1) without a game running. */
class MeditationBudgetTest {

    @Test
    void capsStopPayingWhenSpent() {
        assertTrue(MeditationBudget.allows(0, 0, 30, 20));
        assertTrue(MeditationBudget.allows(1799, 1199, 30, 20));
        assertFalse(MeditationBudget.allows(1800, 0, 30, 20), "daily cap spent");
        assertFalse(MeditationBudget.allows(0, 1200, 30, 20), "session cap spent");
    }

    @Test
    void zeroCapMeansNoRewards() {
        assertFalse(MeditationBudget.allows(0, 0, 0, 20), "daily 0 disables");
        assertFalse(MeditationBudget.allows(0, 0, 30, 0), "session 0 disables");
    }

    @Test
    void cooldownContinuesTheOldSession() {
        final long now = 100_000L;
        assertTrue(MeditationBudget.continuesSession(now - 1_000L, now, 5),
                "restart within the cooldown continues");
        assertFalse(MeditationBudget.continuesSession(now - 6_001L, now, 5),
                "a long gap starts a fresh session");
        assertFalse(MeditationBudget.continuesSession(0L, now, 5), "never ended");
        assertFalse(MeditationBudget.continuesSession(now - 1L, now, 0),
                "cooldown 0 means every start is new");
    }

    @Test
    void rewardDayRollsForwardOnBoundaries() {
        final int dayTicks = 24_000;
        assertEquals(50_000L, MeditationBudget.rollDay(50_000L, 61_999L, dayTicks),
                "mid-day does not move");
        assertEquals(74_000L, MeditationBudget.rollDay(50_000L, 74_000L, dayTicks),
                "an exact boundary is the new day");
        assertEquals(98_000L, MeditationBudget.rollDay(50_000L, 98_001L, dayTicks),
                "past the boundary the day advances");
        assertEquals(123_456L, MeditationBudget.rollDay(0L, 123_456L, dayTicks),
                "first use pins the day to now");
        assertEquals(7L, MeditationBudget.rollDay(99L, 7L, dayTicks),
                "a backwards clock re-pins instead of looping");
    }
}
