package com.dmzlivingworld.client.screen;

import com.dmzlivingworld.client.LWLang;
import com.dmzlivingworld.network.LWNetwork;
import com.dmzlivingworld.network.LWWishScreenPacket;
import com.dmzlivingworld.network.LWWishScreenPacket.Entry;
import com.dmzlivingworld.network.LWWishTargetsPacket;
import com.dmzlivingworld.wish.LWWishRules;
import com.dragonminez.common.init.entities.dragon.DragonWishEntity;
import com.dragonminez.common.network.C2S.GrantWishC2S;
import com.dragonminez.common.network.NetworkHandler;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The wish screen (issue #17 W3): the dragon's listed wishes grouped by theme,
 * the client-side pick model (Sparking's {@code WishPicks} port), the target
 * picker for wishes that carry one, the confirm gate with consequence rows,
 * and per-tick dragon state gating. The submit is DMZ's own
 * {@code GrantWishC2S} - this screen never grants by itself.
 */
@OnlyIn(Dist.CLIENT)
public final class LWWishScreen extends Screen implements LivingWorldScreenMarker {
    private static final int ROW_HEIGHT = 16;
    private static final int BUTTON_WIDTH = 100;
    private static final int BUTTON_HEIGHT = 20;
    private static final double REACH_SQR = 50.0D * 50.0D;

    private LWWishScreenPacket state;
    private LWWishRules.Picks picks;
    private final List<LWWishTargetsPacket.Entry> targets = new ArrayList<>();
    private boolean confirmArmed;
    private int selected;
    private int scroll;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    private LWWishScreen(LWWishScreenPacket state) {
        super(LWLang.text("wish.screen.title"));
        reset(state);
    }

    /** Packet entry: updates an open screen, opens a new one or closes. */
    public static void receive(LWWishScreenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.open()) {
            if (mc.screen instanceof LWWishScreen screen) {
                screen.reset(msg);
            } else {
                mc.setScreen(new LWWishScreen(msg));
            }
            return;
        }
        if (mc.screen instanceof LWWishScreen) mc.setScreen(null);
    }

    /** The revive-target roster: feeds the picker and drops vanished picks. */
    public static void receiveTargets(LWWishTargetsPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof LWWishScreen screen)) return;
        screen.targets.clear();
        screen.targets.addAll(msg.targets());
        List<UUID> ids = new ArrayList<>();
        for (LWWishTargetsPacket.Entry entry : screen.targets) ids.add(entry.id());
        screen.picks.setTargets(ids);
    }

    private void reset(LWWishScreenPacket next) {
        List<LWWishRules.Spec> specs = new ArrayList<>();
        for (Entry entry : next.entries()) {
            specs.add(new LWWishRules.Spec(entry.repeatable(), entry.maxTargets()));
        }
        state = next;
        picks = LWWishRules.Picks.of(Math.max(1, next.maxWishes()), specs);
        confirmArmed = false;
        selected = 0;
        scroll = 0;
        if (state.entries().stream().anyMatch(e -> e.maxTargets() > 0)) {
            LWNetwork.requestWishTargets();
        }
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
        int rows = pickerOpen() ? targets.size() : state.entries().size();
        int max = Math.max(0, rows - visibleRows());
        scroll = Math.max(0, Math.min(scroll, max));
    }

    // ---------------------------------------------------------- dragon state

    /** OK, GONE, GRANTED, LEAVING or FAR - the same bands Sparking gated on. */
    private String dragonState() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return "gone";
        if (!(mc.level.getEntity(state.dragonEntityId()) instanceof DragonWishEntity dragon)
                || dragon.isRemoved()) return "gone";
        if (dragon.hasGrantedWish()) return "granted";
        if (dragon.isFading()) return "leaving";
        if (player.distanceToSqr(dragon) > REACH_SQR) return "far";
        return "ok";
    }

    private boolean dragonOk() {
        return "ok".equals(dragonState());
    }

    // ------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        LivingWorldGuiStyle.drawPanel(g, left, top, panelWidth, panelHeight);
        LivingWorldGuiStyle.drawSectionHeader(g, font,
                LWLang.string("wish.screen.title"), left + 14, top + 13, panelWidth - 28);
        int x = left + 18;
        int inner = panelWidth - 36;
        LivingWorldGuiStyle.drawFitted(g, font, countText(), x, top + 30, inner,
                dragonOk() ? LivingWorldGuiStyle.TEXT : LivingWorldGuiStyle.RED);
        if (pickerOpen()) {
            drawPicker(g, x, inner);
        } else if (confirmArmed) {
            drawConfirmOverlay(g, x, inner);
        } else {
            drawEntries(g, x, inner);
        }
        drawButtons(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String countText() {
        String state = LWLang.string("wish.screen.state." + dragonState());
        return LWLang.string("wish.screen.count", picks.indices().size(), picks.count())
                + "  -  " + state;
    }

    private void drawEntries(GuiGraphics g, int x, int inner) {
        int y = listTop();
        List<Entry> entries = state.entries();
        int end = Math.min(entries.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            Entry entry = entries.get(i);
            if (i == selected) {
                g.fill(x, y, x + inner, y + ROW_HEIGHT - 1, LivingWorldGuiStyle.HOVER_ROW);
            }
            String badge = badgeFor(i);
            int colour = !badge.isEmpty() ? LivingWorldGuiStyle.GREEN
                    : picks.locked(i) ? LivingWorldGuiStyle.NEUTRAL : LivingWorldGuiStyle.TEXT;
            LivingWorldGuiStyle.drawFitted(g, font, entry.label().getString(),
                    x + 4, y + 2, inner - 132, colour);
            LivingWorldGuiStyle.drawFitted(g, font, entry.theme().getString(),
                    x + inner - 124, y + 2, 56, LivingWorldGuiStyle.MUTED);
            LivingWorldGuiStyle.drawFitted(g, font,
                    (badge.isEmpty() ? "" : badge + " ") + entry.marks().getString(),
                    x + inner - 64, y + 2, 64, LivingWorldGuiStyle.MUTED);
            y += ROW_HEIGHT;
        }
        if (entries.size() > visibleRows()) {
            LivingWorldGuiStyle.drawScrollBar(g, x + inner - 3, listTop(), listBottom(),
                    scroll, entries.size() - visibleRows());
        }
    }

    private void drawPicker(GuiGraphics g, int x, int inner) {
        Entry entry = state.entries().get(picks.pickerSlot());
        LivingWorldGuiStyle.drawFitted(g, font,
                LWLang.string("wish.screen.picker.title", picks.pickerPicks().size(),
                        entry.maxTargets()), x, top + 30, inner, LivingWorldGuiStyle.TEXT);
        int y = listTop();
        if (targets.isEmpty()) {
            LivingWorldGuiStyle.drawFitted(g, font, LWLang.string("wish.screen.picker.none"),
                    x + 4, y + 4, inner - 8, LivingWorldGuiStyle.NEUTRAL);
            return;
        }
        int end = Math.min(targets.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            var target = targets.get(i);
            if (picks.pickerPicks().contains(target.id())) {
                g.fill(x, y, x + inner, y + ROW_HEIGHT - 1, LivingWorldGuiStyle.HOVER_ROW);
            }
            int colour = picks.pickerPicks().contains(target.id())
                    ? LivingWorldGuiStyle.GREEN : LivingWorldGuiStyle.TEXT;
            LivingWorldGuiStyle.drawFitted(g, font, target.name(), x + 4, y + 2,
                    inner - 8, colour);
            y += ROW_HEIGHT;
        }
        if (targets.size() > visibleRows()) {
            LivingWorldGuiStyle.drawScrollBar(g, x + inner - 3, listTop(), listBottom(),
                    scroll, targets.size() - visibleRows());
        }
    }

    private void drawConfirmOverlay(GuiGraphics g, int x, int inner) {
        LivingWorldGuiStyle.drawFitted(g, font, LWLang.string("wish.screen.confirm.title"),
                x, top + 30, inner, LivingWorldGuiStyle.TEXT);
        int y = listTop();
        for (String row : confirmRows()) {
            LivingWorldGuiStyle.drawFitted(g, font, row, x + 4, y + 2, inner - 8,
                    LivingWorldGuiStyle.TEXT);
            y += font.lineHeight + 3;
        }
    }

    /** The consequence rows for the picked wishes (Sparking's confirm matrix). */
    private List<String> confirmRows() {
        List<String> rows = new ArrayList<>();
        rows.add(LWLang.string("wish.screen.confirm.scroll"));
        boolean unknown = false;
        boolean others = false;
        for (int index : picks.indices()) {
            Entry entry = state.entries().get(index);
            switch (entry.type()) {
                case "passivereset" -> rows.add(LWLang.string("wish.screen.consequence.passivereset"));
                case "recustomize" -> rows.add(LWLang.string("wish.screen.consequence.overhaul"));
                case "relocatestats" -> rows.add(LWLang.string("wish.screen.consequence.relocate"));
                case "resetstory" -> rows.add(LWLang.string("wish.screen.consequence.story",
                        LWWishRules.factorText(state.storyFactor())));
                default -> {
                    if (entry.needsConfirm()) others = true;
                    unknown = unknown || !entry.needsConfirm();
                }
            }
        }
        if (others) rows.add(LWLang.string("wish.screen.consequence.others"));
        if (unknown) rows.add(LWLang.string("wish.screen.consequence.unknown"));
        return rows;
    }

    private String badgeFor(int rowIndex) {
        StringBuilder badge = new StringBuilder();
        List<Integer> indices = picks.indices();
        for (int slot = 0; slot < indices.size(); slot++) {
            if (indices.get(slot) != rowIndex) continue;
            if (badge.length() > 0) badge.append(" - ");
            badge.append(slot + 1);
        }
        return badge.toString();
    }

    private void drawButtons(GuiGraphics g, int mouseX, int mouseY) {
        int y = top + panelHeight - BUTTON_HEIGHT - 10;
        boolean ok = dragonOk();
        LivingWorldGuiStyle.drawButton(g, font, left + 16, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                LWLang.string("wish.screen.pick"), mouseX, mouseY,
                ok && !pickerOpen() && !confirmArmed && selectedEntry() != null, false, true);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8), y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.confirm"),
                mouseX, mouseY, ok && !state.entries().isEmpty(), false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + 16 + (BUTTON_WIDTH + 8) * 2, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.takeback"),
                mouseX, mouseY, ok, false, false);
        LivingWorldGuiStyle.drawButton(g, font, left + panelWidth - BUTTON_WIDTH - 16, y,
                BUTTON_WIDTH, BUTTON_HEIGHT, LWLang.string("wish.screen.close"),
                mouseX, mouseY, true, false, false);
    }

    // ------------------------------------------------------------- input

    private Entry selectedEntry() {
        if (pickerOpen() || state.entries().isEmpty()) return null;
        return state.entries().get(Math.min(selected, state.entries().size() - 1));
    }

    private boolean pickerOpen() {
        return picks != null && picks.pickerOpen();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 || button == 1) {
            int x = left + 18;
            int inner = panelWidth - 36;
            if (pickerOpen()) {
                if (button == 0 && hitTarget(mouseX, mouseY, x, inner)) return true;
            } else if (confirmArmed) {
                if (button == 0 && hitConfirm(mouseX, mouseY)) return true;
            } else {
                int hit = rowAt(mouseX, mouseY, x, inner, state.entries().size());
                if (hit >= 0) {
                    selected = hit;
                    if (button == 1) picks.removeLastOf(hit);
                    return true;
                }
            }
            if (button == 0 && hitButton(mouseX, mouseY)) return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean hitTarget(double mouseX, double mouseY, int x, int inner) {
        if (targets.isEmpty()) return false;
        int hit = rowAt(mouseX, mouseY, x, inner, targets.size());
        if (hit < 0) return false;
        picks.togglePick(targets.get(hit).id());
        return true;
    }

    private int rowAt(double mouseX, double mouseY, int x, int inner, int rowCount) {
        int y = listTop();
        int end = Math.min(rowCount, scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            if (LivingWorldGuiStyle.isInside(mouseX, mouseY, x, y, inner, ROW_HEIGHT - 1)) {
                return i;
            }
            y += ROW_HEIGHT;
        }
        return -1;
    }

    private boolean hitButton(double mouseX, double mouseY) {
        int by = top + panelHeight - BUTTON_HEIGHT - 10;
        if (hit(mouseX, mouseY, 16, by, dragonOk() && !pickerOpen() && !confirmArmed
                && selectedEntry() != null)) {
            picks.add(selected);
            confirmArmed = false;
            return true;
        }
        if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8), by, dragonOk()
                && !state.entries().isEmpty())) {
            onConfirm();
            return true;
        }
        if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8) * 2, by, dragonOk())) {
            picks = LWWishRules.Picks.of(picks.count(),
                    state.entries().stream()
                            .map(e -> new LWWishRules.Spec(e.repeatable(), e.maxTargets()))
                            .toList());
            confirmArmed = false;
            // The rebuilt model lost the target roster; refetch it so a target
            // wish can be re-picked without a server round-trip.
            if (state.entries().stream().anyMatch(e -> e.maxTargets() > 0)) {
                LWNetwork.requestWishTargets();
            }
            return true;
        }
        if (hit(mouseX, mouseY, panelWidth - BUTTON_WIDTH - 16, by, true)) {
            onClose();
            return true;
        }
        return false;
    }

    /** Sparking's walk: complete picker slots first, then arm the confirm gate. */
    private void onConfirm() {
        LWWishRules.Step step = picks.confirmPressed();
        if (step == LWWishRules.Step.PICKER) {
            scroll = 0;
            return;
        }
        if (step == LWWishRules.Step.NONE) return;
        for (int index : picks.indices()) {
            if (state.entries().get(index).needsConfirm()) {
                confirmArmed = true;
                return;
            }
        }
        submit();
    }

    /** The grant path: DMZ's own packet, DMZ's own validation. */
    private void submit() {
        NetworkHandler.sendToServer(new GrantWishC2S(state.dragonEntityId(),
                state.dragonType(), new ArrayList<>(picks.indices()),
                new ArrayList<>(picks.targets())));
        onClose();
    }

    private boolean hitConfirm(double mouseX, double mouseY) {
        int by = top + panelHeight - BUTTON_HEIGHT - 10;
        if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8), by, dragonOk())) {
            submit();
            return true;
        }
        if (hit(mouseX, mouseY, 16 + (BUTTON_WIDTH + 8) * 2, by, true)) {
            confirmArmed = false;
            return true;
        }
        if (hit(mouseX, mouseY, panelWidth - BUTTON_WIDTH - 16, by, true)) {
            onClose();
            return true;
        }
        return false;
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && pickerOpen()) {
            picks.closePicker();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
