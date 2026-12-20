package com.dmzlivingworld.compat;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.world.LivingWorldLifecycle;
import com.dmzlivingworld.world.SparManager;
import com.dmzlivingworld.world.WorldEraProgression;
import com.inmopx.dmzcharacterslots.api.CharacterSlotApi;
import com.inmopx.dmzcharacterslots.identification.CharacterSlotPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Character Slots integration (InmortalPx's DMZCharactersPlus): Living World's
 * per-player state follows character switches instead of leaking between a
 * player's characters.
 *
 * <p><strong>What already follows a switch, and why.</strong> Character Slots
 * snapshots the player's whole entity NBT on every switch, login and logout
 * ({@code PlayerSnapshotService} saves via {@code saveWithoutId}, which Forge
 * serialises as the {@code ForgeData} compound - exactly what
 * {@code player.getPersistentData()} reads). Living World deliberately stores
 * all of its per-player data inside that compound under two namespaces -
 * {@code lw_godki}/{@code lw_destroyer} plus every other {@code LW*}/{@code lw_*}
 * tag, and the {@code DMZLivingWorld*} roots ({@code PlayerWorldManager},
 * {@code FactionManager}, {@code WantedManager}, bonds, mercy, memory, wanted
 * tracking). The Character Slots snapshot therefore carries Living World's
 * persistent per-character state for free, and this class does not duplicate
 * it: entity-based state (fighters, factions' world data, the tournament, the
 * destroyer seat's world half) is world-global by design and stays with the
 * world, while player-tag state follows the character slot. That is the
 * integration's design boundary.</p>
 *
 * <p><strong>What does not follow automatically.</strong> Three things need
 * this class. First, the mod's in-memory per-player caches are keyed by the
 * <em>account</em> UUID ({@code LWGodKiManager}/{@code LWDestroyerManager}
 * panels and drills, {@code LWLessonManager} runs, the spar sessions and the
 * {@code LivingWorldLifecycle} runtime maps): after an in-place switch the same
 * account UUID keeps them alive, so a detected switch tears them down exactly
 * like a logout would. Second, a character that has never been played arrives
 * with a <em>blank</em> snapshot ({@code DefaultCharacterFactory.captureBlankState}
 * builds one from a throwaway FakePlayer): it carries no {@code ForgeData}, and
 * Forge's {@code load} only replaces the persistent data when the loaded tag has
 * one - so the outgoing character's tags would ride into the new character's
 * session. Every adoption therefore stamps a provenance marker
 * ({@code lw_slots_character}) into the compound; when the marker does not name
 * the active character, the live Living World state is foreign and is reset to a
 * fresh character (then reseeded from the durable store below if one exists).
 * Third, two derived caches in the persistent data describe the
 * <em>player's</em> power at snapshot time ({@code LWQuestReference}, legacy
 * {@code LWProgressionBattlePower}); a foreign-state adoption clears them and
 * rebuilds the quest anchor from the incoming character's own DMZ quest state.</p>
 *
 * <p><strong>The per-character store.</strong> {@code CharacterSlotPaths
 * .characterState(server, playerId, characterId)} is Character Slots' own
 * per-character state directory; Living World keeps
 * {@code livingworld.dat} beside Character Slots' snapshot file - a gzip NBT
 * compound holding every Living World-owned persistent-data tag. It is written
 * at the quiescent moments (login, logout, server stop, adopted switch) and is
 * read only during a foreign-state adoption, so a fresher Character Slots
 * snapshot can never be rolled back by a stale store.</p>
 *
 * <p><strong>Detection.</strong> Character Slots v1.0.0 exposes no public
 * switch event: {@code CharacterSwitchService.switchTo} runs save-restore in
 * place, its external-state capture/restore is private and hardcoded to Dragon
 * Mine Z's party/mutant/advancement state, and its {@code DmzTransientStateCleaner}
 * only clears DMZ tags. Living World therefore keeps a process-local ledger of
 * the character each account was last seen playing ({@link #classify}); a
 * mismatch means a switch (or first adoption) happened. The ledger is consulted
 * on the lifecycle events a switch necessarily leaves behind - login, logout,
 * the player-data autosave, server stop - and at the front door of the training
 * surfaces ({@code LWGodKiManager}, {@code LWDestroyerManager},
 * {@code LWLessonManager}). No tick handler is added and no entity scan is
 * performed; a switch is adopted the next time any Living World surface or
 * lifecycle event sees the player, never later than the following autosave.</p>
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CharacterSlotsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger(CharacterSlotsCompat.class);

    /** DragonMine Z: Character Slots (InmortalPx, Modrinth {@code dragonminezcharactersplus}). */
    private static final String SLOT_MOD_ID = "dmzcharacterslots";
    /** Persistent-data marker recording which character the tags belong to (rides the snapshot). */
    static final String MARKER_TAG = "lw_slots_character";
    /** Living World's file inside Character Slots' per-character state directory. */
    static final String STORE_FILE = "livingworld.dat";
    static final int STORE_SCHEMA = 1;
    private static final String STATE_KEY = "State";
    private static final String SCHEMA_KEY = "Schema";

    /**
     * Account UUID (never the character id) to the character Living World last
     * saw that account playing. Process-local on purpose: the snapshot transport
     * already restores each character's tags, so only mid-session changes need
     * detecting, and clearing it on logout keeps the next login a fresh adoption.
     */
    private static final Map<UUID, UUID> LAST_SEEN = new ConcurrentHashMap<>();

    /** Why {@link #sync} ran: the ledger's verdict for this player. */
    enum Adoption {
        /** The account is playing LW for the first time this session (login). */
        FIRST_SEEN,
        /** The account switched character mid-session (or the session adopted a different one). */
        SWITCHED,
        /** Same character as the ledger's last entry - nothing to do. */
        UNCHANGED,
        /** Character Slots is absent or the account has no active character. */
        TRACKS_NONE
    }

    private CharacterSlotsCompat() {}

    // ------------------------------------------------------------------ API

    /** True when DragonMine Z: Character Slots is loaded - the whole integration is a no-op otherwise. */
    public static boolean isActive() {
        return ModList.get() != null && ModList.get().isLoaded(SLOT_MOD_ID);
    }

    /** The id of the character the player is currently playing, if Character Slots runs them. */
    public static Optional<UUID> getActiveCharacterId(ServerPlayer player) {
        if (!isActive() || player == null || player.level().isClientSide) return Optional.empty();
        return CharacterSlotApi.get().getActiveCharacter(player).map(profile -> profile.characterId);
    }

    /**
     * Adopts any character change the ledger has not seen yet. Cheap when
     * nothing changed ({@code UNCHANGED} returns after one map lookup); called
     * from the lifecycle events and the training managers' front doors.
     */
    public static void sync(ServerPlayer player) {
        if (!isActive() || player == null || player.level().isClientSide) return;
        UUID active;
        try {
            active = getActiveCharacterId(player).orElse(null);
        } catch (RuntimeException broken) {
            LOGGER.warn("Character Slots lookup failed for {}; skipping adoption", player.getUUID(), broken);
            return;
        }
        UUID account = player.getUUID();
        Adoption adoption = classify(account, active);
        if (adoption == Adoption.UNCHANGED || adoption == Adoption.TRACKS_NONE) return;

        CompoundTag persistent = player.getPersistentData();
        if (adoption == Adoption.SWITCHED) {
            LOGGER.info("Character Slots: adopting switch of account {} to character {}", account, active);
            LivingWorldLifecycle.clearPlayerRuntime(player);
            SparManager.onCharacterSwitch(player);
        }
        if (provenance(persistent, active) == Incoming.FOREIGN_STATE) {
            // The live LW tags belong to a different character (see Incoming):
            // reset to a fresh character, then reseed from the durable store
            // if one exists for this one.
            clearLwState(persistent);
            loadStore(player, active, persistent);
        }
        // The quest anchor is derived from the player's current DMZ quest
        // state; an adoption must rebuild it for the incoming character.
        WorldEraProgression.refreshPlayerReference(player);
        writeMarker(persistent, active);
        writeStore(player, active, persistent);
    }

    // ------------------------------------------------------------------ ledger

    /**
     * Ledger verdict for one player sighting. Testable without a server: the
     * ledger is keyed by the account UUID and consults nothing but itself.
     */
    static Adoption classify(UUID account, UUID activeCharacter) {
        if (account == null || activeCharacter == null) {
            if (account != null) LAST_SEEN.remove(account);
            return Adoption.TRACKS_NONE;
        }
        UUID last = LAST_SEEN.get(account);
        if (activeCharacter.equals(last)) return Adoption.UNCHANGED;
        LAST_SEEN.put(account, activeCharacter);
        return last == null ? Adoption.FIRST_SEEN : Adoption.SWITCHED;
    }

    /** Clears the ledger - the logout path's bookkeeping and the unit tests' isolation. */
    static void clearLedger(UUID account) {
        if (account != null) LAST_SEEN.remove(account);
    }

    // ------------------------------------------------------------------ events

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        // LOWEST runs after Character Slots' own login restore, so the snapshot
        // this adopts is already the character's restored state.
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        sync(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        sync(player);
        saveFor(player);
        clearLedger(player.getUUID());
    }

    @SubscribeEvent
    public static void onSaveToFile(PlayerEvent.SaveToFile event) {
        // Vanilla's player-data autosave is the last line of detection for a
        // switch that touched no Living World surface at all.
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) return;
        sync(player);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sync(player);
            saveFor(player);
        }
        LAST_SEEN.clear();
    }

    // ------------------------------------------------------------------ store

    /** Durable copy of the player's Living World tags for their active character. */
    static void saveFor(ServerPlayer player) {
        UUID active = currentCharacter(player);
        if (active == null) return;
        writeStore(player, active, player.getPersistentData());
    }

    private static void writeStore(ServerPlayer player, UUID characterId, CompoundTag persistent) {
        Path path = storePath(player, characterId);
        if (path == null) return;
        Path parent = path.getParent();
        if (parent == null) return;
        try {
            Files.createDirectories(parent);
            writeStoreFile(path, persistent);
        } catch (IOException broken) {
            LOGGER.warn("Character Slots: could not write {} for character {}", STORE_FILE, characterId, broken);
        }
    }

    /** The durable per-character write: LW's captured tags under a versioned root, gzip NBT. */
    static void writeStoreFile(Path path, CompoundTag persistent) throws IOException {
        CompoundTag root = new CompoundTag();
        root.putInt(SCHEMA_KEY, STORE_SCHEMA);
        root.put(STATE_KEY, captureLwState(persistent));
        NbtIo.writeCompressed(root, Files.newOutputStream(path));
    }

    /** Seeds Living World tags from the store; a missing or unreadable store leaves the player as-is. */
    private static void loadStore(ServerPlayer player, UUID characterId, CompoundTag persistent) {
        Path path = storePath(player, characterId);
        if (path == null) return;
        if (!Files.exists(path)) return;
        CompoundTag stored = readStoreFile(path);
        if (stored == null) return;
        applyLwState(persistent, stored);
        LOGGER.info("Character Slots: seeded Living World state of account {} from the {} of character {}",
                player.getUUID(), STORE_FILE, characterId);
    }

    /**
     * The store read behind the seeding path. Returns the captured LW-tag
     * compound, or null when the file is missing, corrupt or from another
     * schema - a null never touches the player's state.
     */
    static CompoundTag readStoreFile(Path path) {
        try {
            CompoundTag root = NbtIo.readCompressed(Files.newInputStream(path));
            if (root.getInt(SCHEMA_KEY) != STORE_SCHEMA || !root.contains(STATE_KEY, CompoundTag.TAG_COMPOUND)) {
                return null;
            }
            return root.getCompound(STATE_KEY).copy();
        } catch (IOException broken) {
            LOGGER.warn("Character Slots: could not read {}", path, broken);
            return null;
        }
    }

    /**
     * Character Slots' per-character state directory plus Living World's file.
     * Only touches Character Slots classes, so it is only called under {@link #isActive()}.
     */
    private static Path storePath(ServerPlayer player, UUID characterId) {
        MinecraftServer server = player == null ? null : player.getServer();
        if (server == null || characterId == null) return null;
        return CharacterSlotPaths.characterState(server, player.getUUID(), characterId).resolve(STORE_FILE);
    }

    private static UUID currentCharacter(ServerPlayer player) {
        try {
            return getActiveCharacterId(player).orElse(null);
        } catch (RuntimeException broken) {
            LOGGER.warn("Character Slots lookup failed for {}", player == null ? null : player.getUUID(), broken);
            return null;
        }
    }

    private static void writeMarker(CompoundTag persistent, UUID characterId) {
        persistent.putUUID(MARKER_TAG, characterId);
    }

    /** The character id recorded in the persistent data, or null when absent/malformed. */
    static UUID readMarker(CompoundTag persistent) {
        return persistent != null && persistent.hasUUID(MARKER_TAG) ? persistent.getUUID(MARKER_TAG) : null;
    }

    // ------------------------------------------------------------------ provenance

    /** Whose state the live persistent data actually holds. */
    enum Incoming {
        /** The compound's marker names the active character - this is its own state. */
        OWN_STATE,
        /**
         * No marker, or a marker naming another character. A never-played
         * character's blank snapshot has no ForgeData at all, and Forge's
         * {@code load} only replaces the persistent data when the loaded tag
         * carries one - so the previous character's tags survive into the new
         * character's session and must not be adopted.
         */
        FOREIGN_STATE
    }

    /**
     * Provenance check for the adoption path: the marker is written at every
     * adoption, so a live compound whose marker does not name the active
     * character is inherited from another character.
     */
    static Incoming provenance(CompoundTag persistent, UUID activeCharacter) {
        return activeCharacter != null && activeCharacter.equals(readMarker(persistent)) && hasLwState(persistent)
                ? Incoming.OWN_STATE : Incoming.FOREIGN_STATE;
    }

    // ------------------------------------------------------------------ tag rules

    /**
     * Living World's persistent-data namespace on players: the {@code LW*}/{@code lw_*}
     * scalar tags and the {@code DMZLivingWorld*} roots. Nothing else is ever
     * captured, so DragonMine Z and vanilla tags are untouched by a switch.
     */
    static boolean isLwOwned(String key) {
        if (key == null) return false;
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("lw") || lower.startsWith("dmzlivingworld");
    }

    /** Copies every Living World-owned tag out of a persistent-data compound (defensive copies). */
    static CompoundTag captureLwState(CompoundTag persistent) {
        CompoundTag out = new CompoundTag();
        for (String key : persistent.getAllKeys()) {
            if (isLwOwned(key)) out.put(key, persistent.get(key).copy());
        }
        return out;
    }

    /** Writes captured Living World tags back into a persistent-data compound. */
    static void applyLwState(CompoundTag persistent, CompoundTag captured) {
        for (String key : captured.getAllKeys()) {
            persistent.put(key, captured.get(key).copy());
        }
    }

    /**
     * True when the compound carries Living World state of its own - the marker
     * tag does not count on its own, so a compound holding nothing but a stale
     * marker is not treated as real state.
     */
    static boolean hasLwState(CompoundTag persistent) {
        for (String key : persistent.getAllKeys()) {
            if (!MARKER_TAG.equals(key) && isLwOwned(key)) return true;
        }
        return false;
    }

    /**
     * Removes every Living World-owned tag - the reset a foreign-state adoption
     * runs before reseeding. The clear also drops the two derived caches
     * ({@code LWQuestReference}, legacy {@code LWProgressionBattlePower}) whose
     * values describe the power of whoever played last; the adoption rebuilds
     * the quest anchor from the incoming character's own DMZ state afterwards.
     * DragonMine Z and vanilla tags are never touched.
     */
    static void clearLwState(CompoundTag persistent) {
        for (String key : List.copyOf(persistent.getAllKeys())) {
            if (isLwOwned(key)) persistent.remove(key);
        }
    }
}
