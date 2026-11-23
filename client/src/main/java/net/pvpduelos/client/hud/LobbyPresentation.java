package net.pvpduelos.client.hud;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;

public final class LobbyPresentation {
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/trypvp_logo.png");
    private static final float WELCOME_DURATION = 3.1f;
    private static final long WELCOME_WINDOW = 15_000_000_000L;

    private boolean welcomed;
    private boolean welcomePending;
    private long connectedAt;
    private long welcomeAt;
    private Search search;
    private boolean waitingForArena;
    private long arenaStatusChangedAt;

    private record Search(String mode, boolean ranked, ItemStack icon, int accent, long enteredAt, long visibleSince,
                          int estimate) {}

    public void connected() {
        connectedAt = System.nanoTime();
    }

    public void confirmServer() {
        if (welcomed || welcomePending || connectedAt == 0 || System.nanoTime() - connectedAt > WELCOME_WINDOW) return;
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null || !server.ip.strip().toLowerCase(Locale.ROOT).matches("trypvp\\.seedloaf\\.gg\\.?(?::[0-9]+)?")) return;
        welcomePending = true;
    }

    public void reset() {
        welcomed = false;
        welcomePending = false;
        connectedAt = 0;
        welcomeAt = 0;
        stopSearch();
    }

    public void searching(String mode, boolean ranked, ItemStack icon, int accent, int seconds, int estimate) {
        long now = System.nanoTime();
        boolean sameQueue = search != null && search.mode().equals(mode) && search.ranked() == ranked;
        if (!sameQueue) {
            waitingForArena = false;
            arenaStatusChangedAt = 0;
        }
        long enteredAt = now - Math.max(0, seconds) * 1_000_000_000L;
        if (sameQueue) enteredAt = Math.min(enteredAt, search.enteredAt());
        int expected = sameQueue && estimate == 0 ? search.estimate() : estimate;
        search = new Search(mode, ranked, icon, accent, enteredAt, sameQueue ? search.visibleSince() : now, expected);
        dismissWelcome();
    }

    public void stopSearch() {
        search = null;
        waitingForArena = false;
        arenaStatusChangedAt = 0;
    }

    public void arenaStatus(String mode, boolean ranked, boolean ready) {
        boolean waiting = !ready;
        if (search != null && search.mode().equals(mode) && search.ranked() == ranked && waiting != waitingForArena) {
            waitingForArena = waiting;
            arenaStatusChangedAt = System.nanoTime();
        }
    }

    private String queueStatus() {
        return waitingForArena ? "Esperando arena" : "Buscando rival";
    }

    /** Objeto y color del modo que se está buscando (para el escenario de la pantalla de búsqueda). */
    public ItemStack searchIcon() {
        return search == null ? ItemStack.EMPTY : search.icon();
    }

    public int searchAccent() {
        return search == null ? UiKit.ACCENT : search.accent();
    }

    public String queueLabel() {
        return search == null ? "" : search.mode() + (search.ranked() ? " · Ranked" : " · Unranked");
    }

    private String searchTime(long now) {
        int secs = (int) Math.min(359999, Math.max(0, (now - search.enteredAt()) / 1_000_000_000L));
        return (secs < 600 ? "0" : "") + UiKit.clock(secs);
    }

    public void prioritizeCombat() {
        stopSearch();
        dismissWelcome();
    }

    private void dismissWelcome() {
        welcomePending = false;
        welcomed = true;
        welcomeAt = 0;
    }

    public void render(GuiGraphics graphics) {
        long now = System.nanoTime();
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        float motion = UiKit.motion(client);
        if (welcomePending) {
            if (now - connectedAt > WELCOME_WINDOW) dismissWelcome();
            else if (client.screen == null) {
                dismissWelcome();
                welcomeAt = now;
            }
        }
        if (welcomeAt != 0) {
            float age = (now - welcomeAt) / 1_000_000_000f;
            if (age < WELCOME_DURATION && client.screen == null) welcome(graphics, client, age, motion);
            else dismissWelcome();
        }
        if (search != null && client.screen == null) queue(graphics, client, now, motion);
    }

    private static void welcome(GuiGraphics graphics, Minecraft client, float age, float motion) {
        float fade = UiKit.ease(Math.min(age / .54f, (WELCOME_DURATION - age) / .68f));
        if (fade < .08f) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int x = width / 2;
        int y = height / 2 - 11;
        int size = Math.min(177, Math.min(width - 36, height - 48));
        if (size < 28) return;
        graphics.fillGradient(0, 0, width, height, UiKit.alpha(0xEE19120D, fade), UiKit.alpha(0xF2050507, fade));
        UiKit.vignette(graphics, width, height, .86f * fade);
        float breathe = 1f + .04f * (float) Math.sin(age * 2.2f) * motion;
        UiKit.glow(graphics, x, y, size * .95f * breathe, UiKit.alpha(UiKit.ACCENT, .30f * fade));
        UiParticles.SHARED.tick(motion);
        if (age < WELCOME_DURATION - .7f) {
            UiParticles.SHARED.ambient(0, height / 4, width, height, UiKit.ACCENT_LIGHT, motion);
        }
        UiParticles.SHARED.renderDust(graphics);
        float entranceLight = UiKit.lightPulse(age / 1.25f, motion) * fade;
        UiKit.glowEllipse(graphics, x, y, size * .72f, size * .44f,
                UiKit.alpha(UiKit.ACCENT_LIGHT, .34f * entranceLight));
        int half = size / 2;
        float arrival = UiKit.spring(age * .72f);
        float exit = UiKit.ease((age - 2.65f) / .45f);
        int lift = Math.round((14f * (1f - arrival) - 8f * exit) * motion);
        float scale = size / 640f * (1f - (.21f * (1f - arrival) - .06f * exit) * motion);
        float exposure = motion > 0f ? UiKit.ease((age - .14f) / .97f) : 1f;
        int paper = UiKit.mix(0xFFCAAE83, 0xFFFFF5E2, exposure);
        drawWelcomeLogo(graphics, x, y + lift + 5, scale, UiKit.alpha(0xFF080506, fade * .78f));
        drawWelcomeLogo(graphics, x, y + lift, scale, UiKit.alpha(paper, fade));
        if (motion > 0f && age >= .28f && age < 1.13f) {
            float pass = (age - .28f) / .85f;
            float beam = (float) Math.sin(Math.PI * pass) * motion * fade;
            float beamX = x - half + size * pass;
            UiKit.glowEllipse(graphics, beamX, y + lift, size * .27f, size * .63f,
                    UiKit.alpha(0xFFFFD39A, beam * .20f));
        }
        float subtitle = fade * (motion > 0f ? UiKit.ease((age - .54f) / .6f) : 1f);
        if (subtitle < .08f) return;
        var title = UiKit.text("BIENVENIDO A LA ARENA");
        int titleY = y + half + 12 + Math.round(5f * (1f - subtitle) * motion);
        int underline = Math.round(Math.min(36, size / 4) * subtitle);
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, titleY, Math.min(1f, (width - 24) / (float) Math.max(1, client.font.width(title))));
        graphics.drawCenteredString(client.font, title, x, titleY, UiKit.alpha(UiKit.ACCENT_LIGHT, subtitle));
        graphics.pose().popMatrix();
        graphics.fill(x - underline, titleY + 14, x + underline, titleY + 15, UiKit.alpha(UiKit.ACCENT, subtitle * .48f));
        float greet = fade * (motion > 0f ? UiKit.ease((age - .85f) / .5f) : 1f);
        if (greet < .08f || client.player == null || titleY + 34 > height) return;
        var name = UiKit.text("Bienvenido, " + client.player.getGameProfile().name());
        int nameWidth = client.font.width(name);
        int face = 12;
        int rowWidth = face + 6 + nameWidth;
        int rowX = x - rowWidth / 2;
        int rowY = titleY + 22 + Math.round(4 * (1f - greet) * motion);
        UiKit.round(graphics, rowX - 1, rowY - 1, rowX + face + 1, rowY + face + 1, 2, UiKit.alpha(UiKit.ACCENT, greet * .7f));
        PlayerFaceRenderer.draw(graphics, client.player.getSkin(), rowX, rowY, face, UiKit.alpha(0xFFFFFFFF, greet));
        graphics.drawString(client.font, name, rowX + face + 6, rowY + 2, UiKit.alpha(UiKit.TEXT_DARK, greet), false);
    }

    private static void drawWelcomeLogo(GuiGraphics graphics, int x, int y, float scale, int color) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.blit(RenderPipelines.GUI_TEXTURED, LOGO, -320, -320, 0f, 0f, 640, 640, 640, 640,
                color);
        graphics.pose().popMatrix();
    }

    private void queue(GuiGraphics graphics, Minecraft client, long now, float motion) {
        int width = graphics.guiWidth();
        int center = width / 2;
        int half = Math.min(116, (width - 12) / 2);
        if (half < 44) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        int y = 10 - Math.round(14 * (1f - UiKit.ease(age / .34f)) * motion);
        renderSearchCard(graphics, client, center - half, y, center + half, now, motion, null);
    }

    /**
     * Radar de búsqueda para el panel de K: barrido giratorio, ondas que salen del icono del modo y señales que
     * aparecen al pasar el barrido. Solo decorativo; los datos reales siguen en la tarjeta de búsqueda.
     */
    public void renderRadar(GuiGraphics g, int cx, int cy, int radius, long now, float motion, boolean active) {
        if (search == null || radius < 18) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        int accent = waitingForArena ? UiKit.mix(search.accent(), UiKit.ACCENT_EDGE, .72f) : search.accent();
        float live = active ? 1f : .35f;
        UiKit.ring(g, cx, cy + 2, radius + 2, radius + 2, 0x40000000);
        UiKit.ring(g, cx, cy, radius, radius, UiKit.mix(UiKit.WELL, accent, .08f));
        UiKit.ring(g, cx, cy, radius, 1.2f, UiKit.alpha(accent, .55f * live));
        UiKit.ring(g, cx, cy, radius * .66f, 1f, UiKit.alpha(accent, .16f));
        UiKit.ring(g, cx, cy, radius * .33f, 1f, UiKit.alpha(accent, .16f));
        g.fill(cx - radius + 3, cy, cx + radius - 3, cy + 1, UiKit.alpha(accent, .10f));
        g.fill(cx, cy - radius + 3, cx + 1, cy + radius - 3, UiKit.alpha(accent, .10f));

        float spin = active ? (age * 2.1f + .34f * (float) Math.sin(age * 2.6f)) * motion : .6f;
        for (int k = 11; k >= 0; k--) {
            float strength = (1f - k / 12f) * live;
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().rotate(spin - k * .075f);
            g.fillGradient(14, -1, radius - 1, k == 0 ? 1 : 2,
                    UiKit.alpha(accent, strength * (k == 0 ? .80f : .16f)),
                    UiKit.alpha(accent, strength * .03f));
            g.pose().popMatrix();
        }
        if (motion > 0f && active) {
            for (int i = 0; i < 2; i++) {
                float t = ((age + i * .8f) % 1.6f) / 1.6f;
                float r = 14 + (radius - 14) * UiKit.ease(t);
                float wave = UiKit.lightPulse(t, motion);
                UiKit.ring(g, cx, cy, r, 1.4f, UiKit.alpha(accent, .60f * wave));
            }
        }
        for (int i = 0; i < 4; i++) {
            double angle = (i * 2.399 + 0.7) % (Math.PI * 2);
            float dist = radius * (.42f + .14f * ((i * 37) % 4));
            double behind = ((spin - angle) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2);
            float glow = (float) Math.max(0, 1 - behind / 2.4) * live;
            if (glow < .04f) continue;
            int bx = Math.round(cx + (float) Math.cos(angle) * dist);
            int by = Math.round(cy + (float) Math.sin(angle) * dist);
            UiKit.ring(g, bx + .5f, by + .5f, 3.2f, 3.2f, UiKit.alpha(accent, .22f * glow));
            g.fill(bx - 1, by - 1, bx + 2, by + 2, UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .45f), .9f * glow));
        }
        UiKit.ring(g, cx, cy, 13, 13, UiKit.mix(UiKit.PANEL_SHADE, accent, .22f));
        UiKit.ring(g, cx, cy, 13, 1.2f, UiKit.alpha(accent, .8f));
        float beat = active ? UiKit.lightPulse((age % 1.6f) / 1.6f, motion) : 0f;
        UiKit.glow(g, cx, cy, 20f, UiKit.alpha(accent, beat * .36f));
        float bob = motion > 0f && active ? (float) Math.sin(age * 2.4) * 1.2f : 0f;
        g.pose().pushMatrix();
        g.pose().translate(0, bob);
        UiKit.scaleAround(g, cx, cy, 1.15f + beat * .10f);
        g.renderItem(search.icon(), cx - 8, cy - 8);
        g.pose().popMatrix();
    }

    public void renderSearchCard(GuiGraphics graphics, Minecraft client, int x, int y, int right,
            long now, float motion, String statusOverride) {
        int width = right - x;
        if (search == null || width < 78) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        float arenaChange = arenaStatusChangedAt == 0 || motion == 0f ? 1f
                : UiKit.ease((now - arenaStatusChangedAt) / 330_000_000f);
        int arenaColor = UiKit.mix(search.accent(), UiKit.ACCENT_EDGE, .72f);
        float arenaTint = waitingForArena ? arenaChange : 1f - arenaChange;
        int accent = UiKit.mix(search.accent(), arenaColor, arenaTint);
        int border = UiKit.mix(UiKit.OUTLINE, accent, .42f);
        int tint = UiKit.mix(UiKit.PANEL_LIGHT, accent, .22f);
        UiKit.shadow(graphics, x, y, right, y + 47, 8);
        UiKit.framed(graphics, x, y, right, y + 47, 8, border, tint, UiKit.PANEL_SHADE);
        graphics.enableScissor(x + 2, y + 2, right - 2, y + 44);
        float field = waitingForArena ? .13f : .21f;
        float drift = motion * (float) Math.sin(age * 1.9f) * width * .12f;
        UiKit.glowEllipse(graphics, x + width * .28f + drift, y + 23f, width * .66f, 32f,
                UiKit.alpha(accent, field));
        float confirmed = UiKit.lightPulse(age / .49f, motion);
        if (confirmed > 0f) {
            UiKit.glowEllipse(graphics, x + 18f + width * .55f * UiKit.ease(age / .49f),
                    y + 23f, width * .48f, 24f, UiKit.alpha(accent, .30f * confirmed));
        }
        graphics.disableScissor();
        UiKit.framed(graphics, x + 7, y + 6, x + 31, y + 30, 6,
                border, UiKit.mix(UiKit.WELL, accent, .20f), UiKit.WELL);
        graphics.renderItem(search.icon(), x + 11, y + 10);

        var font = client.font;
        String type = search.ranked() ? "Ranked" : "Unranked";
        String time = searchTime(now);
        float waited = (now - search.enteredAt()) / 1_000_000_000f;
        boolean timedEstimate = search.estimate() > 0 && waited < search.estimate()
                && !waitingForArena && statusOverride == null;
        String status = statusOverride != null ? statusOverride : queueStatus();
        if (timedEstimate && width >= 184) status += " · ≈" + search.estimate() + " s";
        int statusColor = waitingForArena || statusOverride != null
                ? UiKit.mix(UiKit.TEXT_MUTED, UiKit.ACCENT_LIGHT, .6f) : UiKit.TEXT_MUTED;
        int timerWidth = UiKit.width(font, time);
        int chipWidth = UiKit.width(font, type) + 12;
        int textX = x + 37;
        boolean compact = width < Math.max(chipWidth, timerWidth) + 119;
        if (compact) {
            UiKit.fittedText(graphics, font, search.mode(), textX, y + 7, right - 8 - textX, UiKit.TEXT_DARK, false);
            UiKit.fittedText(graphics, font, status, textX, y + 20, right - 8 - textX, statusColor, false);
            UiKit.fittedText(graphics, font, type + "  /  " + time, x + width / 2, y + 32,
                    width - 16, UiKit.TEXT_MUTED, true);
        } else {
            int clockX = right - 9 - timerWidth;
            int chipX = right - 8 - chipWidth;
            UiKit.fittedText(graphics, font, search.mode(), textX, y + 7, clockX - 8 - textX, UiKit.TEXT_DARK, false);
            UiKit.fittedText(graphics, font, status, textX, y + 21, chipX - 8 - textX, statusColor, false);
            graphics.drawString(font, UiKit.text(time), clockX, y + 7, UiKit.TEXT_MUTED, false);
            UiKit.framed(graphics, chipX, y + 17, right - 8, y + 33, 5,
                    border, UiKit.mix(UiKit.PANEL_LIGHT, accent, .14f), UiKit.PANEL_SHADE);
            UiKit.fittedText(graphics, font, type, chipX + chipWidth / 2, y + 21,
                    chipWidth - 8, UiKit.TEXT_DARK, true);
        }

        int yTrack = y + 41;
        int trackLeft = x + 10;
        int trackRight = right - 10;
        UiKit.round(graphics, trackLeft, yTrack, trackRight, yTrack + 2, 1, UiKit.WELL_EDGE);
        if (waitingForArena || statusOverride != null) {
            UiKit.fadeLine(graphics, trackLeft, trackRight, yTrack, UiKit.alpha(accent, .70f), .24f, .44f);
            if (waitingForArena && motion > 0f) {
                int marker = trackLeft + Math.round((trackRight - trackLeft) * arenaChange);
                float signal = (1f - arenaChange) * motion;
                UiKit.glowEllipse(graphics, marker, yTrack + 1f, 13f, 5f, UiKit.alpha(accent, signal * .75f));
            }
            return;
        }
        if (timedEstimate) {
            int end = trackLeft + Math.round((trackRight - trackLeft) * Math.clamp(waited / search.estimate(), 0f, 1f));
            if (end > trackLeft) UiKit.roundGradient(graphics, trackLeft, yTrack, end, yTrack + 2, 1,
                    UiKit.alpha(accent, .46f), accent);
            return;
        }
        int segment = Math.min(42, (trackRight - trackLeft) / 2);
        float sweep = .5f - .5f * (float) Math.cos(age * 2.6f) * motion;
        int start = trackLeft + Math.round((trackRight - trackLeft - segment) * sweep);
        UiKit.roundGradient(graphics, start, yTrack - 1, start + segment, yTrack + 3, 2,
                UiKit.alpha(accent, .49f), UiKit.alpha(accent, .20f));
        if (motion > 0f) {
            float light = UiKit.lightPulse((age % 1.8f) / 1.8f, motion);
            UiKit.glowEllipse(graphics, start + segment / 2f, yTrack + 1f,
                    segment * .52f, 5f, UiKit.alpha(accent, .48f * light));
        }
        UiKit.round(graphics, start + segment / 4, yTrack, start + segment * 3 / 4, yTrack + 2, 1,
                UiKit.mix(accent, UiKit.TEXT_DARK, .31f));
    }
}
