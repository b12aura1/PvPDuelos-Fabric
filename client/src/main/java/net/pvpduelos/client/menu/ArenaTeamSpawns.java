package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.Items;

final class ArenaTeamSpawns extends DuelPanel {
    private final ArenaEditor editor;
    private Button visitRed;
    private Button visitBlue;
    private Button clear;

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
        addRenderableWidget(new Card("P3 · Equipo rojo", () -> status(true), Items.RED_BANNER,
                0xFFFF9D9D, () -> sendCommand("modmenu punto 3"), leftButton, top + 43, half, 34));
        addRenderableWidget(new Card("P4 · Equipo azul", () -> status(false), Items.BLUE_BANNER,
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
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        updateButtons();
    }

    private void updateButtons() {
        var current = editor.draft();
        visitRed.active = current != null && "READY".equals(current.third());
        visitBlue.active = current != null && "READY".equals(current.fourth());
        clear.active = current != null && current.teamSpawns()
                && (!"MISSING".equals(current.third()) || !"MISSING".equals(current.fourth()));
    }
}
