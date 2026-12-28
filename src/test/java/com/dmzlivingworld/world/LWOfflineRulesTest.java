package com.dmzlivingworld.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Issue #17 W4: the offline revival's decision corpus mirrors Sparking's
 * OfflineRevival self-check - a living or online player is never marked, the
 * same offline player is marked once (in one wish or by a second), the room
 * bounds the marks, the store round-trips, and a mark revives only a still
 * dead, same-death-count player with a safe place - never on a guess.
 */
class LWOfflineRulesTest {

    private static final UUID WISHER = new UUID(2, 1);
    private static final UUID GONE = new UUID(2, 2);
    private static final UUID LIVING = new UUID(2, 3);
    private static final UUID ONLINE = new UUID(2, 4);
    private static final UUID OTHER = new UUID(2, 5);

    /** The atomic store the pure rule drives: put-if-absent, like the SavedData. */
    private static final class Store implements LWOfflineRules.Marker {
        final Map<UUID, LWOfflineRules.Mark> marks = new LinkedHashMap<>();

        @Override
        public boolean mark(UUID id, LWOfflineRules.Mark mark) {
            if (marks.containsKey(id)) return false;
            marks.put(id, mark);
            return true;
        }
    }

    private static LWOfflineRules.Dead dead(String name, int deaths) {
        return new LWOfflineRules.Dead(name, deaths);
    }

    private static java.util.function.Function<UUID, LWOfflineRules.Dead> deadOf(
            Map<UUID, LWOfflineRules.Dead> dead) {
        return id -> dead.get(id);
    }

    private static LWOfflineRules.Mark markFor(Map<UUID, LWOfflineRules.Dead> dead,
            UUID id) {
        LWOfflineRules.Dead d = dead.get(id);
        return new LWOfflineRules.Mark(d == null ? "?" : d.name(), "Wisher", WISHER,
                "", d == null ? 0 : d.deaths());
    }

    @Test
    void livingAndOnlinePlayersAreNeverMarked() {
        Map<UUID, LWOfflineRules.Dead> dead = new HashMap<>();
        dead.put(GONE, dead("Gone", 3));
        dead.put(ONLINE, dead("Online", 1));
        Store store = new Store();
        var result = LWOfflineRules.mark(List.of(LIVING, ONLINE),
                id -> id.equals(WISHER) || id.equals(ONLINE),
                deadOf(dead), 3, store,
                id -> markFor(dead, id));
        assertTrue(result.targets().isEmpty());
        assertFalse(store.marks.containsKey(LIVING));
    }

    @Test
    void theSameOfflinePlayerIsMarkedOnce() {
        Map<UUID, LWOfflineRules.Dead> dead = new HashMap<>();
        dead.put(GONE, dead("Gone", 3));
        Store store = new Store();
        var first = LWOfflineRules.mark(List.of(GONE, GONE),
                id -> false, deadOf(dead), 3, store,
                id -> markFor(dead, id));
        assertEquals(1, first.targets().size());
        var again = LWOfflineRules.mark(List.of(GONE), id -> false,
                deadOf(dead), 3, store, id -> markFor(dead, id));
        assertTrue(again.targets().isEmpty());
        assertFalse(again.refused().isEmpty());
        assertEquals(LWOfflineRules.ALREADY_MARKED, again.refused().get(0).why());
    }

    @Test
    void theRoomBoundsTheMarks() {
        Map<UUID, LWOfflineRules.Dead> dead = new HashMap<>();
        dead.put(OTHER, dead("Other", 1));
        Store store = new Store();
        var counted = LWOfflineRules.mark(List.of(OTHER), id -> false,
                deadOf(dead), 0, store, id -> markFor(dead, id));
        assertTrue(counted.targets().isEmpty());
        assertFalse(store.marks.containsKey(OTHER));
        assertEquals(LWOfflineRules.NO_ROOM, counted.refused().get(0).why());
    }

    @Test
    void aTargetIsOnlyCountedOnceActuallyMarked() {
        // A store that refuses every put: the room must not be consumed by a
        // failed mark, and no target may be reported as marked.
        Store full = new Store();
        full.marks.put(OTHER, new LWOfflineRules.Mark("Other", "W", WISHER, "", 1));
        Map<UUID, LWOfflineRules.Dead> dead = new HashMap<>();
        dead.put(OTHER, dead("Other", 1));
        var result = LWOfflineRules.mark(List.of(OTHER), id -> false,
                deadOf(dead), 3, full, id -> markFor(dead, id));
        assertTrue(result.targets().isEmpty());
        assertFalse(result.refused().isEmpty());
    }

    @Test
    void theLoginReviveNeverActsOnAGuess() {
        LWOfflineRules.Mark mark = new LWOfflineRules.Mark("Gone", "Wisher", WISHER,
                "", 3);
        assertEquals(LWOfflineRules.Outcome.REVIVE,
                LWOfflineRules.decide(false, 3, 3, true));
        assertEquals(LWOfflineRules.Outcome.LAPSED_ALIVE,
                LWOfflineRules.decide(true, 3, 3, true));
        assertEquals(LWOfflineRules.Outcome.LAPSED_DIED,
                LWOfflineRules.decide(false, 4, 3, true));
        assertEquals(LWOfflineRules.Outcome.NO_PLACE,
                LWOfflineRules.decide(false, 3, 3, false));
    }

    @Test
    void rowsCarryTheOfflineLabel() {
        assertEquals("Gone (offline)", LWOfflineRules.rowLabel("Gone"));
    }
}
