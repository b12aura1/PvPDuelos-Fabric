package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class SendChallengeScreen extends DuelPanel {
    final boolean teams;
    private EditBox recipient;
    private Button sendButton;
    private Mode selected = Mode.ALL[0];
    private String feedback = "";
    private long waitingSince;

    SendChallengeScreen(Screen parent) {
        this(parent, false);
    }

    SendChallengeScreen(Screen parent, boolean teams) {
        super(teams ? "Retar a una party" : "Enviar reto",
                teams ? "Elige líder rival y modalidad" : "Elige rival y modalidad Unranked", parent);
        this.teams = teams;
    }

    @Override
    protected void init() {
        String savedName = recipient == null ? "" : recipient.getValue();
        stageWidth = width >= 600 && minecraft.level != null ? 130 : 0;
        layout(420 + stageWidth, 164);
        int inner = panelWidth - 24 - stageWidth;
        int half = (inner - 6) / 2;
        recipient = new EditBox(font, left + 12, top + 43, inner, 18, Component.literal("Nombre del rival"));
        recipient.setMaxLength(16);
        recipient.setHint(Component.literal(teams ? "Nombre del líder rival" : "Nombre del rival"));
        recipient.setValue(savedName);
        addRenderableWidget(recipient);
        int column = (inner - 12) / 3;
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            addRenderableWidget(new Card(mode.name(), null, mode.icon(), mode.accent(), () -> {
                selected = mode;
                feedback = "";
            }, left + 12 + (i % 3) * (column + 6), top + 68 + (i / 3) * 25, column, 22).emblem(mode.command()));
        }
        action("Atrás", this::onClose, left + 12, top + 140, half);
        sendButton = action("Retar", this::submit, left + 18 + half, top + 140, half);
    }

    private void submit() {
        if (waitingSince != 0) return;
        String name = recipient.getValue();
        if (!Players.validName(name)) {
            feedback = "Escribe un nombre de Minecraft válido.";
            return;
        }
        feedback = "Enviando reto…";
        waitingSince = System.nanoTime();
        sendButton.active = false;
        request((teams ? "pvpduelos party retar " : "pvpduelos retar ") + name + " " + selected.command());
    }

    void complete(String message) {
        waitingSince = 0;
        feedback = message;
        sendButton.active = true;
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (waitingSince != 0 && System.nanoTime() - waitingSince >= 5_000_000_000L) {
            complete("Sin respuesta. Revisa el chat o vuelve a intentarlo.");
        }
        sendButton.active = waitingSince == 0;
        String status = feedback.isEmpty() ? "Modo seleccionado: " + selected.name() : feedback;
        int inner = panelWidth - 24 - stageWidth;
        graphics.drawCenteredString(font, UiKit.text(font.plainSubstrByWidth(status, inner)),
                left + 12 + inner / 2, top + 119, UiKit.TEXT_MUTED);
        if (stageWidth > 0) renderRival(graphics, mouseX, mouseY);
    }

    private int stageWidth;
    private Portrait rival;
    private String rivalName = "";
    private Mode equipped;

    /** Escenario con la skin del rival escrito (si está conectado), sujetando el arma del modo elegido. */
    private void renderRival(GuiGraphics g, int mouseX, int mouseY) {
        int x1 = left + panelWidth - 12 - stageWidth + 6;
        int x2 = left + panelWidth - 12;
        int y1 = top + 43;
        int y2 = top + 158;
        int accent = selected.accent();
        UiKit.framed(g, x1, y1, x2, y2, 8, UiKit.mix(UiKit.OUTLINE, accent, .45f), 0xFF1D1E23, UiKit.PANEL);
        UiKit.stageGlow(g, x1, y1, x2, y2, accent, 1f);
        String name = recipient == null ? "" : recipient.getValue().trim();
        if (!name.equalsIgnoreCase(rivalName)) {
            rivalName = name;
            var info = Players.validName(name) ? Players.playerInfo(name) : null;
            rival = info == null || minecraft.level == null ? null : new Portrait(minecraft.level, info.getProfile());
            equipped = null;
        }
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        int mid = (x1 + x2) / 2;
        int size = Math.max(12, Math.min(40, (y2 - y1 - 30) / 2));
        int areaTop = y1 + 4;
        int areaBottom = y2 - 18;
        float feet = (areaTop + areaBottom) / 2f + size * .96f;
        SkinStage.pedestal(g, mid, feet, size * .6f, accent, time, motion, false);
        if (rival != null) {
            if (equipped != selected) {
                rival.equip(EquipmentSlot.MAINHAND, new ItemStack(selected.icon()));
                equipped = selected;
            }
            SkinStage.renderLookingAt(g, x1 + 4, areaTop, x2 - 4, areaBottom, size, .0625f, rival,
                    (float) Math.sin(time * .7) * 10f * motion, mouseX, mouseY, SkinStage.Stance.IDLE, time);
        } else {
            UiKit.glow(g, mid, feet - size, size * 1.2f, UiKit.alpha(accent, .12f));
            UiKit.fittedText(g, font, "?", mid, Math.round(feet - size) - 4, 20, UiKit.alpha(UiKit.TEXT_MUTED, .8f), true);
        }
        SkinStage.pedestal(g, mid, feet, size * .6f, accent, time, motion, true);
        UiKit.fittedText(g, font, rival != null ? name : "Escribe un rival conectado", mid, y2 - 13, x2 - x1 - 8,
                rival != null ? UiKit.mix(UiKit.TEXT_DARK, accent, .4f) : UiKit.TEXT_MUTED, true);
    }
}
