package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.compat.SparkingStandDown;
import com.yami.dmzsparking.arena.v2.net.ActionC2SPacket;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of every v2 arena action (issue #14 A5): pve/pvp starts, lobby
 * open/join/ready/kick/leave and the whole tournament command surface enter
 * through this one packet handle, so one fence refuses the entire current
 * UI with an explanation instead of letting clicks vanish. @Pseudo keeps the
 * mixin inert when Sparking is absent.
 */
@Pseudo
@Mixin(value = ActionC2SPacket.class, remap = false)
public abstract class SparkingV2ActionStandDownMixin {

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void dmzlivingworld$handle(Supplier<NetworkEvent.Context> context, CallbackInfo ci) {
        if (!SparkingStandDown.off()) return;
        SparkingStandDown.refuse(context.get().getSender());
        ci.cancel();
    }
}
