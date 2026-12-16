package com.dmzlivingworld.client.screen;

import com.dmzlivingworld.LivingWorldMod;
import com.dmzlivingworld.config.LivingWorldClientConfig;
import com.dmzlivingworld.network.LWLessonBoardPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Lesson HUD board (issue #16 T4): a top-centre title/line panel mirroring Sparking's StatusBoard
 * hold semantics. The server pushes snapshots with a hold budget; stale boards time out locally
 * so a dropped packet can never strand a permanent overlay.
 */
@Mod.EventBusSubscriber(modid = LivingWorldMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LWLessonBoardOverlay {
    private static LWLessonBoardPacket current;
    private static long expiresAtMs;

    private LWLessonBoardOverlay() {}

    public static void update(LWLessonBoardPacket packet) {
        if (packet == null || !packet.active()) {
            current = null;
            return;
        }
        current = packet;
        expiresAtMs = System.currentTimeMillis() + packet.holdTicks() * 50L;
    }

    public static void clear() {
        current = null;
    }

    @SubscribeEvent
    public static void onRender(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LWLessonBoardPacket data = current;
        if (mc.player == null || mc.options.hideGui || data == null) return;
        if (System.currentTimeMillis() > expiresAtMs) {
            current = null;
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        int screenW = mc.getWindow().getGuiScaledWidth();
        float scale = LivingWorldClientConfig.hudScale();
        String title = data.title();
        String line = data.line();
        int titleW = mc.font.width(title);
        int lineW = mc.font.width(line);
        int w = Math.max(titleW, lineW) + 20;
        int h = 34;
        int x = (screenW - w) / 2;
        int y = 24;

        g.pose().pushPose();
        // Scale around the top-centre anchor so the panel stays centred at any HUD scale.
        g.pose().translate(screenW / 2.0F, 0.0F, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.pose().translate(-screenW / 2.0F, 0.0F, 0.0F);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, LivingWorldGuiStyle.GOLD_DARK);
        g.fill(x, y, x + w, y + h, LivingWorldGuiStyle.PANEL);
        g.fill(x, y, x + 4, y + h, LivingWorldGuiStyle.GOLD);
        g.drawString(mc.font, title, x + (w - titleW) / 2, y + 5, LivingWorldGuiStyle.GOLD, false);
        g.drawString(mc.font, line, x + (w - lineW) / 2, y + 19, LivingWorldGuiStyle.TEXT, false);
        g.pose().popPose();
    }
}
