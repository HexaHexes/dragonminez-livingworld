package com.dmzlivingworld.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/**
 * Issue #16: the destroyer seat record round-trips through its NBT and keeps
 * Sparking's seat rule - open until taken, one holder, no second appointment.
 */
class LWDestroyerSeatDataTest {

    @Test
    void aFreshSeatIsOpenAndMayBeTakenByAnyone() {
        LWDestroyerSeatData seat = LWDestroyerSeatData.load(new CompoundTag());
        assertEquals("", seat.holderName());
        assertTrue(seat.mayTake(UUID.randomUUID()));
        assertTrue(seat.mayTake(UUID.randomUUID()));
    }

    @Test
    void theHolderSurvivesTheRestartThroughNbt() {
        UUID id = UUID.fromString("0b0d0e0f-1112-1314-1516-1718191a1b1c");
        LWDestroyerSeatData seat = new LWDestroyerSeatData();
        seat.claim(id, "Beerus");
        LWDestroyerSeatData reloaded = LWDestroyerSeatData.load(seat.save(new CompoundTag()));
        assertTrue(reloaded.mayTake(id));
        assertFalse(reloaded.mayTake(UUID.randomUUID()));
        assertEquals("Beerus", reloaded.holderName());
    }

    @Test
    void theHolderMayRetakeTheSeatButARivalMayNot() {
        UUID holder = UUID.randomUUID();
        UUID rival = UUID.randomUUID();
        LWDestroyerSeatData seat = new LWDestroyerSeatData();
        seat.claim(holder, "Beerus");
        assertTrue(seat.mayTake(holder));
        assertFalse(seat.mayTake(rival));
        assertFalse(seat.mayTake(null));
    }
}
