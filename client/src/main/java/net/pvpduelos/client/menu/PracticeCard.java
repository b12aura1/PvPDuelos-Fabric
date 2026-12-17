package net.pvpduelos.client.menu;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.UiKit;

public final class PracticeCard extends AbstractButton {
    private final DialogScreen<?> dialog;
    private final ClickEvent action;
    private final ItemStack icon;
    private final boolean itemTooltip;
    private final Font font;
    private final List<FormattedCharSequence> lines;
    private final long created = System.nanoTime();
    private final Hover hover = new Hover();

    public static PracticeCard create(DialogScreen<?> dialog, DialogBody body) {
        if (!TryPvPBridge.usesPracticeTheme(dialog) || dialog.width < 160) return null;
        Component label;
        ItemStack icon = ItemStack.EMPTY;
        boolean itemTooltip = false;
        if (body instanceof ItemBody item && item.description().isPresent()) {
            label = item.description().orElseThrow().contents();
            icon = item.item().create();
            itemTooltip = item.showTooltip();
        } else if (body instanceof PlainMessage message) {
            label = message.contents();
        } else {
            return null;
        }

        Set<ClickEvent> actions = new LinkedHashSet<>();
        Set<Component> tooltips = new LinkedHashSet<>();
        boolean[] otherTooltip = {false};
        label.visit((style, text) -> {
            if (!text.isBlank()) {
                if (style.getClickEvent() != null) actions.add(style.getClickEvent());
                if (style.getHoverEvent() instanceof HoverEvent.ShowText hint) {
                    tooltips.add(hint.value());
                } else if (style.getHoverEvent() != null) {
                    otherTooltip[0] = true;
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        if (actions.size() > 1 || tooltips.size() > 1 || otherTooltip[0]) return null;
        if (actions.isEmpty() && icon.isEmpty()) return null;
        if (!actions.isEmpty()) icon = PracticeIcons.forRow(label, icon, label.getString());
        return new PracticeCard(dialog, label, icon, actions.stream().findFirst().orElse(null),
                tooltips.stream().findFirst().orElse(null), itemTooltip);
    }

    private PracticeCard(DialogScreen<?> dialog, Component label, ItemStack icon, ClickEvent action,
                         Component tooltip, boolean itemTooltip) {
        super(0, 0, Math.min(356, dialog.width - 32), 34, label);
        this.dialog = dialog;
        this.icon = icon;
        this.action = action;
        this.itemTooltip = itemTooltip;
        active = action != null;
        font = Minecraft.getInstance().font;
        int reserved = icon.isEmpty() ? 36 : 60;
        lines = font.split(label, getWidth() - reserved);
        setHeight(Math.max(34, lines.size() * 11 + 14));
        if (tooltip != null) setTooltip(Tooltip.create(tooltip));
    }

    @Override
    public void onPress(InputWithModifiers input) {
        if (action != null && Minecraft.getInstance().gui.screen() == dialog) {
            dialog.runAction(Optional.of(action));
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float motion = UiKit.motion(Minecraft.getInstance());
        boolean focused = active && (isHovered() || isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard());
        hover.entered(focused);
        float highlight = hover.update(focused);
        if (focused) PracticeStage.preview(dialog, icon, getMessage().getString());
        float entrance = UiKit.ease((now - created) / 260_000_000f);

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        drawChrome(graphics, x, y, w, h, highlight);
        int shift = Math.round((entrance - 1) * 5 * motion);
        UiKit.rimLight(graphics, x + 6, x + w - 6, y + 1, UiKit.ACCENT,
                UiKit.lightPulse((now - created) / 420_000_000f, motion) * .40f);
        if (!icon.isEmpty()) {
            int iconX = x + 11 + shift;
            int iconY = y + (h - 16) / 2;
            graphics.pose().pushMatrix();
            Hover.animateIcon(graphics, iconX + 8, iconY + 8, hover.phase(), highlight * motion, 1f);
            graphics.fakeItem(icon, iconX, iconY);
            graphics.pose().popMatrix();
            if (itemTooltip && isHovered() && mouseX >= iconX && mouseX < iconX + 16 &&
                    mouseY >= iconY && mouseY < iconY + 16) {
                graphics.setTooltipForNextFrame(font, icon, mouseX, mouseY);
            }
        }
        int textX = x + (icon.isEmpty() ? 13 : 36) + shift;
        int textY = y + (h - lines.size() * 11) / 2 + 1;
        for (FormattedCharSequence line : lines) {
            graphics.text(font, line, textX, textY, 0xFFF3E9DD, false);
            textY += 11;
        }
        if (active) graphics.text(font, "›", x + w - 14, y + (h - 8) / 2, 0xFFDDB176, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    public static void drawChrome(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                                  float highlight) {
        int border = UiKit.mix(UiKit.OUTLINE, UiKit.ACCENT, highlight);
        UiKit.framed(graphics, x, y, x + width, y + height, 7, border, UiKit.BUTTON_LIGHT, UiKit.PANEL_SHADE);
        if (width > 16 && height > 14) {
            graphics.fill(x + 6, y + 4, x + 8, y + height - 4,
                    UiKit.alpha(UiKit.ACCENT, 0.4f + highlight * 0.6f));
        }
    }
}

