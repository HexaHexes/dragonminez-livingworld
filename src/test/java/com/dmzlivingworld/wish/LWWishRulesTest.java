package com.dmzlivingworld.wish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dmzlivingworld.wish.LWWishRules.Idle;
import com.dmzlivingworld.wish.LWWishRules.Kind;
import com.dmzlivingworld.wish.LWWishRules.Mark;
import com.dmzlivingworld.wish.LWWishRules.Picks;
import com.dmzlivingworld.wish.LWWishRules.Spec;
import com.dmzlivingworld.wish.LWWishRules.Step;
import com.dmzlivingworld.wish.LWWishRules.Theme;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Issue #17 W1: the wish-rules corpus ported from Sparking's {@code WishRules.check()}
 * pure groups - the theme/mark table for the fourteen DMZ types, the idle detection,
 * the confirm matrix, the story-reset factor math, the pick model - plus the registry
 * invariants: Living World's wish types never collide with the DMZ types Sparking's
 * wishes ride, and every unknown type lands in the conservative confirm gate.
 */
class LWWishRulesTest {

    @Test
    void everyKnownTypeCarriesItsTheme() {
        for (String type : LWWishRules.DMZ_TYPES) {
            Kind kind = LWWishRules.classify(type, false);
            if ("command".equals(type)) {
                assertEquals(Theme.OTHER, kind.theme(), "command files under OTHER");
            } else {
                assertTrue(kind.theme() != Theme.OTHER, "type " + type + " has no theme");
            }
            assertFalse(kind.marks().contains(Mark.UNKNOWN),
                    "type " + type + " counted as unknown");
        }
    }

    /** Issue #17 W6: the companion wishes classify as pickable LIFE/ONLY_YOU rows. */
    @Test
    void theCompanionWishesClassifyAsLifeOnlyYou() {
        for (String type : List.of("livingworld_companion",
                "livingworld_companion_leave")) {
            Kind kind = LWWishRules.classify(type, false);
            assertEquals(Theme.LIFE, kind.theme(), type + " files under LIFE");
            assertFalse(kind.needsConfirm(), type + " must not demand the confirm gate");
            assertFalse(kind.marks().contains(Mark.UNKNOWN),
                    type + " counted as unknown");
            assertTrue(LWWishRules.LW_WISH_TYPES.contains(type));
        }
        // The DMZ parity table stays exactly fourteen.
        assertFalse(LWWishRules.dmzTypesDegenerate());
        assertEquals(14, LWWishRules.DMZ_TYPES.size());
    }

    @Test
    void thePinnedTableMatchesSparkingsThemes() {
        Object[][] expected = {
                {"attributes", Theme.POWER}, {"attributepoints", Theme.POWER},
                {"tps", Theme.POWER}, {"skill", Theme.POWER},
                {"item_list_wish", Theme.ITEMS}, {"item", Theme.ITEMS},
                {"multi_wish", Theme.ITEMS}, {"passivereset", Theme.CHARACTER},
                {"recustomize", Theme.CHARACTER}, {"relocatestats", Theme.CHARACTER},
                {"changedifficulty", Theme.STORY}, {"resetstory", Theme.STORY},
                {"revive", Theme.LIFE}, {"command", Theme.OTHER}};
        for (Object[] row : expected) {
            assertEquals(row[1], LWWishRules.classify((String) row[0], false).theme(),
                    "theme of " + row[0]);
        }
        assertEquals(14, LWWishRules.DMZ_TYPES.size());
        assertFalse(LWWishRules.dmzTypesDegenerate());
    }

    @Test
    void thePinnedMarksMatchSparkingsTable() {
        assertTrue(LWWishRules.classify("passivereset", false).marks().contains(Mark.CANNOT_UNDO));
        assertTrue(LWWishRules.classify("relocatestats", false).marks().contains(Mark.CANNOT_UNDO));
        assertTrue(LWWishRules.classify("resetstory", false).marks().contains(Mark.CANNOT_UNDO));
        assertTrue(LWWishRules.classify("revive", false).marks().contains(Mark.OTHERS));
        assertTrue(LWWishRules.classify("command", false).marks().contains(Mark.WORLD));
        assertTrue(LWWishRules.classify("command", false).marks().contains(Mark.OTHERS));
        for (String personal : List.of("attributes", "attributepoints", "tps", "skill",
                "item_list_wish", "item", "multi_wish", "recustomize", "changedifficulty")) {
            assertTrue(LWWishRules.classify(personal, false).marks().contains(Mark.ONLY_YOU),
                    personal + " is only ever the caller's");
            assertFalse(LWWishRules.classify(personal, false).marks().contains(Mark.OTHERS));
        }
    }

    @Test
    void unknownTypesLandInOtherBehindTheConfirmGate() {
        Kind unknown = LWWishRules.classify("something_new", false);
        assertEquals(Theme.OTHER, unknown.theme());
        assertTrue(unknown.marks().contains(Mark.UNKNOWN));
        assertTrue(unknown.needsConfirm());
        assertTrue(LWWishRules.classify(null, false).marks().contains(Mark.UNKNOWN));
    }

    @Test
    void theDragonLockShowsButNothingElseLocks() {
        assertTrue(LWWishRules.classify("revive", true).marks().contains(Mark.LOCKED));
        assertFalse(LWWishRules.classify("item", false).marks().contains(Mark.LOCKED));
        assertFalse(LWWishRules.classify("item", true).needsConfirm(),
                "a lock alone is not a consequence");
    }

    @Test
    void theConfirmMatrixAsksOnlyForConsequentialWishes() {
        List<String> asks = List.of("passivereset", "relocatestats", "resetstory", "revive",
                "command");
        for (String type : LWWishRules.DMZ_TYPES) {
            boolean confirm = LWWishRules.needsConfirm(List.of(LWWishRules.classify(type, false)));
            assertEquals(asks.contains(type), confirm, "confirmation for " + type);
        }
    }

    @Test
    void oneIrreversibleWishAmongHarmlessOnesStillAsks() {
        assertFalse(LWWishRules.needsConfirm(
                List.of(LWWishRules.classify("item_list_wish", false),
                        LWWishRules.classify("attributes", false))),
                "items and power alone ask for a confirmation");
        assertTrue(LWWishRules.needsConfirm(
                List.of(LWWishRules.classify("item_list_wish", false),
                        LWWishRules.classify("resetstory", false),
                        LWWishRules.classify("attributes", false))),
                "one irreversible wish among three does not ask");
        assertFalse(LWWishRules.needsConfirm(List.of()), "nothing chosen asks for a confirmation");
    }

    @Test
    void idleDetectionNamesWhyASkillWishDoesNothing() {
        assertEquals(Idle.SKILL_REACHED, LWWishRules.idle("skill", 0, true, 3, 3));
        assertEquals(Idle.SKILL_REACHED, LWWishRules.idle("skill", 0, true, 5, 3));
        assertEquals(Idle.NONE, LWWishRules.idle("skill", 0, true, 2, 3));
        assertEquals(Idle.NO_CHARACTER, LWWishRules.idle("skill", 0, false, 0, 3));
    }

    @Test
    void idleDetectionNamesAnAmountOfNothing() {
        assertEquals(Idle.NOTHING_GIVEN, LWWishRules.idle("attributes", 0, true, 0, 0));
        assertEquals(Idle.NOTHING_GIVEN, LWWishRules.idle("attributepoints", -2, true, 0, 0));
        assertEquals(Idle.NOTHING_GIVEN, LWWishRules.idle("tps", 0, true, 0, 0));
        assertEquals(Idle.NONE, LWWishRules.idle("attributes", 5, true, 0, 0));
        assertEquals(Idle.NONE, LWWishRules.idle("tps", 500, true, 0, 0));
    }

    @Test
    void wishesWithoutNumbersAreNeverIdle() {
        for (String type : List.of("item", "item_list_wish", "multi_wish", "revive", "command",
                "resetstory", "passivereset")) {
            assertEquals(Idle.NONE, LWWishRules.idle(type, 0, true, 0, 0),
                    "a " + type + " wish is called idle on numbers it does not have");
        }
        assertEquals(Idle.NONE, LWWishRules.idle(null, 0, true, 0, 0));
    }

    @Test
    void anIdleWishIsMarkedNoEffectAndAskedAbout() {
        Kind idleItem = LWWishRules.classify("attributes", false, Idle.NOTHING_GIVEN);
        assertTrue(idleItem.marks().contains(Mark.NO_EFFECT));
        assertTrue(idleItem.needsConfirm());
        assertFalse(idleItem.marks().contains(Mark.LOCKED));
        assertFalse(LWWishRules.classify("attributes", false, Idle.NONE).needsConfirm(),
                "Gegenprobe: a wish with an effect now asks for a confirmation");
    }

    @Test
    void theStoryResetFactorFollowsDmzMath() {
        double[][] cases = {
                {0.5, 0, 1, 0.5}, {0.5, 1, 1, 0.25}, {0.5, 0, 2, 0.25}, {0.5, 2, 1, 0.125},
                {0.75, 2, 1, 0.421875}, {1.0, 3, 1, 1.0}, {0.5, 0, 0, 1.0}};
        for (double[] c : cases) {
            double got = LWWishRules.storyFactor(c[0], (int) c[1], (int) c[2]);
            assertTrue(Math.abs(got - c[3]) <= 1.0E-12,
                    "story factor " + c[0] + "^(" + (int) c[1] + "+" + (int) c[2] + ") = " + got);
        }
    }

    @Test
    void anUnknownServerValueReadsAsUnknownAndNoResetAsOne() {
        assertTrue(Double.isNaN(LWWishRules.storyFactor(null, 0, 1)));
        assertEquals(1.0D, LWWishRules.storyFactor(null, 0, 0));
        assertTrue(Double.isNaN(LWWishRules.storyFactor(Double.NaN, 2, 1)),
                "a broken server value over resets reads as unknown, not as one");
        assertEquals(1.0D, LWWishRules.storyFactor(0.5, -3, -1), "negative counts clamp to none");
        assertEquals(0.5D, LWWishRules.storyFactor(0.5, -3, 1));
    }

    @Test
    void factorTextReadsExactTwoDigitOrUnknown() {
        assertEquals("0.5", LWWishRules.factorText(0.5));
        assertEquals("0.125", LWWishRules.factorText(0.125));
        assertEquals("?", LWWishRules.factorText(Double.NaN));
        assertFalse("0".equals(LWWishRules.factorText(Math.pow(0.5, 12))),
                "a tiny factor is not rendered as zero");
    }

    // ------------------------------------------------------- pick model corpus

    @Test
    void aSingleWishDragonReplacesAndTakesBack() {
        Picks shenron = Picks.of(1, List.of(new Spec(true, 0), new Spec(true, 0),
                new Spec(true, 0), new Spec(true, 0)));
        shenron.add(0);
        shenron.add(3);
        assertEquals(List.of(3), shenron.indices());
        assertEquals(List.of(List.of()), shenron.targets());
        shenron.add(3);
        assertEquals(List.of(), shenron.indices());
        assertEquals(List.of(), shenron.targets());
    }

    @Test
    void repeatableEntriesStackAndNonRepeatableOnesToggle() {
        Picks porunga = Picks.of(3,
                List.of(new Spec(true, 0), new Spec(false, 0), new Spec(true, 0)));
        porunga.add(0);
        porunga.add(0);
        porunga.add(0);
        porunga.add(2);
        assertEquals(List.of(0, 0, 0), porunga.indices());
        porunga.removeLastOf(0);
        porunga.add(1);
        porunga.add(1);
        assertEquals(List.of(0, 0), porunga.indices(), "non-repeatable toggles");
        porunga.add(1);
        assertEquals(List.of(0, 0, 1), porunga.indices(),
                "the toggle freed the slot for a fresh pick");
    }

    @Test
    void aCappedListRefusesPicksPastTheDragonCount() {
        Picks porunga = Picks.of(2, List.of(new Spec(true, 0), new Spec(true, 0)));
        porunga.add(0);
        porunga.add(1);
        porunga.add(0);
        assertEquals(List.of(0, 1), porunga.indices());
        porunga.add(9);
        assertEquals(List.of(0, 1), porunga.indices(), "out-of-range indices are ignored");
    }

    @Test
    void aReviveWithoutTargetsIsLocked() {
        Picks life = Picks.of(3,
                List.of(new Spec(true, 0), new Spec(true, 3), new Spec(true, 1)));
        assertFalse(life.anyTargets());
        assertTrue(life.locked(1));
        life.add(1);
        assertEquals(List.of(), life.indices(), "revive locked without targets");
    }

    @Test
    void reviveSlotsWalkTheTargetPickerOneByOne() {
        UUID a = new UUID(1L, 1L);
        UUID b = new UUID(2L, 2L);
        UUID c = new UUID(3L, 3L);
        Picks life = Picks.of(3,
                List.of(new Spec(true, 0), new Spec(true, 3), new Spec(true, 1)));
        life.setTargets(List.of(a, b, c));
        assertFalse(life.locked(1));
        life.add(0);
        life.add(1);
        life.add(2);
        assertEquals(Step.PICKER, life.confirmPressed());
        assertEquals(1, life.pickerSlot());
        life.togglePick(b);
        life.togglePick(a);
        assertEquals(Step.PICKER, life.confirmPressed());
        assertEquals(2, life.pickerSlot(), "second revive slot opens the target choice");
        life.togglePick(a);
        life.togglePick(c);
        assertEquals(Step.READY, life.confirmPressed(), "all targets chosen");
        assertEquals(List.of(0, 1, 2), life.indices());
        assertEquals(List.of(List.of(), List.of(b, a), List.of(c)), life.targets());
    }

    @Test
    void thePickerHonorsMaxTargetsAndRosterChanges() {
        UUID a = new UUID(1L, 1L);
        UUID b = new UUID(2L, 2L);
        Picks life = Picks.of(1, List.of(new Spec(true, 2)));
        life.setTargets(List.of(a, b));
        life.add(0);
        assertEquals(Step.PICKER, life.confirmPressed());
        life.togglePick(a);
        life.togglePick(b);
        life.togglePick(new UUID(4L, 4L));
        assertEquals(List.of(a, b), life.pickerPicks(), "a two-target picker refuses a third");
        life.togglePick(a);
        assertEquals(List.of(b), life.pickerPicks(), "picks toggle back off");
        Picks single = Picks.of(1, List.of(new Spec(true, 1)));
        single.setTargets(List.of(a, b));
        single.add(0);
        single.confirmPressed();
        single.togglePick(a);
        single.togglePick(b);
        assertEquals(List.of(b), single.pickerPicks(), "a one-target picker replaces");
        single.closePicker();
        assertFalse(single.pickerOpen());
    }

    @Test
    void aVanishedTargetRosterDropsThePicksThatNeededIt() {
        UUID a = new UUID(1L, 1L);
        Picks life = Picks.of(3,
                List.of(new Spec(true, 0), new Spec(true, 3), new Spec(true, 1)));
        life.setTargets(List.of(a));
        life.add(0);
        life.add(1);
        life.add(2);
        life.setTargets(List.of());
        assertEquals(List.of(0), life.indices(), "targets gone");
        assertEquals(List.of(List.of()), life.targets());
        assertTrue(life.locked(1));
    }

    @Test
    void fewerPicksThanTheDragonGrantsSendNothing() {
        Picks short3 = Picks.of(3, List.of(new Spec(true, 0)));
        short3.add(0);
        assertEquals(Step.NONE, short3.confirmPressed(),
                "fewer picks than the dragon's count would send");
    }

    // -------------------------------------------------------- registry invariants

    @Test
    void livingWorldWishTypesNeverCollideWithTheDmzTypes() {
        assertFalse(LWWishRules.lwTypesCollide(),
                "LW's wish type ids collide with DMZ's/Sparking's");
        for (String lw : LWWishRules.LW_WISH_TYPES) {
            assertFalse(LWWishRules.DMZ_TYPES.contains(lw), lw + " rides a DMZ type id");
        }
        assertEquals(4, LWWishRules.LW_WISH_TYPES.size());
    }

    /** W6: the LW types classify from their own table - revive reaches others. */
    @Test
    void livingWorldWishTypesClassifyFromTheLwTable() {
        Kind revive = LWWishRules.classify("livingworld_revive_fighter", false);
        assertEquals(Theme.LIFE, revive.theme());
        assertTrue(revive.marks().contains(Mark.OTHERS));
        assertTrue(revive.needsConfirm(), "a revive reaches beyond the wisher");
        Kind clear = LWWishRules.classify("livingworld_clear_wanted", false);
        assertEquals(Theme.LIFE, clear.theme());
        assertFalse(clear.needsConfirm());
    }
}
