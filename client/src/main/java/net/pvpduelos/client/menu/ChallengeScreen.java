package net.pvpduelos.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.menu.Session.ChallengeOffer;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class ChallengeScreen extends DuelPanel {
    private Button accept;
    private Button reject;
    ChallengeScreen(Screen parent) {
        super("Retos recibidos", "Duelos directos Unranked", parent);
    }

    @Override
    protected void init() {
        wide = width >= 520 && minecraft.level != null && minecraft.player != null;
        layout(wide ? 460 : 360, wide ? 214 : 178);
        int width = (panelWidth - 30) / 2;
        int row = top + panelHeight - 53;
        accept = action("Aceptar", () -> respond("aceptar"), left + 12, row, width);
        reject = action("Rechazar", () -> respond("rechazar"), left + 18 + width, row, width);
        action("Atrás", this::onClose, left + 12, row + 27, width);
        action("Enviar reto", () -> minecraft.gui.setScreen(new SendChallengeScreen(this)),
                left + 18 + width, row + 27, width);
        if (wide && self == null) self = new Portrait(minecraft.level, minecraft.player.getGameProfile());
    }

    private boolean wide;
    private ItemStack weapon;
    private Mode weaponMode;
    private Portrait self;
    private Portrait rival;
    private final SkinStage selfStage = new SkinStage();
    private final SkinStage rivalStage = new SkinStage();
    private String rivalName;

    private void respond(String action) {
        if (Session.challengeOffer != null && Session.challengeOffer.secondsLeft() > 0) {
            request("pvpduelos " + action + " " + Session.challengeOffer.token());
            // Respondido: se vuelve al juego (al aceptar, Paper prepara el duelo).
            onClose();
        }
    }

    private Portrait rivalPortrait(String name) {
        if (!name.equals(rivalName) || rival == null) {
            rivalName = name;
            var info = Players.playerInfo(name);
            var profile = info != null ? info.getProfile() : UUIDUtil.createOfflineProfile(name);
            rival = new Portrait(minecraft.level, profile);
        }
        return rival;
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int center = left + panelWidth / 2;
        boolean valid = Session.challengeOffer != null && Session.challengeOffer.secondsLeft() > 0;
        accept.active = valid;
        reject.active = valid;
        if (!valid) {
            emptyState(graphics, center, top + 46, "challenges", "Sin retos pendientes",
                    "Reta a alguien con «Enviar reto» o espera a que te reten.", 0xFFF08A8A);
            return;
        }
        var offer = Session.challengeOffer;
        Mode mode = offer.mode();
        int x1 = left + 12;
        int x2 = left + panelWidth - 12;
        int y1 = top + 46;
        int y2 = top + panelHeight - 62;
        float beat = UiKit.motion(minecraft) > 0f ? .5f + .5f * (float) Math.sin(seconds() * 4f) : .5f;
        UiKit.glow(graphics, accept.getX() + accept.getWidth() / 2f, accept.getY() + 9, accept.getWidth() * .6f,
                UiKit.alpha(mode.accent(), .18f + .14f * beat));
        if (wide && self != null) {
            renderVersus(graphics, offer, mode, x1, y1, x2, y2, mouseX, mouseY);
            return;
        }
        UiKit.framed(graphics, x1, y1, x2, y2, 8, UiKit.mix(UiKit.OUTLINE, mode.accent(), .55f),
                UiKit.mix(UiKit.PANEL_LIGHT, mode.accent(), .12f), UiKit.PANEL_SHADE);
        UiKit.cinematicSweep(graphics, x1 + 4, y1 + 4, x2 - 4, y2 - 4, mode.accent(), 1,
                seconds() / .58f, UiKit.motion(minecraft) * .65f);
        UiKit.glow(graphics, x1 + 34, (y1 + y2) / 2f, 40f, UiKit.alpha(mode.accent(), .25f));
        ModeEmblem.draw(graphics, mode.command(), x1 + 12, (y1 + y2) / 2f - 22, 44);
        int textX = x1 + 66;
        int ringR = 18;
        int ringX = x2 - 14 - ringR;
        int textWidth = ringX - ringR - 8 - textX;
        UiKit.fittedText(graphics, font, offer.sender(), textX, y1 + 14, textWidth, UiKit.TEXT_DARK, false);
        UiKit.fittedText(graphics, font, "te reta a " + mode.name() + " · Unranked", textX, y1 + 28, textWidth,
                UiKit.mix(UiKit.TEXT_MUTED, mode.accent(), .4f), false);
        UiKit.fittedText(graphics, font, "Acepta antes de que se acabe el tiempo", textX, y1 + 46, textWidth, UiKit.TEXT_MUTED, false);
        // El reto dura como mucho 30 s.
        float remaining = Math.clamp((offer.expiresAt() - System.nanoTime()) / 30_000_000_000f, 0f, 1f);
        int ringY = (y1 + y2) / 2;
        UiKit.arcs(graphics, ringX, ringY, ringR, 3.4f, new float[] {0f, remaining, 1.0001f},
                new int[] {0, mode.accent(), UiKit.alpha(UiKit.WELL_EDGE, .95f)});
        UiKit.fittedText(graphics, font, Integer.toString(offer.secondsLeft()), ringX, ringY - 4, ringR * 2 - 8,
                UiKit.TEXT_DARK, true);
    }

    /** Versión ancha: tu skin y la del rival enfrentadas, con el modo, el «VS» y la cuenta atrás en medio. */
    private void renderVersus(GuiGraphicsExtractor g, ChallengeOffer offer, Mode mode, int x1, int y1, int x2, int y2,
            int mouseX, int mouseY) {
        int accent = mode.accent();
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        UiKit.framed(g, x1, y1, x2, y2, 8, UiKit.mix(UiKit.OUTLINE, accent, .55f), UiKit.mix(0xFF1D1E23, accent, .08f), UiKit.PANEL);
        UiKit.stageGlow(g, x1, y1, x2, y2, accent, 1f);
        UiKit.cinematicSweep(g, x1 + 5, y1 + 4, x2 - 5, y2 - 4, accent, 1, time / .58f, motion * .68f);
        int middle = (x1 + x2) / 2;
        int size = Math.min(34, (y2 - y1 - 26) / 2);
        float mid = (y1 + 8 + y2 - 16) / 2f;
        float feet = mid + size * .96f;
        int third = (x2 - x1) / 3;
        if (weapon == null || weaponMode != mode) {
            weapon = new ItemStack(mode.icon());
            weaponMode = mode;
        }
        self.equip(EquipmentSlot.MAINHAND, weapon);
        Portrait other = rivalPortrait(offer.sender());
        other.equip(EquipmentSlot.MAINHAND, weapon);
        int leftCenter = x1 + third / 2;
        int rightCenter = x2 - third / 2;
        SkinStage.pedestal(g, leftCenter, feet, size * .55f, accent, time, motion, false);
        SkinStage.pedestal(g, rightCenter, feet, size * .55f, 0xFFF08A8A, time, motion, false);
        float sway = (float) Math.sin(time * .8f) * 4f * motion;
        float cameraTurn = 18f * (1f - UiKit.settle(time / .50f)) * motion;
        boolean inside = mouseY >= y1 && mouseY < y2;
        var ready = SkinStage.stanceFor(mode.command());
        var selfGesture = selfStage.react(self, SkinStage.Stance.GUARD, SkinStage.Stance.NOD,
                inside && mouseX >= x1 && mouseX < x1 + third, motion);
        var challenge = rivalStage.react(other, SkinStage.Stance.NOD, SkinStage.Stance.GUARD,
                inside && mouseX >= x2 - third && mouseX < x2, motion);
        SkinStage.render(g, x1 + 4, y1 + 4, x1 + third, y2 - 16, size, .0625f, self, -28f + sway - cameraTurn, .3f, 0f,
                selfGesture == null ? ready : selfStage.act, time, selfGesture);
        SkinStage.render(g, x2 - third, y1 + 4, x2 - 4, y2 - 16, size, .0625f, other, 28f - sway + cameraTurn, -.3f, 0f,
                challenge == null ? ready : rivalStage.act, time + 1.3f, challenge);
        SkinStage.pedestal(g, leftCenter, feet, size * .55f, accent, time, motion, true);
        SkinStage.pedestal(g, rightCenter, feet, size * .55f, 0xFFF08A8A, time, motion, true);
        UiKit.fittedText(g, font, minecraft.player.getGameProfile().name(), leftCenter, y2 - 12, third - 8, UiKit.TEXT_DARK, true);
        UiKit.fittedText(g, font, offer.sender(), rightCenter, y2 - 12, third - 8, UiKit.mix(UiKit.TEXT_DARK, 0xFFF08A8A, .4f), true);
        float pulse = motion > 0f ? .5f + .5f * (float) Math.sin(time * 3f) : .5f;
        UiKit.glow(g, middle, y1 + 26, 26f, UiKit.alpha(accent, .3f));
        ModeEmblem.draw(g, mode.command(), middle - 13, y1 + 12, 26);
        UiKit.fittedText(g, font, offer.sender() + " te reta", middle, y1 + 42, third - 4, UiKit.TEXT_DARK, true);
        UiKit.fittedText(g, font, mode.name() + " · Unranked", middle, y1 + 53, third - 4, UiKit.mix(UiKit.TEXT_MUTED, accent, .4f), true);
        int ringR = 15;
        int ringY = y2 - 34;
        float remaining = Math.clamp((offer.expiresAt() - System.nanoTime()) / 30_000_000_000f, 0f, 1f);
        int ringColor = offer.secondsLeft() <= 5 ? UiKit.mix(accent, 0xFFFF5A5A, pulse) : accent;
        UiKit.glow(g, middle, ringY, 22f, UiKit.alpha(ringColor, .2f + .15f * pulse));
        UiKit.arcs(g, middle, ringY, ringR, 3f, new float[] {0f, remaining, 1.0001f},
                new int[] {0, ringColor, UiKit.alpha(UiKit.WELL_EDGE, .95f)});
        UiKit.fittedText(g, font, Integer.toString(offer.secondsLeft()), middle, ringY - 4, ringR * 2 - 6, UiKit.TEXT_DARK, true);
        UiKit.framed(g, middle - 11, y1 + 64 - 2, middle + 11, y1 + 64 + 9, 3, accent, UiKit.mix(UiKit.WELL, accent, .3f), UiKit.PANEL_SHADE);
        UiKit.fittedText(g, font, "VS", middle, y1 + 64, 18, 0xFFFFFFFF, true);
    }
}
