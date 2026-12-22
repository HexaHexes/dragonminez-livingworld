package com.dmzlivingworld.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C snapshot for the wish screen (issue #17 W2). Presentation only: the server
 * resolves the available types, the current picks and the confirm requirements;
 * the client renders and forwards actions.
 */
public record LWWishScreenPacket(boolean open, UUID token, Component notice, String dragonId,
        List<Entry> entries, List<Req> confirms) {
    private static final int MAX_ENTRIES = 20;
    private static final int MAX_CONFIRMS = 8;

    public LWWishScreenPacket {
        if (token == null) token = new UUID(0L, 0L);
        if (notice == null) notice = Component.empty();
        entries = entries == null ? List.of() : List.copyOf(entries);
        confirms = confirms == null ? List.of() : List.copyOf(confirms);
    }

    /** One wish type entry: the registry type, its theme label, its marks and pick state. */
    public record Entry(String type, Component themeLabel, Component markLabel,
            boolean picked, boolean needsConfirm, boolean available) {}

    /** One confirm-requirement line. */
    public record Req(boolean met, Component text) {}

    public static void encode(LWWishScreenPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.open);
        buf.writeUUID(msg.token);
        buf.writeComponent(msg.notice);
        buf.writeUtf(msg.dragonId, 128);
        buf.writeVarInt(Math.min(MAX_ENTRIES, msg.entries.size()));
        for (int i = 0; i < Math.min(MAX_ENTRIES, msg.entries.size()); i++) {
            Entry e = msg.entries.get(i);
            buf.writeUtf(e.type(), 128);
            buf.writeComponent(e.themeLabel());
            buf.writeComponent(e.markLabel());
            buf.writeBoolean(e.picked());
            buf.writeBoolean(e.needsConfirm());
            buf.writeBoolean(e.available());
        }
        buf.writeVarInt(Math.min(MAX_CONFIRMS, msg.confirms.size()));
        for (int i = 0; i < Math.min(MAX_CONFIRMS, msg.confirms.size()); i++) {
            buf.writeBoolean(msg.confirms.get(i).met());
            buf.writeComponent(msg.confirms.get(i).text());
        }
    }

    public static LWWishScreenPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        UUID token = buf.readUUID();
        Component notice = buf.readComponent();
        String dragonId = buf.readUtf(128);
        int count = Math.min(MAX_ENTRIES, Math.max(0, buf.readVarInt()));
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buf.readUtf(128), buf.readComponent(), buf.readComponent(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
        }
        int reqCount = Math.min(MAX_CONFIRMS, Math.max(0, buf.readVarInt()));
        List<Req> confirms = new ArrayList<>(reqCount);
        for (int i = 0; i < reqCount; i++) {
            confirms.add(new Req(buf.readBoolean(), buf.readComponent()));
        }
        return new LWWishScreenPacket(open, token, notice, dragonId, entries, confirms);
    }

    public static void handle(LWWishScreenPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.dmzlivingworld.client.screen.LWWishScreen.receive(msg)));
        ctx.setPacketHandled(true);
    }
}
