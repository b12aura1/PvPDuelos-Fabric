package net.pvpduelos.client.ui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.pvpduelos.client.ClientSettings;

/**
 * Insignias de rango dibujadas para PvPDuelos. Cada textura es una tira de
 * 8 fotogramas: el 0 en reposo y del 1 al 7 un brillo diagonal que se reproduce cada pocos segundos.
 */
public final class RankBadge {
    private static final String[] IDS = {
            "hierro", "bronce", "plata", "oro", "platino", "diamante", "leyenda", "campeon", "gran_maestro"};
    private static final int FRAMES = 8;
    private static final int[] SIZES = {16, 32, 64, 128, 256};
    /** Identificadores precalculados [rango][tamaño] para no crear cadenas ni objetos en cada fotograma. */
    private static final Identifier[][] TEXTURES = new Identifier[IDS.length][SIZES.length];

    static {
        for (int tier = 0; tier < IDS.length; tier++) {
            for (int size = 0; size < SIZES.length; size++) {
                TEXTURES[tier][size] = Identifier.fromNamespaceAndPath("pvpduelos",
                        "textures/gui/ranks/" + IDS[tier] + "_" + SIZES[size] + ".png");
            }
        }
    }

    private RankBadge() {}

    public static int tiers() {
        return IDS.length;
    }

    /** Índice de rango (0 = Hierro … 8 = Gran Maestro) a partir de un texto como «Platino II»; −1 si no se reconoce. */
    private static final Map<String, Integer> TIER_CACHE = new ConcurrentHashMap<>();

    public static int tierOf(String label) {
        if (label == null) return -1;
        // Las etiquetas son pocas y se repiten cada fotograma: se resuelven una vez.
        if (TIER_CACHE.size() > 256) TIER_CACHE.clear();
        return TIER_CACHE.computeIfAbsent(label, RankBadge::resolveTier);
    }

    private static int resolveTier(String label) {
        String plain = Normalizer.normalize(label, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replace(' ', '_');
        for (int i = IDS.length - 1; i >= 0; i--) {
            if (plain.equals(IDS[i]) || plain.startsWith(IDS[i] + "_")) return i;
        }
        return -1;
    }

    /** Índice de rango para un Elo según la escalera de serie. */
    public static int tierOfElo(int elo) {
        var ranks = RankLadder.RANKS;
        for (int i = ranks.size() - 1; i > 0; i--) {
            if (elo >= ranks.get(i).first()) return i;
        }
        return 0;
    }

    /** División 1..3 a partir de «… I», «… II» o «… III»; 0 si no tiene. */
    public static int levelOf(String label) {
        if (label == null) return 0;
        String trimmed = label.strip().toUpperCase(Locale.ROOT);
        return switch (trimmed.substring(trimmed.lastIndexOf(' ') + 1)) {
            case "III", "3" -> 3;
            case "II", "2" -> 2;
            case "I", "1" -> 1;
            default -> 0;
        };
    }

    /**
     * Dibuja la insignia {@code tier} con su esquina superior izquierda en (x, y) y lado {@code size}.
     * {@code seed} desfasa el brillo para que varias insignias no brillen a la vez.
     */
    public static void draw(GuiGraphics g, int tier, float x, float y, float size, float time, int seed, boolean shine) {
        draw(g, tier, x, y, size, time, seed, shine, 1f);
    }

    public static void draw(GuiGraphics g, int tier, float x, float y, float size, float time, int seed, boolean shine, float alpha) {
        drawTinted(g, tier, x, y, size, time, seed, shine, UiKit.alpha(0xFFFFFFFF, alpha));
    }

    /** Como {@link #draw} pero multiplicando por {@code color} (ARGB): sirve para siluetas oscuras o fundidos. */
    public static void drawTinted(GuiGraphics g, int tier, float x, float y, float size, float time, int seed, boolean shine, int color) {
        if (tier < 0 || tier >= IDS.length || size < 4 || (color >>> 24) <= 5) return;
        // Textura según los píxeles reales que ocupará en pantalla, para que nunca se agrande una pequeña.
        float physical = size * UiKit.guiScale();
        int sizeIndex = SIZES.length - 1;
        for (int i = 0; i < SIZES.length; i++) {
            if (SIZES[i] >= physical) {
                sizeIndex = i;
                break;
            }
        }
        int texture = SIZES[sizeIndex];
        float motion = UiKit.motion(Minecraft.getInstance());
        float phase = (time + seed * .61f) % 4.2f;
        float sweep = Math.clamp(phase / .72f, 0f, 1f);
        float exposure = shine ? UiKit.lightPulse(sweep, motion) : 0f;
        int frame = 1 + Math.round(sweep * (FRAMES - 2));
        Identifier id = TEXTURES[tier][sizeIndex];
        // Halo en presentación grande, o desde Diamante en las insignias principales.
        if ((size >= 26 || tier >= 5 && size >= 22) && (color & 0xFFFFFF) == 0xFFFFFF) {
            float fade = ((color >>> 24) & 0xFF) / 255f;
            int rankColor = 0xFF000000 | (RankLadder.RANKS.get(Math.min(tier, RankLadder.RANKS.size() - 1)).color() & 0xFFFFFF);
            float cx = x + size / 2f;
            float cy = y + size / 2f;
            float pulse = .5f + .5f * (float) Math.sin(time * 2.4f + seed);
            UiKit.glow(g, cx, cy, size * (.78f + .08f * pulse * motion),
                    UiKit.alpha(rankColor, (.16f + .10f * pulse * motion + .12f * exposure) * fade));
            if (tier >= 5 && motion > 0f && ClientSettings.particles()
                    && ClientSettings.quality() != ClientSettings.Quality.LOW) {
                int sparks = (ClientSettings.extraEffects() ? 3 : 2) + tier - 5;
                for (int i = 0; i < sparks; i++) {
                    double a = time * (.9f + i * .07f) + i * Math.PI * 2 / sparks;
                    float r = size * (.58f + .06f * (float) Math.sin(time * 1.7f + i));
                    int px = Math.round(cx + (float) Math.cos(a) * r);
                    int py = Math.round(cy + (float) Math.sin(a) * r * .55f);
                    float twinkle = .5f + .5f * (float) Math.sin(time * 6f + i * 1.9f);
                    int c = UiKit.alpha(UiKit.mix(rankColor, 0xFFFFFFFF, .5f), (.4f + .6f * twinkle) * fade);
                    g.fill(px, py, px + 1 + (i % 2), py + 1 + (i % 2), c);
                }
            }
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        float scale = size / texture;
        g.pose().scale(scale, scale);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, texture, texture, texture, texture * FRAMES, color);
        if (exposure > .035f) {
            g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, frame * texture,
                    texture, texture, texture, texture * FRAMES, UiKit.alpha(color, exposure));
        }
        g.pose().popMatrix();
    }

    /** Marcas de división (1 a 3 rombos pequeños) centradas en cx. */
    public static void pips(GuiGraphics g, int level, int cx, int y, int color) {
        if (level <= 0) return;
        int spacing = 5;
        int start = cx - (level - 1) * spacing / 2;
        for (int i = 0; i < level; i++) {
            int px = start + i * spacing;
            g.fill(px - 1, y - 2, px + 1, y + 2, color);
            g.fill(px - 2, y - 1, px + 2, y + 1, color);
        }
    }
}
