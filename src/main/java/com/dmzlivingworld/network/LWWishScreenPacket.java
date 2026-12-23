package com.dmzlivingworld.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C snapshot for the wish screen (issue #17 W3): the dragon to grant on, the
 * dragon's real listed wishes with their pick rules, and the story-reset
 * factor for the confirm overlay. Presentation only - the client keeps the
 * pick model (Sparking's {@code WishPicks} port) and submits through DMZ's own
 * {@code GrantWishC2S}; this packet never grants.
 */
public record LWWishScreenPacket(boolean open, int dragonEntityId, String dragonType,
        int maxWishes, double storyFactor, List<Entry> entries) {
    private static final int MAX_ENTRIES = 24;

    public LWWishScreenPacket {
        if (dragonType == null) dragonType = "";
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /**
     * One listed wish: its position in the dragon's list (the grant packet
     * indexes this list), its type's classification and pick rules.
     */
    public record Entry(int index, String type, Component label, Component theme,
            Component marks, boolean repeatable, int maxTargets, boolean needsConfirm) {}

    public static void encode(LWWishScreenPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.open);
        buf.writeVarInt(msg.dragonEntityId);
        buf.writeUtf(msg.dragonType, 128);
        buf.writeVarInt(msg.maxWishes);
        buf.writeDouble(msg.storyFactor);
        buf.writeVarInt(Math.min(MAX_ENTRIES, msg.entries.size()));
        for (int i = 0; i < Math.min(MAX_ENTRIES, msg.entries.size()); i++) {
            Entry e = msg.entries.get(i);
            buf.writeVarInt(e.index());
            buf.writeUtf(e.type(), 128);
            buf.writeComponent(e.label());
            buf.writeComponent(e.theme());
            buf.writeComponent(e.marks());
            buf.writeBoolean(e.repeatable());
            buf.writeVarInt(e.maxTargets());
            buf.writeBoolean(e.needsConfirm());
        }
    }

    public static LWWishScreenPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        int dragonEntityId = buf.readVarInt();
        String dragonType = buf.readUtf(128);
        int maxWishes = buf.readVarInt();
        double storyFactor = buf.readDouble();
        int count = Math.min(MAX_ENTRIES, Math.max(0, buf.readVarInt()));
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buf.readVarInt(), buf.readUtf(128), buf.readComponent(),
                    buf.readComponent(), buf.readComponent(), buf.readBoolean(),
                    buf.readVarInt(), buf.readBoolean()));
        }
        return new LWWishScreenPacket(open, dragonEntityId, dragonType, maxWishes,
                storyFactor, entries);
    }

    public static void handle(LWWishScreenPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.dmzlivingworld.client.screen.LWWishScreen.receive(msg)));
        ctx.setPacketHandled(true);
    }
}
