package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.UiKit;

final class ArenaTeamSpawns extends DuelPanel {
    private final ArenaEditor editor;
    private Button visitRed;
    private Button visitBlue;
    private Button clear;
    private Card red;
    private Card blue;

    ArenaTeamSpawns(ArenaEditor editor) {
        super("Apariciones de equipo", "Arena · " + editor.mode.name(), editor);
        this.editor = editor;
    }

    @Override
    protected void init() {
        layout(374, 132);
        int leftButton = left + 12;
        int half = (panelWidth - 30) / 2;
        int rightButton = left + 18 + half;
        red = addRenderableWidget(new Card("P3 · Equipo rojo", () -> status(true), Items.BANNER.red(),
                0xFFFF9D9D, () -> sendCommand("modmenu punto 3"), leftButton, top + 43, half, 34));
        blue = addRenderableWidget(new Card("P4 · Equipo azul", () -> status(false), Items.BANNER.blue(),
                0xFF8EB8FF, () -> sendCommand("modmenu punto 4"), rightButton, top + 43, half, 34));
        visitRed = action("Ver P3", () -> sendCommand("modmenu verpunto 3"), leftButton, top + 82, half);
        visitBlue = action("Ver P4", () -> sendCommand("modmenu verpunto 4"), rightButton, top + 82, half);
        action("Volver", this::onClose, leftButton, top + 105, half);
        clear = action("Retirar P3 y P4", () -> request("modmenu quitarpareja"), rightButton, top + 105, half);
        updateButtons();
    }

    @Override
    String subtitle() {
        var current = editor.draft();
        return current != null && !current.issue().isEmpty() ? current.issue() : super.subtitle();
    }

    private String status(boolean red) {
        var current = editor.draft();
        String point = current == null ? null : red ? current.third() : current.fourth();
        if ("READY".equals(point)) return "Marcada y segura";
        if ("UNSAFE".equals(point)) return "Revisa esta aparición";
        return "Sin marcar";
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        updateButtons();
        var draft = editor.draft();
        if (draft == null) return;
        pointStatus(graphics, red, draft.third(), 0xFFFF9D9D);
        pointStatus(graphics, blue, draft.fourth(), 0xFF8EB8FF);
    }

    private void pointStatus(GuiGraphicsExtractor g, Card card, String status, int tone) {
        int color = switch (status) {
            case "READY" -> tone;
            case "UNSAFE" -> 0xFFF2AA76;
            case null, default -> UiKit.TEXT_MUTED;
        };
        int x = card.visualLeft() + 7;
        UiKit.fadeLine(g, x, x + card.getWidth() - 14, card.visualBottom() - 2, color, .36f, .36f);
    }
    private void updateButtons() {
        var current = editor.draft();
        visitRed.active = current != null && "READY".equals(current.third());
        visitBlue.active = current != null && "READY".equals(current.fourth());
        clear.active = current != null && current.teamSpawns()
                && (!"MISSING".equals(current.third()) || !"MISSING".equals(current.fourth()));
    }
}
