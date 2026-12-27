package com.dmzlwfusion.mixin;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.training.LWTrialRules;
import com.dragonminez.common.network.C2S.UpdateSkillC2S;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.StatsSyncS2C;
import com.dragonminez.common.stats.StatsData;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The trial skills' purchase gate (issue #16 T7g): the levels the master
 * trials grant cannot be bought with TP - earned means earned. Sparking's own
 * gate mixin enforces the identical rule while it is installed; this one is
 * the durable fallback that takes over only when that gate is absent (its
 * marker method disappears from the target class), so the pack never carries
 * both refusals at once and never loses the gate if Sparking is ever dropped.
 * {@code require = 0} degrades silently rather than crashing if a future DMZ
 * build moves the lambda.
 */
@Mixin(value = UpdateSkillC2S.class, remap = false)
public abstract class LWSkillPurchaseGateMixin {

    @Shadow
    @Final
    private String skillName;

    @Shadow
    @Final
    private UpdateSkillC2S.SkillAction action;

    @Inject(method = "lambda$handle$0", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void livingworld$gateTrialPurchase(ServerPlayer player, StatsData stats,
            CallbackInfo callback) {
        if (stats == null || stats.getSkills() == null) return;
        if (sparkingGatePresent()) return;
        if (action != UpdateSkillC2S.SkillAction.PURCHASE
                && action != UpdateSkillC2S.SkillAction.UPGRADE) {
            return;
        }
        int current = stats.getSkills().getSkillLevel(
                skillName == null ? "" : skillName.toLowerCase(java.util.Locale.ROOT));
        if (!LWTrialRules.purchaseSkipsTrial(skillName, current)) return;
        player.displayClientMessage(LWLang.text("trial.purchase.gated")
                .copy().withStyle(net.minecraft.ChatFormatting.RED), false);
        NetworkHandler.sendToPlayer(new StatsSyncS2C(player), player);
        callback.cancel();
    }

    /**
     * Sparking's gate mixin announces itself with a unique marker method on
     * the target class - when that marker is present the primary gate runs
     * and this fallback stays silent.
     */
    @Unique
    private static boolean sparkingGatePresent() {
        for (java.lang.reflect.Method method : UpdateSkillC2S.class.getDeclaredMethods()) {
            if (method.getName().startsWith("dmzsparking$gateApplied")) return true;
        }
        return false;
    }
}
