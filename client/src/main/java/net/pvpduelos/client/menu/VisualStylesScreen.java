package net.pvpduelos.client.menu;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ClientSettings.MenuFont;
import net.pvpduelos.client.ClientSettings.MenuTheme;
import net.pvpduelos.client.ClientSettings.MenuTransition;
import net.pvpduelos.client.ClientSettings.PoseStyle;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

final class VisualStylesScreen extends DuelPanel {
    private static final int GAP = 6;
    private enum Group {
        THEMES("Temas"), FONTS("Letras"), POSES("Animaciones"), TRANSITIONS("Transiciones");

        final String label;

        Group(String label) {
            this.label = label;
        }
    }

    private record Choice(String name, MenuTheme palette, MenuFont typeface, BooleanSupplier selected, Runnable apply) {}

    private Group group = Group.THEMES;
    private int previewX;
    private int previewY;
    private int previewRight;
    private int previewBottom;
    private boolean widePreview;
    private long previewStarted;
    private int previewIndex;
    private ItemStack previewItem = ItemStack.EMPTY;
    private final SkinStage skin = new SkinStage();
    private Portrait portrait;

    VisualStylesScreen(Screen parent) {
        super("Estilos", "Personaliza la interfaz", parent);
    }

    @Override
    protected void init() {
        var choices = choices();
        boolean wide = width >= 420 && height >= 190;
        int tabColumns = width >= 235 ? 4 : 2;
        int tabsHeight = tabColumns == 4 ? 18 : 42;
        int columns = width >= 245 ? 2 : width >= 172 && height < 245 ? 2 : 1;
        int rows = Math.ceilDiv(choices.size(), columns);
        int previewHeight = wide ? 0 : 36;
        int fixed = 80 + tabsHeight + previewHeight;
        int rowHeight = Math.clamp((height - fixed - GAP * (rows - 1)) / rows, 19, 32);
        int optionHeight = rows * rowHeight + GAP * (rows - 1);
        layout(526, fixed + optionHeight);

        int x = left + 12;
        int right = left + panelWidth - 12;
        int tabsY = top + 42;
        int tabsWidth = right - x;
        Group[] groups = Group.values();
        for (int i = 0; i < groups.length; i++) {
            Group tab = groups[i];
            int col = i % tabColumns;
            int usable = tabsWidth - GAP * (tabColumns - 1);
            int start = x + col * GAP + col * usable / tabColumns;
            int tabWidth = (col + 1) * usable / tabColumns - col * usable / tabColumns;
            Button control = action(tab.label, () -> selectGroup(tab), start,
                    tabsY + i / tabColumns * (18 + GAP), tabWidth);
            if (group == tab) markTab(control);
        }

        int optionsY = tabsY + tabsHeight + 8;
        widePreview = wide;
        int optionsRight = wide ? right - 142 : right;
        int usable = optionsRight - x - GAP * (columns - 1);
        for (int i = 0; i < choices.size(); i++) {
            int col = i % columns;
            int start = x + col * GAP + col * usable / columns;
            int cell = (col + 1) * usable / columns - col * usable / columns;
            addRenderableWidget(new Option(choices.get(i), start, optionsY + i / columns * (rowHeight + GAP), cell, rowHeight));
        }

        previewX = wide ? optionsRight + 9 : x;
        previewY = wide ? optionsY : optionsY + optionHeight + 6;
        previewRight = right;
        previewBottom = top + panelHeight - 25;
        action("Atrás", this::onClose, x, top + panelHeight - 21, Math.min(110, right - x));

        if (minecraft.player != null && minecraft.level != null
                && (portrait == null || portrait.level() != minecraft.level)) {
            portrait = new Portrait(minecraft.level, minecraft.player.getGameProfile());
        }
        if (previewStarted == 0L) replayPreview();
    }

    private void selectGroup(Group next) {
        if (group != next) {
            group = next;
            rebuildWidgets();
        }
        replayPreview();
    }

    private List<Choice> choices() {
        return switch (group) {
            case THEMES -> Arrays.stream(MenuTheme.values()).map(theme -> new Choice(theme.label, theme, null,
                    () -> ClientSettings.menuTheme() == theme, () -> ClientSettings.setMenuTheme(theme))).toList();
            case FONTS -> Arrays.stream(MenuFont.values()).map(font -> new Choice(font.label, null, font,
                    () -> ClientSettings.menuFont() == font, () -> ClientSettings.setMenuFont(font))).toList();
            case POSES -> Arrays.stream(PoseStyle.values()).map(pose -> new Choice(pose.label, null, null,
                    () -> ClientSettings.poseStyle() == pose, () -> ClientSettings.setPoseStyle(pose))).toList();
            case TRANSITIONS -> Arrays.stream(MenuTransition.values()).map(transition -> new Choice(transition.label, null, null,
                    () -> ClientSettings.transition() == transition, () -> ClientSettings.setTransition(transition))).toList();
        };
    }

    private void replayPreview() {
        previewStarted = System.nanoTime();
        Mode mode = Mode.ALL[previewIndex];
        previewItem = group == Group.POSES ? new ItemStack(mode.icon()) : ItemStack.EMPTY;
        skin.perform(switch (group) {
            case POSES -> SkinStage.stanceFor(mode.command());
            case THEMES -> SkinStage.Stance.TROPHY;
            case FONTS -> SkinStage.Stance.NOD;
            case TRANSITIONS -> SkinStage.Stance.WAVE;
        }, UiKit.motion(minecraft));
    }

    @Override
    SkinStage stage() {
        return portrait == null ? null : skin;
    }

    @Override
    int[] stageArea() {
        return portrait == null ? null : new int[] {previewX, previewY, previewRight, previewBottom};
    }

    @Override
    boolean stageClicked() {
        if (group == Group.POSES) previewIndex = (previewIndex + 1) % Mode.ALL.length;
        replayPreview();
        return true;
    }

    @Override
    void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = previewX, y = previewY, right = previewRight, bottom = previewBottom;
        int w = right - x, h = bottom - y;
        if (w < 40 || h < 21) return;
        var theme = ClientSettings.menuTheme();
        var transition = ClientSettings.transition();
        float motion = UiKit.motion(minecraft);
        float previewMotion = UiKit.menuMotion(minecraft);
        float age = (System.nanoTime() - previewStarted) / 1_000_000_000f;
        float phase = age / transition.duration;
        float travel = UiKit.menuOffset(phase, previewMotion);
        UiKit.framed(g, x, y, right, bottom, 9, UiKit.mix(UiKit.OUTLINE, theme.accent, .45f), theme.surface, theme.shade);
        g.enableScissor(x + 3, y + 3, right - 3, bottom - 3);
        UiKit.cinematicSweep(g, x + 4, y + 4, right - 4, bottom - 4, theme.accent, 1,
                age / .56f, motion * .48f);
        int cx = widePreview ? (x + right) / 2 : right - 24;
        g.pose().pushMatrix();
        g.pose().translate(travel * 17f * transition.horizontal, travel * 16f * transition.vertical);
        UiKit.scaleAround(g, cx, (y + bottom) / 2f, 1f - .16f * travel * transition.zoom);
        int textX = widePreview ? cx : x + 9;
        int labelWidth = widePreview ? w - 12 : w - 52;
        boolean showMode = group == Group.POSES && portrait != null;
        UiKit.fittedText(g, font, showMode ? Mode.ALL[previewIndex].name() : "Vista previa", textX, y + 7, labelWidth, theme.accent, widePreview);
        UiKit.fittedText(g, font, showMode ? "Clic en la skin · Cambiar modo" : "PvP Duelos · 2 – 1", textX, widePreview ? bottom - 15 : y + 20,
                labelWidth, UiKit.TEXT_DARK, widePreview);
        if (portrait != null) {
            int head = widePreview ? y + 22 : y + 1;
            int foot = widePreview ? bottom - 19 : bottom - 1;
            int size = Math.clamp((foot - head - 1) / 2, 8, 37);
            float feet = (foot + head) / 2f + size * .96f;
            if (widePreview) SkinStage.pedestal(g, cx, feet, size * .60f, theme.accent, seconds(), motion, false);
            var act = skin.act(motion);
            ItemStack held = skin.heldOverride(act);
            portrait.equip(EquipmentSlot.MAINHAND, held != null ? held : previewItem);
            var rest = showMode ? SkinStage.stanceFor(Mode.ALL[previewIndex].command()) : SkinStage.Stance.IDLE;
            skin.renderPreview(g, widePreview ? x + 4 : cx - 20, head, widePreview ? right - 4 : cx + 20, foot,
                    size, .0625f, portrait, skin.update(motion), mouseX, mouseY,
                    act == null ? rest : skin.act, seconds(), act);
            if (widePreview) SkinStage.pedestal(g, cx, feet, size * .60f, theme.accent, seconds(), motion, true);
        } else {
            float mark = widePreview ? 38f : 22f;
            float lift = (float) Math.sin(age * 4f) * UiKit.lightPulse(age / .55f, motion) * ClientSettings.poseStyle().idle * 4f;
            UiIcon.draw(g, "play", cx - mark / 2f, (y + bottom - mark) / 2f + lift, mark);
        }
        g.pose().popMatrix();
        if (transition == MenuTransition.FADE && previewMotion > 0f) {
            g.fill(x + 3, y + 3, right - 3, bottom - 3,
                    UiKit.alpha(theme.shade, (1f - UiKit.settle(phase)) * previewMotion * .78f));
        }
        g.disableScissor();
    }

    private final class Option extends Button {
        private final Choice choice;
        private final Hover hover = new Hover();
        private boolean wasSelected;
        private long selectedAt;

        Option(Choice choice, int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(choice.name()), ignored -> {
                choice.apply().run();
                replayPreview();
            }, DEFAULT_NARRATION);
            this.choice = choice;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean selected = choice.selected().getAsBoolean();
            boolean focused = isFocused() && minecraft.getLastInputType().isKeyboard();
            boolean pointed = isMouseOver(mouseX, mouseY) || focused;
            hover.entered(pointed);
            float highlight = hover.update(pointed);
            if (selected && !wasSelected) selectedAt = System.nanoTime();
            wasSelected = selected;
            float motion = UiKit.motion(minecraft);
            float phase = (System.nanoTime() - selectedAt) / 410_000_000f;
            int x = getX(), y = getY(), right = x + getWidth(), bottom = y + getHeight();
            int accent = choice.palette() == null ? ClientSettings.menuTheme().accent : choice.palette().accent;
            float edge = selected ? .80f : .28f + .35f * highlight;
            if (focused) edge = Math.max(edge, .85f);
            UiKit.framed(g, x, y, right, bottom, 6, UiKit.mix(UiKit.OUTLINE, accent, edge),
                    UiKit.mix(0xFF181A22, accent, selected ? .20f : .055f + highlight * .09f), UiKit.PANEL_SHADE);
            int centerY = (y + bottom) / 2;
            if (selected) {
                int span = Math.round((getWidth() - 14) * (1f - motion + motion * UiKit.settle(phase)));
                if (span > 0) UiKit.fadeLine(g, x + 7, x + 7 + span, bottom - 2, accent, .09f, .49f);
            }
            int inset = 7;
            if (choice.palette() != null && getWidth() >= 64) {
                g.pose().pushMatrix();
                Hover.animateIcon(g, x + 11, centerY, hover.phase(), highlight * motion, -1f);
                UiKit.round(g, x + 6, centerY - 5, x + 16, centerY + 5, 3, accent);
                g.pose().popMatrix();
                inset = 21;
            }
            int textWidth = getWidth() - inset - (selected ? 17 : 7);
            if (choice.typeface() == null) {
                UiKit.fittedText(g, font, choice.name(), x + inset, centerY - 4, textWidth, UiKit.TEXT_DARK, false);
            } else if (textWidth > 0) {
                var label = UiKit.fontSample(choice.name(), choice.typeface());
                float fit = Math.min(1f, textWidth / (float) Math.max(1, font.width(label)));
                g.pose().pushMatrix();
                UiKit.scaleAround(g, x + inset, centerY, fit);
                g.text(font, label, x + inset, centerY - 4, UiKit.TEXT_DARK, false);
                g.pose().popMatrix();
            }
            if (selected) {
                g.pose().pushMatrix();
                UiKit.scaleAround(g, right - 10, centerY, 1f + .35f * UiKit.lightPulse(phase, motion));
                UiKit.fittedText(g, font, "✓", right - 10, centerY - 4, 9, accent, true);
                g.pose().popMatrix();
            }
        }
    }
}
