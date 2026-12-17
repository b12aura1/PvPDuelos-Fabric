package net.pvpduelos.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

final class KitScreen extends DuelPanel {
    private final Mode mode;
    private int selected = -1;
    private int dragSource = -1;
    private boolean draggingItem;
    private boolean confirmingReset;
    private String pendingId;
    private long pendingSince;
    private boolean refreshing;
    private boolean ready;
    private String feedback = "";
    private Button backButton;
    private Button resetButton;

    KitScreen(Mode mode, Screen parent) {
        super("Editar kit · " + mode.name(), "Organiza tu inventario para el próximo duelo", parent);
        this.mode = mode;
    }

    private Portrait portrait;
    private final SkinStage stage = new SkinStage();
    private boolean showStage;
    private int gridLeft;
    private int gridRight;
    private final int[] slotX = new int[36];
    private final int[] slotY = new int[36];
    private int slotSize;
    private long swapAt;
    private int swapFrom = -1;
    private int swapTo = -1;

    private static final long SWAP_DURATION = 320_000_000L;

    private long savedAt;
    private ItemStack swapA = ItemStack.EMPTY;
    private ItemStack swapB = ItemStack.EMPTY;
    private int stageX1;
    private int stageY1;
    private int stageX2;
    private int stageY2;
    private int invTop;
    private int hotTop;
    private int statusY;

    @Override
    protected void init() {
        boolean wide = width >= 560;
        layout(wide ? 540 : 344, Math.clamp(height - 8, 200, 256));
        showStage = wide && minecraft.level != null && minecraft.player != null;
        if (showStage && portrait == null) portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        if (pendingSince == 0 && !ready) {
            refreshing = true;
            pendingSince = System.nanoTime();
            feedback = "Cargando inventario…";
            request("pvpduelos kit");
        }
        int footer = top + panelHeight - 24;
        int contentTop = top + 44;
        statusY = footer - 19;
        int stageWidth = showStage ? 156 : 0;
        stageX1 = left + 12;
        stageY1 = contentTop;
        stageX2 = left + 12 + stageWidth - 10;
        stageY2 = statusY - 5;
        gridLeft = left + 12 + stageWidth;
        gridRight = left + panelWidth - 12;
        // Casillas cuadradas: tan grandes como quepan (inventario 3 filas + barra rápida, con sus títulos).
        int availableHeight = statusY - 6 - contentTop - 12 - 14 - 11;
        int cell = Math.clamp(Math.min((gridRight - gridLeft) / 9, availableHeight / 4), 7, 30);
        int size = cell - 3;
        slotSize = size;
        int gridWidth = cell * 8 + size;
        int start = gridLeft + (gridRight - gridLeft - gridWidth) / 2;
        invTop = contentTop + 12;
        hotTop = invTop + 3 * cell + 14;
        for (int slot = 0; slot < 36; slot++) {
            int index = slot;
            int x = start + (slot % 9) * cell;
            int y = slot < 9 ? hotTop : invTop + (slot / 9 - 1) * cell;
            slotX[slot] = x;
            slotY[slot] = y;
            addRenderableWidget(new Button(x, y, size, size, Component.literal("Casilla " + (slot + 1)),
                    button -> swap(index), Supplier::get) {
                private final Hover hover = new Hover();
                private final int order = nextReveal();

                @Override
                public void playDownSound(SoundManager sounds) {
                    if (canEdit()) pressed(x + size / 2f, y + size / 2f, mode.accent(), false);
                }

                @Override
                protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                    active = canEdit();
                    float h = hover.update(active && isHoveredOrFocused());
                    if (hover.entered(active && isHovered())) UiSound.hover();
                    int accent = mode.accent();
                    boolean hotbar = index < 9;
                    boolean picked = index == selected;
                    boolean target = selected >= 0 && !picked && isHoveredOrFocused();
                    float motion = UiKit.motion(minecraft);
                    float since = seconds();
                    float appear = motion > 0f && since < 1f ? UiKit.ease((since - .08f - (index % 9) * .02f - (hotbar ? .1f : 0f)) / .3f) : 1f;
                    float pulse = picked ? (.5f + .5f * (float) Math.sin(since * 6)) * motion : 0f;
                    int edge = picked || target ? accent : UiKit.mix(UiKit.WELL_EDGE, accent, (hotbar ? .25f : .1f) + .5f * h);
                    int topFill = picked ? UiKit.mix(UiKit.WELL, accent, .32f + .15f * pulse)
                            : UiKit.mix(UiKit.WELL, accent, (hotbar ? .10f : .04f) + .12f * h + (target ? .15f : 0f));
                    if (picked || target) {
                        UiKit.glow(graphics, x + size / 2f, y + size / 2f, size * .95f, UiKit.alpha(accent, (target ? .25f : .35f) + .2f * pulse));
                    }
                    UiKit.framed(graphics, x, y, x + size, y + size, Math.min(4, size / 2),
                            UiKit.mix(UiKit.WELL_EDGE, edge, picked || target ? 1f : .55f + .45f * appear),
                            topFill, UiKit.mix(UiKit.PANEL_SHADE, accent, .03f));
                    // Solo la casilla activa lleva velo: en las 36 era caro.
                    if (h > .02f || picked || target) {
                        UiKit.sheen(graphics, x + 1, y + 1, x + size - 1, y + size / 2, 3, 0xFFFFFFFF, .05f + .08f * h);
                    }
                    boolean flying = motion > 0f && swapFrom >= 0 && System.nanoTime() - swapAt < SWAP_DURATION
                            && (index == swapFrom || index == swapTo);
                    if (!flying) {
                        var stack = Session.kitItem(mode, index);
                        float scale = Math.clamp((size - 2) / 16f, .12f, 1.5f)
                                * (1f + .06f * h * motion) * (picked ? .9f : 1f)
                                * (1f - .25f * (1f - appear) * motion);
                        graphics.pose().pushMatrix();
                        graphics.pose().translate(x + size / 2f, y + size / 2f);
                        graphics.pose().scale(scale, scale);
                        graphics.item(stack, -8, -8);
                        graphics.itemDecorations(font, stack, -8, -8);
                        graphics.pose().popMatrix();
                    }
                }
            });
        }
        int third = (panelWidth - 24 - 10) / 3;
        backButton = action("Atrás", () -> {
            if (confirmingReset) confirmingReset = false;
            else onClose();
        }, left + 12, footer, third);
        resetButton = action("Restaurar orden", this::resetOrder, left + 17 + third, footer, third);
        action("Otro modo", () -> minecraft.gui.setScreen(new FeatureModes(FeatureModes.Feature.EDIT_KIT, parent)), left + 22 + 2 * third, footer, third);
    }

    @Override
    SkinStage stage() {
        return showStage && portrait != null ? stage : null;
    }

    @Override
    int[] stageArea() {
        return showStage ? new int[] {stageX1, stageY1, stageX2, stageY2} : null;
    }

    @Override
    int ambientAccent() {
        return mode.accent();
    }

    private static final String[] EQUIPMENT = {"Casco", "Pechera", "Pantalones", "Botas", "Mano izquierda"};
    private static final int[] EQUIPMENT_SLOTS = {39, 38, 37, 36, 40};

    /** Escenario con la skin llevando el equipo del kit y una columna con armadura y mano izquierda. */
    private void renderStage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = stageX1;
        int right = stageX2;
        int y = stageY1;
        int bottom = stageY2;
        int accent = mode.accent();
        UiKit.framed(graphics, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .4f),
                UiKit.mix(0xFF1D1E23, accent, .06f), UiKit.PANEL);
        UiKit.stageGlow(graphics, x, y, right, bottom, accent, 1f);
        ModeEmblem.draw(graphics, mode.command(), x + 6, y + 6, 18);
        UiKit.fittedText(graphics, font, mode.name().toUpperCase(Locale.ROOT), x + 28, y + 11, right - x - 56,
                UiKit.mix(UiKit.TEXT_DARK, accent, .4f), false);
        List<ItemStack> kit = Session.KITS.get(mode.command());
        if (kit != null && kit.size() == 41) {
            portrait.equip(EquipmentSlot.FEET, kit.get(36));
            portrait.equip(EquipmentSlot.LEGS, kit.get(37));
            portrait.equip(EquipmentSlot.CHEST, kit.get(38));
            portrait.equip(EquipmentSlot.HEAD, kit.get(39));
            portrait.equip(EquipmentSlot.OFFHAND, kit.get(40));
            portrait.equip(EquipmentSlot.MAINHAND, selected >= 0 ? Session.kitItem(mode, selected) : kit.get(0));
        }
        int chip = 16;
        int columnX = right - chip - 6;
        int columnTop = y + 28;
        for (int i = 0; i < EQUIPMENT_SLOTS.length; i++) {
            int cy = columnTop + i * (chip + 3);
            if (cy + chip > bottom - 6) break;
            ItemStack stack = kit != null && kit.size() == 41 ? kit.get(EQUIPMENT_SLOTS[i]) : ItemStack.EMPTY;
            UiKit.framed(graphics, columnX, cy, columnX + chip, cy + chip, 3, UiKit.mix(UiKit.WELL_EDGE, accent, .25f),
                    UiKit.WELL, UiKit.PANEL_SHADE);
            if (!stack.isEmpty()) {
                graphics.pose().pushMatrix();
                graphics.pose().translate(columnX + chip / 2f, cy + chip / 2f);
                graphics.pose().scale(.8f, .8f);
                graphics.item(stack, -8, -8);
                graphics.pose().popMatrix();
            }
            if (mouseX >= columnX && mouseX < columnX + chip && mouseY >= cy && mouseY < cy + chip) {
                if (stack.isEmpty()) graphics.setTooltipForNextFrame(font, Component.literal(EQUIPMENT[i] + " · vacío"), screenX(mouseX), screenY(mouseY));
                else graphics.setTooltipForNextFrame(font, stack, screenX(mouseX), screenY(mouseY));
            }
        }
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        int size = Math.min(40, (bottom - y - 40) / 2);
        int areaTop = y + 24;
        int areaBottom = bottom - 8;
        int stageRight = columnX - 4;
        int middle = (x + stageRight) / 2;
        float mid = (areaTop + areaBottom) / 2f;
        float feet = mid + size * .96f;
        float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 7f * motion;
        SkinStage.pedestal(graphics, middle, feet, size * .62f, accent, time, motion, false);
        boolean overSkin = mouseX >= x + 4 && mouseX < stageRight && mouseY >= areaTop && mouseY < areaBottom;
        var act = stage.react(portrait, SkinStage.Stance.CHEST, SkinStage.Stance.GUARD, overSkin, motion);
        stage.renderPreview(graphics, x + 4, areaTop, stageRight, areaBottom, size, .0625f, portrait, yaw,
                mouseX, mouseY, act == null ? SkinStage.stanceFor(mode.command()) : stage.act, time, act);
        SkinStage.pedestal(graphics, middle, feet, size * .62f, accent, time, motion, true);
    }

    private boolean canEdit() {
        return ready && pendingSince == 0;
    }

    private int slotAt(double x, double y) {
        for (int slot = 0; slot < slotX.length; slot++) {
            if (x >= slotX[slot] && x < slotX[slot] + slotSize
                    && y >= slotY[slot] && y < slotY[slot] + slotSize) return slot;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean mayDrag = event.button() == InputConstants.MOUSE_BUTTON_LEFT && canEdit() && selected < 0;
        int pressed = mayDrag ? slotAt(panelX(event.x()), panelY(event.y())) : -1;
        boolean handled = super.mouseClicked(event, doubleClick);
        if (pressed >= 0 && selected == pressed) {
            dragSource = pressed;
            draggingItem = false;
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && dragSource >= 0 && selected == dragSource) {
            draggingItem |= slotAt(panelX(event.x()), panelY(event.y())) != dragSource;
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || dragSource < 0) return super.mouseReleased(event);
        int source = dragSource;
        dragSource = -1;
        boolean dropped = draggingItem;
        draggingItem = false;
        if (!dropped || selected != source || !canEdit()) return super.mouseReleased(event);
        int target = slotAt(panelX(event.x()), panelY(event.y()));
        if (target >= 0 && target != source) swap(target);
        return true;
    }

    private void swap(int slot) {
        if (!canEdit()) return;
        confirmingReset = false;
        feedback = "";
        if (selected < 0) selected = slot;
        else {
            if (slot != selected) {
                // Animación: los dos objetos vuelan a su nueva casilla mientras Paper confirma.
                swapFrom = selected;
                swapTo = slot;
                swapA = Session.kitItem(mode, selected);
                swapB = Session.kitItem(mode, slot);
                swapAt = System.nanoTime();
                changeOrder("swap " + mode.command() + " " + selected + " " + slot);
            }
            selected = -1;
        }
    }

    private void resetOrder() {
        if (!canEdit()) return;
        selected = -1;
        feedback = "";
        if (confirmingReset) changeOrder("reset " + mode.command());
        confirmingReset = !confirmingReset;
    }

    private void changeOrder(String arguments) {
        pendingSince = System.nanoTime();
        savedAt = 0;
        pendingId = Session.kitAcknowledgements ? UUID.randomUUID().toString() : null;
        String token = pendingId == null ? "" : " " + pendingId;
        feedback = "Guardando distribución…";
        request("pvpduelos kit " + arguments + token);
    }

    void receiveKits(JsonObject payload) {
        var modes = payload.getAsJsonObject("modes");
        var entries = modes.getAsJsonArray(mode.command());
        if (entries == null || entries.size() != 41) return;
        boolean wasReady = ready;
        ready = true;
        if (pendingSince == 0) {
            if (!wasReady) feedback = "";
            return;
        }
        if (refreshing) complete(wasReady ? "Inventario actualizado. Revisa el orden." : "");
        else if (pendingId == null) complete("Inventario actualizado.");
        else if (payload.has("requestId") && pendingId.equals(payload.get("requestId").getAsString())) {
            boolean saved = payload.get("saved").getAsBoolean();
            if (saved) savedAt = System.nanoTime();
            complete(saved ? "Distribución guardada." : "No se pudo guardar el kit.");
        }
    }

    private void complete(String message) {
        pendingSince = 0;
        pendingId = null;
        refreshing = false;
        feedback = message;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (pendingSince != 0 && System.nanoTime() - pendingSince >= 5_000_000_000L) {
            if (refreshing) {
                ready = false;
                complete("Sin respuesta. Vuelve a abrir el editor.");
            } else {
                refreshing = true;
                pendingSince = System.nanoTime();
                feedback = "Consultando la distribución actual…";
                request("pvpduelos kit");
            }
        }
        resetButton.active = canEdit();
        updateLabel(backButton, confirmingReset ? "Cancelar" : "Atrás");
        updateLabel(resetButton, confirmingReset ? "Confirmar" : "Restaurar orden");
        if (showStage && portrait != null) renderStage(graphics, mouseX, mouseY);
        int accent = mode.accent();
        sectionTitle(graphics, "INVENTARIO", invTop - 11, UiKit.TEXT_MUTED);
        sectionTitle(graphics, "BARRA RÁPIDA", hotTop - 11, UiKit.mix(UiKit.TEXT_DARK, accent, .45f));
        for (int slot = 0; slot < 9; slot++) {
            int x = slotX[slot] + slotSize / 2;
            boolean picked = slot == selected;
            UiKit.fittedText(graphics, font, Integer.toString(slot + 1), x, hotTop + slotSize + 2, slotSize,
                    picked ? UiKit.ACCENT_LIGHT : UiKit.alpha(UiKit.TEXT_MUTED, .7f), true);
        }
        long since = System.nanoTime() - swapAt;
        float motion = UiKit.motion(minecraft);
        if (motion > 0f && swapFrom >= 0 && since < SWAP_DURATION && slotSize >= 8) {
            float phase = since / (float) SWAP_DURATION;
            float t = phase * phase * (3f - 2f * phase);
            float distance = (float) Math.hypot(slotX[swapTo] - slotX[swapFrom], slotY[swapTo] - slotY[swapFrom]);
            float arc = (float) Math.sin(Math.PI * t) * Math.min(20f, 5f + distance * .12f) * motion;
            drawFlying(graphics, swapA, swapFrom, swapTo, t, arc);
            drawFlying(graphics, swapB, swapTo, swapFrom, t, -arc);
        }
        int hovered = slotAt(mouseX, mouseY);
        if (selected >= 0) {
            float fromX = slotX[selected] + slotSize / 2f;
            float fromY = slotY[selected] + slotSize / 2f;
            float tipX = mouseX;
            float tipY = mouseY;
            if (draggingItem && hovered >= 0 && hovered != selected) {
                tipX += (slotX[hovered] + slotSize / 2f - tipX) * .65f;
                tipY += (slotY[hovered] + slotSize / 2f - tipY) * .65f;
            }
            UiKit.line(graphics, fromX, fromY, tipX, tipY, 1, UiKit.alpha(accent, .45f));
            ItemStack held = Session.kitItem(mode, selected);
            if (!held.isEmpty()) {
                UiKit.glow(graphics, tipX + 6, tipY + 8, 13f, UiKit.alpha(0xFF000000, .62f));
                UiKit.glow(graphics, tipX + 6, tipY + 6, 12f, UiKit.alpha(accent, .3f));
                graphics.pose().pushMatrix();
                graphics.pose().translate(tipX + 6, tipY + 6);
                graphics.pose().scale(1.1f, 1.1f);
                graphics.item(held, -8, -8);
                graphics.pose().popMatrix();
            }
        } else if (hovered >= 0 && !Session.kitItem(mode, hovered).isEmpty()) {
            graphics.setTooltipForNextFrame(font, Session.kitItem(mode, hovered), screenX(mouseX), screenY(mouseY));
        }
        String status = feedback;
        int color = UiKit.TEXT_MUTED;
        if (confirmingReset) {
            status = "¿Volver al orden original de este modo?";
            color = 0xFFF0B070;
        } else if (selected >= 0) {
            status = hovered >= 0 && hovered != selected
                    ? "Casilla " + (selected + 1) + " → " + (hovered + 1)
                    : "Casilla " + (selected + 1) + " · Pulsa el destino";
            color = UiKit.ACCENT_LIGHT;
        } else if (feedback.isEmpty()) {
            status = canEdit() ? "Arrastra un objeto o pulsa dos casillas" : "Cargando inventario…";
        } else if (feedback.startsWith("Distribución guardada") || feedback.startsWith("Inventario actualizado")) {
            color = 0xFF9FD5AC;
        } else if (feedback.startsWith("No se pudo") || feedback.startsWith("Sin respuesta")) {
            color = 0xFFE3A29D;
        } else if (pendingSince != 0) {
            color = UiKit.ACCENT_LIGHT;
        }
        int center = left + panelWidth / 2;
        boolean signal = pendingSince != 0 || savedAt != 0 && color == 0xFF9FD5AC;
        int rim = Math.max(0, panelWidth / 2 - 14);
        int half = Math.min(rim, UiKit.width(font, status) / 2 + (signal ? 20 : 12));
        boolean showSignal = signal && half >= 24;
        UiKit.framed(graphics, center - half, statusY, center + half, statusY + 14, 5, UiKit.mix(UiKit.WELL_EDGE, color, .35f),
                UiKit.mix(UiKit.WELL, color, .06f), UiKit.PANEL_SHADE);
        if (showSignal) {
            int iconX = center - half + 7;
            if (pendingSince != 0) {
                float age = (System.nanoTime() - pendingSince) / 1_000_000_000f;
                for (int i = 0; i < 3; i++) {
                    float phase = (age * 1.7f + i / 3f) % 1f;
                    float glow = .50f + UiKit.lightPulse(phase, motion) * .50f;
                    int px = iconX + i * 4;
                    graphics.fill(px, statusY + 6, px + 2, statusY + 8, UiKit.alpha(color, glow));
                }
            } else {
                UiKit.line(graphics, iconX + 1, statusY + 7, iconX + 4, statusY + 10, 1, color);
                UiKit.line(graphics, iconX + 4, statusY + 10, iconX + 9, statusY + 4, 1, color);
            }
        }
        if (savedAt != 0 && motion > 0f) {
            float pulse = UiKit.lightPulse((System.nanoTime() - savedAt) / 600_000_000f, motion);
            UiKit.glowEllipse(graphics, center, statusY + 7f, half * .9f, 11f, UiKit.alpha(color, pulse * .4f));
        }
        UiKit.fittedText(graphics, font, status, center + (showSignal ? 8 : 0),
                statusY + 3, half * 2 - (showSignal ? 29 : 16), color, true);
    }

    private void sectionTitle(GuiGraphicsExtractor graphics, String title, int y, int color) {
        int width = UiKit.width(font, title);
        UiKit.fittedText(graphics, font, title, gridLeft, y, gridRight - gridLeft, color, false);
        UiKit.fadeLine(graphics, gridLeft + width + 6, gridRight, y + 4, UiKit.alpha(UiKit.WELL_EDGE, .9f), 0f, .9f);
    }

    private void drawFlying(GuiGraphicsExtractor graphics, ItemStack stack, int from, int to, float t, float arc) {
        if (stack == null || stack.isEmpty()) return;
        float x = slotX[from] + (slotX[to] - slotX[from]) * t + slotSize / 2f;
        float y = slotY[from] + (slotY[to] - slotY[from]) * t + slotSize / 2f - arc;
        float scale = Math.clamp((slotSize - 5) / 16f, .6f, 1.5f) * (1f + .2f * (float) Math.sin(Math.PI * t));
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.item(stack, -8, -8);
        graphics.pose().popMatrix();
    }

    private void updateLabel(Button button, String label) {
        if (!label.equals(button.getMessage().getString())) button.setMessage(Component.literal(label));
    }
}
