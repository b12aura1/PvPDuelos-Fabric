package net.pvpduelos.client.ui;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Icono de modo: placa del color del modo con el ítem de Minecraft encima.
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
    /** Identificadores precalculados {32 px, 64 px, 128 px} por modo. */
    private static final Map<String, Identifier[]> TEXTURES = new HashMap<>();

    static {
        for (String mode : ITEMS.keySet()) {
            TEXTURES.put(mode, new Identifier[] {
                    Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/modes/" + mode + "_32.png"),
                    Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/modes/" + mode + "_64.png"),
                    Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/modes/" + mode + "_128.png")});
        }
    }

    private ModeEmblem() {}

    private static void animate(GuiGraphics g, String command, float k) {
        float t = (System.nanoTime() % 3_600_000_000_000L) / 1_000_000_000f;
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

    public static void draw(GuiGraphics g, String command, float x, float y, float size) {
        draw(g, command, x, y, size, 1f);
    }

    /** Dibuja placa e ítem con su esquina superior izquierda en (x, y) y lado {@code size}. Con poca opacidad solo la placa. */
    public static void draw(GuiGraphics g, String command, float x, float y, float size, float alpha) {
        draw(g, command, x, y, size, alpha, 0f);
    }

    /**
     * Como {@link #draw}, y con {@code wiggle} &gt; 0 el ítem se mueve como su arma: el mazo golpea, la lanza embiste,
     * el hacha y la espada oscilan, la manzana bota y el cristal gira.
     */
    public static void draw(GuiGraphics g, String command, float x, float y, float size, float alpha, float wiggle) {
        if (!has(command) || size < 4 || alpha <= .02f) return;
        float physical = size * UiKit.guiScale();
        int index = physical > 64 ? 2 : physical > 32 ? 1 : 0;
        int texture = 32 << index;
        Identifier id = TEXTURES.get(command)[index];
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        float scale = size / texture;
        g.pose().scale(scale, scale);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, texture, texture, texture, texture, UiKit.alpha(0xFFFFFFFF, alpha));
        g.pose().popMatrix();
        if (alpha < .99f) return;
        // Escala entera (1×, 2×, 3×…) si el ítem cabe al menos a 16 px; si no, se reduce a lo que quepa.
        float room = size * .78f;
        float itemScale = room >= 16f ? (float) Math.floor(room / 16f) : room / 16f;
        g.pose().pushMatrix();
        g.pose().translate(Math.round(x + size / 2f), Math.round(y + size / 2f));
        if (wiggle > .01f) animate(g, command, Math.min(1f, wiggle));
        g.pose().scale(itemScale, itemScale);
        g.renderItem(ITEMS.get(command), -8, -8);
        g.pose().popMatrix();
    }
}
