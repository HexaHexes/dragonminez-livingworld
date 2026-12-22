package com.dmzlivingworld.network;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S action for the wish screen (issue #17 W2): pick, confirm, take-back or
 * close. The server validates the panel token and rate limit before anything.
 */
public record LWWishActionPacket(UUID token, int action, String wishType) {
    /** Pick a wish type. */
    public static final int PICK = 0;
    /** Confirm the current picks and submit. */
    public static final int CONFIRM = 1;
    /** Take back the current picks. */
    public static final int TAKE_BACK = 2;
    /** Close the screen. */
    public static final int CLOSE = 3;

    public LWWishActionPacket {
        if (token == null) token = new UUID(0L, 0L);
        if (wishType == null) wishType = "";
    }

    public static void encode(LWWishActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.token);
        buf.writeVarInt(msg.action);
        buf.writeUtf(msg.wishType, 128);
    }

    public static LWWishActionPacket decode(FriendlyByteBuf buf) {
        return new LWWishActionPacket(buf.readUUID(), buf.readVarInt(), buf.readUtf(128));
    }

    public static void handle(LWWishActionPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ServerPlayer player = ctx.getSender();
        if (player != null) {
            ctx.enqueueWork(() -> com.dmzlivingworld.wish.LWWishScreenHandler.handle(
                    player, msg.token, msg.action, msg.wishType));
        }
        ctx.setPacketHandled(true);
    }
}
