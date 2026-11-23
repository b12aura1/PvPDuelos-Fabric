package net.pvpduelos.client.menu;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.menu.Session.QueueKey;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ModesScreen extends DuelPanel {
    final Queue queue;
    private Portrait portrait;
    private Mode highlighted = Mode.ALL[0];
    private final Map<Card, Mode> modes = new LinkedHashMap<>();
    private int previewRight;
    private Button profileTarget;
    private Mode renderedMode;
    private Card previousFocus;
    private int previousMouseX = Integer.MIN_VALUE;
    private int previousMouseY = Integer.MIN_VALUE;
    private boolean keyboardPreview;
    private int previousAccent = UiKit.ACCENT;
    private long previewChangedAt;
    private Mode equippedMode;
    private List<ItemStack> equippedKit;
    private Mode requested;
    private long requestedAt;
    private String queueError;

    ModesScreen(Queue queue, Screen parent) {
        super(queue.name, "Duelos 1 contra 1 · Elige un modo", parent);
        this.queue = queue;
    }

    @Override
    protected void init() {
        modes.clear();
        request("pvpduelos kit");
        equippedMode = null;
        equippedKit = null;
        if (minecraft.level != null && minecraft.player != null) {
            portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        }
        int columns = height < 180 && width >= 205 ? 2 : 1;
        int rows = (Mode.ALL.length + columns - 1) / columns;
        int gap = height >= 235 ? 7 : 3;
        int cardHeight = Math.clamp((height - 74) / rows - gap, 14, 38);
        layout(544, 74 + rows * (cardHeight + gap));
        previewRight = left + Math.max(columns == 2 ? 52 : 62, panelWidth * (columns == 2 ? 34 : 43) / 100);
        int previewBottom = top + panelHeight - 31;
        profileTarget = addRenderableWidget(new Button(left + 12, top + 42, previewRight - left - 12,
                previewBottom - top - 42, Component.literal("Abrir mi perfil"),
                button -> minecraft.setScreen(new EloScreen(this)), Supplier::get) {
            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}
        });
        int x = previewRight + (panelWidth >= 320 ? 15 : 8);
        int columnGap = 5;
        int cardWidth = (left + panelWidth - 12 - x - (columns - 1) * columnGap) / columns;
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            int cardX = x + (i % columns) * (cardWidth + columnGap);
            int y = top + 42 + (i / columns) * (cardHeight + gap);
            var card = new Card(mode.name(), () -> modeStatus(mode),
                    mode.icon(), mode.accent(),
                    () -> search(mode), cardX, y, cardWidth, cardHeight);
            card.confirming().emblem(mode.command());
            if (queue == Queue.RANKED) card.progress(() -> ModeStats.modeProgress(mode)).badge(() -> ModeStats.modeTier(mode)).badgeTooltip(() -> ModeStats.modeTooltip(mode));
            modes.put(card, mode);
            addRenderableWidget(card);
        }
        int footer = top + panelHeight - 22;
        int buttonWidth = (panelWidth - 24 - 2 * gap) / 3;
        action("Atrás", this::onClose, left + 12, footer, buttonWidth);
        action("Ver cola", () -> send("estado"), left + 12 + buttonWidth + gap, footer, buttonWidth);
        action("Salir de cola", () -> send("cancelarcola"), left + 12 + 2 * (buttonWidth + gap), footer, buttonWidth);
    }

    private void search(Mode mode) {
        if (requested != null) return;
        requested = mode;
        requestedAt = System.nanoTime();
        queueError = null;
        request("pvpduelos " + queue.prefix + mode.command());
    }

    boolean awaiting(String mode, boolean ranked) {
        return requested != null && requested.command().equals(mode) && ranked == (queue == Queue.RANKED);
    }

    void rejectSearch(String reason) {
        requested = null;
        queueError = reason;
    }

    @Override
    String subtitle() {
        if (requested != null && System.nanoTime() - requestedAt > 4_000_000_000L) {
            rejectSearch("Paper no confirmó la búsqueda. Puedes volver a intentarlo.");
        }
        if (requested != null) return "Solicitando " + requested.name() + "…";
        return queueError == null ? super.subtitle() : queueError;
    }

    private String modeStatus(Mode mode) {
        boolean ranked = queue == Queue.RANKED;
        Integer waiting = Session.queueCounts.get(new QueueKey(mode.command(), ranked));
        String detail = waiting == null ? "" : waiting == 0 ? "Cola vacía" : waiting + " en cola";
        if (!ranked) return detail;
        return detail.isEmpty() ? ModeStats.profileLabel(mode) : detail + "  ·  " + ModeStats.profileLabel(mode);
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        Card hovered = null;
        Card focused = null;
        for (Card card : modes.keySet()) {
            if (card.isMouseOver(mouseX, mouseY)) hovered = card;
            if (card.isFocused()) focused = card;
        }
        if (mouseX != previousMouseX || mouseY != previousMouseY) keyboardPreview = false;
        if (focused != null && focused != previousFocus && focused != hovered) keyboardPreview = true;
        previousFocus = focused;
        previousMouseX = mouseX;
        previousMouseY = mouseY;
        Card selected = keyboardPreview && focused != null ? focused : hovered != null ? hovered : focused;
        if (selected != null) highlighted = modes.get(selected);
        if (highlighted != renderedMode) {
            previousAccent = renderedMode == null ? highlighted.accent()
                    : UiKit.mix(previousAccent, renderedMode.accent(), previewProgress());
            renderedMode = highlighted;
            previewChangedAt = System.nanoTime();
        }
        int x = left + 12;
        int y = top + 42;
        int bottom = top + panelHeight - 31;
        int center = (x + previewRight) / 2;
        boolean overProfile = profileTarget.isHoveredOrFocused();
        String queued = Session.LOBBY_PRESENTATION.queueLabel();
        if (!queued.isEmpty() && panelWidth >= 330) {
            var status = UiKit.text("En cola  ·  " + queued);
            int statusWidth = font.width(status);
            int right = left + panelWidth - 12;
            UiKit.well(graphics, right - statusWidth - 18, top + 10, right, top + 28, 6);
            graphics.drawString(font, status, right - statusWidth - 9, top + 13, UiKit.ACCENT_LIGHT, false);
        }
        float motion = UiKit.motion(minecraft);
        float entrance = motion > 0 ? previewProgress() : 1f;
        int accent = UiKit.mix(previousAccent, highlighted.accent(), entrance);
        if (selected != null) {
            int leftEdge = selected.getX() + 5;
            int rightEdge = selected.getX() + selected.getWidth() - 5;
            int rail = selected.getY() + selected.getHeight() - 2;
            int tip = leftEdge + Math.round((rightEdge - leftEdge) * entrance);
            if (tip > leftEdge) {
                UiKit.fadeLine(graphics, leftEdge, tip, rail, UiKit.alpha(accent, .9f), .15f, .25f);
            }
        }
        UiKit.framed(graphics, x, y, previewRight, bottom, 8,
                UiKit.mix(UiKit.mix(UiKit.OUTLINE, accent, .35f), accent, overProfile ? .8f : 0f),
                UiKit.mix(0xFF1D1E23, accent, .05f), UiKit.PANEL);
        UiKit.stageGlow(graphics, x, y, previewRight, bottom, accent, overProfile ? 1.4f : 1f);
        graphics.pose().pushMatrix();
        graphics.pose().translate((1f - entrance) * 10f * motion, 0);
        UiKit.fittedText(graphics, font, highlighted.name(), center, y + 7,
                previewRight - x - 14, UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, accent, .55f), .25f + .75f * entrance), true);
        graphics.pose().popMatrix();
        if (portrait != null) {
            if (highlighted != pendingStage) {
                pendingStage = highlighted;
                pendingStageAt = System.nanoTime();
            }
            if (highlighted != stagedMode && !stage.dragging()
                    && (stagedMode == null || motion <= 0f || System.nanoTime() - pendingStageAt >= 150_000_000L)) {
                stagedMode = highlighted;
                stage.perform(SkinStage.stanceFor(stagedMode.command()), motion);
            }
        }
        Mode shown = portrait == null || stagedMode == null ? highlighted : stagedMode;
        List<ItemStack> kit = Session.KITS.get(shown.command());
        boolean showKit = kit != null && previewRight - x >= 112 && bottom - y >= 125;
        UiKit.fittedText(graphics, font, "Abrir perfil", center, bottom - 13,
                previewRight - x - 8, overProfile ? UiKit.ACCENT_LIGHT : UiKit.TEXT_MUTED, true);
        if (portrait != null) {
            equipPortrait(shown, kit);
            SkinStage.Act act = stage.act(motion);
            ItemStack override = stage.heldOverride(act);
            if (override != null) {
                portrait.equip(EquipmentSlot.MAINHAND, override);
                heldOverridden = true;
            } else if (heldOverridden) {
                heldOverridden = false;
                equippedMode = null;
                equipPortrait(shown, kit);
            }
            int portraitBottom = bottom - (showKit ? 50 : 19);
            int lift = Math.round(5 * (1f - entrance) * motion);
            int size = Math.max(12, Math.min(58, (portraitBottom - y - 23) / 2));
            int areaTop = y + 21 + lift;
            int areaBottom = portraitBottom + lift;
            float mid = (areaTop + areaBottom) / 2f;
            float feet = mid + size * .96f;
            float time = seconds();
            float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 7f * motion;
            SkinStage.Stance stance = SkinStage.stanceFor(shown.command());
            SkinStage.pedestal(graphics, center, feet, size * .6f, accent, time, motion, false);
            stage.bounds(x + 1, y + 1, previewRight - 1, bottom - 1);
            stage.renderEffects(graphics, center, feet, size, shown.accent(), motion, false, act);
            SkinStage.renderLookingAt(graphics, x + 5, areaTop, previewRight - 5, areaBottom, size, .0625f, portrait, yaw,
                    mouseX, mouseY, stance, time, act);
            SkinStage.pedestal(graphics, center, feet, size * .6f, accent, time, motion, true);
            stage.renderEffects(graphics, center, feet, size, shown.accent(), motion, true, act);
            if (act == null) modeAura(stance, center, feet, size, shown.accent(), motion);
            if (overProfile && !stage.dragging() && previewRight - x >= 90) {
                UiKit.fittedText(graphics, font, "Arrastra para girar", center, y + 19, previewRight - x - 14,
                        UiKit.alpha(UiKit.TEXT_MUTED, .8f), true);
            }
        }
        if (showKit) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(0, (1f - entrance) * 8f * motion);
            renderKitStrip(graphics, kit, center, bottom - 31, previewRight - x - 12, shown.accent());
            graphics.pose().popMatrix();
        }
    }

    private final SkinStage stage = new SkinStage();
    private Mode stagedMode;
    private Mode pendingStage;
    private long pendingStageAt;
    private boolean heldOverridden;

    @Override
    SkinStage stage() {
        return portrait != null ? stage : null;
    }

    @Override
    int[] stageArea() {
        return portrait == null ? null : new int[] {left + 12, top + 42, previewRight, top + panelHeight - 31};
    }

    @Override
    void stageClicked() {
        minecraft.setScreen(new EloScreen(this));
    }

    @Override
    int ambientAccent() {
        return highlighted.accent();
    }

    private float previewProgress() {
        return UiKit.ease((System.nanoTime() - previewChangedAt) / 280_000_000f);
    }

    private void renderKitStrip(GuiGraphics graphics, List<ItemStack> kit, int center, int baseline, int available, int accent) {
        int cell = Math.min(22, available / 9);
        int size = cell - 2;
        int start = center - (8 * cell + size) / 2;
        int y = baseline - size / 2;
        for (int i = 0; i < 9; i++) {
            int x = start + i * cell;
            UiKit.framed(graphics, x, y, x + size, y + size, 4,
                    i == 0 ? accent : UiKit.WELL_EDGE, UiKit.WELL, UiKit.WELL);
            ItemStack item = kit.get(i);
            if (item.isEmpty()) continue;
            int itemX = x + size / 2 - 8;
            int itemY = y + size / 2 - 8;
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, itemX + 8, itemY + 8, Math.min(1f, (size - 2) / 16f));
            graphics.renderItem(item, itemX, itemY);
            graphics.renderItemDecorations(font, item, itemX, itemY);
            graphics.pose().popMatrix();
        }
    }

    private void equipPortrait(Mode mode, List<ItemStack> kit) {
        if (equippedMode == mode && equippedKit == kit) return;
        equippedMode = mode;
        equippedKit = kit;
        portrait.equip(EquipmentSlot.FEET, kit == null ? ItemStack.EMPTY : kit.get(36));
        portrait.equip(EquipmentSlot.LEGS, kit == null ? ItemStack.EMPTY : kit.get(37));
        portrait.equip(EquipmentSlot.CHEST, kit == null ? ItemStack.EMPTY : kit.get(38));
        portrait.equip(EquipmentSlot.HEAD, kit == null ? ItemStack.EMPTY : kit.get(39));
        portrait.equip(EquipmentSlot.OFFHAND, kit == null ? ItemStack.EMPTY : kit.get(40));
        portrait.equip(EquipmentSlot.MAINHAND, kit == null ? new ItemStack(mode.icon()) : kit.get(0));
    }
}
