package net.pvpduelos.client.menu;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;
import net.pvpduelos.client.ui.UiSound;

/** Ajustes locales con vista previa de los efectos y controles accesibles por teclado. */
final class SettingsScreen extends DuelPanel {
    private static final int VISUAL = 0xFFC9AB79;
    private static final int AUDIO = 0xFF86B8C5;
    private static final int GAP = 6;
    private static final Identifier PREVIEW_ICON = texture("item/amethyst_shard");

    private int formX;
    private int formWidth;
    private int visualY;
    private int audioY;
    private int formBottom;
    private int previewX;
    private int previewWidth;
    private long previewAt;
    private int previewTint = VISUAL;
    private VolumeControl volume;
    private Portrait previewPlayer;
    private SkinStage previewStage;
    private SkinStage.Stance previewPose = SkinStage.Stance.WAVE;

    SettingsScreen(Screen parent) {
        super("Ajustes", "Interfaz de PvPDuelos", parent);
    }

    @Override
    protected void init() {
        if (volume != null) volume.commit();
        boolean preview = width >= 466 && height >= 205;
        int columns = width >= 272 || width >= 224 && height < 246 ? 2 : 1;
        int visualRows = 4 / columns;
        int rows = 6 / columns;
        int gap = height < 185 ? 4 : GAP;
        int row = Math.clamp((height - 100 - (rows - 2) * gap) / rows, 22, 34);
        layout(498, 96 + rows * row + (rows - 2) * gap);

        formX = left + 13;
        previewWidth = preview ? 116 : 0;
        if (preview && minecraft.player != null && minecraft.level != null) {
            previewPlayer = new Portrait(minecraft.level, minecraft.player.getGameProfile());
            if (previewStage == null) previewStage = new SkinStage();
            previewPose = SkinStage.Stance.WAVE;
            previewStage.perform(previewPose, UiKit.motion(minecraft));
        } else {
            previewPlayer = null;
            previewStage = null;
        }
        formWidth = panelWidth - 26 - (preview ? previewWidth + 12 : 0);
        previewX = formX + formWidth + 12;
        visualY = top + 48;
        audioY = visualY + visualRows * (row + gap) - gap + 20;
        formBottom = audioY + (2 / columns) * (row + gap) - gap;
        int cell = (formWidth - (columns - 1) * gap) / columns;
        int second = formX + cell + gap;
        int visualSecondRow = visualY + (row + gap) * (columns == 2 ? 1 : 2);
        option(formX, visualY, cell, row, "Animaciones", "Intensidad del movimiento", "item/feather", VISUAL,
                () -> ClientSettings.motion().label, null, ClientSettings::cycleMotion);
        option(columns == 2 ? second : formX, columns == 2 ? visualY : visualY + row + gap, cell, row,
                "Calidad", "Desenfoque y estelas", "item/spyglass", VISUAL, SettingsScreen::qualityName, null,
                ClientSettings::cycleQuality);
        option(formX, visualSecondRow, cell, row, "Partículas", "Chispas y polvo", "item/firework_star", VISUAL,
                () -> enabled(ClientSettings.particles()), ClientSettings::particles, ClientSettings::toggleParticles);
        option(columns == 2 ? second : formX, columns == 2 ? visualSecondRow : visualSecondRow + row + gap, cell, row,
                "Fondo animado", "Luces ambientales", "item/painting", VISUAL,
                () -> enabled(ClientSettings.ambient()), ClientSettings::ambient, ClientSettings::toggleAmbient);
        volume = addRenderableWidget(new VolumeControl(formX, audioY, cell, row));
        option(columns == 2 ? second : formX, columns == 2 ? audioY : audioY + row + gap, cell, row,
                "Notificaciones", "Invitaciones y retos", "item/bell", AUDIO,
                () -> enabled(ClientSettings.notices()), ClientSettings::notices, ClientSettings::toggleNotices);
        int footerY = top + panelHeight - 23;
        boolean server = TryPvPBridge.hasServerSettings(minecraft);
        int backWidth = Math.min(104, Math.max(30, (formWidth - GAP * (server ? 2 : 1)) / (server ? 3 : 2)));
        int styleWidth = server ? backWidth : formWidth - backWidth - GAP;
        action("Atrás", this::onClose, formX, footerY, backWidth);
        action("Estilos", () -> minecraft.gui.setScreen(new VisualStylesScreen(this)),
                formX + backWidth + GAP, footerY, styleWidth);
        if (server) action("Servidor", () -> TryPvPBridge.openServerSettings(minecraft, this),
                formX + backWidth + styleWidth + 2 * GAP, footerY, formWidth - backWidth - styleWidth - 2 * GAP);
    }

    private void option(int x, int y, int width, int height, String title, String detail, String image, int tint,
            Supplier<String> state, BooleanSupplier toggle, Runnable change) {
        addRenderableWidget(new Preference(x, y, width, height, title, detail, texture(image), tint, state, toggle, () -> {
            var previousMotion = ClientSettings.motion();
            change.run();
            previewAt = System.nanoTime();
            previewTint = tint;
            if (previewPlayer != null) {
                var currentMotion = ClientSettings.motion();
                previewPose = previousMotion == currentMotion ? SkinStage.Stance.NOD : switch (currentMotion) {
                    case FULL -> SkinStage.Stance.WAVE;
                    case SOFT -> SkinStage.Stance.BOW;
                    case OFF -> SkinStage.Stance.IDLE;
                };
                previewStage.perform(previewPose, currentMotion.factor);
            }
        }));
    }

    private static String qualityName() {
        return switch (ClientSettings.quality()) {
            case LOW -> "Baja";
            case MEDIUM -> "Media";
            case HIGH -> "Alta";
        };
    }

    private static String enabled(boolean value) {
        return value ? "Sí" : "No";
    }

    @Override
    public void removed() {
        if (volume != null) volume.commit();
        super.removed();
    }

    @Override
    void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        section(g, visualY, "EFECTOS VISUALES", VISUAL);
        section(g, audioY, "SONIDO Y AVISOS", AUDIO);
        if (previewWidth > 0) renderPreview(g, mouseX, mouseY);
    }

    @Override
    SkinStage stage() {
        return previewPlayer == null ? null : previewStage;
    }

    @Override
    int[] stageArea() {
        return previewPlayer == null ? null
                : new int[] {previewX + 4, visualY + 17, previewX + previewWidth - 4, formBottom - 21};
    }

    @Override
    boolean stageClicked() {
        float motion = UiKit.motion(minecraft);
        if (motion <= 0f || previewStage == null) return false;
        previewAt = System.nanoTime();
        previewPose = SkinStage.Stance.WAVE;
        previewStage.perform(previewPose, motion);
        return true;
    }

    private void section(GuiGraphicsExtractor g, int rowY, String name, int tint) {
        UiKit.fittedText(g, font, name, formX + 1, rowY - 12, formWidth - 2, tint, false);
        int lineStart = formX + UiKit.width(font, name) + 9;
        if (lineStart < formX + formWidth) {
            UiKit.fadeLine(g, lineStart, formX + formWidth, rowY - 7, UiKit.alpha(tint, .31f), 0f, .72f);
        }
    }

    private void renderPreview(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int right = previewX + previewWidth;
        int cx = (previewX + right) / 2;
        int cy = (visualY + formBottom) / 2;
        float motion = UiKit.motion(minecraft);
        float t = seconds();
        float phase = (System.nanoTime() - previewAt) / 650_000_000f;
        float pulse = previewAt == 0L ? 0f : UiKit.lightPulse(phase, motion);
        int tint = UiKit.mix(VISUAL, previewTint, pulse);
        UiKit.framed(g, previewX, visualY, right, formBottom, 9,
                UiKit.mix(UiKit.OUTLINE, tint, .26f + .36f * pulse), 0xFF17171D, 0xFF0D0D12);
        UiKit.cinematicSweep(g, previewX + 4, visualY + 5, right - 4, formBottom - 7,
                previewTint, 1, phase, motion * .55f);
        UiKit.fittedText(g, font, "VISTA PREVIA", cx, visualY + 9, previewWidth - 14, UiKit.TEXT_MUTED, true);
        if (ClientSettings.ambient()) {
            UiKit.glowEllipse(g, cx, cy, 48f, 37f, UiKit.alpha(tint, .27f + pulse * .22f));
        }
        int count = Math.round(6 * ClientSettings.quality().particles);
        UiKit.ring(g, cx, cy, 24f + pulse * 5f, 1.3f, UiKit.alpha(VISUAL, .38f + pulse * .39f));
        if (ClientSettings.extraEffects() && pulse > .01f) {
            UiKit.ring(g, cx, cy, 26f + 12f * UiKit.settle(phase), 1f,
                    UiKit.alpha(previewTint, .32f * pulse));
        }
        if (ClientSettings.particles() && pulse > .01f && count > 0) {
            for (int i = 0; i < count; i++) {
                float angle = i * 6.2831855f / count + t * .94f * motion;
                float px = cx + (float) Math.cos(angle) * (26 + 3 * (i % 3));
                float py = cy + (float) Math.sin(angle) * (18 + 3 * (i % 3));
                UiParticles.mote(g, px, py, 1.2f, tint, pulse * .64f);
            }
        }
        if (previewPlayer != null) {
            int feet = formBottom - 26;
            int size = Math.min(33, (feet - visualY - 15) / 2);
            var act = previewStage.act(motion);
            SkinStage.pedestal(g, cx, feet, size * .62f, VISUAL, t, motion, false);
            previewStage.renderPreview(g, previewX + 4, visualY + 17, right - 4, feet + 5,
                    size, .0625f, previewPlayer, previewStage.update(motion) - 16f, mouseX, mouseY,
                    act == null ? SkinStage.Stance.IDLE : previewPose, t, act);
            SkinStage.pedestal(g, cx, feet, size * .62f, VISUAL, t, motion, true);
        } else {
            float lift = (float) Math.sin(t * 2f) * 3f * motion - pulse * 3f;
            g.pose().pushMatrix();
            g.pose().translate(cx, cy + lift);
            g.pose().rotate((float) Math.sin(t * 1.55f) * .08f * motion);
            g.pose().scale(2f, 2f);
            drawIcon(g, PREVIEW_ICON, -8, -8);
            g.pose().popMatrix();
        }
        String motionLabel = motion <= 0f ? "Sin movimiento" : ClientSettings.motion().label;
        UiKit.fittedText(g, font, motionLabel + " · " + qualityName(),
                cx, formBottom - 17, previewWidth - 12, UiKit.TEXT_DARK, true);
    }

    private static void surface(GuiGraphicsExtractor g, int x, int y, int width, int height, int tint, float focus) {
        UiKit.framed(g, x, y, x + width, y + height, 7,
                UiKit.mix(UiKit.OUTLINE, tint, .20f + .60f * focus),
                UiKit.mix(0xFF18191F, tint, .06f + .12f * focus), UiKit.PANEL_SHADE);
    }

    // Settings can open at the title screen before Minecraft has bound item components.
    private static Identifier texture(String path) {
        return Identifier.withDefaultNamespace("textures/" + path + ".png");
    }

    private static void drawIcon(GuiGraphicsExtractor g, Identifier image, int x, int y) {
        g.blit(RenderPipelines.GUI_TEXTURED, image, x, y, 0f, 0f, 16, 16, 16, 16);
    }

    private static void icon(GuiGraphicsExtractor g, Identifier image, int x, int middleY, int tint) {
        UiKit.round(g, x, middleY - 9, x + 19, middleY + 10, 5, UiKit.mix(UiKit.WELL, tint, .18f));
        drawIcon(g, image, x + 2, middleY - 8);
    }

    private final class Preference extends Button {
        private final String title;
        private final String detail;
        private final Identifier image;
        private final int tint;
        private final Supplier<String> state;
        private final BooleanSupplier toggle;
        private final Hover hover = new Hover();
        private final UiKit.Spring switchMotion = new UiKit.Spring();
        private String shownState;
        private long changedAt;

        Preference(int x, int y, int width, int height, String title, String detail, Identifier image, int tint,
                Supplier<String> state, BooleanSupplier toggle, Runnable change) {
            super(x, y, width, height, Component.literal(title), button -> change.run(), DEFAULT_NARRATION);
            this.title = title;
            this.detail = detail;
            this.image = image;
            this.tint = tint;
            this.state = state;
            this.toggle = toggle;
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            UiSound.click();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            String value = state.get();
            if (!value.equals(shownState)) {
                if (shownState != null) changedAt = System.nanoTime();
                shownState = value;
                setMessage(Component.literal(title + ", " + value));
            }
            boolean pointed = isHovered() || isFocused() && minecraft.getLastInputType().isKeyboard();
            hover.entered(pointed);
            float focus = hover.update(pointed);
            float motion = UiKit.motion(minecraft);
            float change = changedAt == 0 ? 1f : (System.nanoTime() - changedAt) / 380_000_000f;
            float pulse = UiKit.lightPulse(change, motion);
            int x = getX();
            int y = getY();
            int width = getWidth();
            int height = getHeight();
            int middle = y + height / 2;
            int right = x + width;
            surface(g, x, y, width, height, tint, focus);
            boolean hasIcon = width >= 86;
            if (hasIcon) {
                g.pose().pushMatrix();
                Hover.animateIcon(g, x + 15, middle, hover.phase(), focus * motion * .72f, -1f);
                icon(g, image, x + 5, middle, tint);
                g.pose().popMatrix();
            }
            int textX = x + (hasIcon ? 29 : 6);
            int chipWidth = toggle != null ? 28 : Math.min(Math.max(26, width / 3), UiKit.width(font, value) + 17);
            int chipX = right - chipWidth - 6;
            int room = chipX - textX - 4;
            boolean fine = room >= 72 && height >= 28;
            boolean stacked = !fine && room < UiKit.width(font, title) && height >= 28;
            int titleY = fine ? middle - 9 : stacked ? y + 3 : middle - 4;
            UiKit.fittedText(g, font, title, textX, titleY, stacked ? right - textX - 6 : room, UiKit.TEXT_DARK, false);
            if (fine) UiKit.fittedText(g, font, detail, textX, middle + 2, room, UiKit.TEXT_MUTED, false);
            if (pointed && (!fine || UiKit.width(font, detail) > room)) {
                boolean keyboard = isFocused() && minecraft.getLastInputType().isKeyboard();
                menuTooltip(java.util.List.of(UiKit.text(title + " · " + value), UiKit.text(detail)),
                        screenX(keyboard ? x + width / 2 : mouseX), screenY(keyboard ? y + height : mouseY));
            }
            int pillY = stacked ? y + height - 14 : middle - 6;
            g.pose().pushMatrix();
            UiKit.scaleAround(g, chipX + chipWidth * .5f, pillY + 6, 1f + .08f * pulse);
            if (toggle != null) {
                boolean on = toggle.getAsBoolean();
                float slide = Math.clamp(switchMotion.update(on ? 1f : 0f, UiKit.motion(minecraft)), 0f, 1f);
                UiKit.framed(g, chipX, pillY, right - 6, pillY + 12, 6,
                        UiKit.mix(UiKit.WELL_EDGE, tint, .20f + .52f * slide),
                        UiKit.mix(UiKit.WELL, tint, .12f + .33f * slide), UiKit.WELL);
                int knobX = chipX + 3 + Math.round(13f * slide);
                int stretch = Math.round(2f * 4f * slide * (1f - slide) * motion);
                UiKit.round(g, knobX - stretch, pillY + 2, knobX + 9 + stretch, pillY + 10, 4,
                        UiKit.mix(UiKit.TEXT_MUTED, UiKit.TEXT_DARK, slide));
            } else {
                UiKit.framed(g, chipX, pillY, right - 6, pillY + 12, 4,
                        UiKit.mix(UiKit.WELL_EDGE, tint, .30f + .40f * focus), UiKit.BUTTON, UiKit.WELL);
                UiKit.fittedText(g, font, value, chipX + 4, pillY + 2, chipWidth - 14, UiKit.TEXT_DARK, false);
                UiKit.fittedText(g, font, "›", right - 13, pillY + 2, 6, tint, true);
            }
            g.pose().popMatrix();
        }
    }

    private final class VolumeControl extends AbstractSliderButton {
        private final Identifier image = texture("block/note_block");
        private final Hover hover = new Hover();
        private boolean adjusting;

        VolumeControl(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), ClientSettings.volume());
            updateMessage();
        }

        private int percent() {
            return (int) Math.round(value * 100d);
        }

        void commit() {
            ClientSettings.setVolumePercent(percent());
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal("Volumen de interfaz, " + percent() + " %"));
        }

        @Override
        protected void applyValue() {
            if (!adjusting) commit();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            adjusting = true;
            super.onClick(trackEvent(event), doubleClick);
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
            super.onDrag(trackEvent(event), deltaX, deltaY);
        }

        private int trackStart() {
            return getX() + (getWidth() >= 86 ? 29 : 8);
        }

        private int trackEnd() {
            return getX() + getWidth() - 8;
        }

        private MouseButtonEvent trackEvent(MouseButtonEvent event) {
            double position = (event.x() - trackStart()) / Math.max(1, trackEnd() - trackStart());
            return new MouseButtonEvent(getX() + 4 + position * (getWidth() - 8), event.y(), event.buttonInfo());
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            adjusting = false;
            commit();
            super.onRelease(event);
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            int width = getWidth();
            int height = getHeight();
            boolean pointed = isHovered() || adjusting || isFocused() && minecraft.getLastInputType().isKeyboard();
            hover.entered(pointed);
            float focus = hover.update(pointed);
            surface(g, x, y, width, height, AUDIO, focus);
            int textY = y + Math.max(3, height / 2 - 9);
            if (width >= 86) {
                g.pose().pushMatrix();
                Hover.animateIcon(g, x + 15, y + height / 2f, hover.phase(), focus * UiKit.motion(minecraft), 1f);
                icon(g, image, x + 5, y + height / 2, AUDIO);
                g.pose().popMatrix();
            }
            String percent = percent() + " %";
            int badgeWidth = UiKit.width(font, percent) + 10;
            int badgeX = x + width - badgeWidth - 6;
            UiKit.fittedText(g, font, "Volumen", trackStart(), textY, badgeX - trackStart() - 4, UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, percent, badgeX + badgeWidth / 2, textY, badgeWidth, AUDIO, true);
            int barX = trackStart();
            int barRight = trackEnd();
            int barY = y + height - 8;
            int range = Math.max(1, barRight - barX);
            int fill = Math.round((float) value * range);
            UiKit.round(g, barX, barY, barRight, barY + 3, 2, UiKit.WELL_EDGE);
            if (fill > 0) UiKit.round(g, barX, barY, barX + fill, barY + 3, 2, AUDIO);
            int knob = barX + fill;
            UiKit.round(g, knob - 2, barY - 2, knob + 2, barY + 5, 2, UiKit.TEXT_DARK);
        }
    }
}
