package com.kunyo.dbzmeditation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The meditation float gate (issue #6 P5) without a game running. */
class MeditationLevitationTest {

    @Test
    void neededLevelZeroLetsEveryoneFloat() {
        assertTrue(MeditationLevitation.mayFloat(0, 0));
        assertTrue(MeditationLevitation.mayFloat(-5, 0));
    }

    @Test
    void theSkillMustReachTheNeededLevel() {
        assertFalse(MeditationLevitation.mayFloat(1, 2), "below the gate");
        assertTrue(MeditationLevitation.mayFloat(2, 2), "exactly the gate");
        assertTrue(MeditationLevitation.mayFloat(7, 2), "past the gate");
        assertFalse(MeditationLevitation.mayFloat(-1, 1), "negative skill");
    }
}
