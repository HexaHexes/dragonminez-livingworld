package com.dmzlivingworld.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persistent tournament state (issue #14 A1): the restart-safety parity bar
 * Sparking meets with three SavedData stores - LW keeps one bounded record
 * (field capped at 16 entrants) so a restart resumes signup or the active
 * round instead of losing it.
 */
public final class LWTournamentData extends SavedData {
    private static final String DATA_NAME = "dmzlivingworld_tournament";

    public enum Phase { NONE, SIGNUP, RUNNING, DONE }

    /** Side states inside a pairing. */
    public static final int SIDE_WAITING = 0;
    public static final int SIDE_SPARING = 1;
    public static final int SIDE_WON = 2;
    public static final int SIDE_OUT = 3;

    public static final class Entrant {
        public final UUID id;
        public final String name;
        public boolean eliminated;
        public int eliminatedRound;

        public Entrant(UUID id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public static final class Pairing {
        public final UUID aId;
        public final UUID bId;
        public UUID aFighter;
        public UUID bFighter;
        public int aState = SIDE_WAITING;
        public int bState = SIDE_WAITING;
        public long aWonAt;
        public long bWonAt;
        public long startedAt;
        public long aNext;
        public long bNext;
        /** Per-side ring: where that side's spar started (issue #14 A2). Empty dim = unset. */
        public String aRingDim = "";
        public int aRingX;
        public int aRingY;
        public int aRingZ;
        public String bRingDim = "";
        public int bRingX;
        public int bRingY;
        public int bRingZ;

        public Pairing(UUID aId, UUID bId, long now) {
            this.aId = aId;
            this.bId = bId;
            this.startedAt = now;
            this.aNext = now;
            this.bNext = now;
        }

        public boolean onSide(UUID entrant) {
            return aId.equals(entrant);
        }
    }

    // Package-private: written by load()/save() here and read/written by
    // LWTournamentManager in this package - PA stays enforced (spotbugs-exclude).
    Phase phase = Phase.NONE;
    UUID hostId;
    String hostName = "";
    int targetSize = 4;
    int round;
    String winnerName = "";
    /** Signup closes at this game time; 0 = manual begin only (issue #14 A3). */
    long signupDeadline;
    boolean signupWarned;
    public final List<Entrant> entrants = new ArrayList<>();
    public final List<Pairing> pairings = new ArrayList<>();

    public static LWTournamentData of(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                LWTournamentData::load, LWTournamentData::new, DATA_NAME);
    }

    private static LWTournamentData load(CompoundTag tag) {
        LWTournamentData data = new LWTournamentData();
        data.phase = Phase.valueOf(tag.getString("phase"));
        data.hostId = tag.hasUUID("host") ? tag.getUUID("host") : null;
        data.hostName = tag.getString("hostName");
        data.targetSize = tag.getInt("targetSize");
        data.round = tag.getInt("round");
        data.winnerName = tag.getString("winner");
        data.signupDeadline = tag.getLong("signupDeadline");
        data.signupWarned = tag.getBoolean("signupWarned");
        ListTag entrantList = tag.getList("entrants", Tag.TAG_COMPOUND);
        for (int i = 0; i < entrantList.size(); i++) {
            CompoundTag entry = entrantList.getCompound(i);
            Entrant entrant = new Entrant(entry.getUUID("id"), entry.getString("name"));
            entrant.eliminated = entry.getBoolean("eliminated");
            entrant.eliminatedRound = entry.getInt("eliminatedRound");
            data.entrants.add(entrant);
        }
        ListTag pairingList = tag.getList("pairings", Tag.TAG_COMPOUND);
        for (int i = 0; i < pairingList.size(); i++) {
            CompoundTag entry = pairingList.getCompound(i);
            Pairing pairing = new Pairing(entry.getUUID("a"), entry.getUUID("b"),
                    entry.getLong("startedAt"));
            if (entry.hasUUID("aFighter")) pairing.aFighter = entry.getUUID("aFighter");
            if (entry.hasUUID("bFighter")) pairing.bFighter = entry.getUUID("bFighter");
            pairing.aState = entry.getInt("aState");
            pairing.bState = entry.getInt("bState");
            pairing.aWonAt = entry.getLong("aWonAt");
            pairing.bWonAt = entry.getLong("bWonAt");
            pairing.aNext = entry.getLong("aNext");
            pairing.bNext = entry.getLong("bNext");
            pairing.aRingDim = entry.getString("aRingDim");
            pairing.aRingX = entry.getInt("aRingX");
            pairing.aRingY = entry.getInt("aRingY");
            pairing.aRingZ = entry.getInt("aRingZ");
            pairing.bRingDim = entry.getString("bRingDim");
            pairing.bRingX = entry.getInt("bRingX");
            pairing.bRingY = entry.getInt("bRingY");
            pairing.bRingZ = entry.getInt("bRingZ");
            data.pairings.add(pairing);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putString("phase", phase.name());
        if (hostId != null) tag.putUUID("host", hostId);
        tag.putString("hostName", hostName);
        tag.putInt("targetSize", targetSize);
        tag.putInt("round", round);
        tag.putString("winner", winnerName);
        tag.putLong("signupDeadline", signupDeadline);
        tag.putBoolean("signupWarned", signupWarned);
        ListTag entrantList = new ListTag();
        for (Entrant entrant : entrants) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", entrant.id);
            entry.putString("name", entrant.name);
            entry.putBoolean("eliminated", entrant.eliminated);
            entry.putInt("eliminatedRound", entrant.eliminatedRound);
            entrantList.add(entry);
        }
        tag.put("entrants", entrantList);
        ListTag pairingList = new ListTag();
        for (Pairing pairing : pairings) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("a", pairing.aId);
            entry.putUUID("b", pairing.bId);
            if (pairing.aFighter != null) entry.putUUID("aFighter", pairing.aFighter);
            if (pairing.bFighter != null) entry.putUUID("bFighter", pairing.bFighter);
            entry.putInt("aState", pairing.aState);
            entry.putInt("bState", pairing.bState);
            entry.putLong("aWonAt", pairing.aWonAt);
            entry.putLong("bWonAt", pairing.bWonAt);
            entry.putLong("startedAt", pairing.startedAt);
            entry.putLong("aNext", pairing.aNext);
            entry.putLong("bNext", pairing.bNext);
            entry.putString("aRingDim", pairing.aRingDim);
            entry.putInt("aRingX", pairing.aRingX);
            entry.putInt("aRingY", pairing.aRingY);
            entry.putInt("aRingZ", pairing.aRingZ);
            entry.putString("bRingDim", pairing.bRingDim);
            entry.putInt("bRingX", pairing.bRingX);
            entry.putInt("bRingY", pairing.bRingY);
            entry.putInt("bRingZ", pairing.bRingZ);
            pairingList.add(entry);
        }
        tag.put("pairings", pairingList);
        return tag;
    }

    public void reset() {
        phase = Phase.NONE;
        hostId = null;
        hostName = "";
        targetSize = 4;
        round = 0;
        winnerName = "";
        signupDeadline = 0L;
        signupWarned = false;
        entrants.clear();
        pairings.clear();
    }

    public Entrant entrant(UUID id) {
        for (Entrant entrant : entrants) {
            if (entrant.id.equals(id)) return entrant;
        }
        return null;
    }

    public List<Entrant> alive() {
        List<Entrant> survivors = new ArrayList<>();
        for (Entrant entrant : entrants) {
            if (!entrant.eliminated) survivors.add(entrant);
        }
        return survivors;
    }
}
