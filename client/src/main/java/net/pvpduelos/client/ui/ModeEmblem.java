package net.pvpduelos.client.ui;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Icono de modo dibujado con el ítem de Minecraft.
 * El ítem se dibuja a escala entera siempre que cabe, para que el pixel art se vea nítido.
 */
public final class ModeEmblem {
    private static final Map<String, ItemStack> ITEMS = Map.of(
            "mace", new ItemStack(Items.MACE),
            "spear", new ItemStack(Items.DIAMOND_SPEAR),
            "axe", new ItemStack(Items.DIAMOND_AXE),
            "sword", new ItemStack(Items.DIAMOND_SWORD),
            "uhc", new ItemStack(Items.GOLDEN_APPLE),
            "crystal", new ItemStack(Items.END_CRYSTAL));
    private ModeEmblem() {}

    private static final long ANIMATION_STARTED_AT = System.nanoTime();

    private static void animate(GuiGraphicsExtractor g, String command, float k) {
        double t = (System.nanoTime() - ANIMATION_STARTED_AT) / 1_000_000_000.0;
        switch (command) {
            case "mace" -> g.pose().rotate(-.38f * k * (float) Math.max(0d, Math.sin(t * 6f)));
            case "spear" -> {
                float thrust = (float) Math.max(0d, Math.sin(t * 7f));
                g.pose().translate(1.8f * k * thrust, -1.8f * k * thrust);
            }
            case "axe" -> g.pose().rotate(.28f * k * (float) Math.sin(t * 5f));
            case "sword" -> g.pose().rotate(.22f * k * (float) Math.sin(t * 8f));
            case "uhc" -> {
                float hop = (float) Math.abs(Math.sin(t * 4f));
                g.pose().translate(0f, -1.4f * k * hop);
                g.pose().scale(1f + .08f * k * hop, 1f + .08f * k * hop);
            }
            case "crystal" -> {
                g.pose().rotate(.5f * k * (float) Math.sin(t * 3f));
                float pulse = 1f + .07f * k * (float) Math.sin(t * 6f);
                g.pose().scale(pulse, pulse);
            }
            default -> {}
        }
    }

    public static boolean has(String command) {
        return command != null && ITEMS.containsKey(command);
    }

    public static void draw(GuiGraphicsExtractor g, String command, float x, float y, float size) {
        draw(g, command, x, y, size, 1f);
    }

    /** Dibuja un ítem de Minecraft en el cuadro indicado. */
    public static void draw(GuiGraphicsExtractor g, String command, float x, float y, float size, float alpha) {
        draw(g, command, x, y, size, alpha, 0f);
    }

    /**
     * Como {@link #draw}, y con {@code wiggle} &gt; 0 el ítem se mueve como su arma: el mazo golpea, la lanza embiste,
     * el hacha y la espada oscilan, la manzana bota y el cristal gira.
     */
    public static void draw(GuiGraphicsExtractor g, String command, float x, float y, float size, float alpha, float wiggle) {
        if (!has(command) || size < 4 || alpha < .5f) return;
        // Escala entera (1×, 2×, 3×…) si el ítem cabe al menos a 16 px; si no, se reduce a lo que quepa.
        float room = size * .9f;
        float itemScale = room >= 16f ? (float) Math.floor(room / 16f) : room / 16f;
        g.pose().pushMatrix();
        g.pose().translate(Math.round(x + size / 2f), Math.round(y + size / 2f));
        if (wiggle > .01f) animate(g, command, Math.min(1f, wiggle));
        g.pose().scale(itemScale, itemScale);
        g.item(ITEMS.get(command), -8, -8);
        g.pose().popMatrix();
    }
}
