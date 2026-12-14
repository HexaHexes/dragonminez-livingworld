package com.dmzlivingworld.compat;

import com.dmzlivingworld.config.LivingWorldConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Shared gate and refusal line for the arena stand-down mixins (issue #14 A5). */
public final class SparkingStandDown {

    private SparkingStandDown() {
    }

    /** True while Sparking's arena should stay stood down (the config's default). */
    public static boolean off() {
        return !LivingWorldConfig.sparkingTournamentsEnabled();
    }

    /** Explains a refused arena action instead of letting it vanish silently. */
    public static void refuse(ServerPlayer player) {
        if (player == null) return;
        player.displayClientMessage(Component.literal(
                "[Living World] Living World's tournament is the pack standard here;"
                        + " Sparking's arena is turned off.")
                .withStyle(ChatFormatting.RED), false);
    }
}
