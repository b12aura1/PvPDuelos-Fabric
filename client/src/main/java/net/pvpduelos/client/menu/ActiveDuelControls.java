package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Items;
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
        addRenderableWidget(new Card("Volver al combate", null, Items.DIAMOND_SWORD, UiKit.ACCENT,
                this::onClose, left + 12, top + 78, half, 23).hero());
        addRenderableWidget(new Card(confirmation ? "Confirmar salida" : "Rendirme", null, Items.BANNER.white(),
                0xFFF08D8D, this::surrender, left + 18 + half, top + 78, half, 23));
    }

    private void surrender() {
        var current = Session.COMBAT.currentDuel();
        if (current == null || !duel.id().equals(current.id())) {
            onClose();
        } else if (confirmation) {
            send("rendir " + duel.id());
        } else {
            minecraft.gui.setScreen(new ActiveDuelControls(current, true));
        }
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var current = Session.COMBAT.currentDuel();
        boolean known = current != null && duel.id().equals(current.id());
        String status = known ? "Tiempo restante · " + current.remaining() + " s" : "Estado pendiente de Paper";
        int tone = confirmation || known && current.remaining() <= 15 ? 0xFFF08D8D : UiKit.ACCENT_LIGHT;
        int x = left + 12;
        int right = left + panelWidth - 12;
        UiKit.framed(graphics, x, top + 42, right, top + 68, 6,
                UiKit.mix(UiKit.OUTLINE, tone, .38f), UiKit.mix(UiKit.WELL, tone, .10f), UiKit.PANEL_SHADE);
        UiKit.fittedText(graphics, font, status, (x + right) / 2, top + 51, right - x - 12, tone, true);
    }
}
