package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.menu.Session.RestoreStatus;
import net.pvpduelos.client.ui.UiKit;

final class RecoveryScreen extends DuelPanel {
    private final ItemStack recoveryIcon = new ItemStack(Items.RECOVERY_COMPASS);
    private Button lobby;

    RecoveryScreen() {
        super("Regreso del duelo", "", null);
    }

    @Override
    protected void init() {
        layout(340, 119);
        int half = (panelWidth - 30) / 2;
        action("Volver al juego", this::onClose, left + 12, top + 92, half);
        lobby = action("Ir al lobby", () -> {
            if (Session.restoreStatus == RestoreStatus.NONE) minecraft.setScreen(new LobbyScreen());
        }, left + 18 + half, top + 92, half);
        lobby.active = Session.restoreStatus == RestoreStatus.NONE;
    }

    @Override
    String subtitle() {
        return switch (Session.restoreStatus) {
            case RETRYING -> "El regreso está pendiente";
            case NEEDS_ATTENTION -> "La recuperación requiere atención";
            case NONE -> "Puedes volver a buscar una partida";
        };
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        lobby.active = Session.restoreStatus == RestoreStatus.NONE;
        int center = left + panelWidth / 2;
        int iconY = top + 47;
        UiKit.well(graphics, center - 12, iconY - 4, center + 12, iconY + 20, 6);
        graphics.renderItem(recoveryIcon, center - 8, iconY);
        String message = switch (Session.restoreStatus) {
            case RETRYING -> "Inventario respaldado. Paper reintentará el regreso.";
            case NEEDS_ATTENTION -> "El respaldo sigue guardado. Avisa a un operador.";
            case NONE -> "Paper liberó el estado de recuperación.";
        };
        UiKit.fittedText(graphics, font, message, center, top + 74, panelWidth - 26, UiKit.TEXT_DARK, true);
    }
}
