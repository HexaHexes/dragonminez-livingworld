package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.config.LivingWorldConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of Sparking's master-trial entry (issue #16 T8): the trainers'
 * only way in is the dialogue node this method serves, so with it cancelled
 * Sparking's trials are unreachable while Living World's remain open at
 * {@code /livingworld trial}. @Pseudo keeps the mixin inert when Sparking is
 * absent; the {@code sparkingTrainingEnabled} flip is the T8 lever.
 */
@Pseudo
@Mixin(value = com.yami.dmzsparking.form.MasterTrials.class, remap = false)
public abstract class SparkingTrialStandDownMixin {

    @Inject(method = "fromDialogue", at = @At("HEAD"), cancellable = true, require = 0)
    private static void livingworld$fromDialogue(net.minecraft.server.level.ServerPlayer player,
            String npcId, int entityId, int choice, CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingTrainingEnabled()) ci.cancel();
    }
}
