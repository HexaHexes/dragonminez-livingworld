package com.dmzlivingworld.world;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.entity.AmbientFighterEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Senzu sharing (issue #7 P4a): right-clicking your travelling companion
 * with a senzu bean heals them - the senzu-for-companions rule on LW's own
 * interaction surface. Server-side only and event-driven: the tick census
 * stays untouched. A companion at full strength costs no bean.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenzuSharing {

    private SenzuSharing() {
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!LivingWorldConfig.senzuSharesWithCompanions()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.level().isClientSide) return;
        if (!(event.getTarget() instanceof AmbientFighterEntity companion)) return;
        if (!LivingBondManager.isCompanion(player, companion)) return;
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || !isSenzu(stack)) return;
        if (companion.getHealth() >= companion.getMaxHealth()) {
            player.displayClientMessage(
                    Component.literal("Your companion is already at full strength."), true);
            return;
        }
        companion.setHealth(companion.getMaxHealth());
        if (!player.isCreative()) stack.shrink(1);
        player.displayClientMessage(
                Component.literal("Your companion devours the senzu bean and recovers."), true);
    }

    /** The three healing beans - not the bag of them. */
    private static boolean isSenzu(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"dragonminez".equals(id.getNamespace())) return false;
        String path = id.getPath();
        return "senzu_bean".equals(path) || "senzu_bean_blue".equals(path)
                || "senzu_bean_red".equals(path);
    }
}
