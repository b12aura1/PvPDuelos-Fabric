package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.pvpduelos.client.hud.CombatPresentation;
import net.pvpduelos.client.ui.UiKit;

final class ActiveDuelControls extends DuelPanel {
    final CombatPresentation.DuelView duel;
    private final boolean confirmation;

    ActiveDuelControls(CombatPresentation.DuelView duel, boolean confirmation) {
        super(confirmation ? "Confirmar rendición" : duel.teamSize() == 2 ? "2 contra 2" : "Duelo en curso",
                confirmation ? duel.teamSize() == 2 ? "Sales del combate. Tu equipo puede seguir." : "La partida contará como derrota"
                        : "Contra " + duel.opponent(), null);
        this.duel = duel;
        this.confirmation = confirmation;
    }

    @Override
    protected void init() {
        layout(330, 111);
        int half = (panelWidth - 30) / 2;
        action("Volver al combate", this::onClose, left + 12, top + 80, half);
        action(confirmation ? "Confirmar salida" : "Rendirme", this::surrender,
                left + 18 + half, top + 80, half);
    }

    private void surrender() {
        var current = Session.COMBAT.currentDuel();
        if (current == null || !duel.id().equals(current.id())) {
            onClose();
        } else if (confirmation) {
            send("rendir " + duel.id());
        } else {
            minecraft.setScreen(new ActiveDuelControls(current, true));
        }
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var current = Session.COMBAT.currentDuel();
        String status = current != null && duel.id().equals(current.id())
                ? "Tiempo restante: " + current.remaining() + " s" : "Estado pendiente de Paper";
        graphics.drawCenteredString(font, UiKit.text(status), left + panelWidth / 2, top + 49, UiKit.TEXT_MUTED);
    }
}
