package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.config.LivingWorldConfig;
import com.yami.dmzsparking.companion.Companions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Living World's stand-down of Sparking's companion system (issue #7 P6):
 * {@code recruit} is the single join funnel - the offer-accept path and the
 * Shenron own-companion wish both end here - and {@code onServerTick} is the
 * system's global handler, so cancelling both leaves exactly one live
 * companion system (Living World's) and lets Sparking's tick leave the #3
 * census, as the issue requires.
 *
 * <p>Both injections are gated by {@code sparkingCompanionsEnabled}
 * (default false) and @Pseudo keeps them inert when Sparking is absent;
 * the dev/gametest classpath carries Sparking, so the GameTestServer run
 * verifies the injections actually apply.</p>
 */
@Pseudo
@Mixin(value = Companions.class, remap = false)
public abstract class SparkingCompanionTickMixin {

    @Inject(method = "recruit", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$recruit(ServerPlayer owner, String key, Entity source,
            boolean own, CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingCompanionsEnabled()) {
            owner.displayClientMessage(Component.literal(
                    "[Living World] Living World companions are the pack standard here; recruiting is turned off.")
                    .withStyle(net.minecraft.ChatFormatting.RED), false);
            ci.cancel();
        }
    }

    /** The system has no companions left to tick; leave the census (#3). */
    @Inject(method = "onServerTick", at = @At("HEAD"), cancellable = true)
    private static void dmzlivingworld$onServerTick(TickEvent.ServerTickEvent event,
            CallbackInfo ci) {
        if (!LivingWorldConfig.sparkingCompanionsEnabled()) {
            ci.cancel();
        }
    }
}
