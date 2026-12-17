package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.RankLadder;
import net.pvpduelos.client.ui.UiKit;

final class RanksScreen extends DuelPanel {
    private int pointedRank = -1;
    private long pointedAt;
    private RankLadder.Table table;
    private int rowHeight;
    private int rows;
    private int page;
    private int modeIndex = -1;
    private long modeChangedAt;
    private Button previous;
    private Button next;
    private Button modeButton;

    private record PersonalRank(int division, int elo, String label, int target, boolean terminal) {}

    RanksScreen(Screen parent) {
        super("Rangos", "Elo mínimo por división", parent);
    }

    @Override
    protected void init() {
        table = Session.rankTable;
        int count = table.ranks().size();
        rows = Math.clamp((height - 84) / 20, 1, count);
        rowHeight = Math.clamp((height - 84) / rows, 20, 28);
        if (modeIndex < 0) {
            modeIndex = startingMode();
            showPersonalPage();
        }
        page = Math.min(page, (count - 1) / rows);
        layout(420, 80 + rows * rowHeight);
        int footer = top + panelHeight - 23;
        if (rows == count) {
            int buttonWidth = (panelWidth - 30) / 2;
            action("Atrás", this::onClose, left + 12, footer, buttonWidth);
            modeButton = action(Mode.ALL[modeIndex].name(), this::nextMode, left + 18 + buttonWidth, footer, buttonWidth);
            previous = null;
            next = null;
        } else {
            int buttonWidth = (panelWidth - 39) / 4;
            int step = buttonWidth + 5;
            int x = left + 12;
            action("Atrás", this::onClose, x, footer, buttonWidth);
            previous = action("Anterior", () -> turnLadder(-1), x + step, footer, buttonWidth);
            next = action("Siguiente", () -> turnLadder(1), x + 2 * step, footer, buttonWidth);
            modeButton = action(Mode.ALL[modeIndex].name(), this::nextMode, x + 3 * step, footer, buttonWidth);
        }
        updateRankControls();
    }

    private int startingMode() {
        int best = -1;
        int index = 0;
        for (int i = 0; i < Mode.ALL.length; i++) {
            var rank = personalRank(Mode.ALL[i]);
            if (rank != null && rank.elo() > best) {
                best = rank.elo();
                index = i;
            }
        }
        return index;
    }

    private PersonalRank personalRank(Mode mode) {
        if (!Session.eloAvailable || !(Session.ratings.get(mode.command()) instanceof JsonObject stats)
                || !stats.has("elo") || !(stats.get("rank") instanceof JsonObject rank) || !rank.has("index")) return null;
        int division = rank.get("index").getAsInt();
        if (division < 0 || division / 3 >= table.ranks().size()) return null;
        var tier = table.ranks().get(division / 3);
        if (rank.has("name") && !tier.name().equals(rank.get("name").getAsString())) return null;
        boolean terminal = division + 1 == table.ranks().size() * 3;
        int target = terminal ? table.maximum() : table.minimumForDivision(division + 1);
        String label = tier.name() + " " + "I".repeat(division % 3 + 1);
        return new PersonalRank(division, stats.get("elo").getAsInt(), label, target, terminal);
    }

    private void turnLadder(int direction) {
        if (table == null || rows <= 0) return;
        int target = Math.clamp(page + direction, 0, (table.ranks().size() - 1) / rows);
        if (target != page) pageTurned(direction);
        else pageEdge(direction);
        page = target;
        updateRankControls();
    }

    @Override
    boolean paged() { return true; }

    @Override
    void wheelPage(int direction) {
        turnLadder(direction);
    }

    private void nextMode() {
        modeIndex = (modeIndex + 1) % Mode.ALL.length;
        modeChangedAt = System.nanoTime();
        pageTurned(1);
        showPersonalPage();
        updateRankControls();
    }

    private void showPersonalPage() {
        var rank = personalRank(Mode.ALL[modeIndex]);
        page = rank == null ? 0 : (table.ranks().size() - 1 - rank.division() / 3) / rows;
    }

    private void updateRankControls() {
        if (previous != null) previous.active = page > 0;
        if (next != null) next.active = (page + 1) * rows < table.ranks().size();
        String label = Mode.ALL[modeIndex].name() + " ›";
        if (!label.equals(modeButton.getMessage().getString())) modeButton.setMessage(Component.literal(label));
    }

    @Override
    String subtitle() {
        var current = table == null ? Session.rankTable : table;
        if (modeIndex < 0 || table == null) return current.minimum() + "–" + current.maximum() + " Elo";
        Mode mode = Mode.ALL[modeIndex];
        var rank = personalRank(mode);
        if (rank == null) return mode.name() + " · " + ModeStats.profileLabel(mode);
        int remaining = Math.max(0, rank.target() - rank.elo());
        String progress = rank.terminal() ? remaining == 0 ? "Elo máximo" : "+" + remaining + " al máximo"
                : "+" + remaining + " para subir";
        return rank.label() + " · " + rank.elo() + " Elo · " + progress;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        updateRankControls();
        int x1 = left + 12;
        int x2 = left + panelWidth - 12;
        int chip = Math.clamp(panelWidth / 8, 24, 42);
        int gap = 4;
        int[] chips = {x2 - 3 * chip - 2 * gap - 4, x2 - 2 * chip - gap - 4, x2 - chip - 4};
        String[] tiers = {"I", "II", "III"};
        int tone = Mode.ALL[modeIndex].accent();
        float flash = UiKit.lightPulse((System.nanoTime() - modeChangedAt) / 500_000_000f, UiKit.motion(minecraft));
        for (int c = 0; c < 3; c++) {
            int x = chips[c];
            if (x < x1) continue;
            UiKit.framed(graphics, x, top + 39, x + chip, top + 53, 4,
                    UiKit.mix(UiKit.WELL_EDGE, tone, .35f + .40f * flash), UiKit.WELL, UiKit.PANEL_SHADE);
            UiKit.fittedText(graphics, font, tiers[c], x + chip / 2, top + 42, chip - 4,
                    UiKit.mix(UiKit.TEXT_MUTED, tone, .55f + .35f * flash), true);
        }
        UiKit.fittedText(graphics, font, "Rango · Elo mínimo", x1 + 6, top + 42, chips[0] - x1 - 11,
                UiKit.TEXT_MUTED, false);
        boolean showIcons = rowHeight >= 18 && panelWidth >= 230;
        int count = table.ranks().size();
        var selected = personalRank(Mode.ALL[modeIndex]);
        int selectedDivision = selected == null ? -1 : selected.division();
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        float signal = motion * (1f - UiKit.ease((System.nanoTime() - modeChangedAt) / 470_000_000f));
        int candidate = mouseX >= x1 && mouseX < x2 && mouseY >= top + 54
                ? (mouseY - top - 54) / rowHeight : -1;
        if (candidate >= rows || candidate >= count - page * rows) candidate = -1;
        int pointed = candidate < 0 ? -1 : count - 1 - page * rows - candidate;
        long now = System.nanoTime();
        if (pointed != pointedRank) {
            pointedRank = pointed;
            pointedAt = now;
        }
        for (int i = 0; i < rows && page * rows + i < count; i++) {
            int index = count - 1 - page * rows - i;
            var rank = table.ranks().get(index);
            int tint = 0xFF000000 | (rank.color() & 0xFFFFFF);
            int y = top + 54 + i * rowHeight;
            boolean over = mouseX >= x1 && mouseX < x2 && mouseY >= y && mouseY < y + rowHeight - 2;
            graphics.pose().pushMatrix();
            graphics.pose().translate(rowSlide(i) + (over ? 2f * motion : 0f), 0);
            int y2 = y + rowHeight - 2;
            int textY = y + (rowHeight - 2 - 8) / 2 + 1;
            boolean personal = selectedDivision >= 0 && selectedDivision / 3 == index;
            boolean reached = selectedDivision >= 0 && index < selectedDivision / 3;
            float pulse = personal && motion > 0f ? .5f + .5f * (float) Math.sin(time * 2.6f) : 0f;
            if (personal) UiKit.glow(graphics, (x1 + x2) / 2f, (y + y2) / 2f, (x2 - x1) * .55f, UiKit.alpha(tint, .12f + .08f * pulse));
            UiKit.framed(graphics, x1, y, x2, y2, 5,
                    personal ? UiKit.mix(UiKit.OUTLINE, tint, .6f + .3f * pulse) : UiKit.mix(UiKit.WELL_EDGE, tint, over ? .45f : .18f),
                    UiKit.mix(personal ? UiKit.BUTTON_LIGHT : UiKit.BUTTON, tint, personal ? .14f + .15f * signal : reached ? .05f : .03f),
                    UiKit.PANEL);
            UiKit.sheen(graphics, x1 + 1, y + 1, x2 - 1, y + (rowHeight - 2) / 2, 4, tint, personal ? .12f : .05f);
            if (index >= 5 && motion > 0f) {
                float sweep = ((time * .35f + index * .17f) % 2.2f) - .3f;
                graphics.enableScissor(x1 + 1, y + 1, x2 - 1, y2 - 1);
                UiKit.glowEllipse(graphics, x1 + sweep * (x2 - x1), (y + y2) / 2f, 26f, rowHeight, UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .5f), .10f));
                graphics.disableScissor();
            }
            UiKit.round(graphics, x1 + 2, y + 3, x1 + 4, y2 - 2, 1, tint);
            int nameX = x1 + 9;
            if (showIcons) {
                int badgeTier = RankBadge.tierOf(rank.name());
                if (badgeTier < 0) badgeTier = Math.min(index, RankBadge.tiers() - 1);
                float badge = Math.min(personal ? 24f : 21f, rowHeight - 2f);
                float by = y + (rowHeight - 2 - badge) / 2f;
                if (personal) UiKit.glow(graphics, x1 + 7 + badge / 2f, by + badge / 2f, badge, UiKit.alpha(tint, .35f + .2f * pulse));
                boolean locked = selectedDivision >= 0 && index > selectedDivision / 3;
                if (locked) {
                    float reveal = pointedRank == index ? motion > 0f
                            ? UiKit.ease((now - pointedAt) / 330_000_000f) : 1f : 0f;
                    int ink = UiKit.mix(UiKit.mix(0xFF363942, tint, .19f), 0xFFFFFFFF, reveal);
                    RankBadge.drawTinted(graphics, badgeTier, x1 + 7, by, badge, time, index, reveal > .9f, ink);
                } else {
                    RankBadge.draw(graphics, badgeTier, x1 + 7, by, badge, time, index, true);
                }
                nameX = x1 + 12 + Math.round(badge);
            }
            int nameWidth = Math.max(0, chips[0] - nameX - 5);
            int nameColor = personal ? UiKit.mix(UiKit.TEXT_DARK, tint, .45f) : reached ? UiKit.alpha(UiKit.TEXT_DARK, .7f) : UiKit.TEXT_DARK;
            UiKit.fittedText(graphics, font, rank.name(), nameX, textY, nameWidth, nameColor, false);
            if (personal && nameWidth > UiKit.width(font, rank.name()) + 26) {
                int tagX = nameX + UiKit.width(font, rank.name()) + 6;
                UiKit.framed(graphics, tagX, textY - 2, tagX + 18, textY + 9, 3, tint, UiKit.mix(UiKit.WELL, tint, .35f), UiKit.PANEL_SHADE);
                if (minecraft.player != null) {
                    PlayerFaceExtractor.extractRenderState(graphics, minecraft.player.getSkin(), tagX + 5, textY - 1, 8);
                } else {
                    UiKit.fittedText(graphics, font, "TÚ", tagX + 9, textY, 16, 0xFFFFFFFF, true);
                }
            }
            int[] values = {rank.first(), rank.second(), rank.third()};
            for (int c = 0; c < 3; c++) {
                int division = index * 3 + c;
                boolean current = division == selectedDivision;
                boolean passed = selectedDivision >= 0 && division < selectedDivision;
                int cx1 = chips[c];
                int cx2 = chips[c] + chip;
                UiKit.round(graphics, cx1, y + 2, cx2, y2 - 2, 3,
                        current ? UiKit.mix(UiKit.WELL, tint, .22f) : passed ? UiKit.mix(UiKit.WELL, tint, .12f) : UiKit.WELL);
                if (current && selected != null) {
                    int low = values[c];
                    int high = c < 2 ? values[c + 1] : index + 1 < count ? table.ranks().get(index + 1).first() : table.maximum();
                    float progress = high > low ? Math.clamp((selected.elo() - low) / (float) (high - low), 0f, 1f) : 1f;
                    int fill = cx1 + Math.round((cx2 - cx1) * progress);
                    if (fill > cx1 + 1) UiKit.round(graphics, cx1, y2 - 5, fill, y2 - 2, 1, tint);
                    UiKit.glow(graphics, fill, y2 - 3.5f, 5f, UiKit.alpha(tint, .7f));
                }
                int valueColor = current ? 0xFFFFFFFF : passed ? UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, tint, .4f), .8f) : 0xFFF2F7FF;
                UiKit.fittedText(graphics, font, Integer.toString(values[c]), cx1 + chip / 2, textY, chip - 4, valueColor, true);
            }
            graphics.pose().popMatrix();
            if (mouseX >= x1 && mouseX < x2 && mouseY >= y && mouseY < y2) {
                int color = rank.color() & 0xFFFFFF;
                var lines = new ArrayList<Component>();
                lines.add(Component.literal(rank.name()).withStyle(style -> style.withColor(color)));
                lines.add(Component.literal("I desde " + rank.first() + " · II desde " + rank.second()
                        + " · III desde " + rank.third()).withStyle(style -> style.withColor(0xBFB39D)));
                if (personal) {
                    lines.addAll(ModeStats.rankTooltip("Tu rango en " + Mode.ALL[modeIndex].name(), selected.elo()));
                }
                menuTooltip(lines, screenX(mouseX), screenY(mouseY));
            }
        }
    }
}
