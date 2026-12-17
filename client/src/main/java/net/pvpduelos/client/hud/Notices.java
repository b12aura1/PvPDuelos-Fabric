package net.pvpduelos.client.hud;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.HudBanner;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

/**
 * Invitaciones y retos del mod, con sonido y una barra de tiempo. Durante un duelo esperan a que termine.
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
    private static final int HEIGHT = 46;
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
        queue.removeIf(live -> live.shownAt == 0 && live.notice.title().startsWith(prefix));
        for (Live live : queue) {
            if (!live.notice.title().startsWith(prefix) || live.shownAt == 0) continue;
            float age = (now - live.shownAt) / 1_000_000_000f;
            float target = live.notice.life() - .38f;
            if (age < target) live.shownAt = now - (long) (target * 1_000_000_000L);
        }
    }

    /** Dibuja las notificaciones; con {@code blocked} (en duelo) no se dibujan ni avanza su tiempo. */
    public void render(GuiGraphicsExtractor g, boolean blocked, boolean queueVisible) {
        long now = System.nanoTime();
        long elapsed = now - lastFrame;
        float dt = Math.min(.05f, elapsed / 1_000_000_000f);
        lastFrame = now;
        if (queue.isEmpty()) return;
        if (blocked) {
            for (Live live : queue) if (live.shownAt != 0) live.shownAt += elapsed;
            return;
        }
        var client = Minecraft.getInstance();
        float motion = UiKit.motion(client);
        int screenWidth = g.guiWidth();
        int width = Math.min(WIDTH, screenWidth - 16);
        if (width < 86) return;
        int visible = 0;
        int anchorY = queueVisible ? 61 : 8;
        int capacity = Math.clamp((g.guiHeight() - anchorY - 3) / (HEIGHT + GAP), 0, 3);
        for (int i = 0; i < queue.size() && visible < capacity; i++) {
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
            int y = Math.round(anchorY + live.slot * (HEIGHT + GAP));
            drawNotice(g, client, live.notice, x, y, width, age, motion);
        }
    }

    private static void drawNotice(GuiGraphicsExtractor g, Minecraft client, Notice n, int x, int y, int width,
            float age, float motion) {
        int right = x + width;
        int bottom = y + HEIGHT;
        int accent = n.accent();
        HudBanner.frame(g, x, y, right, bottom, accent, age / .60f, motion, -1);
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
            g.item(n.item(), iconX + 3, iconY + 3);
        }
        g.pose().popMatrix();
        var font = client.font;
        int textX = iconX + 28;
        int textWidth = right - textX - 7;
        UiKit.fittedText(g, font, n.title(), textX, y + 6, textWidth, UiKit.mix(UiKit.TEXT_DARK, accent, .45f), false);
        String body = n.body();
        if (n.countdown()) body += "  ·  " + (int) Math.ceil(Math.max(0f, n.life() - age)) + " s";
        UiKit.fittedText(g, font, body, textX, y + 18, textWidth, UiKit.TEXT_MUTED, false);
        if (n.hint() != null && !n.hint().isBlank()) {
            UiKit.fittedText(g, font, n.hint(), textX, body.isBlank() ? y + 18 : y + 30,
                    textWidth, UiKit.mix(UiKit.TEXT_MUTED, accent, .68f), false);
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
