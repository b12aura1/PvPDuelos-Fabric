package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ActiveQueueScreen extends DuelPanel {
    private Button cancel;
    private Button change;
    private long cancelRequestedAt;
    private boolean cancelTimedOut;

    ActiveQueueScreen() {
        super("Búsqueda de partida", "Puedes seguir jugando mientras esperas", null);
    }

    private int radar;
    private int stageWidth;
    private Portrait portrait;
    private final SkinStage stage = new SkinStage();

    @Override
    protected void init() {
        radar = height >= 250 ? 96 : height >= 215 ? 62 : 0;
        boolean wide = width >= 540 && minecraft.level != null && minecraft.player != null;
        stageWidth = wide ? 140 : 0;
        if (wide && portrait == null) portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        layout(350 + stageWidth, 151 + radar);
        int x = left + 12 + stageWidth;
        int inner = panelWidth - 24 - stageWidth;
        int half = (inner - 6) / 2;
        action("Volver al juego", this::onClose, x, top + 123 + radar, half);
        cancel = action("Cancelar búsqueda", this::cancelSearch, x + 6 + half, top + 123 + radar, half);
        change = action("Cambiar modo o cola", () -> minecraft.setScreen(new QueueScreen(this)),
                x, top + 99 + radar, inner);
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
    private void renderStage(GuiGraphics g, int mouseX, int mouseY, boolean queued) {
        int x = left + 12;
        int right = x + stageWidth - 8;
        int y = top + 42;
        int bottom = top + panelHeight - 12;
        int accent = Session.LOBBY_PRESENTATION.searchAccent();
        UiKit.framed(g, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .4f), UiKit.mix(0xFF1D1E23, accent, .06f), UiKit.PANEL);
        UiKit.stageGlow(g, x, y, right, bottom, accent, 1f);
        portrait.equip(EquipmentSlot.MAINHAND, queued ? Session.LOBBY_PRESENTATION.searchIcon() : ItemStack.EMPTY);
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        int size = Math.min(42, (bottom - y - 24) / 2);
        int middle = (x + right) / 2;
        float mid = (y + 6 + bottom - 8) / 2f;
        float feet = mid + size * .96f;
        if (queued && motion > 0f) {
            for (int k = 0; k < 2; k++) {
                float wave = ((time + k * .7f) % 1.4f) / 1.4f;
                g.pose().pushMatrix();
                g.pose().translate(middle, feet);
                g.pose().scale(1f, .3f);
                UiKit.ring(g, 0, 0, size * (.5f + 1.1f * wave), 2f, UiKit.alpha(accent, .55f * (1f - wave)));
                g.pose().popMatrix();
            }
        }
        float yaw = stage.update(motion) + (float) Math.sin(time * .45) * 14f * motion;
        SkinStage.pedestal(g, middle, feet, size * .6f, accent, time, motion, false);
        SkinStage.renderLookingAt(g, x + 4, y + 4, right - 4, bottom - 8, size, .0625f, portrait, yaw,
                mouseX, mouseY, SkinStage.Stance.IDLE, time);
        SkinStage.pedestal(g, middle, feet, size * .6f, accent, time, motion, true);
    }

    private void cancelSearch() {
        if (cancelRequestedAt != 0 || Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) return;
        cancelRequestedAt = System.nanoTime();
        cancelTimedOut = false;
        cancel.active = false;
        change.active = false;
        request("pvpduelos cancelarcola");
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        boolean queued = !Session.LOBBY_PRESENTATION.queueLabel().isEmpty();
        if (!queued) cancelRequestedAt = 0;
        if (cancelRequestedAt != 0 && now - cancelRequestedAt >= 4_000_000_000L) {
            cancelRequestedAt = 0;
            cancelTimedOut = true;
        }
        cancel.active = queued && cancelRequestedAt == 0;
        change.active = cancelRequestedAt == 0;
        if (stageWidth > 0 && portrait != null) renderStage(graphics, mouseX, mouseY, queued);
        int x = left + 12 + stageWidth;
        int right = left + panelWidth - 12;
        if (queued) {
            String feedback = cancelRequestedAt != 0 ? "Cancelando búsqueda…"
                    : cancelTimedOut ? "Sin confirmación. Puedes reintentar." : null;
            float motion = UiKit.motion(minecraft);
            Session.LOBBY_PRESENTATION.renderSearchCard(graphics, minecraft, x, top + 42, right, now, motion, feedback);
            if (radar > 0) {
                Session.LOBBY_PRESENTATION.renderRadar(graphics, (x + right) / 2, top + 93 + radar / 2,
                        radar / 2 - 4, now, motion, cancelRequestedAt == 0);
            }
        } else {
            emptyState(graphics, (x + right) / 2, top + 46, "play", "La búsqueda terminó",
                    "Vuelve a Jugar para buscar otra partida.", UiKit.ACCENT);
        }
    }
}
