package com.dmzlivingworld.network;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S action for the trial menu (issue #16 T7b): refresh the rows (kind -1) or
 * ask to start a kind at a stage. The server validates the panel token, the
 * expiry, the rate limit, the teacher window and the needs before anything
 * starts; a refused start re-opens the window with the red refusal notice.
 */
public record LWTrialActionPacket(UUID token, int entityId, int kind, int stage) {
    /** Refresh the window (Sparking's kind = -1). */
    public static final int REFRESH = -1;

    public LWTrialActionPacket {
        if (token == null) token = new UUID(0L, 0L);
    }

    public static void encode(LWTrialActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.token);
        buf.writeVarInt(msg.entityId);
        buf.writeVarInt(msg.kind + 1);
        buf.writeVarInt(msg.stage);
    }

    public static LWTrialActionPacket decode(FriendlyByteBuf buf) {
        return new LWTrialActionPacket(buf.readUUID(), buf.readVarInt(),
                buf.readVarInt() - 1, buf.readVarInt());
    }

    public static void handle(LWTrialActionPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null) {
                com.dmzlivingworld.training.LWTrialManager.action(player, msg.token,
                        msg.entityId, msg.kind, msg.stage);
            }
        });
        ctx.setPacketHandled(true);
    }
}
