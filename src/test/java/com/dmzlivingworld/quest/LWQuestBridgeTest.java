package com.dmzlivingworld.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/**
 * Issue #15 Q2b: the percent the bridge mirrors into the engine record must
 * match what the Active Quest HUD renders - supply measures gathered against
 * needed across the exact basket, patrol measures route legs against route
 * length, and types without a record report -1 so the mirror stays inert.
 */
class LWQuestBridgeTest {

    private static CompoundTag supply(final String... progressAndNeed) {
        final CompoundTag req = new CompoundTag();
        req.putString("Type", "PROVISIONS");
        final ListTag items = new ListTag();
        for (int i = 0; i < progressAndNeed.length; i += 2) {
            final CompoundTag line = new CompoundTag();
            line.putString("Name", "item" + i);
            line.putInt("Progress", Integer.parseInt(progressAndNeed[i]));
            line.putInt("Need", Integer.parseInt(progressAndNeed[i + 1]));
            items.add(line);
        }
        req.put("SupplyItems", items);
        return req;
    }

    private static CompoundTag patrol(final boolean started, final int leg, final int routeLegs) {
        final CompoundTag req = new CompoundTag();
        req.putString("Type", "PATROL");
        req.putBoolean("Started", started);
        req.putInt("PatrolLeg", leg);
        if (routeLegs > 0) {
            final ListTag route = new ListTag();
            for (int i = 0; i < routeLegs; i++) route.add(new CompoundTag());
            req.put("PatrolRoute", route);
        }
        return req;
    }

    @Test
    void supply_percent_counts_gathered_over_needed() {
        assertEquals(55, LWQuestBridge.requestPercent(supply("3", "5", "2", "4")),
                "5 of 9 gathered must read 55 percent");
        assertEquals(100, LWQuestBridge.requestPercent(supply("5", "5")),
                "a full basket must read 100 percent");
        assertEquals(0, LWQuestBridge.requestPercent(supply()),
                "an empty basket must read 0 percent");
        assertEquals(100, LWQuestBridge.requestPercent(supply("9", "5")),
                "over-delivery must clamp to 100 percent");
    }

    @Test
    void patrol_percent_tracks_route_legs() {
        assertEquals(0, LWQuestBridge.requestPercent(patrol(false, 0, 0)),
                "a patrol that has not started must read 0 percent");
        assertEquals(40, LWQuestBridge.requestPercent(patrol(true, 1, 0)),
                "leg 2 of the default 5-leg route must read 40 percent");
        assertEquals(100, LWQuestBridge.requestPercent(patrol(true, 2, 3)),
                "the final leg of a 3-leg route must read 100 percent");
    }

    @Test
    void unsupported_types_have_no_record() {
        final CompoundTag rescue = new CompoundTag();
        rescue.putString("Type", "RESCUE");
        assertEquals(-1, LWQuestBridge.requestPercent(rescue),
                "transient request types must not produce a percent");
        assertEquals(-1, LWQuestBridge.requestPercent(new CompoundTag()),
                "an empty tag must not produce a percent");
        assertEquals(-1, LWQuestBridge.requestPercent(null),
                "a missing tag must not produce a percent");
    }
}
