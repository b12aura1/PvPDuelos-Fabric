package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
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
            if (Session.restoreStatus == RestoreStatus.NONE) minecraft.gui.setScreen(new LobbyScreen());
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
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        RestoreStatus status = Session.restoreStatus;
        lobby.active = status == RestoreStatus.NONE;
        int center = left + panelWidth / 2;
        int iconY = top + 47;
        int tone = switch (status) {
            case RETRYING -> 0xFFF2C57F;
            case NEEDS_ATTENTION -> 0xFFF59A99;
            case NONE -> 0xFF9BDCB2;
        };
        float motion = UiKit.motion(minecraft);
        float pulse = status == RestoreStatus.RETRYING ? UiKit.lightPulse(seconds() % 1.5f / 1.5f, motion) : 0f;
        UiKit.glowEllipse(graphics, center, iconY + 8, 25, 16, UiKit.alpha(tone, .15f + .22f * pulse));
        UiKit.framed(graphics, center - 13, iconY - 5, center + 13, iconY + 21, 7,
                UiKit.mix(UiKit.OUTLINE, tone, .50f), UiKit.mix(UiKit.WELL, tone, .14f), UiKit.WELL);
        graphics.item(recoveryIcon, center - 8, iconY);
        int reach = Math.min(48, Math.max(0, (panelWidth - 58) / 2));
        UiKit.fadeLine(graphics, center - 17 - reach, center - 17, iconY + 8, tone, 1f, .1f);
        UiKit.fadeLine(graphics, center + 17, center + 17 + reach, iconY + 8, tone, .1f, 1f);
        String message = switch (status) {
            case RETRYING -> "Inventario respaldado. Paper reintentará el regreso.";
            case NEEDS_ATTENTION -> "El respaldo sigue guardado. Avisa a un operador.";
            case NONE -> "Paper liberó el estado de recuperación.";
        };
        UiKit.fittedText(graphics, font, message, center, top + 74, panelWidth - 26, UiKit.TEXT_DARK, true);
    }
}
