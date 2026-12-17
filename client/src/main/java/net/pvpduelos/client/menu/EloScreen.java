package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.ProfileScreen.ProfileTab;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.RankLadder;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

/**
 * «Mi Elo»: el mejor rango en grande con la cifra contando, el balance total y una tarjeta por modo con su
 * insignia, Elo, progreso hasta la siguiente división y victorias/derrotas.
 */
final class EloScreen extends DuelPanel {
    /** Las cifras usan la fuente de marcador; el resto, la normal. */
    private static final Pattern NUMERIC = Pattern.compile("[0-9 .+-]+");

    private int hoverX;
    private int hoverY;

    EloScreen(Screen parent) {
        super("Mi perfil", "Tu rango y Elo en cada modo", parent);
    }

    @Override
    protected void init() {
        layout(520, Math.clamp(height - 8, 220, 354));
        int inner = panelWidth - 24;
        // Pestañas: este resumen reúne perfil, Elo y rangos; temporada e historial siguen a un clic.
        int tw = (inner - 3 * 5) / 4;
        markTab(action("Resumen", () -> {}, left + 12, top + 42, tw));
        action("Temporada", () -> minecraft.gui.setScreen(new ProfileScreen(this, ProfileTab.SEASON)), left + 12 + (tw + 5), top + 42, tw);
        action("Historial", () -> minecraft.gui.setScreen(new ProfileScreen(this, ProfileTab.HISTORY)), left + 12 + 2 * (tw + 5), top + 42, tw);
        action("Rangos", () -> minecraft.gui.setScreen(new RanksScreen(this)), left + 12 + 3 * (tw + 5), top + 42, tw);
        int footer = top + panelHeight - 24;
        int bw = (inner - 5) / 2;
        action("Atrás", this::onClose, left + 12, footer, bw);
        action("Clasificación", () -> minecraft.gui.setScreen(new FeatureModes(FeatureModes.Feature.LEADERBOARD, this)), left + 17 + bw, footer, bw);
        request("pvpduelos perfil");
    }

    @Override
    String subtitle() {
        if (!Session.eloAvailable) return "El Elo no está disponible en este servidor.";
        return Session.ratings.size() == 0 ? "Cargando tu Elo…" : "Tu rango y Elo en cada modo";
    }

    private JsonObject stats(Mode mode) {
        return Session.ratings.get(mode.command()) instanceof JsonObject o ? o : null;
    }

    private static int intOf(JsonObject o, String key) {
        return o != null && o.has(key) ? o.get(key).getAsInt() : 0;
    }

    private static int colorOf(JsonObject rank, int fallback) {
        return rank != null && rank.has("color") ? 0xFF000000 | (rank.get("color").getAsInt() & 0xFFFFFF) : fallback;
    }

    /** Cifra que sube desde 0 al abrir, escalonada por {@code order}; sin redondear, para el efecto de rodillo. */
    private float counted(int value, int order) {
        if (UiKit.motion(minecraft) <= 0f) return value;
        return value * UiKit.ease((seconds() - .15f - order * .06f) / .9f);
    }

    /** Texto grande con sombra de color. */
    private void big(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color, boolean centered) {
        var label = NUMERIC.matcher(text).matches() ? UiKit.scoreText(text) : UiKit.text(text);
        float w = font.width(label) * scale;
        float left = centered ? x - w / 2f : x;
        g.pose().pushMatrix();
        g.pose().translate(left, y);
        g.pose().scale(scale, scale);
        g.text(font, label, 1, 1, UiKit.alpha(UiKit.mix(color, 0xFF000000, .6f), .8f), false);
        g.text(font, label, 0, 0, color, false);
        g.pose().popMatrix();
    }

    @Override
    void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        hoverX = mouseX;
        hoverY = mouseY;
        int x = left + 12;
        int right = left + panelWidth - 12;
        int y = top + 66;
        int bottom = top + panelHeight - 30;
        if (!Session.eloAvailable || Session.ratings.size() == 0) {
            if (Session.eloAvailable) skeleton(g, x, y, right, 30, 6, 4);
            else statusLine(g, (x + right) / 2, y + 30, right - x, subtitle(), false);
            return;
        }
        float time = seconds();
        float motion = UiKit.motion(minecraft);
        Mode best = null;
        int bestElo = -1;
        int wins = 0;
        int losses = 0;
        int draws = 0;
        for (Mode mode : Mode.ALL) {
            JsonObject st = stats(mode);
            if (st == null) continue;
            wins += intOf(st, "wins");
            losses += intOf(st, "losses");
            draws += intOf(st, "draws");
            if (st.get("rank") instanceof JsonObject && intOf(st, "elo") > bestElo) {
                bestElo = intOf(st, "elo");
                best = mode;
            }
        }
        JsonObject bestRank = best == null ? null : stats(best).getAsJsonObject("rank");
        int accent = colorOf(bestRank, UiKit.ACCENT);
        int heroH = 66;
        UiKit.framed(g, x, y, right, y + heroH, 8, UiKit.mix(UiKit.OUTLINE, accent, .45f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, .12f), UiKit.PANEL_SHADE);
        UiKit.sheen(g, x + 1, y + 1, right - 1, y + heroH / 2, 7, accent, .12f);
        UiKit.cinematicSweep(g, x + 4, y + 3, right - 4, y + heroH - 3, accent, 1, time / .62f, motion * .64f);
        boolean wide = right - x >= 315;
        boolean showRing = wins + losses + draws > 0 && right - x >= 210;
        float badge = right - x >= 165 ? 50f : 30f;
        float bx = x + 10;
        float by = y + (heroH - badge) / 2f;
        float pulse = motion > 0f ? .5f + .5f * (float) Math.sin(time * 2f) : .5f;
        UiKit.glow(g, bx + badge / 2f, by + badge / 2f, badge * (1f + .15f * pulse), UiKit.alpha(accent, .3f + .15f * pulse));
        if (bestRank != null) {
            RankBadge.draw(g, Math.max(0, RankBadge.tierOf(bestRank.get("label").getAsString())), bx, by, badge, time, 0, true);
        } else {
            UiIcon.draw(g, "elo", bx + 9, by + 9, badge - 18);
        }
        int textX = Math.round(bx + badge + 12);
        int textRight = right - (showRing ? wide ? 116 : 64 : 8);
        int usable = Math.max(1, textRight - textX);
        if (bestRank != null) {
            int bestColor = UiKit.mix(UiKit.TEXT_DARK, accent, .35f);
            float scale = Math.min(2.6f, usable / (float) Math.max(1, UiKit.rollingWidth(font, bestElo, 1f) + 16));
            UiKit.rolling(g, font, counted(bestElo, 0), textX, y + 10, scale, bestColor,
                    UiKit.alpha(UiKit.mix(bestColor, 0xFF000000, .6f), .8f));
            int numberW = UiKit.rollingWidth(font, bestElo, scale);
            UiKit.fittedText(g, font, "ELO", textX + numberW + 4, y + 22, usable - numberW - 4,
                    UiKit.alpha(accent, .9f), false);
            UiKit.fittedText(g, font, bestRank.get("label").getAsString() + "  ·  mejor modo: " + best.name(),
                    textX, y + 40, usable, accent, false);
        } else {
            if (usable >= 92) big(g, "Sin rango", textX, y + 14, 2f, UiKit.TEXT_DARK, false);
            else UiKit.fittedText(g, font, "Sin rango", textX, y + 22, usable, UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, "Juega " + Session.calibrationGames + " partidas Ranked en un modo para calibrar.",
                    textX, y + 40, usable, UiKit.TEXT_MUTED, false);
        }
        int total = wins + losses + draws;
        float ringX = right - 34;
        float ringY = y + heroH / 2f;
        float grow = motion > 0f ? UiKit.ease((time - .2f) / .8f) : 1f;
        if (showRing) {
            float w = wins / (float) total * grow;
            float l = losses / (float) total * grow;
            float d = draws / (float) total * grow;
            UiKit.arcs(g, ringX, ringY, 23, 5f, new float[] {0f, w, w + l, w + l + d, 1.0001f},
                    new int[] {0, 0xFF9FD5AC, 0xFFE3A29D, UiKit.ACCENT_LIGHT, UiKit.alpha(UiKit.WELL_EDGE, .95f)});
            UiKit.fittedText(g, font, Math.round(100f * wins / total * grow) + "%", Math.round(ringX), Math.round(ringY) - 8, 34,
                    0xFF9FD5AC, true);
            UiKit.fittedText(g, font, "victorias", Math.round(ringX), Math.round(ringY) + 2, 34, UiKit.TEXT_MUTED, true);
            if (wide) {
                UiKit.fittedText(g, font, wins + " V  " + losses + " D  " + draws + " E", Math.round(ringX) - 64,
                        Math.round(ringY) - 4, 44, UiKit.TEXT_MUTED, true);
            }
        }
        int gridTop = y + heroH + 8;
        int columns = right - x >= 420 ? 3 : 2;
        int rowsCount = (Mode.ALL.length + columns - 1) / columns;
        int gap = 6;
        int cardW = (right - x - (columns - 1) * gap) / columns;
        int cardH = Math.clamp((bottom - gridTop - (rowsCount - 1) * gap) / rowsCount, 30, 58);
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            int cx = x + (i % columns) * (cardW + gap);
            int cy = gridTop + (i / columns) * (cardH + gap);
            if (cy + cardH > bottom + 2) break;
            renderModeCard(g, mode, stats(mode), cx, cy, cardW, cardH, i + 1, time, motion);
        }
    }

    private void renderModeCard(GuiGraphicsExtractor g, Mode mode, JsonObject st, int x, int y, int w, int h, int order,
            float time, float motion) {
        JsonObject rank = st != null && st.get("rank") instanceof JsonObject r ? r : null;
        boolean calibrated = st != null && st.has("calibrated") && st.get("calibrated").getAsBoolean();
        int tint = colorOf(rank, mode.accent());
        boolean over = hoverX >= x && hoverX < x + w && hoverY >= y && hoverY < y + h;
        Hover hover = modeDetails.computeIfAbsent(mode, ignored -> new Hover());
        hover.entered(over);
        int wins = intOf(st, "wins");
        int losses = intOf(st, "losses");
        int draws = intOf(st, "draws");
        long total = (long) wins + losses + draws;
        boolean wantsDetails = over && total > 0 && h >= 42 && w >= 105
                && System.nanoTime() - hover.since() >= 450_000_000L;
        float flip = motion > 0f ? hover.update(wantsDetails) : wantsDetails ? 1f : 0f;
        float appear = motion > 0f ? UiKit.ease((seconds() - .1f - order * .05f) / .4f) : 1f;
        g.pose().pushMatrix();
        g.pose().translate(0, (1f - appear) * 10f - (over ? motion : 0f));
        if (flip > 0f && flip < 1f) {
            float center = x + w / 2f;
            g.pose().translate(center, 0f);
            g.pose().scale(Math.max(.18f, Math.abs(1f - 2f * flip)), 1f);
            g.pose().translate(-center, 0f);
        }
        if (over) UiKit.glow(g, x + w / 2f, y + h / 2f, w * .55f, UiKit.alpha(tint, .18f));
        UiKit.framed(g, x, y, x + w, y + h, 6, UiKit.mix(UiKit.OUTLINE, tint, over ? .7f : rank != null ? .4f : .2f),
                UiKit.mix(UiKit.PANEL_LIGHT, tint, rank != null ? .1f : .03f), UiKit.PANEL_SHADE);
        UiKit.sheen(g, x + 1, y + 1, x + w - 1, y + h / 2, 5, tint, over ? .14f : .07f);
        g.fill(x + 1, y + 5, x + 3, y + h - 5, UiKit.alpha(tint, rank != null ? .9f : .35f));
        ModeEmblem.draw(g, mode.command(), x + 7, y + 5, 16);
        UiKit.fittedText(g, font, mode.name().toUpperCase(Locale.ROOT), x + 27, y + 9, w - 60,
                UiKit.mix(UiKit.TEXT_DARK, tint, .3f), false);
        if (flip >= .5f) {
            String tally = UiKit.score(wins) + " V  ·  " + UiKit.score(losses) + " D  ·  " + UiKit.score(draws) + " E";
            UiKit.fittedText(g, font, tally, x + 8, y + 25, w - 16, UiKit.TEXT_DARK, false);
            if (h >= 51) UiKit.fittedText(g, font, Math.round(wins * 100d / Math.max(1, total)) + "% de victorias",
                    x + 8, y + 37, w - 16, tint, false);
            g.pose().popMatrix();
            return;
        }
        int badge = Math.min(h - 14, 30);
        if (rank != null && badge >= 14) {
            float bx = x + w - badge - 6;
            float by = y + 5;
            UiKit.glow(g, bx + badge / 2f, by + badge / 2f, badge * .9f, UiKit.alpha(tint, over ? .35f : .2f));
            RankBadge.draw(g, Math.max(0, RankBadge.tierOf(rank.get("label").getAsString())), bx, by, badge, time, order, true);
        }
        int elo = intOf(st, "elo");
        if (calibrated && rank != null) {
            float scale = h >= 46 ? 1.9f : 1.4f;
            UiKit.rolling(g, font, counted(elo, order), x + 8, y + 22, scale, UiKit.TEXT_DARK,
                    UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, 0xFF000000, .6f), .8f));
            int numberW = UiKit.rollingWidth(font, elo, scale);
            UiKit.fittedText(g, font, rank.get("label").getAsString(), x + 12 + numberW, y + 22 + Math.round(9 * scale) - 9,
                    w - numberW - badge - 26, tint, false);
            int low = intOf(rank, "minElo");
            int high = intOf(rank, "targetElo");
            if (high > low && h >= 40) {
                float progress = Math.clamp((elo - low) / (float) (high - low), 0f, 1f)
                        * (motion > 0f ? UiKit.ease((seconds() - .3f - order * .05f) / .8f) : 1f);
                int barY = y + h - 7;
                UiKit.round(g, x + 8, barY, x + w - 8, barY + 3, 1, UiKit.WELL_EDGE);
                int end = x + 8 + Math.round((w - 16) * progress);
                if (end > x + 9) {
                    UiKit.roundGradient(g, x + 8, barY, end, barY + 3, 1, UiKit.mix(tint, 0xFFFFFFFF, .3f), tint);
                    UiKit.glow(g, end, barY + 1.5f, 6f, UiKit.alpha(tint, .6f));
                }
                if (h >= 56 && w >= 125 && elo < high && elo < 2500) {
                    String target = high >= 2500 ? " para el máximo" : " para " + RankLadder.labelFor(high);
                    UiKit.fittedText(g, font, "Faltan " + (high - elo) + " Elo" + target,
                            x + 9, barY - 11, w - 18, UiKit.TEXT_MUTED, false);
                }
            }
            if (over) {
                var lines = new ArrayList<Component>(ModeStats.rankTooltip(mode.name(), elo));
                if (total > 0) {
                    lines.add(Component.literal(wins + " victorias · " + losses + " derrotas · " + draws + " empates")
                            .withStyle(style -> style.withColor(UiKit.TEXT_MUTED & 0xFFFFFF)));
                }
                menuTooltip(lines, screenX(hoverX), screenY(hoverY));
            }
        } else {
            int games = Math.clamp(intOf(st, "games"), 0, Session.calibrationGames);
            UiKit.fittedText(g, font, st == null ? "Sin datos" : "Calibrando · " + games + "/" + Session.calibrationGames,
                    x + 8, y + 24, w - 16, UiKit.TEXT_MUTED, false);
            if (h >= 40 && st != null) {
                int pip = Math.min(10, (w - 16) / Math.max(1, Session.calibrationGames) - 3);
                for (int i = 0; i < Session.calibrationGames; i++) {
                    int px = x + 8 + i * (pip + 3);
                    boolean lit = i < games;
                    UiKit.round(g, px, y + h - 9, px + pip, y + h - 5, 1, lit ? tint : UiKit.WELL_EDGE);
                    if (lit && i == games - 1 && motion > 0f) {
                        UiKit.glow(g, px + pip / 2f, y + h - 7, 6f, UiKit.alpha(tint, .4f + .3f * (float) Math.sin(time * 4f)));
                    }
                }
            }
        }
        g.pose().popMatrix();
    }

    private final Map<Mode, Hover> modeDetails = new HashMap<>();
}
