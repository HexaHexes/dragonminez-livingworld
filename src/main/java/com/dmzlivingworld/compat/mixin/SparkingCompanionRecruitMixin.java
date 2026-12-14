package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.config.LivingWorldConfig;
import com.yami.dmzsparking.companion.Recruit;
import com.yami.dmzsparking.living.SaiyanResident;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Living World's stand-down of Sparking's companion recruitment (issue #7
 * P6): Living World is the pack standard, so Sparking's offer lifecycle is
 * fenced off - {@code clicked} falls through to the plain dialogue exactly
 * as it does for a non-candidate (silent {@code false}), while explicit
 * recruitment actions ({@code offerFighter}, {@code accept}) get a red
 * explanation instead of a vanished offer.
 *
 * <p>The audit on #7 found no config path to zero companions: {@code
 * maxPerPlayer} floors at 1 and {@code CompanionRules.full} at
 * {@code max(1, most)}, hence this mixin. Every injection is gated by the
 * {@code sparkingCompanionsEnabled} switch (default false), and @Pseudo
 * keeps it inert when Sparking is absent.</p>
 */
@Pseudo
@Mixin(value = Recruit.class, remap = false)
public abstract class SparkingCompanionRecruitMixin {

    /** Non-candidates already return false; the stand-down makes every fighter one. */
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$clicked(SaiyanResident resident, ServerPlayer player,
            CallbackInfoReturnable<Boolean> cir) {
        if (!LivingWorldConfig.sparkingCompanionsEnabled()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "offerFighter", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$offerFighter(ServerPlayer player, String key, Entity source,
            boolean own, CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingCompanionsEnabled()) {
            refuse(player);
            ci.cancel();
        }
    }

    @Inject(method = "accept", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$accept(ServerPlayer player, long token, CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingCompanionsEnabled()) {
            refuse(player);
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static void refuse(ServerPlayer player) {
        player.displayClientMessage(Component.literal(
                "[Living World] Living World companions are the pack standard here; recruiting is turned off.")
                .withStyle(net.minecraft.ChatFormatting.RED), false);
    }
}
