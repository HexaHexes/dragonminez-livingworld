package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Tournament purses owed to absent winners (issue #14 A4) - LW's shape of
 * Sparking's TournamentDebts: a small SavedData that survives both restarts
 * and the next tournament's reset, settled on the winner's next login. The
 * entry stores the purse scale, not a point total, so the payout is computed
 * from the recipient's own stat costs when they actually return.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LWTournamentDebts extends SavedData {
    private static final String DATA_NAME = "dmzlivingworld_tournament_debts";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<UUID, Double> owed = new HashMap<>();

    private LWTournamentDebts() {
    }

    public static LWTournamentDebts of(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                LWTournamentDebts::load, LWTournamentDebts::new, DATA_NAME);
    }

    private static LWTournamentDebts load(CompoundTag tag) {
        LWTournamentDebts debts = new LWTournamentDebts();
        for (String key : tag.getAllKeys()) {
            try {
                debts.owed.put(UUID.fromString(key), tag.getDouble(key));
            } catch (IllegalArgumentException malformed) {
                // A corrupted key costs one purse, not the whole ledger.
            }
        }
        return debts;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (Map.Entry<UUID, Double> entry : owed.entrySet()) {
            tag.putDouble(entry.getKey().toString(), entry.getValue());
        }
        return tag;
    }

    /** Records (or tops up) what a winner is owed; unbounded only by absent players. */
    public static void owe(MinecraftServer server, UUID winner, double scale) {
        if (server == null || winner == null || scale <= 0.0D) return;
        LWTournamentDebts debts = of(server.overworld());
        debts.owed.merge(winner, scale, Double::sum);
        debts.setDirty();
        LOGGER.info("[Tournament] {} was away at the win; purse scale {} owed.", winner, scale);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;
        LWTournamentDebts debts = of(server.overworld());
        Double scale = debts.owed.remove(player.getUUID());
        if (scale == null) return;
        debts.setDirty();
        int purse = LWTournamentManager.grantPurse(player, scale);
        if (purse > 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "[Living World] Your tournament purse waited for you: "
                            + purse + " training points.")
                    .withStyle(ChatFormatting.GOLD), false);
        } else {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "[Living World] Your tournament purse is no longer payable at your stats.")
                    .withStyle(ChatFormatting.GRAY), false);
        }
    }
}
