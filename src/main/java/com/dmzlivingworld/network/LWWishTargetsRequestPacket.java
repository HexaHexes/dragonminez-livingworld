package com.dmzlivingworld.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S revive-target request (issue #17 W3): the client asks for the currently
 * revivable players when the screen lists a wish that carries targets. LW
 * mirrors DMZ's own source (the same revivability rule the grant validates),
 * because DMZ's {@code ReviveTargetsS2C} handler only feeds DMZ's own screen.
 */
public final class LWWishTargetsRequestPacket {

    public LWWishTargetsRequestPacket() {}

    public LWWishTargetsRequestPacket(FriendlyByteBuf ignored) {}

    public void encode(FriendlyByteBuf ignored) {}

    public static void handle(LWWishTargetsRequestPacket msg,
            Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null) {
                com.dmzlivingworld.wish.LWWishScreenHandler.reviveTargets(player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
