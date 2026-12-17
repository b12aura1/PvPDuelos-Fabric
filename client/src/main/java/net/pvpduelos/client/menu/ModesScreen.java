package net.pvpduelos.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.menu.Session.QueueKey;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ModesScreen extends DuelPanel {
    final Queue queue;
    final boolean profileView;
    private final RankedCatalog rankedCatalog;
    private final Map<Mode, List<ItemStack>> rankedPreviewKits = new LinkedHashMap<>();
    private final Map<Mode, ItemStack> previewIcons = new LinkedHashMap<>();
    private Portrait portrait;
    private Mode highlighted = Mode.ALL[0];
    private final Map<Card, Mode> modes = new LinkedHashMap<>();
    private int previewRight;
    private int previewBottom;
    private Card posedCard;
    private Card previewFocus;
    private long previewFocusAt;
    private int visibleKitBaseline;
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
        this(queue, parent, null, false);
    }

    ModesScreen(Queue queue, Screen parent, RankedCatalog rankedCatalog, boolean profileView) {
        super(profileView ? "Mi perfil" : queue.name,
                profileView ? "Tu rango y progreso por modo" : "Duelos 1 contra 1 · Elige un modo", parent);
        this.queue = queue;
        this.profileView = profileView;
        this.rankedCatalog = rankedCatalog;
        if (rankedCatalog != null) {
            boolean foundDefault = false;
            for (Mode mode : Mode.ALL) {
                var entry = rankedCatalog.modes().get(mode);
                ItemStack icon = entry == null || entry.icon().isEmpty() ? new ItemStack(mode.icon()) : entry.icon();
                rankedPreviewKits.put(mode, List.of(icon));
                if (!foundDefault && entry != null && entry.profile() != null) {
                    highlighted = mode;
                    foundDefault = true;
                }
            }
        }
    }

    Mode previewMode() {
        return highlighted;
    }

    void previewMode(Mode mode) {
        highlighted = mode;
        if (stagedMode != mode) stagedMode = null;
    }

    @Override
    protected void init() {
        modes.clear();
        posedCard = null;
        previewFocus = null;
        previewFocusAt = 0L;
        if (rankedCatalog == null) request("pvpduelos kit");
        equippedMode = null;
        equippedKit = null;
        if (minecraft.level != null && minecraft.player != null) {
            portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        }
        boolean stacked = width < 355 && height >= 190;
        int previewHeight = stacked ? Math.clamp(height / 3, 82, 106) : 0;
        int columns = (stacked || height < 180) && width >= 205 ? 2 : 1;
        int rows = (Mode.ALL.length + columns - 1) / columns;
        int gap = height >= 235 ? 7 : 3;
        int cardHeight = Math.clamp((height - 74 - previewHeight) / rows - gap, 14, 38);
        layout(544, 74 + previewHeight + rows * (cardHeight + gap));
        previewRight = stacked ? left + panelWidth - 12
                : left + Math.max(columns == 2 ? 52 : 62, panelWidth * (columns == 2 ? 34 : 43) / 100);
        previewBottom = stacked ? top + 42 + previewHeight - gap : top + panelHeight - 31;
        profileTarget = addRenderableWidget(new Button(left + 12, top + 42, previewRight - left - 12,
                previewBottom - top - 42, Component.literal("Abrir mi perfil"),
                button -> stageClicked(), Supplier::get) {
            @Override
            protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {}
        });
        int x = stacked ? left + 12 : previewRight + (panelWidth >= 320 ? 15 : 8);
        int columnGap = 5;
        int cardWidth = (left + panelWidth - 12 - x - (columns - 1) * columnGap) / columns;
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            int cardX = x + (i % columns) * (cardWidth + columnGap);
            int y = top + 42 + previewHeight + (i / columns) * (cardHeight + gap);
            var card = new Card(mode.name(), () -> modeStatus(mode),
                    mode.icon(), mode.accent(),
                    () -> search(mode), cardX, y, cardWidth, cardHeight);
            card.confirming().emblem(mode.command());
            if (rankedCatalog != null) {
                card.active = canOpenProfile(mode);
                if (!card.active) {
                    card.setTooltip(Tooltip.create(Component.literal(mode.name() + " · Próximamente en competitivo")));
                }
                card.progress(() -> {
                    var profile = rankedProfile(mode);
                    return profile == null || profile.progress() == null ? null :
                            new ModeStats.Progress(profile.progress() / 100f, profile.color());
                }).badge(() -> {
                    var profile = rankedProfile(mode);
                    return profile == null ? -1 : profile.badge();
                }).badgeLabel(() -> {
                    var profile = rankedProfile(mode);
                    return profile == null ? "" : profile.tier();
                }).badgeTooltip(() -> {
                    var profile = rankedProfile(mode);
                    if (profile == null) return List.of();
                    var title = Component.literal(mode.name() + " · " + profile.tier());
                    return profile.progress() == null ? List.of(title)
                            : List.of(title, Component.literal("Progreso del rango · " + profile.progress() + " %"));
                });
            } else if (queue == Queue.RANKED) {
                card.progress(() -> ModeStats.modeProgress(mode)).badge(() -> ModeStats.modeTier(mode))
                        .badgeTooltip(() -> ModeStats.modeTooltip(mode));
            }
            modes.put(card, mode);
            addRenderableWidget(card);
        }
        int footer = top + panelHeight - 22;
        int buttonWidth = (panelWidth - 24 - 2 * gap) / 3;
        action("Atrás", this::onClose, left + 12, footer, buttonWidth);
        if (profileView) {
            action("Más perfiles", () -> TryPvPBridge.openRankedOptions(minecraft, this, rankedCatalog),
                    left + 12 + buttonWidth + gap, footer, buttonWidth);
            return;
        }
        if (rankedCatalog == null) {
            action("Ver cola", () -> send("estado"), left + 12 + buttonWidth + gap, footer, buttonWidth);
            action("Salir de cola", () -> send("cancelarcola"), left + 12 + 2 * (buttonWidth + gap), footer, buttonWidth);
        } else {
            action("Más opciones", () -> TryPvPBridge.openRankedOptions(minecraft, this, rankedCatalog),
                    left + panelWidth - 92, top + 4, 80);
            action("Ver cola", () -> {
                if (Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) {
                    queueError = "No estás en cola";
                } else {
                    queueError = null;
                    minecraft.gui.setScreen(new ActiveQueueScreen(this));
                }
            }, left + 12 + buttonWidth + gap, footer, buttonWidth);
            action("Salir de cola", () -> {
                if (Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) queueError = "No estás en cola";
                else if (!TryPvPBridge.leaveQueue(minecraft)) queueError = "La cola no se pudo cancelar ahora.";
                else queueError = null;
            }, left + 12 + 2 * (buttonWidth + gap), footer, buttonWidth);
        }
    }

    private void search(Mode mode) {
        if (rankedCatalog != null) {
            previewMode(mode);
            queueError = null;
            if (!TryPvPBridge.openRankedProfile(minecraft, this, rankedCatalog, mode)) {
                if (rankedCatalog.modes().get(mode) != null && rankedCatalog.modes().get(mode).profile() != null) {
                    TryPvPBridge.openPractice(minecraft, profileView ? TryPvPBridge.Section.PROFILE
                            : TryPvPBridge.Section.TIERS, mode);
                } else {
                    queueError = "TryPvP no ofrece perfil competitivo para " + mode.name();
                }
            }
            return;
        }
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

    private boolean canOpenProfile(Mode mode) {
        if (rankedCatalog == null) return true;
        var entry = rankedCatalog.modes().get(mode);
        return entry != null && entry.profile() != null;
    }

    private String modeStatus(Mode mode) {
        if (rankedCatalog != null) {
            var row = rankedCatalog.modes().get(mode);
            if (row == null || row.profile() == null) return "Próximamente";
            var profile = rankedProfile(mode);
            if (profileView) return profile == null ? "Consultar tier" : profile.tier()
                    + (profile.progress() == null ? "" : " · " + profile.progress() + " %");
            String detail = row.playing() == null ? "Ver perfil" : row.playing() + " jugando";
            return profile == null ? detail : detail + " · " + profile.tier();
        }
        boolean ranked = queue == Queue.RANKED;
        Integer waiting = Session.queueCounts.get(new QueueKey(mode.command(), ranked));
        String detail = waiting == null ? "" : waiting == 0 ? "Cola vacía" : waiting + " en cola";
        if (!ranked) return detail;
        return detail.isEmpty() ? ModeStats.profileLabel(mode) : detail + "  ·  " + ModeStats.profileLabel(mode);
    }

    private PracticeTiers.Profile rankedProfile(Mode mode) {
        var detail = PracticeTiers.profile(mode.command());
        var entry = rankedCatalog.modes().get(mode);
        var summary = entry == null ? null : entry.summary();
        if (summary == null) return detail;
        if (summary.progress() == null && detail != null && summary.tier().equals(detail.tier())) return detail;
        return summary;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Card hovered = null;
        Card focused = null;
        for (Card card : modes.keySet()) {
            if (card.coversPointer(mouseX, mouseY)) hovered = card;
            if (card.focusedFromKeyboard()) focused = card;
        }
        if (focused == null || mouseX != previousMouseX || mouseY != previousMouseY) keyboardPreview = false;
        if (focused != null && focused != previousFocus && focused != hovered) keyboardPreview = true;
        previousFocus = focused;
        previousMouseX = mouseX;
        previousMouseY = mouseY;
        boolean selectingWithKeyboard = keyboardPreview && focused != null;
        Card selected = selectingWithKeyboard ? focused : hovered;
        long now = System.nanoTime();
        if (selected != previewFocus) {
            previewFocus = selected;
            previewFocusAt = now;
        }
        if (selected == null && now - previewFocusAt >= 160_000_000L) posedCard = null;
        float motion = UiKit.motion(minecraft);
        boolean steadySelection = selected != null && (selectingWithKeyboard || motion <= 0f
                || now - previewFocusAt >= 75_000_000L);
        if (!stage.pressed()) {
            if (steadySelection) highlighted = modes.get(selected);
            boolean modeChanged = highlighted != stagedMode;
            boolean hoveredAgain = steadySelection && selected != posedCard;
            if (portrait != null && (selected == null || steadySelection) && (modeChanged || hoveredAgain)) {
                stagedMode = highlighted;
                stage.perform(SkinStage.stanceForMode(stagedMode.command(), stagedMode.name()), motion);
                posedCard = selected;
            }
        }
        Mode shown = stageMode();
        if (shown != renderedMode) {
            previousAccent = renderedMode == null ? shown.accent()
                    : UiKit.mix(previousAccent, renderedMode.accent(), previewProgress(now));
            renderedMode = shown;
            previewChangedAt = now;
        }
        int x = left + 12;
        int y = top + 42;
        int bottom = previewBottom;
        int center = (x + previewRight) / 2;
        float entrance = motion > 0 ? previewProgress(now) : 1f;
        List<ItemStack> kit = rankedCatalog == null ? Session.KITS.get(shown.command()) : rankedPreviewKits.get(shown);
        boolean showKit = (kit != null || rankedCatalog != null)
                && previewRight - x >= 112 && bottom - y >= 125;
        visibleKitBaseline = showKit ? bottom - 31 : 0;
        boolean profileAvailable = canOpenProfile(shown);
        profileTarget.active = profileAvailable;
        boolean pointingAtProfile = mouseX >= x && mouseX < previewRight && mouseY >= y && mouseY < bottom
                && !overKitStrip(mouseX, mouseY);
        boolean overProfile = profileAvailable && (pointingAtProfile
                || profileTarget.isFocused() && minecraft.getLastInputType().isKeyboard());
        String queued = Session.LOBBY_PRESENTATION.queueLabel();
        if (!profileView && !queued.isEmpty() && panelWidth >= (rankedCatalog == null ? 330 : 420)) {
            String status = "En cola · " + queued;
            int right = left + panelWidth - (rankedCatalog == null ? 12 : 98);
            int statusWidth = Math.min(UiKit.width(font, status) + 18, right - left - 195);
            int statusLeft = right - statusWidth;
            int queueAccent = Session.LOBBY_PRESENTATION.searchAccent();
            UiKit.framed(graphics, statusLeft, top + 10, right, top + 28, 6,
                    UiKit.mix(UiKit.WELL_EDGE, queueAccent, .34f),
                    UiKit.mix(UiKit.WELL, queueAccent, .10f), UiKit.PANEL_SHADE);
            UiKit.fittedText(graphics, font, status, (statusLeft + right) / 2, top + 14,
                    statusWidth - 14, UiKit.mix(UiKit.TEXT_DARK, queueAccent, .40f), true);
        }
        int accent = UiKit.mix(previousAccent, shown.accent(), entrance);
        if (selected != null && modes.get(selected) == shown) {
            int leftEdge = selected.visualLeft() + 5;
            int rightEdge = selected.visualLeft() + selected.getWidth() - 5;
            int rail = selected.visualBottom() - 2;
            int tip = leftEdge + Math.round((rightEdge - leftEdge) * entrance);
            if (tip > leftEdge) {
                UiKit.fadeLine(graphics, leftEdge, tip, rail, UiKit.alpha(accent, .9f), .15f, .25f);
            }
        }
        UiKit.framed(graphics, x, y, previewRight, bottom, 8,
                UiKit.mix(UiKit.mix(UiKit.OUTLINE, accent, .35f), accent, overProfile ? .8f : 0f),
                UiKit.mix(0xFF1D1E23, accent, .05f), UiKit.PANEL);
        UiKit.stageGlow(graphics, x, y, previewRight, bottom, accent, overProfile ? 1.4f : 1f);
        float shot = (now - previewChangedAt) / 480_000_000f;
        if (shot > 0f && shot < 1f && motion > 0f && bottom - y >= 42 && previewRight - x >= 36) {
            graphics.enableScissor(x + 2, y + 2, previewRight - 2, bottom - 2);
            UiKit.cinematicSweep(graphics, x + 4, y + 18, previewRight - 4, bottom - 12,
                    shown.accent(), 1, shot, motion * .70f);
            graphics.disableScissor();
        }
        int titleWidth = previewRight - x - 14;
        int titleRoom = Math.max(0, (titleWidth - UiKit.width(font, shown.name())) / 2);
        float titleSlide = (1f - entrance) * Math.min(10, titleRoom) * motion;
        graphics.pose().pushMatrix();
        graphics.pose().translate(titleSlide, 0);
        UiKit.fittedText(graphics, font, shown.name(), center, y + 7,
                titleWidth, UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, accent, .55f), .25f + .75f * entrance), true);
        graphics.pose().popMatrix();
        UiKit.fittedText(graphics, font, profileAvailable ? "Abrir perfil" : "Próximamente", center, bottom - 13,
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
            int areaTop = y + 21;
            int areaBottom = portraitBottom;
            int horizontalFit = (previewRight - x - 10) * 3 / 4;
            int verticalFit = (areaBottom - areaTop - 2) / 2;
            int size = Math.max(1, Math.min(58, Math.min(horizontalFit, verticalFit)));
            float mid = (areaTop + areaBottom) / 2f;
            float feet = mid + size * .96f;
            float time = seconds();
            float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 7f * motion;
            SkinStage.Stance stance = SkinStage.stanceForMode(shown.command(), shown.name());
            SkinStage.pedestal(graphics, center, feet, size * .6f, accent, time, motion, false);
            stage.bounds(x + 1, y + 1, previewRight - 1, bottom - 1);
            stage.renderEffects(graphics, center, feet, size, shown.accent(), motion, false, act);
            stage.renderPreview(graphics, x + 5, areaTop, previewRight - 5, areaBottom, size, .0625f, portrait, yaw,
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
            renderKitStrip(graphics, shown, kit, center, visibleKitBaseline, previewRight - x - 12,
                    mouseX, mouseY, (now - previewChangedAt) / 360_000_000f, motion);
        }
    }

    private final SkinStage stage = new SkinStage();
    private Mode stagedMode;
    private boolean heldOverridden;

    @Override
    SkinStage stage() {
        return portrait != null ? stage : null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && overKitStrip(panelX(event.x()), panelY(event.y()))) return true;
        return super.mouseClicked(event, doubleClick);
    }

    private boolean overKitStrip(double x, double y) {
        if (visibleKitBaseline == 0) return false;
        int leftEdge = left + 12;
        int cell = Math.min(22, (previewRight - leftEdge - 12) / 9);
        int size = cell - 2;
        int center = (leftEdge + previewRight) / 2;
        int stripLeft = center - (8 * cell + size) / 2;
        int stripTop = visibleKitBaseline - size / 2;
        return x >= stripLeft && x < stripLeft + 8 * cell + size && y >= stripTop && y < stripTop + size;
    }

    @Override
    int[] stageArea() {
        return portrait == null ? null : new int[] {left + 12, top + 42, previewRight, previewBottom};
    }

    private Mode stageMode() {
        return portrait == null || stagedMode == null ? highlighted : stagedMode;
    }

    @Override
    boolean stageClicked() {
        Mode shown = stageMode();
        if (!canOpenProfile(shown)) return false;
        if (rankedCatalog == null) minecraft.gui.setScreen(new EloScreen(this));
        else search(shown);
        return true;
    }

    @Override
    int ambientAccent() {
        return stageMode().accent();
    }

    private float previewProgress(long now) {
        return UiKit.ease((now - previewChangedAt) / 280_000_000f);
    }

    private void renderKitStrip(GuiGraphicsExtractor graphics, Mode mode, List<ItemStack> kit,
                                int center, int baseline, int available, int mouseX, int mouseY,
                                float phase, float motion) {
        int cell = Math.min(22, available / 9);
        int size = cell - 2;
        int start = center - (8 * cell + size) / 2;
        int y = baseline - size / 2;
        for (int i = 0; i < 9; i++) {
            int x = start + i * cell;
            ItemStack item = i == 0 ? previewWeapon(mode, kit) : kitItem(kit, i);
            boolean over = !item.isEmpty() && !stage.dragging()
                    && mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
            int edge = i == 0 || over ? mode.accent() : UiKit.WELL_EDGE;
            int fill = over ? UiKit.mix(UiKit.WELL, mode.accent(), .16f) : UiKit.WELL;
            UiKit.framed(graphics, x, y, x + size, y + size, 4, edge, fill, UiKit.WELL);
            if (over) menuTooltip(List.of(item.getHoverName()), screenX(mouseX), screenY(mouseY));
            if (item.isEmpty()) continue;
            int itemX = x + size / 2 - 8;
            int itemY = y + size / 2 - 8;
            float offset = UiKit.arrivalOffset(phase - i * .065f, .27f * motion) * motion;
            graphics.pose().pushMatrix();
            graphics.pose().translate(0f, offset * 2f);
            UiKit.scaleAround(graphics, itemX + 8, itemY + 8,
                    Math.min(1f, (size - 2) / 16f) * (1f - .34f * offset));
            graphics.item(item, itemX, itemY);
            graphics.itemDecorations(font, item, itemX, itemY);
            graphics.pose().popMatrix();
        }
    }

    private void equipPortrait(Mode mode, List<ItemStack> kit) {
        if (equippedMode == mode && Objects.equals(equippedKit, kit)) return;
        equippedMode = mode;
        equippedKit = kit;
        portrait.equip(EquipmentSlot.FEET, kitItem(kit, 36));
        portrait.equip(EquipmentSlot.LEGS, kitItem(kit, 37));
        portrait.equip(EquipmentSlot.CHEST, kitItem(kit, 38));
        portrait.equip(EquipmentSlot.HEAD, kitItem(kit, 39));
        portrait.equip(EquipmentSlot.OFFHAND, kitItem(kit, 40));
        portrait.equip(EquipmentSlot.MAINHAND, previewWeapon(mode, kit));
    }

    private ItemStack previewWeapon(Mode mode, List<ItemStack> kit) {
        return kit == null ? previewIcons.computeIfAbsent(mode, key -> new ItemStack(key.icon())) : kitItem(kit, 0);
    }

    private static ItemStack kitItem(List<ItemStack> kit, int slot) {
        return kit != null && slot < kit.size() ? kit.get(slot) : ItemStack.EMPTY;
    }
}
