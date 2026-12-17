package com.dmzlivingworld.network;

import com.dmzlivingworld.training.LWDestroyerManager;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S action for the destroyer career menu (issue #16 T6): start a stage, refresh the rows
 * or pause the running lesson. The server validates the panel token, its expiry and the
 * action rate limit before anything happens.
 */
public record LWDestroyerActionPacket(UUID token, int step) {
    /** Refresh rows without changing anything. */
    public static final int REFRESH = -1;
    /** Pause (stop) the running lesson, keeping the menu open. */
    public static final int PAUSE = -2;

    public LWDestroyerActionPacket {
        if (token == null) token = new UUID(0L, 0L);
    }

    public static void encode(LWDestroyerActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.token);
        buf.writeVarInt(msg.step);
    }

    public static LWDestroyerActionPacket decode(FriendlyByteBuf buf) {
        return new LWDestroyerActionPacket(buf.readUUID(), buf.readVarInt());
    }

    public static void handle(LWDestroyerActionPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ServerPlayer player = ctx.getSender();
        if (player != null) {
            ctx.enqueueWork(() -> LWDestroyerManager.action(player, msg.token, msg.step));
        }
        ctx.setPacketHandled(true);
    }
}
