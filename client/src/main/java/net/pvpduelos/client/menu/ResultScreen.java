package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.pvpduelos.client.hud.CombatPresentation;
import net.pvpduelos.client.menu.Session.RematchOffer;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ResultScreen extends DuelPanel {
    private final CombatPresentation.Result result;
    private int summaryHeight;
    private Button rematch;

    ResultScreen(CombatPresentation.Result result, Screen parent) {
        super("Último duelo", "Resultado confirmado por el servidor", parent);
        this.result = result;
    }

    private int side;
    private Portrait self;
    private Portrait rival;

    @Override
    protected void init() {
        summaryHeight = Math.clamp(height - 70, 30, result.summaryHeight());
        boolean wide = width >= 600 && minecraft.level != null && minecraft.player != null;
        side = wide ? 104 : 0;
        layout(wide ? 560 : 360, Math.max(summaryHeight + 70, wide ? Math.min(height - 8, 170) : 0));
        if (wide) {
            self = new Portrait(minecraft.level, minecraft.player.getGameProfile());
            var connection = minecraft.getConnection();
            var info = connection == null ? null : Players.playerInfo(result.opponent());
            rival = info == null ? null : new Portrait(minecraft.level, info.getProfile());
        }
        int half = (panelWidth - 30) / 2;
        int footer = top + panelHeight - 25;
        action("Atrás", this::onClose, left + 12, footer, half);
        rematch = action("Pedir revancha", this::openRematch, left + 18 + half, footer, half);
        rematch.active = availableOffer() != null;
    }

    private RematchOffer availableOffer() {
        var offer = Session.rematchOffer;
        return Session.validRematch(offer) && offer.id().toString().equals(result.id()) ? offer : null;
    }

    private void openRematch() {
        var offer = availableOffer();
        if (offer != null) minecraft.setScreen(new RematchScreen(this, offer));
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        rematch.active = availableOffer() != null;
        int center = left + panelWidth / 2;
        int body = top + 39;
        if (side > 0) {
            boolean won = "Victoria".equals(result.title());
            boolean lost = "Derrota".equals(result.title());
            int bottom = top + panelHeight - 30;
            renderFighter(graphics, left + 10, body, left + 10 + side, bottom, self,
                    minecraft.player == null ? "" : minecraft.player.getGameProfile().name(), won, lost, true, mouseX, mouseY);
            renderFighter(graphics, left + panelWidth - 10 - side, body, left + panelWidth - 10, bottom, rival,
                    result.opponent(), lost, won, false, mouseX, mouseY);
        }
        int width = panelWidth - 16 - 2 * (side > 0 ? side + 6 : 0);
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, center, body, summaryHeight / (float) result.summaryHeight());
        float counting = UiKit.motion(minecraft) > 0f ? UiKit.ease((seconds() - .25f) / 1.05f) : 1f;
        Session.COMBAT.renderSummary(graphics, result, center, body, width, 1f, counting);
        graphics.pose().popMatrix();
    }

    /** Columna de un luchador: halo y peana si ganó, cabeza baja y fondo apagado si perdió. */
    private void renderFighter(GuiGraphics g, int x1, int y1, int x2, int y2, Portrait portrait, String name,
            boolean winner, boolean loser, boolean leftSide, int mouseX, int mouseY) {
        int accent = winner ? UiKit.ACCENT_LIGHT : loser ? 0xFF6A6470 : UiKit.TEXT_MUTED;
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        float appear = motion > 0f ? UiKit.ease((time - .15f - (leftSide ? 0f : .1f)) / .5f) : 1f;
        UiKit.framed(g, x1, y1, x2, y2, 8, UiKit.mix(UiKit.OUTLINE, accent, winner ? .6f : .2f),
                UiKit.mix(0xFF1A1B20, accent, winner ? .10f : .02f), UiKit.PANEL);
        if (winner) UiKit.stageGlow(g, x1, y1, x2, y2, UiKit.ACCENT, 1.2f);
        int mid = (x1 + x2) / 2;
        int size = Math.min(40, (y2 - y1 - 30) / 2);
        float feet = y2 - 24;
        float centerY = feet - size * .96f;
        if (winner) SkinStage.pedestal(g, mid, feet, size * .6f, UiKit.ACCENT, time, motion, false);
        if (portrait != null && appear > .05f) {
            float yaw = (leftSide ? -22f : 22f) + (float) Math.sin(time * .8f) * 4f * motion;
            float lift = (1f - appear) * 10f;
            SkinStage.render(g, x1 + 4, Math.round(y1 + 4 + lift), x2 - 4, Math.round(feet + size * .3f + lift), size, .0625f,
                    portrait, yaw, leftSide ? .6f : -.6f, loser ? 1.4f : -.2f, SkinStage.Stance.IDLE, time);
        } else if (portrait == null) {
            UiKit.fittedText(g, font, "?", mid, (int) centerY, 20, UiKit.TEXT_MUTED, true);
        }
        if (winner) SkinStage.pedestal(g, mid, feet, size * .6f, UiKit.ACCENT, time, motion, true);
        String label = winner ? "GANADOR" : loser ? "Derrota" : "Empate";
        UiKit.fittedText(g, font, name, mid, y2 - 21, x2 - x1 - 8, winner ? UiKit.ACCENT_LIGHT : UiKit.TEXT_DARK, true);
        UiKit.fittedText(g, font, label, mid, y2 - 11, x2 - x1 - 8, accent, true);
    }
}
