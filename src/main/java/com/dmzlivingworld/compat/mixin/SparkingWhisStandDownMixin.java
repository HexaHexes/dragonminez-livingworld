package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.config.LivingWorldConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stand-down of Sparking's Whis/Beerus program entry (issue #16 T8): the same
 * fence as the trial stand-down - with {@code fromDialogue} cancelled, the
 * god ki acquisition program is unreachable while Living World's training
 * menu stays open at {@code /livingworld lesson menu}. @Pseudo keeps the
 * mixin inert when Sparking is absent.
 */
@Pseudo
@Mixin(value = com.yami.dmzsparking.form.GodKiTraining.class, remap = false)
public abstract class SparkingWhisStandDownMixin {

    @Inject(method = "fromDialogue", at = @At("HEAD"), cancellable = true, require = 0)
    private static void livingworld$fromDialogue(net.minecraft.server.level.ServerPlayer player,
            String npcId, int entityId, int choiceIndex, CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingTrainingEnabled()) ci.cancel();
    }
}
