package net.pvpduelos.client.hud;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.UiKit;

/** Firma breve del modo que se dibuja justo antes de la pantalla VS. */
public final class MatchTransition {
    static final float IMPACT = .42f;

    private final String mode;
    private final ItemStack icon;
    private final int accent;

    private record Flight(float x, float y, float angle, float size) {}

    MatchTransition(String mode, ItemStack icon, int accent) {
        this.mode = mode;
        this.icon = icon;
        this.accent = accent;
    }

    void render(GuiGraphics g, float progress, float motion) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        float p = Math.clamp(progress, 0f, 1f);
        float fade = 1f - UiKit.ease((p - .53f) / .47f);
        switch (mode) {
            case "crystal" -> crystalBurst(g, cx, cy, Math.min(w, h), p, motion, fade);
            case "mace" -> groundImpact(g, cx, cy + Math.round(Math.min(20, h / 9) * motion), Math.min(w, h), p, motion, fade);
            case "uhc" -> healingPulse(g, cx, cy, Math.min(w, h), p, motion, fade);
            case "axe" -> axeArc(g, cx, cy, Math.min(w, h) * .34f * motion, p, fade);
            case "spear" -> spearThrust(g, cx, cy, w, p, motion, fade);
            default -> swordCut(g, cx, cy, w, h, p, motion, fade);
        }

        if (p >= .86f || "crystal".equals(mode) && p >= IMPACT) return;
        Flight flight = flight(p, w, h, motion);
        drawTrail(g, flight, p, w, h, motion, fade);
        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(flight.x(), flight.y());
        g.pose().rotate(flight.angle());
        float scale = Math.min(5f, Math.max(2f, h / 48f)) * flight.size();
        g.pose().scale(scale, scale);
        g.renderItem(icon, -8, -8);
        g.pose().popMatrix();
    }

    private Flight flight(float p, int w, int h, float motion) {
        float approach = Math.clamp(p / IMPACT, 0f, 1f);
        float travel = switch (mode) {
            case "sword", "spear" -> approach * approach * approach * approach;
            case "mace", "axe" -> approach * approach * (2.35f * approach - 1.35f);
            default -> UiKit.ease(approach);
        };
        float offset = (1f - travel) * motion;
        float exit = Math.clamp((p - IMPACT) / (.86f - IMPACT), 0f, 1f);
        exit *= exit;
        float x = w / 2;
        float y = h / 2;
        float angle = 0f;
        switch (mode) {
            case "spear" -> {
                x += w * (exit * .75f * motion - offset * .62f);
                y += h * (.12f * offset - .14f * exit * motion);
                angle = -.26f * offset;
            }
            case "mace" -> {
                y += Math.min(20, h / 9) * motion + h * (exit * .57f * motion - offset * .62f);
                angle = -.75f * offset + .5f * exit * motion;
            }
            case "axe" -> {
                x -= w * exit * .68f * motion;
                angle = -1.9f * offset + 2.2f * exit * motion;
            }
            case "sword" -> {
                x += w * (.42f * offset - .76f * exit * motion);
                y += h * (-.12f * offset + .22f * exit * motion);
                angle = 1.2f * offset - 1.7f * exit * motion;
            }
            case "uhc" -> {
                y += h * (.29f * offset - exit * .73f * motion);
                angle = -.6f * offset + .28f * exit * motion;
            }
            case "crystal" -> {
                y += h * .23f * offset;
                angle = 2.3f * offset;
            }
            default -> { }
        }
        float size = (1f + .17f * motion * approach) * (1f - exit);
        return new Flight(x, y, angle, size);
    }

    private void drawTrail(GuiGraphics g, Flight head, float p, int w, int h, float motion, float fade) {
        if (motion <= 0f) return;
        int samples = ClientSettings.extraEffects() ? 6 : 3;
        for (int sample = 1; sample <= samples; sample++) {
            Flight tail = flight(Math.max(0f, p - sample * .135f / samples), w, h, motion);
            float dx = tail.x() - head.x();
            float dy = tail.y() - head.y();
            int length = Math.round((float) Math.hypot(dx, dy));
            if (length > 2) {
                g.pose().pushMatrix();
                g.pose().translate(head.x(), head.y());
                g.pose().rotate((float) Math.atan2(dy, dx));
                float weight = 1f - (sample - 1f) / samples;
                int halfWidth = Math.max(1, Math.round(5f * weight));
                float opacity = fade * motion * weight;
                g.fillGradient(0, -halfWidth, length, halfWidth, UiKit.alpha(accent, opacity * .22f),
                        UiKit.alpha(accent, opacity * .06f));
                g.fill(0, 0, length, 1, UiKit.alpha(accent, opacity * .45f));
                g.pose().popMatrix();
            }
            head = tail;
        }
    }

    private static void axeArc(GuiGraphics g, int x, int y, float radius, float p, float fade) {
        float turn = Math.clamp((p - .26f) / .34f, 0f, 1f);
        for (int i = 0; i < 20; i++) {
            float position = turn - i * .029f;
            if (position < 0f || radius < 4f) break;
            float angle = -2.64f + 3.68f * position;
            float opacity = fade * (1f - i / 20f) * UiKit.ease(turn / .24f);
            g.pose().pushMatrix();
            g.pose().translate(x + radius * (float) Math.cos(angle), y + radius * (float) Math.sin(angle));
            g.pose().rotate(angle);
            g.fill(-4, -3, 5, 3, UiKit.alpha(0xFFFFAD87, opacity * .34f));
            g.fill(-1, -3, 2, 3, UiKit.alpha(0xFFFFDCB7, opacity));
            g.pose().popMatrix();
        }
    }

    private static void groundImpact(GuiGraphics g, int x, int y, int extent, float p, float motion, float fade) {
        float age = Math.clamp((p - IMPACT) / (1f - IMPACT), 0f, 1f);
        if (age == 0f) return;
        float spread = UiKit.ease(age);
        float opacity = fade * (1f - age);
        int reach = Math.round(Math.min(134, extent * .65f) * spread * motion);
        int drift = Math.round(6f * spread);
        for (int side = -1; side <= 1; side += 2) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().rotate(side * .045f);
            int edge = side * reach;
            g.fill(Math.min(0, edge), -2, Math.max(0, edge), 1, UiKit.alpha(0xFFFFC788, opacity * .75f));
            g.pose().popMatrix();
            for (int i = 1; i <= 8; i++) {
                int px = x + side * reach * i / 9;
                float leap = 4f * age * (1f - age) * (8 + i % 4 * 5) * motion;
                int py = y + (i % 2 == 0 ? drift : -drift) - Math.round(leap);
                int size = 2 + i % 3;
                UiKit.round(g, px, py, px + size, py + size, 1, UiKit.alpha(0xFFE5BB80, opacity * .65f));
            }
        }
    }

    private void spearThrust(GuiGraphics g, int x, int y, int width, float p, float motion, float fade) {
        float thrust = Math.clamp((p - IMPACT + .24f) / .48f, 0f, 1f);
        if (thrust == 0f || thrust == 1f) return;
        float speed = thrust * thrust * (3f - 2f * thrust);
        int reach = Math.round(width * .63f * motion);
        int front = Math.round((2f * speed - 1f) * reach);
        int length = Math.round(reach * (.44f + .42f * speed));
        if (length < 2) return;
        float opacity = fade * (float) Math.sin(thrust * Math.PI);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate(-.21f);
        g.fillGradient(front - length, -6, front, 6, UiKit.alpha(accent, opacity * .09f),
                UiKit.alpha(accent, opacity * .34f));
        g.fill(front - length, -1, front, 1, UiKit.alpha(accent, opacity * .8f));
        if (length > 9) g.fill(front - length / 3, 5, front - 3, 6, UiKit.alpha(accent, opacity * .42f));
        UiKit.round(g, front - 6, -2, front + 5, 2, 2, UiKit.alpha(0xFFD5FFF4, opacity));
        g.pose().popMatrix();
    }

    private static void swordCut(GuiGraphics g, int cx, int cy, int width, int height,
            float progress, float motion, float fade) {
        int reach = (int) Math.ceil(Math.hypot(width, height));
        float split = UiKit.ease((progress - IMPACT) / .50f);
        int separation = Math.round(reach * .6f * split * motion);
        int edge = UiKit.alpha(0xFFF5DCA6, fade * split);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(-.21f);
        g.fillGradient(-reach, -reach, reach, -separation,
                UiKit.alpha(0xFA090A0E, fade), UiKit.alpha(0xFF1E191A, fade));
        g.fillGradient(-reach, separation, reach, reach,
                UiKit.alpha(0xFF18151A, fade), UiKit.alpha(0xFF090A0E, fade));
        if (separation > 0) {
            g.fill(-reach, -separation - 1, reach, -separation, edge);
            g.fill(-reach, separation, reach, separation + 1, edge);
            cutSplinters(g, width, height, progress, motion, fade);
        }
        g.pose().popMatrix();
        float slash = UiKit.ease((progress - IMPACT + .09f) / .17f);
        beam(g, cx, cy, reach * .59f, -.21f, 5, slash, fade * (1f - split), 0xFFFFE8BA);
    }

    private static void cutSplinters(GuiGraphics g, int width, int height, float progress, float motion, float fade) {
        for (int i = 0; i < 14; i++) {
            float age = Math.clamp((progress - IMPACT - (i % 4) * .014f) / .29f, 0f, 1f);
            if (age == 0f || age == 1f) continue;
            float travel = UiKit.ease(age) * motion;
            int side = i % 2 == 0 ? 1 : -1;
            float along = (i - 6.5f) * width / 16f;
            float away = side * travel * Math.min(height * .31f, 23 + i % 5 * 7);
            float alpha = Math.min(age * 8f, 1f) * (1f - age) * fade;
            int length = 2 + i % 4;
            g.pose().pushMatrix();
            g.pose().translate(along * (1f + .44f * travel), away);
            g.pose().rotate(side * travel * 1.25f);
            g.fill(-length, -1, length, 1, UiKit.alpha(0xFFFFE8BA, alpha));
            g.pose().popMatrix();
        }
    }

    private static void beam(GuiGraphics g, int x, int y, float radius, float angle, int thickness,
            float hit, float fade, int color) {
        int reach = Math.round(radius * hit);
        if (reach < 1) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate(angle);
        g.fill(-reach, -thickness, reach, thickness, UiKit.alpha(color, fade * .16f));
        g.fill(-reach, -1, reach, 1, UiKit.alpha(color, fade * .9f));
        g.pose().popMatrix();
    }

    private void crystalBurst(GuiGraphics g, int x, int y, int extent, float p, float motion, float fade) {
        if (p < IMPACT) {
            float charge = UiKit.ease((p - .12f) / (IMPACT - .12f));
            if (charge == 0f) return;
            float range = Math.min(75, extent * .35f) * (1f - .82f * charge) * motion;
            for (int i = 0; i < 12; i++) {
                double angle = i * Math.PI / 6 + charge * 1.7;
                int px = Math.round(x + (float) Math.cos(angle) * range);
                int py = Math.round(y + (float) Math.sin(angle) * range * .68f);
                UiKit.round(g, px - 1, py - 1, px + 2, py + 2, 1, UiKit.alpha(accent, charge * .65f));
            }
            return;
        }
        float progress = Math.clamp((p - IMPACT) / (1f - IMPACT), 0f, 1f);
        float spread = UiKit.ease(progress);
        float energy = fade * (1f - progress);
        int pulse = Math.round(Math.min(127, extent * .59f) * spread * motion);
        wave(g, x, y, pulse, energy, accent);
        for (int i = 0; i < 22; i++) {
            double angle = i * Math.PI / 11 + (i % 3 - 1) * .10;
            float range = Math.min(extent * .73f, 72 + i % 5 * 19) * spread * motion;
            float fall = 27f * progress * progress * motion;
            g.pose().pushMatrix();
            g.pose().translate(x + (float) Math.cos(angle) * range, y + (float) Math.sin(angle) * range * .85f + fall);
            g.pose().rotate((float) angle + spread * (i % 2 == 0 ? 2.5f : -2.5f));
            int length = 3 + i % 6;
            g.fill(-length, -2, length, 2, UiKit.alpha(accent, energy * .5f));
            g.fill(-length + 2, -1, length - 1, 1, UiKit.alpha(0xFFF2E9FF, energy));
            g.pose().popMatrix();
        }
    }

    private static void healingPulse(GuiGraphics g, int x, int y, int extent, float p, float motion, float fade) {
        float pulse = UiKit.ease((p - IMPACT + .06f) / .46f);
        wave(g, x, y + 7, Math.round(Math.min(91, extent * .44f) * pulse * motion),
                fade * (1f - pulse) * .82f, 0xFFF2B956);
        for (int i = 0; i < 9; i++) {
            float rise = Math.clamp((p - IMPACT - i % 3 * .036f) / .42f, 0f, 1f);
            if (rise <= 0f || rise >= 1f) continue;
            float eased = UiKit.ease(rise);
            int px = Math.round(x + (i - 4) * Math.min(17, extent * .074f) * motion);
            int py = Math.round(y + (16 - eased * Math.min(84, extent * .43f) + i % 2 * 8) * motion);
            int size = i % 3 == 0 ? 4 : 3;
            float opacity = fade * (float) Math.sin(Math.PI * rise);
            int color = UiKit.alpha(i % 2 == 0 ? 0xFFFFD881 : 0xFFFFF0C3, opacity);
            g.fill(px - size, py - 1, px + size + 1, py + 2, color);
            g.fill(px - 1, py - size, px + 2, py + size + 1, color);
        }
    }

    private static void wave(GuiGraphics g, int x, int y, int radius, float fade, int color) {
        if (radius < 2) return;
        for (int i = 0; i < 32; i++) {
            double angle = i * Math.PI / 16;
            int dx = (int) (Math.cos(angle) * radius);
            int dy = (int) (Math.sin(angle) * radius * .57);
            g.fill(x + dx, y + dy, x + dx + 3, y + dy + 2, UiKit.alpha(color, fade * .75f));
        }
    }
}
