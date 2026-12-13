package com.kunyo.dbzmeditation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The Ultra Instinct mastery gate (issue #6 P4) without a game running. */
class MeditationUiMasteryTest {

    @Test
    void paysOnlyFromDeepOnwards() {
        assertEquals(0.0D, MeditationUiMastery.perSecond(2, 0.1D, true, false),
                "Centered is too early");
        assertEquals(0.1D / 60.0D, MeditationUiMastery.perSecond(3, 0.1D, true, false));
        assertEquals(0.1D / 60.0D, MeditationUiMastery.perSecond(4, 0.1D, true, false));
    }

    @Test
    void needsOwnershipAndMustNotBeWorn() {
        assertEquals(0.0D, MeditationUiMastery.perSecond(4, 0.1D, false, false),
                "skill level below one owns nothing");
        assertEquals(0.0D, MeditationUiMastery.perSecond(4, 0.1D, true, true),
                "wearing it pays nothing");
    }

    @Test
    void zeroRateIsZero() {
        assertEquals(0.0D, MeditationUiMastery.perSecond(4, 0.0D, true, false));
        assertEquals(0.0D, MeditationUiMastery.perSecond(4, -1.0D, true, false));
    }
}
