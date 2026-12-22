package com.dmzlivingworld.client.screen;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.network.LWWishActionPacket;
import com.dmzlivingworld.network.LWWishScreenPacket;
import com.dmzlivingworld.network.LWWishScreenPacket.Entry;
import com.dmzlivingworld.network.LWWishScreenPacket.Req;
import com.dmzlivingworld.network.LWNetwork;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The wish screen (issue #17 W2): the wish types grouped by theme, the
 * player's current picks, the confirm button and the take-back. Every value
 * arrives resolved from the server; this screen renders and forwards actions.
 */
@OnlyIn(Dist.CLIENT)
public final class LWWishScreen extends Screen implements LivingWorldScreenMarker {
    private static final int ROW_HEIGHT = 16;
    private static final int BUTTON_WIDTH = 100;
    private static final int BUTTON_HEIGHT = 20;

    private LWWishScreenPacket state;
    private int selected;
    private int scroll;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    private LWWishScreen(LWWishScreenPacket state) {
        super(LWLang.text("wish.screen.title"));
        this.state = state;
    }

    /** Packet entry: updates an open screen, opens a new one or closes. */
    public static void receive(LWWishScreenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.open()) {
            if (mc.screen instanceof LWWishScreen screen) {
                screen.update(msg);
            } else {
                mc.setScreen(new LWWishScreen(msg));
            }
            return;
        }
        if (mc.screen instanceof LWWishScreen) mc.setScreen(null);
        if (!msg.notice().getString().isEmpty()) {
            mc.gui.setOverlayMessage(msg.notice(), false);
        }
    }

    private void update(LWWishScreenPacket next) {
        String type = state.entries().isEmpty() ? ""
                : state.entries().get(Math.min(selected, state.entries().size() - 1)).type();
        state = next;
        selected = 0;
        for (int i = 0; i < state.entries().size(); i++) {
            if (state.entries().get(i).type().equals(type)) {
                selected = i;
                break;
            }
        }
        clampScroll();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(520, Math.max(340, width - 24));
        panelHeight = Math.min(360, Math.max(260, height - 24));
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        clampScroll();
    }

    private int listTop() {
        return top + 44;
    }

    private int listBottom() {
        return top + panelHeight - 40;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW_HEIGHT);
    }

    private void clampScroll() {
        int max = Math.max(0, state.entries().size() - visibleRows());
        scroll = Math.max(0, Math.min(scroll, max));
        selected = Math.max(0, Math.min(selected, Math.max(0, state.entries().size() - 1)));
    }

    private Entry selectedEntry() {
        if (state.entries().isEmpty()) return null;
        return state.entries().get(Math.min(selected, state.entries().size() - 1));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        LivingWorldGuiStyle.drawPanel(g, left, top, panelWidth, panelHeight);
        LivingWorldGuiStyle.drawSectionHeader(g, font,
                LWLang.string("wish.screen.title"), left + 14, top + 13, panelWidth - 28);
        int x = left + 18;
        int y = top + 30;
        int inner = panelWidth - 36;
        if (!state.notice().getString().isEmpty()) {
            LivingWorldGuiStyle.drawFitted(g, font, state.notice().getString(),
                    x, y, inner, LivingWorldGuiStyle.RED);
            y += 14;
        }
        drawEntries(g, x, y, inner);
        drawConfirmReqs(g, x + inner * 55 / 100 + 8, listTop(), inner * 45 / 100 - 8);
        drawButtons(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawEntries(GuiGraphics g, int x, int y, int width) {
        List<Entry> entries = state.entries();
        int end = Math.min(entries.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            Entry entry = entries.get(i);
            if (i == selected) {
                g.fill(x, y, x + width, y + ROW_HEIGHT - 1, LivingWorldGuiStyle.HOVER_ROW);
            }
            int colour = entry.picked() ? LivingWorldGuiStyle.GREEN
                    : entry.available() ? LivingWorldGuiStyle.TEXT : LivingWorldGuiStyle.NEUTRAL;
            LivingWorldGuiStyle.drawFitted(g, font, entry.themeLabel().getString(),
                    x + 4, y + 2, width - 52, colour);
            LivingWorldGuiStyle.drawFitted(g, font, entry.markLabel().getString(),
                    x + width - 46, y + 2, 44, LivingWorldGuiStyle.MUTED);
            y += ROW_HEIGHT;
        }
        if (entries.size() > visibleRows()) {
            LivingWorldGuiStyle.drawScrollBar(g, x + width - 3, listTop(), listBottom(),
                    scroll, entries.size() - visibleRows());
        }
    }

    private void drawConfirmReqs(GuiGraphics g, int x, int y, int width) {
        if (state.confirms().isEmpty()) return;
        LivingWorldGuiStyle.drawSectionHeader(g, font,
                LWLang.string("wish.screen.confirm.header"), x, y - 2, width);
        int line = y + 12;
        for (Req req : state.confirms()) {
            int colour = req.met() ? LivingWorldGuiStyle.GREEN : LivingWorldGuiStyle.RED;
            LivingWorldGuiStyle.drawFitted(g, font,
                    (req.met() ? "+ " : "! ") + req.text().getString(), x + 2, line, width - 4, colour);
            line += font.lineHeight + 1;
        }
    }

    private void drawButtons(GuiGraphics g, int mouseX, int mouseY) {
        int y = top + panelHeight - BUTTON_HEIGHT - 10;
        Entry entry = selectedEntry();
        LivingWorldGuiStyle.drawButton(g, font, left + 16, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                LWLang.string("wish.screen.pick"), mouseX, mouseY, entry != null, false, true);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8), y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.confirm"),
                mouseX, mouseY, !state.entries().isEmpty(), false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8) * 2, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.takeback"),
                mouseX, mouseY, true, false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + panelWidth - BUTTON_WIDTH - 16, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.close"),
                mouseX, mouseY, true, false, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = left + 18;
            int width = panelWidth - 36;
            int y = listTop();
            int end = Math.min(state.entries().size(), scroll + visibleRows());
            for (int i = scroll; i < end; i++) {
                if (LivingWorldGuiStyle.isInside(mouseX, mouseY, x, y, width, ROW_HEIGHT - 1)) {
                    selected = i;
                    return true;
                }
                y += ROW_HEIGHT;
            }
            int by = top + panelHeight - BUTTON_HEIGHT - 10;
            Entry entry = selectedEntry();
            if (hit(mouseX, mouseY, 16, by, entry != null)) {
                LWNetwork.requestWishAction(state.token(), LWWishActionPacket.PICK, entry.type());
                return true;
            }
            if (hit(mouseX, mouseY, 16 + BUTTON_WIDTH + 8, by, !state.entries().isEmpty())) {
                LWNetwork.requestWishAction(state.token(), LWWishActionPacket.CONFIRM, "");
                return true;
            }
            if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8) * 2, by, true)) {
                LWNetwork.requestWishAction(state.token(), LWWishActionPacket.TAKE_BACK, "");
                return true;
            }
            if (hit(mouseX, mouseY, panelWidth - BUTTON_WIDTH - 16, by, true)) {
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean hit(double mouseX, double mouseY, int offsetX, int by, boolean enabled) {
        return enabled && LivingWorldGuiStyle.isInside(mouseX, mouseY, left + offsetX, by,
                BUTTON_WIDTH, BUTTON_HEIGHT);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scroll += delta < 0 ? 1 : -1;
        clampScroll();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
