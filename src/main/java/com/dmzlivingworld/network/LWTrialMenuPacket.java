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
 * S2C snapshot for the master-trial menu (issue #16 T7b). Presentation only:
 * the server resolves every offered kind, its earned/ready state and its
 * requirement lines; the client never decides what may be tried. An inactive
 * packet closes the screen.
 */
public record LWTrialMenuPacket(boolean open, UUID token, Component notice,
        int teacherEntityId, String teacher, List<Row> rows) {
    private static final int MAX_ROWS = 24;
    private static final int MAX_ROW_REQS = 16;

    public LWTrialMenuPacket {
        if (token == null) token = new UUID(0L, 0L);
        if (notice == null) notice = Component.empty();
        if (teacher == null) teacher = "";
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** One requirement line: met flag plus its localized label. */
    public record Req(boolean met, Component text) {}

    /**
     * One offered trial: the kind ordinal (the action packet echoes it), the
     * active stage for the staged kinds (0 otherwise), its display name, the
     * TrainingRow status and its requirement lines.
     */
    public record Row(int kind, int stage, Component name, int status,
            List<Req> reqs) {
        public static final int LOCKED = 0;
        public static final int READY = 1;
        public static final int DONE = 3;
    }

    public static void encode(LWTrialMenuPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.open);
        buf.writeUUID(msg.token);
        buf.writeComponent(msg.notice);
        buf.writeVarInt(msg.teacherEntityId);
        buf.writeUtf(msg.teacher, 64);
        buf.writeVarInt(Math.min(MAX_ROWS, msg.rows.size()));
        for (int i = 0; i < Math.min(MAX_ROWS, msg.rows.size()); i++) {
            Row row = msg.rows.get(i);
            buf.writeVarInt(row.kind());
            buf.writeVarInt(row.stage());
            buf.writeComponent(row.name());
            buf.writeVarInt(row.status());
            writeReqs(buf, row.reqs());
        }
    }

    public static LWTrialMenuPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        UUID token = buf.readUUID();
        Component notice = buf.readComponent();
        int teacherEntityId = buf.readVarInt();
        String teacher = buf.readUtf(64);
        int count = Math.min(MAX_ROWS, Math.max(0, buf.readVarInt()));
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int kind = buf.readVarInt();
            int stage = buf.readVarInt();
            Component name = buf.readComponent();
            int status = buf.readVarInt();
            rows.add(new Row(kind, stage, name, status, readReqs(buf)));
        }
        return new LWTrialMenuPacket(open, token, notice, teacherEntityId, teacher, rows);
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

    public static void handle(LWTrialMenuPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.dmzlivingworld.client.screen.LWTrialMenuScreen.receive(msg)));
        ctx.setPacketHandled(true);
    }
}
