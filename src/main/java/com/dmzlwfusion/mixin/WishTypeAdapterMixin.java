package com.dmzlwfusion.mixin;

import com.dmzlivingworld.world.ClearWantedWish;
import com.dmzlivingworld.world.FighterRevivalWish;
import com.dragonminez.common.wish.Wish;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(com.dragonminez.common.util.gson.WishTypeAdapterFactory.class)
public abstract class WishTypeAdapterMixin {
    @Inject(method = "classForType", at = @At("HEAD"), cancellable = true, remap = false)
    private static void livingworld$wishType(String type, CallbackInfoReturnable<Class<? extends Wish>> cir) {
        if ("livingworld_revive_fighter".equals(type)) {
            cir.setReturnValue(FighterRevivalWish.class);
        } else if ("livingworld_clear_wanted".equals(type)) {
            cir.setReturnValue(ClearWantedWish.class);
        }
    }
}
