package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.UiKit;

/** Ajustes propios del mod: volumen de interfaz, partículas, fondo, avisos y animaciones. */
final class SettingsScreen extends DuelPanel {
    private int previewY;
    private long previewAt;
    SettingsScreen(Screen parent) {
        super("Ajustes", "Personaliza PvPDuelos a tu gusto y a tu equipo", parent);
    }

    @Override
    protected void init() {
        int row = height >= 250 ? 30 : 22;
        int gap = 5;
        layout(380, 101 + 6 * (row + gap) + 6);
        int x = left + 12;
        int w = panelWidth - 24;
        int y = top + 42;
        addRenderableWidget(new Card("Sonidos de interfaz", () -> ClientSettings.volumePercent() == 0
                ? "Silenciados" : "Volumen " + ClientSettings.volumePercent() + " %", Items.NOTE_BLOCK, 0xFF8FD3A8,
                ClientSettings::cycleVolume, x, y, w, row));
        y += row + gap;
        addRenderableWidget(new Card("Animaciones", () -> ClientSettings.motion().label
                + "  ·  También respeta «Efectos de pantalla»", Items.FEATHER, 0xFF86AAFF,
                () -> preview(ClientSettings::cycleMotion), x, y, w, row));
        y += row + gap;
        addRenderableWidget(new Card("Partículas", () -> onOff(ClientSettings.particles())
                + "  ·  Chispas, confeti y polvo de los menús", Items.FIREWORK_STAR, 0xFFFFCF65,
                () -> preview(ClientSettings::toggleParticles), x, y, w, row));
        y += row + gap;
        addRenderableWidget(new Card("Fondo animado", () -> onOff(ClientSettings.ambient())
                + "  ·  Luces de color detrás de los menús", Items.PAINTING, 0xFFE5A5FF,
                () -> preview(ClientSettings::toggleAmbient), x, y, w, row));
        y += row + gap;
        addRenderableWidget(new Card("Notificaciones", () -> onOff(ClientSettings.notices())
                + "  ·  Avisos de invitaciones y retos", Items.BELL, 0xFFF08A8A,
                ClientSettings::toggleNotices, x, y, w, row));
        y += row + gap;
        addRenderableWidget(new Card("Calidad de efectos",
                () -> ClientSettings.quality().label,
                Items.SPYGLASS, 0xFFABC0C9, () -> preview(ClientSettings::cycleQuality), x, y, w, row));
        previewY = y + row + gap;
        action("Atrás", this::onClose, left + 12, top + panelHeight - 24, panelWidth - 24);
    }

    private void preview(Runnable change) {
        change.run();
        previewAt = System.nanoTime();
        UI_FX.ring(left + panelWidth / 2f, previewY + 10f, accent(), 24, 70f, UiKit.motion(minecraft));
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int x = left + 12;
        int right = left + panelWidth - 12;
        int middle = (x + right) / 2;
        UiKit.framed(graphics, x, previewY, right, previewY + 21, 5, UiKit.WELL_EDGE, UiKit.WELL, UiKit.PANEL_SHADE);
        float phase = (System.nanoTime() - previewAt) / 650_000_000f;
        float pulse = UiKit.lightPulse(phase, UiKit.motion(minecraft));
        if (pulse > 0f) {
            UiKit.glowEllipse(graphics, middle, previewY + 10f, 20f + 35f * UiKit.ease(phase), 11f,
                    UiKit.alpha(accent(), .66f * pulse));
        }
        UiKit.fittedText(graphics, font, "Vista previa · " + ClientSettings.quality().label,
                middle, previewY + 6, right - x - 12, UiKit.TEXT_MUTED, true);
    }

    private static String onOff(boolean value) {
        return value ? "Activadas" : "Desactivadas";
    }
}
