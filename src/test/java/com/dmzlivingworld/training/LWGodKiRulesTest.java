package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Issue #16 T5: the god ki decision math reproduces Sparking's DivineTrainingRules
 * self-check corpus - the drill ladder order, completion bits, ritual head start, release
 * window and settle math, mistake scoring, walk-away boundary and the prerequisite lines
 * that must agree with the start rule for every mask and flag combination.
 */
class LWGodKiRulesTest {

    @Test
    void parityConstants() {
        assertEquals(6, LWGodKiRules.RELEASE_TOLERANCE);
        assertEquals(30, LWGodKiRules.RELEASE_REACTION);
        assertEquals(40, LWGodKiRules.RELEASE_GRACE);
        assertEquals(60, LWGodKiRules.RELEASE_HOLD);
        assertEquals(576.0D, LWGodKiRules.AWAY_DISTANCE_SQ);
        assertEquals(8, LWGodKiRules.RELEASES.length);
        assertEquals(8, LWGodKiRules.MOVE_RELEASES.length);
        // The window must swallow one DragonMineZ charge step plus a buffer.
        assertTrue(2 * LWGodKiRules.RELEASE_TOLERANCE + 1 >= 12);
    }

    @Test
    void awayPausesNearTheProctorOnly() {
        assertFalse(LWGodKiRules.away(true, 0.0));
        assertFalse(LWGodKiRules.away(true, 576.0));
        assertTrue(LWGodKiRules.away(true, 577.0));
        assertTrue(LWGodKiRules.away(false, 0.0));
    }

    @Test
    void drillsOpenInLadderOrder() {
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.CONTAIN, 0, false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.MOVE, 0, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.MOVE, 1, false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.REACT, 1, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.REACT, 3, false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.TARGETS, 3, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.TARGETS, 7, false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.EXAM, 7, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.EXAM, 15, false, false));
    }

    @Test
    void trialsNeedDivineKiAndTheApplicationOnlyOnce() {
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.FORM, 15, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.FORM, 0, true, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.APPLICATION, 15, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.APPLICATION, 0, true, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.APPLICATION, 0, true, true));
        assertFalse(LWGodKiRules.mayStart(-1, 15, true, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.INSTINCT, 15, true, false));
    }

    @Test
    void choresAreAlwaysOptionalAndOutsideTheStageBits() {
        for (int chore : new int[] {LWGodKiRules.TEA, LWGodKiRules.ERRAND}) {
            assertTrue(LWGodKiRules.mayStart(chore, 0, false, false));
            assertTrue(LWGodKiRules.bit(chore) != 0);
            assertEquals(0, 0xF & LWGodKiRules.bit(chore));
        }
    }

    @Test
    void examDependsOnTheFourDrillsOnly() {
        for (int mask = 0; mask < 256; mask++) {
            assertEquals((mask & 0xF) == 15,
                    LWGodKiRules.mayStart(LWGodKiRules.EXAM, mask, false, false));
        }
    }

    @Test
    void meditationsOpenOutOfOrderM1AfterW0M2AfterM1AndDodge() {
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.MEDITATE, 0, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.MEDITATE, 1, false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.MEDITATE, 0, true, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.HEAVY, 16, true, false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.HEAVY, 0, true, false, true));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.HEAVY, 16, false, false, true));
    }

    @Test
    void recordCountsOnlyPassedDrills() {
        assertEquals(0, LWGodKiRules.completed(0, LWGodKiRules.CONTAIN, false));
        assertEquals(0, LWGodKiRules.completed(0, LWGodKiRules.EXAM, true));
        assertEquals(3, LWGodKiRules.completed(1, LWGodKiRules.MOVE, true));
        assertEquals(7, LWGodKiRules.completed(3, LWGodKiRules.REACT, true));
        assertEquals(15, LWGodKiRules.completed(7, LWGodKiRules.TARGETS, true));
        assertEquals(7, LWGodKiRules.completed(7, -1, true));
    }

    @Test
    void bitsAreUniqueAndStable() {
        HashSet<Integer> bits = new HashSet<>();
        for (int module = 0; module < 12; module++) {
            int bit = LWGodKiRules.bit(module);
            if (bit == 0) continue;
            assertTrue(bits.add(bit), "two modules share a saved bit: " + module);
        }
        assertEquals(1, LWGodKiRules.bit(LWGodKiRules.CONTAIN));
        assertEquals(2, LWGodKiRules.bit(LWGodKiRules.MOVE));
        assertEquals(4, LWGodKiRules.bit(LWGodKiRules.REACT));
    }

    @Test
    void releaseControlRejectsFormsAirWrongAndBrokenRelease() {
        assertTrue(LWGodKiRules.controlled(45.0, 40.0, true, true, 5));
        assertFalse(LWGodKiRules.controlled(46.0, 40.0, true, true, 5));
        assertFalse(LWGodKiRules.controlled(40.0, 40.0, false, true, 5));
        assertFalse(LWGodKiRules.controlled(40.0, 40.0, true, false, 5));
        assertFalse(LWGodKiRules.controlled(Double.NaN, 40.0, true, true, 5));
    }

    @Test
    void ritualHeadStartCountsTheFirstThreeDrills() {
        assertEquals(7, LWGodKiRules.ritualHeadStart(0));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.FORM,
                LWGodKiRules.ritualHeadStart(0), false, false));
        assertFalse(LWGodKiRules.mayStart(LWGodKiRules.EXAM,
                LWGodKiRules.ritualHeadStart(0), false, false));
        assertTrue(LWGodKiRules.mayStart(LWGodKiRules.TARGETS,
                LWGodKiRules.ritualHeadStart(0), false, false));
    }

    @Test
    void drillTaskCountsAndBudgets() {
        assertEquals(LWGodKiRules.RELEASES.length,
                LWGodKiRules.total(LWGodKiRules.CONTAIN));
        assertEquals(8, LWGodKiRules.total(LWGodKiRules.MOVE));
        assertEquals(14, LWGodKiRules.total(LWGodKiRules.REACT));
        assertEquals(1, LWGodKiRules.total(LWGodKiRules.EXAM));
        assertEquals(12, LWGodKiRules.total(LWGodKiRules.REACT)
                - LWGodKiRules.budget(LWGodKiRules.REACT));
        assertEquals(3, LWGodKiRules.budget(LWGodKiRules.CONTAIN));
        assertEquals(2, LWGodKiRules.budget(LWGodKiRules.TARGETS));
    }

    @Test
    void settleAllowsReactionPlusTheTravelDistance() {
        assertEquals(178, LWGodKiRules.settle(100.0, 20, 6, 30));
        assertEquals(30, LWGodKiRules.settle(22.0, 20, 6, 30));
        assertEquals(30, LWGodKiRules.settle(Double.NaN, 20, 6, 30));
    }

    @Test
    void scoreScalesWithTheBudgetAndClamps() {
        assertEquals(100, LWGodKiRules.score(0, 3));
        assertEquals(25, LWGodKiRules.score(3, 3));
        assertEquals(0, LWGodKiRules.score(9, 3));
        assertEquals(100, LWGodKiRules.score(-1, 3));
    }

    @Test
    void releaseHoldCountsOneMistakePerGraceSpan() {
        LWGodKiRules.ReleaseHold hold = new LWGodKiRules.ReleaseHold();
        hold.cue(20);
        int counted = 0;
        for (int t = 0; t < 400; t += 5) {
            if (hold.slipped(false, 5, 40)) counted++;
        }
        assertEquals(8, counted, "one mistake per settle-free grace span");
        assertEquals(0, hold.settling());

        hold.cue(40);
        for (int t = 0; t < 35; t += 5) {
            assertFalse(hold.slipped(false, 5, 0),
                    "a mistake counts while still adjusting to a cue");
        }
    }

    @Test
    void examPhaseSurvivesAFailureAndClearsOnAPass() {
        for (int phase = -1; phase <= 4; phase++) {
            int want = phase >= 0 && phase < 4 ? phase : 0;
            assertEquals(want, LWGodKiRules.resumePhase(phase));
            assertEquals(0, LWGodKiRules.keptPhase(true, phase));
            assertEquals(LWGodKiRules.resumePhase(phase), LWGodKiRules.keptPhase(false, phase));
        }
    }

    @Test
    void everyMenuModuleHasARecordKey() {
        for (int module : LWGodKiRules.ORDER) {
            assertFalse(LWGodKiRules.key(module).isEmpty(),
                    "module " + module + " has no record key");
        }
    }

    @Test
    void prerequisiteLinesAgreeWithTheStartRule() {
        for (int module : LWGodKiRules.ORDER) {
            for (int mask = 0; mask < 256; mask++) {
                for (int flags = 0; flags < 8; flags++) {
                    boolean divine = (flags & 1) != 0;
                    boolean application = (flags & 2) != 0;
                    boolean dodged = (flags & 4) != 0;
                    Map<String, Boolean> rules = LWGodKiRules.prerequisites(
                            module, mask, divine, application, dodged);
                    boolean open = LWGodKiRules.mayStart(
                            module, mask, divine, application, dodged);
                    assertEquals(!rules.containsValue(false), open,
                            "prerequisite lines disagree for " + LWGodKiRules.key(module)
                                    + " mask " + mask + " flags " + flags);
                }
            }
        }
    }

    @Test
    void gatesReportReadinessOnlyWhenEveryConditionIsMet() {
        boolean[] all = new boolean[8];
        java.util.Arrays.fill(all, true);
        Map<String, Boolean> full = LWGodKiRules.gates(all);
        assertTrue(LWGodKiRules.ready(full));
        assertEquals(8, full.size());
        assertFalse(LWGodKiRules.ready(LWGodKiRules.gates()));
        for (int i = 0; i < all.length; i++) {
            boolean[] met = all.clone();
            met[i] = false;
            Map<String, Boolean> gates = LWGodKiRules.gates(met);
            List<String> missing = gates.entrySet().stream()
                    .filter(entry -> !entry.getValue()).map(Map.Entry::getKey).toList();
            assertFalse(LWGodKiRules.ready(gates));
            assertEquals(List.of(LWGodKiRules.GATES[i]), missing);
        }
    }

    @Test
    void missingNamesTheStepThatBlocksStart() {
        assertEquals("", LWGodKiRules.missing(LWGodKiRules.CONTAIN, 0, false, false, false));
        assertEquals("need.w0", LWGodKiRules.missing(LWGodKiRules.MOVE, 0, false, false, false));
        assertEquals("need.w1", LWGodKiRules.missing(LWGodKiRules.REACT, 1, false, false, false));
        assertEquals("need.w2", LWGodKiRules.missing(LWGodKiRules.TARGETS, 3, false, false, false));
        assertEquals("need.drills", LWGodKiRules.missing(LWGodKiRules.EXAM, 7, false, false, false));
        assertEquals("need.divine", LWGodKiRules.missing(LWGodKiRules.FORM, 15, false, false, false));
        assertEquals("need.done",
                LWGodKiRules.missing(LWGodKiRules.APPLICATION, 0, true, true, false));
        assertEquals("need.m1", LWGodKiRules.missing(LWGodKiRules.HEAVY, 0, false, false, true));
        assertEquals("need.ui1", LWGodKiRules.missing(LWGodKiRules.HEAVY, 16, false, false, false));
        assertEquals("need.none", LWGodKiRules.missing(-1, 15, true, false, false));
    }
}
