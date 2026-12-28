package com.dmzlivingworld.compat.mixin;

import com.dmzlivingworld.world.FighterAfterlifeManager;
import com.dmzlivingworld.world.LWOfflineRevival;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One revive offer list (issue #2): before Sparking encodes an offer, Living
 * World's dead fighters are appended as rows - the record's list is the live
 * ArrayList offer() built, so the merge reaches encode without touching the
 * choice machinery. Capped at the same 64 rows offer() uses; closed packets
 * (the early-return paths) are skipped. All types touched here are public.
 */
@Pseudo
@Mixin(value = com.yami.dmzsparking.living.ReviveNet.class, remap = false)
public abstract class SparkingReviveNetMixin {

    private static final int ROWS_MOST = 64;

    @Inject(method = "send", at = @At("HEAD"))
    private static void livingworld$appendDead(ServerPlayer player,
            com.yami.dmzsparking.living.ReviveOfferS2C packet, CallbackInfo ci) {
        if (packet.closed()) {
            return;
        }
        List<com.yami.dmzsparking.living.ReviveOfferS2C.Row> rows = packet.rows();
        for (FighterAfterlifeManager.DeadFighter fighter
                : FighterAfterlifeManager.deadFighters(player.getServer().overworld())) {
            if (rows.size() >= ROWS_MOST) {
                return;
            }
            rows.add(new com.yami.dmzsparking.living.ReviveOfferS2C.Row(
                    "lw:" + fighter.id(), fighter.name(), -1L, "", "", 0, 0, 0, true, ""));
        }
        // The offline dead (issue #17 W4): the same lw: routing, the store's
        // own dedupe against Sparking's marks already applied in listed().
        for (Map.Entry<UUID, String> offline
                : LWOfflineRevival.listed(player.getServer(), ROWS_MOST)) {
            if (rows.size() >= ROWS_MOST) {
                return;
            }
            rows.add(new com.yami.dmzsparking.living.ReviveOfferS2C.Row(
                    "lw:" + offline.getKey(), offline.getValue(), -1L, "", "", 0, 0, 0,
                    true, ""));
        }
    }
}
