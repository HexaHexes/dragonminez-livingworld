package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.compat.SparkingStandDown;
import com.yami.dmzsparking.arena.ArenaLobbyActionC2SPacket;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of the v1 arena lobby surface (issue #14 A5): create/open/join/
 * kick and friends all enter through this packet handle, so one fence
 * refuses them with an explanation. @Pseudo keeps the mixin inert when
 * Sparking is absent.
 */
@Pseudo
@Mixin(value = ArenaLobbyActionC2SPacket.class, remap = false)
public abstract class SparkingLobbyActionStandDownMixin {

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void dmzlivingworld$handle(Supplier<NetworkEvent.Context> context, CallbackInfo ci) {
        if (!SparkingStandDown.off()) return;
        SparkingStandDown.refuse(context.get().getSender());
        ci.cancel();
    }
}
