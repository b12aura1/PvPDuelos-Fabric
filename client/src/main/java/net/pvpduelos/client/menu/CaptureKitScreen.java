package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class CaptureKitScreen extends DuelPanel {
    private final Mode mode;
    private List<ItemStack> preview;
    private String previewId;
    private long requestedAt;
    private long previewReceivedAt;
    private long savingSince;
    private boolean canSave;
    private boolean eligible;
    private boolean confirmedCapture;
    private boolean saved;
    private String refreshReason;
    private int cell;
    private Button save;

    CaptureKitScreen(Mode mode, Screen parent) {
        super("Kit base · " + mode.name(), "Usa tu inventario actual como kit de duelo", parent);
        this.mode = mode;
    }

    @Override
    protected void init() {
        if (!Session.kitCapturePreview) {
            layout(346, 142);
            visualAction("Guardar inventario y armadura", Items.CHEST, this::saveKit,
                    left + 12, top + 42, panelWidth - 24, 66);
            action("Atrás", this::onClose, left + 12, top + 115, panelWidth - 24);
            return;
        }
        boolean wide = width >= 540 && minecraft.level != null && minecraft.player != null;
        int gridWidth = Math.min(346, width - 12);
        cell = Math.clamp(Math.min((height - 75) / 5, (gridWidth - 24) / 9), 9, 23);
        stageWidth = wide ? 130 : 0;
        layout(wide ? 346 + stageWidth : 346, 75 + 5 * cell);
        if (wide && portrait == null) portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        int footer = top + panelHeight - 24;
        int bw = (panelWidth - 24 - 3 * 5) / 4;
        action("Atrás", this::onClose, left + 12, footer, bw);
        action("Cargar actual", () -> {
            request("modmenu kitcargar " + mode.command());
            reloadAt = System.nanoTime() + 700_000_000L;
        }, left + 12 + (bw + 5), footer, bw);
        resetButton = action("Por defecto", this::resetDefault, left + 12 + 2 * (bw + 5), footer, bw);
        save = action("Guardar kit", this::submit, left + 12 + 3 * (bw + 5), footer, bw);
        if (previewId == null) requestPreview();
        updateSave();
    }

    private int stageWidth;
    private Portrait portrait;
    private final SkinStage stage = new SkinStage();
    private long reloadAt;
    private long resetArmedAt;
    private Button resetButton;

    @Override
    SkinStage stage() {
        return stageWidth > 0 && portrait != null ? stage : null;
    }

    @Override
    int[] stageArea() {
        return stageWidth > 0 ? new int[] {left + 12, top + 42, left + 12 + stageWidth - 8, top + panelHeight - 30} : null;
    }

    /** Primer clic pide confirmación; el segundo (antes de 3 s) restaura el kit de serie. */
    private void resetDefault() {
        long now = System.nanoTime();
        if (resetArmedAt != 0 && now - resetArmedAt < 3_000_000_000L) {
            resetArmedAt = 0;
            request("modmenu kitdefecto " + mode.command());
            resetButton.setMessage(Component.literal("Por defecto"));
        } else {
            resetArmedAt = now;
            resetButton.setMessage(Component.literal("¿Seguro?"));
        }
    }

    private void requestPreview() {
        previewId = UUID.randomUUID().toString();
        requestedAt = System.nanoTime();
        preview = null;
        refreshReason = null;
        request("modmenu kitvista " + mode.command() + " " + previewId);
    }

    private boolean timedOut() {
        return preview == null && System.nanoTime() - requestedAt >= 4_000_000_000L;
    }

    void receivePreview(JsonObject payload) {
        if (!matchesCapture(payload)) return;
        var items = payload.getAsJsonArray("items");
        if (items == null || items.size() != 41) return;
        preview = ServerBridge.readKitItems(items);
        previewReceivedAt = System.nanoTime();
        eligible = payload.get("eligible").getAsBoolean();
        canSave = eligible && payload.get("hasItems").getAsBoolean();
        confirmedCapture = payload.has("confirmedCapture") && payload.get("confirmedCapture").getAsBoolean();
        if (save != null) updateSave();
    }

    private boolean matchesCapture(JsonObject payload) {
        return mode.command().equals(payload.get("mode").getAsString())
                && payload.get("requestId").getAsString().equals(previewId);
    }

    void receiveResult(JsonObject payload) {
        if (!matchesCapture(payload) || savingSince == 0 && refreshReason == null) return;
        saved = payload.get("saved").getAsBoolean();
        refreshReason = saved ? null : payload.get("message").getAsString();
        savingSince = 0;
        updateSave();
    }

    private void submit() {
        if (saved || savingSince != 0) return;
        if (timedOut() || refreshReason != null) requestPreview();
        else if (preview != null && canSave) {
            if (!confirmedCapture) {
                saveKit();
                return;
            }
            savingSince = System.nanoTime();
            request("modmenu kitconfirmar " + mode.command() + " " + previewId);
        }
    }

    private void saveKit() {
        sendCommand("modmenu kit " + mode.command());
    }

    private void updateSave() {
        if (savingSince != 0 && System.nanoTime() - savingSince >= 5_000_000_000L) {
            savingSince = 0;
            refreshReason = "Paper no confirmó el guardado. Actualiza la vista.";
        }
        boolean retry = timedOut();
        save.active = !saved && savingSince == 0 && (retry || refreshReason != null || preview != null && canSave);
        String label = saved ? "Guardado" : savingSince != 0 ? "Guardando…" : refreshReason != null ? "Actualizar vista"
                : retry ? "Reintentar" : "Guardar kit";
        if (!label.equals(save.getMessage().getString())) save.setMessage(Component.literal(label));
    }

    @Override
    String subtitle() {
        if (!Session.kitCapturePreview) return super.subtitle();
        if (saved) return "Kit de torneo guardado.";
        if (savingSince != 0) return "Guardando el kit de torneo…";
        if (refreshReason != null) return refreshReason;
        if (preview == null) return timedOut() ? "Paper no envió la vista previa." : "Consultando el inventario…";
        if (!eligible) return "Sal de la edición, la cola o el duelo antes de guardar.";
        if (!canSave) return "Coloca un objeto en el inventario para guardar.";
        return "Inventario, barra rápida y equipo · Confirma para reemplazar";
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (save == null) return;
        updateSave();
        if (reloadAt != 0 && System.nanoTime() - reloadAt >= 0) {
            reloadAt = 0;
            saved = false;
            requestPreview();
        }
        if (resetArmedAt != 0 && System.nanoTime() - resetArmedAt >= 3_000_000_000L) {
            resetArmedAt = 0;
            resetButton.setMessage(Component.literal("Por defecto"));
        }
        if (stageWidth > 0 && portrait != null) renderKitStage(graphics, mouseX, mouseY);
        if (preview == null) return;
        int center = left + stageWidth + (panelWidth - stageWidth) / 2;
        int start = center - (9 * cell) / 2;
        float reveal = (System.nanoTime() - previewReceivedAt) / 540_000_000f;
        float motion = UiKit.motion(minecraft);
        UiKit.cinematicSweep(graphics, start, top + 41, start + 9 * cell, top + 46 + 5 * cell,
                mode.accent(), 1, reveal, motion * .64f);
        for (int row = 0; row < 4; row++) {
            int firstSlot = row == 3 ? 0 : 9 + row * 9;
            for (int column = 0; column < 9; column++) {
                ItemStack item = preview.get(firstSlot + column);
                int x = start + column * cell;
                int y = top + 42 + row * cell;
                slot(graphics, item, x, y, row == 3);
                if (!item.isEmpty() && mouseX >= x && mouseX < x + cell && mouseY >= y && mouseY < y + cell) {
                    UiKit.rimLight(graphics, x + 1, x + cell - 1, y + 1, mode.accent(), .85f);
                    menuTooltip(List.of(item.getHoverName()), screenX(mouseX), screenY(mouseY));
                }
            }
        }
        int gearStart = center - (5 * cell) / 2;
        for (int i = 0; i < 5; i++) {
            slot(graphics, preview.get(36 + i), gearStart + i * cell, top + 46 + 4 * cell, true);
        }
    }

    /** Skin con el equipo de la vista previa: armadura, mano izquierda y el primer objeto de la barra. */
    private void renderKitStage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = left + 12;
        int right = x + stageWidth - 8;
        int y = top + 42;
        int bottom = top + panelHeight - 30;
        int accent = mode.accent();
        UiKit.framed(graphics, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .35f),
                UiKit.mix(0xFF1D1E23, accent, .05f), UiKit.PANEL);
        UiKit.stageGlow(graphics, x, y, right, bottom, accent, 1f);
        if (preview != null) {
            portrait.equip(EquipmentSlot.FEET, preview.get(36));
            portrait.equip(EquipmentSlot.LEGS, preview.get(37));
            portrait.equip(EquipmentSlot.CHEST, preview.get(38));
            portrait.equip(EquipmentSlot.HEAD, preview.get(39));
            portrait.equip(EquipmentSlot.OFFHAND, preview.get(40));
            portrait.equip(EquipmentSlot.MAINHAND, preview.get(0));
        }
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        int size = Math.min(36, (bottom - y - 20) / 2);
        int middle = (x + right) / 2;
        float mid = (y + 4 + bottom - 12) / 2f;
        float feet = mid + size * .96f;
        float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 6f * motion;
        SkinStage.pedestal(graphics, middle, feet, size * .6f, accent, time, motion, false);
        boolean overSkin = mouseX >= x + 4 && mouseX < right - 4 && mouseY >= y + 4 && mouseY < bottom - 12;
        var act = stage.react(portrait, SkinStage.Stance.GUARD, SkinStage.Stance.CHEST, overSkin, motion);
        stage.renderPreview(graphics, x + 4, y + 4, right - 4, bottom - 12, size, .0625f, portrait, yaw,
                mouseX, mouseY, act == null ? SkinStage.stanceFor(mode.command()) : stage.act, time, act);
        SkinStage.pedestal(graphics, middle, feet, size * .6f, accent, time, motion, true);
        boolean custom = StaffScreen.staffState != null && StaffScreen.staffState.customKits().contains(mode.command());
        UiKit.fittedText(graphics, font, custom ? "Kit personalizado" : "Kit de serie", middle, bottom - 10, right - x - 8,
                custom ? UiKit.ACCENT_LIGHT : UiKit.TEXT_MUTED, true);
    }

    private void slot(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, boolean equipped) {
        int size = cell - 2;
        int border = equipped ? UiKit.mix(UiKit.WELL_EDGE, UiKit.ACCENT, .28f) : UiKit.WELL_EDGE;
        UiKit.framed(graphics, x, y, x + size, y + size, 4, border, UiKit.WELL, UiKit.PANEL_SHADE);
        if (stack.isEmpty()) return;
        int centerX = x + size / 2;
        int centerY = y + size / 2;
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, centerX, centerY, Math.min(1f, (size - 2) / 16f));
        graphics.item(stack, centerX - 8, centerY - 8);
        graphics.itemDecorations(font, stack, centerX - 8, centerY - 8);
        graphics.pose().popMatrix();
    }
}
