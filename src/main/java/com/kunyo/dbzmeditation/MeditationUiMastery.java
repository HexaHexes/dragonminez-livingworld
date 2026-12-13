package com.kunyo.dbzmeditation;

/**
 * Ultra Instinct meditation mastery (issue #6, parity phase P4): per-second
 * rate for owners of the skill who are not currently wearing it, from the
 * Deep stage on. Pure math - unit-tested without a game; ownership and the
 * worn check are read from DMZ at the call site.
 */
public final class MeditationUiMastery {

    private MeditationUiMastery() {
    }

    /** 0 unless owned, not worn and Deep+; otherwise minutes → seconds. */
    public static double perSecond(int stage, double perMinute,
            boolean owns, boolean worn) {
        if (!owns || worn || stage < 3 || perMinute <= 0.0D) {
            return 0.0D;
        }
        return perMinute / 60.0D;
    }
}
