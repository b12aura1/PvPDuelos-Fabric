package net.pvpduelos.client.menu;

final class SpectatorControls extends DuelPanel {
    SpectatorControls() {
        super("Espectador", "Control de cámara", null);
    }

    @Override
    protected void init() {
        layout(310, 103);
        int half = (panelWidth - 30) / 2;
        action("Cambiar perspectiva", () -> send("camara"), left + 12, top + 46, half);
        action("Dejar de observar", () -> send("observar salir"), left + 18 + half, top + 46, half);
        action("Volver al duelo", this::onClose, left + 12, top + 76, panelWidth - 24);
    }
}
