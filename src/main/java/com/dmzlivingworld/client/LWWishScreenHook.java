package com.dmzlivingworld.client;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldConfig;
import com.dmzlivingworld.network.LWNetwork;
import com.dragonminez.client.gui.WishesScreen;
import com.dragonminez.common.init.entities.dragon.DragonWishEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces the wish screen that opens on dragon interaction (issue #17 W3,
 * finding 1 of the audit): when Living World's screen is enabled, DMZ's own
 * {@code WishesScreen} - and Sparking's, which extends it - is cancelled and
 * Living World's opens on the same dragon. Plain Forge event at HIGH priority
 * so it runs after Sparking's hook and replaces either screen; no mixin.
 * Fails safe: when no valid own dragon is under the crosshair, the original
 * screen opens untouched.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, value = Dist.CLIENT)
public final class LWWishScreenHook {
    private static final double REACH_SQR = 50.0D * 50.0D;

    private LWWishScreenHook() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof WishesScreen)) return;
        if (!LivingWorldConfig.lwWishScreenEnabled()
                || !LivingWorldConfig.lwTrainingEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (!(mc.hitResult instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof DragonWishEntity dragon)) return;
        if (dragon.isRemoved() || dragon.isFading() || dragon.hasGrantedWish()) return;
        if (!dragon.getOwnerName().equals(player.getName().getString())) return;
        if (player.distanceToSqr(dragon) > REACH_SQR) return;
        event.setCanceled(true);
        LWNetwork.requestWishScreen(dragon.getId());
    }
}
