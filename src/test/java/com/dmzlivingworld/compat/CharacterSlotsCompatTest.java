package com.dmzlivingworld.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dmzlivingworld.compat.CharacterSlotsCompat.Adoption;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Character Slots integration ({@link CharacterSlotsCompat}): the pure NBT and
 * ledger rules that keep LW's per-player data character-scoped. The server
 * paths (events, teardown, CharacterSlotPaths IO) are exercised in game; here
 * the store format, the namespace rule and the switch ledger are pinned.
 */
class CharacterSlotsCompatTest {

    private static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CHARACTER_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID CHARACTER_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    // ------------------------------------------------------------------ ledger

    @Test
    void ledger_reports_first_seen_then_unchanged_then_switched() {
        CharacterSlotsCompat.clearLedger(ACCOUNT);
        try {
            assertEquals(Adoption.FIRST_SEEN, CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_A),
                    "an unknown account adopts its first character");
            assertEquals(Adoption.UNCHANGED, CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_A),
                    "the same character stays unchanged");
            assertEquals(Adoption.SWITCHED, CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_B),
                    "a different active character reads as a switch");
            assertEquals(Adoption.UNCHANGED, CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_B),
                    "the ledger follows the switch");
        } finally {
            CharacterSlotsCompat.clearLedger(ACCOUNT);
        }
    }

    @Test
    void ledger_drops_accounts_without_a_character() {
        CharacterSlotsCompat.clearLedger(ACCOUNT);
        try {
            CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_A);
            assertEquals(Adoption.TRACKS_NONE, CharacterSlotsCompat.classify(ACCOUNT, null),
                    "no active character means LW tracks nothing");
            assertEquals(Adoption.FIRST_SEEN, CharacterSlotsCompat.classify(ACCOUNT, CHARACTER_B),
                    "after dropping tracking the next sighting is a fresh adoption, not a switch");
        } finally {
            CharacterSlotsCompat.clearLedger(ACCOUNT);
        }
    }

    // ------------------------------------------------------------------ namespace rule

    @Test
    void lw_namespace_covers_both_families() {
        assertTrue(CharacterSlotsCompat.isLwOwned("lw_godki"), "the god ki record");
        assertTrue(CharacterSlotsCompat.isLwOwned("lw_destroyer"), "the destroyer record");
        assertTrue(CharacterSlotsCompat.isLwOwned("lw_slots_character"), "the integration marker");
        assertTrue(CharacterSlotsCompat.isLwOwned("LWNextBondRescue"), "LW-prefixed scalar");
        assertTrue(CharacterSlotsCompat.isLwOwned("DMZLivingWorldPlayerWorld"), "a DMZLivingWorld root");
        assertTrue(CharacterSlotsCompat.isLwOwned("dmzlivingworldwantedtrack"), "case-insensitive");
        assertFalse(CharacterSlotsCompat.isLwOwned("dmz_quest_key"), "DMZ's own tag family stays untouched");
        assertFalse(CharacterSlotsCompat.isLwOwned("Health"), "vanilla tags stay untouched");
        assertFalse(CharacterSlotsCompat.isLwOwned("SelectedSlot"), "vanilla tags stay untouched");
        assertFalse(CharacterSlotsCompat.isLwOwned(null), "a null key owns nothing");
    }

    // ------------------------------------------------------------------ capture / apply

    @Test
    void capture_moves_only_lw_tags() {
        CompoundTag persistent = new CompoundTag();
        CompoundTag godki = new CompoundTag();
        godki.putInt("stage", 3);
        persistent.put("lw_godki", godki);
        persistent.putLong("LWNextBondRescue", 42L);
        CompoundTag wanted = new CompoundTag();
        wanted.putInt("Level", 2);
        persistent.put("DMZLivingWorldPlayerWanted", wanted);
        persistent.putInt("Health", 20);
        persistent.putString("dmz_quest_key", "dmz:saga");

        CompoundTag captured = CharacterSlotsCompat.captureLwState(persistent);
        assertTrue(captured.contains("lw_godki"), "the training record follows the character");
        assertTrue(captured.contains("LWNextBondRescue"), "LW scalars follow the character");
        assertTrue(captured.contains("DMZLivingWorldPlayerWanted"), "DMZLivingWorld roots follow the character");
        assertFalse(captured.contains("Health"), "vanilla tags are never captured");
        assertFalse(captured.contains("dmz_quest_key"), "DMZ tags are never captured");

        // The capture is defensive: mutating the copy must not touch the source.
        captured.getCompound("lw_godki").putInt("stage", 99);
        assertEquals(3, persistent.getCompound("lw_godki").getInt("stage"),
                "the capture copies, it does not alias");
    }

    @Test
    void apply_restores_captured_tags() {
        CompoundTag captured = new CompoundTag();
        CompoundTag destroyer = new CompoundTag();
        destroyer.putInt("stage", 7);
        captured.put("lw_destroyer", destroyer);
        CompoundTag persistent = new CompoundTag();
        persistent.putInt("Health", 20);

        CharacterSlotsCompat.applyLwState(persistent, captured);
        assertEquals(7, persistent.getCompound("lw_destroyer").getInt("stage"));
        assertEquals(20, persistent.getInt("Health"), "applying never strips existing tags");
    }

    @Test
    void lw_state_presence_ignores_the_marker() {
        CompoundTag persistent = new CompoundTag();
        persistent.putUUID("lw_slots_character", CHARACTER_A);
        assertFalse(CharacterSlotsCompat.hasLwState(persistent),
                "a freshly adopted character with only a marker still counts as unseeded");
        persistent.putLong("LWNextBondRescue", 42L);
        assertTrue(CharacterSlotsCompat.hasLwState(persistent), "any real LW tag counts");
    }

    // ------------------------------------------------------------------ provenance

    @Test
    void marker_provenance_accepts_only_the_active_characters_own_state() {
        CompoundTag own = new CompoundTag();
        own.putUUID("lw_slots_character", CHARACTER_B);
        own.putLong("LWNextBondRescue", 42L);
        assertEquals(CharacterSlotsCompat.Incoming.OWN_STATE,
                CharacterSlotsCompat.provenance(own, CHARACTER_B),
                "a marker naming the active character plus real tags is that character's state");

        CompoundTag inherited = new CompoundTag();
        inherited.putUUID("lw_slots_character", CHARACTER_A);
        inherited.putLong("LWNextBondRescue", 42L);
        assertEquals(CharacterSlotsCompat.Incoming.FOREIGN_STATE,
                CharacterSlotsCompat.provenance(inherited, CHARACTER_B),
                "a blank character's restore keeps the previous character's marked tags");

        CompoundTag unmarked = new CompoundTag();
        unmarked.putLong("LWNextBondRescue", 42L);
        assertEquals(CharacterSlotsCompat.Incoming.FOREIGN_STATE,
                CharacterSlotsCompat.provenance(unmarked, CHARACTER_B),
                "state without a marker has no provenance and must not be adopted");

        CompoundTag markerOnly = new CompoundTag();
        markerOnly.putUUID("lw_slots_character", CHARACTER_B);
        assertEquals(CharacterSlotsCompat.Incoming.FOREIGN_STATE,
                CharacterSlotsCompat.provenance(markerOnly, CHARACTER_B),
                "a bare marker is bookkeeping, not state");
    }

    @Test
    void clear_removes_every_lw_tag_and_nothing_else() {
        CompoundTag persistent = new CompoundTag();
        CompoundTag godki = new CompoundTag();
        godki.putInt("stage", 3);
        persistent.put("lw_godki", godki);
        persistent.putUUID("lw_slots_character", CHARACTER_A);
        persistent.putLong("LWNextBondRescue", 42L);
        persistent.put("DMZLivingWorldPlayerWanted", new CompoundTag());
        persistent.putDouble("LWQuestReference", 9000.0D);
        persistent.putDouble("LWProgressionBattlePower", 123.0D);
        persistent.putInt("Health", 20);
        persistent.putString("dmz_quest_key", "dmz:saga");

        CharacterSlotsCompat.clearLwState(persistent);
        assertFalse(persistent.contains("lw_godki"), "training records reset with the character");
        assertFalse(persistent.contains("lw_slots_character"), "the stale marker goes too");
        assertFalse(persistent.contains("LWNextBondRescue"));
        assertFalse(persistent.contains("DMZLivingWorldPlayerWanted"));
        assertFalse(persistent.contains("LWQuestReference"),
                "the derived quest anchor describes whoever played last and must rebuild");
        assertFalse(persistent.contains("LWProgressionBattlePower"), "the legacy transient benchmark as well");
        assertEquals(20, persistent.getInt("Health"), "vanilla tags survive the reset");
        assertTrue(persistent.contains("dmz_quest_key"), "DMZ tags survive the reset");
    }

    // ------------------------------------------------------------------ store format

    @Test
    void store_round_trips_and_rejects_foreign_schemas(@TempDir Path dir) throws IOException {
        CompoundTag persistent = new CompoundTag();
        CompoundTag godki = new CompoundTag();
        godki.putInt("stage", 3);
        persistent.put("lw_godki", godki);
        persistent.putLong("LWNextBondRescue", 42L);
        persistent.putInt("Health", 20);

        Path store = dir.resolve("livingworld.dat");
        CharacterSlotsCompat.writeStoreFile(store, persistent);
        assertTrue(Files.exists(store), "the store is written next to the Character Slots snapshot");

        CompoundTag restored = CharacterSlotsCompat.readStoreFile(store);
        assertNotNull(restored, "a fresh store reads back");
        assertEquals(3, restored.getCompound("lw_godki").getInt("stage"), "the record survives the file");
        assertEquals(42L, restored.getLong("LWNextBondRescue"));
        assertFalse(restored.contains("Health"), "the store holds LW tags only");

        // A file written by another schema (or corrupt) reads as absent - never
        // as an excuse to wipe or seed the player.
        CompoundTag foreign = new CompoundTag();
        foreign.putInt("Schema", 99);
        foreign.put("State", new CompoundTag());
        Path wrong = dir.resolve("foreign.dat");
        try (var out = Files.newOutputStream(wrong)) {
            NbtIo.writeCompressed(foreign, out);
        }
        assertNull(CharacterSlotsCompat.readStoreFile(wrong), "a foreign schema reads as absent");
    }
}
