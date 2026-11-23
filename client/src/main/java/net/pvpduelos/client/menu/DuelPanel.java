package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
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
import org.lwjgl.glfw.GLFW;

abstract class DuelPanel extends Screen {
    private static long lastPanelFrame;
    static int nextDirection = 1;

    /** Marco y título del último panel dibujado: al encadenar pantallas, sale hacia el lado contrario. */
    private static int ghostLeft;
    private static int ghostTop;
    private static int ghostRight;
    private static int ghostBottom;
    private static int ghostAccent;
    private static String ghostTitle;

    static final UiParticles UI_FX = UiParticles.SHARED;
    private static int ambientColor = UiKit.ACCENT;
    private static long ambientFrame = System.nanoTime();

    final Screen parent;
    int left;
    int top;
    int panelWidth;
    int panelHeight;
    private final String subtitle;

    String subtitle() { return subtitle; }

    private long openedAt;
    private boolean chained;
    /** Cambio de pestaña dentro del mismo panel (mismo título): solo se desliza el contenido. */
    private boolean tabSwap;
    private int direction = 1;
    private float offsetX;
    private float offsetY;
    private float trailX;
    private float trailY;
    private float panelScale = 1f;
    private float headerSweep;
    private boolean laidOut;

    DuelPanel(String title, String subtitle, Screen parent) {
        super(Component.literal(title));
        this.subtitle = subtitle;
        this.parent = parent;
    }

    private int revealCount;
    private int[] ghost;
    private String ghostName;
    private int ghostTint;
    private record GhostControl(int x, int y, int width, int height, String title, int color) {}
    private static List<GhostControl> lastControls = List.of();
    private static long launchAnchorAt;
    private static float launchAnchorX;
    private static float launchAnchorY;

    private float anchorX = Float.NaN;
    private float anchorY;
    private final List<Button> ghostActions = new ArrayList<>();
    private List<GhostControl> ghostControls = List.of();
    private String upperTitle;
    private String activeSubtitle;
    private String outgoingSubtitle;
    private long subtitleAt;
    private record PanelTooltip(List<Component> lines, int x, int y) {}
    private PanelTooltip pendingTooltip;
    private List<Component> shownTooltip = List.of();
    private long tooltipAt;

    void menuTooltip(List<Component> lines, int x, int y) {
        if (!lines.isEmpty()) pendingTooltip = new PanelTooltip(lines, x, y);
    }

    private void drawMenuTooltip(GuiGraphics g) {
        if (pendingTooltip == null) {
            shownTooltip = List.of();
            return;
        }
        var tip = pendingTooltip;
        long now = System.nanoTime();
        if (!shownTooltip.equals(tip.lines())) {
            shownTooltip = List.copyOf(tip.lines());
            tooltipAt = now;
        }
        float motion = UiKit.motion(minecraft);
        float appear = motion > 0f ? UiKit.ease((now - tooltipAt) / 170_000_000f) : 1f;
        if (appear <= .05f || width < 30 || height < 26) return;
        int textWidth = 36;
        for (Component line : tip.lines()) textWidth = Math.max(textWidth, font.width(line));
        int w = Math.min(width - 8, textWidth + 16);
        int count = Math.min(tip.lines().size(), Math.max(1, (height - 15) / 11));
        int h = 10 + count * 11;
        int x = Math.clamp(tip.x() + 13, 4, width - w - 4);
        int targetY = Math.clamp(tip.y() + 12, 3, height - h - 2);
        int y = Math.max(2, targetY - Math.round(4f * (1f - appear) * motion));
        g.nextStratum();
        UiKit.framed(g, x, y, x + w, y + h, 6, UiKit.alpha(UiKit.mix(UiKit.OUTLINE, accent(), .50f), appear),
                UiKit.alpha(UiKit.PANEL_LIGHT, appear), UiKit.alpha(UiKit.PANEL_SHADE, appear));
        g.enableScissor(x + 5, y + 3, x + w - 5, y + h - 2);
        for (int i = 0; i < count; i++) {
            g.drawString(font, tip.lines().get(i), x + 8, y + 5 + i * 11, UiKit.alpha(UiKit.TEXT_DARK, appear), false);
        }
        g.disableScissor();
    }

    void layout(int maxWidth, int panelHeight) {
        // Cambio de tamaño o de recursos: los anchos de texto guardados pueden haber cambiado.
        UiKit.clearTextCache();
        revealCount = 0;
        ghostActions.clear();
        if (!laidOut) {
            long now = System.nanoTime();
            chained = now - lastPanelFrame < 200_000_000L;
            direction = nextDirection;
            nextDirection = 1;
            openedAt = now;
            anchorX = chained && direction > 0 && now - launchAnchorAt < 190_000_000L ? launchAnchorX : Float.NaN;
            anchorY = launchAnchorY;
            launchAnchorAt = 0L;
            laidOut = true;
            if (chained) {
                UiSound.swoosh(direction > 0);
                ghost = ghostTitle == null ? null : new int[] {ghostLeft, ghostTop, ghostRight, ghostBottom};
                ghostName = ghostTitle;
                ghostTint = ghostAccent;
                ghostControls = lastControls;
                tabSwap = ghostTitle != null && ghostTitle.equals(title.getString().toUpperCase(Locale.ROOT));
                if (tabSwap) {
                    ghost = null;
                    ghostControls = List.of();
                }
            } else {
                UI_FX.clear();
                UiSound.open();
                ghost = null;
            }
        }
        railWidth = navigation() && width >= 540 && height >= 205 ? 108 : 0;
        int contentLeft = railWidth > 0 ? railWidth + 8 : 6;
        int available = Math.max(1, width - contentLeft - 6);
        this.panelWidth = Math.min(maxWidth, available);
        this.panelHeight = panelHeight;
        left = contentLeft + (available - panelWidth) / 2;
        top = Math.floorDiv(height - panelHeight, 2);
        updateMotion();
    }

    private int railWidth;
    private int railRow = 24;
    private int railHovered = -1;

    private static final int RAIL_TOP = 60;
    /** Posición animada del indicador del acceso activo; se conserva entre pantallas para que se deslice. */
    private static float railIndicatorY = -1f;

    private final float[] railHover = new float[NavItem.ALL.length];
    private long railFrame;

    private enum NavItem {
        HOME("Inicio", Items.COMPASS), PLAY("Jugar", Items.DIAMOND_SWORD), PROFILE("Perfil", Items.NAME_TAG),
        PARTY("Party", Items.WHITE_BANNER), RANKING("Clasificación", Items.GOLD_BLOCK), KIT("Kit", Items.CHEST);

        static final NavItem[] ALL = values();
        final String label;
        final ItemStack icon;

        NavItem(String label, Item icon) {
            this.label = label;
            this.icon = new ItemStack(icon);
        }
    }

    /** Pantallas de menú que muestran la barra lateral. */
    private boolean navigation() {
        return this instanceof LobbyScreen || this instanceof QueueScreen || this instanceof ModesScreen
                || this instanceof ProfileScreen || this instanceof PartyScreen || this instanceof StandingsScreen
                || this instanceof FeatureModes || this instanceof KitScreen || this instanceof RanksScreen
                || this instanceof ChallengeScreen || this instanceof ObserveScreen || this instanceof EloScreen;
    }

    private boolean current(NavItem item) {
        return switch (item) {
            case HOME -> this instanceof LobbyScreen;
            case PLAY -> this instanceof QueueScreen || this instanceof ModesScreen || this instanceof ChallengeScreen
                    || this instanceof ObserveScreen;
            case PROFILE -> this instanceof ProfileScreen || this instanceof RanksScreen || this instanceof EloScreen;
            case PARTY -> this instanceof PartyScreen;
            case RANKING -> this instanceof StandingsScreen || this instanceof FeatureModes modes && modes.feature == FeatureModes.Feature.LEADERBOARD;
            case KIT -> this instanceof KitScreen || this instanceof FeatureModes modes && modes.feature == FeatureModes.Feature.EDIT_KIT;
        };
    }

    private void openNav(NavItem item) {
        Screen home = new LobbyScreen();
        minecraft.setScreen(switch (item) {
            case HOME -> home;
            case PLAY -> new QueueScreen(home);
            case PROFILE -> new EloScreen(home);
            case PARTY -> new PartyScreen(home);
            case RANKING -> new FeatureModes(FeatureModes.Feature.LEADERBOARD, home);
            case KIT -> new FeatureModes(FeatureModes.Feature.EDIT_KIT, home);
        });
    }

    /** Barra lateral fija: cabecera con la cara (marco del color del mejor rango), nombre y rango, y los accesos. */
    private void renderRail(GuiGraphics g, int mouseX, int mouseY, float entrance) {
        if (railWidth <= 0) return;
        int w = railWidth;
        float motion = UiKit.motion(minecraft);
        float slide = (chained ? 0f : (1f - UiKit.ease(seconds() / .32f)) * w * .7f * motion) + closing() * closing() * w * motion;
        g.pose().pushMatrix();
        g.pose().translate(-slide, 0);
        g.fillGradient(0, 0, w, height, UiKit.alpha(0xF00C0D11, entrance), UiKit.alpha(0xF6070709, entrance));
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
        int tier = QueueScreen.bestTier();
        int frame = tier >= 0 ? 0xFF000000 | (RankLadder.RANKS.get(tier).color() & 0xFFFFFF) : UiKit.ACCENT;
        int face = 26;
        int fx = 10;
        int fy = 12;
        float breath = motion > 0f ? .5f + .5f * (float) Math.sin(time * 2f) : .5f;
        UiKit.glow(g, fx + face / 2f, fy + face / 2f, 26f + 6f * breath, UiKit.alpha(frame, .18f + .14f * breath));
        UiKit.round(g, fx - 2, fy - 2, fx + face + 2, fy + face + 2, 3, frame);
        if (minecraft.player != null) {
            PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), fx, fy, face);
            UiKit.fittedText(g, font, minecraft.player.getGameProfile().name(), fx + face + 7, fy + 3,
                    w - fx - face - 13, UiKit.TEXT_DARK, false);
        }
        if (tier >= 0) RankBadge.draw(g, tier, fx + face - 7, fy + face - 7, 13, time, 0, false);
        String rank = tier >= 0 ? RankLadder.RANKS.get(tier).name() : "Sin rango";
        UiKit.fittedText(g, font, rank, fx + face + 7, fy + 15, w - fx - face - 13, UiKit.mix(UiKit.TEXT_MUTED, frame, .5f), false);
        UiKit.beamH(g, 10, w - 10, RAIL_TOP - 9, UiKit.alpha(UiKit.WELL_EDGE, entrance));
        float sweep = motion > 0f ? (time * .25f) % 1f : -1f;
        if (sweep >= 0f) {
            int sx = 10 + Math.round(sweep * (w - 50));
            UiKit.fadeLine(g, sx, sx + 30, RAIL_TOP - 9, UiKit.alpha(frame, .6f * entrance), .5f, .5f);
        }
        railRow = Math.clamp((height - RAIL_TOP - 22) / NavItem.ALL.length, 16, 28);
        int hovered = -1;
        int activeIndex = -1;
        for (NavItem item : NavItem.ALL) {
            if (current(item)) {
                activeIndex = item.ordinal();
                break;
            }
        }
        if (activeIndex >= 0) {
            float target = RAIL_TOP + activeIndex * railRow;
            if (railIndicatorY < 0f || motion <= 0f) railIndicatorY = target;
            else railIndicatorY += (target - railIndicatorY) * (1f - (float) Math.exp(-dt * 13f));
            int iy = Math.round(railIndicatorY);
            int ib = iy + railRow - 2;
            float lag = (target - railIndicatorY) * motion;
            if (Math.abs(lag) > 1f) {
                int before = Math.round(iy - Math.clamp(lag * .55f, -18f, 18f));
                UiKit.roundGradient(g, 7, Math.min(iy, before), w - 7,
                        Math.max(ib, before + railRow - 2), 4,
                        UiKit.alpha(accent(), .15f), UiKit.alpha(accent(), .035f));
            }
            UiKit.glow(g, 20f, iy + (railRow - 2) / 2f, 30f, UiKit.alpha(UiKit.ACCENT, .22f));
            UiKit.round(g, 6, iy, w - 6, ib, 4, UiKit.mix(UiKit.PANEL_LIGHT, UiKit.ACCENT, .22f));
            if (motion > 0f) {
                float shine = (time * .55f) % 1.8f - .3f;
                g.enableScissor(6, iy, w - 6, ib);
                UiKit.glow(g, 6 + shine * (w - 12), iy + (railRow - 2) / 2f, 22f, UiKit.alpha(0xFFFFFFFF, .09f));
                g.disableScissor();
            }
            float pulse = motion > 0f ? .7f + .3f * (float) Math.sin(time * 3f) : 1f;
            g.fill(6, iy + 3, 8, ib - 3, UiKit.alpha(UiKit.ACCENT, pulse));
            UiKit.glow(g, 7f, iy + (railRow - 2) / 2f, 10f, UiKit.alpha(UiKit.ACCENT, .35f * pulse));
        }
        boolean invited = Session.partyView != null && Session.partyView.hasInvitation();
        for (NavItem item : NavItem.ALL) {
            int i = item.ordinal();
            int y = RAIL_TOP + i * railRow;
            boolean over = mouseX >= 0 && mouseX < w && mouseY >= y && mouseY < y + railRow - 2;
            if (over) hovered = i;
            boolean active = i == activeIndex;
            float h = railHover[i];
            h = motion <= 0f ? (over ? 1f : 0f) : h + ((over ? 1f : 0f) - h) * (1f - (float) Math.exp(-dt * 16f));
            railHover[i] = h;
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
                float bob = active && motion > 0f ? (float) Math.sin(time * 2.4f) * 1f : 0f;
                float scale = 1f + .14f * h + (active ? .06f : 0f);
                if (active || h > .05f) UiKit.glow(g, 21f, cy, 14f, UiKit.alpha(active ? UiKit.ACCENT : 0xFFFFFFFF, active ? .25f : .1f * h));
                g.pose().pushMatrix();
                g.pose().translate(21f, cy + bob);
                g.pose().scale(scale, scale);
                g.renderItem(item.icon, -8, -8);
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
        String close = Session.menuKey == null || Session.menuKey.isUnbound() ? "Esc · Cerrar" : Session.menuKey.getTranslatedKeyMessage().getString() + " · Cerrar";
        UiKit.fittedText(g, font, close, w / 2, height - 14, w - 12, UiKit.alpha(UiKit.TEXT_MUTED, .7f), true);
        g.pose().popMatrix();
    }

    private boolean clickRail(double x, double y) {
        if (railWidth <= 0 || x < 0 || x >= railWidth) return false;
        int index = (int) Math.floor((y - RAIL_TOP) / railRow);
        if (y >= RAIL_TOP && index >= 0 && index < NavItem.ALL.length) {
            NavItem item = NavItem.ALL[index];
            if (!current(item)) {
                UiSound.click();
                openNav(item);
            }
        }
        return true;
    }

    @Override
    public void removed() {
        if (laidOut && closingAt == 0) {
            var controls = new ArrayList<GhostControl>();
            for (var child : children()) {
                if (!(child instanceof Button button) || !button.visible) continue;
                if (!(button instanceof Card) && !ghostActions.contains(button)) continue;
                if (button.getWidth() < 8 || button.getHeight() < 8) continue;
                int color = button instanceof Card card ? card.accent : accent();
                if (!button.active) color = UiKit.TEXT_MUTED;
                controls.add(new GhostControl(button.getX(), button.getY(), button.getWidth(), button.getHeight(),
                        button.getMessage().getString(), color));
                if (controls.size() == 16) break;
            }
            lastControls = List.copyOf(controls);
        } else {
            lastControls = List.of();
        }
        laidOut = false;
        super.removed();
    }

    int nextReveal() {
        return revealCount++;
    }

    /** Línea de estado centrada; si {@code loading}, lleva delante un arco que gira. */
    void statusLine(GuiGraphics g, int cx, int y, int width, String text, boolean loading) {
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
    void skeleton(GuiGraphics g, int x1, int y, int x2, int rowHeight, int gap, int rows) {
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
            g.enableScissor(x1, y, x2, y + total);
            UiKit.glowEllipse(g, x1 + sweep * (x2 - x1), y + total / 2f, 46f, total, UiKit.alpha(0xFFFFFFFF, .07f * motion));
            g.disableScissor();
        }
    }

    /** Estado vacío ilustrado: icono HD flotando sobre un halo, título y pista. Ocupa unos 64 px de alto. */
    void emptyState(GuiGraphics g, int cx, int y, String icon, String title, String hint, int accent) {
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

    /** Entrada escalonada del control número {@code order}: 0 → 1 con un pequeño rebote. */
    float reveal(int order) {
        if (UiKit.motion(minecraft) <= 0f) return 1f;
        float t = (seconds() - .04f - Math.min(order, 12) * .035f) / .45f;
        return UiKit.spring(Math.clamp(t, 0f, 1f) * .6f);
    }

    /**
     * Desplaza el control mientras entra y dibuja detrás dos copias tenues (motion blur). Quien llama
     * debe envolverlo en push/popMatrix.
     */
    void enter(GuiGraphics g, int order, int x1, int y1, int x2, int y2, int r, int tint) {
        float travel = 1f - reveal(order);
        float dx = travel * 30f * direction;
        if (travel > .02f) {
            for (int k = 2; k >= 1; k--) {
                int gx = Math.round(dx + k * 8f * direction * travel * 1.6f);
                UiKit.round(g, x1 + gx, y1, x2 + gx, y2, r, UiKit.alpha(tint, (.16f / k) * travel));
            }
        }
        g.pose().translate(dx, 0);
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

        void render(GuiGraphics g, int x1, int y1, int x2, int y2, float hover, int tint) {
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
        Button control = addRenderableWidget(new Button(x, y, buttonWidth, 18, Component.literal(label),
                button -> action.run(), Supplier::get) {
            private final Hover hover = new Hover();
            private final int order = nextReveal();
            private final Touch touch = new Touch();

            @Override
            public void playDownSound(SoundManager sounds) {
                touch.press();
                pressed(x + buttonWidth / 2f, y + 9f, UiKit.ACCENT, false);
            }

            @Override
            protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                float h = hover.update(active && isHoveredOrFocused());
                float motion = UiKit.motion(minecraft);
                float enabledBlend = hover.availability(active, motion);
                if (hover.entered(active && isHovered())) UiSound.hover();
                graphics.pose().pushMatrix();
                enter(graphics, order, x, y, x + buttonWidth, y + 18, 3, UiKit.ACCENT);
                UiKit.scaleAround(graphics, x + buttonWidth / 2f, y + 9f,
                        hover.press(active && isHovered(), UiKit.motion(minecraft)));
                UiKit.button(graphics, x, y, x + buttonWidth, y + 18, 3, h);
                touch.track(mouseX, mouseY);
                touch.render(graphics, x, y, x + buttonWidth, y + 18, h, UiKit.ACCENT);
                if (h > .01f) {
                    UiKit.sheen(graphics, x + 1, y + 1, x + buttonWidth - 1, y + 10, 2, UiKit.ACCENT, .14f * h);
                    int half = Math.round((buttonWidth / 2f - 4) * UiKit.ease(h));
                    UiKit.fadeLine(graphics, x + buttonWidth / 2 - half, x + buttonWidth / 2 + half, y + 16,
                            UiKit.alpha(UiKit.ACCENT_LIGHT, .9f * h), .3f, .3f);
                    if (motion > 0f && active) {
                        float sweep = ((System.nanoTime() - hover.since()) / 1_000_000_000f * .9f) % 1.6f - .3f;
                        graphics.enableScissor(x + 1, y + 1, x + buttonWidth - 1, y + 17);
                        UiKit.glowEllipse(graphics, x + sweep * buttonWidth, y + 9f, 14f, 12f, UiKit.alpha(0xFFFFFFFF, .10f * h));
                        graphics.disableScissor();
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
        ghostActions.add(control);
        return control;
    }

    void send(String action) {
        sendCommand("pvpduelos " + action);
    }

    void sendCommand(String command) {
        lastPanelFrame = 0;
        minecraft.setScreen(null);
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
        addRenderableWidget(new Button(x, y, w, h, Component.literal(label), button -> action.run(), Supplier::get) {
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
            protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
                float focus = hover.update(isHoveredOrFocused());
                float motion = UiKit.motion(minecraft);
                int center = x + w / 2;
                String statText = stat == null ? null : stat.get();
                boolean showCaption = caption != null && h >= 72;
                boolean showStat = statText != null && !statText.isEmpty() && h >= (showCaption ? 98 : 72);
                int lines = 1 + (showCaption ? 1 : 0) + (showStat ? 1 : 0);
                int textTop = y + h - 7 - lines * 12;
                int iconCenter = y + 6 + (textTop - y - 6) / 2;
                if (hover.entered(isHovered())) {
                    UiSound.hover();
                    UI_FX.glint(center, iconCenter, tint, motion);
                }
                g.pose().pushMatrix();
                enter(g, order, x, y, x + w, y + h, 8, tint);
                UiKit.scaleAround(g, center, y + h / 2f, hover.press(isHovered(), motion));
                if (focus > .02f) {
                    UiKit.glowEllipse(g, center, y + h + 3, w * .55f, 9f, UiKit.alpha(0xFF000000, .5f * focus * motion));
                }
                UiKit.framed(g, x, y, x + w, y + h, 8,
                        UiKit.mix(UiKit.mix(UiKit.OUTLINE, tint, .30f), tint, focus * .8f),
                        UiKit.mix(UiKit.BUTTON_LIGHT, tint, .10f + .10f * focus),
                        UiKit.mix(UiKit.BUTTON, tint, .02f + .04f * focus));
                UiKit.sheen(g, x + 1, y + 1, x + w - 1, y + h / 2, 7, tint, .10f + .10f * focus);
                touch.track(mouseX, mouseY);
                touch.render(g, x, y, x + w, y + h, focus, tint);
                if (motion > 0f) {
                    UiKit.borderRunner(g, x, y, x + w, y + h, (System.nanoTime() / 1e9f) * .22f + order * .5f,
                            UiKit.mix(tint, 0xFFFFFFFF, .4f), .35f + .6f * focus, 46);
                }
                if (motion > 0f) {
                    float phase = ((System.nanoTime() / 1e9f + order * .9f) % 4.5f) / .9f;
                    if (phase < 1f) {
                        float band = x + (w + 40) * UiKit.ease(phase) - 20;
                        g.enableScissor(x + 3, y + 3, x + w - 3, y + h - 3);
                        UiKit.glowEllipse(g, band, y + h / 2f, 11f, h * .7f, UiKit.alpha(0xFFFFFFFF, .12f * motion));
                        g.disableScissor();
                    }
                }
                int side = Math.min(26, Math.min(w / 4, (textTop - y - 8) / 2));
                float bob = (float) Math.sin((System.nanoTime() / 1e9) * 2.2) * 1.5f * (.35f + focus) * motion;
                UiKit.glow(g, center, iconCenter, side * 2.4f, UiKit.alpha(tint, .22f + .2f * focus));
                if (hdIcon != null && side >= 8) {
                    float size = side * 2f * (1f + .06f * focus * motion);
                    UiIcon.draw(g, hdIcon, center - size / 2f, iconCenter - size / 2f + bob, size);
                } else if (!emblem.isEmpty()) {
                    UiKit.framed(g, center - side, iconCenter - side, center + side, iconCenter + side, 9,
                            UiKit.mix(UiKit.WELL_EDGE, tint, .45f + .4f * focus),
                            UiKit.mix(UiKit.WELL, tint, .16f + .10f * focus), UiKit.mix(UiKit.PANEL_SHADE, tint, .05f));
                    g.pose().pushMatrix();
                    g.pose().translate(0, bob);
                    UiKit.scaleAround(g, center, iconCenter, 1.35f + .25f * focus * motion);
                    g.renderItem(emblem, center - 8, iconCenter - 8);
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
        return (System.nanoTime() - openedAt) / 1_000_000_000f;
    }

    /** Si se llegó desde otro panel (no al abrir el menú desde el juego). */
    boolean chainedOpen() {
        return chained;
    }

    private long auraAt;

    /** Partículas del modo alrededor de la skin en reposo: viento, chispas, astillas, gotas o motas del End. */
    void modeAura(SkinStage.Stance stance, float cx, float feet, float size, int accent, float motion) {
        if (motion <= 0f || stance == null || stance == SkinStage.Stance.IDLE) return;
        long now = System.nanoTime();
        if (now - auraAt < 190_000_000L) return;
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
            case CRYSTAL -> UI_FX.emit(UiParticles.Kind.PORTAL, cx, feet - size, 0xFFC27BFF, 2, size * .8f, motion);
            default -> {}
        }
    }

    /** Fundido del fondo: solo al abrir el menú desde el juego, no al cambiar de panel. */
    float entrance() {
        float in = chained ? 1f : UiKit.ease(seconds() / 0.34f);
        return in * (1f - UiKit.ease(closing()));
    }

    private void updateMotion() {
        float motion = UiKit.motion(minecraft);
        float age = seconds();
        float speed = chained ? 1.48f : 1.17f;
        float horizontal = chained ? direction * Math.min(68f, width * .15f) : 0f;
        float vertical = chained ? 7f : 27f;
        float travel = tabSwap ? 0f : (1f - UiKit.spring(age * speed)) * motion;
        offsetX = horizontal * travel;
        offsetY = vertical * travel;
        if (!Float.isNaN(anchorX)) {
            offsetX += Math.clamp((anchorX - (left + panelWidth / 2f)) * .18f, -24f, 24f) * travel;
            offsetY += Math.clamp((anchorY - (top + 20f)) * .14f, -14f, 20f) * travel;
        }
        // Al encadenar paneles el nuevo llega desde cerca; al abrir el menú crece desde atrás.
        float fit = panelHeight > 0 ? Math.min(1f, Math.max(1, height - 12) / (float) panelHeight) : 1f;
        float animatedScale = chained ? 1f + .05f * travel : 1f - .065f * travel;
        panelScale = fit < 1f ? fit * Math.min(1f, animatedScale) : animatedScale;
        if (fit < 1f) offsetY *= .20f;
        headerSweep = motion > 0f ? Math.clamp(age / .43f, 0f, 1f) : 1f;

        // Se mide el tiempo real para que la estela no dependa de los FPS.
        float previousTravel = tabSwap ? 0f : (1f - UiKit.spring((age - .018f) * speed)) * motion;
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
            trailY = -22f * (eased - previous * previous) * 2.2f;
        }
    }

    private float parallaxX;
    private float parallaxY;
    private long parallaxFrame = System.nanoTime();

    /** Desplazamiento suave del panel (hasta 4 px) siguiendo al ratón; el fondo se mueve al revés. */
    private void updateParallax(int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - parallaxFrame) / 1_000_000_000f);
        parallaxFrame = now;
        float motion = UiKit.motion(minecraft);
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
        pageDirection = direction < 0 ? -1 : 1;
        UiSound.swoosh(direction >= 0);
        UI_FX.emit(UiParticles.Kind.DUST, left + panelWidth * (direction >= 0 ? .72f : .28f),
                top + 42f, accent(), 10, 20f, UiKit.motion(minecraft));
    }

    /** Entrada de la fila {@code index} de una lista: 0 → 1 escalonado al abrir la pantalla o al pasar de página. */
    float rowEnter(int index) {
        if (UiKit.motion(minecraft) <= 0f) return 1f;
        if (pageTurnAt != 0) {
            float since = (System.nanoTime() - pageTurnAt) / 1_000_000_000f;
            return UiKit.ease((since - Math.min(index, 14) * .025f) / .26f);
        }
        return UiKit.ease((seconds() - .12f - Math.min(index, 14) * .035f) / .32f);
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
        if (edgeAt == 0 || UiKit.motion(minecraft) <= 0f) return 0f;
        float t = (System.nanoTime() - edgeAt) / 1_000_000_000f;
        if (t > .55f) return 0f;
        return -edgeDirection * (float) Math.sin(t * 26f) * (float) Math.exp(-t * 8f) * 6f;
    }

    /** Desplazamiento horizontal de la fila mientras entra (con la dirección de la página). */
    float rowSlide(int index) {
        return (1f - rowEnter(index)) * 18f * pageDirection + edgeNudge();
    }

    private void transformPanel(GuiGraphics graphics) {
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
            case ModesScreen modes -> modes.queue == Queue.RANKED ? MenuTheme.MATCH : MenuTheme.QUEUE;
            case ActiveQueueScreen ignored -> MenuTheme.QUEUE;
            case ProfileScreen ignored -> MenuTheme.PROFILE;
            case EloScreen ignored -> MenuTheme.PROFILE;
            case RanksScreen ignored -> MenuTheme.LADDER;
            case StandingsScreen ignored -> MenuTheme.LADDER;
            case KitScreen ignored -> MenuTheme.KIT;
            case CaptureKitScreen ignored -> MenuTheme.KIT;
            case FeatureModes modes -> modes.feature == FeatureModes.Feature.LEADERBOARD ? MenuTheme.LADDER : MenuTheme.KIT;
            case PartyScreen ignored -> MenuTheme.PARTY;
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
            default -> MenuTheme.SETTINGS;
        };
    }

    int accent() {
        return theme().tint;
    }

    private void drawHeaderArtwork(GuiGraphics g, int right, int accent, float entrance, float motion) {
        if (panelWidth < 170) return;
        MenuTheme theme = theme();
        int cx = right - 26;
        int cy = top + 18;
        float sweep = UiKit.lightPulse(headerSweep, motion);
        int ink = UiKit.alpha(accent, (.24f + .15f * sweep) * entrance);
        UiKit.glowEllipse(g, cx, cy, 65f, 21f, UiKit.alpha(accent, (.19f + .14f * sweep) * entrance));
        switch (theme) {
            case LOBBY, PROFILE, REVIEW -> {
                UiKit.ring(g, cx, cy, 13f, 1f, ink);
                UiKit.ring(g, cx, cy, 17f, 1f, UiKit.alpha(accent, .13f * entrance));
            }
            case MATCH, CHALLENGE -> {
                for (int i = 0; i < 3; i++) {
                    int x = cx - 29 + i * 12;
                    UiKit.line(g, x, cy + 11, x + 19, cy - 11, 1, ink);
                }
            }
            case QUEUE, SPECTATE -> {
                for (int i = 1; i <= 3; i++) UiKit.ring(g, cx - 5, cy, 6f * i, 1f, ink);
                UiKit.fadeLine(g, cx - 45, cx - 12, cy, ink, .6f, .4f);
            }
            case LADDER -> {
                for (int i = 0; i < 5; i++) {
                    int x = cx - 49 + i * 8;
                    int rise = 4 + 4 * i;
                    UiKit.roundGradient(g, x, cy + 12 - rise, x + 5, cy + 12, 2,
                            ink, UiKit.alpha(accent, .04f * entrance));
                }
            }
            case PARTY -> {
                UiKit.line(g, cx - 32, cy - 8, cx - 20, cy, 1, ink);
                UiKit.line(g, cx - 32, cy + 8, cx - 20, cy, 1, ink);
                UiKit.ring(g, cx - 33, cy - 8, 2.5f, 2.5f, ink);
                UiKit.ring(g, cx - 33, cy + 8, 2.5f, 2.5f, ink);
            }
            case KIT, ARENA, SETTINGS -> {
                for (int i = 0; i < 4; i++) {
                    int x = cx - 43 + i * 9;
                    int y = cy - (i % 2 == 0 ? 9 : 3);
                    UiKit.round(g, x, y, x + 6, y + 6, 2, ink);
                }
            }
        }
        if (!(this instanceof ModesScreen)) {
            UiIcon.draw(g, theme.icon, cx - 8, cy - 8, 16, entrance);
        }
    }

    private void renderMotionTrail(GuiGraphics graphics, int right, int bottom, int accent, float entrance) {
        float strength = Math.min(1f, (Math.abs(trailX) + Math.abs(trailY)) / 16f) * entrance;
        if (strength < .035f) return;
        int warm = UiKit.mix(0xFF202127, accent, .23f);
        int samples = ClientSettings.extraEffects() ? 5 : 2;
        for (int step = samples; step > 0; step--) {
            float delay = step / (float) samples;
            int x = Math.round(trailX * delay);
            int y = Math.round(trailY * delay);
            float opacity = strength * (.19f - delay * .085f);
            UiKit.roundGradient(graphics, left + x - step, top + y - step,
                    right + x + step, bottom + y + step, 10 + step,
                    UiKit.alpha(warm, opacity), UiKit.alpha(0xFF050509, opacity * .72f));
        }
    }

    /** Color del fondo ambiental de la pantalla (por defecto, el acento del panel). */
    int ambientAccent() {
        return accent();
    }

    private float spotX = Float.NaN;
    private float spotY;
    private float spotStrength;
    private long spotFrame;

    /** Foco suave que sigue al ratón con retraso por dentro del panel (se apaga al salir). */
    private void renderSpotlight(GuiGraphics graphics, int mouseX, int mouseY, int right, int bottom, int accent) {
        float motion = UiKit.motion(minecraft);
        if (motion <= 0f) return;
        long now = System.nanoTime();
        float dt = spotFrame == 0 ? 0f : Math.min(.1f, (now - spotFrame) / 1_000_000_000f);
        spotFrame = now;
        float mx = (float) panelX(mouseX);
        float my = (float) panelY(mouseY);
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
    private void renderAmbient(GuiGraphics graphics, float entrance) {
        if (!ClientSettings.ambient()) return;
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - ambientFrame) / 1_000_000_000f);
        ambientFrame = now;
        ambientColor = UiKit.mix(ambientColor, ambientAccent(), 1f - (float) Math.exp(-4.5f * dt));
        float motion = UiKit.motion(minecraft);
        float t = (now % 3_600_000_000_000L) / 1_000_000_000f;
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
        if (motion <= 0f) return;
        if (ClientSettings.quality() != ClientSettings.Quality.LOW) {
            float drift = (float) Math.sin(t * .16f) * width * .15f * motion;
            UiKit.glowEllipse(graphics, width / 2f + drift, height * .87f, width * .61f, height * .17f,
                    UiKit.alpha(UiKit.mix(ambientColor, 0xFF1F2430, .65f), .24f * entrance));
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
            float y = height + 30f - ((t * speed + seedY * span) % span);
            float x = seedX * width + (float) Math.sin(t * .3f + i) * 18f - parallaxX * depth * 2f;
            float radius = 5f + (i % 5) * 3.5f;
            float edge = Math.clamp(Math.min((y + 30f) / 80f, (height + 30f - y) / 80f), 0f, 1f);
            UiKit.glow(graphics, x, y - parallaxY * depth, radius, UiKit.alpha(bokeh, .10f * edge * entrance * motion));
        }
    }

    /**
     * Transición entre paneles: el anterior (marco, cabecera y título) sale hacia el lado contrario mientras se
     * aleja y se funde, y el nuevo llega por encima. Dura lo mismo que la entrada.
     */
    private void renderGhost(GuiGraphics g) {
        if (ghost == null) return;
        float motion = UiKit.motion(minecraft);
        float t = seconds() / .26f;
        if (motion <= 0f || t >= 1f) {
            ghost = null;
            ghostControls = List.of();
            return;
        }
        float out = UiKit.ease(t);
        float fade = (1f - out) * (1f - out);
        int x1 = ghost[0];
        int y1 = ghost[1];
        int x2 = ghost[2];
        int y2 = ghost[3];
        g.pose().pushMatrix();
        g.pose().translate(-direction * Math.min(90f, width * .2f) * out * motion, 5f * out * motion);
        UiKit.scaleAround(g, (x1 + x2) / 2f, (y1 + y2) / 2f, 1f - .07f * out * motion);
        UiKit.glowEllipse(g, (x1 + x2) / 2f, (y1 + y2) / 2f + 10f, (x2 - x1) * .8f, (y2 - y1) * .85f,
                UiKit.alpha(0xFF000000, .45f * fade));
        UiKit.framed(g, x1, y1, x2, y2, 10, UiKit.alpha(UiKit.OUTLINE, .85f * fade),
                UiKit.alpha(UiKit.PANEL_LIGHT, .8f * fade), UiKit.alpha(UiKit.PANEL, .8f * fade));
        g.fill(x1 + 12, y1 + 36, x2 - 12, y1 + 37, UiKit.alpha(UiKit.WELL_EDGE, fade));
        g.fill(x1 + 13, y1 + 12, x1 + 16, y1 + 28, UiKit.alpha(ghostTint, fade));
        if (ghostName != null && fade > .06f) {
            g.drawString(font, UiKit.text(ghostName), x1 + 22, y1 + 9, UiKit.alpha(UiKit.TEXT_DARK, fade), false);
        }
        if (fade > .07f) {
            g.enableScissor(x1 + 2, y1 + 38, x2 - 2, y2 - 2);
            for (GhostControl control : ghostControls) {
                int x = control.x();
                int y = control.y();
                int right = x + control.width();
                int bottom = y + control.height();
                UiKit.roundGradient(g, x, y, right, bottom, 5,
                        UiKit.alpha(UiKit.mix(UiKit.BUTTON_LIGHT, control.color(), .14f), .78f * fade),
                        UiKit.alpha(UiKit.PANEL_SHADE, .76f * fade));
                UiKit.fittedText(g, font, control.title(), x + 7, y + (control.height() - 9) / 2,
                        control.width() - 14, UiKit.alpha(UiKit.TEXT_DARK, fade), false);
            }
            g.disableScissor();
        }
        g.pose().popMatrix();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        float motion = UiKit.motion(minecraft);
        float e = entrance();
        updateParallax(mouseX, mouseY);
        updateMotion();
        MenuBlur.set(chained && closingAt == 0 ? 1f : e);
        if (ClientSettings.extraEffects() && motion > 0f) renderBlurredBackground(graphics);
        graphics.fillGradient(0, 0, width, height, UiKit.alpha(0x5A07090C, e), UiKit.alpha(0x96060709, e));
        UiKit.vignette(graphics, width, height, .85f * e);
        renderAmbient(graphics, e);
        if (ClientSettings.ambient()) {
            int tint = UiKit.alpha(UiKit.mix(ambientColor, UiKit.PANEL, .59f), .16f * e);
            UiKit.glowEllipse(graphics, 0f, height * .25f, width * .27f, height * .48f, tint);
            UiKit.glowEllipse(graphics, width, height * .75f, width * .27f, height * .48f, tint);
        }
        renderGhost(graphics);
        renderRail(graphics, mouseX, mouseY, e);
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
            int grainPhase = ClientSettings.extraEffects() && motion > 0f ? (int) (seconds() * 2f) : 0;
            UiKit.grain(graphics, left + 2, top + 2, right - 2, bottom - 2, .035f * e, grainPhase);
        }
        UiKit.rimLight(graphics, left + 12, right - 8, top + 1, UiKit.mix(0xFFFFFFFF, accent, .25f), .18f * e);
        renderSpotlight(graphics, mouseX, mouseY, right, bottom, accent);
        graphics.fill(left + 12, top + 36, right - 12, top + 37, UiKit.WELL_EDGE);
        if (chained && UiKit.motion(minecraft) > 0f && seconds() < .42f) {
            float wipe = UiKit.ease(seconds() / .42f);
            float wx = direction > 0 ? left - 40 + (panelWidth + 80) * wipe : right + 40 - (panelWidth + 80) * wipe;
            graphics.enableScissor(left + 1, top + 1, right - 1, bottom - 1);
            UiKit.glowEllipse(graphics, wx, (top + bottom) / 2f, 26f, panelHeight * .75f,
                    UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .35f), .10f * (1f - wipe) * e));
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
        drawHeaderArtwork(graphics, right, accent, e, motion);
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
        int headerWidth = panelWidth - (panelWidth >= 170 ? 67 : 34);
        int titleW = Math.min(headerWidth, UiKit.width(font, upperTitle));
        UiKit.glowEllipse(graphics, left + 22 + titleW / 2f, top + 13, titleW * .62f + 10f, 10f, UiKit.alpha(accent, .12f * e));
        UiKit.fittedText(graphics, font, upperTitle, left + 22, top + 9, headerWidth, UiKit.TEXT_DARK, false);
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
        if (closingAt == 0) {
            ghostLeft = left;
            ghostTop = top;
            ghostRight = right;
            ghostBottom = bottom;
            ghostAccent = accent;
            ghostTitle = upperTitle;
        }
        String nextSubtitle = subtitle();
        long subtitleNow = System.nanoTime();
        if (!nextSubtitle.equals(activeSubtitle)) {
            outgoingSubtitle = activeSubtitle;
            activeSubtitle = nextSubtitle;
            subtitleAt = subtitleNow;
        }
        float subtitleMix = motion <= 0f || outgoingSubtitle == null ? 1f
                : UiKit.ease((subtitleNow - subtitleAt) / 180_000_000f);
        if (subtitleMix >= 1f) outgoingSubtitle = null;
        else if (subtitleMix < .92f) {
            UiKit.fittedText(graphics, font, outgoingSubtitle, left + 22, top + 22, headerWidth,
                    UiKit.alpha(UiKit.TEXT_MUTED, 1f - subtitleMix), false);
        }
        if (subtitleMix > .08f) UiKit.fittedText(graphics, font, activeSubtitle, left + 22, top + 22, headerWidth,
                UiKit.alpha(UiKit.TEXT_MUTED, subtitleMix), false);
        if (motion > 0f) {
            UiKit.borderRunner(graphics, left, top, right, bottom, seconds() * .06f, UiKit.mix(accent, 0xFFFFFFFF, .3f),
                    .45f * motion * e, 90);
            UiKit.borderRunner(graphics, left, top, right, bottom, seconds() * .06f + .5f, accent, .25f * motion * e, 60);
        }
        UI_FX.stir((float) panelX(mouseX), (float) panelY(mouseY));
        UI_FX.tick(motion);
        UI_FX.ambient(left, top, right, bottom, accent, motion);
        UI_FX.renderDust(graphics);
        graphics.pose().popMatrix();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (closingAt != 0 && closing() >= 1f) {
            onClose();
            return;
        }
        lastPanelFrame = System.nanoTime();
        pendingTooltip = null;
        graphics.pose().pushMatrix();
        transformPanel(graphics);
        if (tabSwap && UiKit.motion(minecraft) > 0f && seconds() < .4f) {
            graphics.pose().translate((1f - UiKit.ease(seconds() / .32f)) * 28f * direction, 0);
        }
        int localX = (int) Math.round(panelX(mouseX));
        int localY = (int) Math.round(panelY(mouseY));
        super.render(graphics, localX, localY, delta);
        renderContent(graphics, localX, localY, delta);
        renderOverlay(graphics);
        renderTabMarker(graphics);
        UI_FX.renderSparks(graphics);
        graphics.pose().popMatrix();
        drawMenuTooltip(graphics);
    }

    private Button activeTab;
    private long tabFrame;
    /** Última posición del marcador, compartida entre pantallas para que se deslice al cambiar de pestaña. */
    private static float tabX = Float.NaN;
    private static float tabW;
    private static float tabY;

    /** Marca {@code button} como pestaña activa: se subraya con el acento en vez de llevar «•» en el texto. */
    Button markTab(Button button) {
        activeTab = button;
        return button;
    }

    private void renderTabMarker(GuiGraphics graphics) {
        if (activeTab == null || !activeTab.visible) return;
        long now = System.nanoTime();
        float dt = tabFrame == 0 ? 0f : Math.min(.1f, (now - tabFrame) / 1_000_000_000f);
        tabFrame = now;
        float targetX = activeTab.getX() + 5;
        float targetW = activeTab.getWidth() - 10;
        float targetY = activeTab.getY() + activeTab.getHeight() - 3;
        float motion = UiKit.motion(minecraft);
        if (Float.isNaN(tabX) || Math.abs(tabY - targetY) > 1f || motion <= 0f) {
            tabX = targetX + targetW / 2f;
            tabW = motion > 0f ? 0f : targetW;
            tabY = targetY;
        }
        float follow = 1f - (float) Math.exp(-dt * 14f);
        tabX += (targetX - tabX) * follow;
        tabW += (targetW - tabW) * follow;
        int accent = accent();
        int x1 = Math.round(tabX);
        int x2 = Math.round(tabX + tabW);
        if (x2 - x1 < 2) return;
        UiKit.glowEllipse(graphics, (x1 + x2) / 2f, tabY + 1, Math.max(6f, tabW * .6f), 6f, UiKit.alpha(accent, .35f));
        UiKit.round(graphics, x1, Math.round(tabY), x2, Math.round(tabY) + 2, 1, accent);
    }

    /** Contenido propio de cada panel, dibujado sobre los widgets y con la misma animación. */
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}

    /** Capa por encima del contenido (objetos que vuelan, avisos propios de la pantalla). */
    void renderOverlay(GuiGraphics graphics) {}

    /** Escenario de skin arrastrable de la pantalla, o null. */
    SkinStage stage() { return null; }

    /** Zona del escenario {x1, y1, x2, y2} en coordenadas del panel. */
    int[] stageArea() { return null; }

    /** Clic (sin arrastre) sobre el escenario. */
    void stageClicked() {}

    boolean stageAlternateClicked() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closingAt != 0) return true;
        if (event.button() == 0 && clickRail(event.x(), event.y())) return true;
        var local = localMouse(event);
        SkinStage stage = stage();
        int[] area = stageArea();
        if (event.button() == 1 && stage != null && area != null
                && local.x() >= area[0] && local.x() < area[2]
                && local.y() >= area[1] && local.y() < area[3] && stageAlternateClicked()) return true;
        if (event.button() == 0 && stage != null && area != null
                && stage.press(local.x(), local.y(), area[0], area[1], area[2], area[3])) {
            return true;
        }
        return super.mouseClicked(local, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        SkinStage stage = stage();
        if (event.button() == 0 && stage != null && (stage.dragging() || stageArea() != null)) {
            boolean wasPressed = stage.dragging();
            if (stage.release() && !wasPressed) {
                UiSound.click();
                stageClicked();
                return true;
            }
            if (wasPressed) return true;
        }
        return super.mouseReleased(localMouse(event));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        var local = localMouse(event);
        SkinStage stage = stage();
        if (stage != null) stage.drag(local.x());
        if (stage != null && stage.dragging() && UiKit.motion(minecraft) > 0f && Math.abs(deltaX) > 1.5) {
            UI_FX.emit(UiParticles.Kind.DUST, (float) local.x(), (float) local.y(), UiKit.mix(accent(), 0xFFFFFFFF, .4f),
                    1, 4f, UiKit.motion(minecraft));
        }
        if (stage != null && stage.dragging()) return true;
        return super.mouseDragged(local, deltaX / panelScale, deltaY / panelScale);
    }

    private long wheelAt;

    /** Pantallas con páginas: la rueda del ratón y Re Pág / Av Pág pasan de página. */
    boolean paged() { return false; }

    /** Pasa a la página siguiente ({@code direction} = 1) o a la anterior (−1). */
    void wheelPage(int direction) {}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (paged() && closingAt == 0 && scrollY != 0 && mouseX >= railWidth) {
            long now = System.nanoTime();
            // Un paso por gesto: los touchpads envían muchos eventos pequeños seguidos.
            if (now - wheelAt >= 160_000_000L) {
                wheelAt = now;
                wheelPage(scrollY < 0 ? 1 : -1);
            }
            return true;
        }
        return super.mouseScrolled(panelX(mouseX), panelY(mouseY), scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (paged() && closingAt == 0
                && (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP)) {
            wheelPage(key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1);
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
        if (!returningToPanel && closingAt == 0 && UiKit.motion(minecraft) > 0f) {
            // Salida animada: el panel se encoge y baja, el fondo se desvanece; luego se cierra de verdad.
            closingAt = System.nanoTime();
            UiSound.swoosh(false);
            return;
        }
        if (closingAt != 0 && !returningToPanel && closing() < 1f) return;
        nextDirection = returningToPanel ? -1 : 1;
        if (!returningToPanel) lastPanelFrame = 0;
        minecraft.setScreen(parent);
    }

    private long closingAt;

    private static final float CLOSE_SECONDS = .22f;

    /** Progreso 0 → 1 de la salida animada (0 si no se está cerrando). */
    private float closing() {
        return closingAt == 0 ? 0f : Math.min(1f, (System.nanoTime() - closingAt) / (CLOSE_SECONDS * 1_000_000_000f));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    final class Card extends Button {
        private final ItemStack icon;
        private final int accent;
        private final Supplier<String> description;
        private final Hover hover = new Hover();
        private final Touch touch = new Touch();
        private Supplier<Progress> progress;
        private boolean hero;
        private boolean confirming;
        private final int order = nextReveal();
        private final UiKit.Spring barSpring = new UiKit.Spring();

        Card(String label, Supplier<String> description, Item icon, int accent, Runnable action,
                int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(label), button -> action.run(), DEFAULT_NARRATION);
            this.icon = new ItemStack(icon);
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
        private String emblem;
        private String hdIcon;

        /** Usa un icono HD de la interfaz (textures/gui/icons) en lugar del ítem de Minecraft. */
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
        protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            int right = x + getWidth();
            int bottom = y + getHeight();
            float h = hover.update(active && isHoveredOrFocused());
            float cardMotion = UiKit.motion(minecraft);
            float enabledBlend = hover.availability(active, cardMotion);
            int tint = UiKit.mix(0xFF55565C, accent, enabledBlend);
            boolean small = getHeight() < 22 || getWidth() < 79;
            if (hover.entered(active && isHovered())) {
                UiSound.hover();
                UI_FX.glint(x + (small ? 12 : 19), y + getHeight() / 2f, tint, UiKit.motion(minecraft));
            }
            graphics.pose().pushMatrix();
            enter(graphics, order, x, y, right, bottom, 5, tint);
            if (h > .01f) {
                UiKit.glowEllipse(graphics, (x + right) / 2f, bottom + 3, getWidth() * .55f, 8f,
                        UiKit.alpha(0xFF000000, .5f * h * cardMotion));
                UiKit.glow(graphics, (x + right) / 2f, bottom - 2, getWidth() * .45f, UiKit.alpha(tint, .22f * h));
            }
            graphics.pose().translate(0, -2f * h * cardMotion);
            if (getWidth() >= 90 && getHeight() >= 24 && h > .01f && cardMotion > 0f) {
                float cx = (x + right) / 2f;
                float cy = (y + bottom) / 2f;
                float bias = Math.clamp((mouseY - cy) / Math.max(1f, getHeight() / 2f), -1f, 1f);
                graphics.pose().translate(cx, cy);
                graphics.pose().rotate(bias * .026f * h * cardMotion);
                graphics.pose().translate(-cx, -cy);
            }
            UiKit.scaleAround(graphics, (x + right) / 2f, (y + bottom) / 2f,
                    hover.press(active && isHovered(), cardMotion));
            boolean showcase = hero && getHeight() >= 44 && getWidth() >= 154;
            float base = hero ? .30f : .10f;
            UiKit.framed(graphics, x, y, right, bottom, showcase ? 9 : 5,
                    UiKit.mix(UiKit.mix(UiKit.OUTLINE, tint, base + .15f), tint, h * .75f),
                    UiKit.mix(UiKit.BUTTON_LIGHT, tint, (hero ? .13f : .05f) + .09f * h),
                    UiKit.mix(UiKit.BUTTON, tint, (hero ? .05f : .01f) + .04f * h));
            if (showcase) {
                int cx = right - Math.min(51, getWidth() / 4);
                int cy = y + getHeight() / 2;
                graphics.enableScissor(cx - 33, y + 2, right - 6, bottom - 2);
                UiKit.glowEllipse(graphics, cx, cy, 44f, getHeight() * .64f, UiKit.alpha(tint, .26f + .20f * h));
                float radius = Math.min(24f, getHeight() * .36f);
                UiKit.ring(graphics, cx, cy, radius, 1f, UiKit.alpha(tint, .23f));
                UiKit.ring(graphics, cx, cy, radius + 6f, 1f, UiKit.alpha(tint, .11f));
                graphics.pose().pushMatrix();
                graphics.pose().translate(cx, cy - h * 2f * cardMotion);
                graphics.pose().rotate(-.23f + .13f * h * cardMotion);
                float size = Math.min(2.6f, getHeight() / 19f);
                graphics.pose().scale(size, size);
                graphics.renderItem(icon, -8, -8);
                graphics.pose().popMatrix();
                graphics.disableScissor();
            }
            touch.track(mouseX, mouseY);
            touch.render(graphics, x, y, right, bottom, h, tint);
            if (cardMotion > 0f && isHovered() && getWidth() >= 90 && getHeight() >= 24) {
                graphics.enableScissor(x + 2, y + 2, right - 2, bottom - 2);
                float shineX = Math.clamp(mouseX, x + 4, right - 4);
                UiKit.glowEllipse(graphics, shineX, y + 2, 31f, 11f,
                        UiKit.alpha(UiKit.mix(tint, 0xFFFFFFFF, .55f), .19f * h * cardMotion));
                graphics.disableScissor();
            }
            if (cardMotion > 0f && (h > .02f || hero)) {
                UiKit.borderRunner(graphics, x, y, right, bottom, seconds() * .35f + order * .17f,
                        UiKit.mix(tint, 0xFFFFFFFF, .45f), hero ? .35f + .55f * h : .9f * h, 30);
            }
            int centerY = y + getHeight() / 2;
            float idle = (float) Math.sin(seconds() * 1.7f + order * .9f) * .9f * cardMotion;
            boolean compact = getHeight() < 22 || getWidth() < 79;
            if (!compact) {
                UiKit.round(graphics, x + 2, y + 5, x + 4, bottom - 5, 1, UiKit.alpha(tint, (hero ? .85f : .45f) + .5f * h));
            }
            int iconX = x + (compact ? 12 : 19);
            float iconScale = compact ? .75f : hero && getHeight() >= 34 ? 1.3f : 1f;
            if (!showcase && hdIcon != null) {
                float side = compact ? 15f : (hero && getHeight() >= 34 ? 28f : 24f);
                if (!compact) {
                    float half = side / 2f + 1f;
                    UiKit.framed(graphics, Math.round(iconX - half), Math.round(centerY - half),
                            Math.round(iconX + half), Math.round(centerY + half), 6,
                            UiKit.mix(UiKit.WELL_EDGE, tint, .30f + .45f * h),
                            UiKit.mix(UiKit.WELL, tint, .12f + .08f * h), UiKit.mix(UiKit.PANEL_SHADE, tint, .04f));
                }
                float icon = (compact ? side : side - 4f) * (1f + .08f * h * UiKit.motion(minecraft));
                UiIcon.draw(graphics, hdIcon, iconX - icon / 2f, centerY - icon / 2f + idle, icon, active ? 1f : .45f);
            } else if (!showcase && emblem != null) {
                // Emblema propio: la placa ya trae fondo y borde, así que sustituye a la casilla y al ítem.
                float side = compact ? 14f : (hero && getHeight() >= 34 ? 28f : 24f);
                graphics.pose().pushMatrix();
                UiKit.scaleAround(graphics, iconX, centerY, 1f + .08f * h * UiKit.motion(minecraft));
                ModeEmblem.draw(graphics, emblem, iconX - side / 2f, centerY - side / 2f + idle, side, 1f,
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
                graphics.renderItem(icon, iconX - 8, centerY - 8);
                graphics.pose().popMatrix();
            }
            int textX = showcase ? x + 14 : iconX + (compact ? 11 : hero && getHeight() >= 34 ? 20 : 17);
            boolean arrow = !compact && getWidth() >= 120;
            int tier = badge == null || compact || getWidth() < 150 ? -1 : badge.get();
            float badgeSize = Math.min(24f, getHeight() - 8f);
            int badgeX = right - (arrow ? 16 : 6) - Math.round(badgeSize);
            if (tier >= 0) {
                RankBadge.draw(graphics, tier, badgeX, centerY - badgeSize / 2f, badgeSize, seconds(), order, true);
                if (badgeTooltip != null && mouseX >= badgeX && mouseX < badgeX + badgeSize
                        && mouseY >= centerY - badgeSize / 2f && mouseY < centerY + badgeSize / 2f) {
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
            if (isHovered() && cardMotion > 0f && titleWidth >= 24 && overflow > 4) {
                float age = (System.nanoTime() - hover.since()) / 1_000_000_000f;
                float travel = Math.max(1f, overflow / 27f);
                float cursor = (age % (2f * travel + 1.2f)) - .6f;
                int shift = Math.round(overflow * Math.clamp(1f - Math.abs(cursor / travel - 1f), 0f, 1f));
                graphics.enableScissor(textX, titleY - 1, textX + titleWidth, titleY + 10);
                graphics.drawString(font, UiKit.text(label), textX - shift, titleY, titleTint, false);
                graphics.disableScissor();
            } else {
                UiKit.fittedText(graphics, font, label, textX, titleY, titleWidth, titleTint, false);
            }
            graphics.pose().popMatrix();
            if (showDescription) {
                UiKit.fittedText(graphics, font, description.get(), textX, centerY + 2 - lift,
                        textWidth, UiKit.mix(UiKit.TEXT_MUTED, UiKit.TEXT_DARK, h), false);
            }
            if (bar != null) {
                float shownBar = barSpring.update(bar.value(), UiKit.motion(minecraft));
                int barEnd = tier >= 0 ? badgeX - 4 : right - (arrow ? 16 : 8);
                UiKit.progress(graphics, textX, bottom - 7, barEnd, shownBar, bar.color());
                float speed = Math.abs(barSpring.velocity());
                if (speed > .05f) {
                    float tipX = textX + (barEnd - textX) * Math.clamp(shownBar, 0f, 1f);
                    UiKit.glow(graphics, tipX, bottom - 5.5f, 6f, UiKit.alpha(bar.color(), Math.min(.6f, speed * .4f)));
                }
            }
            if (arrow) {
                float shown = hero ? .55f + .45f * h : h;
                if (shown > .02f) {
                    int nudge = Math.round(3 * h * UiKit.motion(minecraft));
                    graphics.drawString(font, UiKit.text("›"), right - 12 + nudge - 3, centerY - 4,
                            UiKit.alpha(UiKit.mix(UiKit.TEXT_MUTED, tint, .7f), shown), false);
                }
            }
            graphics.pose().popMatrix();
        }
    }
}
