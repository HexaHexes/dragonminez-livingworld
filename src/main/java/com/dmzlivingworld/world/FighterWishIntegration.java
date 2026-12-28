package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.client.LWLang;
import com.dragonminez.common.dragonball.DragonBallDefinitions;
import com.dragonminez.common.init.entities.dragon.DragonWishEntity;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.SyncWishesS2C;
import com.dragonminez.common.wish.DragonWishRegistry;
import com.dragonminez.common.wish.Wish;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Adds live afterlife records to DMZ's own synced wish registry. */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FighterWishIntegration {
    private static volatile boolean refreshPending;
    private FighterWishIntegration() {}

    @SubscribeEvent
    public static void serverStarted(ServerStartedEvent event) {
        requestRefresh();
    }

    // Run after DMZ rebuilds its datapack registry; at HIGHEST this copied the registry while it
    // was temporarily empty and replaced every vanilla wish. Defer the merge to the next server
    // tick: mutating inside OnDatapackSyncEvent (where DMZ also sends) makes /dmzreload order-dependent.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void datapackSync(OnDatapackSyncEvent event) {
        requestRefresh();
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && refreshPending
                && !DragonWishRegistry.getServerWishes().isEmpty()) refresh(event.getServer());
    }

    public static void refresh(MinecraftServer server) {
        if (server == null) return;
        if (DragonWishRegistry.getServerWishes().isEmpty()) { refreshPending = true; return; }
        Map<String, List<Wish>> updated = new LinkedHashMap<>();
        DragonWishRegistry.getServerWishes().forEach((dragon, wishes) -> {
            List<Wish> clean = new ArrayList<>();
            // DMZ's native revive retires (issue #2) and every LW wish retires
            // with it, so the re-append below stays idempotent across refreshes.
            // Sparking's reviveListed mixin accepts the CHOICE entry (persistence).
            for (Wish wish : wishes) if (!(wish instanceof FighterRevivalWish) && !(wish instanceof ClearWantedWish) && !(wish instanceof LWCompanionWish) && !(wish instanceof LWCompanionLeaveWish) && !(wish instanceof com.dragonminez.common.wish.wishes.ReviveWish)) clean.add(wish);
            if (supportsLivingWorldWishes(dragon)) {
                append(clean, server, isPorunga(dragon));
                injectPotential(clean);
            }
            updated.put(dragon, List.copyOf(clean));
        });
        DragonWishRegistry.setServerWishes(updated);
        refreshPending = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers())
            NetworkHandler.sendToPlayer(new SyncWishesS2C(updated), player);
    }

    /** Marks the registry for a safe server-thread merge after DMZ has finished reloading it. */
    public static void requestRefresh() {
        refreshPending = true;
    }

    /**
     * The dragon the player's wishes are listed under (the registry key).
     * The player's wish list lives under the dragon they summoned, so the
     * screen is that dragon's screen; return null when no dragon is active.
     */
    public static String activeDragonId(ServerPlayer player) {
        DragonWishEntity dragon = activeDragon(player);
        if (dragon == null) return null;
        String definitionId = dragon.getDragonDefinitionId();
        if (definitionId == null || definitionId.isBlank()) return null;
        return DragonBallDefinitions.getDragon(definitionId) != null ? definitionId : null;
    }

    /**
     * The player's own standing dragon - the one the wish screen opens on.
     * Mirrors the grant path's ownership and 50-block checks; null when no
     * dragon is active.
     */
    public static DragonWishEntity activeDragon(ServerPlayer player) {
        if (player == null) return null;
        ServerLevel level = player.serverLevel();
        for (DragonWishEntity dragon : level.getEntitiesOfClass(DragonWishEntity.class,
                player.getBoundingBox().inflate(50.0D))) {
            if (dragon.isRemoved() || dragon.isFading() || dragon.hasGrantedWish()) continue;
            if (!dragon.getOwnerName().equals(player.getName().getString())) continue;
            return dragon;
        }
        return null;
    }

    private static boolean supportsLivingWorldWishes(String dragonId) {
        if (dragonId == null || dragonId.isBlank()) return false;
        // The owner's dragon whitelist (issue #17, open call 5): every summoned
        // dragon carries the full Living World wish set.
        return List.of("shenron", "shenlong", "porunga", "porunga_daima")
                .contains(path(dragonId));
    }

    private static boolean isPorunga(String dragonId) {
        if (dragonId == null) return false;
        return "porunga".equals(path(dragonId));
    }

    private static String path(String dragonId) {
        String path = dragonId.toLowerCase(Locale.ROOT);
        int namespaceSeparator = path.lastIndexOf(':');
        if (namespaceSeparator >= 0) path = path.substring(namespaceSeparator + 1);
        return path;
    }

    /**
     * The potential token wish (issue #17 W5): Shenron's list carries the
     * token-granting wish idempotently, keyed by the lang-name key so a
     * re-ensured registry never doubles it. The token itself carries the
     * Orange Piccolo unlock until its bearer's mastery is ready.
     */
    private static void injectPotential(List<Wish> wishes) {
        boolean present = wishes.stream().anyMatch(wish -> wish != null
                && POTENTIAL_NAME.equals(wish.getName()));
        if (present) return;
        wishes.add(new com.dragonminez.common.wish.wishes.ItemWish(POTENTIAL_NAME,
                POTENTIAL_DESC, "livingworld:potential_token", 1));
    }

    static final String POTENTIAL_NAME = "livingworld.wish.potential.name";
    static final String POTENTIAL_DESC = "livingworld.wish.potential.desc";

    private static void append(List<Wish> wishes, MinecraftServer server, boolean porunga) {
        wishes.add(new ClearWantedWish());
        // One choice wish, always listed (issue #2): resident persistence
        // keys to a revive wish being listed; the grant mints the kept
        // credit and opens the merged offer list.
        wishes.add(new FighterRevivalWish(LWLang.speechKey("wish.revive_choice", "Revive a Fallen NPC"),
                "Choose a fallen fighter or resident and spend a kept wish on them.",
                null, "CHOICE", porunga ? "porunga" : "shenron"));
        // The companion wishes (issue #17 W6, the owner's LW-surface decision):
        // the nearest willing fighter joins, or every traveller is released.
        wishes.add(new LWCompanionWish(LWLang.speechKey("wish.companion.name",
                "A Companion for the Road"),
                "The nearest willing fighter joins your travels, whatever your history."));
        wishes.add(new LWCompanionLeaveWish(LWLang.speechKey("wish.companion_leave.name",
                "A Gentle Parting"),
                "Every travelling companion is released with kind words."));
        List<FighterAfterlifeManager.DeadFighter> dead = FighterAfterlifeManager.deadFighters(server.overworld());
        // Porunga can grant several wishes, but Living World only exposes its
        // individual fighter revivals there. Collective revivals are Shenron-only.
        if (porunga) return;
        if (dead.stream().anyMatch(f -> f.alignment() == com.dmzlivingworld.entity.FighterAlignment.GOOD))
            wishes.add(new FighterRevivalWish(LWLang.speechKey("wish.revive_all_good", "Revive All Good Fighters"),
                    "Revive every fallen friendly Living World fighter.", null, "ALL_GOOD"));
        if (dead.stream().anyMatch(FighterAfterlifeManager.DeadFighter::wanted))
            wishes.add(new FighterRevivalWish(LWLang.speechKey("wish.revive_all_wanted", "Revive All Wanted NPCs"),
                    "Revive every fallen Wanted Living World fighter.", null, "ALL_WANTED"));
        if (dead.stream().anyMatch(f -> f.alignment() != com.dmzlivingworld.entity.FighterAlignment.GOOD && !f.wanted()))
            wishes.add(new FighterRevivalWish(LWLang.speechKey("wish.revive_all_neutral", "Revive All Neutral NPCs"),
                    "Revive every fallen fighter who belongs to neither Otherworld nor Hell.", null, "ALL_NEUTRAL"));
        if (!dead.isEmpty()) wishes.add(new FighterRevivalWish(LWLang.speechKey("wish.revive_all", "Revive All NPCs"),
                "Revive every fallen Living World fighter.", null, "ALL"));
    }
}
