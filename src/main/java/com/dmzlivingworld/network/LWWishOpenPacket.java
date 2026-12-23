package com.dmzlivingworld.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S open request for the wish screen (issue #17 W3): sent by the screen
 * replacement hook when DMZ's (or Sparking's) wish screen opens. The server
 * re-validates everything - config, ownership, range, the dragon's state -
 * before it pushes the snapshot.
 */
public record LWWishOpenPacket(int dragonEntityId) {

    public static void encode(LWWishOpenPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.dragonEntityId);
    }

    public static LWWishOpenPacket decode(FriendlyByteBuf buf) {
        return new LWWishOpenPacket(buf.readVarInt());
    }

    public static void handle(LWWishOpenPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null) {
                com.dmzlivingworld.wish.LWWishScreenHandler.openDragon(player,
                        msg.dragonEntityId);
            }
        });
        ctx.setPacketHandled(true);
    }
}
