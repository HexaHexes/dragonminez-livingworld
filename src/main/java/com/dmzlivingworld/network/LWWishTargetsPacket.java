package com.dmzlivingworld.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C revive-target roster (issue #17 W3): the players a {@code revive} wish
 * may be spent on right now. The client feeds the list into the pick model's
 * target picker; the grant re-validates every id on DMZ's side.
 */
public record LWWishTargetsPacket(List<Entry> targets) {
    private static final int MAX_TARGETS = 64;

    public LWWishTargetsPacket {
        targets = targets == null ? List.of() : List.copyOf(targets);
    }

    public record Entry(UUID id, String name) {}

    public static void encode(LWWishTargetsPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(Math.min(MAX_TARGETS, msg.targets.size()));
        for (int i = 0; i < Math.min(MAX_TARGETS, msg.targets.size()); i++) {
            Entry e = msg.targets.get(i);
            buf.writeUUID(e.id());
            buf.writeUtf(e.name(), 64);
        }
    }

    public static LWWishTargetsPacket decode(FriendlyByteBuf buf) {
        int count = Math.min(MAX_TARGETS, Math.max(0, buf.readVarInt()));
        List<Entry> targets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            targets.add(new Entry(buf.readUUID(), buf.readUtf(64)));
        }
        return new LWWishTargetsPacket(targets);
    }

    public static void handle(LWWishTargetsPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.dmzlivingworld.client.screen.LWWishScreen.receiveTargets(msg)));
        ctx.setPacketHandled(true);
    }
}
