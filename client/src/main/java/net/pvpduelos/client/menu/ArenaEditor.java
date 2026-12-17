package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.menu.Session.ArenaDraft;
import net.pvpduelos.client.ui.UiKit;

final class ArenaEditor extends DuelPanel {
    final Mode mode;
    private final List<Card> edits = new ArrayList<>();
    private Card publish;
    private Button previewLimits;
    private Button previewFirst;
    private Button previewSecond;
    private Button teamSpawns;
    private String publishingId;
    private long publishingSince;
    private String feedback;

    ArenaEditor(Mode mode) {
        super("Arena · " + mode.name(), "Marca las apariciones mirando hacia el rival", null);
        this.mode = mode;
    }

    @Override
    protected void init() {
        edits.clear();
        int gap = height >= 165 ? 7 : 4;
        var current = draft();
        boolean hasTeamSpawns = current != null && current.teamSpawns();
        int fixed = 89 + 2 * gap + (hasTeamSpawns ? 22 : 0);
        int row = Math.clamp((height - fixed) / 3, 17, 37);
        layout(374, fixed + row * 3);
        int cardWidth = (panelWidth - 30) / 2;
        int first = left + 12;
        int second = left + 18 + cardWidth;
        int start = top + 61;
        int step = row + gap;
        tool("Aparición 1", () -> pointStatus(true), Items.BANNER.red(), 0xFFFF9D9D, "punto 1", first, start, cardWidth, row);
        tool("Aparición 2", () -> pointStatus(false), Items.BANNER.blue(), 0xFF8EB8FF, "punto 2", second, start, cardWidth, row);
        tool("Esquina 1", () -> cornerStatus(true), Items.TARGET, UiKit.ACCENT, "esquina 1", first, start + step, cardWidth, row);
        tool("Esquina 2", () -> cornerStatus(false), Items.TARGET, UiKit.ACCENT, "esquina 2", second, start + step, cardWidth, row);
        publish = addRenderableWidget(new Card("Publicar arena", () -> "Guardar el borrador", Items.WRITABLE_BOOK,
                0xFF86E9B9, this::publishArena, first, start + 2 * step, cardWidth, row));
        edits.add(addRenderableWidget(new Card("Cancelar edición", () -> "Revisar antes de salir", Items.BARRIER,
                0xFFFFA978, () -> minecraft.gui.setScreen(new DiscardArenaScreen(this)),
                second, start + 2 * step, cardWidth, row)));
        int footer = top + panelHeight - 23;
        teamSpawns = hasTeamSpawns ? action("Apariciones de equipo", () -> minecraft.gui.setScreen(new ArenaTeamSpawns(this)),
                first, footer - 22, panelWidth - 24) : null;
        previewFirst = null;
        previewSecond = null;
        if (current != null && current.spawnPreview()) {
            int buttonWidth = (panelWidth - 39) / 4;
            int buttonStep = buttonWidth + 5;
            action("Volver", this::onClose, first, footer, buttonWidth);
            previewFirst = action("Ver P1", () -> sendCommand("modmenu verpunto 1"), first + buttonStep, footer, buttonWidth);
            previewSecond = action("Ver P2", () -> sendCommand("modmenu verpunto 2"), first + 2 * buttonStep, footer, buttonWidth);
            previewLimits = action("Ver límites", () -> sendCommand("modmenu limites"), first + 3 * buttonStep, footer, buttonWidth);
        } else {
            action("Volver al mundo", this::onClose, first, footer, cardWidth);
            previewLimits = action("Ver límites", () -> sendCommand("modmenu limites"), second, footer, cardWidth);
        }
        if (draft() != null) request("modmenu borrador");
        updateButtons();
    }

    ArenaDraft draft() {
        return Session.arenaDraft != null && mode.command().equals(Session.arenaDraft.mode()) ? Session.arenaDraft : null;
    }

    private String pointStatus(boolean first) {
        var data = draft();
        if (data == null) return "Usar mi posición y mirada";
        return switch (first ? data.first() : data.second()) {
            case "READY" -> "Marcada y segura";
            case "UNSAFE" -> "Revisa esta aparición";
            default -> "Sin marcar";
        };
    }

    private String cornerStatus(boolean first) {
        var data = draft();
        if (data == null) return "Marcar límite";
        return (first ? data.cornerOne() : data.cornerTwo()) ? "Marcada" : "Sin marcar";
    }

    @Override
    String subtitle() {
        if (publishingId != null) return "Publicando arena…";
        if (feedback != null) return feedback;
        var data = draft();
        if (data == null) return super.subtitle();
        if (!data.issue().isEmpty()) return data.issue();
        return data.cornerOne() && data.cornerTwo() ? "Lista para publicar" : "Lista para publicar sin límites";
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (publishingId != null && System.nanoTime() - publishingSince >= 8_000_000_000L) {
            publishingId = null;
            feedback = "Sin confirmación. Puedes volver a intentar.";
            request("modmenu borrador");
        }
        updateButtons();
        var data = draft();
        if (data == null) return;
        int width = (panelWidth - 34) / 3;
        arenaCheck(graphics, left + 12, width, "P1", data.first(), 0xFFFF9D9D);
        arenaCheck(graphics, left + 17 + width, width, "P2", data.second(), 0xFF8EB8FF);
        String bounds = data.cornerOne() && data.cornerTwo() ? "READY"
                : data.cornerOne() || data.cornerTwo() ? "UNSAFE" : "OPTIONAL";
        arenaCheck(graphics, left + 22 + 2 * width, width, "Límites", bounds, UiKit.ACCENT_LIGHT);
    }

    private void arenaCheck(GuiGraphicsExtractor graphics, int x, int width, String label, String status, int accent) {
        int color = switch (status) {
            case "READY" -> accent;
            case "UNSAFE" -> 0xFFF2A97D;
            default -> UiKit.TEXT_MUTED;
        };
        String state = switch (status) {
            case "READY" -> "Listo";
            case "UNSAFE" -> "Revisar";
            case "OPTIONAL" -> "Opcional";
            default -> "Falta";
        };
        UiKit.framed(graphics, x, top + 42, x + width, top + 56, 5,
                UiKit.mix(UiKit.WELL_EDGE, color, .44f), UiKit.mix(UiKit.WELL, color, .11f), UiKit.PANEL_SHADE);
        if (width >= 45) {
            float pulse = "UNSAFE".equals(status) ? UiKit.lightPulse(seconds() % 1.7f / 1.7f, UiKit.motion(minecraft)) : 0f;
            UiKit.round(graphics, x + 5, top + 47, x + 9, top + 51, 2, color);
            UiKit.glow(graphics, x + 7, top + 49, 7f, UiKit.alpha(color, .2f + .25f * pulse));
        }
        int inset = width >= 45 ? 11 : 3;
        UiKit.fittedText(graphics, font, label + " · " + state, x + (width + inset) / 2, top + 45, width - inset - 3, color, true);
    }

    private void publishArena() {
        if (publishingId != null) return;
        var data = draft();
        if (data != null && !data.issue().isEmpty()) return;
        if (data == null || !data.publishAck()) {
            sendCommand("modmenu guardar");
            return;
        }
        feedback = null;
        publishingId = UUID.randomUUID().toString();
        publishingSince = System.nanoTime();
        updateButtons();
        request("modmenu guardar " + publishingId);
    }

    void publishFailed(String requestId, String reason) {
        if (!requestId.equals(publishingId)) return;
        publishingId = null;
        feedback = reason;
        updateButtons();
    }

    private void updateButtons() {
        var data = draft();
        boolean ready = publishingId == null;
        publish.active = ready && (data == null || data.issue().isEmpty());
        previewLimits.active = ready && (data == null || data.cornerOne() && data.cornerTwo());
        if (teamSpawns != null) teamSpawns.active = ready && data != null && data.teamSpawns();
        if (previewFirst != null) {
            previewFirst.active = ready && data != null && "READY".equals(data.first());
            previewSecond.active = ready && data != null && "READY".equals(data.second());
        }
        for (var card : edits) card.active = ready;
    }

    private void tool(String label, Supplier<String> detail, Item item, int accent, String command, int x, int y, int w, int h) {
        edits.add(addRenderableWidget(new Card(label, detail, item, accent,
                () -> sendCommand("modmenu " + command), x, y, w, h)));
    }
}
