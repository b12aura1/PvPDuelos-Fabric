package net.pvpduelos.client.hud;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.HudBanner;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;

public final class LobbyPresentation {
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/trypvp_logo.png");
    private static final float WELCOME_DURATION = 3.1f;
    private static final long WELCOME_WINDOW = 15_000_000_000L;

    private boolean welcomed;
    private long welcomePendingAt;
    private long connectedAt;
    private long welcomeAt;
    private final UiParticles welcomeParticles = new UiParticles();
    private Search search;
    private boolean waitingForArena;
    private long arenaStatusChangedAt;
    private float arenaTintFrom;

    private record Search(String mode, boolean ranked, ItemStack icon, int accent, long enteredAt, long visibleSince,
                          int estimate) {}

    public void connected() {
        connectedAt = System.nanoTime();
    }

    public boolean awaitingWelcome() {
        return !welcomed && welcomePendingAt == 0 && connectedAt != 0;
    }

    public void confirmServer() {
        if (!awaitingWelcome() || System.nanoTime() - connectedAt > WELCOME_WINDOW) return;
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null || !server.ip.strip().toLowerCase(Locale.ROOT).matches("trypvp\\.seedloaf\\.gg\\.?(?::[0-9]+)?")) return;
        confirmPracticeLobby();
    }

    /** Invocado cuando el puente de TryPvP reconoce el inventario del lobby. */
    public void confirmPracticeLobby() {
        if (awaitingWelcome()) welcomePendingAt = System.nanoTime();
    }

    public void reset() {
        welcomed = false;
        welcomePendingAt = 0;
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
            long now = System.nanoTime();
            arenaTintFrom = arenaTint(now, 1f);
            waitingForArena = waiting;
            arenaStatusChangedAt = now;
        }
    }

    private float arenaTransition(long now, float motion) {
        return arenaStatusChangedAt == 0 || motion <= 0f ? 1f
                : UiKit.ease((now - arenaStatusChangedAt) / 330_000_000f);
    }

    private float arenaTint(long now, float motion) {
        float target = waitingForArena ? 1f : 0f;
        return arenaTintFrom + (target - arenaTintFrom) * arenaTransition(now, motion);
    }

    private String queueStatus() {
        return waitingForArena ? "Esperando arena" : "Buscando rival";
    }

    /** Objeto y color del modo que se está buscando (para el escenario de la pantalla de búsqueda). */
    public String searchMode() {
        return search == null ? "" : search.mode();
    }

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
        welcomePendingAt = 0;
        welcomed = true;
        welcomeAt = 0;
        welcomeParticles.clear();
    }

    public void render(GuiGraphicsExtractor graphics) {
        long now = System.nanoTime();
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        float motion = UiKit.motion(client);
        if (welcomePendingAt != 0) {
            if (now - welcomePendingAt > WELCOME_WINDOW) dismissWelcome();
            else if (client.gui.screen() == null) {
                dismissWelcome();
                welcomeAt = now;
            }
        }
        if (welcomeAt != 0) {
            float age = (now - welcomeAt) / 1_000_000_000f;
            if (age < WELCOME_DURATION && client.gui.screen() == null) welcome(graphics, client, age, motion);
            else dismissWelcome();
        }
        if (search != null && client.gui.screen() == null) queue(graphics, client, now, motion);
    }

    private void welcome(GuiGraphicsExtractor graphics, Minecraft client, float age, float motion) {
        float fade = motion <= 0f ? 1f : UiKit.ease(Math.min(age / .37f, (WELCOME_DURATION - age) / .58f));
        if (fade < .08f) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int x = width / 2;
        if (motion <= 0f || width < 130 || height < 115) {
            if (width < 62 || height < 42) return;
            int cardWidth = Math.min(178, width - 16);
            int left = x - cardWidth / 2;
            UiKit.framed(graphics, left, 8, left + cardWidth, 38, 7,
                    UiKit.alpha(UiKit.ACCENT, fade * .64f), UiKit.alpha(UiKit.PANEL_LIGHT, fade),
                    UiKit.alpha(UiKit.PANEL_SHADE, fade));
            drawWelcomeLogo(graphics, left + 17, 23, 24f / 640f, UiKit.alpha(0xFFFFFFFF, fade));
            UiKit.fittedText(graphics, client.font, "Bienvenido a TryPvP", left + 33, 19, cardWidth - 40,
                    UiKit.alpha(UiKit.ACCENT_LIGHT, fade), false);
            return;
        }
        int y = height / 2 - 11;
        int size = Math.min(177, Math.min(width - 36, height - 48));
        if (size < 28) return;
        int half = size / 2;
        float lightIn = UiKit.settle((age - .04f) / .66f);
        float lobbyReveal = UiKit.settle((age - 1.90f) / .95f) * motion;
        UiKit.cinemaBackdrop(graphics, width, height, x, y, UiKit.ACCENT, .18f, fade * (1f - .72f * lobbyReveal));
        UiKit.glow(graphics, x, y - size * .09f, size * (.74f + .19f * lightIn),
                UiKit.alpha(UiKit.ACCENT, (.16f + .16f * lightIn) * fade));
        int shot = Math.min(width / 2 - 8, size);
        UiKit.cinematicSweep(graphics, x - shot, Math.max(8, y - size / 2), x + shot,
                Math.min(height - 8, y + size / 2), UiKit.ACCENT_LIGHT, 1,
                (age - .09f) / .94f, fade * motion);
        welcomeParticles.tick(motion);
        if (age > .28f && age < 1.2f) {
            welcomeParticles.ambient(x - shot, Math.max(0, y - half),
                    x + shot, Math.min(height, y + half), UiKit.ACCENT_LIGHT, motion * .62f);
        }
        welcomeParticles.renderDust(graphics);
        float entranceLight = UiKit.lightPulse(age / 1.25f, motion) * fade;
        UiKit.glowEllipse(graphics, x, y, size * .72f, size * .44f,
                UiKit.alpha(UiKit.ACCENT_LIGHT, .34f * entranceLight));
        float approach = UiKit.arrivalOffset(age / .86f, .28f * motion);
        float landing = UiKit.lightPulse((age - .27f) / .57f, motion);
        float exit = UiKit.settle((age - 2.28f) / .82f);
        int lift = Math.round((36f * approach - 14f * exit) * motion - 4f * landing);
        float scale = size / 640f * (1f - (.46f * approach - .10f * exit) * motion + .052f * landing);
        float exposure = motion > 0f ? UiKit.ease((age - .14f) / .97f) : 1f;
        int paper = UiKit.mix(0xFFD7BA92, 0xFFFFFFFF, exposure);
        drawWelcomeLogo(graphics, x, y + lift + 5, scale, UiKit.alpha(0xFF080506, fade * .78f));
        drawWelcomeLogo(graphics, x, y + lift, scale, UiKit.alpha(paper, fade));
        if (motion > 0f && age >= .28f && age < 1.13f) {
            float pass = (age - .28f) / .85f;
            float beam = (float) Math.sin(Math.PI * pass) * motion * fade;
            float beamX = x - half + size * pass;
            UiKit.clippedGlow(graphics, x - half, y + lift - half, x + half, y + lift + half,
                    beamX, y + lift, size * .23f, size * .46f, UiKit.alpha(0xFFFFD39A, beam * .20f));
        }
        float subtitle = fade * (motion > 0f ? UiKit.ease((age - .54f) / .6f) : 1f);
        if (subtitle < .08f) return;
        var title = UiKit.text("BIENVENIDO A LA ARENA");
        int titleY = y + half + 12 + Math.round(5f * (1f - subtitle) * motion);
        int underline = Math.round(Math.min(36, size / 4) * subtitle);
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, titleY, Math.min(1f, (width - 24) / (float) Math.max(1, client.font.width(title))));
        graphics.centeredText(client.font, title, x, titleY, UiKit.alpha(UiKit.ACCENT_LIGHT, subtitle));
        graphics.pose().popMatrix();
        graphics.fill(x - underline, titleY + 14, x + underline, titleY + 15, UiKit.alpha(UiKit.ACCENT, subtitle * .48f));
        float greet = fade * (motion > 0f ? UiKit.ease((age - .85f) / .5f) : 1f);
        if (greet < .08f || client.player == null || titleY + 34 > height) return;
        String name = "Bienvenido, " + client.player.getGameProfile().name();
        int nameWidth = Math.min(width - 42, UiKit.width(client.font, name));
        int face = 12;
        int rowWidth = face + 6 + nameWidth;
        int rowX = x - rowWidth / 2;
        int rowY = titleY + 22 + Math.round(4 * (1f - greet) * motion);
        UiKit.round(graphics, rowX - 1, rowY - 1, rowX + face + 1, rowY + face + 1, 2, UiKit.alpha(UiKit.ACCENT, greet * .7f));
        PlayerFaceExtractor.extractRenderState(graphics, client.player.getSkin(), rowX, rowY, face, UiKit.alpha(0xFFFFFFFF, greet));
        UiKit.fittedText(graphics, client.font, name, rowX + face + 6, rowY + 2,
                nameWidth, UiKit.alpha(UiKit.TEXT_DARK, greet), false);
    }

    private static void drawWelcomeLogo(GuiGraphicsExtractor graphics, int x, int y, float scale, int color) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.blit(RenderPipelines.GUI_TEXTURED, LOGO, -320, -320, 0f, 0f, 640, 640, 640, 640,
                color);
        graphics.pose().popMatrix();
    }

    private void queue(GuiGraphicsExtractor graphics, Minecraft client, long now, float motion) {
        int width = graphics.guiWidth();
        int center = width / 2;
        int half = Math.min(116, (width - 12) / 2);
        if (half < 44) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        int y = 10 - Math.round(9f * UiKit.arrivalOffset(age / .36f, .32f * motion) * motion);
        renderSearchCard(graphics, client, center - half, y, center + half, now, motion, null);
    }

    /**
     * Radar de búsqueda para el panel de K: barrido giratorio, ondas que salen del icono del modo y señales que
     * aparecen al pasar el barrido. Solo decorativo; los datos reales siguen en la tarjeta de búsqueda.
     */
    public void renderRadar(GuiGraphicsExtractor g, int cx, int cy, int radius, long now, float motion, boolean active) {
        if (search == null || radius < 18) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        float arenaTint = arenaTint(now, motion);
        int accent = UiKit.mix(search.accent(), UiKit.ACCENT_EDGE, .72f * arenaTint);
        float scanStrength = 1f - .6f * arenaTint;
        float live = active ? 1f : .35f;
        boolean low = ClientSettings.quality() == ClientSettings.Quality.LOW;
        UiKit.glow(g, cx, cy + 2, radius + 5, 0x62000000);
        UiKit.ring(g, cx, cy, radius, radius, UiKit.mix(UiKit.WELL, accent, .08f));
        UiKit.ring(g, cx, cy, radius, 1.2f, UiKit.alpha(accent, .55f * live));
        UiKit.ring(g, cx, cy, radius * .66f, 1f, UiKit.alpha(accent, .16f));
        UiKit.ring(g, cx, cy, radius * .33f, 1f, UiKit.alpha(accent, .16f));
        g.fill(cx - radius + 3, cy, cx + radius - 3, cy + 1, UiKit.alpha(accent, .10f));
        g.fill(cx, cy - radius + 3, cx + 1, cy + radius - 3, UiKit.alpha(accent, .10f));

        float spin = active ? (age * 2.1f + .34f * (float) Math.sin(age * 2.6f)) * motion : .6f;
        int rays = !active || motion <= 0f ? 1 : low ? 5 : 12;
        for (int k = rays - 1; k >= 0; k--) {
            float offset = rays > 1 ? k / (float) (rays - 1) : 0f;
            float strength = (1f - offset * .92f) * live * scanStrength;
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().rotate(spin - offset * .825f);
            g.fillGradient(14, -1, radius - 1, k == 0 ? 1 : 2,
                    UiKit.alpha(accent, strength * (k == 0 ? .80f : .16f)),
                    UiKit.alpha(accent, strength * .03f));
            g.pose().popMatrix();
        }
        if (motion > 0f && active) {
            int ripples = low ? 1 : 2;
            for (int i = 0; i < ripples; i++) {
                float t = ((age + i * .8f) % 1.6f) / 1.6f;
                float r = 14 + (radius - 14) * UiKit.ease(t);
                float wave = UiKit.lightPulse(t, motion);
                UiKit.ring(g, cx, cy, r, 1.4f, UiKit.alpha(accent, .60f * wave * scanStrength));
            }
        }
        for (int i = 0; i < 4; i++) {
            double angle = (i * 2.399 + 0.7) % (Math.PI * 2);
            float dist = radius * (.42f + .14f * ((i * 37) % 4));
            double behind = ((spin - angle) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2);
            float glow = (float) Math.max(0, 1 - behind / 2.4) * live * scanStrength;
            if (glow < .04f) continue;
            int bx = Math.round(cx + (float) Math.cos(angle) * dist);
            int by = Math.round(cy + (float) Math.sin(angle) * dist);
            if (!low) UiKit.glow(g, bx + .5f, by + .5f, 3.2f, UiKit.alpha(accent, .22f * glow));
            g.fill(bx - 1, by - 1, bx + 2, by + 2, UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .45f), .9f * glow));
        }
        UiKit.ring(g, cx, cy, 13, 13, UiKit.mix(UiKit.PANEL_SHADE, accent, .22f));
        UiKit.ring(g, cx, cy, 13, 1.2f, UiKit.alpha(accent, .8f));
        float beat = active ? UiKit.lightPulse((age % 1.6f) / 1.6f, motion) : 0f;
        UiKit.glow(g, cx, cy, 20f, UiKit.alpha(accent, beat * .36f));
        float bob = active ? (float) Math.sin(age * 2.4) * 1.2f * motion : 0f;
        g.pose().pushMatrix();
        g.pose().translate(0, bob);
        UiKit.scaleAround(g, cx, cy, 1.15f + beat * .10f);
        g.item(search.icon(), cx - 8, cy - 8);
        g.pose().popMatrix();
    }

    public void renderSearchCard(GuiGraphicsExtractor graphics, Minecraft client, int x, int y, int right,
            long now, float motion, String statusOverride) {
        int width = right - x;
        if (search == null || width < 24) return;
        float age = (now - search.visibleSince()) / 1_000_000_000f;
        if (width < 78) {
            int center = (x + right) / 2;
            HudBanner.frame(graphics, x, y, right, y + 47, search.accent(), age / .52f, motion, 1);
            UiKit.fittedText(graphics, client.font, search.mode(), center, y + 6, width - 8,
                    UiKit.mix(UiKit.TEXT_DARK, search.accent(), .44f), true);
            UiKit.fittedText(graphics, client.font, statusOverride == null ? queueStatus() : statusOverride,
                    center, y + 19, width - 8, UiKit.TEXT_MUTED, true);
            String time = searchTime(now);
            String type = search.ranked() ? "Ranked" : "Unranked";
            String footer = type + " · " + time;
            if (UiKit.width(client.font, footer) > width - 8) footer = time;
            UiKit.fittedText(graphics, client.font, footer, center, y + 32, width - 8, UiKit.TEXT_DARK, true);
            return;
        }
        float arenaChange = arenaTransition(now, motion);
        int arenaColor = UiKit.mix(search.accent(), UiKit.ACCENT_EDGE, .72f);
        float arenaTint = arenaTint(now, motion);
        int modeColor = search.accent();
        int accent = UiKit.mix(modeColor, arenaColor, arenaTint);
        int modeTitle = UiKit.mix(UiKit.TEXT_DARK, modeColor, .44f);
        int border = UiKit.mix(UiKit.OUTLINE, accent, .42f);
        HudBanner.frame(graphics, x, y, right, y + 47, accent, age / .52f, motion, 1);
        graphics.enableScissor(x + 2, y + 2, right - 2, y + 44);
        float field = .21f - .08f * arenaTint;
        float drift = motion * (float) Math.sin(age * 1.9f) * width * .12f;
        UiKit.glowEllipse(graphics, x + width * .28f + drift, y + 23f, width * .66f, 32f,
                UiKit.alpha(accent, field));
        float confirmed = UiKit.lightPulse(age / .49f, motion);
        if (confirmed > 0f) {
            UiKit.glowEllipse(graphics, x + 18f + width * .55f * UiKit.ease(age / .49f),
                    y + 23f, width * .48f, 24f, UiKit.alpha(accent, .30f * confirmed));
        }
        float arenaSignal = UiKit.lightPulse(arenaChange, motion);
        if (arenaSignal > .02f) {
            float beamX = x + 14f + (width - 28f) * arenaChange;
            UiKit.glowEllipse(graphics, beamX, y + 28f, width * .28f, 18f,
                    UiKit.alpha(arenaColor, .24f * arenaSignal));
        }
        graphics.disableScissor();
        graphics.fillGradient(x + 3, y + 8, x + 5, y + 30,
                UiKit.alpha(modeColor, .9f), UiKit.alpha(modeColor, .19f));
        UiKit.framed(graphics, x + 7, y + 6, x + 31, y + 30, 6,
                UiKit.mix(UiKit.OUTLINE, modeColor, .50f), UiKit.mix(UiKit.WELL, modeColor, .26f), UiKit.WELL);
        float iconEntry = UiKit.arrivalOffset(age / .46f, .36f * motion) * motion;
        float readyBeat = arenaSignal;
        UiKit.glow(graphics, x + 19, y + 18, 12f, UiKit.alpha(accent, .24f * Math.max(readyBeat, confirmed)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 19, y + 18 + 3f * iconEntry);
        graphics.pose().rotate(-.28f * iconEntry + .12f * readyBeat);
        float iconScale = 1f - .23f * iconEntry + .13f * readyBeat;
        graphics.pose().scale(iconScale, iconScale);
        graphics.item(search.icon(), -8, -8);
        graphics.pose().popMatrix();

        var font = client.font;
        String type = search.ranked() ? "Ranked" : "Unranked";
        String time = searchTime(now);
        float waited = (now - search.enteredAt()) / 1_000_000_000f;
        boolean timedEstimate = search.estimate() > 0 && waited < search.estimate()
                && !waitingForArena && statusOverride == null;
        String status = statusOverride != null ? statusOverride : queueStatus();
        int statusColor = waitingForArena || statusOverride != null
                ? UiKit.mix(UiKit.TEXT_MUTED, UiKit.ACCENT_LIGHT, .6f) : UiKit.TEXT_MUTED;
        int timerWidth = UiKit.width(font, time);
        int chipWidth = UiKit.width(font, type) + 12;
        int textX = x + 37;
        int clockX = right - 9 - timerWidth;
        int chipX = right - 8 - chipWidth;
        int modeWidth = clockX - 8 - textX;
        int statusBudget = Math.max(UiKit.width(font, "Buscando rival"), UiKit.width(font, "Esperando arena"));
        boolean compact = modeWidth < UiKit.width(font, search.mode()) || chipX - 8 - textX < statusBudget;
        int statusWidth = (compact ? right - 8 : chipX - 8) - textX;
        if (timedEstimate) {
            String estimate = status + " · ≈" + search.estimate() + " s";
            if (UiKit.width(font, estimate) <= statusWidth) status = estimate;
        }
        if (compact) {
            UiKit.fittedText(graphics, font, search.mode(), textX, y + 7, right - 8 - textX, modeTitle, false);
            UiKit.fittedText(graphics, font, status, textX, y + 20, statusWidth, statusColor, false);
            UiKit.fittedText(graphics, font, type + "  /  " + time, x + width / 2, y + 32,
                    width - 16, UiKit.TEXT_MUTED, true);
        } else {
            UiKit.fittedText(graphics, font, search.mode(), textX, y + 7, modeWidth, modeTitle, false);
            UiKit.fittedText(graphics, font, status, textX, y + 21, statusWidth, statusColor, false);
            graphics.text(font, UiKit.text(time), clockX, y + 7, UiKit.TEXT_MUTED, false);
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
