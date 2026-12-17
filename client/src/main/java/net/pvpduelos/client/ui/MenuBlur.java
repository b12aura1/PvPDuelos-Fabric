package net.pvpduelos.client.ui;

import net.minecraft.client.Minecraft;

/** Supplies the current screen's radius before the renderer uploads its frame settings. */
public interface MenuBlur {
    float blurFactor();

    public static int scale(int radius) {
        if (!(Minecraft.getInstance().gui.screen() instanceof MenuBlur screen)) return radius;
        return Math.round(radius * Math.clamp(screen.blurFactor(), 0f, 1f));
    }
}
