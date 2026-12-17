package net.pvpduelos.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Superficie de las tarjetas que se dibujan sobre el mundo. */
public final class HudBanner {
    private HudBanner() {}

    public static void frame(GuiGraphicsExtractor g, int x, int y, int right, int bottom, int accent,
                             float phase, float motion, int direction) {
        UiKit.shadow(g, x, y, right, bottom, 8);
        UiKit.framed(g, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .43f),
                UiKit.mix(0xFA17191F, accent, .085f), 0xFA090B0F);
        UiKit.fadeLine(g, x + 8, right - 8, y + 1, UiKit.alpha(accent, .48f), .36f, .42f);
        UiKit.cinematicSweep(g, x + 3, y + 3, right - 3, bottom - 3, accent, direction, phase, .48f * motion);
    }
}
