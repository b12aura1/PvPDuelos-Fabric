package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.pvpduelos.client.menu.Session.RematchOffer;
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
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        ask.active = valid();
        String line = ask.active ? offer.rival() + "  ·  " + offer.mode() : "No hay una revancha vigente.";
        graphics.drawCenteredString(font, UiKit.text(font.plainSubstrByWidth(line, panelWidth - 24)),
                left + panelWidth / 2, top + 48, UiKit.TEXT_DARK);
        if (!feedback.isEmpty()) {
            graphics.drawCenteredString(font, UiKit.text(font.plainSubstrByWidth(feedback, panelWidth - 24)),
                    left + panelWidth / 2, top + 68, UiKit.TEXT_MUTED);
        }
    }
}
