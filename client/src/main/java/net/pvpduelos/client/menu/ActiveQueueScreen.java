package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

final class ActiveQueueScreen extends DuelPanel {
    private Button cancel;
    private Button change;
    private long cancelRequestedAt;
    private String cancelFeedback;
    private String displayedQueue = "";
    private String lastQueue = "";
    private String cancelLabel;

    ActiveQueueScreen() {
        this(null);
    }

    ActiveQueueScreen(Screen parent) {
        super("Búsqueda de partida", "Puedes seguir jugando mientras esperas", parent);
    }

    private int radar;
    private int stageWidth;
    private Portrait portrait;
    private String previewMode = "";
    private SkinStage.Stance previewPose = SkinStage.Stance.IDLE;
    private boolean overPortrait;
    private final SkinStage stage = new SkinStage();

    @Override
    protected void init() {
        int availableRadar = Math.min(96, height - 163);
        radar = availableRadar >= 44 ? availableRadar : 0;
        boolean wide = width >= 540 && minecraft.level != null && minecraft.player != null;
        stageWidth = wide ? 140 : 0;
        if (wide) {
            var profile = minecraft.player.getGameProfile();
            if (portrait == null || portrait.level() != minecraft.level || !portrait.getGameProfile().id().equals(profile.id())) {
                portrait = new Portrait(minecraft.level, profile);
                previewMode = "";
                previewPose = SkinStage.Stance.IDLE;
            }
        }
        layout(350 + stageWidth, 151 + radar);
        int x = left + 12 + stageWidth;
        int inner = panelWidth - 24 - stageWidth;
        int half = (inner - 6) / 2;
        int cancelWidth = inner - 6 - half;
        String backLabel = parent == null && UiKit.width(font, "Volver al juego") + 12 <= half ? "Volver al juego" : "Volver";
        cancelLabel = UiKit.width(font, "Cancelar búsqueda") + 12 <= cancelWidth
                ? "Cancelar búsqueda" : "Cancelar";
        String changeLabel = UiKit.width(font, "Cambiar modo o cola") + 12 <= inner
                ? "Cambiar modo o cola" : "Cambiar modo";
        action(backLabel, this::onClose, x, top + 123 + radar, half);
        cancel = action(cancelLabel, this::cancelSearch, x + 6 + half, top + 123 + radar, cancelWidth);
        change = action(changeLabel, () -> minecraft.gui.setScreen(new QueueScreen(this)),
                x, top + 99 + radar, inner);
        cancel.active = !Session.LOBBY_PRESENTATION.queueLabel().isEmpty() && cancelRequestedAt == 0;
        change.active = cancelRequestedAt == 0;
    }

    @Override
    String subtitle() {
        if (displayedQueue.isEmpty()) return "Sin búsqueda activa";
        if (panelWidth < 160) return displayedQueue;
        return super.subtitle();
    }

    @Override
    SkinStage stage() {
        return stageWidth > 0 && portrait != null ? stage : null;
    }

    @Override
    int[] stageArea() {
        return stageWidth > 0 ? new int[] {left + 12, top + 42, left + 12 + stageWidth - 8, top + panelHeight - 12} : null;
    }

    @Override
    int ambientAccent() {
        return Session.LOBBY_PRESENTATION.searchAccent();
    }

    /** Skin con el objeto del modo buscado y ondas de búsqueda que salen de sus pies. */
    private void renderStage(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean queued) {
        int x = left + 12;
        int right = x + stageWidth - 8;
        int y = top + 42;
        int bottom = top + panelHeight - 12;
        int accent = Session.LOBBY_PRESENTATION.searchAccent();
        UiKit.framed(g, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .4f), UiKit.mix(0xFF1D1E23, accent, .06f), UiKit.PANEL);
        UiKit.stageGlow(g, x, y, right, bottom, accent, 1f);
        float motion = UiKit.motion(minecraft);
        String mode = Session.LOBBY_PRESENTATION.searchMode();
        if (!previewMode.equals(mode)) {
            previewMode = mode;
            String command = TryPvPBridge.resolveMode(mode).command();
            previewPose = mode.isEmpty() ? SkinStage.Stance.IDLE : SkinStage.stanceForMode(command, mode);
            stage.perform(previewPose, motion);
        }
        SkinStage.Act act = stage.act(motion);
        boolean pointed = mouseX >= x && mouseX < right && mouseY >= y && mouseY < bottom;
        if (queued && pointed && !overPortrait && act == null && !stage.pressed()) {
            stage.perform(previewPose, motion);
            act = stage.act(motion);
        }
        overPortrait = pointed;
        ItemStack override = stage.heldOverride(act);
        ItemStack item = !queued ? ItemStack.EMPTY
                : override == null ? Session.LOBBY_PRESENTATION.searchIcon() : override;
        portrait.equip(EquipmentSlot.MAINHAND, item);
        float time = seconds();
        int size = Math.min(42, (bottom - y - 24) / 2);
        int middle = (x + right) / 2;
        float mid = (y + 6 + bottom - 8) / 2f;
        float feet = mid + size * .96f;
        if (queued && motion > 0f) {
            int waves = ClientSettings.quality() == ClientSettings.Quality.LOW ? 1 : 2;
            g.enableScissor(x + 2, y + 2, right - 2, bottom - 2);
            for (int k = 0; k < waves; k++) {
                float wave = ((time + k * .7f) % 1.4f) / 1.4f;
                g.pose().pushMatrix();
                g.pose().translate(middle, feet);
                g.pose().scale(1f, .3f);
                UiKit.ring(g, 0, 0, size * (.5f + 1.1f * wave * motion), 2f,
                        UiKit.alpha(accent, .55f * (1f - wave) * motion));
                g.pose().popMatrix();
            }
            g.disableScissor();
        }
        float yaw = stage.update(motion) + (float) Math.sin(time * .45) * 14f * motion;
        SkinStage.pedestal(g, middle, feet, size * .6f, accent, time, motion, false);
        stage.bounds(x + 3, y + 3, right - 3, bottom - 3);
        stage.renderEffects(g, middle, feet, size, accent, motion, false, act);
        stage.renderPreview(g, x + 4, y + 4, right - 4, bottom - 8, size, .0625f, portrait, yaw,
                mouseX, mouseY, previewPose, time, act);
        SkinStage.pedestal(g, middle, feet, size * .6f, accent, time, motion, true);
        stage.renderEffects(g, middle, feet, size, accent, motion, true, act);
    }

    private void cancelSearch() {
        String queue = Session.LOBBY_PRESENTATION.queueLabel();
        if (cancelRequestedAt != 0 || queue.isEmpty()) return;
        displayedQueue = queue;
        if (TryPvPBridge.connected(minecraft)) {
            if (!TryPvPBridge.leaveQueue(minecraft)) {
                cancelFeedback = "La cola no se pudo cancelar ahora.";
                return;
            }
        } else {
            request("pvpduelos cancelarcola");
        }
        cancelRequestedAt = System.nanoTime();
        cancelFeedback = null;
        cancel.active = false;
        change.active = false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        String queue = Session.LOBBY_PRESENTATION.queueLabel();
        if (!displayedQueue.equals(queue)) {
            displayedQueue = queue;
            if (!queue.isEmpty()) lastQueue = queue;
            cancelRequestedAt = 0;
            cancelFeedback = null;
        }
        if (cancelRequestedAt != 0 && System.nanoTime() - cancelRequestedAt >= 4_000_000_000L) {
            cancelRequestedAt = 0;
            cancelFeedback = "Sin confirmación. Puedes reintentar.";
        }
        cancel.active = !displayedQueue.isEmpty() && cancelRequestedAt == 0;
        change.active = cancelRequestedAt == 0;
        String label = cancelRequestedAt != 0 ? "Cancelando…" : cancelLabel;
        if (!label.equals(cancel.getMessage().getString())) cancel.setMessage(Component.literal(label));
        super.extractBackground(graphics, mouseX, mouseY, delta);
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        boolean queued = !displayedQueue.isEmpty();
        if (stageWidth > 0 && portrait != null) renderStage(graphics, mouseX, mouseY, queued);
        int x = left + 12 + stageWidth;
        int right = left + panelWidth - 12;
        if (queued) {
            String feedback = cancelRequestedAt != 0 ? "Cancelando búsqueda…"
                    : cancelFeedback;
            float motion = UiKit.motion(minecraft);
            Session.LOBBY_PRESENTATION.renderSearchCard(graphics, minecraft, x, top + 42, right, now, motion, feedback);
            if (radar > 0) {
                int center = (x + right) / 2;
                int centerY = top + 93 + radar / 2;
                int tone = cancelRequestedAt == 0 ? Session.LOBBY_PRESENTATION.searchAccent() : 0xFFE6B078;
                UiKit.glowEllipse(graphics, center, centerY, Math.min((right - x) * .48f, radar * .95f),
                        radar * .44f, UiKit.alpha(tone, .14f));
                Session.LOBBY_PRESENTATION.renderRadar(graphics, center, centerY,
                        radar / 2 - 4, now, motion, cancelRequestedAt == 0);
            }
        } else {
            int y = top + 42;
            UiKit.framed(graphics, x, y, right, y + 47, 8, UiKit.WELL_EDGE, UiKit.WELL, UiKit.PANEL_SHADE);
            UiIcon.draw(graphics, "play", x + 9, y + 13, 21);
            UiKit.fittedText(graphics, font, "Ya no estás en cola", x + 37, y + 10,
                    right - x - 46, UiKit.TEXT_DARK, false);
            String detail = lastQueue.isEmpty() ? "Elige un modo para buscar" : "Última búsqueda · " + lastQueue;
            UiKit.fittedText(graphics, font, detail, x + 37, y + 25,
                    right - x - 46, UiKit.TEXT_MUTED, false);
        }
    }
}
