package com.kunyo.dbzmeditation;

/**
 * The group reward bonus (issue #6, parity phase P3): members includes the
 * meditating player, so each further member adds percent up to the
 * configured maximum. Pure math - unit-tested without a game; the members
 * count comes from LW's existing bounded group detection.
 */
public final class MeditationGroupBonus {

    private MeditationGroupBonus() {
    }

    /** 1.0 alone; 1 + min(max, (members - 1) * perMember) / 100 in a group. */
    public static double factor(int members, int percentPerMember, int maxPercent) {
        int others = Math.max(0, members - 1);
        int bonus = Math.min(Math.max(0, maxPercent),
                others * Math.max(0, percentPerMember));
        return 1.0D + bonus / 100.0D;
    }
}
