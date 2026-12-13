package com.dmzlivingworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The companion order rules (issue #7 P1) without a game running. */
class CompanionOrdersTest {

    @Test
    void followIsTheDefaultAndUnknownOrdersFollow() {
        assertEquals(CompanionOrders.FOLLOW, CompanionOrders.order(null));
        assertEquals(CompanionOrders.FOLLOW, CompanionOrders.order(""));
        assertEquals(CompanionOrders.FOLLOW, CompanionOrders.order("teleport"));
        assertEquals(CompanionOrders.WAIT, CompanionOrders.order("wait"));
        assertTrue(CompanionOrders.holdsPosition("wait"));
        assertFalse(CompanionOrders.holdsPosition("follow"));
    }

    @Test
    void homeHoldsAndNavigates() {
        assertEquals(CompanionOrders.HOME, CompanionOrders.order("home"));
        assertTrue(CompanionOrders.holdsPosition("home"));
        assertTrue(CompanionOrders.goesHome("home"));
        assertFalse(CompanionOrders.goesHome("wait"));
        assertFalse(CompanionOrders.goesHome("follow"));
        assertEquals(CompanionOrders.FOLLOW, CompanionOrders.order("somewhere"));
    }

    @Test
    void unknownModesRideAsAlways() {
        assertEquals(CompanionOrders.MODE_ALWAYS, CompanionOrders.mode(null));
        assertEquals(CompanionOrders.MODE_ALWAYS, CompanionOrders.mode("bogus"));
        assertEquals(CompanionOrders.MODE_WHEN_HIT, CompanionOrders.mode("when_hit"));
        assertEquals(CompanionOrders.MODE_STAY_OUT, CompanionOrders.mode("stay_out"));
    }

    @Test
    void stayOutNeverEngages() {
        assertFalse(CompanionOrders.fights("stay_out", true));
        assertFalse(CompanionOrders.fights("stay_out", false));
    }

    @Test
    void whenHitEngagesOnlyAgainstOwnAttacker() {
        assertTrue(CompanionOrders.fights("when_hit", true));
        assertFalse(CompanionOrders.fights("when_hit", false));
        assertTrue(CompanionOrders.fights("always", false));
        assertTrue(CompanionOrders.fights(null, false), "default engages");
    }
}
