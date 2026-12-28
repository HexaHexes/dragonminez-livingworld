package com.dmzlivingworld.world;

import com.dragonminez.common.wish.Wish;
import net.minecraft.server.level.ServerPlayer;

/**
 * The companion-leave wish (issue #17 W6): every travelling companion is
 * released with the let-go line - a dragon's parting, not an abandonment.
 */
public class LWCompanionLeaveWish extends Wish {

    public LWCompanionLeaveWish(String name, String description) {
        super(name, description, "livingworld_companion_leave");
    }

    @Override
    public void grant(ServerPlayer player) {
        int released = LivingBondManager.wishReleaseAll(player);
        if (released <= 0) {
            player.displayClientMessage(
                    com.dmzlivingworld.client.LWLang.text("wish.companion.none")
                            .copy().withStyle(net.minecraft.ChatFormatting.RED), false);
            return;
        }
        player.displayClientMessage(com.dmzlivingworld.client.LWLang.text(
                "wish.companion.released", released).copy()
                .withStyle(net.minecraft.ChatFormatting.GOLD), false);
    }
}
