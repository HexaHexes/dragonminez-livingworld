package com.kunyo.dbzmeditation;

/**
 * The float gate (issue #6, parity phase P5): the DMZ meditation skill
 * level required before meditation levitates. Stage (Deep onwards) and
 * machine gravity are already enforced by LW's own blend and gravity
 * checks - only the skill gate was missing. A needed level of 0 lets
 * everyone float.
 */
public final class MeditationLevitation {

    private MeditationLevitation() {
    }

    /** True when the skill is ready or no level is required. */
    public static boolean mayFloat(int skillLevel, int neededLevel) {
        if (neededLevel <= 0) {
            return true;
        }
        return skillLevel >= neededLevel;
    }
}
