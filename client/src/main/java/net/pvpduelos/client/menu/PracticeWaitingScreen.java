package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.WaitingForResponseScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.MenuBlur;
import net.pvpduelos.client.ui.UiKit;

final class PracticeWaitingScreen extends WaitingForResponseScreen implements MenuBlur {
    private final long opened = System.nanoTime();
    private Button close;
    private final ItemStack clock = new ItemStack(Items.CLOCK);
    private final Hover closeHover = new Hover();

    PracticeWaitingScreen(WaitingForResponseScreen waiting, Screen returnTo) {
        super(returnTo == null ? waiting.previousScreen() : returnTo);
    }

    @Override
    protected void init() {
        super.init();
        close = children().stream().filter(Button.class::isInstance).map(Button.class::cast).findFirst().orElse(null);
        positionClose();
    }

    @Override
    protected void repositionElements() {
        super.repositionElements();
        positionClose();
    }

    private void positionClose() {
        if (close != null) {
            close.setWidth(Math.max(1, Math.min(156, width - 32)));
            close.setPosition(width / 2 - close.getWidth() / 2, height / 2 + 12);
        }
    }

    @Override
    public float blurFactor() {
        if (!ClientSettings.extraEffects()) return 0f;
        float age = (System.nanoTime() - opened) / 1_000_000_000f;
        return 1f - .45f * UiKit.menuMotion(minecraft) * (1f - UiKit.ease(age / .26f));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (ClientSettings.extraEffects()) extractBlurredBackground(graphics);
        UiKit.cinemaBackdrop(graphics, width, height, width * .5f, height * .45f,
                UiKit.ACCENT, .28f, 1f);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        float motion = UiKit.motion(minecraft);
        float age = (System.nanoTime() - opened) / 1_000_000_000f;
        int center = width / 2;
        int y = height / 2;
        int half = Math.min(125, center - 5);
        if (half < 22 || height < 80) {
            if (close != null && close.visible) {
                close.setY(y - close.getHeight() / 2);
                close.extractRenderState(graphics, mouseX, mouseY, delta);
            }
            return;
        }
        var transition = ClientSettings.transition();
        float phase = age / transition.duration;
        float offset = UiKit.menuOffset(phase, UiKit.menuMotion(minecraft));
        int shiftX = Math.round(offset * transition.horizontal * 18f);
        center += Math.clamp(shiftX, -(center - half - 5), width - center - half - 5);
        int enter = Math.round(offset * transition.vertical * 24f);
        y += Math.clamp(enter, -Math.max(0, y - 36), Math.max(0, height - y - 40));
        if (close != null) close.setPosition(center - close.getWidth() / 2, y + 12);
        int left = center - half;
        int right = center + half;
        UiKit.shadow(graphics, left, y - 36, right, y + 40, 12);
        UiKit.framed(graphics, left, y - 36, right, y + 40, 12,
                UiKit.mix(UiKit.OUTLINE, UiKit.ACCENT, .26f), UiKit.PANEL_LIGHT, UiKit.PANEL_SHADE);
        UiKit.stageGlow(graphics, left + 2, y - 34, right - 2, y + 4, UiKit.ACCENT, .32f);
        UiKit.cinematicSweep(graphics, left + 6, y - 33, right - 6, y + 4,
                UiKit.ACCENT, 1, age / .49f, motion * .62f);
        boolean hasRoom = right - left >= 176;
        int titleX = hasRoom ? left + 48 : center;
        int textWidth = hasRoom ? right - titleX - 10 : 2 * half - 16;
        if (hasRoom) {
            UiKit.round(graphics, left + 10, y - 30, left + 37, y - 4, 7, UiKit.WELL);
            float dial = UiKit.lightPulse((age % 1.30f) / 1.30f, motion);
            UiKit.ring(graphics, left + 24, y - 17, 10f, 1f, UiKit.alpha(UiKit.ACCENT, .23f + .27f * dial));
            graphics.pose().pushMatrix();
            graphics.pose().translate(left + 24, y - 17);
            graphics.pose().rotate(.18f * (float) Math.sin(age * 4.8f) * dial);
            graphics.pose().scale(1f + .14f * dial, 1f + .14f * dial);
            graphics.item(clock, -8, -8);
            graphics.pose().popMatrix();
        }
        UiKit.fittedText(graphics, font, "Esperando a TryPvP", titleX, y - 25, textWidth,
                UiKit.TEXT_DARK, !hasRoom);
        if (age >= 2f) {
            float reveal = motion > 0f ? Math.min(1f, (age - 2f) * 4f) : 1f;
            int waited = Math.min(59, (int) age);
            String elapsed = waited == 59 ? "59+ s" : waited + " s";
            UiKit.fittedText(graphics, font, "Sin respuesta aún · " + elapsed, titleX, y - 12,
                    textWidth, UiKit.mix(UiKit.PANEL_LIGHT, UiKit.TEXT_MUTED, reveal), !hasRoom);
        }
        int start = left + 16;
        int end = right - 16;
        graphics.fill(start, y, end, y + 2, UiKit.WELL_EDGE);
        if (motion > 0f) {
            float cycles = Math.min(age, 8f) / 1.3f + Math.max(0f, age - 8f) / 2.1f;
            float sweep = cycles % 1f;
            int head = start + Math.round((end - start) * UiKit.settle(sweep / .78f));
            int tail = start + Math.round((end - start) * UiKit.settle((sweep - .22f) / .78f));
            if (tail < end && head > tail) {
                int tint = UiKit.mix(UiKit.ACCENT_EDGE, UiKit.ACCENT_LIGHT, motion);
                UiKit.fadeLine(graphics, tail, head, y, tint, .64f, .15f);
                UiKit.glowEllipse(graphics, head, y + 1f, 8f, 3f,
                        UiKit.alpha(tint, .55f * motion * Math.min(1f, (head - tail) / 14f)));
            }
        } else {
            UiKit.fadeLine(graphics, start, end, y, UiKit.ACCENT_EDGE, .38f, .38f);
        }
        if (close != null && close.visible) {
            int x = close.getX();
            int top = close.getY();
            boolean over = close.active && (close.isMouseOver(mouseX, mouseY)
                    || close.isFocused() && minecraft.getLastInputType().isKeyboard());
            float focus = closeHover.update(over);
            UiKit.framed(graphics, x, top, x + close.getWidth(), top + close.getHeight(), 6,
                    UiKit.mix(UiKit.WELL_EDGE, UiKit.ACCENT, focus), UiKit.BUTTON_LIGHT, UiKit.PANEL);
            UiKit.fittedText(graphics, font, close.getMessage().getString(), center,
                    top + (close.getHeight() - 8) / 2, close.getWidth() - 8,
                    close.active ? UiKit.TEXT_DARK : UiKit.TEXT_MUTED, true);
        }
    }
}
