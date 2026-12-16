package com.dmzlivingworld.network;

import com.dmzlivingworld.client.screen.LWLessonBoardOverlay;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C snapshot for the lesson HUD board (issue #16 T4). Presentation only: the server decides
 * every lesson outcome and pushes the resolved line; the client never simulates progress.
 * An inactive packet clears the board.
 */
public record LWLessonBoardPacket(boolean active, String title, String line, int holdTicks) {
    public static final int HOLD_TICKS = 600;

    public LWLessonBoardPacket {
        if (title == null) title = "";
        if (line == null) line = "";
        holdTicks = Math.max(0, holdTicks);
    }

    public static void encode(LWLessonBoardPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.active);
        buf.writeUtf(msg.title, 256);
        buf.writeUtf(msg.line, 768);
        buf.writeVarInt(msg.holdTicks);
    }

    public static LWLessonBoardPacket decode(FriendlyByteBuf buf) {
        boolean active = buf.readBoolean();
        String title = buf.readUtf(256);
        String line = buf.readUtf(768);
        int holdTicks = buf.readVarInt();
        return new LWLessonBoardPacket(active, title, line, holdTicks);
    }

    public static void handle(LWLessonBoardPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LWLessonBoardOverlay.update(msg)));
        ctx.setPacketHandled(true);
    }
}
