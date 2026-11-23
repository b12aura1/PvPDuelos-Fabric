package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.menu.Session.QueueKey;
import net.pvpduelos.client.ui.UiKit;

final class QueueScreen extends DuelPanel {
    private Button lastDuel;

    QueueScreen(Screen parent) {
        super("Duelos PvP", "Elige el tipo de partida", parent);
    }

    private Card challenges;

    @Override
    protected void init() {
        int gap = height >= 200 ? 6 : 3;
        int row = height >= 250 ? 28 : 20;
        int fixed = 50 + 2 * (row + gap);
        int modeHeight = Math.clamp(height - fixed - 8, 24, 116);
        layout(410, fixed + modeHeight);
        int cardWidth = (panelWidth - 30) / 2;
        int rankedWidth = panelWidth >= 340 ? cardWidth + 18 : cardWidth;
        int casualWidth = panelWidth - 30 - rankedWidth;
        Runnable openUnranked = () -> minecraft.setScreen(new ModesScreen(Queue.UNRANKED, this));
        int second = left + 18 + cardWidth;
        int casualX = left + 18 + rankedWidth;
        if (modeHeight >= 57 && casualWidth >= 85) {
            bigTile("Ranked", "Sube de rango · Elo en juego", "ranked", Items.GOLDEN_SWORD,
                    this::rankedStat, QueueScreen::bestTier, UiKit.ACCENT,
                    this::openRanked, left + 12, top + 42, rankedWidth, modeHeight);
            bigTile("Unranked", "Practica sin perder Elo", "unranked", Items.IRON_SWORD,
                    () -> queuedLabel(false), null, Queue.UNRANKED_TINT,
                    openUnranked, casualX, top + 42, casualWidth, modeHeight);
        } else {
            addRenderableWidget(new Card("Ranked", () -> "Con Elo", Items.GOLDEN_SWORD, UiKit.ACCENT,
                    this::openRanked, left + 12, top + 42, rankedWidth, modeHeight).hdIcon("ranked"));
            addRenderableWidget(new Card("Unranked", () -> "Sin Elo", Items.IRON_SWORD, Queue.UNRANKED_TINT,
                    openUnranked, casualX, top + 42, casualWidth, modeHeight).hdIcon("unranked"));
        }
        int controls = top + 42 + modeHeight + gap;
        int step = row + gap;
        addRenderableWidget(new Card("Mi perfil", () -> "Elo, rango, temporada e historial", Items.EXPERIENCE_BOTTLE,
                0xFF8FD3A8, () -> minecraft.setScreen(new EloScreen(this)), left + 12, controls, cardWidth, row).hdIcon("elo"));
        lastDuel = addRenderableWidget(new Card("Último duelo", this::lastDuelLabel, Items.CLOCK, 0xFFE0A36E,
                this::openLastDuel, second, controls, cardWidth, row).hdIcon("last_duel"));
        lastDuel.active = Session.COMBAT.lastResult() != null || Session.validRematch(Session.rematchOffer);
        challenges = null;
        addRenderableWidget(new Card("Observar duelos", () -> "Mira partidas Unranked en curso", Items.SPYGLASS, 0xFF79D3EA,
                () -> minecraft.setScreen(new ObserveScreen(this)), left + 12, controls + step, panelWidth - 24, row)
                .hdIcon("observe"));
    }

    /** Mejor rango calibrado del jugador (índice de insignia), o −1. */
    static int bestTier() {
        int best = -1;
        int bestElo = Integer.MIN_VALUE;
        for (Mode mode : Mode.ALL) {
            int tier = ModeStats.modeTier(mode);
            if (tier < 0 || !(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !stats.has("elo")) continue;
            int elo = stats.get("elo").getAsInt();
            if (elo > bestElo) {
                bestElo = elo;
                best = tier;
            }
        }
        return best;
    }

    private String rankedStat() {
        String queued = queuedLabel(true);
        Mode bestMode = null;
        int bestElo = Integer.MIN_VALUE;
        for (Mode mode : Mode.ALL) {
            if (ModeStats.modeTier(mode) < 0 || !(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !stats.has("elo")) continue;
            int elo = stats.get("elo").getAsInt();
            if (elo > bestElo) {
                bestElo = elo;
                bestMode = mode;
            }
        }
        if (bestMode == null) return queued.isEmpty() ? "Calibra un modo para obtener rango" : queued;
        String best = "Mejor: " + ModeStats.profileLabel(bestMode);
        return queued.isEmpty() ? best : best + "  ·  " + queued;
    }

    /** «N en cola» sumando todos los modos de la cola, o vacío si el servidor aún no lo ha dicho. */
    private static String queuedLabel(boolean ranked) {
        int total = 0;
        boolean known = false;
        for (Mode mode : Mode.ALL) {
            Integer count = Session.queueCounts.get(new QueueKey(mode.command(), ranked));
            if (count == null) continue;
            known = true;
            total += count;
        }
        if (!known) return ranked ? "" : "Sin Elo en juego";
        return total == 0 ? "Colas vacías" : total + (total == 1 ? " jugador en cola" : " jugadores en cola");
    }

    private String lastDuelLabel() {
        var result = Session.COMBAT.lastResult();
        if (result != null) return result.title() + " contra " + result.opponent();
        return Session.validRematch(Session.rematchOffer) ? "Revancha disponible" : "Aún no has jugado";
    }

    private void openLastDuel() {
        var result = Session.COMBAT.lastResult();
        if (result != null) minecraft.setScreen(new ResultScreen(result, this));
        else if (Session.validRematch(Session.rematchOffer)) minecraft.setScreen(new RematchScreen(this, Session.rematchOffer));
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        lastDuel.active = Session.COMBAT.lastResult() != null || Session.validRematch(Session.rematchOffer);
        if (challenges != null && Session.challengeOffer != null && Session.challengeOffer.secondsLeft() > 0) {
            int x = challenges.getX() + challenges.getWidth() - 8;
            int y = challenges.getY() + 6;
            float pulse = .6f + .4f * (float) Math.sin(seconds() * 5);
            UiKit.ring(graphics, x, y, 4.5f, 4.5f, UiKit.alpha(0xFFF06A6A, .35f * pulse));
            UiKit.ring(graphics, x, y, 2.6f, 2.6f, 0xFFF06A6A);
        }
    }

    private void openRanked() {
        Session.PLACEMENTS.clear();
        minecraft.setScreen(new ModesScreen(Queue.RANKED, this));
        if (minecraft.getConnection() != null) {
            minecraft.getConnection().sendCommand("pvpduelos perfil");
        }
    }
}
