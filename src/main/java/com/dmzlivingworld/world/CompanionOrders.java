package com.dmzlivingworld.world;

/**
 * Companion order and fight-mode rules (issue #7, parity phase P1): pure
 * decisions over the bond store's values. Follow is the default, wait holds
 * position (no travel, no catch-up, no auto-release), and the fight mode
 * gates the defense response the tick already implements.
 */
public final class CompanionOrders {

    public static final String FOLLOW = "follow";
    public static final String WAIT = "wait";
    public static final String MODE_ALWAYS = "always";
    public static final String MODE_WHEN_HIT = "when_hit";
    public static final String MODE_STAY_OUT = "stay_out";

    private CompanionOrders() {
    }

    /** Normalizes a stored order; anything unknown rides as follow. */
    public static String order(String stored) {
        return WAIT.equals(stored) ? WAIT : FOLLOW;
    }

    /** Normalizes a stored fight mode; anything unknown rides as always. */
    public static String mode(String stored) {
        if (MODE_WHEN_HIT.equals(stored) || MODE_STAY_OUT.equals(stored)) {
            return stored;
        }
        return MODE_ALWAYS;
    }

    /** A waiting companion holds position instead of travelling. */
    public static boolean holdsPosition(String order) {
        return WAIT.equals(order(order));
    }

    /**
     * stay_out never engages; when_hit engages only against the companion's
     * own attacker; always is the pre-existing defensive behavior.
     */
    public static boolean fights(String mode, boolean attackerIsOwnAttacker) {
        String normalized = mode(mode);
        if (MODE_STAY_OUT.equals(normalized)) {
            return false;
        }
        if (MODE_WHEN_HIT.equals(normalized)) {
            return attackerIsOwnAttacker;
        }
        return true;
    }
}
