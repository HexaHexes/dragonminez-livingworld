package com.kunyo.dbzmeditation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The blessed-place rules (issue #6 P2) without a game running. */
class MeditationPlacesTest {

    @Test
    void blessedWorldsAreExactlyTheFour() {
        assertTrue(MeditationPlaces.BLESSED_WORLDS.contains("dragonminez:otherworld"));
        assertTrue(MeditationPlaces.BLESSED_WORLDS.contains("dragonminez:sacredkaiplanet"));
        assertTrue(MeditationPlaces.BLESSED_WORLDS.contains("dmzsparking:beerus_planet"));
        assertTrue(MeditationPlaces.BLESSED_WORLDS.contains("dmzsparking:sacred_world_u10"));
        assertEquals(4, MeditationPlaces.BLESSED_WORLDS.size());
        assertFalse(MeditationPlaces.BLESSED_WORLDS.contains("minecraft:overworld"));
        assertFalse(MeditationPlaces.BLESSED_WORLDS.contains("dmzsparking:vegeta"));
    }

    @Test
    void lookoutRadiusIsThirtyTwoAboutTheCentre() {
        final double top = 200.0D;
        assertTrue(MeditationPlaces.onLookout(0.0D, 0.0D, top - 52.0D, top),
                "centre at platform height");
        assertTrue(MeditationPlaces.onLookout(32.0D, 0.0D, top, top),
                "exactly on the radius");
        assertFalse(MeditationPlaces.onLookout(32.1D, 0.0D, top, top),
                "outside the radius");
        assertFalse(MeditationPlaces.onLookout(0.0D, 0.0D, top - 53.0D, top),
                "below the platform slack");
    }

    @Test
    void placeFactorScalesThePercent() {
        assertEquals(1.25D, MeditationPlaces.factor(25));
        assertEquals(1.0D, MeditationPlaces.factor(0), "zero bonus");
        assertEquals(1.0D, MeditationPlaces.factor(-7), "negative clamps to none");
        assertEquals(4.0D, MeditationPlaces.factor(300));
    }
}
