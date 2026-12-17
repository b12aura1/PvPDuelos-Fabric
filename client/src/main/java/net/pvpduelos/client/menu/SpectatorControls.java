package net.pvpduelos.client.menu;

import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.UiKit;

final class SpectatorControls extends DuelPanel {
    SpectatorControls() {
        super("Espectador", "Control de cámara", null);
    }

    @Override
    protected void init() {
        layout(338, 125);
        int half = (panelWidth - 30) / 2;
        addRenderableWidget(new Card("Cambiar perspectiva", null, Items.SPYGLASS, 0xFFA5B8ED,
                () -> send("camara"), left + 12, top + 44, half, 34).hero());
        addRenderableWidget(new Card("Dejar de observar", null, Items.OAK_DOOR, 0xFFE8A18E,
                () -> send("observar salir"), left + 18 + half, top + 44, half, 34));
        addRenderableWidget(new Card("Volver al duelo", null, Items.COMPASS, UiKit.ACCENT,
                this::onClose, left + 12, top + 88, panelWidth - 24, 25));
    }
}
