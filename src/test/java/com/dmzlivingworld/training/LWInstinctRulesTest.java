package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Issue #16 T6d: the Ultra Instinct decision math reproduces Sparking's
 * InstinctRules self-check corpus - the ladder, the gates, the grants, the
 * attack geometry and the evasion roll.
 */
class LWInstinctRulesTest {
    private static final LWInstinctRules.Dodge DODGE = new LWInstinctRules.Dodge(
            0.10D, 0.30D, 0.30D, 0.50D, 0.02D, 0.5D, 1.1D, 1.2D, 0.02D, 0.03D);

    @Test
    void oldRecordsMigrateAndBrokenValuesReadAsFresh() {
        assertEquals(0, LWInstinctRules.migrate(0));
        assertEquals(1, LWInstinctRules.migrate(1));
        assertEquals(2, LWInstinctRules.migrate(2));
        assertEquals(2, LWInstinctRules.migrate(3));
        assertEquals(3, LWInstinctRules.migrate(4));
        assertEquals(3, LWInstinctRules.migrate(9));
    }

    @Test
    void aResetSkillHoldsTheLadderBack() {
        assertEquals(1, LWInstinctRules.held(3, 0));
        assertEquals(2, LWInstinctRules.held(3, 1));
        assertEquals(3, LWInstinctRules.held(3, 2));
        assertEquals(0, LWInstinctRules.held(0, 0));
    }

    @Test
    void passedStepsWriteTheirRecordValue() {
        assertEquals(1, LWInstinctRules.after(0));
        assertEquals(2, LWInstinctRules.after(1));
        assertEquals(4, LWInstinctRules.after(2));
    }

    @Test
    void signAndMasteredGrantTheirSkillLevels() {
        assertEquals(1, LWInstinctRules.grants(1));
        assertEquals(2, LWInstinctRules.grants(2));
        assertEquals(0, LWInstinctRules.grants(0));
    }

    @Test
    void stepsOpenOnDivineKiPlusTheirOwnGates() {
        assertTrue(LWInstinctRules.available(0, true, true, false, 0, 0.0D));
        assertFalse(LWInstinctRules.available(0, true, false, false, 0, 0.0D));
        assertFalse(LWInstinctRules.available(0, false, true, false, 0, 0.0D));
        assertTrue(LWInstinctRules.available(1, true, true, true, 0, 0.0D));
        assertFalse(LWInstinctRules.available(1, true, true, false, 0, 0.0D));
        assertFalse(LWInstinctRules.available(2, true, true, true, 0, 100.0D));
        assertFalse(LWInstinctRules.available(2, true, true, true, 1, 74.9D));
        assertTrue(LWInstinctRules.available(2, true, true, true, 1, 75.0D));
        assertFalse(LWInstinctRules.available(3, true, true, true, 2, 100.0D));
    }

    @Test
    void prerequisiteLinesAgreeWithTheStartRule() {
        for (int step = 0; step <= 3; step++) {
            for (int ui = 0; ui <= 2; ui++) {
                for (double mastery : new double[] {0.0D, 49.9D, 75.0D, Double.NaN}) {
                    for (boolean divine : new boolean[] {false, true}) {
                        for (boolean meditated : new boolean[] {false, true}) {
                            for (boolean heavy : new boolean[] {false, true}) {
                                boolean all = !LWInstinctRules.prerequisites(step, divine,
                                        meditated, heavy, ui, mastery).containsValue(false);
                                if (step > 2) continue;
                                assertEquals(all, LWInstinctRules.available(step, divine,
                                        meditated, heavy, ui, mastery),
                                        "disagreement at step " + step);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void missingNamesTheGateThatBlocksStart() {
        assertEquals("need.done", LWInstinctRules.missing(3, true, true, true, 2, 100.0D));
        assertEquals("need.divine", LWInstinctRules.missing(0, false, true, false, 0, 0.0D));
        assertEquals("need.m1", LWInstinctRules.missing(0, true, false, false, 0, 0.0D));
        assertEquals("need.m2", LWInstinctRules.missing(1, true, true, false, 0, 0.0D));
        assertEquals("need.sign", LWInstinctRules.missing(2, true, true, true, 0, 100.0D));
        assertEquals("need.sign_mastery",
                LWInstinctRules.missing(2, true, true, true, 1, 74.9D));
        assertEquals("", LWInstinctRules.missing(2, true, true, true, 1, 75.0D));
    }

    @Test
    void plansMatchTheLadder() {
        LWInstinctRules.Plan dodge = LWInstinctRules.plan(0, 40, 30);
        assertEquals(1, dodge.sections());
        assertEquals(10, dodge.combos());
        assertEquals(40, dodge.windup(0));
        assertFalse(dodge.counters());
        LWInstinctRules.Plan sign = LWInstinctRules.plan(1, 40, 30);
        assertEquals(3, sign.sections());
        assertEquals(4, sign.combos());
        assertEquals(40, sign.windup(0));
        assertEquals(30, sign.windup(2));
        LWInstinctRules.Plan mastered = LWInstinctRules.plan(2, 40, 30);
        assertEquals(5, mastered.sections());
        assertTrue(mastered.counters());
        assertEquals(30, mastered.windup(4));
    }

    @Test
    void comboCountingFollowsThePlanKind() {
        LWInstinctRules.Plan noCounters = LWInstinctRules.plan(1, 40, 30);
        assertTrue(noCounters.counted(false, false));
        assertFalse(noCounters.counted(true, false));
        LWInstinctRules.Plan counters = LWInstinctRules.plan(2, 40, 30);
        assertTrue(counters.counted(true, true));
        assertFalse(counters.counted(true, false));
    }

    @Test
    void thrustHitsAlongItsLineOnly() {
        LWInstinctRules.P whis = new LWInstinctRules.P(0.0D, 1.0D, 0.0D);
        LWInstinctRules.P player = new LWInstinctRules.P(6.0D, 1.0D, 0.0D);
        LWInstinctRules.Attack thrust = new LWInstinctRules.Attack(0, whis, player, 0);
        assertTrue(thrust.hits(player));
        assertTrue(thrust.hits(new LWInstinctRules.P(9.0D, 1.0D, 0.0D)));
        assertFalse(thrust.hits(new LWInstinctRules.P(6.0D, 1.0D, 2.0D)));
        assertFalse(thrust.hits(new LWInstinctRules.P(6.0D, 4.0D, 0.0D)));
        assertFalse(thrust.hits(new LWInstinctRules.P(-3.0D, 1.0D, 0.0D)));
    }

    @Test
    void whirlAndGreatAreRadiusAttacks() {
        LWInstinctRules.P whis = new LWInstinctRules.P(0.0D, 1.0D, 0.0D);
        LWInstinctRules.P player = new LWInstinctRules.P(6.0D, 1.0D, 0.0D);
        LWInstinctRules.Attack whirl = new LWInstinctRules.Attack(1, whis, player, 0);
        assertTrue(whirl.hits(player));
        assertFalse(whirl.hits(new LWInstinctRules.P(6.0D, 4.0D, 0.0D)));
        assertFalse(whirl.hits(new LWInstinctRules.P(9.0D, 1.0D, 0.0D)));
        LWInstinctRules.Attack great = new LWInstinctRules.Attack(3, whis, player, 0);
        assertTrue(great.hits(new LWInstinctRules.P(10.0D, 1.0D, 0.0D)));
        assertFalse(great.hits(new LWInstinctRules.P(13.0D, 1.0D, 0.0D)));
    }

    @Test
    void everyVolleyGapLeavesExactlyOneSafeSlot() {
        LWInstinctRules.P whis = new LWInstinctRules.P(0.0D, 1.0D, 0.0D);
        LWInstinctRules.P player = new LWInstinctRules.P(6.0D, 1.0D, 0.0D);
        for (int gap = 0; gap < 6; gap++) {
            LWInstinctRules.Attack volley = new LWInstinctRules.Attack(2, whis, player, gap);
            assertTrue(volley.hits(player), "gap " + gap + " misses the centred player");
            assertFalse(volley.hits(LWInstinctRules.gapPoint(player, gap)),
                    "gap " + gap + " covers its own safe slot");
            assertFalse(volley.hits(new LWInstinctRules.P(12.0D, 1.0D, 0.0D)),
                    "gap " + gap + " hits a far position");
            assertTrue(volley.hits(LWInstinctRules.gapPoint(player, gap + 1)),
                    "gap " + gap + " leaves the next slot uncovered");
        }
    }

    @Test
    void theDodgeRollScalesAndClamps() {
        assertEquals(0.0D, LWInstinctRules.dodgeChance(0, 50.0D, 0, false, 0, DODGE));
        assertEquals(0.10D, LWInstinctRules.dodgeChance(1, 0.0D, 0, false, 0, DODGE), 1.0E-9);
        assertEquals(0.30D, LWInstinctRules.dodgeChance(1, 100.0D, 0, false, 0, DODGE), 1.0E-9);
        assertEquals(0.30D, LWInstinctRules.dodgeChance(2, 0.0D, 0, false, 0, DODGE), 1.0E-9);
        assertEquals(0.50D, LWInstinctRules.dodgeChance(2, 100.0D, 0, false, 0, DODGE), 1.0E-9);
        // The streak multiplies; the pvp factor halves; the clamp is 95%.
        assertTrue(LWInstinctRules.dodgeChance(1, 50.0D, 2, false, 3, DODGE)
                > LWInstinctRules.dodgeChance(1, 50.0D, 2, false, 0, DODGE));
        // base 0.10 + half the span (mastery 50) = 0.20, plus two lessons'
        // bonus (0.04), halved by the PvP factor = 0.12.
        assertEquals(0.12D, LWInstinctRules.dodgeChance(1, 50.0D, 2, true, 0, DODGE), 1.0E-9);
        assertTrue(LWInstinctRules.dodgeChance(1, 100.0D, 3, false, 9, DODGE) <= 0.95D);
    }

    @Test
    void theDodgeCostsAKiShare() {
        assertEquals(2.0F, LWInstinctRules.kiCost(1, 100.0F, DODGE));
        assertEquals(3.0F, LWInstinctRules.kiCost(2, 100.0F, DODGE));
        assertEquals(0.0F, LWInstinctRules.kiCost(1, 0.0F, DODGE));
    }

    @Test
    void readabilityFollowsTheAttackShape() {
        assertTrue(LWInstinctRules.readable(true, false, false, null, false, true));
        assertFalse(LWInstinctRules.readable(false, true, true, null, false, false));
        assertTrue(LWInstinctRules.readable(false, true, true, null, false, true));
        assertFalse(LWInstinctRules.readable(false, true, true, "kiblast", false, true));
        assertFalse(LWInstinctRules.readable(false, true, true, null, true, true));
    }
}
