package com.dmzlivingworld.client.screen;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.network.LWTrialActionPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket;
import com.dmzlivingworld.network.LWTrialMenuPacket.Row;
import com.dmzlivingworld.training.LWTrialRules;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Master-trial menu (issue #16 T7b): the teacher's offered trials grouped by
 * family group, status rows with requirement detail and the start control.
 * Every value arrives resolved from the server; this screen only renders it
 * and forwards actions with the panel token.
 */
@OnlyIn(Dist.CLIENT)
public final class LWTrialMenuScreen extends Screen implements LivingWorldScreenMarker {
    private static final int ROW_HEIGHT = 14;
    private static final int BUTTON_WIDTH = 110;
    private static final int BUTTON_HEIGHT = 22;

    private LWTrialMenuPacket state;
    private int selected;
    private int scroll;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    private LWTrialMenuScreen(LWTrialMenuPacket state) {
        super(LWLang.text("trial.title"));
        this.state = state;
    }

    /** Packet entry: updates an open menu, opens a new one or closes on an inactive snapshot. */
    public static void receive(LWTrialMenuPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.open()) {
            if (mc.screen instanceof LWTrialMenuScreen screen) {
                screen.update(msg);
            } else {
                mc.setScreen(new LWTrialMenuScreen(msg));
            }
            return;
        }
        if (mc.screen instanceof LWTrialMenuScreen) mc.setScreen(null);
        if (!msg.notice().getString().isEmpty()) {
            mc.gui.setOverlayMessage(msg.notice(), false);
        }
    }

    private void update(LWTrialMenuPacket next) {
        int kind = state.rows().isEmpty() ? -1 : state.rows().get(Math.min(selected,
                state.rows().size() - 1)).kind();
        state = next;
        selected = 0;
        for (int i = 0; i < state.rows().size(); i++) {
            if (state.rows().get(i).kind() == kind) {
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
        return top + 44;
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
                LWLang.string("trial.title") + " - " + teacherTitle(),
                left + 14, top + 13, panelWidth - 28);

        int x = left + 18;
        int inner = panelWidth - 36;
        if (!state.notice().getString().isEmpty()) {
            LivingWorldGuiStyle.drawFitted(g, font, state.notice().getString(),
                    x, top + 30, inner, LivingWorldGuiStyle.RED);
        }
        drawRows(g, x, inner);
        drawDetail(g, x, inner);
        drawButtons(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String teacherTitle() {
        if (state.teacher().isEmpty()) return "";
        return LWLang.string("trial.teacher." + state.teacher());
    }

    private void drawRows(GuiGraphics g, int x, int inner) {
        int listWidth = Math.max(150, inner * 52 / 100);
        int y = listTop();
        List<Row> rows = state.rows();
        int end = Math.min(rows.size(), scroll + visibleRows());
        String lastGroup = null;
        for (int i = scroll; i < end; i++) {
            Row row = rows.get(i);
            String group = LWTrialRules.group(LWTrialRules.Kind.values()[row.kind()]);
            if (!group.equals(lastGroup)) {
                LivingWorldGuiStyle.drawFitted(g, font,
                        LWLang.string("trial.group." + group), x, y + 2, listWidth,
                        LivingWorldGuiStyle.MUTED);
                y += ROW_HEIGHT;
                lastGroup = group;
            }
            if (i == selected) {
                g.fill(x, y, x + listWidth, y + ROW_HEIGHT - 1,
                        LivingWorldGuiStyle.HOVER_ROW);
            }
            int colour = row.status() == Row.DONE ? LivingWorldGuiStyle.GREEN
                    : row.status() == Row.READY ? LivingWorldGuiStyle.TEXT
                    : LivingWorldGuiStyle.NEUTRAL;
            LivingWorldGuiStyle.drawFitted(g, font, row.name().getString(),
                    x + 4, y + 2, listWidth - 26, colour);
            String mark = row.status() == Row.DONE ? "+"
                    : row.status() == Row.READY ? "!" : "x";
            LivingWorldGuiStyle.drawFitted(g, font, mark, x + listWidth - 18, y + 2,
                    16, colour);
            y += ROW_HEIGHT;
        }
        if (rows.size() + groupCount(rows) > visibleRows()) {
            LivingWorldGuiStyle.drawScrollBar(g, x + listWidth - 3, listTop(),
                    listBottom(), scroll, rows.size() - visibleRows());
        }
    }

    /** Group headers occupy list lines too - count them for the scroll bound. */
    private int groupCount(List<Row> rows) {
        int groups = 0;
        String last = null;
        for (Row row : rows) {
            String group = LWTrialRules.group(LWTrialRules.Kind.values()[row.kind()]);
            if (!group.equals(last)) {
                groups++;
                last = group;
            }
        }
        return groups;
    }

    private void drawDetail(GuiGraphics g, int x, int inner) {
        int listWidth = Math.max(150, inner * 52 / 100);
        int detailX = x + listWidth + 8;
        int detailWidth = inner - listWidth - 8;
        Row row = selectedRow();
        if (row == null) return;
        int y = listTop();
        LivingWorldGuiStyle.drawFitted(g, font,
                row.name().getString() + (row.stage() > 0
                        ? " (" + row.stage() + ")" : ""),
                detailX, y, detailWidth, LivingWorldGuiStyle.TEXT);
        y += font.lineHeight + 4;
        for (LWTrialMenuPacket.Req req : row.reqs()) {
            int colour = req.met() ? LivingWorldGuiStyle.GREEN : LivingWorldGuiStyle.RED;
            LivingWorldGuiStyle.drawFitted(g, font,
                    (req.met() ? "+ " : "! ") + req.text().getString(),
                    detailX, y, detailWidth, colour);
            y += font.lineHeight + 1;
        }
    }

    private void drawButtons(GuiGraphics g, int mouseX, int mouseY) {
        int y = top + panelHeight - BUTTON_HEIGHT - 10;
        Row row = selectedRow();
        boolean ready = row != null && row.status() == Row.READY;
        LivingWorldGuiStyle.drawButton(g, font, left + 16, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                LWLang.string("trial.start"), mouseX, mouseY, ready, false, true);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8), y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("trial.refresh"),
                mouseX, mouseY, true, false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + panelWidth - BUTTON_WIDTH - 16, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("trial.close"),
                mouseX, mouseY, true, false, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = left + 18;
            int inner = panelWidth - 36;
            int listWidth = Math.max(150, inner * 52 / 100);
            int hit = rowHit(mouseX, mouseY, x, listWidth);
            if (hit >= 0) {
                selected = hit;
                return true;
            }
            int by = top + panelHeight - BUTTON_HEIGHT - 10;
            Row row = selectedRow();
            boolean ready = row != null && row.status() == Row.READY;
            if (ready && LivingWorldGuiStyle.isInside(mouseX, mouseY, left + 16, by,
                    BUTTON_WIDTH, BUTTON_HEIGHT)) {
                LWNetwork.requestTrialAction(state.token(), state.teacherEntityId(),
                        row.kind(), row.stage());
                return true;
            }
            if (LivingWorldGuiStyle.isInside(mouseX, mouseY,
                    left + 16 + (BUTTON_WIDTH + 8), by, BUTTON_WIDTH, BUTTON_HEIGHT)) {
                LWNetwork.requestTrialAction(state.token(), state.teacherEntityId(),
                        LWTrialActionPacket.REFRESH, 0);
                return true;
            }
            if (LivingWorldGuiStyle.isInside(mouseX, mouseY,
                    left + panelWidth - BUTTON_WIDTH - 16, by, BUTTON_WIDTH,
                    BUTTON_HEIGHT)) {
                onClose();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** The row index under the mouse, accounting for group-header lines. */
    private int rowHit(double mouseX, double mouseY, int x, int listWidth) {
        int y = listTop();
        List<Row> rows = state.rows();
        int end = Math.min(rows.size(), scroll + visibleRows());
        String lastGroup = null;
        for (int i = scroll; i < end; i++) {
            String group = LWTrialRules.group(LWTrialRules.Kind.values()[rows.get(i).kind()]);
            if (!group.equals(lastGroup)) {
                if (LivingWorldGuiStyle.isInside(mouseX, mouseY, x, y, listWidth,
                        ROW_HEIGHT - 1)) {
                    return -1;
                }
                y += ROW_HEIGHT;
                lastGroup = group;
            }
            if (LivingWorldGuiStyle.isInside(mouseX, mouseY, x, y, listWidth,
                    ROW_HEIGHT - 1)) {
                return i;
            }
            y += ROW_HEIGHT;
        }
        return -1;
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
