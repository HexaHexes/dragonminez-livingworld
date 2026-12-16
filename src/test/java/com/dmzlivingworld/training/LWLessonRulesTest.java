package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Issue #16 T4: the lesson decision math reproduces Sparking's TARGETS constants and
 * outcomes - six machines with three reds, four hits needed inside a two-mistake budget,
 * 200-tick role swaps with a 15-tick grace, a 10-tick per-machine hit cooldown, and the
 * promotion rule that keeps a run completable when reds run short.
 */
class LWLessonRulesTest {

    @Test
    void parityConstants() {
        assertEquals(6, LWLessonRules.TARGET_COUNT);
        assertEquals(3, LWLessonRules.TARGET_REDS);
        assertEquals(4, LWLessonRules.NEEDED);
        assertEquals(2, LWLessonRules.BUDGET);
        assertEquals(80L, LWLessonRules.BEGIN_DELAY_TICKS);
        assertEquals(200L, LWLessonRules.SWAP_INTERVAL_TICKS);
        assertEquals(15L, LWLessonRules.SWAP_GRACE_TICKS);
        assertEquals(10L, LWLessonRules.HIT_COOLDOWN_TICKS);
        assertEquals(6000L, LWLessonRules.MAX_LESSON_TICKS);
        assertEquals(5L, LWLessonRules.HUD_INTERVAL_TICKS);
    }

    @Test
    void budgetFailsOnlyPastTheAllowance() {
        assertFalse(LWLessonRules.budgetExceeded(0, 2));
        assertFalse(LWLessonRules.budgetExceeded(2, 2));
        assertTrue(LWLessonRules.budgetExceeded(3, 2));
    }

    @Test
    void passNeedsTheFullHitCount() {
        assertFalse(LWLessonRules.passed(3, 4));
        assertTrue(LWLessonRules.passed(4, 4));
        assertTrue(LWLessonRules.passed(5, 4));
    }

    @Test
    void successNeedsBothGoalAndObjective() {
        assertTrue(LWLessonRules.success(true, true));
        assertFalse(LWLessonRules.success(false, true));
        assertFalse(LWLessonRules.success(true, false));
    }

    @Test
    void promotionTurnsBlueWhenRedsRunShort() {
        // Needed hits exceeding the reds still standing means a blue must turn red,
        // or the run could no longer be completed by hitting reds alone.
        assertTrue(LWLessonRules.promotionDue(4, 0, 3));
        assertFalse(LWLessonRules.promotionDue(4, 1, 3));
        assertTrue(LWLessonRules.promotionDue(4, 2, 1));
        assertFalse(LWLessonRules.promotionDue(4, 3, 1));
    }

    @Test
    void swapNeedsBothRolesOnTheBoard() {
        assertTrue(LWLessonRules.swapEligible(true, true));
        assertFalse(LWLessonRules.swapEligible(true, false));
        assertFalse(LWLessonRules.swapEligible(false, true));
        assertFalse(LWLessonRules.swapEligible(false, false));
    }

    @Test
    void hitCooldownGuardsRepeats() {
        assertTrue(LWLessonRules.hitAllowed(100L, null));
        assertFalse(LWLessonRules.hitAllowed(105L, 100L));
        assertTrue(LWLessonRules.hitAllowed(110L, 100L));
        assertFalse(LWLessonRules.hitAllowed(109L, 100L));
    }

    @Test
    void graceSuppressesUntilItExpires() {
        assertTrue(LWLessonRules.inGrace(100L, 115L));
        assertFalse(LWLessonRules.inGrace(115L, 115L));
        assertFalse(LWLessonRules.inGrace(100L, null));
    }

    @Test
    void cooldownOpensAtTheReadyTick() {
        assertFalse(LWLessonRules.cooldownReady(99L, 100L));
        assertTrue(LWLessonRules.cooldownReady(100L, 100L));
    }

    @Test
    void initialRolesPutTheFirstThreeMachinesRed() {
        assertEquals(0, LWLessonRules.initialRole(0, 3, false));
        assertEquals(0, LWLessonRules.initialRole(2, 3, false));
        assertEquals(1, LWLessonRules.initialRole(3, 3, false));
        assertEquals(1, LWLessonRules.initialRole(5, 3, false));
        // Ultra Ego pillars mode makes every machine red (later phase, kept for parity).
        assertEquals(0, LWLessonRules.initialRole(5, 3, true));
    }

    @Test
    void ringWalksThreeLapsAtRadiusFiveToSeven() {
        // Lap 0: angle 0, radius 5.
        LWLessonRules.Spot first = LWLessonRules.ringCandidate(0, 6);
        assertEquals(5, first.dx());
        assertEquals(0, first.dz());
        // Lap 1 rotates by 0.3 rad and steps out to radius 6.
        LWLessonRules.Spot second = LWLessonRules.ringCandidate(6, 6);
        assertEquals(6, second.dx());
        assertEquals(2, second.dz());
        // Lap 2 rotates by 0.6 rad at radius 7.
        LWLessonRules.Spot third = LWLessonRules.ringCandidate(12, 6);
        assertEquals(6, third.dx());
        assertEquals(4, third.dz());
    }

    @Test
    void ringSpreadsSlotsAroundTheCircle() {
        // Adjacent slots on a lap must land on different blocks (no stacked machines).
        LWLessonRules.Spot a = LWLessonRules.ringCandidate(0, 6);
        LWLessonRules.Spot b = LWLessonRules.ringCandidate(1, 6);
        assertFalse(a.dx() == b.dx() && a.dz() == b.dz());
    }
}
