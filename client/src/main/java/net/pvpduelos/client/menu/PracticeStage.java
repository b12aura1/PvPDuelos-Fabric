package net.pvpduelos.client.menu;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

/** Shows the original animated player stage beside the server's mode list. */
final class PracticeStage {
    private static final Map<Screen, PracticeStage> STAGES = new WeakHashMap<>();
    private static final Map<Screen, Boolean> WATCHED = new WeakHashMap<>();

    private final SkinStage stage = new SkinStage();
    private final Portrait portrait;
    private final long opened = System.nanoTime();
    private ItemStack nextItem = ItemStack.EMPTY;
    private ItemStack held = ItemStack.EMPTY;
    private SkinStage.Stance nextPose = SkinStage.Stance.IDLE;
    private SkinStage.Stance pose = SkinStage.Stance.IDLE;
    private int accentFrom = UiKit.ACCENT;
    private int accentTo = UiKit.ACCENT;
    private float accentProgress = 1f;
    private int nextAccent = UiKit.ACCENT;
    private float displayedProgress;
    private PracticeTiers.Profile progressProfile;
    private long candidateAt;
    private long frameAt;
    private Mode nextMode;
    private String nextLabel = "";
    private String label = "";
    private long titleChangedAt;
    private boolean pointerOverSkin;

    PracticeStage(Minecraft client) {
        portrait = new Portrait(client.level, client.player.getGameProfile());
    }

    SkinStage controller() {
        return stage;
    }

    boolean replay(float motion) {
        if (motion <= 0f || pose == SkinStage.Stance.IDLE) return false;
        stage.perform(pose, motion);
        return true;
    }

    void onPoint(ItemStack item, Mode mode, String label, float motion) {
        if (mode.equals(nextMode) && label.equals(nextLabel) && ItemStack.matches(item, nextItem)) {
            if (ItemStack.matches(held, nextItem) && pose == nextPose && stage.act(motion) == null) replay(motion);
            return;
        }
        preview(item, mode, label);
    }

    static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (client.player == null || client.level == null || !TryPvPBridge.usesPracticeTheme(screen) ||
                    WATCHED.putIfAbsent(screen, Boolean.TRUE) != null) return;
            ScreenEvents.afterForeground(screen).register((shown, graphics, x, y, delta) -> {
                if (client.gui.screen() != shown || client.level == null || client.player == null) return;
                STAGES.computeIfAbsent(shown, ignored -> new PracticeStage(client))
                        .render(client, graphics, x, y, PracticeTiers.forScreen(shown));
            });
        });
    }

    static void preview(Screen screen, ItemStack item, String label) {
        PracticeStage instance = STAGES.get(screen);
        if (instance != null) instance.preview(item, TryPvPBridge.resolveMode(label), label);
    }

    void preview(ItemStack item, Mode mode, String label) {
        if (item.isEmpty()) return;
        if (mode.equals(nextMode) && label.equals(nextLabel) && ItemStack.matches(item, nextItem)) return;
        candidateAt = System.nanoTime();
        nextMode = mode;
        nextItem = item;
        nextLabel = label;
        nextAccent = mode.accent();
        nextPose = SkinStage.stanceForMode(mode.command(), label.isBlank() ? mode.name() : label);
    }

    private void render(Minecraft client, GuiGraphicsExtractor graphics, int mouseX, int mouseY, PracticeTiers.Profile profile) {
        int x = 14;
        int right = Math.min(166, (graphics.guiWidth() - 356) / 2 - 18);
        if (right - x < 75 || graphics.guiHeight() < 166) return;
        int y = Math.max(26, (graphics.guiHeight() - 144) / 2);
        render(client, graphics, mouseX, mouseY, profile, x, y, right, y + 144);
    }

    void render(Minecraft client, GuiGraphicsExtractor graphics, int mouseX, int mouseY, PracticeTiers.Profile profile,
                int x, int y, int right, int bottom) {
        render(client, graphics, mouseX, mouseY, profile, x, y, right, bottom, false);
    }

    void renderCompetitive(Minecraft client, GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                           PracticeTiers.Profile profile, int x, int y, int right, int bottom) {
        render(client, graphics, mouseX, mouseY, profile, x, y, right, bottom, true);
    }

    private void render(Minecraft client, GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                        PracticeTiers.Profile profile, int x, int y, int right, int bottom, boolean competitive) {
        int center = (x + right) / 2;
        float motion = UiKit.motion(client);
        long now = System.nanoTime();
        float elapsed = (now - opened) / 1_000_000_000f;
        float dt = frameAt == 0 ? .016f : Math.min(.08f, (now - frameAt) / 1_000_000_000f);
        frameAt = now;
        boolean settled = !stage.pressed() && (motion <= 0f || now - candidateAt >= 85_000_000L);
        if (settled) {
            boolean changedItem = held != nextItem && !ItemStack.matches(held, nextItem);
            if (changedItem || pose != nextPose || !label.equals(nextLabel)) {
                pose = nextPose;
                stage.perform(pose, motion);
            }
            held = nextItem;
        }
        int targetAccent = profile != null ? profile.color() : nextAccent;
        if (settled) {
            if (!label.equals(nextLabel)) {
                label = nextLabel;
                titleChangedAt = now;
            }
            if (targetAccent != accentTo) {
                accentFrom = UiKit.mix(accentFrom, accentTo, UiKit.ease(accentProgress));
                accentTo = targetAccent;
                accentProgress = 0f;
            }
        }
        accentProgress = motion <= 0f ? 1f : Math.min(1f, accentProgress + dt / .26f);
        int accent = UiKit.mix(accentFrom, accentTo, UiKit.ease(accentProgress));
        UiKit.shadow(graphics, x, y, right, bottom, 9);
        UiKit.framed(graphics, x, y, right, bottom, competitive ? 11 : 9, UiKit.mix(UiKit.OUTLINE, accent, .32f),
                competitive ? UiKit.mix(0xFF141820, accent, .08f) : 0xFF17191F, UiKit.PANEL_SHADE);
        boolean headerRoom = !competitive && bottom - y >= 122 && !label.isBlank();
        if (headerRoom && !label.isBlank()) {
            float reveal = motion <= 0f ? 1f : UiKit.ease((now - titleChangedAt) / 240_000_000f);
            UiKit.fittedText(graphics, client.font, label, center, y + 10, right - x - 18,
                    UiKit.alpha(UiKit.TEXT_DARK, .3f + .7f * reveal), true);
            UiKit.fadeLine(graphics, x + 12, right - 12, y + 23, UiKit.alpha(accent, .48f * reveal), .4f, .4f);
        }
        int portraitTop = y + (headerRoom ? 27 : competitive ? 10 : 3);
        int portraitBottom = bottom - (competitive ? 29 : 21);
        int size = Math.max(1, Math.min(competitive ? 83 : 58,
                Math.min((right - x - 10) / 2, (portraitBottom - portraitTop - 2) / 2)));
        float feet = (portraitTop + portraitBottom) / 2f + size * .96f;
        graphics.enableScissor(x + 3, portraitTop, right - 3, portraitBottom + (competitive ? 7 : 0));
        float light = UiKit.lightPulse((now - titleChangedAt) / 520_000_000f, motion);
        UiKit.glowEllipse(graphics, center, feet - size * .75f, (right - x) * .45f, size * 1.18f,
                UiKit.alpha(accent, .19f + .12f * light));
        UiKit.glowEllipse(graphics, center, feet, size * .91f, size * .28f, UiKit.alpha(accent, .26f));
        if (competitive) {
            float pan = (float) Math.sin(elapsed * .77f) * 10f * motion;
            if (ClientSettings.extraEffects()) {
                UiKit.beam(graphics, center + pan, portraitTop, portraitBottom + 4,
                        Math.min((right - x) * .37f, 59f), accent, .16f + .12f * light, .035f);
            }
            for (int side = -1; side <= 1; side += 2) {
                int edge = center + side * (right - x) * 2 / 5;
                UiKit.line(graphics, edge, portraitTop + 7, center + side * size * .91f, feet + 5f,
                        1, UiKit.alpha(accent, .22f + .10f * light));
            }
        }
        graphics.disableScissor();
        UiKit.fadeLine(graphics, x + 9, right - 9, bottom - (competitive ? 24 : 21),
                UiKit.alpha(accent, .45f), .40f, .40f);
        boolean inside = mouseX >= x + 5 && mouseX < right - 5 && mouseY >= portraitTop && mouseY < portraitBottom;
        SkinStage.Act act = stage.act(motion);
        if (inside && !pointerOverSkin && settled && act == null && replay(motion)) {
            act = stage.act(motion);
        }
        pointerOverSkin = inside;
        ItemStack override = stage.heldOverride(act);
        ItemStack visibleItem = override == null ? held : override;
        portrait.equip(EquipmentSlot.MAINHAND, visibleItem);
        SkinStage.pedestal(graphics, center, feet, size * 0.62f, accent, elapsed, motion, false);
        stage.bounds(x + 2, portraitTop, right - 2, portraitBottom);
        stage.renderEffects(graphics, center, feet, size, accent, motion, false, act);
        stage.renderPreview(graphics, x + 5, portraitTop, right - 5, portraitBottom, size, .0625f,
                portrait, stage.update(motion), mouseX, mouseY, pose, elapsed, act);
        SkinStage.pedestal(graphics, center, feet, size * 0.62f, accent, elapsed, motion, true);
        stage.renderEffects(graphics, center, feet, size, accent, motion, true, act);
        if (competitive) {
            UiKit.fittedText(graphics, client.font, portrait.getGameProfile().name(), center, bottom - 16,
                    right - x - 16, UiKit.TEXT_DARK, true);
            return;
        }
        int footerWidth = right - x - 12;
        Integer progress = profile == null ? null : profile.progress();
        String footer = portrait.getGameProfile().name();
        int badge = -1;
        int reservedLabelWidth = 0;
        if (profile != null) {
            String tier = profile.tier();
            if (profile.badge() >= 0 && UiKit.width(client.font, tier) + 14 <= footerWidth) {
                badge = profile.badge();
                footerWidth -= 14;
            }
            String percent = tier;
            String reserved = tier;
            if (progress != null && UiKit.width(client.font, tier + " · 100 %") <= footerWidth) {
                percent += " · " + progress + " %";
                reserved += " · 100 %";
            }
            String modePrefix = profile.mode() + " · ";
            boolean showMode = UiKit.width(client.font, modePrefix + reserved) <= footerWidth;
            footer = showMode ? modePrefix + percent : percent;
            reservedLabelWidth = UiKit.width(client.font, showMode ? modePrefix + reserved : reserved);
        }
        int footerCenter = center;
        if (badge >= 0) {
            footerCenter += 7;
            int badgeX = footerCenter - reservedLabelWidth / 2 - 14;
            RankBadge.drawTinted(graphics, badge, badgeX, bottom - 17, 10f, elapsed, 0,
                    motion > 0f, UiKit.mix(0xFFFFFFFF, accent, .56f));
        }
        UiKit.fittedText(graphics, client.font, footer, footerCenter, bottom - 15,
                footerWidth, profile == null ? UiKit.ACCENT_LIGHT : profile.color(), true);
        if (progress == null) {
            displayedProgress = 0f;
            progressProfile = null;
        } else {
            if (progressProfile == null || !profile.mode().equals(progressProfile.mode())
                    || !profile.tier().equals(progressProfile.tier())) {
                displayedProgress = 0f;
            }
            progressProfile = profile;
            float target = Math.clamp(progress / 100f, 0f, 1f);
            float follow = motion > 0f ? 1f - (float) Math.exp(-dt * 16f) : 1f;
            displayedProgress += (target - displayedProgress) * follow;
            int start = x + 9;
            int end = right - 9;
            int yTrack = bottom - 6;
            int filled = start + Math.round((end - start) * displayedProgress);
            UiKit.round(graphics, start, yTrack, end, yTrack + 3, 1, UiKit.WELL_EDGE);
            if (filled > start) {
                int color = profile.color();
                UiKit.roundGradient(graphics, start, yTrack, filled, yTrack + 3, 1,
                        UiKit.mix(color, 0xFFFFFFFF, .25f), color);
                float moving = Math.min(1f, Math.abs(target - displayedProgress) * 5f) * motion;
                if (moving > .025f) {
                    UiKit.clippedGlow(graphics, start, yTrack - 3, end, yTrack + 4,
                            filled, yTrack + 1.5f, 6f, 4f, UiKit.alpha(color, .52f * moving));
                }
            }
        }
    }
}
