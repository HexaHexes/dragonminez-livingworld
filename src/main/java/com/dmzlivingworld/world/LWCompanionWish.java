package com.dmzlivingworld.world;

import com.dragonminez.common.wish.Wish;
import net.minecraft.server.level.ServerPlayer;

/**
 * The companion wish (issue #17 W6, the owner's LW-surface decision): the
 * nearest willing fighter joins the wisher - a dragon's word outweighs a
 * first meeting. Living World's own companion surface
 * ({@link LivingBondManager}) is the backend; Sparking's companion injector
 * stood down.
 */
public class LWCompanionWish extends Wish {

    public LWCompanionWish(String name, String description) {
        super(name, description, "livingworld_companion");
    }

    @Override
    public void grant(ServerPlayer player) {
        int recruited = LivingBondManager.wishCompanion(player);
        if (recruited <= 0) {
            player.displayClientMessage(
                    com.dmzlivingworld.client.LWLang.text("wish.companion.none")
                            .copy().withStyle(net.minecraft.ChatFormatting.RED), false);
            return;
        }
        player.displayClientMessage(com.dmzlivingworld.client.LWLang.text(
                "wish.companion.granted").copy()
                .withStyle(net.minecraft.ChatFormatting.GOLD), false);
    }
}
