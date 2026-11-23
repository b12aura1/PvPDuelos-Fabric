package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.Session.ObservableMatch;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

final class ObserveScreen extends DuelPanel {
    private boolean liveHealthAvailable;
    private long seenListAt;
    private final List<Button> slots = new ArrayList<>();
    private final List<Touch> touches = new ArrayList<>();
    private int page;
    private long requestedAt;

    ObserveScreen(Screen parent) {
        super("Observar duelos", "Partidas Unranked en curso", parent);
    }

    @Override
    protected void init() {
        int count = Math.clamp((height - 112) / CARD_STEP, 1, 4);
        // Altura mínima para que el estado vacío ilustrado quepa sin tapar los botones.
        layout(420, Math.max(108 + CARD_STEP * count, Math.min(height - 8, 178)));
        slots.clear();
        touches.clear();
        for (int i = 0; i < count; i++) {
            int index = i;
            Touch touch = new Touch();
            touches.add(touch);
            // Tarjeta pulsable; el dibujo lo hace renderCard.
            var button = addRenderableWidget(new Button(left + 12, top + 45 + i * CARD_STEP, panelWidth - 24, CARD_STEP - 4,
                    Component.literal("Observar"), b -> observe(index), Supplier::get) {
                @Override
                public void playDownSound(SoundManager sounds) {
                    touch.press();
                    UiSound.click();
                }

                @Override
                protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}
            });
            button.visible = false;
            slots.add(button);
        }
        int width = (panelWidth - 36) / 3;
        int nav = top + panelHeight - 47;
        action("Anterior", () -> movePage(-1), left + 12, nav, width);
        action("Actualizar", this::refresh, left + 18 + width, nav, width);
        action("Siguiente", () -> movePage(1), left + 24 + width * 2, nav, width);
        int half = (panelWidth - 30) / 2;
        action("Atrás", this::onClose, left + 12, nav + 22, half);
        action("Dejar de observar", () -> send("observar salir"), left + 18 + half, nav + 22, half);
        refresh();
    }

    private static final int CARD_STEP = 34;

    private static Mode modeNamed(String value) {
        for (Mode mode : Mode.ALL) {
            if (mode.name().equalsIgnoreCase(value) || mode.command().equalsIgnoreCase(value)) return mode;
        }
        return null;
    }

    /** Tarjeta de duelo en curso: emblema, caras y nombres enfrentados, «EN VIVO» y el color del modo. */
    private void renderCard(GuiGraphics g, ObservableMatch match, Button slot, int order, int mouseX, int mouseY) {
        int x = slot.getX();
        int y = slot.getY();
        int right = x + slot.getWidth();
        int bottom = y + slot.getHeight();
        Mode mode = modeNamed(match.mode());
        int accent = mode == null ? 0xFF79D3EA : mode.accent();
        boolean over = slot.isHovered();
        float motion = UiKit.motion(minecraft);
        float appear = rowEnter(order);
        float time = seconds();
        g.pose().pushMatrix();
        g.pose().translate(rowSlide(order), over ? -1f * motion : 0f);
        if (over) UiKit.glow(g, (x + right) / 2f, (y + bottom) / 2f, (right - x) * .5f, UiKit.alpha(accent, .18f));
        UiKit.framed(g, x, y, right, bottom, 6, UiKit.mix(UiKit.OUTLINE, accent, over ? .7f : .35f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, over ? .14f : .08f), UiKit.PANEL_SHADE);
        UiKit.sheen(g, x + 1, y + 1, right - 1, (y + bottom) / 2, 5, accent, over ? .14f : .07f);
        Touch touch = touches.get(order);
        touch.track(mouseX, mouseY);
        touch.render(g, x, y, right, bottom, over ? 1f : 0f, accent);
        int h = bottom - y;
        if (mode != null) ModeEmblem.draw(g, mode.command(), x + 5, y + (h - 20) / 2f, 20);
        float beat = motion > 0f ? .55f + .45f * (float) Math.sin(time * 4f) : 1f;
        int liveX = x + 30;
        UiKit.glow(g, liveX + 2, y + 8, 5f, UiKit.alpha(0xFFFF4A4A, .5f * beat));
        UiKit.round(g, liveX, y + 6, liveX + 4, y + 10, 2, UiKit.alpha(0xFFFF5A5A, beat));
        String tag = (mode == null ? match.mode() : mode.name()).toUpperCase(Locale.ROOT)
                + (match.teams() ? " · EQUIPOS" : "") + "  ·  EN VIVO";
        UiKit.fittedText(g, font, tag, liveX + 7, y + 4, right - liveX - 70, UiKit.mix(UiKit.TEXT_MUTED, accent, .3f), false);
        int center = (x + 30 + right - 72) / 2;
        int nameY = bottom - 13;
        int side = (right - 72 - (x + 30)) / 2 - 14;
        drawFighter(g, match.first(), center - 12, nameY, side, true);
        drawFighter(g, match.second(), center + 12, nameY, side, false);
        UiKit.framed(g, center - 9, nameY - 2, center + 9, nameY + 9, 3, accent, UiKit.mix(UiKit.WELL, accent, .3f), UiKit.PANEL_SHADE);
        UiKit.fittedText(g, font, "VS", center, nameY, 16, 0xFFFFFFFF, true);
        if (side >= 26 && System.nanoTime() - Session.observableReceivedAt < 8_000_000_000L) {
            healthBar(g, center - 13 - side, center - 13, bottom - 3, match.firstHealth(), 0xFFF0A196);
            healthBar(g, center + 13, center + 13 + side, bottom - 3, match.secondHealth(), 0xFF9FCBFA);
        }
        String cta = "Observar ›";
        int ctaWidth = UiKit.width(font, cta) + 10;
        int ctaX = right - ctaWidth - 6;
        UiKit.framed(g, ctaX, y + (h - 14) / 2, right - 6, y + (h - 14) / 2 + 14, 4,
                over ? accent : UiKit.mix(UiKit.WELL_EDGE, accent, .3f), UiKit.mix(UiKit.WELL, accent, over ? .3f : .08f), UiKit.PANEL_SHADE);
        UiKit.fittedText(g, font, cta, ctaX + ctaWidth / 2, y + (h - 14) / 2 + 3, ctaWidth - 4,
                over ? 0xFFFFFFFF : UiKit.TEXT_DARK, true);
        g.pose().popMatrix();
    }

    private static void healthBar(GuiGraphics graphics, int x, int right, int y, float health, int color) {
        if (health < 0f || right <= x) return;
        UiKit.round(graphics, x, y, right, y + 2, 1, UiKit.WELL_EDGE);
        int fill = Math.round((right - x) * health);
        if (fill > 0) UiKit.round(graphics, x, y, x + fill, y + 2, 1, color);
    }

    /** Cara (si está conectado) y nombre de un jugador; {@code leftSide} lo alinea hacia el «VS». */
    private void drawFighter(GuiGraphics g, String name, int edge, int y, int width, boolean leftSide) {
        var info = Players.playerInfo(name);
        int face = 9;
        int textWidth = Math.max(0, width - (info != null ? face + 3 : 0));
        int nameWidth = Math.min(textWidth, UiKit.width(font, name));
        if (leftSide) {
            int textX = edge - nameWidth;
            UiKit.fittedText(g, font, name, textX, y, textWidth, UiKit.TEXT_DARK, false);
            if (info != null) PlayerFaceRenderer.draw(g, info.getSkin(), textX - face - 3, y - 1, face);
        } else {
            int faceX = edge;
            int textX = info != null ? faceX + face + 3 : faceX;
            if (info != null) PlayerFaceRenderer.draw(g, info.getSkin(), faceX, y - 1, face);
            UiKit.fittedText(g, font, name, textX, y, textWidth, UiKit.TEXT_DARK, false);
        }
    }

    private void refresh() {
        page = 0;
        Session.observableMatches = null;
        requestedAt = System.nanoTime();
        request("pvpduelos observables");
    }

    private void movePage(int direction) {
        if (Session.observableMatches == null || Session.observableMatches.isEmpty()) return;
        int target = Math.clamp(page + direction, 0, (Session.observableMatches.size() - 1) / slots.size());
        if (target != page) pageTurned(direction);
        else pageEdge(direction);
        page = target;
    }

    @Override
    boolean paged() { return true; }

    @Override
    void wheelPage(int direction) {
        movePage(direction);
    }

    private void observe(int slot) {
        int index = page * slots.size() + slot;
        if (Session.observableMatches == null || index >= Session.observableMatches.size()) return;
        var match = Session.observableMatches.get(index);
        send("observar " + match.first() + " " + match.id());
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        if (Session.observableMatches != null) {
            if (seenListAt != Session.observableReceivedAt) {
                seenListAt = Session.observableReceivedAt;
                for (var match : Session.observableMatches) {
                    liveHealthAvailable |= match.firstHealth() >= 0f || match.secondHealth() >= 0f;
                }
            }
            page = Math.min(page, Math.max(0, (Session.observableMatches.size() - 1) / Math.max(1, slots.size())));
        }
        if (liveHealthAvailable && now - requestedAt >= 4_000_000_000L) {
            requestedAt = now;
            request("pvpduelos observables");
        }
        for (int i = 0; i < slots.size(); i++) {
            int index = page * slots.size() + i;
            Button slot = slots.get(i);
            slot.visible = Session.observableMatches != null && index < Session.observableMatches.size();
            if (!slot.visible) continue;
            renderCard(graphics, Session.observableMatches.get(index), slot, i, mouseX, mouseY);
        }
        if (Session.observableMatches == null || Session.observableMatches.isEmpty()) {
            boolean loading = Session.observableMatches == null && System.nanoTime() - requestedAt < 3_000_000_000L;
            if (loading) {
                skeleton(graphics, left + 12, top + 45, left + panelWidth - 12, CARD_STEP - 4, 4, Math.max(2, slots.size()));
                return;
            }
            String title = loading ? "Buscando duelos…" : Session.observableMatches == null
                    ? "El servidor no envió la lista" : "No hay duelos en curso";
            String hint = loading ? "" : Session.observableMatches == null
                    ? "Pulsa Actualizar para reintentar." : "Solo se pueden observar duelos Unranked. Pulsa Actualizar en un momento.";
            int space = top + panelHeight - 47 - (top + 42);
            emptyState(graphics, left + panelWidth / 2, top + 42 + Math.max(0, (space - 64) / 2), "observe",
                    title, hint, 0xFF79D3EA);
        }
    }
}
