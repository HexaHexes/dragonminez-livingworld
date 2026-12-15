package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Issue #16 T3: chamber accrual fires only for a player standing in
 * {@code dragonminez:time_chamber} on the 100-tick cadence, and the extra
 * mastery reproduces the parity bonus - DragonMine Z grants the base 1x rate
 * everywhere, so multiplier 10.0 adds rate * 9 for a 10x in-chamber total.
 */
class LWTrainingBridgeTest {

    private static final ResourceLocation CHAMBER =
        ResourceLocation.fromNamespaceAndPath("dragonminez", "time_chamber");

    @Test
    void chamberIdIsDragonMinezTimeChamber() {
        assertEquals("dragonminez", CHAMBER.getNamespace());
        assertEquals("time_chamber", CHAMBER.getPath());
        assertEquals(CHAMBER, LWTrainingBridge.CHAMBER_ID);
    }

    @Test
    void accrualRequiresChamberDimension() {
        assertTrue(LWTrainingBridge.accrualDue(
            CHAMBER, 200, LWTrainingBridge.CHAMBER_ID, LWTrainingBridge.INTERVAL));
        assertFalse(LWTrainingBridge.accrualDue(
            ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
            200, LWTrainingBridge.CHAMBER_ID, LWTrainingBridge.INTERVAL));
    }

    @Test
    void accrualAlignsToInterval() {
        assertTrue(LWTrainingBridge.accrualDue(CHAMBER, 0, CHAMBER, 100));
        assertTrue(LWTrainingBridge.accrualDue(CHAMBER, 100, CHAMBER, 100));
        assertFalse(LWTrainingBridge.accrualDue(CHAMBER, 99, CHAMBER, 100));
        assertFalse(LWTrainingBridge.accrualDue(CHAMBER, 101, CHAMBER, 100));
    }

    @Test
    void accrualRejectsNonPositiveInterval() {
        assertFalse(LWTrainingBridge.accrualDue(CHAMBER, 0, CHAMBER, 0));
        assertFalse(LWTrainingBridge.accrualDue(CHAMBER, 0, CHAMBER, -100));
    }

    @Test
    void extraGainIsNineTimesNativeRateAtParityMultiplier() {
        assertEquals(4.5, LWTrainingBridge.chamberExtraGain(0.5, 10.0), 1.0e-9);
        assertEquals(9.0, LWTrainingBridge.chamberExtraGain(1.0, 10.0), 1.0e-9);
    }

    @Test
    void extraGainIsZeroWithoutBonus() {
        assertEquals(0.0, LWTrainingBridge.chamberExtraGain(0.5, 1.0), 0.0);
        assertEquals(0.0, LWTrainingBridge.chamberExtraGain(0.0, 10.0), 0.0);
        assertEquals(0.0, LWTrainingBridge.chamberExtraGain(-1.0, 10.0), 0.0);
        assertEquals(0.0, LWTrainingBridge.chamberExtraGain(Double.NaN, 10.0), 0.0);
    }
}
