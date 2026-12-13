package com.kunyo.dbzmeditation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The group reward bonus math (issue #6 P3) without a game running. */
class MeditationGroupBonusTest {

    @Test
    void aloneGivesNoBonus() {
        assertEquals(1.0D, MeditationGroupBonus.factor(1, 10, 30));
        assertEquals(1.0D, MeditationGroupBonus.factor(0, 10, 30),
                "nobody counting as zero members");
    }

    @Test
    void eachFurtherMemberAddsPercent() {
        assertEquals(1.2D, MeditationGroupBonus.factor(3, 10, 30));
        assertEquals(1.5D, MeditationGroupBonus.factor(6, 10, 60));
    }

    @Test
    void theCapHolds() {
        assertEquals(1.3D, MeditationGroupBonus.factor(10, 10, 30),
                "nine others would be 90 percent without the cap");
    }

    @Test
    void zeroSettingsAndNegativesClampToNoBonus() {
        assertEquals(1.0D, MeditationGroupBonus.factor(5, 0, 30), "per member 0");
        assertEquals(1.0D, MeditationGroupBonus.factor(5, 10, 0), "max 0");
        assertEquals(1.0D, MeditationGroupBonus.factor(-3, 10, 30),
                "negative members");
    }
}
