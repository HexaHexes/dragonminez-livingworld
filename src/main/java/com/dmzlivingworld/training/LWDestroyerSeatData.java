package com.dmzlivingworld.training;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The destroyer seat (issue #16): the one God of Destruction appointment of a
 * world, surviving restarts. Sparking keeps it in a SavedData of its own
 * ({@code DestroyerSeat}); Living World needs only the holder, so the record
 * stays one overworld entry readable from every player's menu. The seat is
 * either open or held by a name - there is no second appointment.
 */
public final class LWDestroyerSeatData extends SavedData {
    private static final String DATA_NAME = "livingworld_destroyer_seat_v1";
    private static final String HOLDER = "Holder";
    private static final String HOLDER_NAME = "HolderName";

    private UUID holder;
    private String holderName = "";

    public static LWDestroyerSeatData get(ServerLevel anyLevel) {
        ServerLevel overworld = anyLevel.getServer().overworld();
        return overworld.getDataStorage().computeIfAbsent(
                LWDestroyerSeatData::load, LWDestroyerSeatData::new, DATA_NAME);
    }

    /** Sparking's seat rule: it may be taken while open, or by its own holder. */
    public boolean mayTake(UUID player) {
        return player != null && (holder == null || holder.equals(player));
    }

    public void claim(UUID player, String name) {
        holder = player;
        holderName = name == null ? "" : name;
        setDirty();
    }

    /** The holder's display name, empty while the seat is open. */
    public String holderName() {
        return holder == null ? "" : holderName;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        if (holder != null) {
            tag.putUUID(HOLDER, holder);
            tag.putString(HOLDER_NAME, holderName == null ? "" : holderName);
        }
        return tag;
    }

    public static LWDestroyerSeatData load(CompoundTag tag) {
        LWDestroyerSeatData data = new LWDestroyerSeatData();
        if (tag.hasUUID(HOLDER)) {
            data.holder = tag.getUUID(HOLDER);
            data.holderName = tag.getString(HOLDER_NAME);
        }
        return data;
    }
}
