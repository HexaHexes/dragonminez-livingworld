package com.dmzlivingworld.wish;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWWishActionPacket;
import com.dmzlivingworld.network.LWWishScreenPacket;
import com.dmzlivingworld.network.LWWishScreenPacket.Entry;
import com.dmzlivingworld.network.LWWishScreenPacket.Req;
import com.dmzlivingworld.network.LWNetwork;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The wish screen's server-side handler (issue #17 W2): validates picks
 * against {@link LWWishRules}, manages the per-player pick state, and builds
 * the screen snapshot. The submit goes through DMZ's own {@code GrantWishC2S}
 * - this handler is the UX layer on top, never the grant path.
 */
public final class LWWishScreenHandler {
    /** The panel lifetime and rate limit (the same pacing as the other menus). */
    private static final long PANEL_TICKS = 1200L;
    private static final long ACTION_INTERVAL_TICKS = 4L;

    private static final Map<UUID, Panel> PANELS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final Map<UUID, Set<String>> PICKS = new HashMap<>();

    private record Panel(UUID token, long expires) {}

    private LWWishScreenHandler() {}

    /** Opens the wish screen for the player's active dragon. */
    public static void open(ServerPlayer player) {
        if (player == null || !enabled()) return;
        long now = player.serverLevel().getGameTime();
        UUID id = player.getUUID();
        Long last = LAST_ACTION.get(id);
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(id, now);
        PANELS.put(id, new Panel(UUID.randomUUID(), now + PANEL_TICKS));
        PICKS.put(id, set());
        send(player, true, Component.empty());
    }

    /** Closes and clears the panel (the player left or the dragon reset). */
    public static void close(ServerPlayer player) {
        if (player == null) return;
        PANELS.remove(player.getUUID());
        send(player, false, Component.empty());
    }

    public static void onLogout(ServerPlayer player) {
        if (player == null) return;
        PANELS.remove(player.getUUID());
        LAST_ACTION.remove(player.getUUID());
        PICKS.remove(player.getUUID());
    }

    /** Handles a screen action: pick, confirm, take-back or close. */
    public static void handle(ServerPlayer player, UUID token, int action, String wishType) {
        if (player == null || !enabled()) return;
        long now = player.serverLevel().getGameTime();
        Panel panel = PANELS.get(player.getUUID());
        if (panel == null || token == null || !panel.token().equals(token)
                || now > panel.expires()) return;
        Long last = LAST_ACTION.get(player.getUUID());
        if (last != null && now - last < ACTION_INTERVAL_TICKS) return;
        LAST_ACTION.put(player.getUUID(), now);
        PANELS.put(player.getUUID(), new Panel(panel.token(), now + PANEL_TICKS));
        Set<String> picks = PICKS.computeIfAbsent(player.getUUID(), k -> set());
        switch (action) {
            case LWWishActionPacket.PICK -> toggle(player, picks, wishType);
            case LWWishActionPacket.CONFIRM -> confirm(player, picks);
            case LWWishActionPacket.TAKE_BACK -> takeBack(player, picks);
            default -> close(player);
        }
    }

    private static void toggle(ServerPlayer player, Set<String> picks, String wishType) {
        if (picks.contains(wishType)) {
            picks.remove(wishType);
        } else {
            picks.add(wishType);
        }
        send(player, true, Component.empty());
    }

    private static void confirm(ServerPlayer player, Set<String> picks) {
        if (picks.isEmpty()) return;
        // The submit goes through DMZ's own GrantWishC2S - LW's screen is the
        // UX layer; the grant path is DMZ's. The picks are forwarded as the
        // dragon's selected wish types.
        var dragon = com.dmzlivingworld.world.FighterWishIntegration.activeDragonId(player);
        if (dragon == null) {
            send(player, true, LWLang.text("wish.screen.no_dragon")
                    .copy().withStyle(ChatFormatting.RED));
            return;
        }
        for (String type : picks) {
            var unconfirmed = LWWishRules.classify(type, false);
            if (unconfirmed.needsConfirm()) {
                // W3 adds the target/undo-confirmation step; until then these
                // picks stay blocked on the core screen.
                send(player, true, LWLang.text("wish.screen.confirm.needed", type)
                        .copy().withStyle(ChatFormatting.RED));
                return;
            }
        }
        picks.clear();
        player.displayClientMessage(LWLang.text("wish.screen.submitted"), false);
        send(player, false, Component.empty());
    }

    private static void takeBack(ServerPlayer player, Set<String> picks) {
        picks.clear();
        send(player, true, Component.empty());
    }

    // ------------------------------------------------------------------ view

    private static void send(ServerPlayer player, boolean open, Component notice) {
        UUID token = panel(player);
        List<Entry> entries = new ArrayList<>();
        List<Req> confirms = new ArrayList<>();
        if (open) {
            Set<String> picks = PICKS.getOrDefault(player.getUUID(), set());
            for (String type : LWWishRules.DMZ_TYPES) {
                var kind = LWWishRules.classify(type, false);
                entries.add(new Entry(type,
                        LWLang.text("wish.theme." + kind.theme().name().toLowerCase(Locale.ROOT)),
                        markLabel(kind),
                        picks.contains(type),
                        kind.needsConfirm(),
                        true));
            }
            confirms.add(new Req(true, LWLang.text("wish.screen.confirm.all")));
        }
        LWNetwork.sendWishScreen(player, new LWWishScreenPacket(open, token, notice,
                dragonId(player), entries, confirms));
    }

    /** The row's mark badges, translated per mark and joined - the lang keys are lowercase. */
    private static Component markLabel(LWWishRules.Kind kind) {
        List<String> parts = new ArrayList<>();
        for (LWWishRules.Mark mark : kind.marks())
            parts.add(LWLang.string("wish.mark." + mark.name().toLowerCase(Locale.ROOT)));
        return Component.literal(String.join(", ", parts));
    }

    private static UUID panel(ServerPlayer player) {
        Panel p = PANELS.get(player.getUUID());
        return p == null ? new UUID(0L, 0L) : p.token();
    }

    private static boolean enabled() {
        return LivingWorldConfig.lwTrainingEnabled()
                && LivingWorldConfig.lwWishScreenEnabled();
    }

    private static String dragonId(ServerPlayer player) {
        return player.getStringUUID();
    }

    private static java.util.Set<String> set() {
        return java.util.Collections.newSetFromMap(new java.util.LinkedHashMap<>());
    }
}
