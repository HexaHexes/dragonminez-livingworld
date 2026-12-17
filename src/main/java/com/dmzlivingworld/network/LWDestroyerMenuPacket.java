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
 * S2C snapshot for the Beerus destroyer career menu (issue #16 T6). Presentation only: the
 * server resolves every stage row, prerequisite line and start refusal; the client never
 * decides what may run. An inactive packet closes the screen.
 */
public record LWDestroyerMenuPacket(boolean open, UUID token, Component notice, boolean exercising,
        List<Req> gates, List<Row> rows) {
    private static final int MAX_GATES = 16;
    private static final int MAX_ROWS = 24;
    private static final int MAX_ROW_REQS = 16;

    public LWDestroyerMenuPacket {
        if (token == null) token = new UUID(0L, 0L);
        if (notice == null) notice = Component.empty();
        gates = gates == null ? List.of() : List.copyOf(gates);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** One requirement line: met flag plus its localized label. */
    public record Req(boolean met, Component text) {}

    /**
     * One menu row. Status follows Sparking's TrainingRow contract so the client can color
     * the list without interpreting game state.
     */
    public record Row(int module, Component name, int status, int best, List<Req> reqs) {
        public static final int LOCKED = 0;
        public static final int READY = 1;
        public static final int CURRENT = 2;
        public static final int DONE = 3;
        public static final int OPTIONAL = 4;

        public Row {
            if (name == null) name = Component.empty();
            reqs = reqs == null ? List.of() : List.copyOf(reqs);
        }
    }

    public static void encode(LWDestroyerMenuPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.open);
        buf.writeUUID(msg.token);
        buf.writeComponent(msg.notice);
        buf.writeBoolean(msg.exercising);
        writeReqs(buf, msg.gates);
        buf.writeVarInt(Math.min(MAX_ROWS, msg.rows.size()));
        for (int i = 0; i < Math.min(MAX_ROWS, msg.rows.size()); i++) {
            Row row = msg.rows.get(i);
            buf.writeVarInt(row.module());
            buf.writeComponent(row.name());
            buf.writeVarInt(row.status());
            buf.writeVarInt(row.best());
            writeReqs(buf, row.reqs());
        }
    }

    public static LWDestroyerMenuPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        UUID token = buf.readUUID();
        Component notice = buf.readComponent();
        boolean exercising = buf.readBoolean();
        List<Req> gates = readReqs(buf);
        int count = Math.min(MAX_ROWS, Math.max(0, buf.readVarInt()));
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int module = buf.readVarInt();
            Component name = buf.readComponent();
            int status = buf.readVarInt();
            int best = buf.readVarInt();
            rows.add(new Row(module, name, status, best, readReqs(buf)));
        }
        return new LWDestroyerMenuPacket(open, token, notice, exercising, gates, rows);
    }

    private static void writeReqs(FriendlyByteBuf buf, List<Req> reqs) {
        int n = Math.min(MAX_ROW_REQS, reqs.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            buf.writeBoolean(reqs.get(i).met());
            buf.writeComponent(reqs.get(i).text());
        }
    }

    private static List<Req> readReqs(FriendlyByteBuf buf) {
        int n = Math.min(MAX_ROW_REQS, Math.max(0, buf.readVarInt()));
        List<Req> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new Req(buf.readBoolean(), buf.readComponent()));
        }
        return out;
    }

    public static void handle(LWDestroyerMenuPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.dmzlivingworld.client.screen.LWDestroyerMenuScreen.receive(msg)));
        ctx.setPacketHandled(true);
    }
}
