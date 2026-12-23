package com.dmzlivingworld.wish;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWWishScreenPacket;
import com.dmzlivingworld.network.LWWishScreenPacket.Entry;
import com.dmzlivingworld.network.LWWishTargetsPacket;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.world.FighterWishIntegration;
import com.dragonminez.common.init.entities.dragon.DragonWishEntity;
import com.dragonminez.common.wish.DragonWishRegistry;
import com.dragonminez.common.wish.Wish;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The wish screen's server side (issue #17 W3): validates the open request and
 * pushes the snapshot. Stateless by parity - the pick model lives on the client
 * (Sparking's {@code WishPicks}), and the grant goes through DMZ's own
 * {@code GrantWishC2S}, which re-validates owner, range and dragon state.
 */
public final class LWWishScreenHandler {

    private LWWishScreenHandler() {}

    /** Opens the wish screen on the player's own standing dragon (the command path). */
    public static void open(ServerPlayer player) {
        if (player == null || !enabled()) return;
        var dragon = FighterWishIntegration.activeDragon(player);
        if (!validated(player, dragon)) {
            refuse(player);
            return;
        }
        sendSnapshot(player, dragon);
    }

    /** Opens the wish screen on a named dragon (the screen replacement hook). */
    public static void openDragon(ServerPlayer player, int dragonEntityId) {
        if (player == null || !enabled() || dragonEntityId <= 0) return;
        var dragon = player.serverLevel().getEntity(dragonEntityId);
        if (!(dragon instanceof DragonWishEntity wishDragon) || !validated(player, wishDragon)) {
            refuse(player);
            return;
        }
        sendSnapshot(player, wishDragon);
    }

    /** The revivable-player roster for a {@code revive} wish's target picker. */
    public static void reviveTargets(ServerPlayer player) {
        if (player == null || !enabled()) return;
        List<LWWishTargetsPacket.Entry> entries = new ArrayList<>();
        for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
            if (!com.dragonminez.common.network.C2S.GrantWishC2S.isRevivable(other)) continue;
            entries.add(new LWWishTargetsPacket.Entry(other.getUUID(),
                    other.getGameProfile().getName()));
        }
        entries.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        LWNetwork.sendWishTargets(player, new LWWishTargetsPacket(entries));
    }

    // ------------------------------------------------------------------ view

    private static void sendSnapshot(ServerPlayer player, DragonWishEntity dragon) {
        var definition = dragon.getDragonDefinition();
        if (definition == null) {
            refuse(player);
            return;
        }
        String screenId = definition.getWishScreenId();
        List<Wish> wishes = DragonWishRegistry.getServerWishes().get(screenId);
        if (wishes == null || wishes.isEmpty()) {
            refuse(player);
            return;
        }
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < wishes.size(); i++) {
            Wish wish = wishes.get(i);
            var kind = LWWishRules.classify(wish.getType(), false);
            entries.add(new Entry(i, wish.getType(), Component.translatable(wish.getName()),
                    LWLang.text("wish.theme." + kind.theme().name().toLowerCase(Locale.ROOT)),
                    markLabel(kind), wish.isRepeatable(), wish.getMaxTargets(),
                    kind.needsConfirm()));
        }
        double multiplier = com.dragonminez.common.config.ConfigManager.getServerConfig()
                .getGameplay().getStoryResetTPMultiplier();
        LWNetwork.sendWishScreen(player, new LWWishScreenPacket(true, dragon.getId(),
                screenId, Math.max(1, definition.getWishCount()),
                LWWishRules.storyFactor(multiplier, 0, 1), entries));
    }

    private static boolean validated(ServerPlayer player, DragonWishEntity dragon) {
        return dragon != null && !dragon.isRemoved() && !dragon.isFading()
                && !dragon.hasGrantedWish()
                && dragon.getOwnerName().equals(player.getName().getString())
                && player.getBoundingBox().inflate(50.0D)
                        .intersects(dragon.getBoundingBox());
    }

    private static void refuse(ServerPlayer player) {
        LWNetwork.sendWishScreen(player, new LWWishScreenPacket(false, 0, "", 1,
                Double.NaN, List.of()));
        player.displayClientMessage(LWLang.text("wish.screen.no_dragon")
                .copy().withStyle(ChatFormatting.RED), false);
    }

    /** The row's mark badges, translated per mark and joined - the lang keys are lowercase. */
    private static Component markLabel(LWWishRules.Kind kind) {
        List<String> parts = new ArrayList<>();
        for (LWWishRules.Mark mark : kind.marks())
            parts.add(LWLang.string("wish.mark." + mark.name().toLowerCase(Locale.ROOT)));
        return Component.literal(String.join(", ", parts));
    }

    private static boolean enabled() {
        return LivingWorldConfig.lwTrainingEnabled()
                && LivingWorldConfig.lwWishScreenEnabled();
    }
}
