package net.pvpduelos.client.ui;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;

/**
 * Iconos de la interfaz con ítems de Minecraft (decisión del usuario: los iconos dibujados parecían genéricos).
 * El ítem se dibuja a escala entera siempre que cabe, para que el pixel art se vea nítido.
 */
public final class UiIcon {
    private static final Map<String, ItemStack> ITEMS = Map.ofEntries(
            Map.entry("play", new ItemStack(Items.DIAMOND_SWORD)),
            Map.entry("kit", new ItemStack(Items.ENDER_CHEST)),
            Map.entry("settings", new ItemStack(Items.COMPARATOR)),
            Map.entry("party", new ItemStack(Items.BANNER.white())),
            Map.entry("podium", new ItemStack(Items.NETHER_STAR)),
            Map.entry("ranked", new ItemStack(Items.GOLDEN_SWORD)),
            Map.entry("unranked", new ItemStack(Items.IRON_SWORD)),
            Map.entry("ranks", new ItemStack(Items.NETHER_STAR)),
            Map.entry("elo", new ItemStack(Items.EXPERIENCE_BOTTLE)),
            Map.entry("last_duel", new ItemStack(Items.CLOCK)),
            Map.entry("challenges", new ItemStack(Items.TARGET)),
            Map.entry("observe", new ItemStack(Items.SPYGLASS)),
            Map.entry("streak", new ItemStack(Items.BLAZE_POWDER)),
            Map.entry("crown", new ItemStack(Items.GOLDEN_HELMET)));

    private UiIcon() {}

    /**
     * Dibuja el icono {@code name} centrado en el cuadro (x, y, size). Los ítems no admiten transparencia: con
     * {@code alpha} por debajo de 0,5 (fundidos) no se dibuja.
     */
    public static void draw(GuiGraphicsExtractor g, String name, float x, float y, float size, float alpha) {
        ItemStack item = name == null ? null : ITEMS.get(name);
        if (item == null || size < 4 || alpha < .5f) return;
        if (size >= 22 && ClientSettings.quality() != ClientSettings.Quality.LOW) {
            UiKit.glowEllipse(g, x + size * .53f, y + size * .74f, size * .52f, size * .36f,
                    UiKit.alpha(0xFF000000, .44f * alpha));
        }
        drawItem(g, item, x, y, size);
    }

    public static void draw(GuiGraphicsExtractor g, String name, float x, float y, float size) {
        draw(g, name, x, y, size, 1f);
    }

    /** Ítem centrado en el cuadro, a 1×, 2×, 3×… si cabe al menos a 16 px; si no, reducido a lo que quepa. */
    static void drawItem(GuiGraphicsExtractor g, ItemStack item, float x, float y, float size) {
        float scale = size >= 16f ? (float) Math.floor(size / 16f) : size / 16f;
        g.pose().pushMatrix();
        g.pose().translate(Math.round(x + size / 2f), Math.round(y + size / 2f));
        g.pose().scale(scale, scale);
        g.item(item, -8, -8);
        g.pose().popMatrix();
    }
}
