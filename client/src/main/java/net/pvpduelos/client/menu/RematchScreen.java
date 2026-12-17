package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.pvpduelos.client.menu.Session.RematchOffer;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.UiKit;

final class RematchScreen extends DuelPanel {
    private final RematchOffer offer;
    private Button ask;
    String feedback = "";

    RematchScreen(Screen parent, RematchOffer offer) {
        super("Revancha", "Envía un nuevo reto Unranked", parent);
        this.offer = offer;
    }

    @Override
    protected void init() {
        layout(350, 119);
        int half = (panelWidth - 30) / 2;
        action("Atrás", this::onClose, left + 12, top + 92, half);
        ask = action("Enviar invitación", this::submit, left + 18 + half, top + 92, half);
    }

    private boolean valid() {
        return Session.validRematch(offer);
    }

    private void submit() {
        if (!valid()) return;
        feedback = "Solicitando revancha…";
        request("pvpduelos revancha " + offer.id());
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        boolean available = valid();
        ask.active = available;
        int x = left + 12;
        int right = left + panelWidth - 12;
        int y = top + 43;
        Mode mode = TryPvPBridge.resolveMode(offer.mode());
        int tone = available ? mode.accent() : UiKit.TEXT_MUTED;
        UiKit.framed(graphics, x, y, right, y + 41, 7,
                UiKit.mix(UiKit.OUTLINE, tone, .38f), UiKit.mix(UiKit.WELL, tone, .10f), UiKit.PANEL_SHADE);
        boolean hasEmblem = right - x >= 160;
        if (hasEmblem) ModeEmblem.draw(graphics, mode.command(), x + 8, y + 9, 23);
        int textX = x + (hasEmblem ? 38 : 8);
        UiKit.fittedText(graphics, font, available ? offer.rival() + " · " + offer.mode() : "Revancha no disponible",
                textX, y + 8, right - textX - 8, UiKit.TEXT_DARK, false);
        long secondsLeft = Math.max(0L, Math.ceilDiv(offer.deadline() - System.nanoTime(), 1_000_000_000L));
        String detail = !feedback.isEmpty() ? feedback : available ? "Disponible durante " + secondsLeft + " s" : "La invitación ha terminado";
        UiKit.fittedText(graphics, font, detail, textX, y + 22, right - textX - 8, tone, false);
    }
}
