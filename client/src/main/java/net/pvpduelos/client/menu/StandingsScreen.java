package net.pvpduelos.client.menu;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.Session.Standing;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.RankLadder;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

final class StandingsScreen extends DuelPanel {
    private static final int MAX_ROWS = 10;
    private static final int ROW_STEP = 17;
    private static final int ROWS_START = 65;
    private static final int FOOTER_SPACE = 53;

    private int filter;
    private int page;
    private int rowsPerPage;
    private Button previous;
    private Button next;
    private Button jumpToSelf;
    private long requestedAt;
    private Button refresh;
    private int podium;
    private final Map<String, Portrait> podiumPortraits = new HashMap<>();
    private final SkinStage[] podiumStages = {new SkinStage(), new SkinStage(), new SkinStage()};
    private int lastGlint = -1;

    StandingsScreen(Mode mode, Screen parent) {
        super("Clasificación", "Los mejores del Ranked", parent);
        for (int i = 0; i < Mode.ALL.length; i++) {
            if (Mode.ALL[i] == mode) filter = i + 1;
        }
    }

    @Override
    protected void init() {
        podium = height >= 290 && minecraft.level != null ? 94 : 0;
        rowsPerPage = Math.clamp((height - 8 - ROWS_START - podium - FOOTER_SPACE) / ROW_STEP, 1, MAX_ROWS);
        layout(420, Math.min(height, ROWS_START + podium + rowsPerPage * ROW_STEP + FOOTER_SPACE));
        if (requestedAt == 0) loadBoard();
        int filtersY = top + 40;
        int tabs = Mode.ALL.length + 1;
        int refreshWidth = 22;
        int tabWidth = (panelWidth - 24 - refreshWidth - 4 - (tabs - 1) * 3) / tabs;
        for (int i = 0; i < tabs; i++) {
            int index = i;
            addRenderableWidget(new FilterTab(index, left + 12 + i * (tabWidth + 3), filtersY, tabWidth, 20));
        }
        refresh = action("↻", this::loadBoard, left + panelWidth - 12 - refreshWidth, filtersY + 1, refreshWidth);
        int footer = top + panelHeight - 24;
        previous = null;
        next = null;
        jumpToSelf = null;
        if (rowsPerPage == MAX_ROWS) {
            action("Atrás", this::onClose, left + 12, footer, panelWidth - 24);
        } else {
            int button = (panelWidth - 42) / 4;
            previous = action("Anterior", () -> turn(-1), left + 12, footer, button);
            jumpToSelf = action("Mi fila", this::goToSelf, left + 18 + button, footer, button);
            next = action("Siguiente", () -> turn(1), left + 24 + button * 2, footer, button);
            action("Atrás", this::onClose, left + 30 + button * 3, footer, button);
        }
    }

    private String key() {
        return filter == 0 ? "global" : Mode.ALL[filter - 1].command();
    }

    private void selectFilter(int index) {
        if (index == filter) return;
        filter = index;
        page = 0;
        filterChangedAt = System.nanoTime();
        loadBoard();
    }

    private long filterChangedAt;

    /** Pestaña de filtro: Global (podio) o el emblema de un modo, con subrayado animado al seleccionarla. */
    private final class FilterTab extends Button {
        private final int index;
        private final Hover hover = new Hover();

        FilterTab(int index, int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(index == 0 ? "Global" : Mode.ALL[index - 1].name()),
                    button -> selectFilter(index), DEFAULT_NARRATION);
            this.index = index;
            setTooltip(Tooltip.create(getMessage()));
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            pressed(getX() + getWidth() / 2f, getY() + getHeight() / 2f, accent(), false);
        }

        private int accent() {
            return index == 0 ? UiKit.ACCENT : Mode.ALL[index - 1].accent();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            float h = hover.update(isHoveredOrFocused());
            if (hover.entered(isHovered())) UiSound.hover();
            boolean selected = filter == index;
            int tint = accent();
            int x = getX();
            int y = getY();
            int right = x + getWidth();
            int bottom = y + getHeight();
            UiKit.framed(g, x, y, right, bottom, 5,
                    UiKit.mix(UiKit.OUTLINE, tint, selected ? .8f : .2f + .4f * h),
                    UiKit.mix(UiKit.BUTTON_LIGHT, tint, selected ? .22f : .04f + .08f * h),
                    UiKit.mix(UiKit.BUTTON, tint, selected ? .06f : 0f));
            float icon = 14f * (1f + .1f * h * UiKit.motion(minecraft));
            float cx = x + getWidth() / 2f;
            float cy = y + getHeight() / 2f - (selected ? 1f : 0f);
            if (index == 0) UiIcon.draw(g, "podium", cx - icon / 2f, cy - icon / 2f, icon);
            else ModeEmblem.draw(g, Mode.ALL[index - 1].command(), cx - icon / 2f, cy - icon / 2f, icon);
            if (selected) {
                float grow = UiKit.motion(minecraft) > 0f ? UiKit.ease((System.nanoTime() - filterChangedAt) / 250_000_000f) : 1f;
                int half = Math.round((getWidth() / 2f - 5) * grow);
                UiKit.round(g, Math.round(cx) - half, bottom - 3, Math.round(cx) + half, bottom - 1, 1, tint);
            }
        }
    }

    private void loadBoard() {
        requestedAt = System.nanoTime();
        Session.STANDINGS.remove(key());
        request("pvpduelos top " + key());
    }

    @Override
    String subtitle() {
        return filter == 0 ? "Global · Elo medio de modos calibrados" : "Ranked · " + Mode.ALL[filter - 1].name();
    }

    private int lastPage(List<Standing> rows) {
        return rows == null || rows.isEmpty() ? 0 : (rows.size() - 1) / rowsPerPage;
    }

    private void turn(int direction) {
        var board = Session.STANDINGS.get(key());
        int target = Math.clamp(page + direction, 0, lastPage(board == null ? null : board.rows()));
        if (target != page) pageTurned(direction);
        else pageEdge(direction);
        page = target;
    }

    @Override
    boolean paged() { return true; }

    @Override
    void wheelPage(int direction) {
        turn(direction);
    }

    private void goToSelf() {
        var board = Session.STANDINGS.get(key());
        if (board == null || board.position() < 1 || board.position() > board.rows().size()) return;
        int target = (board.position() - 1) / rowsPerPage;
        if (target != page) pageTurned(target - page);
        page = target;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var board = Session.STANDINGS.get(key());
        var rows = board == null ? null : board.rows();
        boolean waiting = board == null && System.nanoTime() - requestedAt < 3_000_000_000L;
        refresh.active = !waiting;
        int x1 = left + 12;
        int x2 = left + panelWidth - 12;
        int last = lastPage(rows);
        page = Math.min(page, last);
        if (previous != null) previous.active = page > 0;
        if (next != null) next.active = page < last;
        if (jumpToSelf != null) {
            int position = board == null ? 0 : board.position();
            jumpToSelf.active = rows != null && position > 0 && position <= rows.size()
                    && (position - 1) / rowsPerPage != page;
        }
        if (rows == null || rows.isEmpty()) {
            String status = rows == null ? (waiting ? "Cargando clasificación…" : "El servidor no envió la clasificación.")
                    : "Aún no hay jugadores calibrados.";
            if (rows == null && waiting) {
                skeleton(graphics, x1, top + ROWS_START + 4, x2, ROW_STEP - 3, 3, Math.max(3, rowsPerPage));
            } else {
                statusLine(graphics, (x1 + x2) / 2, top + ROWS_START + podium / 2 + 5, x2 - x1, status, false);
            }
            return;
        }
        if (podium > 0) renderPodium(graphics, rows, x1, x2, top + 62, mouseX, mouseY);
        int boardTop = top + ROWS_START + podium;
        UiKit.cinematicSweep(graphics, x1 + 4, boardTop, x2 - 4,
                Math.min(boardTop + rowsPerPage * ROW_STEP, top + panelHeight - FOOTER_SPACE),
                filter == 0 ? UiKit.ACCENT : Mode.ALL[filter - 1].accent(), 1,
                (System.nanoTime() - board.updatedAt()) / 540_000_000f, UiKit.motion(minecraft) * .52f);
        if (last > 0) {
            graphics.centeredText(font, UiKit.text((page + 1) + " / " + (last + 1)),
                    (x1 + x2) / 2, top + panelHeight - 37, UiKit.TEXT_MUTED);
        }
        if (board.position() >= 0) {
            String personal = board.position() == 0 ? "Tu puesto: sin calibrar"
                    : "Tu puesto: #" + board.position() + " de " + board.total();
            int chipY = top + panelHeight - (last > 0 ? 51 : 39);
            int half = Math.min((x2 - x1) / 2, UiKit.width(font, personal) / 2 + 10);
            int middle = (x1 + x2) / 2;
            UiKit.framed(graphics, middle - half, chipY, middle + half, chipY + 12, 4, UiKit.mix(UiKit.ACCENT_EDGE, UiKit.ACCENT, .4f),
                    UiKit.mix(UiKit.WELL, UiKit.ACCENT, .12f), UiKit.PANEL_SHADE);
            UiKit.fittedText(graphics, font, personal, middle, chipY + 2, half * 2 - 6, UiKit.ACCENT_LIGHT, true);
        }
        int[] medals = {0xFFFFD362, 0xFFD3DEE9, 0xFFE3A071};
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        int rowHeight = ROW_STEP - 3;
        var connection = minecraft.getConnection();
        int first = page * rowsPerPage;
        for (int i = first; i < rows.size() && i < first + rowsPerPage; i++) {
            Standing row = rows.get(i);
            int y = top + ROWS_START + podium + (i - first) * ROW_STEP;
            float enter = rowEnter(i - first);
            boolean self = i + 1 == board.position();
            boolean over = mouseX >= x1 && mouseX < x2 && mouseY >= y && mouseY < y + rowHeight;
            int place = i < 3 ? medals[i] : 0xFF8FA3BE;
            int accent = filter == 0 ? UiKit.ACCENT : row.color();
            graphics.pose().pushMatrix();
            graphics.pose().translate(rowSlide(i - first) + (over ? 2f * motion : 0f), 0);
            if (self) {
                float pulse = motion > 0f ? .5f + .5f * (float) Math.sin(time * 3f) : 1f;
                UiKit.glow(graphics, (x1 + x2) / 2f, y + rowHeight / 2f, (x2 - x1) * .5f, UiKit.alpha(UiKit.ACCENT, .1f * pulse));
                UiKit.framed(graphics, x1, y, x2, y + rowHeight, 4, UiKit.mix(UiKit.ACCENT_EDGE, UiKit.ACCENT, .3f + .5f * pulse),
                        UiKit.mix(UiKit.BUTTON_LIGHT, UiKit.ACCENT, .12f), UiKit.PANEL);
                float pass = (time % 3.6f) / 1.1f;
                float sheen = UiKit.lightPulse(pass, motion);
                if (sheen > 0f) {
                    graphics.enableScissor(x1 + 2, y + 1, x2 - 2, y + rowHeight - 1);
                    UiKit.glowEllipse(graphics, x1 + (x2 - x1) * UiKit.ease(pass), y + rowHeight / 2f,
                            30f, 9f, UiKit.alpha(UiKit.ACCENT_LIGHT, .25f * sheen));
                    graphics.disableScissor();
                }
            } else if (i < 3) {
                UiKit.framed(graphics, x1, y, x2, y + rowHeight, 4, UiKit.mix(UiKit.OUTLINE, place, .45f),
                        UiKit.mix(UiKit.PANEL_LIGHT, place, .09f), UiKit.PANEL_SHADE);
            } else {
                UiKit.round(graphics, x1, y, x2, y + rowHeight, 4, i % 2 == 0 ? UiKit.BUTTON : UiKit.PANEL_LIGHT);
            }
            if (over) UiKit.round(graphics, x1, y, x2, y + rowHeight, 4, UiKit.alpha(0xFFFFFFFF, .06f));
            float fraction = Math.clamp(((long) row.elo() - Session.rankTable.minimum())
                    / (float) (Session.rankTable.maximum() - Session.rankTable.minimum()), 0f, 1f) * enter;
            int gauge = Math.round((x2 - x1 - 30) * fraction);
            if (gauge > 1) UiKit.roundGradient(graphics, x1 + 24, y + rowHeight - 2, x1 + 24 + gauge, y + rowHeight - 1, 0,
                    UiKit.alpha(accent, .25f), UiKit.alpha(accent, .8f));
            if (i < 3) {
                UiKit.glow(graphics, x1 + 11, y + rowHeight / 2f, 11f, UiKit.alpha(place, .3f));
                UiKit.round(graphics, x1 + 2, y + 2, x1 + 20, y + rowHeight - 2, 3, UiKit.mix(UiKit.WELL, place, .4f));
                graphics.centeredText(font, Integer.toString(i + 1), x1 + 11, y + (rowHeight - 8) / 2, 0xFFFFFFFF);
            } else {
                UiKit.round(graphics, x1 + 2, y + 2, x1 + 20, y + rowHeight - 2, 3, UiKit.mix(UiKit.WELL, place, .13f));
                graphics.centeredText(font, Integer.toString(i + 1), x1 + 11, y + (rowHeight - 8) / 2, place);
            }
            int textY = y + (rowHeight - 9) / 2;
            int nameX = x1 + 26;
            var info = connection == null ? null : Players.playerInfo(row.player());
            if (info != null) {
                PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), nameX, y + (rowHeight - 9) / 2, 9);
                nameX += 13;
            }
            String elo = UiKit.score(enter >= 1f ? row.elo() : Math.round(row.elo() * enter));
            var eloText = UiKit.text(elo);
            int eloX = x2 - 6 - font.width(eloText);
            graphics.text(font, eloText, eloX, textY, i < 3 ? place : UiKit.TEXT_MUTED, false);
            int movement = board.changes().getOrDefault(row.player(), 0);
            int eloEdge = eloX;
            if (movement != 0 && x2 - x1 >= 190) {
                float age = (System.nanoTime() - board.updatedAt()) / 1_000_000_000f;
                int tint = movement > 0 ? 0xFF9EDDB5 : 0xFFF1A49B;
                int lift = Math.round(3f * Math.signum(movement) * (1f - UiKit.ease(age / .48f)) * motion);
                UiKit.fittedText(graphics, font, movement > 0 ? "↑" : "↓", eloX - 8, textY + lift, 9, tint, true);
                eloEdge -= 14;
            }
            String label = filter == 0 ? row.modes() + (row.modes() == 1 ? " modo" : " modos") : row.rank();
            if (filter != 0 && label.isEmpty() && row.elo() >= RankLadder.MIN_ELO) label = RankLadder.labelFor(row.elo());
            var labelText = UiKit.text(label);
            int labelX = eloEdge - 12 - font.width(labelText);
            int tier = filter != 0 && !label.isEmpty() ? RankBadge.tierOf(label) : -1;
            boolean showLabel = !label.isEmpty() && labelX - nameX >= 40;
            if (showLabel) {
                graphics.text(font, labelText, labelX, textY, accent, false);
                if (tier >= 0 && labelX - 14 - nameX >= 40) {
                    RankBadge.draw(graphics, tier, labelX - 14, y + (rowHeight - 12) / 2f, 12, time, 0, false);
                    labelX -= 14;
                }
            }
            int nameWidth = Math.max(0, (showLabel ? labelX : eloEdge) - nameX - 5);
            UiKit.fittedText(graphics, font, row.player(), nameX, textY, nameWidth,
                    self ? UiKit.ACCENT_LIGHT : UiKit.TEXT_DARK, false);
            graphics.pose().popMatrix();
            if (over) {
                var lines = new ArrayList<Component>();
                lines.add(Component.literal("#" + (i + 1) + "  " + row.player()));
                lines.add(Component.literal(UiKit.score(row.elo()) + " Elo").withStyle(style -> style.withColor(accent & 0xFFFFFF)));
                if (movement != 0) lines.add(Component.literal((movement > 0 ? "Subió " : "Bajó ")
                        + Math.abs(movement) + (Math.abs(movement) == 1 ? " puesto" : " puestos")));
                if (!label.isEmpty()) lines.add(Component.literal(label).withStyle(style -> style.withColor(UiKit.TEXT_MUTED & 0xFFFFFF)));
                menuTooltip(lines, screenX(mouseX), screenY(mouseY));
            }
        }
    }

    /** Podio de los tres primeros: pedestales oro, plata y bronce con la skin de cada jugador encima. */
    private void renderPodium(GuiGraphicsExtractor g, List<Standing> rows, int x1, int x2, int y0, int mouseX, int mouseY) {
        int[] medals = {0xFFFFD362, 0xFFD3DEE9, 0xFFE3A071};
        int[] heights = {32, 25, 19};
        int[] sizes = {25, 21, 21};
        int[] slots = {1, 0, 2};
        int w = Math.min(92, (x2 - x1 - 16) / 3);
        int cx = (x1 + x2) / 2;
        int base = y0 + podium - 4;
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        UiKit.round(g, x1 + 4, base, x2 - 4, base + 1, 0, UiKit.alpha(UiKit.WELL_EDGE, .8f));
        for (int s = 0; s < 3; s++) {
            int place = slots[s];
            if (place >= rows.size()) continue;
            Standing row = rows.get(place);
            int color = medals[place];
            int px = cx + (s - 1) * (w + 6);
            int rise = Math.round(heights[place] * (motion > 0f ? UiKit.ease((time - .1f - s * .08f) / .45f) : 1f));
            int pTop = base - rise;
            int size = sizes[place];
            float beam = (motion > 0f ? .75f + .25f * (float) Math.sin(time * 1.4f + s) : 1f) * (rise / (float) heights[place]);
            UiKit.beam(g, px, y0 - 4, pTop, w / 2f - 4, color, 0f, .16f * beam);
            if (place == 0) {
                UiKit.ring(g, px, pTop - size, size * 1.05f, size * 1.05f, UiKit.alpha(color, .07f + .03f * (float) Math.sin(time * 2)));
                int beat = (int) (time * .8f);
                if (beat != lastGlint && motion > 0f) {
                    lastGlint = beat;
                    UI_FX.glint(px + (float) Math.sin(beat * 2.7) * size * .6f, pTop - size * 1.6f, color, motion);
                }
            }
            Portrait portrait = portraitFor(row.player());
            if (portrait != null && rise > 4) {
                float mid = pTop - size * .96f;
                float yaw = (s - 1) * -18f + (float) Math.sin(time * .8 + s) * 6f * motion;
                SkinStage stage = podiumStages[place];
                boolean focused = Math.abs(mouseX - px) < w / 2 && mouseY >= mid - size && mouseY < base;
                var entry = place == 0 ? SkinStage.Stance.CHEER : place == 1 ? SkinStage.Stance.CLAP : SkinStage.Stance.BOW;
                var act = stage.react(portrait, entry, place == 0 ? SkinStage.Stance.TROPHY : SkinStage.Stance.WAVE, focused, motion);
                SkinStage.render(g, px - w / 2, Math.round(mid - size * 1.25f), px + w / 2, Math.round(mid + size * 1.25f),
                        size, .0625f, portrait, yaw, -(mouseX - px) / 60f, -(mouseY - mid) / 60f,
                        act == null ? SkinStage.Stance.IDLE : stage.act, time + s, act);
            }
            if (place == 0 && portrait != null && rise > 4) {
                float bob = motion > 0f ? (float) Math.sin(time * 2.2f) * 1.5f : 0f;
                float crownY = pTop - size * 2f - 11 + bob;
                if (crownY > y0 - 6) UiIcon.draw(g, "crown", px - 5, crownY, 10);
            }
            UiKit.framed(g, px - w / 2, pTop, px + w / 2, base, 4,
                    UiKit.mix(UiKit.OUTLINE, color, .6f), UiKit.mix(UiKit.PANEL_LIGHT, color, .24f),
                    UiKit.mix(UiKit.PANEL_SHADE, color, .07f));
            g.fill(px - w / 2 + 4, pTop + 1, px + w / 2 - 4, pTop + 2, UiKit.alpha(color, .85f));
            if (rise >= 12) {
                UiKit.fittedText(g, font, "#" + (place + 1) + "  " + row.player(), px, pTop + 4, w - 8, color, true);
            }
            if (rise >= 24) {
                UiKit.fittedText(g, font, row.elo() + " Elo", px, pTop + 15, w - 8, UiKit.TEXT_MUTED, true);
            }
        }
    }

    private Portrait portraitFor(String name) {
        if (minecraft.level == null) return null;
        return podiumPortraits.computeIfAbsent(name, n -> {
            GameProfile profile = null;
            var connection = minecraft.getConnection();
            if (connection != null) {
                var info = connection.getPlayerInfo(n);
                if (info != null) profile = info.getProfile();
            }
            if (profile == null) profile = UUIDUtil.createOfflineProfile(n);
            return new Portrait(minecraft.level, profile);
        });
    }
}
