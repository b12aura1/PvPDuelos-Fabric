package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.menu.Session.HistoryRow;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

final class ProfileScreen extends DuelPanel {
    enum ProfileTab {
        MODES("Resumen", "Rango y Elo por modo"),
        HISTORY("Historial", "Partidas recientes"),
        SEASON("Temporada", "Resultados de la temporada");

        final String label;
        final String subtitle;

        ProfileTab(String label, String subtitle) {
            this.label = label;
            this.subtitle = subtitle;
        }
    }

    enum SeasonCategory {
        RANKED("Ranked", "modes"),
        UNRANKED("Unranked", "unrankedModes"),
        TEAM("2v2", "teamModes"),
        DUO("Mi dúo", "duoModes");

        final String label;
        final String key;

        SeasonCategory(String label, String key) {
            this.label = label;
            this.key = key;
        }

        boolean available() {
            return Session.seasonStats != null && Session.seasonStats.has(key);
        }
    }

    private static final int HISTORY_CARD_HEIGHT = 29;
    private static final int HISTORY_GAP = 5;

    private final ProfileTab view;
    private int cardHeight;
    private int page;
    private Button previous;
    private Button next;
    final boolean duoOnly;
    private SeasonCategory seasonCategory;
    private final Map<SeasonCategory, Button> seasonButtons = new EnumMap<>(SeasonCategory.class);
    private long historyRequestedAt;
    private final Map<Mode, ItemStack> icons = new HashMap<>();
    private final Map<Mode, ProgressMotion> progressBars = new HashMap<>();
    private int hoverX;
    private int hoverY;
    /** Escenario con la skin a la izquierda (solo vista Modos en pantallas anchas). */
    private int stageWidth;
    private Portrait portrait;
    private final SkinStage skin = new SkinStage();

    @Override
    SkinStage stage() {
        return stageWidth > 0 && portrait != null ? skin : null;
    }

    @Override
    int[] stageArea() {
        return stageWidth > 0 ? new int[] {left + 12, top + 67, left + 12 + stageWidth - 8, top + panelHeight - 28} : null;
    }

    /** Modo con más Elo entre los calibrados, o null. */
    private Mode bestMode() {
        Mode best = null;
        int bestElo = -1;
        for (Mode mode : Mode.ALL) {
            if (!(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !(stats.get("rank") instanceof JsonObject)
                    || !stats.has("elo")) continue;
            int elo = stats.get("elo").getAsInt();
            if (elo > bestElo) {
                bestElo = elo;
                best = mode;
            }
        }
        return best;
    }

    private static int rankColor(JsonObject rank, int fallback) {
        return rank != null && rank.has("color") ? 0xFF000000 | (rank.get("color").getAsInt() & 0xFFFFFF) : fallback;
    }

    /** Skin del jugador sobre un pedestal del color de su mejor rango, con el objeto de ese modo en la mano. */
    private final Hover rankShine = new Hover();

    private void renderProfileStage(GuiGraphics g, int x, int y, int right, int bottom) {
        Mode best = bestMode();
        JsonObject rank = best != null && Session.ratings.get(best.command()) instanceof JsonObject stats
                && stats.get("rank") instanceof JsonObject r ? r : null;
        int accent = rankColor(rank, UiKit.ACCENT);
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        UiKit.framed(g, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, accent, .4f),
                UiKit.mix(0xFF1D1E23, accent, .06f), UiKit.PANEL);
        UiKit.stageGlow(g, x, y, right, bottom, accent, 1f);
        int middle = (x + right) / 2;
        float beam = motion > 0f ? .8f + .2f * (float) Math.sin(time * 1.3f) : 1f;
        UiKit.beam(g, middle, y + 1, bottom - 30, 30f, accent, .18f * beam, 0f);
        portrait.equip(EquipmentSlot.MAINHAND, best == null ? ItemStack.EMPTY : icons.getOrDefault(best, ItemStack.EMPTY));
        int badgeSpace = rank != null ? 34 : 14;
        int size = Math.min(38, (bottom - y - badgeSpace - 14) / 2);
        float mid = (y + 6 + bottom - badgeSpace) / 2f;
        float feet = mid + size * .96f;
        float yaw = skin.update(motion) + (float) Math.sin(time * .7) * 6f * motion;
        SkinStage.pedestal(g, middle, feet, size * .62f, accent, time, motion, false);
        SkinStage.renderLookingAt(g, x + 4, y + 4, right - 4, bottom - badgeSpace, size, .0625f, portrait, yaw,
                hoverX, hoverY, SkinStage.Stance.IDLE, time);
        SkinStage.pedestal(g, middle, feet, size * .62f, accent, time, motion, true);
        if (rank != null) {
            int tier = RankBadge.tierOf(rank.get("label").getAsString());
            float reveal = motion > 0f ? UiKit.ease((time - .18f) / .36f) : 1f;
            float lift = (1f - reveal) * motion;
            float badge = 24f;
            float badgeY = bottom - 36 + lift * 6f;
            boolean overBadge = hovering(middle - badge / 2f, badgeY, middle + badge / 2f, badgeY + badge);
            rankShine.entered(overBadge);
            if (reveal > .08f) {
                float flare = UiKit.lightPulse((time - .18f) / .55f, motion);
                float hoverFlare = overBadge
                        ? UiKit.lightPulse((System.nanoTime() - rankShine.since()) / 560_000_000f, motion) : 0f;
                UiKit.glowEllipse(g, middle, badgeY + badge / 2f, 23f, 17f,
                        UiKit.alpha(accent, Math.max(flare * .52f, hoverFlare * .64f)));
                float drawSize = badge * (1f - .22f * lift);
                RankBadge.draw(g, Math.max(0, tier), middle - drawSize / 2f,
                        badgeY + (badge - drawSize) / 2f, drawSize,
                        hoverFlare > 0f ? (System.nanoTime() - rankShine.since()) / 1_000_000_000f : time * motion, 0, true);
            }
            if (reveal > .04f) {
                UiKit.fittedText(g, font, rank.get("label").getAsString(), middle, bottom - 11,
                        right - x - 8, UiKit.alpha(accent, reveal), true);
            }
        } else {
            UiKit.fittedText(g, font, "Sin rango aún", middle, bottom - 11, right - x - 8, UiKit.TEXT_MUTED, true);
        }
    }

    private boolean hovering(float x1, float y1, float x2, float y2) {
        return hoverX >= x1 && hoverX < x2 && hoverY >= y1 && hoverY < y2;
    }

    private void tooltip(GuiGraphics graphics, List<Component> lines) {
        if (!lines.isEmpty()) menuTooltip(lines, screenX(hoverX), screenY(hoverY));
    }

    private static Component line(String text, int rgb) {
        return Component.literal(text).withStyle(style -> style.withColor(rgb & 0xFFFFFF));
    }

    private record ProgressMotion(int division, float from, float target, long started) {
        float at(long now) {
            return from + (target - from) * UiKit.ease((now - started) / 470_000_000f);
        }
    }

    ProfileScreen(Screen parent, ProfileTab view) {
        this(parent, view, false);
    }

    ProfileScreen(Screen parent, ProfileTab view, boolean duoOnly) {
        super(duoOnly ? "Mi dúo" : "Mi perfil", view.subtitle, parent);
        this.view = view;
        this.duoOnly = duoOnly;
        this.seasonCategory = duoOnly ? SeasonCategory.DUO : SeasonCategory.RANKED;
    }

    @Override
    protected void init() {
        int rows = width >= 392 ? 2 : 3;
        cardHeight = Math.clamp((height - 126) / rows - 10, 31, 47);
        boolean wide = view == ProfileTab.MODES && !duoOnly && width >= 640 && height >= 230
                && minecraft.level != null && minecraft.player != null;
        stageWidth = wide ? 130 : 0;
        if (wide && portrait == null) portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        layout(490 + stageWidth, Math.min(height - 8, 127 + rows * (cardHeight + 10)));
        int tab = (panelWidth - 36) / 3;
        if (view == ProfileTab.SEASON) {
            if (!duoOnly) {
                var categories = Session.teamChallengesSupported ? List.of(SeasonCategory.RANKED, SeasonCategory.UNRANKED, SeasonCategory.TEAM)
                        : List.of(SeasonCategory.RANKED, SeasonCategory.UNRANKED);
                int count = 2 + categories.size();
                int choice = (panelWidth - 24 - (count - 1) * 5) / count;
                int step = choice + 5;
                action(ProfileTab.MODES.label, () -> tab(ProfileTab.MODES), left + 12, top + 42, choice);
                action(ProfileTab.HISTORY.label, () -> tab(ProfileTab.HISTORY), left + 12 + step, top + 42, choice);
                seasonButtons.clear();
                int slot = 2;
                for (SeasonCategory category : categories) {
                    seasonButtons.put(category, action(category.label, () -> selectSeasonCategory(category),
                            left + 12 + slot * step, top + 42, choice));
                    slot++;
                }
                updateSeasonButtons();
            }
        } else {
            for (ProfileTab choice : ProfileTab.values()) {
                Button button = action(choice.label, () -> tab(choice),
                        left + 12 + (tab + 6) * choice.ordinal(), top + 42, tab);
                if (choice == view) markTab(button);
            }
        }
        int footer = top + panelHeight - 23;
        action("Atrás", this::onClose, left + 12, footer, tab);
        previous = action("Anterior", () -> turnPage(-1), left + 18 + tab, footer, tab);
        next = action("Siguiente", () -> turnPage(1), left + 24 + tab * 2, footer, tab);
        for (Mode mode : Mode.ALL) icons.putIfAbsent(mode, new ItemStack(mode.icon()));
        if (view == ProfileTab.HISTORY) {
            if (historyRequestedAt == 0) loadHistory();
        } else {
            request("pvpduelos perfil");
        }
    }

    private int rowsPerHistoryPage() {
        return Math.max(1, (panelHeight - 95 - chartSpace() + HISTORY_GAP) / (HISTORY_CARD_HEIGHT + HISTORY_GAP));
    }

    private static final int CHART_HEIGHT = 60;

    /** Cambios de Elo de las partidas Ranked 1 contra 1 del historial, de la más antigua a la más reciente. */
    private List<HistoryRow> rankedHistory() {
        if (Session.historyRows == null) return List.of();
        var matches = new ArrayList<HistoryRow>();
        for (HistoryRow row : Session.historyRows) {
            if (row.ranked() && !row.teams() && row.eloDelta() != null) matches.add(row);
        }
        Collections.reverse(matches);
        return matches;
    }

    private int chartSpace() {
        return view == ProfileTab.HISTORY && panelHeight >= 200 && rankedHistory().size() >= 2 ? CHART_HEIGHT + 8 : 0;
    }

    /** Evolución acumulada del Elo en las últimas partidas Ranked: línea con relleno, puntos y total. */
    private void renderEloChart(GuiGraphics g, List<HistoryRow> matches, int x, int y, int right, int height) {
        int n = matches.size();
        int[] cumulative = new int[n + 1];
        for (int i = 0; i < n; i++) cumulative[i + 1] = cumulative[i] + matches.get(i).eloDelta();
        int min = 0;
        int max = 0;
        for (int value : cumulative) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        if (max == min) max = min + 1;
        int change = cumulative[n];
        int color = change >= 0 ? WIN : LOSS;
        UiKit.framed(g, x, y, right, y + height, 6, UiKit.mix(UiKit.WELL_EDGE, color, .25f),
                UiKit.mix(UiKit.WELL, color, .05f), UiKit.PANEL_SHADE);
        String title = "Elo · últimas " + n + " Ranked";
        String total = (change > 0 ? "+" : "") + change;
        int totalWidth = UiKit.width(font, total);
        UiKit.fittedText(g, font, title, x + 8, y + 4, right - x - totalWidth - 24, UiKit.TEXT_MUTED, false);
        g.drawString(font, UiKit.text(total), right - 8 - totalWidth, y + 4, color, false);

        int px1 = x + 10;
        int px2 = right - 10;
        int py1 = y + 17;
        int py2 = y + height - 7;
        if (n == 0 || px2 <= px1 || py2 <= py1) return;
        float spacing = (px2 - px1) / (float) n;
        float[] xs = new float[n + 1];
        float[] ys = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            xs[i] = px1 + spacing * i;
            ys[i] = py2 - (cumulative[i] - min) / (float) (max - min) * (py2 - py1);
        }
        int zero = Math.round(py2 - (0 - min) / (float) (max - min) * (py2 - py1));
        for (int dx = px1; dx < px2; dx += 5) g.fill(dx, zero, Math.min(px2, dx + 2), zero + 1, UiKit.alpha(UiKit.TEXT_MUTED, .25f));

        float reveal = growth(0);
        float motion = UiKit.motion(minecraft);
        float revealX = px1 + (px2 - px1) * reveal;
        int fillEnd = Math.round(revealX);
        for (int column = px1; column < fillEnd; column += 2) {
            float sample = Math.min(revealX, column + 1f);
            int segment = Math.clamp((int) ((sample - px1) / spacing), 0, n - 1);
            float t = (sample - xs[segment]) / spacing;
            int lineY = Math.round(ys[segment] + (ys[segment + 1] - ys[segment]) * Math.clamp(t, 0f, 1f));
            g.fillGradient(column, lineY, Math.min(fillEnd, column + 2), py2 + 1, UiKit.alpha(color, .30f), UiKit.alpha(color, 0f));
        }
        for (int i = 0; i < n; i++) {
            if (xs[i] >= revealX) break;
            float endX = Math.min(xs[i + 1], revealX);
            float t = Math.clamp((endX - xs[i]) / spacing, 0f, 1f);
            float endY = ys[i] + (ys[i + 1] - ys[i]) * t;
            int delta = matches.get(i).eloDelta();
            int segmentColor = delta > 0 ? WIN : delta < 0 ? LOSS : UiKit.TEXT_MUTED;
            UiKit.line(g, xs[i], ys[i], endX, endY, 2, UiKit.mix(segmentColor, 0xFFFFFFFF, .15f));
            if (endX < xs[i + 1] && motion > 0f) {
                UiKit.glow(g, endX, endY, 7f, UiKit.alpha(segmentColor, .52f * motion));
            }
        }
        for (int i = 0; i <= n; i++) {
            if (xs[i] > revealX + .5f) break;
            int delta = i == 0 ? 0 : matches.get(i - 1).eloDelta();
            int pointColor = delta > 0 ? WIN : delta < 0 ? LOSS : UiKit.TEXT_MUTED;
            int cx = Math.round(xs[i]);
            int cy = Math.round(ys[i]);
            g.fill(cx - 2, cy - 2, cx + 3, cy + 3, UiKit.PANEL_SHADE);
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, pointColor);
            if (i > 0 && hovering(cx - 4, cy - 4, cx + 5, cy + 5)) {
                HistoryRow match = matches.get(i - 1);
                UiKit.ring(g, cx + .5f, cy + .5f, 4f, 1f, pointColor);
                tooltip(g, List.of(line(match.mode() + " · " + match.opponent(), UiKit.TEXT_DARK),
                        line((delta > 0 ? "+" : "") + delta + " Elo", delta >= 0 ? WIN : LOSS),
                        line("Acumulado: " + (cumulative[i] > 0 ? "+" : "") + cumulative[i], UiKit.TEXT_MUTED)));
            }
        }
        if (reveal >= 1f && motion > 0f) {
            float pulse = (seconds() % 1.6f) / 1.6f;
            UiKit.ring(g, xs[n] + .5f, ys[n] + .5f, 3f + 5f * pulse, 1f, UiKit.alpha(color, .7f * (1f - pulse)));
            float travel = (seconds() % 3.2f) / 2.2f;
            if (travel < 1f) {
                float pos = travel * n;
                int seg = Math.min(n - 1, (int) pos);
                float f = pos - seg;
                float tx = xs[seg] + (xs[seg + 1] - xs[seg]) * f;
                float ty = ys[seg] + (ys[seg + 1] - ys[seg]) * f;
                float fade = (float) Math.sin(travel * Math.PI);
                UiKit.glow(g, tx, ty, 7f, UiKit.alpha(UiKit.mix(color, 0xFFFFFFFF, .5f), .55f * fade));
            }
        }
    }

    private void loadHistory() {
        Session.historyRows = null;
        historyRequestedAt = System.nanoTime();
        request("pvpduelos historial interfaz");
    }

    private boolean historyTimedOut() {
        return view == ProfileTab.HISTORY && Session.historyRows == null
                && System.nanoTime() - historyRequestedAt >= 3_000_000_000L;
    }

    private int columns() {
        return panelWidth - stageWidth >= 380 ? 3 : 2;
    }

    private int bannerHeight() {
        return view == ProfileTab.MODES && panelHeight >= 256 ? 38 : 0;
    }

    private int modeRows() {
        int reserved = duoOnly ? 72 : 95 + bannerHeight();
        return Math.clamp((panelHeight - reserved + 8) / 39, 1, Mode.ALL.length / columns());
    }

    private int lastPage() {
        if (view == ProfileTab.HISTORY) {
            return Session.historyRows == null ? 0 : Math.max(0, (Session.historyRows.size() - 1) / rowsPerHistoryPage());
        }
        return (Mode.ALL.length - 1) / (columns() * modeRows());
    }

    private void turnPage(int direction) {
        if (direction > 0 && historyTimedOut()) loadHistory();
        else {
            int target = Math.clamp(page + direction, 0, lastPage());
            if (target != page) pageTurned(direction);
            else pageEdge(direction);
            page = target;
        }
    }

    @Override
    boolean paged() { return view != ProfileTab.SEASON; }

    @Override
    void wheelPage(int direction) {
        turnPage(direction);
    }

    @Override
    String subtitle() {
        String title = view == ProfileTab.SEASON && Session.seasonStats != null && Session.seasonStats.has("name")
                ? Session.seasonStats.get("name").getAsString() : super.subtitle();
        if (duoOnly && Session.seasonStats != null && Session.seasonStats.has("duoPartner")) {
            title = "Con " + Session.seasonStats.get("duoPartner").getAsString() + "  ·  " + title;
        }
        if (view == ProfileTab.MODES && bannerHeight() == 0 && minecraft.player != null) {
            title = minecraft.player.getGameProfile().name() + "  ·  Rango y Elo";
        }
        int last = lastPage();
        return last == 0 ? title : title + "  ·  " + (Math.min(page, last) + 1) + "/" + (last + 1);
    }

    private void tab(ProfileTab next) {
        if (next == ProfileTab.MODES) {
            nextDirection = -1;
            minecraft.setScreen(new EloScreen(parent));
        } else if (next != view) {
            nextDirection = next.ordinal() > view.ordinal() ? 1 : -1;
            minecraft.setScreen(new ProfileScreen(parent, next));
        }
    }

    private void selectSeasonCategory(SeasonCategory category) {
        if (category == seasonCategory || !category.available()) return;
        seasonCategory = category;
        page = 0;
        updateSeasonButtons();
    }

    private void updateSeasonButtons() {
        for (var entry : seasonButtons.entrySet()) {
            SeasonCategory category = entry.getKey();
            Button button = entry.getValue();
            button.active = category.available();
            if (category == seasonCategory) markTab(button);
        }
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        hoverX = mouseX;
        hoverY = mouseY;
        int last = lastPage();
        page = Math.min(page, last);
        previous.active = page > 0;
        boolean retry = historyTimedOut();
        next.active = page < last || retry;
        String label = retry ? "Reintentar" : "Siguiente";
        if (!label.equals(next.getMessage().getString())) next.setMessage(Component.literal(label));
        int x = left + 12;
        int right = left + panelWidth - 12;
        int y = top + (duoOnly ? 44 : 67);
        int bottom = top + panelHeight - 28;
        if (view == ProfileTab.HISTORY) {
            renderHistory(graphics, x, y, right, bottom);
            return;
        }
        if (view == ProfileTab.SEASON) {
            renderSeason(graphics, x, y, right, bottom);
            return;
        }
        if (stageWidth > 0 && portrait != null) {
            renderProfileStage(graphics, x, y, x + stageWidth - 8, bottom);
            x += stageWidth;
        }
        int bannerHeight = bannerHeight();
        if (bannerHeight > 0) {
            renderIdentity(graphics, x, y, right, bannerHeight);
            y += bannerHeight;
        }
        int columns = columns();
        int rows = modeRows();
        int tile = Math.min(cardHeight, (bottom - y - (rows - 1) * 8) / rows);
        int columnWidth = (right - x - (columns - 1) * 8) / columns;
        int first = page * rows * columns;
        int end = Math.min(Mode.ALL.length, first + rows * columns);
        for (int i = first; i < end; i++) {
            int index = i - first;
            int tileX = x + (index % columns) * (columnWidth + 8);
            int tileY = y + (index / columns) * (tile + 8);
            Mode mode = Mode.ALL[i];
            JsonObject stats = Session.ratings.get(mode.command()) instanceof JsonObject o ? o : null;
            JsonObject rank = stats != null && stats.get("rank") instanceof JsonObject r ? r : null;
            int tint = rankColor(rank, mode.accent());
            int tier = rank != null && rank.has("label") ? RankBadge.tierOf(rank.get("label").getAsString()) : -1;
            boolean over = hovering(tileX, tileY, tileX + columnWidth, tileY + tile);
            float appear = growth(index);
            int lift = Math.round((1f - appear) * 8f * UiKit.motion(minecraft)) - (over ? 1 : 0);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0, lift);
            if (over) UiKit.glow(graphics, tileX + columnWidth / 2f, tileY + tile / 2f, columnWidth * .55f, UiKit.alpha(tint, .16f));
            UiKit.framed(graphics, tileX, tileY, tileX + columnWidth, tileY + tile, 6,
                    UiKit.mix(UiKit.OUTLINE, tint, over ? .65f : rank != null ? .38f : .18f),
                    UiKit.mix(UiKit.PANEL_LIGHT, tint, rank != null ? (over ? .14f : .09f) : .03f), UiKit.PANEL_SHADE);
            graphics.fill(tileX + 1, tileY + 5, tileX + 3, tileY + tile - 5, UiKit.alpha(tint, rank != null ? .85f : .35f));
            boolean showIcon = columnWidth >= 68 && tile >= 25;
            int textX = tileX + (showIcon ? 30 : 7);
            if (showIcon) ModeEmblem.draw(graphics, mode.command(), tileX + 6, tileY + 4, 20);
            int textRight = tileX + columnWidth - 6;
            int badge = tier >= 0 && columnWidth >= 112 && tile >= 25 ? Math.min(tile - 8, 26) : 0;
            if (badge > 0) {
                float bx = textRight - badge;
                float by = tileY + (tile - badge) / 2f;
                UiKit.glow(graphics, bx + badge / 2f, by + badge / 2f, badge * .9f, UiKit.alpha(tint, over ? .3f : .16f));
                RankBadge.draw(graphics, tier, bx, by, badge, seconds(), 0, true);
                if (hovering(bx, by + lift, bx + badge, by + badge + lift) && stats != null && stats.has("elo")) {
                    tooltip(graphics, ModeStats.rankTooltip(mode.name(), stats.get("elo").getAsInt()));
                }
                textRight -= badge + 6;
            }
            UiKit.fittedText(graphics, font, mode.name(), textX, tileY + 3, textRight - textX,
                    rank != null ? UiKit.mix(UiKit.TEXT_DARK, tint, .25f) : UiKit.TEXT_DARK, false);
            if (tile >= 23) {
                UiKit.fittedText(graphics, font, ModeStats.profileLabel(mode), textX, tileY + 14, textRight - textX,
                        UiKit.TEXT_MUTED, false);
                if (tile >= 30) renderProgress(graphics, mode, textX, tileY + tile - 5, textRight, tile);
            }
            graphics.pose().popMatrix();
        }
    }

    private void renderSeason(GuiGraphics graphics, int x, int y, int right, int bottom) {
        int center = (x + right) / 2;
        updateSeasonButtons();
        if (Session.seasonStats == null || !(Session.seasonStats.get(seasonCategory.key) instanceof JsonObject modes)) {
            String status = seconds() < 3f ? "Cargando temporada…" : duoOnly
                    ? "Se necesita una party de dos para ver los resultados del dúo."
                    : "El servidor no envió estadísticas para este formato.";
            statusLine(graphics, center, y + 9, right - x, status, seconds() < 3f);
            return;
        }
        int columns = columns();
        int rows = modeRows();
        int tileWidth = (right - x - (columns - 1) * 8) / columns;
        int tileHeight = Math.min(43, (bottom - y - (rows - 1) * 8) / rows);
        if (tileHeight < 16) return;
        int first = page * rows * columns;
        int end = Math.min(Mode.ALL.length, first + rows * columns);
        for (int i = first; i < end; i++) {
            Mode mode = Mode.ALL[i];
            int index = i - first;
            int left = x + (index % columns) * (tileWidth + 8);
            int top = y + (index / columns) * (tileHeight + 8);
            if (modes.get(mode.command()) instanceof JsonObject stats) {
                renderSeasonMode(graphics, mode, stats, left, top, tileWidth, tileHeight, index);
            } else {
                UiKit.well(graphics, left, top, left + tileWidth, top + tileHeight, 5);
                UiKit.fittedText(graphics, font, mode.name() + " · Sin datos", left + 8,
                        top + (tileHeight - 9) / 2, tileWidth - 16, UiKit.TEXT_MUTED, false);
            }
        }
    }

    /** Crecimiento 0 → 1 de los gráficos del elemento {@code order}, escalonado al abrir la pantalla. */
    private float growth(int order) {
        if (UiKit.motion(minecraft) <= 0f) return 1f;
        return UiKit.ease((seconds() - .15f - order * .07f) / .8f);
    }

    private static final int WIN = 0xFF9FD5AC;
    private static final int LOSS = 0xFFE3A29D;

    private void renderSeasonMode(GuiGraphics graphics, Mode mode, JsonObject stats, int x, int y, int width, int height, int order) {
        int wins = stats.get("wins").getAsInt();
        int losses = stats.get("losses").getAsInt();
        int draws = stats.get("draws").getAsInt();
        long total = (long) wins + losses + draws;
        float grow = growth(order);
        UiKit.framed(graphics, x, y, x + width, y + height, 5, UiKit.mix(UiKit.WELL_EDGE, mode.accent(), .28f),
                UiKit.mix(UiKit.WELL, mode.accent(), .06f), UiKit.PANEL_SHADE);
        boolean ring = total > 0 && width >= 110 && height >= 30;
        int radius = ring ? Math.min(height / 2 - 3, 16) : 0;
        int textRight = x + width - 8 - (ring ? radius * 2 + 8 : 0);
        int nameWidth = textRight - x - 8;
        if (ring) {
            float cx = x + width - 8 - radius;
            float cy = y + height / 2f;
            float w = wins / (float) total * grow;
            float l = losses / (float) total * grow;
            float d = draws / (float) total * grow;
            // Victorias, derrotas, empates y la pista restante en una sola pasada.
            UiKit.arcs(graphics, cx, cy, radius, 3.4f, new float[] {0f, w, w + l, w + l + d, 1.0001f},
                    new int[] {0, WIN, LOSS, UiKit.ACCENT_LIGHT, UiKit.alpha(UiKit.WELL_EDGE, .95f)});
            String rate = Math.round(100f * wins / total * grow) + "%";
            UiKit.fittedText(graphics, font, rate, Math.round(cx), Math.round(cy) - 4, radius * 2 - 7, WIN, true);
            if (hovering(cx - radius, cy - radius, cx + radius, cy + radius)) {
                tooltip(graphics, List.of(line(mode.name() + " · " + seasonCategory.label, UiKit.TEXT_DARK),
                        line(wins + (wins == 1 ? " victoria" : " victorias"), WIN),
                        line(losses + (losses == 1 ? " derrota" : " derrotas"), LOSS),
                        line(draws + (draws == 1 ? " empate" : " empates"), UiKit.ACCENT_LIGHT),
                        line(Math.round(100d * wins / total) + " % de victorias", UiKit.TEXT_MUTED)));
            }
        } else if (total > 0 && width >= 72) {
            String rate = Math.round(100d * wins / total) + "% V";
            int rateWidth = UiKit.width(font, rate);
            if (nameWidth - rateWidth >= 25) {
                nameWidth -= rateWidth + 5;
                graphics.drawString(font, UiKit.text(rate), x + width - 8 - rateWidth, y + 3, WIN, false);
            }
        }
        UiKit.fittedText(graphics, font, mode.name(), x + 8, y + 3, nameWidth, UiKit.mix(UiKit.TEXT_DARK, mode.accent(), .35f), false);
        if (height < 24) return;
        String summary = total == 0 ? "Sin partidas" : wins + " V   " + losses + " D   " + draws + " E";
        UiKit.fittedText(graphics, font, summary, x + 8, y + 14, textRight - x - 8, UiKit.TEXT_MUTED, false);
        if (total <= 0 || height < 31) return;
        if (height >= 40) {
            int count = stats.get("streak").getAsInt();
            boolean flame = count >= 2 && textRight - x >= 100;
            int inset = flame ? 22 : 8;
            if (flame) {
                float pulse = UiKit.motion(minecraft) * (.5f + .5f * (float) Math.sin(seconds() * 4f));
                UiKit.glow(graphics, x + 13, y + 28, 8f, UiKit.alpha(0xFFFFA751, .22f + .26f * pulse));
                UiIcon.draw(graphics, "streak", x + 8, y + 23, 10);
            }
            String streak = "Racha " + count + " · Récord " + stats.get("bestStreak").getAsInt();
            UiKit.fittedText(graphics, font, streak, x + inset, y + 25, textRight - x - inset, UiKit.TEXT_MUTED, false);
        }
        int track = Math.max(0, textRight - x - 8);
        int winEnd = x + 8 + Math.round(track * (wins / (float) total) * grow);
        int lossEnd = x + 8 + Math.round(track * ((wins + (long) losses) / (float) total) * grow);
        int barY = y + height - 5;
        UiKit.round(graphics, x + 8, barY, textRight, barY + 2, 1, UiKit.alpha(UiKit.ACCENT_EDGE, .5f));
        UiKit.round(graphics, x + 8, barY, winEnd, barY + 2, 1, WIN);
        UiKit.round(graphics, winEnd, barY, lossEnd, barY + 2, 1, LOSS);
    }

    private void renderIdentity(GuiGraphics graphics, int x, int y, int right, int height) {
        JsonObject bestRank = null;
        Mode bestMode = null;
        int bestElo = -1;
        for (Mode mode : Mode.ALL) {
            if (!(Session.ratings.get(mode.command()) instanceof JsonObject stats)
                    || !(stats.get("rank") instanceof JsonObject rank)) continue;
            int elo = stats.get("elo").getAsInt();
            if (elo <= bestElo) continue;
            bestRank = rank;
            bestMode = mode;
            bestElo = elo;
        }

        int accent = bestRank != null && bestRank.has("color")
                ? 0xFF000000 | (bestRank.get("color").getAsInt() & 0xFFFFFF) : UiKit.ACCENT_LIGHT;
        UiKit.framed(graphics, x, y, right, y + height - 5, 8,
                UiKit.mix(UiKit.OUTLINE, accent, .28f), UiKit.mix(UiKit.PANEL_LIGHT, accent, .11f), UiKit.PANEL_SHADE);
        var player = minecraft.player;
        if (player != null) {
            UiKit.glow(graphics, x + 19, y + 17, 24f, UiKit.alpha(accent, .25f));
            UiKit.round(graphics, x + 5, y + 3, x + 33, y + 31, 4, accent);
            PlayerFaceRenderer.draw(graphics, player.getSkin(), x + 7, y + 5, 24);
        }
        if (UiKit.motion(minecraft) > 0f) {
            float sweep = (seconds() * .3f) % 1.6f - .3f;
            graphics.enableScissor(x + 1, y + 1, right - 1, y + height - 6);
            UiKit.glow(graphics, x + sweep * (right - x), y + (height - 5) / 2f, 40f, UiKit.alpha(0xFFFFFFFF, .05f));
            graphics.disableScissor();
        }
        int badgeTier = bestRank == null ? -1 : RankBadge.tierOf(bestRank.get("label").getAsString());
        int textRight = right - (badgeTier >= 0 && right - x >= 150 ? 40 : 10);
        if (right - x >= 330) {
            int calibrated = 0;
            int games = 0;
            for (Mode mode : Mode.ALL) {
                if (!(Session.ratings.get(mode.command()) instanceof JsonObject stats)) continue;
                if (stats.has("calibrated") && stats.get("calibrated").getAsBoolean()) calibrated++;
                if (stats.has("games")) games += stats.get("games").getAsInt();
            }
            String[][] chips = {{Integer.toString(games), "partidas"}, {calibrated + "/" + Mode.ALL.length, "con rango"}};
            int chipRight = textRight;
            for (String[] chip : chips) {
                int chipWidth = Math.max(UiKit.width(font, chip[0]), UiKit.width(font, chip[1])) + 12;
                int chipLeft = chipRight - chipWidth;
                UiKit.framed(graphics, chipLeft, y + 4, chipRight, y + height - 9, 5, UiKit.mix(UiKit.WELL_EDGE, accent, .3f),
                        UiKit.mix(UiKit.WELL, accent, .08f), UiKit.PANEL_SHADE);
                UiKit.fittedText(graphics, font, chip[0], (chipLeft + chipRight) / 2, y + 6, chipWidth - 4, UiKit.TEXT_DARK, true);
                UiKit.fittedText(graphics, font, chip[1], (chipLeft + chipRight) / 2, y + 17, chipWidth - 4, UiKit.TEXT_MUTED, true);
                chipRight = chipLeft - 5;
            }
            textRight = chipRight - 4;
        }
        UiKit.fittedText(graphics, font, player == null ? "Jugador" : player.getGameProfile().name(),
                x + 41, y + 6, textRight - x - 41, UiKit.TEXT_DARK, false);
        String detail = bestRank == null ? "Rango y Elo"
                : bestRank.get("label").getAsString() + "  ·  " + bestMode.name() + "  ·  " + bestElo + " Elo";
        UiKit.fittedText(graphics, font, detail, x + 41, y + 19, textRight - x - 41, accent, false);
        if (badgeTier >= 0 && right - x >= 150) {
            float badge = Math.min(30f, height - 9f);
            float badgeY = y + (height - 5 - badge) / 2f;
            RankBadge.draw(graphics, badgeTier, right - 36, badgeY, badge, seconds(), 0, true);
            if (hovering(right - 36, badgeY, right - 36 + badge, badgeY + badge)) {
                tooltip(graphics, ModeStats.rankTooltip("Mejor rango · " + bestMode.name(), bestElo));
            }
        }
    }

    private void renderProgress(GuiGraphics graphics, Mode mode, int x, int y, int right, int tile) {
        if (!(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !stats.has("games")
                || !stats.has("calibrated") || right <= x) return;
        boolean calibrated = stats.get("calibrated").getAsBoolean();
        float progress;
        String next;
        int division = -1;
        int color = mode.accent();
        if (!calibrated) {
            int games = Math.clamp(stats.get("games").getAsInt(), 0, Session.calibrationGames);
            progress = games / (float) Session.calibrationGames;
            next = "Faltan " + (Session.calibrationGames - games) + " partidas";
        } else {
            if (!stats.has("elo") || !(stats.get("rank") instanceof JsonObject rank) || !rank.has("index")) return;
            division = rank.get("index").getAsInt();
            if (rank.has("color")) color = 0xFF000000 | (rank.get("color").getAsInt() & 0xFFFFFF);
            boolean serverBounds = rank.has("minElo") && rank.has("targetElo");
            int low = serverBounds ? rank.get("minElo").getAsInt() : Session.rankTable.minimumForDivision(division);
            int high = serverBounds ? rank.get("targetElo").getAsInt() : Session.rankTable.minimumForDivision(division + 1);
            boolean finalDivision = serverBounds ? high == Session.rankTable.maximum() && !rank.has("nextLabel") : high == -1;
            if (!serverBounds && finalDivision) high = Session.rankTable.maximum();
            if (low < 0 || high <= low) return;
            int elo = stats.get("elo").getAsInt();
            progress = Math.clamp(((long) elo - low) / (float) ((long) high - low), 0f, 1f);
            long remaining = Math.max(0, (long) high - elo);
            if (finalDivision) {
                next = remaining == 0 ? "Elo máximo" : remaining + " Elo al máximo";
            } else {
                next = remaining + " Elo para subir";
                if (serverBounds && rank.has("nextLabel")) {
                    String target = remaining + " Elo → " + rank.get("nextLabel").getAsString();
                    if (UiKit.width(font, target) <= right - x) next = target;
                }
            }
        }
        if (tile >= 43) {
            UiKit.fittedText(graphics, font, next, x, y - 13, right - x, UiKit.TEXT_MUTED, false);
        }
        float motion = UiKit.motion(minecraft);
        long now = System.nanoTime();
        ProgressMotion animation = progressBars.get(mode);
        if (animation == null || animation.target() != progress || animation.division() != division) {
            float from = 0f;
            if (animation != null) {
                if (animation.division() == division) from = animation.at(now);
                else if (division >= 0 && animation.division() > division) from = 1f;
            }
            animation = new ProgressMotion(division, from, progress, now);
            progressBars.put(mode, animation);
        }
        float shown = progress + (animation.at(now) - progress) * motion;
        UiKit.round(graphics, x, y, right, y + 3, 1, UiKit.WELL_EDGE);
        int end = x + Math.round((right - x) * shown);
        int light = UiKit.mix(color, UiKit.TEXT_DARK, .32f);
        UiKit.roundGradient(graphics, x, y, end, y + 3, 1, light, UiKit.mix(color, UiKit.WELL, .33f));
        if (!calibrated && Session.calibrationGames <= 10 && right - x >= Session.calibrationGames * 4) {
            for (int i = 1; i < Session.calibrationGames; i++) {
                int tick = x + i * (right - x) / Session.calibrationGames;
                graphics.fill(tick, y, tick + 1, y + 3, UiKit.alpha(UiKit.PANEL, .62f));
            }
        } else if (end > x && end < right - 1) {
            graphics.fill(end - 1, y, end + 1, y + 3, light);
        }
    }

    private void renderHistory(GuiGraphics graphics, int x, int y, int right, int bottom) {
        if (Session.historyRows == null || Session.historyRows.isEmpty()) {
            String label = Session.historyRows == null ? historyTimedOut() ? "El servidor no envió el historial." : "Cargando historial…"
                    : "Aún no hay partidas registradas.";
            if (Session.historyRows == null && !historyTimedOut()) {
                skeleton(graphics, x, y, right, HISTORY_CARD_HEIGHT, HISTORY_GAP, Math.max(2, rowsPerHistoryPage()));
            } else {
                statusLine(graphics, (x + right) / 2, y + 9, right - x, label, false);
            }
            return;
        }
        if (chartSpace() > 0) {
            renderEloChart(graphics, rankedHistory(), x, y, right, CHART_HEIGHT);
            y += CHART_HEIGHT + 8;
        }
        int perPage = rowsPerHistoryPage();
        int first = page * perPage;
        for (int i = first; i < Math.min(Session.historyRows.size(), first + perPage); i++) {
            if (y + HISTORY_CARD_HEIGHT > bottom) break;
            graphics.pose().pushMatrix();
            graphics.pose().translate(rowSlide(i - first), 0);
            renderHistoryRow(graphics, Session.historyRows.get(i), x, y, right);
            graphics.pose().popMatrix();
            y += HISTORY_CARD_HEIGHT + HISTORY_GAP;
        }
    }

    private void renderHistoryRow(GuiGraphics graphics, HistoryRow row, int x, int y, int right) {
        int width = right - x;
        int color = switch (row.outcome()) {
            case "Victoria" -> 0xFF9FD5AC;
            case "Derrota" -> 0xFFE3A29D;
            default -> UiKit.ACCENT_LIGHT;
        };
        int border = UiKit.mix(UiKit.WELL_EDGE, color, .24f);
        UiKit.framed(graphics, x, y, right, y + HISTORY_CARD_HEIGHT, 6, border,
                UiKit.mix(UiKit.PANEL_LIGHT, color, .095f), UiKit.PANEL_SHADE);
        int textLeft = x + 7;
        if (width >= 150) {
            for (Mode mode : Mode.ALL) {
                if (!mode.name().equalsIgnoreCase(row.mode()) && !mode.command().equalsIgnoreCase(row.mode())) continue;
                ModeEmblem.draw(graphics, mode.command(), x + 4, y + 4, 21);
                textLeft = x + 30;
                break;
            }
        }
        int textRight = right - 7;
        int usable = textRight - textLeft;
        int badge = Math.min(usable / 2, UiKit.width(font, row.outcome()) + 10);
        if (badge < 12) return;
        UiKit.framed(graphics, textLeft, y + 14, textLeft + badge, y + 26, 4, border,
                UiKit.mix(UiKit.WELL, color, .13f), UiKit.PANEL_SHADE);
        UiKit.fittedText(graphics, font, row.outcome(), textLeft + badge / 2, y + 16, badge - 6, color, true);
        String format = row.teams() ? " · 2 contra 2" : row.ranked() ? " · Ranked" : " · Unranked";
        String detail = row.mode() + format + " · " + Math.max(0, row.seconds()) + " s";
        int detailX = textLeft + badge + 6;
        UiKit.fittedText(graphics, font, detail, detailX, y + 16, textRight - detailX, UiKit.TEXT_MUTED, false);

        int nameRight = textRight;
        if (row.eloDelta() != null) {
            int delta = row.eloDelta();
            String label = (delta > 0 ? "+" : "") + delta + " Elo";
            int labelWidth = Math.min(usable / 2, UiKit.width(font, label));
            int labelX = textRight - labelWidth;
            int eloColor = delta > 0 ? 0xFF9FD5AC : delta < 0 ? 0xFFE3A29D : UiKit.TEXT_MUTED;
            UiKit.fittedText(graphics, font, label, labelX, y + 4, labelWidth, eloColor, false);
            nameRight = labelX - 6;
        }
        UiKit.fittedText(graphics, font, row.opponent(), textLeft, y + 4, nameRight - textLeft, UiKit.TEXT_DARK, false);
    }
}
