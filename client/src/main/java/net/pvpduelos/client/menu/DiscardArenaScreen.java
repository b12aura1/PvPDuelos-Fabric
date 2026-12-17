package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.UiKit;

final class DiscardArenaScreen extends DuelPanel {
    private final Mode modeAtOpen;

    DiscardArenaScreen(ArenaEditor editor) {
        super("¿Descartar el borrador?", "Arena · " + editor.mode.name(), editor);
        modeAtOpen = Session.editingMode;
    }

    @Override
    protected void init() {
        layout(352, 128);
        int half = (panelWidth - 30) / 2;
        addRenderableWidget(new Card("Seguir editando", null, Items.COMPASS, 0xFF9CD7BD, this::onClose,
                left + 12, top + 97, half, 22));
        addRenderableWidget(new Card("Descartar y salir", null, Items.BARRIER, 0xFFF09785, () -> {
            if (Session.editingMode == modeAtOpen) sendCommand("modmenu cancelar");
            else minecraft.gui.setScreen(null);
        }, left + 18 + half, top + 97, half, 22));
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int center = left + panelWidth / 2;
        UiKit.framed(graphics, left + 12, top + 43, left + panelWidth - 12, top + 88, 6,
                UiKit.mix(UiKit.OUTLINE, 0xFFF09785, .48f), UiKit.mix(UiKit.WELL, 0xFFF09785, .12f), UiKit.PANEL_SHADE);
        UiKit.fittedText(graphics, font, "Se descartan las apariciones y los límites sin publicar.",
                center, top + 52, panelWidth - 38, UiKit.TEXT_DARK, true);
        UiKit.fittedText(graphics, font, "Los bloques que editaste quedan en el mundo.",
                center, top + 70, panelWidth - 38, 0xFFFFC396, true);
    }
}
