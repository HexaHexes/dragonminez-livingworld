package com.dmzlivingworld.compat;

import net.minecraft.server.level.ServerPlayer;

/**
 * Living World's bridge into Sparking's kept-wish economy (issue #2): mints
 * the kept credit that makes the offer redeemable and opens the one choice
 * list serving both populations - the machinery the DMZ revive wish uses.
 */
public final class LivingWorldRevival {

    private LivingWorldRevival() {
    }

    /** Called by LW's FighterRevivalWish when its mode is CHOICE. */
    public static void creditAndOffer(ServerPlayer player, String list) {
        String dragon = "porunga".equals(list) ? "porunga_daima" : "shenron";
        SparkingAccess.creditAndOffer(player, dragon,
                list == null ? "shenron" : list);
    }
}
