package com.dmzlivingworld.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Pure decision math for Living World's offline revival store (issue #17 W4),
 * re-implemented from Sparking's {@code OfflineRevival} rules on Living
 * World's surface: who may be marked (offline, not already marked, inside the
 * wish's target room) and what a mark does at the next login (revive near
 * where they fell, or lapse - the wish must never act on a guess). The store
 * and the world I/O live in {@link LWOfflineRevival}; this class only answers
 * questions so the whole corpus is unit testable without a Minecraft
 * bootstrap.
 */
public final class LWOfflineRules {
    /** The reach around the death place the revival searches for footing. */
    public static final int REACH = 16;
    /** Ticks the login revival waits for DMZ's storage load before deferring. */
    public static final int LOAD_PATIENCE_TICKS = 1200;
    /** The offline row label in the shared offer list. */
    public static final String LABEL = " (offline)";

    /** Refusal reasons (Sparking's strings, quoted). */
    public static final String ALREADY_MARKED = "a wish already waits for their login";
    public static final String NO_ROOM = "this wish has no target left";

    private LWOfflineRules() {}

    /** An offline dead person: the display name and the death counter at note time. */
    public record Dead(String name, int deaths) {}

    /** One pending login revival: who wished it, for which dragon, at which death count. */
    public record Mark(String name, String by, UUID byId, String dragon, int deaths) {}

    /** The result of a mark pass: the newly marked ids plus the refusals. */
    public record Marked(List<UUID> targets, List<Refusal> refused) {
        public static final Marked NONE = new Marked(List.of(), List.of());

        public boolean isEmpty() {
            return targets.isEmpty() && refused.isEmpty();
        }
    }

    /** One refused target: the name and the reason. */
    public record Refusal(String name, String why) {}

    /** What the login does with a mark. */
    public enum Outcome {
        NONE, REVIVE, LAPSED_ALIVE, LAPSED_DIED, NO_PLACE
    }

    /** The store's atomic put: true when the mark was newly placed. */
    public interface Marker {
        boolean mark(UUID id, Mark mark);
    }

    /**
     * Marks the markable targets of a revive wish: online players are skipped
     * (they can be revived in person), the atomic put refuses an already-marked
     * target, and over-room targets are refused with their names so the wisher
     * sees who was not covered. A target is only counted once it is actually
     * marked - a failed put must not spend the wisher's room.
     */
    public static Marked mark(List<UUID> requested, Predicate<UUID> online,
            Function<UUID, Dead> deadOf, int room, Marker marker,
            Function<UUID, Mark> make) {
        if (requested == null || requested.isEmpty()) {
            return Marked.NONE;
        }
        List<UUID> marked = new ArrayList<>();
        List<Refusal> refused = new ArrayList<>();
        for (UUID id : requested) {
            if (id == null || marked.contains(id) || online.test(id)) continue;
            if (deadOf.apply(id) == null) continue;
            if (marked.size() >= room) {
                refused.add(new Refusal(name(deadOf, id), NO_ROOM));
                continue;
            }
            if (marker.mark(id, make.apply(id))) {
                marked.add(id);
                continue;
            }
            refused.add(new Refusal(name(deadOf, id), ALREADY_MARKED));
        }
        return marked.isEmpty() && refused.isEmpty() ? Marked.NONE
                : new Marked(List.copyOf(marked), List.copyOf(refused));
    }

    private static String name(Function<UUID, Dead> deadOf, UUID id) {
        Dead dead = deadOf.apply(id);
        return dead == null ? String.valueOf(id) : dead.name();
    }

    /**
     * What the login does with a mark: revive only when the player is still
     * dead with the same death count the wish recorded and a safe place
     * exists - never on a guess.
     */
    public static Outcome decide(boolean alive, int deathsNow, int deathsAtWish,
            boolean placeFound) {
        if (alive) return Outcome.LAPSED_ALIVE;
        if (deathsNow != deathsAtWish) return Outcome.LAPSED_DIED;
        return placeFound ? Outcome.REVIVE : Outcome.NO_PLACE;
    }

    /** The shared-offer row label for an offline dead person. */
    public static String rowLabel(String name) {
        return name + LABEL;
    }
}
