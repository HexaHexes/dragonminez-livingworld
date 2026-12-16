package com.dmzlivingworld.network;

import com.dmzlivingworld.training.LWGodKiManager;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S action for the god ki training menu (issue #16 T5): start a module, refresh the rows
 * or pause the running exercise. The server validates the panel token, its expiry and the
 * action rate limit before anything happens.
 */
public record LWGodKiActionPacket(UUID token, int module) {
    /** Refresh rows without changing anything. */
    public static final int REFRESH = -1;
    /** Pause (stop) the running exercise, keeping the menu open. */
    public static final int PAUSE = -2;

    public LWGodKiActionPacket {
        if (token == null) token = new UUID(0L, 0L);
    }

    public static void encode(LWGodKiActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.token);
        buf.writeVarInt(msg.module);
    }

    public static LWGodKiActionPacket decode(FriendlyByteBuf buf) {
        return new LWGodKiActionPacket(buf.readUUID(), buf.readVarInt());
    }

    public static void handle(LWGodKiActionPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ServerPlayer player = ctx.getSender();
        if (player != null) {
            ctx.enqueueWork(() -> LWGodKiManager.action(player, msg.token, msg.module));
        }
        ctx.setPacketHandled(true);
    }
}
