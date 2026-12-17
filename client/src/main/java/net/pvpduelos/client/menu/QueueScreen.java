package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.menu.Session.QueueKey;
import net.pvpduelos.client.ui.UiKit;

final class QueueScreen extends DuelPanel {
    private Button lastDuel;
    private Card activeSearch;

    QueueScreen(Screen parent) {
        super("Duelos PvP", "Elige el tipo de partida", parent);
    }

    @Override
    protected void init() {
        int gap = height >= 200 ? 6 : 3;
        int row = height >= 250 ? 28 : 20;
        boolean tryPvP = TryPvPBridge.canOpenHome(minecraft);
        boolean searching = tryPvP && !Session.LOBBY_PRESENTATION.queueLabel().isEmpty();
        int fixed = 50 + (tryPvP && !searching ? 1 : 2) * (row + gap);
        int modeHeight = Math.clamp(height - fixed - 8, 24, 116);
        layout(410, fixed + modeHeight);
        int cardWidth = (panelWidth - 30) / 2;
        int rankedWidth = panelWidth >= 340 ? cardWidth + 18 : cardWidth;
        int casualWidth = panelWidth - 30 - rankedWidth;
        Runnable openUnranked = tryPvP ? () -> TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.NORMAL)
                : () -> minecraft.gui.setScreen(new ModesScreen(Queue.UNRANKED, this));
        int second = left + 18 + cardWidth;
        int casualX = left + 18 + rankedWidth;
        if (modeHeight >= 57 && casualWidth >= 85) {
            bigTile("Ranked", tryPvP ? "Series competitivas de TryPvP" : "Sube de rango · Elo en juego", "ranked", Items.GOLDEN_SWORD,
                    tryPvP ? () -> "Tiers por modo" : this::rankedStat, tryPvP ? null : QueueScreen::bestTier, UiKit.ACCENT,
                    this::openRanked, left + 12, top + 42, rankedWidth, modeHeight);
            bigTile("Unranked", tryPvP ? "Partidas normales de TryPvP" : "Practica sin perder Elo", "unranked", Items.IRON_SWORD,
                    tryPvP ? () -> "Categorías de combate" : () -> queuedLabel(false), null, Queue.UNRANKED_TINT,
                    openUnranked, casualX, top + 42, casualWidth, modeHeight);
        } else {
            addRenderableWidget(new Card("Ranked", () -> tryPvP ? "Tiers por modo" : "Con Elo", Items.GOLDEN_SWORD, UiKit.ACCENT,
                    this::openRanked, left + 12, top + 42, rankedWidth, modeHeight).hdIcon("ranked"));
            addRenderableWidget(new Card("Unranked", () -> tryPvP ? "Partidas normales" : "Sin Elo", Items.IRON_SWORD, Queue.UNRANKED_TINT,
                    openUnranked, casualX, top + 42, casualWidth, modeHeight).hdIcon("unranked"));
        }
        int controls = top + 42 + modeHeight + gap;
        int step = row + gap;
        addRenderableWidget(new Card("Mi perfil", () -> tryPvP ? "Tu progreso por modo" : "Elo, rango, temporada e historial",
                Items.EXPERIENCE_BOTTLE, 0xFF8FD3A8,
                tryPvP ? () -> TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.PROFILE)
                        : () -> minecraft.gui.setScreen(new EloScreen(this)),
                left + 12, controls, cardWidth, row).hdIcon("elo"));
        lastDuel = addRenderableWidget(new Card("Último duelo", this::lastDuelLabel, Items.CLOCK, 0xFFE0A36E,
                this::openLastDuel, second, controls, cardWidth, row).hdIcon("last_duel"));
        lastDuel.active = Session.COMBAT.lastResult() != null || Session.validRematch(Session.rematchOffer);
        activeSearch = null;
        if (searching) {
            activeSearch = addRenderableWidget(new Card("Búsqueda activa", () -> "Ver tiempo y estado de la cola",
                    Session.LOBBY_PRESENTATION.searchIcon(), Session.LOBBY_PRESENTATION.searchAccent(),
                    () -> {
                        if (!Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) {
                            minecraft.gui.setScreen(new ActiveQueueScreen(this));
                        }
                    }, left + 12, controls + step, panelWidth - 24, row).hero());
            updateSearchCard();
        } else if (!tryPvP) {
            addRenderableWidget(new Card("Observar duelos", () -> "Mira partidas Unranked en curso", Items.SPYGLASS, 0xFF79D3EA,
                    () -> minecraft.gui.setScreen(new ObserveScreen(this)), left + 12, controls + step, panelWidth - 24, row)
                    .hdIcon("observe"));
        }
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
        if (result != null) minecraft.gui.setScreen(new ResultScreen(result, this));
        else if (Session.validRematch(Session.rematchOffer)) minecraft.gui.setScreen(new RematchScreen(this, Session.rematchOffer));
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        lastDuel.active = Session.COMBAT.lastResult() != null || Session.validRematch(Session.rematchOffer);
        updateSearchCard();
    }

    private void updateSearchCard() {
        if (activeSearch == null) return;
        String queue = Session.LOBBY_PRESENTATION.queueLabel();
        activeSearch.active = !queue.isEmpty();
        String title = activeSearch.active ? "Buscando · " + queue : "Ya no estás en cola";
        if (!title.equals(activeSearch.getMessage().getString())) activeSearch.setMessage(Component.literal(title));
    }

    private void openRanked() {
        if (TryPvPBridge.canOpenHome(minecraft)) {
            TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.TIERS);
            return;
        }
        Session.PLACEMENTS.clear();
        minecraft.gui.setScreen(new ModesScreen(Queue.RANKED, this));
        if (minecraft.getConnection() != null) {
            minecraft.getConnection().sendCommand("pvpduelos perfil");
        }
    }
}
