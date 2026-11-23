package net.pvpduelos.client.hud;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

/**
 * Notificaciones propias (invitaciones y retos) que entran deslizándose arriba a la derecha, con sonido,
 * estela de movimiento y una barra de tiempo. Mientras el jugador está en un duelo no se muestran ni
 * envejecen: esperan a que termine.
 */
public final class Notices {
    /**
     * {@code life} son los segundos que se muestra: 6 por defecto. Los retos e invitaciones duran lo que dura la
     * oferta y su texto lleva la cuenta atrás.
     */
    public record Notice(String title, String body, int accent, String emblem, ItemStack item, String hint, float life) {
      public   Notice(String title, String body, int accent, String emblem, ItemStack item, String hint) {
            this(title, body, accent, emblem, item, hint, DEFAULT_LIFE);
        }

        boolean countdown() {
            return life > DEFAULT_LIFE;
        }
    }

    private static final class Live {
        private final Notice notice;
        private long shownAt;
        float slot = -1f;

        Live(Notice notice) {
            this.notice = notice;
        }
    }

    private static final float DEFAULT_LIFE = 6f;
    private static final int WIDTH = 176;
    private static final int HEIGHT = 36;
    private static final int GAP = 5;

    private final List<Live> queue = new ArrayList<>();
    private long lastFrame = System.nanoTime();

    public void push(Notice notice) {
        if (!ClientSettings.notices()) return;
        queue.removeIf(live -> live.notice.title().equals(notice.title()) && live.notice.body().equals(notice.body()));
        queue.add(new Live(notice));
        while (queue.size() > 5) queue.removeFirst();
    }

    public void clear() {
        queue.clear();
    }

    /** Retira (deslizándolo fuera) el aviso cuyo título empieza por {@code prefix}: la oferta ya no existe. */
    public void dismiss(String prefix) {
        long now = System.nanoTime();
        for (Live live : queue) {
            if (!live.notice.title().startsWith(prefix) || live.shownAt == 0) continue;
            float age = (now - live.shownAt) / 1_000_000_000f;
            float target = live.notice.life() - .38f;
            if (age < target) live.shownAt = now - (long) (target * 1_000_000_000L);
        }
    }

    /** Dibuja las notificaciones; con {@code blocked} (en duelo) no se dibujan ni avanza su tiempo. */
    public void render(GuiGraphics g, boolean blocked) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        if (queue.isEmpty()) return;
        if (blocked) {
            for (Live live : queue) if (live.shownAt != 0) live.shownAt += (long) (dt * 1_000_000_000L);
            return;
        }
        var client = Minecraft.getInstance();
        float motion = UiKit.motion(client);
        int screenWidth = g.guiWidth();
        int width = Math.min(WIDTH, screenWidth - 16);
        if (width < 100) return;
        int visible = 0;
        for (int i = 0; i < queue.size() && visible < 3; i++) {
            Live live = queue.get(i);
            if (live.shownAt == 0) {
                live.shownAt = now;
                UiSound.notifyIn();
            }
            float age = (now - live.shownAt) / 1_000_000_000f;
            float life = live.notice.life();
            if (age >= life) {
                queue.remove(i--);
                continue;
            }
            float target = visible;
            live.slot = live.slot < 0 || motion <= 0f ? target : live.slot + (target - live.slot) * (1f - (float) Math.exp(-12f * dt));
            visible++;
            float enter = motion > 0f ? UiKit.spring(age * 1.15f) : 1f;
            float leave = motion > 0f ? UiKit.ease((age - (life - .38f)) / .38f) : 0f;
            float travel = (1f - enter) + leave;
            if (leave >= 1f) continue;
            float offset = travel * (width + 18) * motion;
            int x = Math.round(screenWidth - width - 8 + offset);
            int y = Math.round(8 + live.slot * (HEIGHT + GAP));
            drawNotice(g, client, live.notice, x, y, width, travel, age, motion);
        }
    }

    private static void drawNotice(GuiGraphics g, Minecraft client, Notice n, int x, int y, int width, float travel,
            float age, float motion) {
        int right = x + width;
        int bottom = y + HEIGHT;
        int accent = n.accent();
        if (travel > .03f && motion > 0f) {
            for (int k = 2; k >= 1; k--) {
                int gx = Math.round(k * 10f * Math.min(1f, travel * 2f));
                UiKit.round(g, x + gx, y, right + gx, bottom, 7, UiKit.alpha(accent, .14f / k));
            }
        }
        UiKit.softShadow(g, x, y, right, bottom, .6f);
        UiKit.shadow(g, x, y, right, bottom, 7);
        UiKit.framed(g, x, y, right, bottom, 7, UiKit.mix(UiKit.OUTLINE, accent, .55f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, .12f), UiKit.PANEL);
        UiKit.grain(g, x + 2, y + 2, right - 2, bottom - 2, .035f);
        UiKit.rimLight(g, x + 8, right - 6, y + 1, UiKit.mix(0xFFFFFFFF, accent, .3f), .22f);
        UiKit.round(g, x + 2, y + 5, x + 4, bottom - 5, 1, accent);
        if (age < .7f && motion > 0f) {
            float sweep = age / .7f;
            float light = UiKit.lightPulse(sweep, motion);
            g.enableScissor(x + 1, y + 1, right - 1, bottom - 1);
            UiKit.glowEllipse(g, x - 20 + (width + 40) * UiKit.ease(sweep), y + HEIGHT / 2f, 16f, HEIGHT * .8f,
                    UiKit.alpha(UiKit.mix(0xFFFFFFFF, accent, .4f), .24f * light));
            g.disableScissor();
        }
        int iconX = x + 9;
        int iconY = y + (HEIGHT - 22) / 2 - 1;
        float pop = 1f - .45f * (1f - UiKit.spring(Math.max(0f, age - .1f))) * motion;
        if (motion > 0f && age < .9f) {
            UiKit.glow(g, iconX + 11f, iconY + 11f, 22f, UiKit.alpha(accent, .3f * (1f - age / .9f)));
        }
        g.pose().pushMatrix();
        UiKit.scaleAround(g, iconX + 11f, iconY + 11f, pop);
        if (n.emblem() != null && ModeEmblem.has(n.emblem())) {
            ModeEmblem.draw(g, n.emblem(), iconX, iconY, 22);
        } else if (n.item() != null) {
            UiKit.framed(g, iconX, iconY, iconX + 22, iconY + 22, 5, UiKit.mix(UiKit.WELL_EDGE, accent, .5f),
                    UiKit.mix(UiKit.WELL, accent, .18f), UiKit.PANEL_SHADE);
            g.renderItem(n.item(), iconX + 3, iconY + 3);
        }
        g.pose().popMatrix();
        var font = client.font;
        int textX = iconX + 28;
        int textWidth = right - textX - 7;
        var hint = n.hint() == null || n.hint().isEmpty() ? null : UiKit.text(n.hint());
        int hintWidth = hint == null ? 0 : font.width(hint);
        boolean showHint = hint != null && hintWidth < textWidth - 40;
        int titleWidth = showHint ? textWidth - hintWidth - 11 : textWidth;
        UiKit.fittedText(g, font, n.title(), textX, y + 6, titleWidth, UiKit.mix(UiKit.TEXT_DARK, accent, .45f), false);
        String body = n.body();
        if (n.countdown()) body += "  ·  " + (int) Math.ceil(Math.max(0f, n.life() - age)) + " s";
        UiKit.fittedText(g, font, body, textX, y + 18, textWidth, UiKit.TEXT_MUTED, false);
        if (showHint) {
            UiKit.framed(g, right - hintWidth - 13, y + 4, right - 5, y + 15, 4,
                    UiKit.mix(UiKit.WELL_EDGE, accent, .4f), UiKit.WELL, UiKit.PANEL_SHADE);
            g.drawString(font, hint, right - hintWidth - 9, y + 6, UiKit.alpha(UiKit.TEXT_DARK, .85f), false);
        }
        float left = Math.clamp(1f - age / n.life(), 0f, 1f);
        // Los últimos 5 s de una oferta, la barra late para avisar de que se acaba.
        if (n.countdown() && n.life() - age < 5f) {
            float warning = .65f + .22f * (float) Math.sin(age * 7f) * motion;
            accent = UiKit.mix(accent, 0xFFFF6A5A, warning);
        }
        int barRight = x + 8 + Math.round((width - 16) * left);
        g.fill(x + 8, bottom - 3, right - 8, bottom - 2, UiKit.alpha(UiKit.WELL_EDGE, .8f));
        if (barRight > x + 8) {
            g.fill(x + 8, bottom - 3, barRight, bottom - 2, UiKit.alpha(accent, .9f));
            if (motion > 0f) UiKit.glow(g, barRight, bottom - 2.5f, 7f, UiKit.alpha(accent, .4f));
        }
    }
}
