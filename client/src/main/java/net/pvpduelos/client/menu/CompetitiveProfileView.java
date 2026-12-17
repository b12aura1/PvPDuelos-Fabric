package net.pvpduelos.client.menu;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.UiKit;

/** Composición del perfil de una modalidad con los datos del diálogo de TryPvP. */
final class CompetitiveProfileView {
    private static final Pattern PROMOTION = Pattern.compile("(?iu)^a\\s+([LH]T[1-5])[\\s·:–-]*(.*)$");
    private static final Pattern WINS = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*/\\s*(\\d{1,2})(?!\\d)");
    private final PracticeTiers.Profile tier;
    private final String series;
    private final String margin;
    private final String promotion;
    private final String requirement;
    private final int wins;
    private final int requiredWins;

    CompetitiveProfileView(PracticeTiers.Profile tier, List<String> values) {
        this.tier = tier;
        series = value(values, "Series");
        margin = value(values, "Margen de descenso");
        String rawPromotion = value(values, "Ascenso");
        var nextTier = PROMOTION.matcher(rawPromotion);
        boolean parsed = nextTier.matches();
        promotion = parsed ? nextTier.group(1).toUpperCase(Locale.ROOT) : rawPromotion;
        requirement = parsed ? nextTier.group(2).strip() : "";
        var tally = WINS.matcher(requirement);
        boolean hasTally = tally.find();
        wins = hasTally ? Integer.parseInt(tally.group(1)) : 0;
        requiredWins = hasTally ? Integer.parseInt(tally.group(2)) : 0;
    }

    private static String value(List<String> rows, String prefix) {
        return rows.stream().filter(row -> row.regionMatches(true, 0, prefix, 0, prefix.length()))
                .findFirst().map(row -> row.substring(prefix.length()).replaceFirst("^[\\s·:]+", "").strip())
                .orElse("");
    }

    int rankHeight() {
        return tier.progress() == null ? 49 : 65;
    }

    int metricsHeight() {
        int totals = series.isBlank() && margin.isBlank() ? 0 : 33;
        return totals + (promotion.isBlank() ? 0 : (totals > 0 ? 5 : 0) + (requirement.isBlank() ? 28 : 39));
    }

    void rank(GuiGraphicsExtractor g, Minecraft client, int x, int y, int right, boolean portraitVisible, float time) {
        int accent = tier.color();
        int bottom = y + rankHeight();
        UiKit.framed(g, x, y, right, bottom, 9, UiKit.mix(UiKit.OUTLINE, accent, .42f),
                UiKit.mix(0xFF151820, accent, .10f), UiKit.PANEL_SHADE);
        float motion = UiKit.motion(client);
        UiKit.cinematicSweep(g, x + 4, y + 3, right - 4, bottom - 4, accent, 1, time / .72f, .45f * motion);
        UiKit.fadeLine(g, x + 9, right - 9, y + 1, UiKit.alpha(accent, .62f), .20f, .54f);

        int labelX = x + 12;
        if (tier.badge() >= 0 && right - x >= 129) {
            UiKit.well(g, x + 10, y + 9, x + 41, y + 40, 6);
            g.pose().pushMatrix();
            float entry = UiKit.menuOffset(time / .52f, UiKit.menuMotion(client));
            UiKit.scaleAround(g, x + 25.5f, y + 24.5f, 1f - .38f * entry);
            Hover.animateIcon(g, x + 25.5f, y + 24.5f, time / .65f, UiKit.menuMotion(client), -1f);
            RankBadge.drawTinted(g, tier.badge(), x + 15, y + 14, 21f, time, 0, motion > 0f, accent);
            g.pose().popMatrix();
            labelX = x + 49;
        }
        int limit = right - 11;
        if (!portraitVisible && client.player != null && right - labelX >= 99) {
            UiKit.well(g, right - 38, y + 10, right - 10, y + 38, 5);
            PlayerFaceExtractor.extractRenderState(g, client.player.getSkin(), right - 34, y + 14, 20);
            limit = right - 46;
        }
        UiKit.fittedText(g, client.font, tier.mode(), labelX, y + 10, limit - labelX, UiKit.TEXT_MUTED, false);
        large(g, client.font, tier.tier(), labelX, y + 23, limit - labelX, accent, 1.77f);

        Integer progress = tier.progress();
        if (progress == null) return;
        String percentage = progress + " %";
        int from = x + 12;
        int to = right - 12;
        int percentageWidth = UiKit.width(client.font, percentage);
        UiKit.fittedText(g, client.font, "Progreso de rango", from, y + 45, to - from - percentageWidth - 7,
                UiKit.TEXT_MUTED, false);
        UiKit.fittedText(g, client.font, percentage, to - percentageWidth, y + 45, percentageWidth, accent, false);
        float share = progress / 100f * (1f - (1f - UiKit.settle(time / .66f)) * motion);
        int fill = from + Math.round((to - from) * Math.clamp(share, 0f, 1f));
        UiKit.round(g, from, y + 57, to, y + 61, 2, UiKit.WELL_EDGE);
        if (fill > from) UiKit.roundGradient(g, from, y + 57, fill, y + 61, 2,
                UiKit.mix(UiKit.TEXT_DARK, accent, .30f), accent);
        if (fill > from + 1 && motion > 0f && time < .82f) {
            float light = UiKit.lightPulse(time / .82f, motion);
            UiKit.glowEllipse(g, fill - 1f, y + 59, 8f, 4f, UiKit.alpha(accent, light * .76f));
        }
    }

    void metrics(GuiGraphicsExtractor g, Font font, int x, int y, int right, float time, float motion) {
        boolean hasSeries = !series.isBlank();
        boolean hasMargin = !margin.isBlank();
        int accent = tier.color();
        if (hasSeries || hasMargin) {
            UiKit.framed(g, x, y, right, y + 33, 6, UiKit.WELL_EDGE, 0xFF171B22, UiKit.PANEL_SHADE);
            int center = (x + right) / 2;
            if (hasSeries && hasMargin) {
                total(g, font, "Series", series, x + 11, y, center - x - 19, accent);
                total(g, font, "Margen de descenso", margin, center + 10, y, right - center - 20, accent);
                g.fill(center, y + 7, center + 1, y + 26, UiKit.WELL_EDGE);
            } else {
                total(g, font, hasSeries ? "Series" : "Margen de descenso", hasSeries ? series : margin,
                        x + 11, y, right - x - 22, accent);
            }
            y += 38;
        }
        if (promotion.isBlank()) return;
        int height = requirement.isBlank() ? 28 : 39;
        UiKit.framed(g, x, y, right, y + height, 6, UiKit.mix(UiKit.WELL_EDGE, accent, .25f),
                UiKit.mix(0xFF171B22, accent, .06f), UiKit.PANEL_SHADE);
        int left = x + 11;
        int end = right - 11;
        int tag = Math.min(end - left, UiKit.width(font, promotion));
        UiKit.fittedText(g, font, "Ascenso a", left, y + 6, end - left - tag - 8, UiKit.TEXT_MUTED, false);
        UiKit.fittedText(g, font, promotion, end - tag, y + 6, tag, accent, false);
        if (!requirement.isBlank()) {
            UiKit.fittedText(g, font, requirement, left, y + 18, end - left, UiKit.TEXT_DARK, false);
        }
        if (requiredWins <= 0 || requiredWins > 12) return;
        int span = end - left;
        for (int i = 0; i < requiredWins; i++) {
            int from = left + i * span / requiredWins;
            int to = left + (i + 1) * span / requiredWins - 3;
            if (to <= from) continue;
            UiKit.round(g, from, y + 32, to, y + 35, 1, UiKit.WELL_EDGE);
            if (i < wins) {
                float amount = 1f - (1f - UiKit.settle((time - i * .05f) / .52f)) * motion;
                int fill = from + Math.round((to - from) * amount);
                if (fill > from) UiKit.round(g, from, y + 32, fill, y + 35, 1, accent);
            }
        }
    }

    private static void total(GuiGraphicsExtractor g, Font font, String label, String value, int x, int y,
                              int width, int accent) {
        UiKit.fittedText(g, font, label, x, y + 6, width, UiKit.TEXT_MUTED, false);
        large(g, font, value, x, y + 18, width, accent, 1.24f);
    }

    private static void large(GuiGraphicsExtractor g, Font font, String label, int x, int y, int width,
                              int color, float scale) {
        if (width <= 0) return;
        var text = UiKit.text(label);
        float fit = Math.min(scale, width / (float) Math.max(1, font.width(text)));
        g.pose().pushMatrix();
        UiKit.scaleAround(g, x, y, fit);
        g.text(font, text, x, y, color, false);
        g.pose().popMatrix();
    }
}
