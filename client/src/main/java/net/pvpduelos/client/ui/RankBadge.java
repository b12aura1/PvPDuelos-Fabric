package net.pvpduelos.client.ui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;

/** Insignias de rango representadas con ítems de Minecraft. */
public final class RankBadge {
    private static final String[] IDS = {
            "hierro", "bronce", "plata", "oro", "platino", "diamante", "leyenda", "campeon", "gran_maestro"};
    private static final ItemStack[] ICONS = {
            new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.QUARTZ),
            new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.DIAMOND),
            new ItemStack(Items.EMERALD), new ItemStack(Items.NETHER_STAR), new ItemStack(Items.NETHERITE_INGOT)};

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
        String compact = plain.replace("_", "");
        if (compact.length() == 3 && compact.charAt(2) >= '1' && compact.charAt(2) <= '5') {
            if (compact.startsWith("lt")) return 2;
            if (compact.startsWith("ht")) return 3;
        }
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
    public static void draw(GuiGraphicsExtractor g, int tier, float x, float y, float size, float time, int seed, boolean shine) {
        draw(g, tier, x, y, size, time, seed, shine, 1f);
    }

    public static void draw(GuiGraphicsExtractor g, int tier, float x, float y, float size, float time, int seed, boolean shine, float alpha) {
        drawTinted(g, tier, x, y, size, time, seed, shine, UiKit.alpha(0xFFFFFFFF, alpha));
    }

    /** Usa {@code color} para el halo y conserva el aspecto del ítem de Minecraft. */
    public static void drawTinted(GuiGraphicsExtractor g, int tier, float x, float y, float size, float time, int seed, boolean shine, int color) {
        if (tier < 0 || tier >= IDS.length || size < 4 || (color >>> 24) <= 5) return;
        float fade = (color >>> 24) / 255f;
        if ((color & 0xFFFFFF) == 0) {
            UiKit.glowEllipse(g, x + size / 2f, y + size * .62f, size * .46f, size * .33f, UiKit.alpha(color, .65f));
            return;
        }
        float motion = shine ? UiKit.motion(Minecraft.getInstance()) : 0f;
        float phase = (time + seed * .61f) % 4.2f;
        float sweep = Math.clamp(phase / .72f, 0f, 1f);
        float exposure = UiKit.lightPulse(sweep, motion);
        if (size >= 26 || tier >= 5 && size >= 22) {
            int rankColor = (color & 0xFFFFFF) == 0xFFFFFF
                    ? 0xFF000000 | (RankLadder.RANKS.get(Math.min(tier, RankLadder.RANKS.size() - 1)).color() & 0xFFFFFF)
                    : 0xFF000000 | (color & 0xFFFFFF);
            float cx = x + size / 2f;
            float cy = y + size / 2f;
            float pulse = .5f + .5f * (float) Math.sin(time * 2.4f + seed);
            UiKit.glow(g, cx, cy, size * (.78f + .08f * pulse * motion),
                    UiKit.alpha(rankColor, (.16f + .10f * pulse * motion + .12f * exposure) * fade));
            if (tier >= 5 && motion > 0f && ClientSettings.particles()
                    && ClientSettings.quality() != ClientSettings.Quality.LOW) {
                int sparks = ClientSettings.extraEffects() ? 4 : 2;
                for (int i = 0; i < sparks; i++) {
                    double a = time * (.9f + i * .07f) + i * Math.PI * 2 / sparks;
                    float r = size * (.58f + .06f * (float) Math.sin(time * 1.7f + i));
                    float px = cx + (float) Math.cos(a) * r;
                    float py = cy + (float) Math.sin(a) * r * .55f;
                    float twinkle = .46f + .39f * (float) Math.sin(time * 3.6f + i * 1.9f);
                    UiParticles.mote(g, px, py, 1.2f, rankColor, twinkle * fade * motion);
                }
            }
        }
        if (fade >= .5f) UiIcon.drawItem(g, ICONS[tier], x, y, size);
    }

    /** Marcas de división (1 a 3 rombos pequeños) centradas en cx. */
    public static void pips(GuiGraphicsExtractor g, int level, int cx, int y, int color) {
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
