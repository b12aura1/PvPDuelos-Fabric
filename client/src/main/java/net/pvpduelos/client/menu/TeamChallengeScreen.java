package net.pvpduelos.client.menu;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.ProfileScreen.ProfileTab;
import net.pvpduelos.client.menu.Session.TeamChallengeView;
import net.pvpduelos.client.menu.Session.TeamMember;
import net.pvpduelos.client.ui.UiKit;

final class TeamChallengeScreen extends DuelPanel {
    private Button confirm;
    private Button decline;
    private Button challenge;
    private Button duoStats;
    private long waitingSince;
    private String feedback = "";

    TeamChallengeScreen(Screen parent) {
        super("2 contra 2", "Retos entre parties", parent);
    }

    @Override
    protected void init() {
        layout(386, 146);
        int width = (panelWidth - 34) / 3;
        int x = left + 12;
        int y = top + 121;
        action("Atrás", this::onClose, x, y, width);
        decline = action("Declinar", () -> answer(false), x + width + 5, y, width);
        duoStats = action("Mi dúo", () -> minecraft.gui.setScreen(new ProfileScreen(this, ProfileTab.SEASON, true)),
                x + width + 5, y, width);
        confirm = action("Confirmar", () -> answer(true), x + 2 * (width + 5), y, width);
        challenge = action("Nuevo reto", () -> minecraft.gui.setScreen(new SendChallengeScreen(this, true)),
                x + 2 * (width + 5), y, width);
        updateButtons(Session.activeTeamChallenge());
        request("pvpduelos party equipos");
    }

    void receive(String message) {
        waitingSince = 0;
        if (!message.isEmpty() || Session.activeTeamChallenge() == null) feedback = message;
    }

    private boolean canChallenge() {
        return Session.partyView != null && Session.partyView.leader() && Session.partyView.members().size() == 2;
    }

    private void answer(boolean accept) {
        var offer = Session.activeTeamChallenge();
        if (offer == null || waitingSince != 0 || accept && offer.selfReady() && !offer.allReady()) return;
        waitingSince = System.nanoTime();
        feedback = "";
        request("pvpduelos party " + (accept ? "listo " : "declinar ") + offer.id());
    }

    private void updateButtons(TeamChallengeView offer) {
        boolean active = offer != null;
        boolean waiting = waitingSince != 0;
        challenge.visible = !active;
        challenge.active = !active && canChallenge();
        duoStats.visible = !active;
        duoStats.active = !active && Session.partyView != null && Session.partyView.members().size() == 2;
        decline.visible = active;
        decline.active = active && !waiting;
        confirm.visible = active;
        confirm.active = active && !waiting && (!offer.selfReady() || offer.allReady());
        String label = !active || !offer.selfReady() ? "Confirmar" : offer.allReady() ? "Reintentar" : "Confirmado";
        if (!label.equals(confirm.getMessage().getString())) confirm.setMessage(Component.literal(label));
    }

    @Override
    String subtitle() {
        var offer = Session.activeTeamChallenge();
        return offer == null ? super.subtitle()
                : offer.mode().name() + "  ·  " + offer.readyCount() + "/4 listos  ·  " + offer.secondsLeft() + " s";
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (waitingSince != 0 && System.nanoTime() - waitingSince >= 4_000_000_000L) {
            waitingSince = 0;
            feedback = "Sin respuesta. Consultando el reto…";
            request("pvpduelos party equipos");
        }
        var offer = Session.activeTeamChallenge();
        updateButtons(offer);
        int center = left + panelWidth / 2;
        int available = panelWidth - 24;
        if (offer == null) {
            String message = canChallenge() ? "Sin retos pendientes." : "Una party de dos necesita que su líder envíe el reto.";
            UiKit.fittedText(graphics, font, message, center, top + 66, available, UiKit.TEXT_DARK, true);
        } else {
            int sideWidth = (available - 8) / 2;
            renderSide(graphics, offer.red(), "Equipo rojo", 0xFFE99B92, left + 12, top + 43, sideWidth);
            renderSide(graphics, offer.blue(), "Equipo azul", 0xFFA0BFFF, left + 20 + sideWidth, top + 43, sideWidth);
        }
        String status = waitingSince != 0 ? "Esperando respuesta…" : feedback;
        UiKit.fittedText(graphics, font, status, center, top + 106, available, UiKit.TEXT_MUTED, true);
    }

    private void renderSide(GuiGraphicsExtractor graphics, List<TeamMember> side, String label, int color, int x, int y, int width) {
        UiKit.framed(graphics, x, y, x + width, y + 58, 7,
                UiKit.mix(UiKit.OUTLINE, color, .33f), UiKit.mix(UiKit.PANEL_LIGHT, color, .13f), UiKit.PANEL_SHADE);
        UiKit.cinematicSweep(graphics, x + 4, y + 2, x + width - 4, y + 55,
                color, x < left + panelWidth / 2 ? 1 : -1, seconds() / .52f, UiKit.motion(minecraft) * .48f);
        UiKit.fittedText(graphics, font, label, x + 7, y + 5, width - 14, color, false);
        int segment = (width - 18) / 2;
        for (int i = 0; i < 2 && segment >= 6; i++) {
            int start = x + 7 + i * (segment + 4);
            boolean ready = i < side.size() && side.get(i).ready();
            UiKit.round(graphics, start, y + 53, start + segment, y + 55, 1,
                    ready ? color : UiKit.WELL_EDGE);
        }
        for (int i = 0; i < side.size(); i++) {
            TeamMember member = side.get(i);
            var connection = minecraft.getConnection();
            var info = connection == null || width < 87 ? null : Players.playerInfo(member.name());
            int row = y + 20 + i * 18;
            if (info != null) PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), x + 7, row - 1, 12);
            int textX = x + (info == null ? 7 : 23);
            int right = x + width - 7;
            if (member.ready()) {
                graphics.fill(right - 6, row + 4, right - 4, row + 7, 0xFF9FD5AC);
                graphics.fill(right - 4, row + 2, right - 1, row + 5, 0xFF9FD5AC);
            } else {
                UiKit.round(graphics, right - 6, row + 3, right, row + 5, 1, UiKit.ACCENT_LIGHT);
            }
            String name = member.name() + (member.self() ? " · Tú" : "");
            UiKit.fittedText(graphics, font, name, textX, row, right - 9 - textX, UiKit.TEXT_DARK, false);
        }
    }
}
