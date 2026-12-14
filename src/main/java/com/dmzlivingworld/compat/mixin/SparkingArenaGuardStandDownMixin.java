package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.compat.SparkingStandDown;
import com.yami.dmzsparking.arena.v2.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of Sparking's v2 match driver (issue #14 A5): countdown/fight/
 * ending phases advance only here, so cancelling it freezes every v2 match -
 * one of the four arena tick classes the census note on #3 tracks. @Pseudo
 * keeps the mixin inert when Sparking is absent.
 */
@Pseudo
@Mixin(value = Guard.class, remap = false)
public abstract class SparkingArenaGuardStandDownMixin {

    @Inject(method = "onTick", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$onTick(
            net.minecraftforge.event.TickEvent.ServerTickEvent event, CallbackInfo ci) {
        if (SparkingStandDown.off()) {
            ci.cancel();
        }
    }
}
