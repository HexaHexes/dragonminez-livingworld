package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Issue #16 T7: the master-trial decision math mirrors Sparking's FormPathRules
 * self-check corpus - the offer table per teacher and race, the pass thresholds
 * of every mechanical family, the stage ladders, the grants, the legacy quest
 * fallback and a needs sweep that a fully-qualified character passes everywhere
 * while a fresh one fails everywhere it should.
 */
class LWTrialRulesTest {

    private static LWTrialRules.Stats stats(Map<String, Integer> skills,
            Map<String, Integer> masteries, Map<String, Boolean> quests, String race,
            boolean tail, boolean divineKi, boolean androidUpgraded, String activeForm) {
        return new LWTrialRules.Stats() {
            @Override public int skill(String id) {
                return skills.getOrDefault(id, 0);
            }

            @Override public int mastery(String group, String form) {
                if (masteries.containsKey(group + ":" + form)) {
                    return masteries.get(group + ":" + form);
                }
                return masteries.getOrDefault(group + ":*", 0);
            }

            @Override public boolean questDone(String questId) {
                return questId != null && !questId.isEmpty()
                        && quests.getOrDefault(questId, false);
            }

            @Override public String race() {
                return race;
            }

            @Override public boolean hasTail() {
                return tail;
            }

            @Override public boolean hasDivineKi() {
                return divineKi;
            }

            @Override public boolean androidUpgraded() {
                return androidUpgraded;
            }

            @Override public String activeForm() {
                return activeForm;
            }
        };
    }

    @Test
    void offerTablePerTeacherAndRace() {
        assertEquals(List.of(LWTrialRules.Kind.BEAST), LWTrialRules.kinds("gohan", "saiyan"));
        assertEquals(List.of(LWTrialRules.Kind.GOLDEN, LWTrialRules.Kind.BLACK),
                LWTrialRules.kinds("frieza", "frostdemon"));
        assertEquals(List.of(LWTrialRules.Kind.LB, LWTrialRules.Kind.SSJ5),
                LWTrialRules.kinds("goku", "saiyan"));
        assertEquals(List.of(LWTrialRules.Kind.MAJUUB), LWTrialRules.kinds("goku", "human"));
        assertEquals(List.of(LWTrialRules.Kind.POTENTIAL),
                LWTrialRules.kinds("oldkai", "namekian"));
        assertEquals(List.of(LWTrialRules.Kind.KIBITO), LWTrialRules.kinds("oldkai", "glind"));
        assertEquals(List.of(LWTrialRules.Kind.SUPER17), LWTrialRules.kinds("gero", "human"));
        assertEquals(List.of(LWTrialRules.Kind.CELL_NAMEK, LWTrialRules.Kind.CELL_FROST),
                LWTrialRules.kinds("cell", "bioandroid"));
        assertEquals(List.of(LWTrialRules.Kind.XFACTOR3, LWTrialRules.Kind.XFACTOR4),
                LWTrialRules.kinds("broly", "saiyan"));
        // Zamasu offers the blade to every race; whis is never a trial teacher.
        assertEquals(List.of(LWTrialRules.Kind.BLADE), LWTrialRules.kinds("zamasu", "glind"));
        assertEquals(List.of(LWTrialRules.Kind.BLADE), LWTrialRules.kinds("zamasu", "saiyan"));
        assertTrue(LWTrialRules.kinds("whis", "saiyan").isEmpty());
        assertTrue(LWTrialRules.kinds("gohan", "human").isEmpty());
        assertTrue(LWTrialRules.kinds("gohan", "").isEmpty());
    }

    @Test
    void familiesMatchTheBodies() {
        assertEquals(LWTrialRules.Family.EDGE, LWTrialRules.family(LWTrialRules.Kind.BEAST));
        assertEquals(LWTrialRules.Family.EDGE, LWTrialRules.family(LWTrialRules.Kind.SSJ5));
        assertEquals(LWTrialRules.Family.BLADE, LWTrialRules.family(LWTrialRules.Kind.BLADE));
        assertEquals(LWTrialRules.Family.STANCE, LWTrialRules.family(LWTrialRules.Kind.MAJUUB));
        assertEquals(LWTrialRules.Family.ABSORB,
                LWTrialRules.family(LWTrialRules.Kind.CELL_NAMEK));
        assertEquals(LWTrialRules.Family.CONTROL, LWTrialRules.family(LWTrialRules.Kind.GOLDEN));
        assertEquals(LWTrialRules.Family.INSTANT,
                LWTrialRules.family(LWTrialRules.Kind.KIBITO));
        assertEquals(LWTrialRules.Family.RITUAL, LWTrialRules.family(LWTrialRules.Kind.LB));
        // Only the arena bodies are sparring runs.
        assertFalse(LWTrialRules.sparring(LWTrialRules.Kind.GOLDEN));
        assertFalse(LWTrialRules.sparring(LWTrialRules.Kind.KIBITO));
        assertFalse(LWTrialRules.sparring(LWTrialRules.Kind.LB));
        assertTrue(LWTrialRules.sparring(LWTrialRules.Kind.MAJUUB));
        assertTrue(LWTrialRules.sparring(LWTrialRules.Kind.SUPER17));
    }

    @Test
    void edgeBoutThresholds() {
        assertTrue(LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 15, 6));
        assertFalse(LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 14, 6));
        assertFalse(LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 15, 5));
        // Every edge hit came from a hit - an edge count above hits is impossible play.
        assertFalse(LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 15, 16));
        assertTrue(LWTrialRules.edgePassed(LWTrialRules.Kind.SSJ5, 20, 8));
        assertFalse(LWTrialRules.edgePassed(LWTrialRules.Kind.SSJ5, 20, 7));
        // Thresholds, not exact counts: exceeding a floor still passes.
        assertTrue(LWTrialRules.edgePassed(LWTrialRules.Kind.BEAST, 20, 8));
    }

    @Test
    void stanceDanceBudget() {
        assertTrue(LWTrialRules.stancePassed(8, 3));
        assertFalse(LWTrialRules.stancePassed(7, 3));
        assertFalse(LWTrialRules.stancePassed(8, 4));
        assertTrue(LWTrialRules.stancePassed(9, 0));
        assertEquals(60, LWTrialRules.STANCE_GUARD_TICKS);
        assertEquals(80, LWTrialRules.STANCE_OPEN_TICKS);
        assertEquals(50, LWTrialRules.STANCE_COUNTER_TICKS);
        assertEquals(40, LWTrialRules.STANCE_TELEGRAPH_TICKS);
    }

    @Test
    void absorbHoldAndFloor() {
        assertTrue(LWTrialRules.absorbPassed(40));
        assertFalse(LWTrialRules.absorbPassed(39));
        assertEquals(40, LWTrialRules.absorbStep(35));
        assertEquals(40, LWTrialRules.absorbStep(40));
        assertEquals(6.0D, LWTrialRules.absorbFloor(40.0D));
        assertEquals(0.15D, LWTrialRules.ABSORB_AT);
    }

    @Test
    void stageLadders() {
        assertEquals(1, LWTrialRules.hellStage(0));
        assertEquals(2, LWTrialRules.hellStage(1));
        assertEquals(3, LWTrialRules.hellStage(2));
        assertEquals(0, LWTrialRules.hellStage(3));
        assertEquals(0, LWTrialRules.hellStage(4));
        assertEquals(1, LWTrialRules.sampleStage(0));
        assertEquals(2, LWTrialRules.sampleStage(1));
        assertEquals(0, LWTrialRules.sampleStage(2));
        assertEquals(1, LWTrialRules.frostTarget(0));
        assertEquals(2, LWTrialRules.frostTarget(1));
    }

    @Test
    void pagesAndGrants() {
        assertEquals("beast", LWTrialRules.page(LWTrialRules.Kind.BEAST, 0));
        assertEquals("cell_namek.2", LWTrialRules.page(LWTrialRules.Kind.CELL_NAMEK, 2));
        assertEquals("super17.3", LWTrialRules.page(LWTrialRules.Kind.SUPER17, 3));
        assertEquals("beastforms", LWTrialRules.grant(LWTrialRules.Kind.BEAST, 0).skill());
        assertEquals(1, LWTrialRules.grant(LWTrialRules.Kind.BEAST, 0).level());
        assertEquals("friezabiodata", LWTrialRules.grant(LWTrialRules.Kind.CELL_FROST, 2).skill());
        assertEquals(2, LWTrialRules.grant(LWTrialRules.Kind.CELL_FROST, 2).level());
        assertEquals("hellfusion", LWTrialRules.grant(LWTrialRules.Kind.SUPER17, 3).skill());
        assertEquals(3, LWTrialRules.grant(LWTrialRules.Kind.SUPER17, 3).level());
        assertEquals("godforms", LWTrialRules.grant(LWTrialRules.Kind.KIBITO, 0).skill());
        assertEquals(2, LWTrialRules.grant(LWTrialRules.Kind.KIBITO, 0).level());
        assertEquals("superforms",
                LWTrialRules.grant(LWTrialRules.Kind.LB, 0).skill());
        assertEquals(LWTrialRules.LIMIT_BREAKER_FP_LEVEL + 1,
                LWTrialRules.grant(LWTrialRules.Kind.LB, 0).level());
    }

    @Test
    void requiredStancesAndLocks() {
        assertEquals("oozaru", LWTrialRules.requiredStance(LWTrialRules.Kind.SSJ5).group());
        assertEquals("supersaiyan4lb",
                LWTrialRules.requiredStance(LWTrialRules.Kind.SSJ5).form());
        assertNull(LWTrialRules.requiredStance(LWTrialRules.Kind.BEAST));
        assertNull(LWTrialRules.requiredStance(LWTrialRules.Kind.KIBITO));
        assertEquals("dmzsparking_af:ssj5",
                LWTrialRules.nativeLock(LWTrialRules.Kind.SSJ5));
        assertNull(LWTrialRules.nativeLock(LWTrialRules.Kind.XFACTOR3));
    }

    @Test
    void legacyQuestFallback() {
        Map<String, Boolean> quests = new HashMap<>();
        quests.put("movies_saga:105", true);
        LWTrialRules.Stats stats = stats(Map.of(), Map.of(), quests, "saiyan", true,
                true, false, "ssjfullpower");
        assertTrue(LWTrialRules.questDone(stats, "dmzsparking_s6_broly:5"));
        quests.put("dmzsparking_s6_broly:5", true);
        quests.remove("movies_saga:105");
        LWTrialRules.Stats modern = stats(Map.of(), Map.of(), quests, "saiyan", true,
                true, false, "ssjfullpower");
        assertTrue(LWTrialRules.questDone(modern, "dmzsparking_s6_broly:5"));
        LWTrialRules.Stats neither = stats(Map.of(), Map.of(), Map.of(), "saiyan", true,
                true, false, "ssjfullpower");
        assertFalse(LWTrialRules.questDone(neither, "dmzsparking_s6_broly:5"));
    }

    @Test
    void qualifiedCharacterPassesEveryNeedsRow() {
        for (LWTrialRules.Kind kind : LWTrialRules.Kind.values()) {
            Map<String, Integer> skills = new HashMap<>();
            skills.put("potentialunlock", LWTrialRules.GURU_POTENTIAL);
            skills.put("kimanipulation", 1);
            skills.put("kicontrol", 1);
            skills.put("beastforms", 0);
            skills.put("frostgodforms", 0);
            skills.put("majuubstyle", 0);
            skills.put("dmzsparking_af", 0);
            skills.put("godforms", 1);
            skills.put("divineblade", 0);
            skills.put("superforms", LWTrialRules.LIMIT_BREAKER_FP_LEVEL);
            skills.put("legendaryforms", 3);
            skills.put("piccolobiodata", 0);
            skills.put("friezabiodata", 0);
            skills.put("hellfusion", 0);
            skills.put("androidforms", 2);
            // The kind-specific rows that cannot hold for one fixed character:
            // races, the android split, and the level-locked form targets.
            String race = "saiyan";
            boolean android = false;
            switch (kind) {
                case MAJUUB -> race = "human";
                case POTENTIAL -> race = "namekian";
                case KIBITO -> race = "glind";
                case CELL_NAMEK, CELL_FROST -> race = "bioandroid";
                case SUPER17 -> {
                    race = "human";
                    android = true;
                }
                default -> {
                }
            }
            switch (kind) {
                case BLACK -> skills.put("frostgodforms", 1);
                case POTENTIAL -> skills.put("godforms", 0);
                case XFACTOR4 -> skills.put("legendaryforms", 4);
                default -> {
                }
            }
            Map<String, Boolean> quests = new HashMap<>();
            quests.put("gt_saga:17", true);
            quests.put("gt_saga:30", true);
            quests.put("gt_saga", true);
            quests.put("buu_saga", true);
            quests.put("dmzsparking_s5_top:35", true);
            quests.put("dmzsparking_s6_broly:5", true);
            quests.put("dmzsparking_s4_black:12", true);
            quests.put("dmzsparking_s7_superhero:5", true);
            quests.put("dmzsparking_s2_rof:8", true);
            quests.put("dmzsparking_s2_rof", true);
            for (int stage : new int[] {0, 1, 2, 3}) {
                final String kindRace = race;
                final boolean kindAndroid = android;
                final Map<String, Integer> kindSkills = Map.copyOf(skills);
                LWTrialRules.Stats stats = new LWTrialRules.Stats() {
                    @Override public int skill(String id) {
                        return kindSkills.getOrDefault(id, 0);
                    }

                    @Override public int mastery(String group, String form) {
                        return 100;
                    }

                    @Override public boolean questDone(String questId) {
                        return quests.getOrDefault(questId, false);
                    }

                    @Override public String race() {
                        return kindRace;
                    }

                    @Override public boolean hasTail() {
                        return true;
                    }

                    @Override public boolean hasDivineKi() {
                        return true;
                    }

                    @Override public boolean androidUpgraded() {
                        return kindAndroid;
                    }

                    @Override public String activeForm() {
                        return "ultimate";
                    }
                };
                List<LWTrialRules.Need> unmet = LWTrialRules.unmet(kind, stage, stats);
                assertTrue(unmet.isEmpty(),
                        kind + " stage " + stage + " unmet: " + unmet);
            }
        }
    }

    @Test
    void purchaseGateCoversTheTrialSkills() {
        // Every trial-granted skill is earned-only from its first level.
        for (String skill : List.of("beastforms", "frostgodforms", "dmzsparking_af",
                "divineblade", "majuubstyle", "godforms", "hellfusion",
                "piccolobiodata", "friezabiodata")) {
            assertTrue(LWTrialRules.purchaseSkipsTrial(skill, 0),
                    skill + " level 1 must be earned");
            assertEquals(1, LWTrialRules.earnedFrom(skill));
        }
        // Legendary forms are buyable to three, earned at four and five.
        assertFalse(LWTrialRules.purchaseSkipsTrial("legendaryforms", 2));
        assertTrue(LWTrialRules.purchaseSkipsTrial("legendaryforms", 3));
        assertEquals(4, LWTrialRules.earnedFrom("legendaryforms"));
        // Superforms are buyable to the SSJ4 FP ceiling, earned beyond it.
        assertFalse(LWTrialRules.purchaseSkipsTrial("superforms",
                LWTrialRules.LIMIT_BREAKER_FP_LEVEL - 1));
        assertTrue(LWTrialRules.purchaseSkipsTrial("superforms",
                LWTrialRules.LIMIT_BREAKER_FP_LEVEL));
        // Unrelated skills never gate.
        assertFalse(LWTrialRules.purchaseSkipsTrial("kicontrol", 0));
        assertFalse(LWTrialRules.purchaseSkipsTrial("kimanipulation", 5));
        assertEquals(0, LWTrialRules.earnedFrom("kicontrol"));
        assertEquals(0, LWTrialRules.earnedFrom(null));
    }

    @Test
    void freshCharacterFailsTheKindNeeds() {
        LWTrialRules.Stats fresh = stats(Map.of(), Map.of(), Map.of(), "saiyan",
                false, false, false, "");
        for (LWTrialRules.Kind kind : LWTrialRules.Kind.values()) {
            assertFalse(LWTrialRules.unmet(kind, 1, fresh).isEmpty(),
                    kind + " should have unmet needs for a fresh character");
        }
        // And a wrongly-raced character fails the race row specifically.
        LWTrialRules.Stats namekian = stats(Map.of(), Map.of(), Map.of(), "namekian",
                false, false, false, "");
        List<LWTrialRules.Need> unmet = LWTrialRules.unmet(LWTrialRules.Kind.BEAST, 0, namekian);
        assertEquals("race_saiyan", unmet.get(0).key());
    }
}
