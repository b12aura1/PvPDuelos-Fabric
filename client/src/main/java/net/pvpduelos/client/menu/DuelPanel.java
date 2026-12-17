package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.menu.ModeStats.Progress;
import net.pvpduelos.client.ui.MenuBlur;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.RankLadder;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;
import net.pvpduelos.client.ui.UiSound;
import com.mojang.blaze3d.platform.InputConstants;

abstract class DuelPanel extends Screen implements MenuBlur {
    private static long lastPanelFrame;
    static int nextDirection = 1;

    private static String lastPanelTitle;

    static final UiParticles UI_FX = UiParticles.SHARED;
    private static final long AMBIENT_STARTED_AT = System.nanoTime();
    private static int ambientColor = UiKit.ACCENT;
    private static int ambientFrom = UiKit.ACCENT;
    private static int ambientTarget = UiKit.ACCENT;
    private static long ambientChangedAt;

    final Screen parent;
    int left;
    int top;
    int panelWidth;
    int panelHeight;
    private final String subtitle;

    String subtitle() { return subtitle; }

    private long openedAt;
    private long renderFrameAt;
    private boolean chained;
    /** Cambio de pestaña dentro del mismo panel (mismo título): solo se desliza el contenido. */
    private boolean tabSwap;
    private int direction = 1;
    private float offsetX;
    private float offsetY;
    private float trailX;
    private float trailY;
    private float panelScale = 1f;
    private float navigationX;
    private float navigationY;
    private float navigationScale = 1f;
    private record PanelArrival(float x, float y, float scale) {}
    private static PanelArrival lastMovingPanel;
    private PanelArrival interruptedArrival;
    private int backdropFrom;
    private static int lastBackdropTint = UiKit.ACCENT;
    private float headerSweep;
    private boolean laidOut;
    private SkinStage capturedStage;

    DuelPanel(String title, String subtitle, Screen parent) {
        super(Component.literal(title));
        this.subtitle = subtitle;
        this.parent = parent;
    }

    private int revealCount;

    private static long launchAnchorAt;
    private static float launchAnchorX;
    private static float launchAnchorY;

    private float anchorX = Float.NaN;
    private float anchorY;
    private String upperTitle;
    private String activeSubtitle;
    private static final long SUBTITLE_DURATION = 180_000_000L;
    private long subtitleAt;
    private record PanelTooltip(List<Component> lines, int x, int y) {}
    private PanelTooltip pendingTooltip;
    private PanelTooltip shownTooltip;
    private List<Component> measuredTooltip = List.of();
    private List<net.minecraft.util.FormattedCharSequence> tooltipLines = List.of();
    private int tooltipWidth;
    private int measuredScreenWidth;
    private int measuredFontRevision = -1;
    private long tooltipFrameAt;
    private float tooltipProgress;

    void menuTooltip(List<Component> lines, int x, int y) {
        if (!lines.isEmpty()) pendingTooltip = new PanelTooltip(lines, x, y);
    }

    private void drawMenuTooltip(GuiGraphicsExtractor g) {
        float dt = tooltipFrameAt == 0 ? 0f : Math.min(.05f, (renderFrameAt - tooltipFrameAt) / 1_000_000_000f);
        tooltipFrameAt = renderFrameAt;
        float motion = UiKit.motion(minecraft);
        if (shownTooltip == null || motion <= 0f) shownTooltip = pendingTooltip;
        boolean same = shownTooltip != null && pendingTooltip != null
                && shownTooltip.lines().equals(pendingTooltip.lines());
        if (same) shownTooltip = pendingTooltip;
        tooltipProgress = motion <= 0f ? (same ? 1f : 0f)
                : Math.clamp(tooltipProgress + (same ? dt / .16f : -dt / .10f), 0f, 1f);
        if (tooltipProgress <= 0f && !same) shownTooltip = pendingTooltip;
        var tip = shownTooltip;
        if (tip == null) return;
        float appear = UiKit.ease(tooltipProgress);
        if (appear <= .05f || width < 30 || height < 26) return;
        if (width != measuredScreenWidth || measuredFontRevision != UiKit.fontRevision()
                || !measuredTooltip.equals(tip.lines())) {
            int textWidth = 36;
            for (Component line : tip.lines()) textWidth = Math.max(textWidth, font.width(line));
            tooltipWidth = Math.min(width - 8, textWidth + 16);
            var wrapped = new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for (Component line : tip.lines()) wrapped.addAll(font.split(line, tooltipWidth - 16));
            tooltipLines = List.copyOf(wrapped);
            measuredTooltip = List.copyOf(tip.lines());
            measuredScreenWidth = width;
            measuredFontRevision = UiKit.fontRevision();
        }
        int w = tooltipWidth;
        int maxLines = Math.max(1, (height - 15) / 11);
        int count = Math.min(tooltipLines.size(), maxLines);
        if (count == 0) return;
        int h = 10 + count * 11;
        int x = Math.clamp(tip.x() + 13, 4, width - w - 4);
        int targetY = Math.clamp(tip.y() + 12, 3, height - h - 2);
        int y = Math.max(2, targetY - Math.round(4f * (1f - appear) * motion));
        g.nextStratum();
        UiKit.framed(g, x, y, x + w, y + h, 6, UiKit.alpha(UiKit.mix(UiKit.OUTLINE, accent(), .50f), appear),
                UiKit.alpha(UiKit.PANEL_LIGHT, appear), UiKit.alpha(UiKit.PANEL_SHADE, appear));
        g.enableScissor(x + 5, y + 3, x + w - 5, y + h - 2);
        for (int i = 0; i < count; i++) {
            g.text(font, tooltipLines.get(i), x + 8, y + 5 + i * 11, UiKit.alpha(UiKit.TEXT_DARK, appear), false);
        }
        g.disableScissor();
    }

    void layout(int maxWidth, int panelHeight) {
        revealCount = 0;
        if (!laidOut) {
            closingAt = 0;
            pageTurnAt = 0;
            edgeAt = 0;
            long now = System.nanoTime();
            chained = now - lastPanelFrame < 200_000_000L;
            interruptedArrival = chained ? lastMovingPanel : null;
            backdropFrom = chained ? lastBackdropTint : UiKit.ACCENT;
            if (!chained) {
                parallaxX = 0f;
                parallaxY = 0f;
                parallaxFrame = now;
            }
            direction = nextDirection;
            nextDirection = 1;
            openedAt = now;
            renderFrameAt = now;
            anchorX = chained && direction > 0 && now - launchAnchorAt < 190_000_000L ? launchAnchorX : Float.NaN;
            anchorY = launchAnchorY;
            launchAnchorAt = 0L;
            laidOut = true;
            if (chained) {
                UiSound.swoosh(direction > 0);
                tabSwap = lastPanelTitle != null && lastPanelTitle.equalsIgnoreCase(title.getString());
            } else {
                tabSwap = false;
                UI_FX.clear();
                UiSound.open();
            }
        }
        railWidth = navigation() && width >= 540 && height >= 205 ? (width >= 610 ? 124 : 108) : 0;
        int contentLeft = railWidth > 0 ? railWidth + 8 : 6;
        int available = Math.max(1, width - contentLeft - 6);
        this.panelWidth = Math.min(maxWidth, available);
        this.panelHeight = panelHeight;
        left = contentLeft + (available - panelWidth) / 2;
        top = Math.floorDiv(height - panelHeight, 2);
        updateMotion();
    }

    private int railWidth;
    private float railSlide;
    private int railRow = 24;
    private int railHovered = -1;

    private static final int RAIL_TOP = 60;
    /** Posición animada del indicador del acceso activo; se conserva entre pantallas para que se deslice. */
    private static float railIndicatorY = -1f;
    private static float railIndicatorTarget = -1f;
    private static float railIndicatorStart;
    private static long railIndicatorChangedAt;

    private final float[] railHover = new float[NavItem.ALL.length];
    private final long[] railEnteredAt = new long[NavItem.ALL.length];
    private float identityFocus;
    private long railFrame;

    private enum NavItem {
        HOME("Inicio", Items.COMPASS, null), PLAY("Jugar", Items.DIAMOND_SWORD, "play"),
        PARTY("Party", Items.BANNER.white(), "party"), RANKING("Competitivo", Items.NETHER_STAR, "podium"),
        KIT("Editor de kits", Items.BOOK, null);

        static final NavItem[] ALL = values();
        static final NavItem[] PRACTICE = {HOME, PLAY, PARTY, KIT};
        final String label;
        final Item icon;
        final String artwork;

        NavItem(String label, Item icon, String artwork) {
            this.label = label;
            this.icon = icon;
            this.artwork = artwork;
        }
    }

    /** Pantallas de menú que muestran la barra lateral. */
    private boolean navigation() {
        return this instanceof LobbyScreen || this instanceof QueueScreen || this instanceof ModesScreen
                || this instanceof PracticePanel
                || this instanceof ProfileScreen || this instanceof PartyScreen || this instanceof StandingsScreen
                || this instanceof FeatureModes || this instanceof KitScreen || this instanceof RanksScreen
                || this instanceof ChallengeScreen || this instanceof ObserveScreen || this instanceof EloScreen;
    }

    private boolean current(NavItem item) {
        return switch (item) {
            case HOME -> this instanceof LobbyScreen;
            case PLAY -> this instanceof QueueScreen || this instanceof ModesScreen modes && !modes.profileView || this instanceof ChallengeScreen
                    || this instanceof ObserveScreen;
            case PARTY -> this instanceof PartyScreen;
            case RANKING -> this instanceof StandingsScreen
                    || this instanceof FeatureModes modes && modes.feature == FeatureModes.Feature.LEADERBOARD
                    || this instanceof PracticePanel panel && panel.isCompetitiveCatalog();
            case KIT -> this instanceof KitScreen || this instanceof FeatureModes modes && modes.feature == FeatureModes.Feature.EDIT_KIT;
        };
    }

    private void openNav(NavItem item) {
        if (TryPvPBridge.canOpenHome(minecraft)) {
            switch (item) {
                case HOME -> minecraft.gui.setScreen(new LobbyScreen());
                case PLAY -> minecraft.gui.setScreen(new QueueScreen(new LobbyScreen()));
                case RANKING -> TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.COMPETITIVE);
                case PARTY -> minecraft.gui.setScreen(new PartyScreen(new LobbyScreen()));
                case KIT -> TryPvPBridge.openKitDistribution(minecraft);
            }
            return;
        }
        Screen home = new LobbyScreen();
        minecraft.gui.setScreen(switch (item) {
            case HOME -> home;
            case PLAY -> new QueueScreen(home);
            case PARTY -> new PartyScreen(home);
            case RANKING -> new FeatureModes(FeatureModes.Feature.LEADERBOARD, home);
            case KIT -> new FeatureModes(FeatureModes.Feature.EDIT_KIT, home);
        });
    }

    /** Barra lateral fija: cabecera con la cara (marco del color del mejor rango), nombre y rango, y los accesos. */
    private void renderRail(GuiGraphicsExtractor g, int mouseX, int mouseY, float entrance) {
        if (railWidth <= 0) return;
        int w = railWidth;
        float motion = UiKit.motion(minecraft);
        float navigationMotion = UiKit.menuMotion(minecraft) * Math.min(1f, ClientSettings.transition().horizontal);
        railSlide = (chained ? 0f : (1f - UiKit.ease(seconds() / .32f)) * w * .7f * navigationMotion)
                + closing() * closing() * w * navigationMotion;
        g.pose().pushMatrix();
        g.pose().translate(-railSlide, 0);
        g.fillGradient(0, 0, w, height, UiKit.alpha(0xF8111318, entrance), UiKit.alpha(0xFC08090C, entrance));
        float time = seconds();
        long now = System.nanoTime();
        float dt = railFrame == 0 ? 0f : Math.min(.1f, (now - railFrame) / 1_000_000_000f);
        railFrame = now;
        UiKit.glow(g, w * .5f, height * (.42f + .12f * (float) Math.sin(time * .35f)), w * 1.1f,
                UiKit.alpha(UiKit.ACCENT, .06f * entrance * (motion > 0f ? 1f : .6f)));
        g.fillGradient(w - 1, 0, w, height, UiKit.alpha(UiKit.ACCENT, .12f * entrance), UiKit.alpha(UiKit.ACCENT, .4f * entrance));
        if (motion > 0f) {
            float runner = (time * 70f) % (height + 80f) - 40f;
            g.fillGradient(w - 1, Math.round(runner) - 34, w, Math.round(runner), 0, UiKit.alpha(UiKit.ACCENT_LIGHT, .6f * entrance));
            g.fillGradient(w - 1, Math.round(runner), w, Math.round(runner) + 34, UiKit.alpha(UiKit.ACCENT_LIGHT, .6f * entrance), 0);
            UiKit.glowEllipse(g, w - .5f, runner, 5f, 26f, UiKit.alpha(UiKit.ACCENT_LIGHT, .18f * entrance));
        }
        boolean tryPvP = TryPvPBridge.connected(minecraft);
        var serverTier = tryPvP ? PracticeTiers.latest() : null;
        int tier = tryPvP ? serverTier == null ? -1 : serverTier.badge() : QueueScreen.bestTier();
        int frame = serverTier != null ? serverTier.color() :
                tier >= 0 ? 0xFF000000 | (RankLadder.RANKS.get(tier).color() & 0xFFFFFF) : UiKit.ACCENT;
        int face = 23;
        int fx = 13;
        int fy = 15;
        boolean identityHover = railIdentityContains(mouseX, mouseY);
        identityFocus += ((identityHover ? 1f : 0f) - identityFocus) * (1f - (float) Math.exp(-dt * 17f));
        UiKit.framed(g, 7, 9, w - 7, 45, 7, UiKit.mix(UiKit.OUTLINE, frame, identityHover ? .82f : .42f),
                UiKit.mix(0xFF191B22, frame, identityHover ? .16f : .06f), 0xFF0F1015);
        g.pose().pushMatrix();
        UiKit.scaleAround(g, fx + face * .5f, fy + face * .5f, 1f + .12f * identityFocus * motion);
        UiKit.round(g, fx - 2, fy - 2, fx + face + 2, fy + face + 2, 4, UiKit.mix(UiKit.OUTLINE, frame, .66f));
        if (minecraft.player != null) PlayerFaceExtractor.extractRenderState(g, minecraft.player.getSkin(), fx, fy, face);
        g.pose().popMatrix();
        int textX = fx + face + 8;
        if (minecraft.player != null) {
            UiKit.fittedText(g, font, minecraft.player.getGameProfile().name(), textX, fy + 1,
                    w - textX - 15, UiKit.TEXT_DARK, false);
        }
        if (tier >= 0) RankBadge.draw(g, tier, textX - 1, fy + 12, 10, time * motion, 0, false);
        String rank = serverTier != null ? serverTier.tier() :
                tryPvP ? "Tier por modo" : tier >= 0 ? RankLadder.RANKS.get(tier).name() : "Sin rango";
        int rankX = textX + (tier >= 0 ? 11 : 0);
        UiKit.fittedText(g, font, rank, rankX, fy + 13, w - rankX - 13, UiKit.mix(UiKit.TEXT_MUTED, frame, .55f), false);
        if (identityHover) UiKit.fittedText(g, font, "›", w - 15, fy + 7, 7, frame, true);
        UiKit.beamH(g, 10, w - 10, RAIL_TOP - 9, UiKit.alpha(UiKit.WELL_EDGE, entrance));
        float sweep = motion > 0f ? (time * .25f) % 1f : -1f;
        if (sweep >= 0f) {
            int sx = 10 + Math.round(sweep * (w - 50));
            UiKit.fadeLine(g, sx, sx + 30, RAIL_TOP - 9, UiKit.alpha(frame, .6f * entrance), .5f, .5f);
        }
        NavItem[] items = railItems();
        railRow = Math.clamp((height - RAIL_TOP - 22) / items.length, 16, 28);
        int hovered = -1;
        int activeIndex = -1;
        for (int i = 0; i < items.length; i++) {
            if (current(items[i])) {
                activeIndex = i;
                break;
            }
        }
        float railBeat = 0f;
        if (activeIndex >= 0) {
            float target = RAIL_TOP + activeIndex * railRow;
            if (railIndicatorY < 0f || motion <= 0f) {
                railIndicatorY = target;
                railIndicatorStart = target;
                railIndicatorTarget = target;
                railIndicatorChangedAt = now - 400_000_000L;
            } else if (target != railIndicatorTarget) {
                railIndicatorStart = railIndicatorY;
                railIndicatorTarget = target;
                railIndicatorChangedAt = now;
            }
            float railPhase = (now - railIndicatorChangedAt) / 320_000_000f;
            railBeat = UiKit.lightPulse(railPhase, motion);
            if (motion > 0f) {
                float lift = UiKit.arrivalOffset(railPhase, .26f * motion);
                railIndicatorY = Math.clamp(target + (railIndicatorStart - target) * lift,
                        RAIL_TOP, RAIL_TOP + (items.length - 1) * railRow);
            }
            int iy = Math.round(railIndicatorY);
            int ib = iy + railRow - 2;
            float lag = (target - railIndicatorY) * motion;
            if (Math.abs(lag) > 1f) {
                int before = Math.round(iy - Math.clamp(lag * .55f, -18f, 18f));
                UiKit.roundGradient(g, 7, Math.min(iy, before), w - 7,
                        Math.max(ib, before + railRow - 2), 4,
                        UiKit.alpha(accent(), .15f), UiKit.alpha(accent(), .035f));
            }
            UiKit.framed(g, 7, iy, w - 7, ib, 6, UiKit.mix(UiKit.OUTLINE, UiKit.ACCENT, .51f),
                    UiKit.mix(0xFF202027, UiKit.ACCENT, .19f), 0xFF181617);
            if (railBeat > .01f) {
                float shine = UiKit.settle(railPhase);
                UiKit.clippedGlow(g, 6, iy, w - 6, ib, 6 + shine * (w - 12),
                        iy + (railRow - 2) / 2f, 24f, 18f, UiKit.alpha(0xFFFFFFFF, .25f * railBeat));
            }
            float pulse = motion > 0f ? .7f + .3f * (float) Math.sin(time * 3f) : 1f;
            g.fill(6, iy + 3, 8, ib - 3, UiKit.alpha(UiKit.ACCENT, pulse));
            UiKit.glow(g, 7f, iy + (railRow - 2) / 2f, 10f, UiKit.alpha(UiKit.ACCENT, .35f * pulse));
        }
        boolean invited = TryPvPBridge.partyInviter() != null || Session.partyView != null && Session.partyView.hasInvitation();
        for (int i = 0; i < items.length; i++) {
            NavItem item = items[i];
            int y = RAIL_TOP + i * railRow;
            boolean over = railContains(mouseX) && mouseY >= y && mouseY < y + railRow - 2;
            if (over) hovered = i;
            boolean active = i == activeIndex;
            float h = railHover[item.ordinal()];
            h = motion <= 0f ? (over ? 1f : 0f) : h + ((over ? 1f : 0f) - h) * (1f - (float) Math.exp(-dt * 16f));
            railHover[item.ordinal()] = h;
            if (!active && h > .01f) {
                UiKit.round(g, 6, y, w - 6, y + railRow - 2, 4, UiKit.alpha(0xFFFFFFFF, .08f * h));
                g.fill(6, y + 4, 7, y + railRow - 6, UiKit.alpha(UiKit.ACCENT, .6f * h));
            }
            float appear = chained || motion <= 0f ? 1f : UiKit.ease((seconds() - .06f - i * .04f) / .3f);
            float shift = (1f - appear) * -16f + 3f * h + (active ? 2f : 0f);
            int cy = y + (railRow - 2) / 2;
            boolean icons = railRow >= 20;
            g.pose().pushMatrix();
            g.pose().translate(shift, 0);
            if (icons) {
                if (over && railHovered != i) railEnteredAt[item.ordinal()] = now;
                float bob = active ? -3f * railBeat : 0f;
                float scale = 1f + .12f * h * motion + (active ? .06f + .12f * railBeat : 0f);
                if (active || h > .05f) UiKit.glow(g, 21f, cy, 14f, UiKit.alpha(active ? UiKit.ACCENT : 0xFFFFFFFF, active ? .25f : .1f * h));
                g.pose().pushMatrix();
                g.pose().translate(0f, bob);
                Hover.animateIcon(g, 21f, cy, (now - railEnteredAt[item.ordinal()]) / 520_000_000f, h * motion * .67f, 1f);
                UiKit.scaleAround(g, 21f, cy, scale);
                if (item.artwork != null) {
                    UiIcon.draw(g, item.artwork, 13f, cy - 8, 16f);
                } else {
                    g.item(new ItemStack(item.icon), 13, cy - 8);
                }
                g.pose().popMatrix();
                if (item == NavItem.PARTY && invited) {
                    float blink = motion > 0f ? .6f + .4f * (float) Math.sin(time * 6f) : 1f;
                    UiKit.glow(g, 28f, cy - 6f, 7f, UiKit.alpha(0xFFFF5A5A, .5f * blink));
                    UiKit.round(g, 26, cy - 8, 30, cy - 4, 2, UiKit.alpha(0xFFFF5A5A, blink));
                }
            }
            int textColor = active ? UiKit.ACCENT_LIGHT : UiKit.mix(UiKit.TEXT_MUTED, UiKit.TEXT_DARK, h);
            UiKit.fittedText(g, font, item.label, icons ? 36 : 12, cy - 4, w - (icons ? 44 : 18),
                    UiKit.alpha(textColor, .25f + .75f * appear), false);
            g.pose().popMatrix();
        }
        if (hovered != railHovered && hovered >= 0) UiSound.hover();
        railHovered = hovered;
        String key = Session.menuKey == null || Session.menuKey.isUnbound() ? "Esc" : Session.menuKey.getTranslatedKeyMessage().getString();
        int keyWidth = Math.clamp(UiKit.width(font, key) + 10, 19, 42);
        UiKit.round(g, 9, height - 19, 9 + keyWidth, height - 6, 4, UiKit.WELL_EDGE);
        UiKit.fittedText(g, font, key, 9 + keyWidth / 2, height - 17, keyWidth - 4, UiKit.TEXT_DARK, true);
        UiKit.fittedText(g, font, "Cerrar", 15 + keyWidth, height - 17, w - keyWidth - 22, UiKit.TEXT_MUTED, false);
        g.pose().popMatrix();
    }

    private boolean railContains(double x) {
        return railWidth > 0 && x >= 0 && x < railWidth - railSlide;
    }

    private boolean railIdentityContains(double x, double y) {
        double localX = x + railSlide;
        return railContains(x) && localX >= 7 && localX < railWidth - 7 && y >= 9 && y < 45
                && TryPvPBridge.canOpenHome(minecraft);
    }

    private NavItem[] railItems() {
        return TryPvPBridge.connected(minecraft) ? NavItem.PRACTICE : NavItem.ALL;
    }

    private boolean clickRail(double x, double y) {
        if (!railContains(x)) return false;
        if (railIdentityContains(x, y)) {
            TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.PROFILE);
            return true;
        }
        double rowY = y - RAIL_TOP;
        if (rowY < 0 || railRow <= 0) return true;
        int index = (int) (rowY / railRow);
        NavItem[] items = railItems();
        if (index < items.length && rowY - index * railRow < railRow - 2) {
            NavItem item = items[index];
            if (!current(item)) {
                UiSound.click();
                openNav(item);
            }
        }
        return true;
    }

    @Override
    public void removed() {
        clearStageCapture();
        laidOut = false;
        super.removed();
    }

    int nextReveal() {
        return revealCount++;
    }

    /** Línea de estado centrada; si {@code loading}, lleva delante un arco que gira. */
    void statusLine(GuiGraphicsExtractor g, int cx, int y, int width, String text, boolean loading) {
        if (!loading) {
            UiKit.fittedText(g, font, text, cx, y, width, UiKit.TEXT_MUTED, true);
            return;
        }
        int textWidth = Math.min(width - 18, UiKit.width(font, text));
        int startX = cx - (textWidth + 16) / 2;
        float sx = startX + 6;
        float sy = y + 4;
        float a = UiKit.motion(minecraft) > 0f ? (seconds() * 1.3f) % 1f : 0f;
        float b = a + .3f;
        int track = UiKit.alpha(UiKit.WELL_EDGE, .9f);
        if (b <= 1f) {
            UiKit.arcs(g, sx, sy, 6f, 2f, new float[] {0f, a, b, 1.0001f}, new int[] {0, track, UiKit.ACCENT_LIGHT, track});
        } else {
            UiKit.arcs(g, sx, sy, 6f, 2f, new float[] {0f, b - 1f, a, 1.0001f}, new int[] {0, UiKit.ACCENT_LIGHT, track, UiKit.ACCENT_LIGHT});
        }
        UiKit.fittedText(g, font, text, startX + 16, y, textWidth, UiKit.TEXT_MUTED, false);
    }

    /**
     * Esqueleto de carga: filas con huecos donde irá el contenido y un brillo que las recorre, en lugar de un texto
     * suelto mientras llega la respuesta del servidor.
     */
    void skeleton(GuiGraphicsExtractor g, int x1, int y, int x2, int rowHeight, int gap, int rows) {
        if (rows <= 0 || x2 - x1 < 40) return;
        float motion = UiKit.motion(minecraft);
        int total = rows * (rowHeight + gap) - gap;
        for (int i = 0; i < rows; i++) {
            int ry = y + i * (rowHeight + gap);
            float fade = (1f - i / (float) (rows + 1) * .65f) * (motion > 0f ? UiKit.ease((seconds() - i * .05f) / .3f) : 1f);
            if (fade <= .01f) continue;
            UiKit.round(g, x1, ry, x2, ry + rowHeight, 4, UiKit.alpha(UiKit.BUTTON_LIGHT, .9f * fade));
            int mid = ry + rowHeight / 2;
            int square = Math.max(6, rowHeight - 6);
            UiKit.round(g, x1 + 4, ry + 3, x1 + 4 + square, ry + 3 + square, 2, UiKit.alpha(UiKit.WELL_EDGE, .8f * fade));
            int barEnd = x1 + Math.round((x2 - x1) * (.38f + .22f * ((i * 37) % 10) / 10f));
            UiKit.round(g, x1 + square + 10, mid - 3, barEnd, mid + 2, 2, UiKit.alpha(UiKit.WELL_EDGE, .8f * fade));
            UiKit.round(g, x2 - 40, mid - 3, x2 - 6, mid + 2, 2, UiKit.alpha(UiKit.WELL_EDGE, .6f * fade));
        }
        if (motion > 0f) {
            float sweep = (seconds() * .7f) % 1.5f - .25f;
            UiKit.clippedGlow(g, x1, y, x2, y + total, x1 + sweep * (x2 - x1),
                    y + total / 2f, 46f, total, UiKit.alpha(0xFFFFFFFF, .07f * motion));
        }
    }

    /** Estado vacío ilustrado: icono HD flotando sobre un halo, título y pista. Ocupa unos 64 px de alto. */
    void emptyState(GuiGraphicsExtractor g, int cx, int y, String icon, String title, String hint, int accent) {
        float motion = UiKit.motion(minecraft);
        float t = seconds();
        float appear = motion > 0f ? UiKit.ease((t - .1f) / .45f) : 1f;
        float bob = (float) Math.sin(t * 1.8f) * 2f * motion;
        int iconSize = 34;
        int iconY = y + 2;
        UiKit.glow(g, cx, iconY + iconSize / 2f, 38f, UiKit.alpha(accent, .22f * appear));
        float drop = motion > 0f ? 1f - UiKit.spring(Math.max(0f, t - .08f) * 1.1f) : 0f;
        UiIcon.draw(g, icon, cx - iconSize / 2f, iconY + bob - drop * 14f * motion, iconSize, appear);
        UiKit.fittedText(g, font, title, cx, iconY + iconSize + 6, panelWidth - 40,
                UiKit.alpha(UiKit.TEXT_DARK, appear), true);
        if (hint != null && !hint.isEmpty()) {
            UiKit.fittedText(g, font, hint, cx, iconY + iconSize + 18, panelWidth - 40,
                    UiKit.alpha(UiKit.TEXT_MUTED, appear), true);
        }
    }

    /** Entrada escalonada del control número {@code order}: 0 → 1 sin sobrepasar su destino. */
    float reveal(int order) {
        if (UiKit.menuMotion(minecraft) <= 0f) return 1f;
        if (pageTurnAt != 0) return rowEnter(order);
        if (chained) {
            return UiKit.settle((seconds() - Math.min(order, 5) * .009f) / .20f);
        }
        float t = (seconds() - Math.min(order, 6) * .016f) / .26f;
        return UiKit.settle(t);
    }

    /**
     * Desplaza el control durante la entrada y devuelve el offset para ajustar su interacción.
     */
    private float enter(GuiGraphicsExtractor g, float travel, int x1, int x2, boolean rebound) {
        int side = pageTurnAt != 0 ? pageDirection : direction;
        float room = Math.max(0f, side > 0 ? left + panelWidth - x2 - 4f : x1 - left - 4f);
        float limit = x2 - x1 < panelWidth * .55f ? 6f : chained || pageTurnAt != 0 ? 16f : 24f;
        float dx = Math.clamp(travel * limit, -3f, room) * side;
        if (rebound && edgeAt != 0) {
            float before = Math.max(0f, x1 - left - 4f);
            float after = Math.max(0f, left + panelWidth - x2 - 4f);
            dx = Math.clamp(dx + edgeNudge(), -before, after);
        }
        g.pose().translate(dx, 0);
        return dx;
    }

    /**
     * Respuesta táctil de un control: una luz suave que sigue al ratón por dentro y, al pulsar, una onda de luz que
     * se abre desde el punto pulsado. Todo recortado al control.
     */
    final class Touch {
        private long rippleAt;
        private float rippleX;
        private float rippleY;
        private float lastX;
        private float lastY;

        void track(float mouseX, float mouseY) {
            lastX = mouseX;
            lastY = mouseY;
        }

        void press() {
            rippleAt = System.nanoTime();
            rippleX = lastX;
            rippleY = lastY;
        }

        void render(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float hover, int tint) {
            float motion = UiKit.motion(minecraft);
            if (motion <= 0f) return;
            float since = (System.nanoTime() - rippleAt) / 1_000_000_000f;
            boolean wave = rippleAt != 0 && since < .55f;
            if (hover <= .02f && !wave) return;
            g.enableScissor(x1 + 1, y1 + 1, x2 - 1, y2 - 1);
            if (hover > .02f) {
                UiKit.glow(g, lastX, lastY, Math.max(24f, (y2 - y1) * 1.4f),
                        UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .55f), .13f * hover * motion));
            }
            if (wave) {
                float t = since / .55f;
                float radius = Math.max(3f, (float) Math.hypot(x2 - x1, y2 - y1) * UiKit.ease(t));
                UiKit.glow(g, rippleX, rippleY, radius, UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .4f), .22f * (1f - t) * motion));
                UiKit.ring(g, rippleX, rippleY, Math.max(2f, radius * .8f), 1.5f,
                        UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .6f), .35f * (1f - t) * (1f - t) * motion));
            }
            g.disableScissor();
        }
    }

    /** Sonido y chispas al pulsar un control. */
    void pressed(float x, float y, int tint, boolean confirm) {
        launchAnchorX = screenX(Math.round(x));
        launchAnchorY = screenY(Math.round(y));
        launchAnchorAt = System.nanoTime();
        if (confirm) UiSound.confirm();
        else UiSound.click();
        UI_FX.burst(x, y, tint, confirm ? 26 : 14, UiKit.motion(minecraft));
        UI_FX.shock(x, y);
    }

    Button action(String label, Runnable action, int x, int y, int buttonWidth) {
        Button control = addRenderableWidget(new SlidingButton(label, action, x, y, buttonWidth, 18) {
            private final Hover hover = new Hover();
            private final int order = nextReveal();
            private final Touch touch = new Touch();

            @Override
            public void playDownSound(SoundManager sounds) {
                touch.press();
                pressed(x + buttonWidth / 2f, y + 9f, UiKit.ACCENT, false);
            }

            @Override
            protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                graphics.pose().pushMatrix();
                enterAt(graphics, order);
                boolean over = coversPointer(mouseX, mouseY);
                float h = hover.update(active && (over || focusedFromKeyboard()));
                float motion = UiKit.motion(minecraft);
                float enabledBlend = hover.availability(active, motion);
                if (hover.entered(active && (over || focusedFromKeyboard())) && over) UiSound.hover();
                transformFace(graphics, 0f, hover.press(active && over, motion));
                UiKit.button(graphics, x, y, x + buttonWidth, y + 18, 3, h);
                trackPointer(touch, mouseX, mouseY);
                touch.render(graphics, x, y, x + buttonWidth, y + 18, h, UiKit.ACCENT);
                if (h > .01f) {
                    UiKit.sheen(graphics, x + 1, y + 1, x + buttonWidth - 1, y + 10, 2, UiKit.ACCENT, .14f * h);
                    int half = Math.round((buttonWidth / 2f - 4) * UiKit.ease(h));
                    UiKit.fadeLine(graphics, x + buttonWidth / 2 - half, x + buttonWidth / 2 + half, y + 16,
                            UiKit.alpha(UiKit.ACCENT_LIGHT, .9f * h), .3f, .3f);
                    if (motion > 0f && active) {
                        float sweep = ((System.nanoTime() - hover.since()) / 1_000_000_000f * .9f) % 1.6f - .3f;
                        UiKit.clippedGlow(graphics, x + 1, y + 1, x + buttonWidth - 1, y + 17,
                                x + sweep * buttonWidth, y + 9f, 14f, 12f, UiKit.alpha(0xFFFFFFFF, .10f * h));
                    }
                }
                float textLift = -h * motion;
                graphics.pose().translate(0, textLift);
                UiKit.fittedText(graphics, font, getMessage().getString(), x + buttonWidth / 2,
                        y + 4, buttonWidth - 8, UiKit.mix(0xFF898387,
                                UiKit.mix(UiKit.TEXT_DARK, UiKit.ACCENT_LIGHT, .45f * h), enabledBlend), true);
                graphics.pose().popMatrix();
            }
        });
        return control;
    }

    void send(String action) {
        sendCommand("pvpduelos " + action);
    }

    void sendCommand(String command) {
        lastPanelFrame = 0;
        minecraft.gui.setScreen(null);
        request(command);
    }

    void request(String command) {
        if (minecraft.getConnection() != null) {
            minecraft.getConnection().sendCommand(command);
        }
    }

    void visualAction(String label, Item icon, Runnable action, int x, int y, int w, int h) {
        visualAction(label, null, icon, UiKit.ACCENT, action, x, y, w, h);
    }

    /** Tarjeta grande con icono central, teñida con {@code tint} y una línea explicativa opcional. */
    void visualAction(String label, String caption, Item icon, int tint, Runnable action, int x, int y, int w, int h) {
        bigTile(label, caption, null, icon, null, null, tint, action, x, y, w, h);
    }

    /**
     * Tarjeta grande: icono HD (o ítem) con halo, título, explicación y un dato en directo ({@code stat}),
     * insignia de rango opcional en la esquina y un destello que la recorre cada pocos segundos.
     */
    void bigTile(String label, String caption, String hdIcon, Item icon, Supplier<String> stat,
            Supplier<Integer> badgeTier, int tint, Runnable action, int x, int y, int w, int h) {
        addRenderableWidget(new SlidingButton(label, action, x, y, w, h) {
            private final ItemStack emblem = icon == null ? ItemStack.EMPTY : new ItemStack(icon);
            private final Hover hover = new Hover();
            private final int order = nextReveal();
            private final Touch touch = new Touch();

            @Override
            public void playDownSound(SoundManager sounds) {
                touch.press();
                pressed(x + w / 2f, y + h / 2f - 8f, tint, true);
            }

            @Override
            protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
                g.pose().pushMatrix();
                enterAt(g, order);
                boolean over = coversPointer(mouseX, mouseY);
                boolean pointed = over || focusedFromKeyboard();
                float focus = hover.update(pointed);
                float motion = UiKit.motion(minecraft);
                int center = x + w / 2;
                String statText = stat == null ? null : stat.get();
                boolean showCaption = caption != null && h >= 72;
                boolean showStat = statText != null && !statText.isEmpty() && h >= (showCaption ? 98 : 72);
                int lines = 1 + (showCaption ? 1 : 0) + (showStat ? 1 : 0);
                int textTop = y + h - 7 - lines * 12;
                int iconCenter = y + 6 + (textTop - y - 6) / 2;
                if (hover.entered(pointed)) {
                    if (over) UiSound.hover();
                    UI_FX.glint(center, iconCenter, tint, motion);
                }
                transformFace(g, 0f, hover.press(over, motion));
                if (focus > .02f) {
                    UiKit.glowEllipse(g, center, y + h + 3, w * .55f, 9f, UiKit.alpha(0xFF000000, .5f * focus * motion));
                }
                UiKit.framed(g, x, y, x + w, y + h, 8,
                        UiKit.mix(UiKit.mix(UiKit.OUTLINE, tint, .30f), tint, focus * .8f),
                        UiKit.mix(UiKit.BUTTON_LIGHT, tint, .10f + .10f * focus),
                        UiKit.mix(UiKit.BUTTON, tint, .02f + .04f * focus));
                UiKit.sheen(g, x + 1, y + 1, x + w - 1, y + h / 2, 7, tint, .10f + .10f * focus);
                trackPointer(touch, mouseX, mouseY);
                touch.render(g, x, y, x + w, y + h, focus, tint);
                if (motion > 0f) {
                    UiKit.borderRunner(g, x, y, x + w, y + h, seconds() * .22f + order * .5f,
                            UiKit.mix(tint, 0xFFFFFFFF, .4f), .35f + .6f * focus, 46);
                }
                long focusAt = hover.since();
                if (focusAt != 0 && motion > 0f && focus > .01f && w >= 30) {
                    float phase = (System.nanoTime() - focusAt) / 510_000_000f;
                    UiKit.cinematicSweep(g, x + 4, y + 4, x + w - 4, y + h - 4, tint,
                            order % 2 == 0 ? 1 : -1, phase, focus * motion * .7f);
                }
                int side = Math.min(26, Math.min(w / 4, (textTop - y - 8) / 2));
                float bob = (float) Math.sin(seconds() * 2.2f + order * 1.4f) * 1.5f * (.35f + focus) * motion;
                UiKit.glow(g, center, iconCenter, side * 2.4f, UiKit.alpha(tint, .22f + .2f * focus));
                if (hdIcon != null && side >= 8) {
                    g.pose().pushMatrix();
                    g.pose().translate(0f, bob);
                    Hover.animateIcon(g, center, iconCenter, hover.phase(), focus * motion, order % 2 == 0 ? 1f : -1f);
                    UiKit.scaleAround(g, center, iconCenter, 1f + .12f * focus * motion);
                    UiIcon.draw(g, hdIcon, center - side, iconCenter - side, side * 2f);
                    g.pose().popMatrix();
                } else if (!emblem.isEmpty()) {
                    UiKit.framed(g, center - side, iconCenter - side, center + side, iconCenter + side, 9,
                            UiKit.mix(UiKit.WELL_EDGE, tint, .45f + .4f * focus),
                            UiKit.mix(UiKit.WELL, tint, .16f + .10f * focus), UiKit.mix(UiKit.PANEL_SHADE, tint, .05f));
                    g.pose().pushMatrix();
                    g.pose().translate(0, bob);
                    UiKit.scaleAround(g, center, iconCenter, 1.35f + .25f * focus * motion);
                    g.item(emblem, center - 8, iconCenter - 8);
                    g.pose().popMatrix();
                }
                int tier = badgeTier == null ? -1 : badgeTier.get();
                if (tier >= 0 && w >= 120 && h >= 60) {
                    RankBadge.draw(g, tier, x + 8, y + 7, 22, seconds(), order, true);
                }
                int lineY = textTop;
                UiKit.fittedText(g, font, label, center, lineY, w - 12,
                        UiKit.mix(UiKit.TEXT_DARK, UiKit.mix(UiKit.TEXT_DARK, tint, .55f), .35f + .65f * focus), true);
                lineY += 12;
                if (showCaption) {
                    UiKit.fittedText(g, font, caption, center, lineY, w - 16,
                            UiKit.mix(UiKit.TEXT_MUTED, UiKit.TEXT_DARK, focus), true);
                    lineY += 12;
                }
                if (showStat) {
                    UiKit.fittedText(g, font, statText, center, lineY, w - 16, UiKit.mix(tint, 0xFFFFFFFF, .3f), true);
                }
                g.pose().popMatrix();
            }
        });
    }

    float seconds() {
        return (renderFrameAt - openedAt) / 1_000_000_000f;
    }

    private long auraAt;

    /** Partículas del modo alrededor de la skin en reposo: viento, chispas, astillas, gotas o motas del End. */
    void modeAura(SkinStage.Stance stance, float cx, float feet, float size, int accent, float motion) {
        if (motion <= 0f || !ClientSettings.particles() || stance == null || stance == SkinStage.Stance.IDLE) return;
        long now = System.nanoTime();
        if (now - auraAt < 340_000_000L) return;
        auraAt = now;
        var random = ThreadLocalRandom.current();
        float x = cx + (random.nextFloat() - .5f) * size * 1.1f;
        float y = feet - random.nextFloat() * size * 1.8f;
        switch (stance) {
            case MACE -> UI_FX.emit(UiParticles.Kind.SMOKE, x, feet - 2f, UiKit.mix(accent, 0xFFFFFFFF, .5f), 1, 5f, motion);
            case SPEAR -> UI_FX.emit(UiParticles.Kind.SMOKE, x, y, UiKit.mix(accent, 0xFFFFFFFF, .3f), 1, 4f, motion);
            case AXE -> UI_FX.emit(UiParticles.Kind.DUST, x, feet - 1f, 0xFFB0804F, 1, 5f, motion);
            case SWORD -> UI_FX.emit(UiParticles.Kind.SHARD, x, y, UiKit.mix(accent, 0xFFFFFFFF, .4f), 1, 5f, motion);
            case UHC -> UI_FX.emit(UiParticles.Kind.DROP, x, y, 0xFFFFD86A, 1, 3f, motion);
            case CRYSTAL -> UI_FX.emit(UiParticles.Kind.PORTAL, cx, feet - size, 0xFFC27BFF, 1, size * .66f, motion);
            default -> {}
        }
    }

    /** Fundido del fondo: solo al abrir el menú desde el juego, no al cambiar de panel. */
    float entrance() {
        if (UiKit.menuMotion(minecraft) <= 0f) return 1f;
        float in = chained ? 1f : UiKit.settle(seconds() / .26f);
        return in * (1f - UiKit.settle(closing()));
    }

    @Override
    public float blurFactor() {
        if (!ClientSettings.extraEffects()) return 0f;
        float radiusBudget = .48f + .52f * effectsIntensity;
        float motion = UiKit.menuMotion(minecraft);
        if (motion <= 0f) return radiusBudget;
        float age = (System.nanoTime() - openedAt) / 1_000_000_000f;
        float amount = (chained ? 1f : UiKit.ease(age / .26f)) * (1f - UiKit.ease(closing()));
        return radiusBudget * (1f - motion * (1f - amount));
    }

    private void updateMotion() {
        float motion = UiKit.menuMotion(minecraft);
        var style = ClientSettings.transition();
        float age = seconds();
        float horizontal = (chained || style == ClientSettings.MenuTransition.SLIDE)
                ? direction * Math.min(panelWidth * .13f, tabSwap ? 19f : 38f) : 0f;
        float vertical = chained ? tabSwap ? 0f : 9f : Math.min(height * .16f, 36f);
        if (style == ClientSettings.MenuTransition.RISE) vertical = Math.min(height * .19f, 48f);
        float initialScale = (chained && style != ClientSettings.MenuTransition.ZOOM
                ? tabSwap ? -.025f : -.055f : -.13f) * style.zoom;
        float duration = transitionDuration();
        float travel = UiKit.menuOffset(age / duration, motion);
        if (!Float.isNaN(anchorX)) {
            horizontal += Math.clamp((anchorX - (left + panelWidth / 2f)) * .08f, -8f, 8f);
            vertical += Math.clamp((anchorY - (top + 20f)) * .06f, -5f, 8f);
        }
        horizontal *= style.horizontal;
        vertical *= style.vertical;
        float fit = panelHeight > 0 ? Math.min(1f, Math.max(1, height - 12) / (float) panelHeight) : 1f;
        if (fit < 1f) vertical *= .20f;
        // Una navegación interrumpida hereda el desplazamiento que el usuario vio en el último fotograma.
        float carried = interruptedArrival == null ? 0f : 1f - UiKit.settle(age / .11f);
        float fromX = interruptedArrival == null ? 0f : interruptedArrival.x() * carried;
        float fromY = interruptedArrival == null ? 0f : interruptedArrival.y() * carried;
        float fromScale = interruptedArrival == null ? 0f : (interruptedArrival.scale() - 1f) * carried;
        navigationX = horizontal * travel * (1f - carried) + (motion > 0f ? fromX : 0f);
        navigationY = vertical * travel * (1f - carried) + (motion > 0f ? fromY : 0f);
        navigationScale = 1f + initialScale * travel * (1f - carried) + (motion > 0f ? fromScale : 0f);
        panelScale = fit < 1f ? fit * Math.min(1f, navigationScale) : navigationScale;
        if (motion > 0f) {
            float insetX = panelWidth * (1f - panelScale) * .5f;
            float insetY = panelHeight * (1f - panelScale) * .5f;
            float minX = Math.min(0f, (railWidth > 0 ? railWidth + 4f : 2f) - left - insetX - parallaxX);
            float maxX = Math.max(0f, width - 2f - left - panelWidth + insetX - parallaxX);
            float minY = Math.min(0f, 2f - top - insetY - parallaxY * fit);
            float maxY = Math.max(0f, height - 2f - top - panelHeight + insetY - parallaxY * fit);
            navigationX = Math.clamp(navigationX, minX, maxX);
            navigationY = Math.clamp(navigationY, minY, maxY);
        }
        offsetX = navigationX;
        offsetY = navigationY;
        headerSweep = motion > 0f ? Math.clamp(age / (duration + .14f), 0f, 1f) : 1f;

        // Se mide el tiempo real para que la estela no dependa de los FPS.
        float previousAge = Math.max(0f, age - .018f);
        float previousTravel = UiKit.menuOffset(previousAge / duration, motion);
        float trail = Math.clamp((previousTravel - travel) * 2.15f, -.28f, .28f);
        trailX = horizontal * trail;
        trailY = vertical * trail;
        offsetX += parallaxX;
        offsetY += parallaxY * fit;
        float out = closing();
        if (out > 0f) {
            float eased = out * out;
            offsetY += 22f * eased * fit;
            panelScale *= 1f - .12f * eased;
            float previous = Math.max(0f, out - .08f);
            trailY = -22f * (eased - previous * previous) * 2.2f * fit;
        }
    }

    private float transitionDuration() {
        return ClientSettings.transition().duration * (chained ? 1f : 1.45f);
    }

    private static float parallaxX;
    private static float parallaxY;
    private static long parallaxFrame = System.nanoTime();

    /** Desplazamiento suave del panel (hasta 4 px) siguiendo al ratón; el fondo se mueve al revés. */
    private void updateParallax(int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - parallaxFrame) / 1_000_000_000f);
        parallaxFrame = now;
        float motion = UiKit.motion(minecraft);
        if (motion <= 0f) {
            parallaxX = 0f;
            parallaxY = 0f;
            return;
        }
        float targetX = Math.clamp((mouseX - width / 2f) / Math.max(1f, width / 2f), -1f, 1f) * 4f * motion;
        float targetY = Math.clamp((mouseY - height / 2f) / Math.max(1f, height / 2f), -1f, 1f) * 3f * motion;
        float k = 1f - (float) Math.exp(-6f * dt);
        parallaxX += (targetX - parallaxX) * k;
        parallaxY += (targetY - parallaxY) * k;
    }

    private long pageTurnAt;
    /** Dirección del último cambio de página: +1 entra desde la derecha, −1 desde la izquierda. */
    private int pageDirection = 1;

    /** Las filas vuelven a entrar escalonadas, desde el lado hacia el que se pasó la página. */
    void pageTurned(int direction) {
        pageTurnAt = System.nanoTime();
        edgeAt = 0;
        pageDirection = direction < 0 ? -1 : 1;
        UiSound.swoosh(direction >= 0);
        UI_FX.emit(UiParticles.Kind.DUST, left + panelWidth * (direction >= 0 ? .72f : .28f),
                top + 42f, accent(), 10, 20f, UiKit.motion(minecraft));
    }

    void resetRevealOrder() {
        revealCount = 0;
    }

    /** Entrada de la fila {@code index} de una lista: 0 → 1 escalonado al abrir la pantalla o al pasar de página. */
    float rowEnter(int index) {
        if (UiKit.menuMotion(minecraft) <= 0f) return 1f;
        if (pageTurnAt != 0) {
            float since = (renderFrameAt - pageTurnAt) / 1_000_000_000f;
            return UiKit.settle((since - Math.min(index, 6) * .012f) / .21f);
        }
        return UiKit.settle((seconds() - Math.min(index, 6) * .016f) / .26f);
    }

    private long edgeAt;
    private int edgeDirection;

    /** No hay más páginas en esa dirección: las filas dan un pequeño tirón elástico y vuelven. */
    void pageEdge(int direction) {
        long now = System.nanoTime();
        if (now - edgeAt < 300_000_000L) return;
        edgeAt = now;
        edgeDirection = direction < 0 ? -1 : 1;
        UiSound.hover();
    }

    private float edgeNudge() {
        if (edgeAt == 0 || UiKit.menuMotion(minecraft) <= 0f) return 0f;
        float t = Math.max(0f, (renderFrameAt - edgeAt) / 1_000_000_000f);
        if (t > .55f) return 0f;
        return -edgeDirection * (float) Math.sin(t * 26f) * (float) Math.exp(-t * 8f) * 6f;
    }

    /** Desplazamiento horizontal de la fila mientras entra (con la dirección de la página). */
    float rowSlide(int index) {
        return (1f - rowEnter(index)) * 12f * UiKit.menuMotion(minecraft)
                * ClientSettings.transition().horizontal * pageDirection + edgeNudge();
    }

    private void transformPanel(GuiGraphicsExtractor graphics) {
        graphics.pose().translate(offsetX, offsetY);
        UiKit.scaleAround(graphics, left + panelWidth / 2f, top + panelHeight / 2f, panelScale);
    }

    final double panelX(double screenX) {
        double center = left + panelWidth / 2.0;
        return center + (screenX - offsetX - center) / panelScale;
    }

    final double panelY(double screenY) {
        double center = top + panelHeight / 2.0;
        return center + (screenY - offsetY - center) / panelScale;
    }

    int screenX(int panelX) {
        float center = left + panelWidth / 2f;
        return Math.round(center + (panelX - center) * panelScale + offsetX);
    }

    int screenY(int panelY) {
        float center = top + panelHeight / 2f;
        return Math.round(center + (panelY - center) * panelScale + offsetY);
    }

    private enum MenuTheme {
        LOBBY(UiKit.ACCENT, "crown"),
        MATCH(0xFFDCAF68, "play"),
        QUEUE(0xFF82C9F2, "observe"),
        PROFILE(0xFF89D5C4, "elo"),
        LADDER(0xFFC1A9F1, "podium"),
        KIT(0xFFD7A581, "kit"),
        PARTY(0xFF9CDBAB, "party"),
        CHALLENGE(0xFFEA9B95, "challenges"),
        REVIEW(0xFFF4C98D, "last_duel"),
        SPECTATE(0xFFA5B8ED, "observe"),
        ARENA(0xFFE8B278, "challenges"),
        SETTINGS(0xFFABC0C9, null);

        final int tint;
        final String icon;

        MenuTheme(int tint, String icon) {
            this.tint = tint;
            this.icon = icon;
        }
    }

    private MenuTheme theme() {
        return switch (this) {
            case LobbyScreen ignored -> MenuTheme.LOBBY;
            case QueueScreen ignored -> MenuTheme.MATCH;
            case ModesScreen modes -> modes.profileView ? MenuTheme.PROFILE
                    : modes.queue == Queue.RANKED ? MenuTheme.MATCH : MenuTheme.QUEUE;
            case ActiveQueueScreen ignored -> MenuTheme.QUEUE;
            case ProfileScreen ignored -> MenuTheme.PROFILE;
            case EloScreen ignored -> MenuTheme.PROFILE;
            case RanksScreen ignored -> MenuTheme.LADDER;
            case StandingsScreen ignored -> MenuTheme.LADDER;
            case KitScreen ignored -> MenuTheme.KIT;
            case CaptureKitScreen ignored -> MenuTheme.KIT;
            case FeatureModes modes -> modes.feature == FeatureModes.Feature.LEADERBOARD ? MenuTheme.LADDER : MenuTheme.KIT;
            case PartyScreen ignored -> MenuTheme.PARTY;
            case PracticePanel panel -> panel.isCompetitiveCatalog() ? MenuTheme.LADDER
                    : panel.isKitCatalog() ? MenuTheme.KIT
                    : PracticeTiers.forScreen(panel.source) != null ? MenuTheme.PROFILE : MenuTheme.SETTINGS;
            case ChallengeScreen ignored -> MenuTheme.CHALLENGE;
            case TeamChallengeScreen ignored -> MenuTheme.CHALLENGE;
            case SendChallengeScreen ignored -> MenuTheme.CHALLENGE;
            case ActiveDuelControls ignored -> MenuTheme.MATCH;
            case ResultScreen ignored -> MenuTheme.REVIEW;
            case RematchScreen ignored -> MenuTheme.REVIEW;
            case ObserveScreen ignored -> MenuTheme.SPECTATE;
            case SpectatorControls ignored -> MenuTheme.SPECTATE;
            case StaffScreen ignored -> MenuTheme.ARENA;
            case ArenaModes ignored -> MenuTheme.ARENA;
            case ArenaEditor ignored -> MenuTheme.ARENA;
            case ArenaTeamSpawns ignored -> MenuTheme.ARENA;
            case DiscardArenaScreen ignored -> MenuTheme.ARENA;
            case RecoveryScreen ignored -> MenuTheme.REVIEW;
            default -> MenuTheme.SETTINGS;
        };
    }

    int accent() {
        var style = ClientSettings.menuTheme();
        return style == ClientSettings.MenuTheme.BLACK_GOLD ? theme().tint
                : UiKit.mix(theme().tint, style.accent, .72f);
    }

    private void drawHeaderArtwork(GuiGraphicsExtractor g, int artLeft, int right, int accent,
                                   float entrance, float motion) {
        if (panelWidth < 196) return;
        g.enableScissor(artLeft, top + 3, right - 3, top + 35);
        MenuTheme theme = theme();
        int cx = right - 26;
        int cy = top + 18;
        float sweep = UiKit.lightPulse(headerSweep, motion);
        float clock = seconds() * 2.6f;
        float rhythm = motion * (.5f - .5f * (float) Math.cos(clock));
        int ink = UiKit.alpha(accent, (.24f + .15f * sweep) * entrance);
        UiKit.glowEllipse(g, cx, cy, 65f, 21f, UiKit.alpha(accent, (.19f + .14f * sweep) * entrance));
        switch (theme) {
            case LOBBY, PROFILE, REVIEW -> {
                UiKit.ring(g, cx, cy, 12f + 2f * rhythm, 1f, ink);
                UiKit.ring(g, cx, cy, 16f + rhythm, 1f, UiKit.alpha(accent, .13f * entrance));
                if (motion > 0f) {
                    UiKit.glowEllipse(g, cx + 13f * (float) Math.cos(clock), cy + 13f * (float) Math.sin(clock),
                            4f, 4f, UiKit.alpha(accent, .75f * motion * entrance));
                }
            }
            case MATCH, CHALLENGE -> {
                for (int i = 0; i < 3; i++) {
                    float beat = UiKit.lightPulse(((seconds() + 2.4f - i * .09f) % 2.4f) / .65f, motion);
                    float x = cx - 29 + i * 12 + 5f * beat;
                    UiKit.line(g, x, cy + 11, x + 19, cy - 11, 1, UiKit.mix(ink, accent, .48f * beat));
                }
            }
            case QUEUE, SPECTATE -> {
                for (int i = 1; i <= 3; i++) UiKit.ring(g, cx - 5, cy, 6f * i, 1f, ink);
                UiKit.fadeLine(g, cx - 45, cx - 12, cy, ink, .6f, .4f);
                if (motion > 0f) {
                    UiKit.line(g, cx - 5, cy, cx - 5 + 17f * (float) Math.cos(clock),
                            cy + 17f * (float) Math.sin(clock), 1, UiKit.alpha(accent, .58f * entrance * motion));
                }
            }
            case LADDER -> {
                for (int i = 0; i < 5; i++) {
                    int x = cx - 49 + i * 8;
                    int rise = 4 + 4 * i + Math.round(3f * motion * (float) Math.sin(clock - i * .94f));
                    UiKit.roundGradient(g, x, cy + 12 - rise, x + 5, cy + 12, 2,
                            ink, UiKit.alpha(accent, .04f * entrance));
                }
            }
            case PARTY -> {
                float span = 8f + 3f * rhythm;
                for (int side = -1; side <= 1; side += 2) {
                    float y = cy + span * side;
                    UiKit.line(g, cx - 32, y, cx - 20, cy, 1, ink);
                    UiKit.ring(g, cx - 33, y, 2.5f, 2.5f, ink);
                }
            }
            case KIT, ARENA, SETTINGS -> {
                for (int i = 0; i < 4; i++) {
                    int x = cx - 43 + i * 9;
                    int y = cy - (i % 2 == 0 ? 9 : 3) + Math.round(3f * motion * (float) Math.sin(clock - i * 1.25f));
                    UiKit.round(g, x, y, x + 6, y + 6, 2, ink);
                }
            }
        }
        if (theme.icon != null && minecraft.player != null && !(this instanceof ModesScreen)) {
            g.pose().pushMatrix();
            Hover.animateIcon(g, cx, cy, headerSweep, motion, direction);
            UiIcon.draw(g, theme.icon, cx - 8, cy - 8, 16, entrance);
            g.pose().popMatrix();
        }
        g.disableScissor();
    }

    private void renderMotionTrail(GuiGraphicsExtractor graphics, int right, int bottom, int accent, float entrance) {
        float strength = Math.min(1f, (Math.abs(trailX) + Math.abs(trailY)) / 16f) * entrance * effectsIntensity;
        if (strength < .035f || ClientSettings.quality() == ClientSettings.Quality.LOW) return;
        float x = (left + right) / 2f + trailX * 3f;
        float y = (top + bottom) / 2f + trailY * 3f;
        UiKit.glowEllipse(graphics, x, y, panelWidth * .67f + Math.abs(trailX) * 2f,
                panelHeight * .52f + Math.abs(trailY) * 2f, UiKit.alpha(accent, strength * .26f));
    }

    /** Color del fondo ambiental de la pantalla (por defecto, el acento del panel). */
    int ambientAccent() {
        return accent();
    }

    private float spotX = Float.NaN;
    private float spotY;
    private float spotStrength;
    private long spotFrame;
    // El coste reciente se conserva al navegar entre paneles.
    private static long backgroundFrame;
    private static float frameTime = .016f;
    private static float effectsIntensity = 1f;

    private void updateEffectsIntensity() {
        long now = renderFrameAt;
        long gap = now - backgroundFrame;
        if (backgroundFrame == 0L || gap > 500_000_000L) {
            frameTime = .016f;
            effectsIntensity = 1f;
        } else {
            float dt = Math.clamp(gap / 1_000_000_000f, .001f, .05f);
            frameTime += (dt - frameTime) * (1f - (float) Math.exp(-dt * 9f));
            float target = 1f - UiKit.ease((frameTime - .019f) / .018f);
            float speed = target < effectsIntensity ? 12f : 3f;
            effectsIntensity += (target - effectsIntensity) * (1f - (float) Math.exp(-dt * speed));
        }
        backgroundFrame = now;
    }

    /** Foco suave que sigue al ratón con retraso por dentro del panel (se apaga al salir). */
    private void renderSpotlight(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int right, int bottom, int accent) {
        float motion = UiKit.motion(minecraft);
        if (motion <= 0f) return;
        long now = System.nanoTime();
        float dt = spotFrame == 0 ? 0f : Math.min(.1f, (now - spotFrame) / 1_000_000_000f);
        spotFrame = now;
        float mx = (float) panelX(mouseX);
        float my = (float) panelY(mouseY);
        if (minecraft.getLastInputType().isKeyboard() && getFocused() instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
            mx = widget.getX() + widget.getWidth() * .5f;
            my = widget.getY() + widget.getHeight() * .5f;
        }
        boolean inside = mx >= left && mx < right && my >= top && my < bottom;
        if (Float.isNaN(spotX)) {
            spotX = mx;
            spotY = my;
        }
        float follow = 1f - (float) Math.exp(-dt * 9f);
        spotX += (mx - spotX) * follow;
        spotY += (my - spotY) * follow;
        spotStrength += ((inside ? 1f : 0f) - spotStrength) * (1f - (float) Math.exp(-dt * 5f));
        if (spotStrength < .02f) return;
        graphics.enableScissor(left + 1, top + 1, right - 1, bottom - 1);
        UiKit.glow(graphics, spotX, spotY, 90f, UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .25f), .07f * spotStrength * motion));
        graphics.disableScissor();
        int tip = Math.round(Math.clamp(spotX, left + 10f, right - 10f));
        float influence = Math.clamp(1f - (bottom - spotY) / Math.max(1f, bottom - top), 0f, 1f);
        UiKit.fadeLine(graphics, Math.max(left + 9, tip - 25), Math.min(right - 9, tip + 25), bottom - 1,
                UiKit.alpha(accent, (.18f + .38f * influence) * spotStrength * motion), .48f, .48f);
    }

    /** Tres manchas de luz grandes y suaves que derivan despacio detrás del panel con el color de la pantalla. */
    private void renderAmbient(GuiGraphicsExtractor graphics, float entrance) {
        if (!ClientSettings.ambient()) return;
        long now = renderFrameAt;
        float motion = UiKit.motion(minecraft);
        int target = ambientAccent();
        if (target != ambientTarget) {
            ambientFrom = ambientColor;
            ambientTarget = target;
            ambientChangedAt = now;
        }
        float blend = ambientChangedAt == 0 || motion <= 0f ? 1f
                : UiKit.ease((now - ambientChangedAt) / 430_000_000f);
        ambientColor = UiKit.mix(ambientFrom, ambientTarget, blend);
        double t = (now - AMBIENT_STARTED_AT) / 1_000_000_000.0;
        float base = Math.min(width, height);
        for (int i = 0; i < 3; i++) {
            float depth = 3f + i * 2f;
            float settle = direction * (1f - entrance) * depth * 5f * motion;
            float cx = width * (.18f + .32f * i) + (float) Math.sin(t * .13f + i * 2.1f) * width * .10f * motion - parallaxX * depth + settle;
            float cy = height * (i == 1 ? .62f : .34f) + (float) Math.cos(t * .11f + i * 1.3f) * height * .09f * motion - parallaxY * depth;
            float radius = base * (.34f + .05f * i);
            int tint = switch (i) {
                case 0 -> UiKit.mix(ambientColor, 0xFF5B4BD6, .30f);
                case 2 -> UiKit.mix(ambientColor, 0xFF2FB6C4, .30f);
                default -> ambientColor;
            };
            UiKit.glowEllipse(graphics, cx, cy, radius + Math.abs(settle), radius, UiKit.alpha(tint, .14f * entrance));
        }
        if (motion <= 0f || effectsIntensity < .04f) return;
        if (ClientSettings.quality() != ClientSettings.Quality.LOW) {
            float drift = (float) Math.sin(t * .16f) * width * .15f * motion;
            UiKit.glowEllipse(graphics, width / 2f + drift, height * .87f, width * .61f, height * .17f,
                    UiKit.alpha(UiKit.mix(ambientColor, 0xFF1F2430, .65f), .24f * entrance * effectsIntensity));
        }
        int bokeh = UiKit.mix(ambientColor, 0xFFFFFFFF, .35f);
        int lights = switch (ClientSettings.quality()) {
            case LOW -> 3;
            case MEDIUM -> 6;
            case HIGH -> 9;
        };
        for (int i = 0; i < lights; i++) {
            float seedX = (i * .6180339f) % 1f;
            float seedY = (i * .3819660f + .17f) % 1f;
            float speed = 4f + (i % 4) * 3f;
            float depth = 1.5f + (i % 3) * 2.5f;
            float span = height + 60f;
            float y = height + 30f - (float) ((t * speed + seedY * span) % span);
            float x = seedX * width + (float) Math.sin(t * .3f + i) * 18f - parallaxX * depth * 2f;
            float radius = 5f + (i % 5) * 3.5f;
            float edge = Math.clamp(Math.min((y + 30f) / 80f, (height + 30f - y) / 80f), 0f, 1f);
            UiKit.glow(graphics, x, y - parallaxY * depth, radius,
                    UiKit.alpha(bokeh, .10f * edge * entrance * motion * effectsIntensity));
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (closingAt != 0 && closing() >= 1f) return;
        ProfilerFiller profiler = Profiler.get();
        profiler.push("pvpduelos.backdrop");
        try {
            drawPanelBackground(graphics, mouseX, mouseY, profiler);
        } finally {
            profiler.pop();
        }
    }

    private void drawPanelBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, ProfilerFiller profiler) {
        // El fondo y los controles de este fotograma comparten la misma fase.
        renderFrameAt = System.nanoTime();
        updateEffectsIntensity();
        float motion = UiKit.motion(minecraft);
        float e = entrance();
        updateParallax(mouseX, mouseY);
        updateMotion();
        float background = chained && closingAt == 0 ? 1f : e;
        if (ClientSettings.extraEffects()) extractBlurredBackground(graphics);
        float tintArrival = motion <= 0f ? 1f : UiKit.settle(seconds() / transitionDuration());
        lastBackdropTint = UiKit.mix(backdropFrom, accent(), tintArrival);
        UiKit.cinemaBackdrop(graphics, width, height, left + panelWidth * .55f, top + panelHeight * .40f,
                lastBackdropTint, .20f, background);
        renderAmbient(graphics, background);
        if (ClientSettings.ambient()) {
            int tint = UiKit.alpha(UiKit.mix(ambientColor, UiKit.PANEL, .59f), .16f * background);
            UiKit.glowEllipse(graphics, 0f, height * .25f, width * .27f, height * .48f, tint);
            UiKit.glowEllipse(graphics, width, height * .75f, width * .27f, height * .48f, tint);
        }
        profiler.popPush("pvpduelos.navigation");
        renderRail(graphics, mouseX, mouseY, e);
        profiler.popPush("pvpduelos.frame");
        int right = left + panelWidth;
        int bottom = top + panelHeight;
        int accent = accent();
        graphics.pose().pushMatrix();
        transformPanel(graphics);
        renderMotionTrail(graphics, right, bottom, accent, e);
        UiKit.softShadow(graphics, left, top, right, bottom, e);
        UiKit.shadow(graphics, left, top, right, bottom, 10);
        float breathe = UiKit.motion(minecraft) > 0f ? .5f + .5f * (float) Math.sin(seconds() * 1.6f) : .5f;
        UiKit.glowEllipse(graphics, (left + right) / 2f, (top + bottom) / 2f, panelWidth * .62f, panelHeight * .64f,
                UiKit.alpha(accent, (.035f + .03f * breathe) * e));
        UiKit.framed(graphics, left, top, right, bottom, 10, UiKit.mix(UiKit.OUTLINE, accent, .27f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, .07f), UiKit.PANEL);
        if (ClientSettings.quality() != ClientSettings.Quality.LOW) {
            UiKit.grain(graphics, left + 2, top + 2, right - 2, bottom - 2, .035f * e * effectsIntensity);
        }
        UiKit.rimLight(graphics, left + 12, right - 8, top + 1, UiKit.mix(0xFFFFFFFF, accent, .25f), .18f * e);
        renderSpotlight(graphics, mouseX, mouseY, right, bottom, accent);
        graphics.fill(left + 12, top + 36, right - 12, top + 37, UiKit.WELL_EDGE);
        if (motion > 0f && headerSweep > 0f && headerSweep < 1f && closingAt == 0
                && panelWidth >= 24 && panelHeight >= 42) {
            graphics.enableScissor(left + 3, top + 3, right - 3, bottom - 3);
            UiKit.cinematicSweep(graphics, left + 8, top + 5, right - 8, bottom - 5, accent, direction,
                    headerSweep, motion * e * effectsIntensity * (tabSwap ? .46f : .80f));
            graphics.disableScissor();
        }
        if (headerSweep > 0f && headerSweep < 1f) {
            int rail = Math.max(0, panelWidth - 24);
            float sweep = UiKit.ease(headerSweep);
            int tip = left + 12 + Math.round(rail * (direction > 0 ? sweep : 1f - sweep));
            float light = .58f * UiKit.lightPulse(headerSweep, motion);
            UiKit.fadeLine(graphics, Math.max(left + 12, tip - 20), Math.min(right - 12, tip + 20), top + 36,
                    UiKit.alpha(accent, light), .5f, .5f);
        }
        UiKit.sheen(graphics, left + 1, top + 1, right - 1, top + 36, 9, accent, .08f);
        graphics.enableScissor(left + 1, top + 1, right - 1, top + 36);
        UiKit.glowEllipse(graphics, (left + right) / 2f, top, panelWidth * .45f, 30f, UiKit.alpha(accent, .07f));
        graphics.disableScissor();
        int artLeft = right - (panelWidth >= 300 ? 76 : 54);
        drawHeaderArtwork(graphics, artLeft, right, accent, e, motion);
        if (motion > 0f) {
            float cycle = (seconds() % 4.5f) / 1.1f;
            if (cycle < 1f) {
                int span = panelWidth - 40;
                int tip = left + 20 + Math.round(span * UiKit.ease(cycle));
                float light = .45f * motion * (float) Math.sin(Math.PI * cycle);
                UiKit.fadeLine(graphics, Math.max(left + 10, tip - 30), Math.min(right - 10, tip + 30), top,
                        UiKit.alpha(accent, light), .5f, .5f);
            }
        }
        float beat = motion > 0f ? .5f + .5f * (float) Math.sin(seconds() * 2.2f) : .5f;
        UiKit.glowEllipse(graphics, left + 15, top + 20, 9f, 14f, UiKit.alpha(accent, .18f + .2f * beat));
        for (int row = 0; row < 16; row++) {
            int shift = (16 - row) / 4;
            graphics.fill(left + 12 + shift, top + 12 + row, left + 15 + shift, top + 13 + row, accent);
        }
        if (upperTitle == null) upperTitle = title.getString().toUpperCase(Locale.ROOT);
        int headerWidth = (panelWidth >= 196 ? artLeft - 7 : right - 12) - (left + 22);
        int titleW = Math.min(headerWidth, UiKit.width(font, upperTitle));
        UiKit.glowEllipse(graphics, left + 22 + titleW / 2f, top + 13, titleW * .62f + 10f, 10f, UiKit.alpha(accent, .12f * e));
        float titleEntry = UiKit.menuOffset(seconds() / transitionDuration(), UiKit.menuMotion(minecraft));
        graphics.pose().pushMatrix();
        graphics.pose().translate(0f, -6f * titleEntry * ClientSettings.transition().vertical);
        UiKit.fittedText(graphics, font, upperTitle, left + 22, top + 9, headerWidth,
                UiKit.alpha(UiKit.TEXT_DARK, 1f - .65f * Math.max(0f, titleEntry)), false);
        graphics.pose().popMatrix();
        if (UiKit.motion(minecraft) > 0f) {
            float shine = ((seconds() + 1.2f) % 5.5f) / .9f;
            if (shine < 1f) {
                int sx = left + 22 + Math.round((titleW + 30) * UiKit.ease(shine)) - 15;
                int sx1 = Math.max(left + 22, sx - 7);
                int sx2 = Math.min(left + 22 + titleW, sx + 7);
                if (sx2 > sx1) {
                    graphics.enableScissor(sx1, top + 8, sx2, top + 19);
                    UiKit.fittedText(graphics, font, upperTitle, left + 22, top + 9, headerWidth,
                            UiKit.alpha(0xFFFFFFFF, .85f * (float) Math.sin(Math.PI * shine)), false);
                    graphics.disableScissor();
                }
            }
        }
        if (closingAt == 0) lastPanelTitle = upperTitle;
        String pendingSection = TryPvPBridge.loadingSection(this);
        String nextSubtitle = pendingSection.isEmpty() ? subtitle() : pendingSection;
        if (activeSubtitle == null || motion <= 0f) {
            activeSubtitle = nextSubtitle;
            subtitleAt = 0;
        } else if (!nextSubtitle.equals(activeSubtitle)) {
            activeSubtitle = nextSubtitle;
            subtitleAt = renderFrameAt;
        }
        float subtitleOpacity = subtitleAt == 0 ? 1f
                : .6f + .4f * UiKit.ease((renderFrameAt - subtitleAt) / (float) SUBTITLE_DURATION);
        float subEntry = UiKit.menuOffset((seconds() - .05f) / transitionDuration(), UiKit.menuMotion(minecraft));
        graphics.pose().pushMatrix();
        graphics.pose().translate(0f, 4f * subEntry * ClientSettings.transition().vertical);
        UiKit.fittedText(graphics, font, activeSubtitle, left + 22, top + 22, headerWidth,
                UiKit.alpha(pendingSection.isEmpty() ? UiKit.TEXT_MUTED : UiKit.ACCENT_LIGHT,
                        subtitleOpacity * (1f - .74f * Math.max(0f, subEntry))), false);
        graphics.pose().popMatrix();
        if (motion > 0f) {
            UiKit.borderRunner(graphics, left, top, right, bottom, seconds() * .06f, UiKit.mix(accent, 0xFFFFFFFF, .3f),
                    .45f * motion * e, 90);
            UiKit.borderRunner(graphics, left, top, right, bottom, seconds() * .06f + .5f, accent, .25f * motion * e * effectsIntensity, 60);
        }
        UI_FX.stir((float) panelX(mouseX), (float) panelY(mouseY));
        UI_FX.tick(motion);
        UI_FX.ambient(left, top, right, bottom, accent, motion * effectsIntensity);
        UI_FX.renderDust(graphics, effectsIntensity);
        graphics.pose().popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (closingAt != 0 && closing() >= 1f) return;
        lastPanelFrame = System.nanoTime();
        lastMovingPanel = seconds() < transitionDuration() && closingAt == 0 && UiKit.menuMotion(minecraft) > 0f
                ? new PanelArrival(navigationX, navigationY, navigationScale) : null;
        pendingTooltip = null;
        graphics.pose().pushMatrix();
        transformPanel(graphics);
        int localX = (int) Math.round(panelX(mouseX));
        int localY = (int) Math.round(panelY(mouseY));
        ProfilerFiller profiler = Profiler.get();
        profiler.push("pvpduelos.controls");
        try {
            super.extractRenderState(graphics, localX, localY, delta);
            profiler.popPush("pvpduelos.content");
            renderContent(graphics, localX, localY, delta);
            renderOverlay(graphics);
            renderTabMarker(graphics);
            UI_FX.renderSparks(graphics);
            if (ClientSettings.transition() == ClientSettings.MenuTransition.FADE) {
                float veil = (1f - UiKit.settle(seconds() / transitionDuration())) * UiKit.menuMotion(minecraft);
                if (veil > .01f) {
                    graphics.nextStratum();
                    UiKit.round(graphics, left, top, left + panelWidth, top + panelHeight, 9,
                            UiKit.alpha(ClientSettings.menuTheme().shade, veil * .78f));
                }
            }
        } finally {
            profiler.pop();
            graphics.pose().popMatrix();
        }
        drawMenuTooltip(graphics);
    }

    @Override
    public void tick() {
        super.tick();
        if (closingAt != 0 && closing() >= 1f) onClose();
    }

    private Button activeTab;
    private static long tabFrame;
    /** Última posición del marcador, compartida entre pantallas para que se deslice al cambiar de pestaña. */
    private static float tabX = Float.NaN;
    private static float tabW;
    private static float tabY;
    private static String tabOwner;
    private static int tabWindowWidth;
    private static int tabWindowHeight;

    /** Marca {@code button} como pestaña activa: se subraya con el acento en vez de llevar «•» en el texto. */
    Button markTab(Button button) {
        activeTab = button;
        return button;
    }

    private void renderTabMarker(GuiGraphicsExtractor graphics) {
        if (activeTab == null || !activeTab.visible) return;
        long now = renderFrameAt;
        long elapsed = now - tabFrame;
        tabFrame = now;
        String owner = title.getString();
        boolean sameLayout = owner.equals(tabOwner) && width == tabWindowWidth && height == tabWindowHeight;
        tabOwner = owner;
        tabWindowWidth = width;
        tabWindowHeight = height;
        float targetX = activeTab.getX() + 5;
        float targetW = Math.max(0, activeTab.getWidth() - 10);
        float targetY = activeTab.getY() + activeTab.getHeight() - 3;
        float motion = UiKit.menuMotion(minecraft);
        if (motion <= 0f) {
            tabX = targetX;
            tabW = targetW;
            tabY = targetY;
        } else if (!sameLayout || Float.isNaN(tabX) || elapsed > 350_000_000L
                || Math.abs(tabY - targetY) > 14f) {
            tabX = targetX + targetW / 2f;
            tabW = 0f;
            tabY = targetY;
        } else {
            float dt = Math.clamp(elapsed / 1_000_000_000f, 0f, .05f);
            float follow = 1f - (float) Math.exp(-dt * 14f);
            tabX += (targetX - tabX) * follow;
            tabW += (targetW - tabW) * follow;
            tabY += (targetY - tabY) * follow;
        }
        int accent = accent();
        int x1 = Math.round(tabX);
        int x2 = Math.round(tabX + tabW);
        if (x2 - x1 < 2) return;
        UiKit.glowEllipse(graphics, (x1 + x2) / 2f, tabY + 1, Math.max(6f, tabW * .6f), 6f, UiKit.alpha(accent, .35f));
        UiKit.round(graphics, x1, Math.round(tabY), x2, Math.round(tabY) + 2, 1, accent);
    }

    /** Contenido propio de cada panel, dibujado sobre los widgets y con la misma animación. */
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {}

    /** Capa por encima del contenido (objetos que vuelan, avisos propios de la pantalla). */
    void renderOverlay(GuiGraphicsExtractor graphics) {}

    /** Escenario de skin arrastrable de la pantalla, o null. */
    SkinStage stage() { return null; }

    /** Zona del escenario {x1, y1, x2, y2} en coordenadas del panel. */
    int[] stageArea() { return null; }

    /** Clic (sin arrastre) sobre el escenario. */
    boolean stageClicked() { return false; }

    boolean stageAlternateClicked() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closingAt != 0) return true;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) clearStageCapture();
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && clickRail(event.x(), event.y())) return true;
        var local = localMouse(event);
        SkinStage stage = stage();
        int[] area = stageArea();
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && stage != null && area != null
                && local.x() >= area[0] && local.x() < area[2]
                && local.y() >= area[1] && local.y() < area[3] && stageAlternateClicked()) return true;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && stage != null && area != null
                && stage.press(local.x(), local.y(), area[0], area[1], area[2], area[3])) {
            capturedStage = stage;
            return true;
        }
        return super.mouseClicked(local, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        var local = localMouse(event);
        SkinStage stage = capturedStage;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && stage != null) {
            capturedStage = null;
            boolean clicked = stage.release();
            int[] area = stageArea();
            if (clicked && stage == stage() && area != null && local.x() >= area[0] && local.x() < area[2]
                    && local.y() >= area[1] && local.y() < area[3] && stageClicked()) {
                UiSound.click();
            }
            return true;
        }
        return super.mouseReleased(local);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        var local = localMouse(event);
        SkinStage stage = capturedStage;
        boolean captured = event.button() == InputConstants.MOUSE_BUTTON_LEFT && stage != null && stage.pressed();
        if (captured && stage != stage()) {
            clearStageCapture();
            return true;
        }
        if (captured) stage.drag(local.x(), local.y());
        if (captured && stage.dragging() && UiKit.motion(minecraft) > 0f && Math.abs(deltaX) > 1.5) {
            UI_FX.emit(UiParticles.Kind.DUST, (float) local.x(), (float) local.y(), UiKit.mix(accent(), 0xFFFFFFFF, .4f),
                    1, 4f, UiKit.motion(minecraft));
        }
        if (captured) return true;
        return super.mouseDragged(local, deltaX / panelScale, deltaY / panelScale);
    }

    private void clearStageCapture() {
        if (capturedStage == null) return;
        capturedStage.cancelPointer();
        capturedStage = null;
    }

    private long wheelAt;
    private long wheelEventAt;
    private int wheelDirection;

    /** Pantallas con páginas: la rueda del ratón y Re Pág / Av Pág pasan de página. */
    boolean paged() { return false; }

    /** Pasa a la página siguiente ({@code direction} = 1) o a la anterior (−1). */
    void wheelPage(int direction) {}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (paged() && closingAt == 0 && scrollY != 0 && !railContains(mouseX)) {
            long now = System.nanoTime();
            int direction = scrollY < 0 ? 1 : -1;
            boolean reversed = direction != wheelDirection;
            boolean discrete = Math.abs(scrollY) >= 1;
            // Una ráfaga de desplazamientos fraccionarios cuenta como un gesto.
            long previous = discrete ? wheelAt : wheelEventAt;
            if (reversed || now - previous >= 160_000_000L) {
                wheelAt = now;
                wheelPage(direction);
            }
            wheelDirection = direction;
            wheelEventAt = now;
            return true;
        }
        return super.mouseScrolled(panelX(mouseX), panelY(mouseY), scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (paged() && closingAt == 0
                && (key == InputConstants.KEY_PAGEDOWN || key == InputConstants.KEY_PAGEUP)) {
            wheelPage(key == InputConstants.KEY_PAGEDOWN ? 1 : -1);
            return true;
        }
        return super.keyPressed(event);
    }

    private MouseButtonEvent localMouse(MouseButtonEvent event) {
        return new MouseButtonEvent(
                panelX(event.x()), panelY(event.y()), event.buttonInfo());
    }

    @Override
    public void onClose() {
        boolean returningToPanel = parent instanceof DuelPanel;
        if (!returningToPanel && closingAt == 0 && UiKit.menuMotion(minecraft) > 0f) {
            // Salida animada: el panel se encoge y baja, el fondo se desvanece; luego se cierra de verdad.
            closingAt = System.nanoTime();
            UiSound.swoosh(false);
            return;
        }
        if (closingAt != 0 && !returningToPanel && closing() < 1f) return;
        nextDirection = returningToPanel ? -1 : 1;
        if (!returningToPanel) lastPanelFrame = 0;
        minecraft.gui.setScreen(parent);
    }

    private long closingAt;

    private static final float CLOSE_SECONDS = .22f;

    /** Progreso 0 → 1 de la salida animada (0 si no se está cerrando). */
    private float closing() {
        if (closingAt == 0) return 0f;
        if (UiKit.menuMotion(minecraft) <= 0f) return 1f;
        return Math.min(1f, (System.nanoTime() - closingAt) / (CLOSE_SECONDS * 1_000_000_000f));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private abstract class SlidingButton extends Button {
        private float renderedOffsetX;
        private float renderedOffsetY;
        private float arrivalScale = 1f;
        private float renderedScale = 1f;
        private float renderedCos = 1f;
        private float renderedSin;

        SlidingButton(String label, Runnable action, int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(label), button -> action.run(), DEFAULT_NARRATION);
        }

        final void enterAt(GuiGraphicsExtractor graphics, int order) {
            var style = ClientSettings.transition();
            float age = pageTurnAt == 0 ? seconds() : (renderFrameAt - pageTurnAt) / 1e9f;
            float delay = Math.min(6, order) * (chained || pageTurnAt != 0 ? .014f : .022f);
            float travel = UiKit.menuOffset((age - delay) / style.duration, UiKit.menuMotion(minecraft));
            arrivalScale = 1f - Math.min(.16f, .087f * style.zoom) * travel;
            float room = Math.max(0, top + panelHeight - getY() - getHeight() - 3);
            renderedOffsetY = Math.min(room, Math.min(10f, getHeight() * .30f) * style.vertical) * travel;
            graphics.pose().translate(0f, renderedOffsetY);
            renderedOffsetX = enter(graphics, travel * style.horizontal, getX(), getX() + getWidth(), this instanceof Card);
        }

        final void trackPointer(Touch touch, int mouseX, int mouseY) {
            if (focusedFromKeyboard()) touch.track(getX() + getWidth() * .5f, getY() + getHeight() * .5f);
            else touch.track((float) faceX(mouseX, mouseY), (float) faceY(mouseX, mouseY));
        }

        final boolean focusedFromKeyboard() {
            return isFocused() && minecraft.getLastInputType().isKeyboard();
        }

        final int visualLeft() {
            return getX() + Math.round(renderedOffsetX + getWidth() * .5f * (1f - renderedScale));
        }

        final int visualBottom() {
            return getY() + getHeight() + Math.round(renderedOffsetY + verticalOffset() + getHeight() * .5f * (renderedScale - 1f));
        }

        final void transformFace(GuiGraphicsExtractor g, float tilt, float scale) {
            renderedScale = scale * arrivalScale;
            renderedCos = (float) Math.cos(tilt);
            renderedSin = (float) Math.sin(tilt);
            float cx = getX() + getWidth() / 2f;
            float cy = getY() + getHeight() / 2f;
            g.pose().translate(cx, cy);
            if (tilt != 0f) g.pose().rotate(tilt);
            g.pose().scale(renderedScale, renderedScale);
            g.pose().translate(-cx, -cy);
        }

        final double faceX(double mouseX, double mouseY) {
            double cx = getX() + getWidth() / 2.0;
            double cy = getY() + getHeight() / 2.0;
            return cx + ((mouseX - renderedOffsetX - cx) * renderedCos
                    + (mouseY - renderedOffsetY - verticalOffset() - cy) * renderedSin) / renderedScale;
        }

        final double faceY(double mouseX, double mouseY) {
            double cx = getX() + getWidth() / 2.0;
            double cy = getY() + getHeight() / 2.0;
            return cy + ((mouseY - renderedOffsetY - verticalOffset() - cy) * renderedCos
                    - (mouseX - renderedOffsetX - cx) * renderedSin) / renderedScale;
        }

        final boolean coversPointer(double mouseX, double mouseY) {
            double x = faceX(mouseX, mouseY);
            double y = faceY(mouseX, mouseY);
            return visible && x >= getX() && x < getX() + getWidth()
                    && y >= getY() && y < getY() + getHeight();
        }

        float verticalOffset() { return 0f; }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return super.mouseClicked(new MouseButtonEvent(
                    faceX(event.x(), event.y()), faceY(event.x(), event.y()), event.buttonInfo()), doubleClick);
        }
    }

    final class Card extends SlidingButton {
        private final ItemStack icon;
        private final int accent;

        int tint() {
            return accent;
        }
        private final Supplier<String> description;
        private final Hover hover = new Hover();
        private final Touch touch = new Touch();
        private Supplier<Progress> progress;
        private boolean hero;
        private boolean confirming;
        private final int order = nextReveal();
        private final UiKit.Spring barSpring = new UiKit.Spring();
        private final UiKit.Spring tiltSpring = new UiKit.Spring();
        private float hoverLift;

        @Override
        float verticalOffset() { return hoverLift; }

        Card(String label, Supplier<String> description, Item icon, int accent, Runnable action,
                int x, int y, int width, int height) {
            this(label, description, new ItemStack(icon), accent, action, x, y, width, height);
        }

        Card(String label, Supplier<String> description, ItemStack icon, int accent, Runnable action,
                int x, int y, int width, int height) {
            super(label, action, x, y, width, height);
            this.icon = icon;
            this.accent = accent;
            this.description = description;
        }

        /** Barra fina al pie de la tarjeta (calibración o avance hacia la siguiente división). */
        Card progress(Supplier<Progress> progress) {
            this.progress = progress;
            return this;
        }

        /** Acción principal de la pantalla: más color, icono mayor y flecha siempre visible. */
        Card hero() {
            this.hero = true;
            this.confirming = true;
            return this;
        }

        private Supplier<Integer> badge;
        private Supplier<String> badgeLabel;
        private String emblem;
        private String hdIcon;

        /** Permite elegir otro ítem de Minecraft como icono de la tarjeta. */
        Card hdIcon(String name) {
            this.hdIcon = name;
            return this;
        }

        /** Usa el emblema dibujado del modo en lugar del ítem de Minecraft. */
        Card emblem(String modeCommand) {
            this.emblem = ModeEmblem.has(modeCommand) ? modeCommand : null;
            return this;
        }

        private Supplier<List<Component>> badgeTooltip;

        /** Insignia de rango a la derecha (índice de RankBadge, o −1 para ocultarla). */
        Card badge(Supplier<Integer> badge) {
            this.badge = badge;
            return this;
        }

        Card badgeLabel(Supplier<String> label) {
            this.badgeLabel = label;
            return this;
        }

        /** Tooltip al pasar el ratón por la insignia. */
        Card badgeTooltip(Supplier<List<Component>> tooltip) {
            this.badgeTooltip = tooltip;
            return this;
        }

        /** Pulsarla inicia algo importante (buscar partida): suena la campanilla y salen más chispas. */
        Card confirming() {
            this.confirming = true;
            return this;
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            touch.press();
            boolean compact = getHeight() < 22 || getWidth() < 79;
            pressed(getX() + (compact ? 12 : 19), getY() + getHeight() / 2f, active ? accent : UiKit.ACCENT, confirming);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            int right = x + getWidth();
            int bottom = y + getHeight();
            graphics.pose().pushMatrix();
            enterAt(graphics, order);
            boolean over = coversPointer(mouseX, mouseY);
            float h = hover.update(active && (over || focusedFromKeyboard()));
            float cardMotion = UiKit.motion(minecraft);
            float enabledBlend = hover.availability(active, cardMotion);
            int tint = UiKit.mix(0xFF55565C, accent, enabledBlend);
            boolean small = getHeight() < 22 || getWidth() < 79;
            boolean keyboard = active && focusedFromKeyboard();
            if (hover.entered(active && (over || keyboard)) && over) {
                UiSound.hover();
                UI_FX.glint(x + (small ? 12 : 19), y + getHeight() / 2f, tint, UiKit.motion(minecraft));
            }
            boolean detailedEffects = ClientSettings.quality() != ClientSettings.Quality.LOW;
            if (h > .01f && detailedEffects) {
                UiKit.glowEllipse(graphics, (x + right) / 2f, bottom + 3, getWidth() * .55f, 8f,
                        UiKit.alpha(0xFF000000, .5f * h * cardMotion));
                UiKit.glow(graphics, (x + right) / 2f, bottom - 2, getWidth() * .34f, UiKit.alpha(tint, .13f * h));
            }
            float hoverPhase = (System.nanoTime() - hover.since()) / 420_000_000f;
            float focusBeat = active && (over || keyboard) ? UiKit.lightPulse(hoverPhase, cardMotion) : 0f;
            // Cerca del borde inferior se reduce el salto para no sacar el botón de debajo del cursor.
            float edgeWeight = keyboard ? 1f : Math.clamp((bottom - mouseY - 1f) / 8f, 0f, 1f);
            hoverLift = -edgeWeight * ((hero ? 3f : small ? 1f : 1.6f) * h * cardMotion
                    + (hero ? 1.5f : small ? 0f : .7f) * focusBeat);
            graphics.pose().translate(0, hoverLift);
            float cy = (y + bottom) / 2f;
            float bias = Math.clamp((mouseY - cy) / Math.max(1f, getHeight() / 2f), -1f, 1f);
            float tiltLimit = Math.min(.020f, 2.5f / Math.max(1, getWidth()));
            float targetTilt = over && getWidth() >= 90 && getHeight() >= 24 ? bias * h * edgeWeight * tiltLimit : 0f;
            float tilt = tiltSpring.update(targetTilt, cardMotion) * cardMotion;
            transformFace(graphics, Math.abs(tilt) > .0005f ? tilt : 0f, hover.press(active && over, cardMotion));
            boolean showcase = hero && getHeight() >= 44 && getWidth() >= 154;
            float base = hero ? .27f : .12f;
            int border = UiKit.mix(UiKit.mix(UiKit.OUTLINE, tint, base), tint, h * .63f);
            if (keyboard) border = UiKit.mix(border, UiKit.ACCENT_LIGHT, .64f);
            UiKit.framed(graphics, x, y, right, bottom, showcase ? 10 : 7, border,
                    UiKit.mix(0xFF1A1B20, tint, (hero ? .10f : .035f) + .07f * h),
                    UiKit.mix(0xFF0E0F13, tint, (hero ? .04f : .008f) + .03f * h));
            if (keyboard && getWidth() > 30) {
                UiKit.fadeLine(graphics, x + 9, Math.min(x + 34, right - 8), y + 2,
                        UiKit.ACCENT_LIGHT, .18f, .68f);
            }
            if (detailedEffects && active && (over || keyboard) && getWidth() >= 90 && getHeight() >= 22) {
                float light = focusBeat * h;
                if (light > .02f) {
                    float beamX = x + 8 + (getWidth() - 16) * UiKit.settle(hoverPhase);
                    UiKit.clippedGlow(graphics, x + 3, y + 2, right - 3, bottom - 2,
                            beamX, y + getHeight() * .5f, Math.min(36f, getWidth() * .20f),
                            getHeight() * .62f, UiKit.alpha(tint, .27f * light));
                }
            }
            if (showcase) {
                int iconCenterX = right - Math.min(51, getWidth() / 4);
                int iconCenterY = y + getHeight() / 2;
                boolean lobbyHero = DuelPanel.this instanceof LobbyScreen && hdIcon != null;
                graphics.enableScissor(iconCenterX - 33, y + 2, right - 6, bottom - 2);
                UiKit.glowEllipse(graphics, iconCenterX, iconCenterY, 44f, getHeight() * .64f,
                        UiKit.alpha(tint, lobbyHero ? .19f + .15f * h : .26f + .20f * h));
                float radius = Math.min(24f, getHeight() * .36f);
                UiKit.ring(graphics, iconCenterX, iconCenterY, radius, 1f, UiKit.alpha(tint, .23f));
                if (!lobbyHero) UiKit.ring(graphics, iconCenterX, iconCenterY, radius + 6f, 1f, UiKit.alpha(tint, .11f));
                graphics.pose().pushMatrix();
                Hover.animateIcon(graphics, iconCenterX, iconCenterY, hover.phase(), h * cardMotion, 1f);
                float floatY = (float) Math.sin(seconds() * 2.65f + order) * 1.65f * cardMotion;
                graphics.pose().translate(iconCenterX, iconCenterY + floatY - h * 2f * cardMotion);
                graphics.pose().rotate(-.23f + .13f * h * cardMotion + .11f * focusBeat);
                float size = Math.min(2.6f, getHeight() / 19f) * (1f + .065f * focusBeat);
                graphics.pose().scale(size, size);
                if (lobbyHero) UiIcon.draw(graphics, hdIcon, -8f, -8f, 16f);
                else graphics.item(icon, -8, -8);
                graphics.pose().popMatrix();
                graphics.disableScissor();
            }
            trackPointer(touch, mouseX, mouseY);
            touch.render(graphics, x, y, right, bottom, h, tint);
            if (detailedEffects && cardMotion > 0f && over && getWidth() >= 90 && getHeight() >= 24) {
                graphics.enableScissor(x + 2, y + 2, right - 2, bottom - 2);
                float shineX = Math.clamp((float) faceX(mouseX, mouseY), x + 4, right - 4);
                UiKit.glowEllipse(graphics, shineX, y + 2, 31f, 11f,
                        UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .55f), .19f * h * cardMotion));
                graphics.disableScissor();
            }
            if (detailedEffects && cardMotion > 0f && h > .12f) {
                UiKit.borderRunner(graphics, x, y, right, bottom, seconds() * .35f + order * .17f,
                        UiKit.mix(tint, 0xFFFFFFFF, .34f), .52f * h, 24);
            }
            int centerY = y + getHeight() / 2;
            float idle = (float) Math.sin(seconds() * 1.7f + order * .9f) * .9f * cardMotion * enabledBlend;
            boolean compact = getHeight() < 22 || getWidth() < 79;
            if (!compact) {
                UiKit.round(graphics, x + 2, y + 5, x + 4, bottom - 5, 1, UiKit.alpha(tint, (hero ? .85f : .45f) + .5f * h));
            }
            int iconX = x + (compact ? 12 : 19);
            float iconScale = compact ? .75f : hero && getHeight() >= 34 ? 1.3f : 1f;
            graphics.pose().pushMatrix();
            if (!showcase) {
                Hover.animateIcon(graphics, iconX, centerY, hover.phase(), h * cardMotion * (compact ? .4f : .8f), 1f);
            }
            if (!showcase && hdIcon != null) {
                float side = compact ? 15f : (hero && getHeight() >= 34 ? 28f : 24f);
                if (!compact) {
                    float half = side / 2f + 1f;
                    UiKit.framed(graphics, Math.round(iconX - half), Math.round(centerY - half),
                            Math.round(iconX + half), Math.round(centerY + half), 6,
                            UiKit.mix(UiKit.WELL_EDGE, tint, .30f + .45f * h),
                            UiKit.mix(UiKit.WELL, tint, .12f + .08f * h), UiKit.mix(UiKit.PANEL_SHADE, tint, .04f));
                }
                float icon = compact ? side : side - 4f;
                graphics.pose().translate(0f, idle);
                UiKit.scaleAround(graphics, iconX, centerY, 1f + .11f * h * cardMotion);
                UiIcon.draw(graphics, hdIcon, iconX - icon / 2f, centerY - icon / 2f, icon, active ? 1f : .55f);
            } else if (!showcase && emblem != null) {
                // El icono del modo conserva el movimiento del arma.
                float side = compact ? 14f : (hero && getHeight() >= 34 ? 28f : 24f);
                graphics.pose().pushMatrix();
                UiKit.scaleAround(graphics, iconX, centerY, 1f + .08f * h * UiKit.motion(minecraft));
                ModeEmblem.draw(graphics, emblem, iconX - side / 2f, centerY - side / 2f + idle, side, .48f + .52f * enabledBlend,
                        h * UiKit.motion(minecraft));
                graphics.pose().popMatrix();
            } else if (!showcase) {
                if (!compact) {
                    int half = hero && getHeight() >= 34 ? 13 : 11;
                    UiKit.framed(graphics, iconX - half, centerY - half, iconX + half, centerY + half, 5,
                            UiKit.mix(UiKit.WELL_EDGE, tint, .30f + .45f * h),
                            UiKit.mix(UiKit.WELL, tint, .12f + .08f * h), UiKit.mix(UiKit.PANEL_SHADE, tint, .04f));
                }
                graphics.pose().pushMatrix();
                graphics.pose().translate(0, idle);
                UiKit.scaleAround(graphics, iconX, centerY, iconScale * (1f + .08f * h * UiKit.motion(minecraft)));
                graphics.item(icon, iconX - 8, centerY - 8);
                graphics.pose().popMatrix();
            }
            graphics.pose().popMatrix();
            int textX = showcase ? x + 14 : iconX + (compact ? 11 : hero && getHeight() >= 34 ? 20 : 17);
            boolean arrow = active && !compact && getWidth() >= 120;
            int tier = badge == null || compact || getWidth() < 150 ? -1 : badge.get();
            float badgeSize = Math.min(24f, getHeight() - 8f);
            int badgeX = right - (arrow ? 16 : 6) - Math.round(badgeSize);
            if (tier >= 0) {
                String division = badgeLabel == null ? "" : badgeLabel.get();
                if (!division.isEmpty() && getHeight() >= 28) {
                    float iconSize = Math.min(19f, badgeSize);
                    float badgeCenter = badgeX + badgeSize / 2f;
                    UiKit.round(graphics, badgeX - 1, y + 3, badgeX + Math.round(badgeSize) + 1, bottom - 3, 5,
                            UiKit.mix(UiKit.WELL, tint, .11f + .07f * h));
                    RankBadge.drawTinted(graphics, tier, badgeCenter - iconSize / 2f, centerY - iconSize / 2f - 4,
                            iconSize, seconds(), order, cardMotion > 0f,
                            UiKit.mix(0xFFFFFFFF, tint, .26f));
                    UiKit.fittedText(graphics, font, division, Math.round(badgeCenter), centerY + 5,
                            Math.round(badgeSize), UiKit.mix(UiKit.TEXT_DARK, tint, .28f), true);
                } else {
                    RankBadge.draw(graphics, tier, badgeX, centerY - badgeSize / 2f, badgeSize, seconds(), order, true);
                }
                double visualMouseX = faceX(mouseX, mouseY);
                double visualMouseY = faceY(mouseX, mouseY);
                if (badgeTooltip != null && visualMouseX >= badgeX && visualMouseX < badgeX + badgeSize
                        && visualMouseY >= centerY - badgeSize / 2f && visualMouseY < centerY + badgeSize / 2f) {
                    var lines = badgeTooltip.get();
                    if (!lines.isEmpty()) menuTooltip(lines, screenX(mouseX), screenY(mouseY));
                }
            }
            int textRight = showcase ? right - Math.min(51, getWidth() / 4) - 30
                    : tier >= 0 ? badgeX - 4 : right - (arrow ? 16 : 6);
            int textWidth = Math.max(0, textRight - textX);
            boolean showDescription = description != null && getHeight() >= 24 && getWidth() >= 90;
            Progress bar = progress == null || !showDescription || getHeight() < 30 ? null : progress.get();
            int lift = bar == null ? 0 : 2;
            int titleY = centerY - (showDescription ? 11 : 5) - lift;
            float titleScale = showcase ? 1.32f : 1f;
            String label = getMessage().getString();
            int titleTint = UiKit.mix(0xFF898387, hero ? UiKit.mix(UiKit.TEXT_DARK, UiKit.ACCENT_LIGHT, .6f + .4f * h)
                    : UiKit.TEXT_DARK, enabledBlend);
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, textX, titleY, titleScale);
            int titleWidth = (int) (textWidth / titleScale);
            int overflow = UiKit.width(font, label) - titleWidth;
            if (over && cardMotion > 0f && titleWidth >= 24 && overflow > 4) {
                float age = (System.nanoTime() - hover.since()) / 1_000_000_000f;
                float travel = Math.max(1f, overflow / 27f);
                float cursor = (age % (2f * travel + 1.2f)) - .6f;
                int shift = Math.round(overflow * Math.clamp(1f - Math.abs(cursor / travel - 1f), 0f, 1f));
                graphics.enableScissor(textX, titleY - 1, textX + titleWidth, titleY + 10);
                graphics.text(font, UiKit.text(label), textX - shift, titleY, titleTint, false);
                graphics.disableScissor();
            } else {
                UiKit.fittedText(graphics, font, label, textX, titleY, titleWidth, titleTint, false);
            }
            graphics.pose().popMatrix();
            String detail = description == null ? "" : description.get();
            if (showDescription) {
                UiKit.fittedText(graphics, font, detail, textX, centerY + 2 - lift,
                        textWidth, UiKit.mix(UiKit.TEXT_MUTED, UiKit.TEXT_DARK, h), false);
            }
            if (active && !detail.isBlank() && (over || focusedFromKeyboard())
                    && (!showDescription || UiKit.width(font, detail) * .72f > textWidth)
                    && (pendingTooltip == null || badgeTooltip == null)) {
                menuTooltip(List.of(UiKit.text(label), UiKit.text(detail)),
                        screenX(keyboard ? x + getWidth() / 2 : mouseX),
                        screenY(keyboard ? bottom : mouseY));
            }
            int barEnd = tier >= 0 ? badgeX - 4 : right - (arrow ? 16 : 8);
            if (bar != null && barEnd > textX) {
                float shownBar = Math.clamp(barSpring.update(bar.value(), cardMotion), 0f, 1f);
                UiKit.progress(graphics, textX, bottom - 7, barEnd, shownBar, bar.color());
                float speed = Math.abs(barSpring.velocity());
                if (speed > .05f && shownBar > 0f && shownBar < 1f) {
                    float tipX = textX + (barEnd - textX) * shownBar;
                    graphics.enableScissor(textX, bottom - 9, barEnd, bottom - 2);
                    UiKit.glow(graphics, tipX, bottom - 5.5f, 6f,
                            UiKit.alpha(bar.color(), Math.min(.6f, speed * .4f) * cardMotion));
                    graphics.disableScissor();
                }
            }
            if (arrow) {
                float shown = hero ? .55f + .45f * h : h;
                if (shown > .02f) {
                    int nudge = Math.round(3 * h * UiKit.motion(minecraft));
                    graphics.text(font, UiKit.text("›"), right - 12 + nudge - 3, centerY - 4,
                            UiKit.alpha(UiKit.mix(UiKit.TEXT_MUTED, tint, .7f), shown), false);
                }
            }
            graphics.pose().popMatrix();
        }
    }
}
