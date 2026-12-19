package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Issue #16 T6: the destroyer career decision math reproduces Sparking's DestroyerRules
 * self-check corpus - the old-record migration, the stage ladder order, the Ultra Ego
 * mastery gates, the judgment shortcut, the skill grants and reset holds, and the
 * prerequisite lines that must agree with the start rule for every stage and flag.
 */
class LWDestroyerRulesTest {

    @Test
    void oldRecordsMigrateWithoutLosingSteps() {
        assertEquals(0, LWDestroyerRules.migrate(0));
        assertEquals(0, LWDestroyerRules.migrate(-2));
        assertEquals(1, LWDestroyerRules.migrate(1));
        assertEquals(2, LWDestroyerRules.migrate(2));
        assertEquals(3, LWDestroyerRules.migrate(3));
        assertEquals(3, LWDestroyerRules.migrate(4));
        assertEquals(7, LWDestroyerRules.migrate(5));
    }

    @Test
    void brokenStagesAreReadAsFreshAndNeverBeatTheOldRecord() {
        assertEquals(0, LWDestroyerRules.stage(true, 99, 5));
        assertEquals(4, LWDestroyerRules.stage(true, 4, 0));
        assertEquals(7, LWDestroyerRules.stage(false, 0, 5));
        assertEquals(0, LWDestroyerRules.stage(true, -1, 5));
    }

    @Test
    void stepsOpenInOrderBehindDivineKiAndUltraEgoMastery() {
        assertTrue(LWDestroyerRules.available(0, 0, true, 0, 0.0D, 0.0D));
        assertFalse(LWDestroyerRules.available(0, 0, false, 0, 0.0D, 0.0D));
        assertFalse(LWDestroyerRules.available(1, 0, true, 0, 0.0D, 0.0D));
        assertTrue(LWDestroyerRules.available(1, 1, true, 0, 0.0D, 0.0D));
        assertFalse(LWDestroyerRules.available(2, 2, true, 0, 100.0D, 100.0D));
        assertFalse(LWDestroyerRules.available(2, 2, true, 1, 49.9D, 0.0D));
        assertTrue(LWDestroyerRules.available(2, 2, true, 1, 50.0D, 0.0D));
        assertFalse(LWDestroyerRules.available(3, 3, true, 1, 100.0D, 100.0D));
        assertFalse(LWDestroyerRules.available(6, 6, true, 2, 100.0D, 49.0D));
        assertTrue(LWDestroyerRules.available(6, 6, true, 2, 0.0D, 50.0D));
        assertFalse(LWDestroyerRules.available(7, 7, true, 2, 100.0D, 100.0D));
        assertFalse(LWDestroyerRules.available(6, 7, true, 2, 100.0D, 100.0D));
    }

    @Test
    void passedStepsAdvanceExactlyOnceUpToTheAppointment() {
        assertEquals(1, LWDestroyerRules.finish(0, 0, true));
        assertEquals(0, LWDestroyerRules.finish(0, 0, false));
        assertEquals(1, LWDestroyerRules.finish(1, 0, true));
        assertEquals(7, LWDestroyerRules.finish(6, 6, true));
        assertEquals(7, LWDestroyerRules.finish(7, 7, true));
    }

    @Test
    void candidacyNeedsDivineKiAndTheUeLessons() {
        assertFalse(LWDestroyerRules.candidate(2, true));
        assertTrue(LWDestroyerRules.candidate(3, true));
        assertFalse(LWDestroyerRules.candidate(7, false));
    }

    @Test
    void judgmentsAreAskedOnceAndCanSkipTheSecond() {
        assertTrue(LWDestroyerRules.judgment(3));
        assertTrue(LWDestroyerRules.judgment(5));
        assertFalse(LWDestroyerRules.judgment(4));
        assertFalse(LWDestroyerRules.judgment(6));
        assertEquals(4, LWDestroyerRules.next(3, 3, true, true));
        assertEquals(6, LWDestroyerRules.next(4, 4, true, true));
        assertEquals(5, LWDestroyerRules.next(4, 4, true, false));
        assertEquals(6, LWDestroyerRules.next(5, 5, true, true));
        assertEquals(4, LWDestroyerRules.next(4, 4, false, true));
        assertEquals(1, LWDestroyerRules.next(0, 0, true, true));
    }

    @Test
    void theUeLessonsGrantTheirStages() {
        assertEquals(1, LWDestroyerRules.grants(1));
        assertEquals(2, LWDestroyerRules.grants(2));
        assertEquals(0, LWDestroyerRules.grants(6));
    }

    @Test
    void aResetSkillHoldsTheRecordBackToItsGrantingStep() {
        assertEquals(1, LWDestroyerRules.held(7, 0));
        assertEquals(2, LWDestroyerRules.held(7, 1));
        assertEquals(7, LWDestroyerRules.held(7, 2));
        assertEquals(1, LWDestroyerRules.held(5, 0));
        assertEquals(0, LWDestroyerRules.held(0, 0));
        assertEquals(1, LWDestroyerRules.held(1, 0));
        assertEquals(2, LWDestroyerRules.held(2, 1));
        assertEquals(3, LWDestroyerRules.held(3, 2));
        assertEquals(2, LWDestroyerRules.held(
                LWDestroyerRules.finish(1, 1, true), LWDestroyerRules.grants(1)));
        assertEquals(3, LWDestroyerRules.held(
                LWDestroyerRules.finish(2, 2, true), LWDestroyerRules.grants(2)));
    }

    @Test
    void missingNamesTheGateThatBlocksStart() {
        assertEquals("", LWDestroyerRules.missing(6, 6, true, 2, 0.0D, 50.0D));
        assertFalse(LWDestroyerRules.missing(3, 3, true, 1, 0.0D, 0.0D).isEmpty());
        assertEquals("need.done", LWDestroyerRules.missing(0, 7, true, 2, 100.0D, 100.0D));
        assertEquals("need.divine", LWDestroyerRules.missing(0, 0, false, 0, 0.0D, 0.0D));
    }

    @Test
    void prerequisiteLinesAgreeWithTheStartRule() {
        for (int stage = 0; stage <= 7; stage++) {
            for (int ego = 0; ego <= 2; ego++) {
                for (double mastery : new double[] {0.0D, 49.9D, 50.0D, Double.NaN}) {
                    for (boolean divine : new boolean[] {false, true}) {
                        boolean all = !LWDestroyerRules.prerequisites(
                                stage, stage, divine, ego, mastery, mastery).containsValue(false);
                        if (stage > 6) continue;
                        assertEquals(all,
                                LWDestroyerRules.available(stage, stage, divine, ego, mastery,
                                        mastery),
                                "prerequisite lines disagree at stage " + stage);
                    }
                }
            }
        }
        assertTrue(LWDestroyerRules.prerequisites(0, 2, true, 2, 100.0D, 100.0D).isEmpty());
        assertTrue(LWDestroyerRules.prerequisites(6, 7, true, 2, 100.0D, 100.0D).isEmpty());
        assertTrue(LWDestroyerRules.prerequisites(6, 0, true, 2, 100.0D, 100.0D)
                .containsValue(false));
    }

    @Test
    void theUeTargetDrillLocksOneNonMeleeTechnique() {
        assertTrue(LWDestroyerRules.techniqueOk(null, "kiblast"));
        assertFalse(LWDestroyerRules.techniqueOk("kiblast", "kiwave"));
        assertFalse(LWDestroyerRules.techniqueOk(null, "melee"));
        assertFalse(LWDestroyerRules.techniqueOk(null, null));
        assertTrue(LWDestroyerRules.techniqueOk("kiblast", "kiblast"));
    }

    @Test
    void ueTargetConstants() {
        assertEquals(4, LWDestroyerRules.TARGET_COUNT);
        assertEquals(8, LWDestroyerRules.TARGET_HITS);
        assertEquals(2, LWDestroyerRules.TARGET_BUDGET);
    }

    @Test
    void t6bParityConstants() {
        assertEquals(100.0D, LWDestroyerRules.EGO_FULL);
        assertEquals(50.0D, LWDestroyerRules.EGO_WINDOW_MIN);
        assertEquals(85.0D, LWDestroyerRules.EGO_WINDOW_MAX);
        assertEquals(400, LWDestroyerRules.EGO_HOLD_TICKS);
        assertEquals(36.0D, LWDestroyerRules.CLOSE_DISTANCE);
        assertEquals(60, LWDestroyerRules.RETREAT_GRACE);
        assertEquals(0.5D, LWDestroyerRules.RETREAT_STEP);
        assertEquals(1.5D, LWDestroyerRules.VENT_PER_POINT);
        assertEquals(250.0D, LWDestroyerRules.FILL_PER_DAMAGE_FRACTION);
        assertEquals(0.15D, LWDestroyerRules.BAR_FLOOR);
    }

    @Test
    void egoHitsFillProportionallyToTheDamageTaken() {
        assertEquals(25.0D, LWDestroyerRules.egoHit(0.0D, 10.0D, 100.0D));
        assertEquals(100.0D, LWDestroyerRules.egoHit(90.0D, 10.0D, 100.0D));
        assertEquals(40.0D, LWDestroyerRules.egoHit(40.0D, Double.NaN, 100.0D));
        assertEquals(0.0D, LWDestroyerRules.egoHit(Double.NaN, 10.0D, 100.0D));
        assertEquals(50.0D, LWDestroyerRules.egoHit(50.0D, 10.0D, 0.0D));
    }

    @Test
    void theMeterRetreatsOnlyPastTheGraceTicks() {
        assertEquals(50.0D, LWDestroyerRules.egoRetreat(50.0D, 60));
        assertEquals(49.5D, LWDestroyerRules.egoRetreat(50.0D, 61));
        assertEquals(0.0D, LWDestroyerRules.egoRetreat(0.0D, 999));
        assertEquals(0.0D, LWDestroyerRules.egoRetreat(-3.0D, 61));
    }

    @Test
    void theReadingTargetIsAThirdOfTheBarBelowTheFill() {
        assertEquals(2.0D / 3.0D, LWDestroyerRules.egoTarget(1.0D), 1.0E-9);
        assertEquals(0.0D, LWDestroyerRules.egoTarget(0.2D));
        assertEquals(0.0D, LWDestroyerRules.egoTarget(Double.NaN));
    }

    @Test
    void loweringTheReleaseVentsTheMeter() {
        assertEquals(75.0D, LWDestroyerRules.egoVent(90.0D, 10));
        assertEquals(0.0D, LWDestroyerRules.egoVent(10.0D, 50));
        assertEquals(60.0D, LWDestroyerRules.egoVent(60.0D, -3));
        assertEquals(60.0D, LWDestroyerRules.egoVent(60.0D, 0));
    }

    @Test
    void theMasteryHoldClimbsInTheWindowNearBeerus() {
        assertEquals(11, LWDestroyerRules.egoHold(10, 60.0D, true));
        assertEquals(10, LWDestroyerRules.egoHold(10, 60.0D, false));
        assertEquals(10, LWDestroyerRules.egoHold(10, 40.0D, true));
        assertEquals(8, LWDestroyerRules.egoHold(10, 90.0D, true));
        assertEquals(0, LWDestroyerRules.egoHold(1, 99.0D, true));
        assertEquals(11, LWDestroyerRules.egoHold(10, 85.0D, true));
    }

    @Test
    void beerusHealthBarReadsZeroAtTheFifteenPercentFloor() {
        assertEquals(0.0D, LWDestroyerRules.bar(15.0D, 100.0D));
        assertEquals(1.0D, LWDestroyerRules.bar(100.0D, 100.0D));
        assertEquals(0.0D, LWDestroyerRules.bar(Double.NaN, 100.0D));
        assertEquals(0.5D, LWDestroyerRules.bar(57.5D, 100.0D), 1.0E-9);
    }

    @Test
    void judgmentAnswersAreFixedPerScenario() {
        assertEquals(2, LWDestroyerRules.z3Answer(0));
        assertEquals(1, LWDestroyerRules.z3Answer(1));
        assertEquals(0, LWDestroyerRules.z3Answer(2));
        assertTrue(LWDestroyerRules.judged(0, 2));
        assertTrue(LWDestroyerRules.judged(1, 1));
        assertTrue(LWDestroyerRules.judged(2, 0));
        assertFalse(LWDestroyerRules.judged(0, 0));
        assertFalse(LWDestroyerRules.judged(-1, 2));
        assertFalse(LWDestroyerRules.judged(3, 2));
    }

    @Test
    void interveneViolationsNeedBothConditions() {
        assertFalse(LWDestroyerRules.violation(true, false));
        assertFalse(LWDestroyerRules.violation(false, true));
        assertTrue(LWDestroyerRules.violation(true, true));
    }
}
