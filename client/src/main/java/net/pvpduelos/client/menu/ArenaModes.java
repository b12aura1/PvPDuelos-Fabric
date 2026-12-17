package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.pvpduelos.client.ui.UiKit;

final class ArenaModes extends DuelPanel {
    private final List<Card> arenas = new ArrayList<>();
    private Button kits;
    private String requestId;
    private Mode opening;
    private long openedRequestAt;
    private String error;

    ArenaModes() {
        super("Editor de arenas", "Elige el modo que quieres editar", null);
    }

    @Override
    protected void init() {
        arenas.clear();
        int row = Math.clamp((height - 85) / 2, 22, 34);
        layout(374, 82 + 2 * row);
        int cardWidth = (panelWidth - 36) / 3;
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            int x = left + 12 + (i % 3) * (cardWidth + 6);
            int y = top + 42 + (i / 3) * (row + 5);
            arenas.add(addRenderableWidget(new Card(mode.name(),
                    () -> Session.arenaStates.getOrDefault(mode.command(), "Abrir arena"), mode.icon(), mode.accent(),
                    () -> openArena(mode), x, y, cardWidth, row).emblem(mode.command())));
        }
        int half = (panelWidth - 30) / 2;
        int footer = top + panelHeight - 24;
        action("Cerrar", this::onClose, left + 12, footer, half);
        kits = action("Kits del torneo", () -> minecraft.gui.setScreen(new FeatureModes(FeatureModes.Feature.TOURNAMENT_KITS, this)),
                left + 18 + half, footer, half);
        updateArenaButtons();
    }

    private void openArena(Mode mode) {
        if (opening != null) return;
        String command = "modmenu editar " + mode.command();
        if (!Session.arenaEditAcknowledgements) {
            sendCommand(command);
            return;
        }
        opening = mode;
        error = null;
        requestId = UUID.randomUUID().toString();
        openedRequestAt = System.nanoTime();
        updateArenaButtons();
        request(command + " " + requestId);
    }

    void editFailed(String id, String reason) {
        if (!id.equals(requestId)) return;
        opening = null;
        requestId = null;
        error = reason;
        updateArenaButtons();
    }

    @Override
    String subtitle() {
        if (opening != null) return "Abriendo " + opening.name() + "…";
        return error == null ? super.subtitle() : error;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (opening == null) return;
        long age = System.nanoTime() - openedRequestAt;
        if (age >= 7_000_000_000L) {
            editFailed(requestId, "Paper no confirmó la entrada. Puedes reintentar.");
            request("modmenu estado");
            return;
        }
        for (int i = 0; i < Mode.ALL.length; i++) {
            if (opening != Mode.ALL[i]) continue;
            Card card = arenas.get(i);
            int x = card.visualLeft() + 5;
            int right = x + card.getWidth() - 10;
            int y = card.visualBottom() - 3;
            float motion = UiKit.motion(minecraft);
            float phase = (age % 900_000_000L) / 900_000_000f;
            UiKit.fadeLine(graphics, x, right, y, UiKit.alpha(opening.accent(), .46f), .18f, .18f);
            if (motion > 0f) {
                int tip = x + Math.round((right - x) * phase);
                UiKit.glow(graphics, tip, y, 6f, UiKit.alpha(opening.accent(), .65f * motion));
            }
            break;
        }
    }

    private void updateArenaButtons() {
        boolean ready = opening == null;
        arenas.forEach(card -> card.active = ready);
        kits.active = ready;
    }
}
