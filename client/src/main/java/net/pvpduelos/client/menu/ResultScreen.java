package net.pvpduelos.client.menu;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.hud.CombatPresentation;
import net.pvpduelos.client.menu.Session.RematchOffer;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ResultScreen extends DuelPanel {
    private final CombatPresentation.Result result;
    private final List<String> opponents;
    private int summaryHeight;
    private Button rematch;
    private long rematchRevealedAt;
    private int teamPage;
    private int teamColumns;
    private int teamRows;
    private boolean compactTeam;

    ResultScreen(CombatPresentation.Result result, Screen parent) {
        super("Último duelo", "Resultado confirmado por el servidor", parent);
        this.result = result;
        opponents = result.opponent().contains(",") && result.id() == null
                ? Arrays.stream(result.opponent().split(",")).map(String::strip).filter(Players::validName).toList()
                : List.of();
    }

    private int side;
    private Portrait self;
    private Portrait rival;
    private SkinStage selfStage;
    private SkinStage rivalStage;
    private boolean selfPosePlayed;
    private boolean rivalPosePlayed;

    @Override
    protected void init() {
        int usableHeight = height - 8;
        summaryHeight = Math.clamp(usableHeight - 70, 30, result.summaryHeight());
        boolean showPortraits = width >= 600 && usableHeight >= 152 && minecraft.level != null && minecraft.player != null;
        side = showPortraits ? 104 : 0;
        int minimumHeight = showPortraits ? Math.min(usableHeight, 170) : 0;
        if (opponents.size() > 1) {
            side = 0;
            layout(400, Math.min(Math.max(usableHeight, 100), 129 + 19 * Math.ceilDiv(opponents.size(), 2)));
            compactTeam = panelHeight < 135;
            teamColumns = !compactTeam && panelWidth >= 252 ? 2 : 1;
            teamRows = compactTeam ? 1 : Math.max(1, (panelHeight - 115) / 19);
            teamPage = Math.min(teamPage, teamPages() - 1);
            if (paged()) {
                action("Más rivales", () -> wheelPage(teamPage + 1 == teamPages() ? -teamPage : 1),
                        left + panelWidth - 85, top + (compactTeam ? 42 : 68), 73);
            }
        } else {
            layout(showPortraits ? 560 : 360, Math.max(summaryHeight + 70, minimumHeight));
        }
        if (side > 0) {
            self = new Portrait(minecraft.level, minecraft.player.getGameProfile());
            var connection = minecraft.getConnection();
            var info = connection == null ? null : Players.playerInfo(result.opponent());
            rival = info == null ? null : new Portrait(minecraft.level, info.getProfile());
            selfStage = new SkinStage();
            rivalStage = new SkinStage();
            selfPosePlayed = rivalPosePlayed = false;
        }
        int half = (panelWidth - 30) / 2;
        int footer = top + panelHeight - 25;
        action("Atrás", this::onClose, left + 12, footer, half);
        rematch = action("Pedir revancha", this::openRematch, left + 18 + half, footer, half);
        rematchRevealedAt = 0L;
        updateRematchButton();
    }

    private int teamPages() {
        return Math.ceilDiv(opponents.size(), teamRows * teamColumns);
    }

    @Override
    String subtitle() {
        if (!compactTeam) return super.subtitle();
        var latest = latestForThisDuel();
        var summary = latest == null ? result : latest;
        String context = resultContext(summary);
        return context.isBlank() ? summary.title() : summary.title() + " · " + context;
    }

    private static String resultContext(CombatPresentation.Result value) {
        if (value.score().isBlank()) return value.detail();
        return value.detail().isBlank() ? value.score() : value.score() + " · " + value.detail();
    }

    @Override
    int accent() {
        return result.color();
    }

    @Override
    boolean paged() {
        return teamRows > 0 && teamPages() > 1;
    }

    @Override
    void wheelPage(int direction) {
        int next = Math.clamp(teamPage + direction, 0, teamPages() - 1);
        if (next == teamPage) {
            pageEdge(direction);
            return;
        }
        teamPage = next;
        pageTurned(direction);
    }

    private RematchOffer availableOffer() {
        var offer = Session.rematchOffer;
        return Session.validRematch(offer) && offer.id().toString().equals(result.id()) ? offer : null;
    }

    private CombatPresentation.Result latestForThisDuel() {
        var latest = Session.COMBAT.lastResult();
        return latest != null && latest.received() == result.received() ? latest : null;
    }

    private int currentRematchSlot() {
        return latestForThisDuel() == null ? -1 : TryPvPBridge.rematchSlot(minecraft);
    }

    private void openRematch() {
        int slot = currentRematchSlot();
        if (slot >= 0) {
            TryPvPBridge.useHotbarItem(minecraft, slot);
            return;
        }
        var offer = availableOffer();
        if (offer != null) minecraft.gui.setScreen(new RematchScreen(this, offer));
    }

    private void updateRematchButton() {
        boolean available = currentRematchSlot() >= 0 || availableOffer() != null;
        float motion = UiKit.motion(minecraft);
        boolean shown = !available || motion <= 0f || seconds() >= .28f + .27f * motion;
        if (shown && available && rematchRevealedAt == 0L) rematchRevealedAt = System.nanoTime();
        if (!available) rematchRevealedAt = 0L;
        rematch.visible = shown;
        rematch.active = available && shown;
        String label = available ? "Pedir revancha" : "Revancha no disponible";
        if (!label.equals(rematch.getMessage().getString())) {
            rematch.setMessage(Component.literal(label));
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        updateRematchButton();
    }

    @Override
    void renderOverlay(GuiGraphicsExtractor graphics) {
        if (!rematch.visible || !rematch.active || rematchRevealedAt == 0L) return;
        float phase = (System.nanoTime() - rematchRevealedAt) / 420_000_000f;
        float pulse = UiKit.lightPulse(phase, UiKit.motion(minecraft));
        int x = rematch.getX();
        int y = rematch.getY();
        int width = rematch.getWidth();
        int tip = x + Math.round(width * UiKit.settle(phase));
        if (pulse > .01f && tip > x + 3) {
            UiKit.fadeLine(graphics, x + 3, Math.min(x + width - 3, tip), y - 2,
                    UiKit.alpha(UiKit.ACCENT_LIGHT, .76f * pulse), .24f, .36f);
        }
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int center = left + panelWidth / 2;
        int body = top + 39;
        var latest = latestForThisDuel();
        var summary = latest == null ? result : latest;
        float motion = UiKit.motion(minecraft);
        UiKit.cinematicSweep(graphics, left + 12, body, left + panelWidth - 12, top + panelHeight - 29,
                summary.color(), result.title().equals("Derrota") ? -1 : 1, (seconds() - .12f) / .62f, motion * .85f);
        if (opponents.size() > 1) {
            if (!compactTeam) {
                float beat = UiKit.lightPulse(seconds() / .56f, motion);
                CombatPresentation.renderOutcome(graphics, summary, center, body - 6, panelWidth - 24, 1f, beat);
                UiKit.fittedText(graphics, font, resultContext(summary), center, body + 20, panelWidth - 24,
                        summary.color(), true);
                String heading = paged() ? "Rivales · " + (teamPage + 1) + "/" + teamPages() : "Equipo rival";
                UiKit.fittedText(graphics, font, heading, left + 12, top + 73, panelWidth - (paged() ? 104 : 24), UiKit.TEXT_MUTED, false);
            }
            int first = teamPage * teamRows * teamColumns;
            int cellWidth = (panelWidth - (compactTeam ? 102 : 24)) / teamColumns;
            for (int i = 0; i < teamRows * teamColumns && first + i < opponents.size(); i++) {
                String name = opponents.get(first + i);
                int x = left + 12 + i % teamColumns * cellWidth;
                float enter = rowEnter(i);
                int baseY = top + (compactTeam ? 42 : 88) + i / teamColumns * 19;
                int room = Math.max(0, top + panelHeight - 25 - baseY - 18);
                int y = baseY + Math.min(room, Math.round((1f - enter) * 4f * motion));
                UiKit.round(graphics, x, y, x + cellWidth - 2, y + 17, 4, UiKit.WELL);
                var info = Players.playerInfo(name);
                int inset = info == null ? 5 : 21;
                if (info != null) PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), x + 3, y + 2, 13);
                UiKit.fittedText(graphics, font, name, x + inset, y + 5, cellWidth - inset - 5, UiKit.TEXT_DARK, false);
            }
            return;
        }
        if (side > 0) {
            boolean won = "Victoria".equals(result.title());
            boolean lost = "Derrota".equals(result.title());
            String neutralLabel = "Empate".equals(result.title()) ? "Empate" : "Sin resultado";
            int bottom = top + panelHeight - 30;
            renderFighter(graphics, left + 10, body, left + 10 + side, bottom, self,
                    minecraft.player == null ? "" : minecraft.player.getGameProfile().name(), won, lost, true, neutralLabel, mouseX, mouseY);
            renderFighter(graphics, left + panelWidth - 10 - side, body, left + panelWidth - 10, bottom, rival,
                    result.opponent(), lost, won, false, neutralLabel, mouseX, mouseY);
        }
        int width = panelWidth - 16 - 2 * (side > 0 ? side + 6 : 0);
        float scale = Math.min(1f, summaryHeight / (float) summary.summaryHeight());
        graphics.pose().pushMatrix();
        float reveal = UiKit.arrivalOffset((seconds() - .10f) / .50f, .26f * motion) * motion;
        graphics.pose().translate(0f, 8f * Math.max(0f, reveal));
        UiKit.scaleAround(graphics, center, body, scale * (1f - .11f * Math.max(0f, reveal)));
        float counting = motion > 0f ? UiKit.settle((seconds() - .18f) / (.38f + .42f * motion)) : 1f;
        Session.COMBAT.renderSummary(graphics, summary, center, body, width, 1f, counting);
        graphics.pose().popMatrix();
    }

    private final Hover selfFocus = new Hover();
    private final Hover rivalFocus = new Hover();

    /** Columna de un luchador: halo y peana si ganó, cabeza baja y fondo apagado si perdió. */
    private void renderFighter(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, Portrait portrait, String name,
            boolean winner, boolean loser, boolean leftSide, String neutralLabel, int mouseX, int mouseY) {
        int accent = winner ? UiKit.ACCENT_LIGHT : loser ? 0xFFE3A6A5 : UiKit.TEXT_MUTED;
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        float entryAge = time - .15f - (leftSide ? 0f : .1f);
        Hover focus = leftSide ? selfFocus : rivalFocus;
        boolean pointed = mouseX >= x1 && mouseX < x2 && mouseY >= y1 && mouseY < y2;
        boolean entered = focus.entered(pointed);
        float attention = focus.update(pointed);
        float appear = motion > 0f ? UiKit.ease(entryAge / .5f) : 1f;
        float victoryLight = winner ? .18f + .82f * appear : 0f;
        UiKit.framed(g, x1, y1, x2, y2, 8, UiKit.mix(UiKit.OUTLINE, accent, .23f + .38f * victoryLight + .32f * attention),
                UiKit.mix(0xFF13161C, accent, .04f + .09f * victoryLight), UiKit.PANEL_SHADE);
        if (winner) {
            float accentPulse = UiKit.lightPulse((entryAge - .12f) / .54f, motion);
            UiKit.stageGlow(g, x1, y1, x2, y2, UiKit.ACCENT, victoryLight + .2f * accentPulse);
        }
        int mid = (x1 + x2) / 2;
        int size = Math.min(45, (y2 - y1 - 31) / 2);
        float feet = y2 - 28;
        float centerY = feet - size * .96f;
        if (winner) SkinStage.pedestal(g, mid, feet, size * .6f, UiKit.ACCENT, time, motion, false);
        if (portrait != null && appear > .05f) {
            SkinStage stage = leftSide ? selfStage : rivalStage;
            boolean played = leftSide ? selfPosePlayed : rivalPosePlayed;
            if (entryAge >= .18f && (!played || entered && stage.act(motion) == null)) {
                if (leftSide) selfPosePlayed = true;
                else rivalPosePlayed = true;
                var first = winner ? SkinStage.Stance.CHEER : loser ? SkinStage.Stance.BOW : SkinStage.Stance.NOD;
                var response = winner ? SkinStage.Stance.TROPHY : loser ? SkinStage.Stance.NOD : SkinStage.Stance.CLAP;
                stage.perform(played ? response : first, motion);
            }
            float entry = UiKit.arrivalOffset(entryAge / .55f, .3f * motion) * motion;
            float yaw = (leftSide ? -1f : 1f) * (22f + 34f * entry - 18f * attention * motion)
                    + (float) Math.sin(time * .8f) * 4f * motion;
            float lift = (winner ? -8f : 7f) * entry;
            var act = stage.act(motion);
            var pose = act == null ? SkinStage.Stance.IDLE : stage.act;
            SkinStage.render(g, x1 + 4, Math.round(y1 + 4 + lift), x2 - 4, Math.round(feet + size * .3f + lift),
                    size * (1f - .08f * entry), .0625f,
                    portrait, yaw, leftSide ? .6f : -.6f, loser ? .70f : -.23f, pose, time, act);
        } else if (portrait == null) {
            String initial = name.isBlank() ? "?" : name.substring(0, 1);
            UiKit.well(g, mid - 13, (int) centerY - 4, mid + 13, (int) centerY + 19, 6);
            UiKit.fittedText(g, font, initial, mid, (int) centerY + 3, 20, accent, true);
        }
        if (winner) SkinStage.pedestal(g, mid, feet, size * .6f, UiKit.ACCENT, time, motion, true);
        String label = winner ? "Ganador" : loser ? "Derrotado" : neutralLabel;
        UiKit.fittedText(g, font, name, mid, y2 - 21, x2 - x1 - 8, winner ? UiKit.ACCENT_LIGHT : UiKit.TEXT_DARK, true);
        UiKit.fittedText(g, font, label, mid, y2 - 11, x2 - x1 - 8, accent, true);
    }
}
