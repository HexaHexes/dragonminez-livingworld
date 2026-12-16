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

    @Test
    void t5bParityConstants() {
        assertEquals(40, LWGodKiRules.SIGNAL_FIRST);
        assertEquals(30, LWGodKiRules.SIGNAL_LAST);
        assertEquals(20, LWGodKiRules.SIGNAL_PAUSE);
        assertEquals(2.25D, LWGodKiRules.MOVE_REACH_SQ);
        assertEquals(2, LWGodKiRules.MOVE_HOLD_STEPS);
        assertEquals(140, LWGodKiRules.MOVE_SLOW_TICKS);
        assertEquals(400, LWGodKiRules.MEDITATION_SIT_WAIT);
        assertEquals(2400, LWGodKiRules.MEDITATION_TICKS);
        assertEquals(6000, LWGodKiRules.HEAVY_TICKS);
        assertEquals(3.0D, LWGodKiRules.RUN_GRAVITY);
        assertEquals(20, LWGodKiRules.SURGE_STEP);
        assertEquals(0.15F, LWGodKiRules.HEAVY_ENERGY_FLOOR);
        assertEquals(4, LWGodKiRules.CONTROL_DIRECTIONS.length);
        assertEquals(4, LWGodKiRules.CONTROL_RADII.length);
        assertEquals(3, LWGodKiRules.MEDITATION_GRAVITY.length);
    }

    @Test
    void moveAndReactTaskTotalsAndBudgets() {
        assertEquals(8, LWGodKiRules.total(LWGodKiRules.MOVE));
        assertEquals(14, LWGodKiRules.total(LWGodKiRules.REACT));
        assertEquals(3, LWGodKiRules.budget(LWGodKiRules.MOVE));
        assertEquals(2, LWGodKiRules.budget(LWGodKiRules.REACT));
        assertEquals(LWGodKiRules.MEDITATION_TICKS, LWGodKiRules.meditationTotal(false));
        assertEquals(LWGodKiRules.HEAVY_TICKS, LWGodKiRules.meditationTotal(true));
    }

    @Test
    void signalWindowsShrinkAndNeverDropUnderThirty() {
        assertEquals(40, LWGodKiRules.signalWindow(0, 14));
        assertEquals(30, LWGodKiRules.signalWindow(13, 14));
        assertEquals(40, LWGodKiRules.signalWindow(-5, 14));
        assertEquals(30, LWGodKiRules.signalWindow(99, 14));
        assertEquals(35, LWGodKiRules.signalWindow(6, 14));
        assertEquals(40, LWGodKiRules.signalWindow(3, 1));
        // One-cue runs still honour the floor.
        assertEquals(30, LWGodKiRules.signalWindow(0, 1, 12, 12));
        for (int task = 0; task < 14; task++) {
            assertTrue(LWGodKiRules.signalWindow(task, 14) >= 30);
        }
    }

    @Test
    void signalDoneAnswersEachCue() {
        // 0: run 1.5 blocks anywhere.
        assertTrue(LWGodKiRules.signalDone(0, 1.5D, 0.0D, 0.0D, 0.0D, 0.0D));
        assertFalse(LWGodKiRules.signalDone(0, 1.49D, 0.0D, 0.0D, 0.0D, 0.0D));
        // 1: hold still under 0.6 blocks.
        assertTrue(LWGodKiRules.signalDone(1, 0.59D, 0.0D, 0.0D, 0.0D, 0.0D));
        assertFalse(LWGodKiRules.signalDone(1, 0.6D, 0.0D, 0.0D, 0.0D, 0.0D));
        // 2: strafe at least 1.2 blocks across the master's line.
        assertTrue(LWGodKiRules.signalDone(2, 0.0D, 1.2D, 1.0D, 0.0D, 0.0D));
        assertFalse(LWGodKiRules.signalDone(2, 0.0D, 1.19D, 1.0D, 0.0D, 0.0D));
        // Running along the line is not a strafe.
        assertFalse(LWGodKiRules.signalDone(2, 5.0D, 0.0D, 1.0D, 0.0D, 0.0D));
        // 3: raise the release by 3 points.
        assertTrue(LWGodKiRules.signalDone(3, 0.0D, 0.0D, 0.0D, 0.0D, 3.0D));
        assertFalse(LWGodKiRules.signalDone(3, 0.0D, 0.0D, 0.0D, 0.0D, 2.9D));
        // Non-finite answers and unknown cues never complete.
        assertFalse(LWGodKiRules.signalDone(0, Double.NaN, 0.0D, 0.0D, 0.0D, 0.0D));
        assertFalse(LWGodKiRules.signalDone(9, 9.0D, 9.0D, 1.0D, 0.0D, 9.0D));
    }

    @Test
    void onlyTheHoldStillCueBreaksOnMovement() {
        assertTrue(LWGodKiRules.signalBroken(1, 0.6D, 0.0D));
        assertFalse(LWGodKiRules.signalBroken(1, 0.59D, 0.0D));
        assertFalse(LWGodKiRules.signalBroken(0, 9.0D, 9.0D));
        assertFalse(LWGodKiRules.signalBroken(2, 9.0D, 9.0D));
        assertFalse(LWGodKiRules.signalBroken(3, 9.0D, 9.0D));
    }

    @Test
    void surgeGapsRunTwentyTimesTheSeconds() {
        assertEquals(800, LWGodKiRules.surgeGap(0.0D, false));
        assertEquals(1400, LWGodKiRules.surgeGap(1.0D, false));
        assertEquals(500, LWGodKiRules.surgeGap(0.0D, true));
        assertEquals(800, LWGodKiRules.surgeGap(1.0D, true));
        // The roll is clamped into 0..1.
        assertEquals(800, LWGodKiRules.surgeGap(-3.0D, false));
        assertEquals(800, LWGodKiRules.surgeGap(9.0D, true));
        assertTrue(LWGodKiRules.surgeGap(0.5D, true) < LWGodKiRules.surgeGap(0.5D, false));
    }

    @Test
    void gravityStagesCoverThirdsOfTheMeditation() {
        assertEquals(0, LWGodKiRules.gravityStage(0, 6000));
        assertEquals(0, LWGodKiRules.gravityStage(100, 0));
        assertEquals(0, LWGodKiRules.gravityStage(100, -5));
        assertEquals(0, LWGodKiRules.gravityStage(1999, 6000));
        assertEquals(1, LWGodKiRules.gravityStage(2000, 6000));
        assertEquals(1, LWGodKiRules.gravityStage(3999, 6000));
        assertEquals(2, LWGodKiRules.gravityStage(4000, 6000));
        assertEquals(2, LWGodKiRules.gravityStage(9000, 6000));
    }

    @Test
    void meditationProgressOnlyAccruesBetweenSurges() {
        assertEquals(5, LWGodKiRules.meditated(0, false));
        assertEquals(100, LWGodKiRules.meditated(95, false));
        assertEquals(95, LWGodKiRules.meditated(95, true));
        assertEquals(0, LWGodKiRules.meditated(0, true));
    }

    @Test
    void meditationGravityStagesAreClampedToTheTable() {
        assertEquals(2.0D, LWGodKiRules.meditationGravity(0));
        assertEquals(2.0D, LWGodKiRules.meditationGravity(-2));
        assertEquals(5.0D, LWGodKiRules.meditationGravity(1));
        assertEquals(10.0D, LWGodKiRules.meditationGravity(2));
        assertEquals(10.0D, LWGodKiRules.meditationGravity(99));
    }

    @Test
    void scoredMeditationCompletesAtFullProgress() {
        // A completed meditation keeps a perfect score: no errors against the drill budget.
        assertEquals(100, LWGodKiRules.score(0, LWGodKiRules.budget(LWGodKiRules.MEDITATE)));
        // An unfinished one caps under 100 so only completion shows mastery.
        int progress = 1200;
        int total = LWGodKiRules.MEDITATION_TICKS;
        assertEquals(50, Math.min(99, progress * 100 / Math.max(1, total)));
    }

    @Test
    void t5cParityConstants() {
        assertEquals(35, LWGodKiRules.TEA_RELEASE);
        assertEquals(100, LWGodKiRules.TEA_STEADY_TICKS);
        assertEquals(1.69D, LWGodKiRules.TEA_SPILL_SQ);
        assertEquals(6.25D, LWGodKiRules.TEA_SERVE_SQ);
        assertEquals(3, LWGodKiRules.EXAM_TOTALS.length);
    }

    @Test
    void examPhasesCarryTheirOwnTotals() {
        assertEquals(4, LWGodKiRules.examTotal(0));
        assertEquals(4, LWGodKiRules.examTotal(1));
        assertEquals(8, LWGodKiRules.examTotal(2));
        assertEquals(1, LWGodKiRules.examTotal(3));
        assertEquals(1, LWGodKiRules.examTotal(-1));
    }

    @Test
    void theTeaChoreCannotFailAndScoresOnItsOwnScale() {
        assertEquals(2, LWGodKiRules.runTotal(LWGodKiRules.TEA));
        assertEquals(99, LWGodKiRules.runBudget(LWGodKiRules.TEA));
        // Every other module keeps its drill-table values.
        for (int module : new int[] {LWGodKiRules.CONTAIN, LWGodKiRules.MOVE,
                LWGodKiRules.REACT, LWGodKiRules.MEDITATE, LWGodKiRules.HEAVY}) {
            assertEquals(LWGodKiRules.total(module), LWGodKiRules.runTotal(module));
            assertEquals(LWGodKiRules.budget(module), LWGodKiRules.runBudget(module));
        }
        // Two spills against the tea budget still score nearly perfect.
        assertEquals(98, LWGodKiRules.score(2, LWGodKiRules.runBudget(LWGodKiRules.TEA)));
    }
}
