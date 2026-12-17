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
}
