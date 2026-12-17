package com.dmzlivingworld.client.screen;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.network.LWDestroyerActionPacket;
import com.dmzlivingworld.network.LWDestroyerMenuPacket;
import com.dmzlivingworld.network.LWDestroyerMenuPacket.Req;
import com.dmzlivingworld.network.LWDestroyerMenuPacket.Row;
import com.dmzlivingworld.network.LWNetwork;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Beerus destroyer career menu (issue #16 T6): the stage ladder with status rows,
 * requirement detail and start/pause controls. Every value arrives resolved from the
 * server; this screen only renders it and forwards actions with the panel token.
 */
@OnlyIn(Dist.CLIENT)
public final class LWDestroyerMenuScreen extends Screen implements LivingWorldScreenMarker {
    private static final int ROW_HEIGHT = 14;
    private static final int BUTTON_WIDTH = 110;
    private static final int BUTTON_HEIGHT = 22;

    private LWDestroyerMenuPacket state;
    private int selected;
    private int scroll;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    private LWDestroyerMenuScreen(LWDestroyerMenuPacket state) {
        super(LWLang.text("destroyer.menu.title"));
        this.state = state;
    }

    /** Packet entry: updates an open menu, opens a new one or closes on an inactive snapshot. */
    public static void receive(LWDestroyerMenuPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.open()) {
            if (mc.screen instanceof LWDestroyerMenuScreen screen) {
                screen.update(msg);
            } else {
                mc.setScreen(new LWDestroyerMenuScreen(msg));
            }
            return;
        }
        if (mc.screen instanceof LWDestroyerMenuScreen) mc.setScreen(null);
        if (!msg.notice().getString().isEmpty()) {
            mc.gui.setOverlayMessage(msg.notice(), false);
        }
    }

    private void update(LWDestroyerMenuPacket next) {
        int step = state.rows().isEmpty() ? -1 : state.rows().get(Math.min(selected,
                state.rows().size() - 1)).module();
        state = next;
        selected = 0;
        for (int i = 0; i < state.rows().size(); i++) {
            if (state.rows().get(i).module() == step) {
                selected = i;
                break;
            }
        }
        clampScroll();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(580, Math.max(360, width - 24));
        panelHeight = Math.min(380, Math.max(280, height - 24));
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        clampScroll();
    }

    private int listTop() {
        return top + 58;
    }

    private int listBottom() {
        return top + panelHeight - 46;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW_HEIGHT);
    }

    private void clampScroll() {
        int max = Math.max(0, state.rows().size() - visibleRows());
        scroll = Math.max(0, Math.min(scroll, max));
        selected = Math.max(0, Math.min(selected, Math.max(0, state.rows().size() - 1)));
    }

    private Row selectedRow() {
        if (state.rows().isEmpty()) return null;
        return state.rows().get(Math.min(selected, state.rows().size() - 1));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        LivingWorldGuiStyle.drawPanel(g, left, top, panelWidth, panelHeight);
        LivingWorldGuiStyle.drawSectionHeader(g, font,
                LWLang.string("destroyer.menu.title"), left + 14, top + 13, panelWidth - 28);

        int x = left + 18;
        int y = top + 32;
        int inner = panelWidth - 36;
        if (!state.notice().getString().isEmpty()) {
            LivingWorldGuiStyle.drawFitted(g, font, state.notice().getString(),
                    x, y, inner, LivingWorldGuiStyle.RED);
            y += 14;
        }
        drawGates(g, x, y, inner);

        int listX = x;
        int listWidth = Math.max(150, inner * 55 / 100);
        drawRows(g, listX, listWidth);
        drawDetail(g, listX + listWidth + 8, inner - listWidth - 8);

        drawButtons(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawGates(GuiGraphics g, int x, int y, int width) {
        LivingWorldGuiStyle.drawFitted(g, font, LWLang.string("destroyer.menu.requirements"),
                x, y, width, LivingWorldGuiStyle.GOLD);
        int line = y + 13;
        for (Req req : state.gates()) {
            int color = req.met() ? LivingWorldGuiStyle.GREEN : LivingWorldGuiStyle.RED;
            LivingWorldGuiStyle.drawFitted(g, font, (req.met() ? "+ " : "! ") + req.text().getString(),
                    x + 4, line, width - 8, color);
            line += font.lineHeight + 1;
        }
    }

    private void drawRows(GuiGraphics g, int x, int width) {
        int y = listTop();
        LivingWorldGuiStyle.drawSectionHeader(g, font, LWLang.string("destroyer.menu.lessons"),
                x, y - 15, width);
        List<Row> rows = state.rows();
        int end = Math.min(rows.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            Row row = rows.get(i);
            if (i == selected) {
                g.fill(x, y, x + width, y + ROW_HEIGHT - 1, LivingWorldGuiStyle.HOVER_ROW);
            }
            g.fill(x + 2, y + 3, x + 8, y + ROW_HEIGHT - 4, statusColor(row.status()));
            LivingWorldGuiStyle.drawFitted(g, font, row.name().getString(),
                    x + 12, y + 2, width - 58, LivingWorldGuiStyle.TEXT);
            LivingWorldGuiStyle.drawFitted(g, font, bestText(row),
                    x + width - 44, y + 2, 42, LivingWorldGuiStyle.MUTED);
            y += ROW_HEIGHT;
        }
        if (rows.size() > visibleRows()) {
            LivingWorldGuiStyle.drawScrollBar(g, x + width - 3, listTop(), listBottom(), scroll,
                    rows.size() - visibleRows());
        }
    }

    private void drawDetail(GuiGraphics g, int x, int width) {
        Row row = selectedRow();
        if (row == null) return;
        LivingWorldGuiStyle.drawSectionHeader(g, font, row.name().getString(), x, listTop() - 15,
                width);
        int y = listTop();
        LivingWorldGuiStyle.drawFitted(g, font,
                LWLang.string("destroyer.status." + statusKey(row.status())) + "  " + bestText(row),
                x + 2, y, width - 4, LivingWorldGuiStyle.GOLD);
        y += font.lineHeight + 6;
        for (Req req : row.reqs()) {
            int color = req.met() ? LivingWorldGuiStyle.GREEN : LivingWorldGuiStyle.RED;
            List<FormattedCharSequence> lines = font.split(req.text(), Math.max(20, width - 14));
            for (FormattedCharSequence line : lines) {
                g.drawString(font, (req.met() ? "+ " : "! "), x + 2, y, color, false);
                g.drawString(font, line, x + 14, y, color, false);
                y += font.lineHeight + 1;
            }
        }
    }

    private void drawButtons(GuiGraphics g, int mouseX, int mouseY) {
        int y = top + panelHeight - BUTTON_HEIGHT - 14;
        Row row = selectedRow();
        boolean startable = !state.exercising() && row != null
                && (row.status() == Row.READY || row.status() == Row.CURRENT);
        LivingWorldGuiStyle.drawButton(g, font, left + 16, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                LWLang.string("destroyer.menu.start"), mouseX, mouseY, startable, false, true);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + BUTTON_WIDTH + 8, y, BUTTON_WIDTH,
                BUTTON_HEIGHT, LWLang.string("destroyer.menu.pause"), mouseX, mouseY,
                state.exercising(), false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8) * 2, y, BUTTON_WIDTH,
                BUTTON_HEIGHT, LWLang.string("destroyer.menu.refresh"), mouseX, mouseY, true, false,
                false);
        LivingWorldGuiStyle.drawButton(g, font, left + panelWidth - BUTTON_WIDTH - 16, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("destroyer.menu.close"), mouseX, mouseY,
                true, false, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = left + 18;
            int width = Math.max(150, (panelWidth - 36) * 55 / 100);
            int y = listTop();
            int end = Math.min(state.rows().size(), scroll + visibleRows());
            for (int i = scroll; i < end; i++) {
                if (LivingWorldGuiStyle.isInside(mouseX, mouseY, x, y, width, ROW_HEIGHT - 1)) {
                    selected = i;
                    return true;
                }
                y += ROW_HEIGHT;
            }
            int by = top + panelHeight - BUTTON_HEIGHT - 14;
            Row row = selectedRow();
            boolean startable = !state.exercising() && row != null
                    && (row.status() == Row.READY || row.status() == Row.CURRENT);
            if (hit(mouseX, mouseY, 16, by, startable)) {
                LWNetwork.requestDestroyerAction(state.token(), row.module());
                return true;
            }
            if (hit(mouseX, mouseY, 16 + BUTTON_WIDTH + 8, by, state.exercising())) {
                LWNetwork.requestDestroyerAction(state.token(), LWDestroyerActionPacket.PAUSE);
                return true;
            }
            if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8) * 2, by, true)) {
                LWNetwork.requestDestroyerAction(state.token(), LWDestroyerActionPacket.REFRESH);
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

    private static int statusColor(int status) {
        return switch (status) {
            case Row.READY -> LivingWorldGuiStyle.GREEN;
            case Row.CURRENT -> LivingWorldGuiStyle.GOLD;
            case Row.DONE -> LivingWorldGuiStyle.BLUE;
            case Row.OPTIONAL -> LivingWorldGuiStyle.ORANGE;
            default -> LivingWorldGuiStyle.NEUTRAL;
        };
    }

    private static String statusKey(int status) {
        return switch (status) {
            case Row.READY -> "ready";
            case Row.CURRENT -> "current";
            case Row.DONE -> "done";
            case Row.OPTIONAL -> "optional";
            default -> "locked";
        };
    }

    private static String bestText(Row row) {
        if (row.best() > 0) return LWLang.string("destroyer.best", row.best());
        return row.status() == Row.DONE
                ? LWLang.string("destroyer.best.earned") : LWLang.string("destroyer.best.none");
    }

    @Override
    public void onClose() {
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
