package com.dmzlivingworld.wish;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure wish-layer decision math (issue #17 W1), re-implemented from Sparking's
 * client {@code WishRules}/{@code WishPicks}: the fourteen DragonMineZ wish types
 * with their theme and marks, the idle detection, the confirm matrix, the
 * story-reset factor, and the target-picking rules the wish screen builds on.
 * Server-side world mutation stays in the existing wish classes
 * ({@code FighterRevivalWish}, {@code ClearWantedWish}) and DragonMineZ's grant
 * path; this class only answers questions, so the layer stays unit testable
 * without a Minecraft bootstrap.
 */
public final class LWWishRules {
    /** The fourteen DMZ wish types in their registry order (Sparking's table key set). */
    public static final List<String> DMZ_TYPES = List.of("attributes", "attributepoints", "tps",
            "skill", "item_list_wish", "item", "multi_wish", "passivereset", "recustomize",
            "relocatestats", "changedifficulty", "resetstory", "revive", "command");

    /** Living World's own wish type ids (the {@code Wish} subclasses LW registers). */
    public static final List<String> LW_WISH_TYPES =
            List.of("livingworld_revive_fighter", "livingworld_clear_wanted",
                    "livingworld_companion", "livingworld_companion_leave");

    private static final Map<String, Kind> KINDS = kinds();

    /**
     * Living World's own wish types' classification - separate from the DMZ
     * table so the 14-type parity invariant stays honest. Companion wishes
     * touch only the wisher's own company: LIFE theme, no confirm gate.
     */
    private static final Map<String, Kind> LW_KINDS = Map.of(
            "livingworld_revive_fighter", new Kind(Theme.LIFE, Set.of(Mark.OTHERS)),
            "livingworld_clear_wanted", new Kind(Theme.LIFE, Set.of(Mark.ONLY_YOU)),
            "livingworld_companion", new Kind(Theme.LIFE, Set.of(Mark.ONLY_YOU)),
            "livingworld_companion_leave", new Kind(Theme.LIFE, Set.of(Mark.ONLY_YOU)));

    private LWWishRules() {}

    private static Map<String, Kind> kinds() {
        Map<String, Kind> table = new LinkedHashMap<>();
        table.put("attributes", kind(Theme.POWER, Mark.ONLY_YOU));
        table.put("attributepoints", kind(Theme.POWER, Mark.ONLY_YOU));
        table.put("tps", kind(Theme.POWER, Mark.ONLY_YOU));
        table.put("skill", kind(Theme.POWER, Mark.ONLY_YOU));
        table.put("item_list_wish", kind(Theme.ITEMS, Mark.ONLY_YOU));
        table.put("item", kind(Theme.ITEMS, Mark.ONLY_YOU));
        table.put("multi_wish", kind(Theme.ITEMS, Mark.ONLY_YOU));
        table.put("passivereset", kind(Theme.CHARACTER, Mark.ONLY_YOU, Mark.CANNOT_UNDO));
        table.put("recustomize", kind(Theme.CHARACTER, Mark.ONLY_YOU));
        table.put("relocatestats", kind(Theme.CHARACTER, Mark.ONLY_YOU, Mark.CANNOT_UNDO));
        table.put("changedifficulty", kind(Theme.STORY, Mark.ONLY_YOU));
        table.put("resetstory", kind(Theme.STORY, Mark.ONLY_YOU, Mark.CANNOT_UNDO));
        table.put("revive", kind(Theme.LIFE, Mark.OTHERS));
        table.put("command", kind(Theme.OTHER, Mark.OTHERS, Mark.WORLD));
        return Map.copyOf(table);
    }

    private static Kind kind(Theme theme, Mark... marks) {
        return new Kind(theme, Set.copyOf(Arrays.asList(marks)));
    }

    /** The theme and marks of a type: unknown types land in OTHER marked UNKNOWN. */
    public static Kind classify(String type, boolean locked) {
        return classify(type, locked, Idle.NONE);
    }

    /** As {@link #classify(String, boolean)} plus the NO_EFFECT mark on idle wishes. */
    public static Kind classify(String type, boolean locked, Idle idle) {
        Kind plain = classifyPlain(type, locked);
        if (idle == null || idle == Idle.NONE) return plain;
        EnumSet<Mark> marks = EnumSet.of(Mark.NO_EFFECT);
        marks.addAll(plain.marks());
        return new Kind(plain.theme(), Set.copyOf(marks));
    }

    private static Kind classifyPlain(String type, boolean locked) {
        Kind base = type == null ? null : KINDS.get(type);
        if (base == null && type != null) base = LW_KINDS.get(type);
        Theme theme = base == null ? Theme.OTHER : base.theme();
        EnumSet<Mark> marks = EnumSet.noneOf(Mark.class);
        if (base == null) marks.add(Mark.UNKNOWN);
        else marks.addAll(base.marks());
        if (locked) marks.add(Mark.LOCKED);
        return new Kind(theme, Set.copyOf(marks));
    }

    /**
     * Why a wish would grant nothing (Sparking's idle detection): a stat or TP
     * wish with no amount, or a skill wish without a character or already at
     * the asked level. Types with no numbers are never idle.
     */
    public static Idle idle(String type, int amount, boolean hasCharacter, int skillNow,
            int skillWish) {
        if (type == null) return Idle.NONE;
        return switch (type) {
            case "attributes", "attributepoints" -> amount <= 0 ? Idle.NOTHING_GIVEN : Idle.NONE;
            case "tps" -> amount == 0 ? Idle.NOTHING_GIVEN : Idle.NONE;
            case "skill" -> !hasCharacter ? Idle.NO_CHARACTER
                    : (skillNow >= skillWish ? Idle.SKILL_REACHED : Idle.NONE);
            default -> Idle.NONE;
        };
    }

    /** The confirm gate: any wish that reaches past the caller must be confirmed. */
    public static boolean needsConfirm(List<Kind> chosen) {
        for (Kind kind : chosen) {
            if (kind.needsConfirm()) return true;
        }
        return false;
    }

    /**
     * The story-reset TP factor after the grant: DMZ multiplies by the configured
     * per-reset factor once per reset already made plus the resets in this grant.
     * An unknown server value reads as NaN; no resets read as exactly 1.
     */
    public static double storyFactor(Double perReset, int countNow, int resetsInGrant) {
        int count = Math.max(0, countNow) + Math.max(0, resetsInGrant);
        if (count <= 0) return 1.0D;
        if (perReset == null || !Double.isFinite(perReset)) return Double.NaN;
        return Math.pow(perReset, count);
    }

    /** The factor as the confirm screen prints it: exact to four places, else two digits. */
    public static String factorText(double factor) {
        if (Double.isNaN(factor)) return "?";
        if (factor == 0.0D) return "0";
        BigDecimal exact = new BigDecimal(factor);
        BigDecimal shown = exact.scale() <= 4 ? exact : exact.round(new MathContext(2));
        return shown.stripTrailingZeros().toPlainString();
    }

    /** True when a Living World type id collides with a DMZ type or repeats itself. */
    public static boolean lwTypesCollide() {
        Set<String> dmz = KINDS.keySet();
        for (int i = 0; i < LW_WISH_TYPES.size(); i++) {
            String lw = LW_WISH_TYPES.get(i);
            if (dmz.contains(lw)) return true;
            for (int j = 0; j < i; j++) {
                if (LW_WISH_TYPES.get(j).equals(lw)) return true;
            }
        }
        return false;
    }

    /** True when the DMZ type table itself repeats or has drifted off fourteen. */
    public static boolean dmzTypesDegenerate() {
        return KINDS.size() != DMZ_TYPES.size() || KINDS.size() != 14;
    }

    // ------------------------------------------------------------ pick model

    /**
     * The client-side pick model (Sparking's WishPicks): which list entries the
     * caller has chosen for the dragon's wish count, which targets each chosen
     * entry carries, and when the submit opens a target picker first. Pure
     * state - the submit packet is built from {@link #indices()} and
     * {@link #targets()} by the screen layer.
     */
    public static final class Picks {
        private final int count;
        private final List<Spec> wishes;
        private final List<Integer> indices = new ArrayList<>();
        private final List<List<UUID>> targets = new ArrayList<>();
        private final List<UUID> available = new ArrayList<>();
        private boolean pickerOpen;
        private int pickerSlot = -1;
        private final List<UUID> pickerPicks = new ArrayList<>();

        private Picks(int count, List<Spec> wishes) {
            this.count = count;
            this.wishes = List.copyOf(wishes);
        }

        /** A pick model for a dragon granting {@code count} wishes from {@code wishes}. */
        public static Picks of(int count, List<Spec> wishes) {
            return new Picks(count, wishes);
        }

        public int count() {
            return count;
        }

        public List<Integer> indices() {
            return List.copyOf(indices);
        }

        public List<List<UUID>> targets() {
            List<List<UUID>> out = new ArrayList<>();
            targets.forEach(t -> out.add(List.copyOf(t)));
            return out;
        }

        public boolean pickerOpen() {
            return pickerOpen;
        }

        public int pickerSlot() {
            return pickerSlot;
        }

        public List<UUID> pickerPicks() {
            return List.copyOf(pickerPicks);
        }

        /** Whether any revival targets are known to the model at all. */
        public boolean anyTargets() {
            return !available.isEmpty();
        }

        public List<UUID> available() {
            return List.copyOf(available);
        }

        /** A target-picking entry with no known targets cannot be chosen yet. */
        public boolean locked(int index) {
            return wishes.get(index).needsTargets() && available.isEmpty();
        }

        public Spec spec(int index) {
            return wishes.get(index);
        }

        /** Adds or toggles a list entry; single-wish dragons replace, capped lists refuse. */
        public void add(int index) {
            if (index < 0 || index >= wishes.size()) return;
            Spec wish = wishes.get(index);
            if (wish.needsTargets() && available.isEmpty()) return;
            boolean already = indices.contains(index);
            if (count == 1) {
                if (already) {
                    removeLastOf(index);
                    return;
                }
                indices.clear();
                targets.clear();
            } else if (already && !wish.repeatable()) {
                removeLastOf(index);
                return;
            }
            if (indices.size() >= count) return;
            indices.add(index);
            targets.add(new ArrayList<>());
        }

        public void removeLastOf(int index) {
            for (int slot = indices.size() - 1; slot >= 0; slot--) {
                if (indices.get(slot) != index) continue;
                removeAt(slot);
                break;
            }
        }

        public void removeAt(int slot) {
            if (slot < 0 || slot >= indices.size()) return;
            indices.remove(slot);
            targets.remove(slot);
        }

        /** Swaps the target roster and drops picks whose targets vanished with it. */
        public void setTargets(List<UUID> ids) {
            available.clear();
            available.addAll(ids);
            for (int i = indices.size() - 1; i >= 0; i--) {
                if (!wishes.get(indices.get(i)).needsTargets() || !available.isEmpty()) continue;
                removeAt(i);
            }
            if (pickerOpen) {
                pickerPicks.removeIf(id -> !available.contains(id));
                if (available.isEmpty()) closePicker();
            }
        }

        /** Confirm on the screen: completes the open picker or walks the picker slots. */
        public Step confirmPressed() {
            if (pickerOpen) {
                if (pickerPicks.isEmpty()) return Step.NONE;
                targets.set(pickerSlot, new ArrayList<>(pickerPicks));
                closePicker();
                return next();
            }
            if (indices.size() != count) return Step.NONE;
            return next();
        }

        private Step next() {
            for (int i = 0; i < indices.size(); i++) {
                if (!wishes.get(indices.get(i)).needsTargets() || !targets.get(i).isEmpty()) {
                    continue;
                }
                pickerOpen = true;
                pickerSlot = i;
                pickerPicks.clear();
                return Step.PICKER;
            }
            return Step.READY;
        }

        public void closePicker() {
            pickerOpen = false;
            pickerSlot = -1;
            pickerPicks.clear();
        }

        /** Toggles one target in the open picker; one-target entries replace. */
        public void togglePick(UUID id) {
            if (!pickerOpen || id == null) return;
            if (pickerPicks.remove(id)) return;
            int most = wishes.get(indices.get(pickerSlot)).maxTargets();
            if (pickerPicks.size() >= most) {
                if (most == 1) pickerPicks.clear();
                else return;
            }
            pickerPicks.add(id);
        }

        public void clearTargetsOf() {
            for (int i = 0; i < targets.size(); i++) {
                if (!wishes.get(indices.get(i)).needsTargets()) continue;
                targets.set(i, new ArrayList<>());
            }
        }
    }

    /** Per-entry pick rules taken from the registered wish (Sparking's Spec). */
    public record Spec(boolean repeatable, int maxTargets) {
        boolean needsTargets() {
            return maxTargets > 0;
        }
    }

    /** What a confirm press means: nothing yet, open a picker, or ready to grant. */
    public enum Step {
        NONE,
        PICKER,
        READY
    }

    /** A type's screen classification: its theme plus the marks describing it. */
    public record Kind(Theme theme, Set<Mark> marks) {
        /** Affects others, the world, cannot be undone, unknown, or grants nothing. */
        public boolean needsConfirm() {
            return marks.contains(Mark.OTHERS) || marks.contains(Mark.WORLD)
                    || marks.contains(Mark.CANNOT_UNDO) || marks.contains(Mark.UNKNOWN)
                    || marks.contains(Mark.NO_EFFECT);
        }
    }

    /** The theme column a wish is filed under. */
    public enum Theme {
        POWER,
        ITEMS,
        CHARACTER,
        STORY,
        LIFE,
        WORLD,
        OTHER
    }

    /** Why a wish would grant nothing. */
    public enum Idle {
        NONE,
        NO_CHARACTER,
        NOTHING_GIVEN,
        SKILL_REACHED
    }

    /** The badges a wish row carries. */
    public enum Mark {
        ONLY_YOU,
        OTHERS,
        WORLD,
        CANNOT_UNDO,
        NO_EFFECT,
        LOCKED,
        UNKNOWN
    }
}
