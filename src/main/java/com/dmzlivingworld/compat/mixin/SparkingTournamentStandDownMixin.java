package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.compat.SparkingStandDown;
import com.yami.dmzsparking.tournament.TournamentService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of Sparking's legacy tournament driver (issue #14 A5): with
 * {@code onTick} cancelled the SavedData state machine never progresses, so
 * no legacy tournament can run beside Living World's. @Pseudo keeps the
 * mixin inert when Sparking is absent; the config flip re-enables it.
 */
@Pseudo
@Mixin(value = TournamentService.class, remap = false)
public abstract class SparkingTournamentStandDownMixin {

    @Inject(method = "onTick", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$onTick(
            net.minecraftforge.event.TickEvent.ServerTickEvent event, CallbackInfo ci) {
        if (SparkingStandDown.off()) {
            ci.cancel();
        }
    }
}
