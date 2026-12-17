package net.pvpduelos.client.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;

/** Firma breve del modo que se dibuja justo antes de la pantalla VS. */
public final class MatchTransition {
    static final float IMPACT = .42f;

    private final String mode;
    private final ItemStack icon;
    private final int accent;
    private final UiParticles particles = new UiParticles();

    private record Flight(float x, float y, float angle, float size) {}

    MatchTransition(String mode, ItemStack icon, int accent) {
        this.mode = animation(mode, icon);
        this.icon = icon;
        this.accent = accent;
    }

    private static String animation(String mode, ItemStack icon) {
        if (icon.is(Items.TNT_MINECART) || icon.is(Items.CROSSBOW)) return "cart";
        if (icon.is(Items.SPLASH_POTION) || icon.is(Items.POTION)) return "potion";
        if (icon.is(Items.SHIELD)) return "shield";
        return mode;
    }

    float impactPitch() {
        return switch (mode) {
            case "mace", "cart" -> .73f;
            case "axe", "shield" -> .85f;
            case "crystal", "potion" -> 1.23f;
            case "spear", "sword" -> 1.12f;
            default -> 1f;
        };
    }

    int impactY(int height, float motion) {
        int center = height / 2;
        return switch (mode) {
            case "mace" -> center + Math.round(Math.min(20, height / 9) * motion);
            case "uhc" -> center + Math.round(7f * motion);
            default -> center;
        };
    }

    float recoilX() {
        return switch (mode) {
            case "sword" -> -9f;
            case "spear", "cart" -> 9f;
            case "axe" -> 7f;
            case "shield" -> -4f;
            default -> 0f;
        };
    }

    float recoilY() {
        return switch (mode) {
            case "mace" -> 10f;
            case "uhc", "crystal", "potion" -> -6f;
            default -> 2f;
        };
    }

    void emitImpact(int width, int height, float motion) {
        int x = width / 2;
        float y = impactY(height, motion);
        switch (mode) {
            case "sword" -> {
                particles.fan(x, y, accent, 8, -.21f, .42f, 175f, motion);
                particles.fan(x, y, accent, 6, 2.93f, .35f, 155f, motion);
            }
            case "spear" -> particles.fan(x, y, accent, 12, -.21f, .24f, 198f, motion);
            case "axe" -> particles.fan(x, y, 0xFFF6AD80, 13, -.98f, 1.32f, 142f, motion);
            case "mace", "cart" -> {
                particles.emit(UiParticles.Kind.DUST, x, y, 0xFFD4A671, 10, 27f, motion);
                particles.emit(UiParticles.Kind.SMOKE, x, y, 0xFFBBA58C, 3, 19f, motion);
            }
            case "crystal", "shield" -> particles.emit(UiParticles.Kind.SHARD, x, y, accent, 9, 29f, motion);
            case "uhc", "potion" -> particles.emit(UiParticles.Kind.DROP, x, y, accent, 10, 26f, motion);
            default -> particles.ring(x, y, accent, 8, 112f, motion);
        }
    }

    void renderParticles(GuiGraphicsExtractor graphics, float motion) {
        particles.tick(motion);
        particles.renderSparks(graphics);
    }

    void render(GuiGraphicsExtractor g, float progress, float motion) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        int hitY = impactY(h, motion);
        float p = Math.clamp(progress, 0f, 1f);
        float fade = 1f - UiKit.ease((p - .53f) / .47f);
        switch (mode) {
            case "crystal" -> crystalBurst(g, cx, cy, Math.min(w, h), p, motion, fade);
            case "mace" -> groundImpact(g, cx, hitY, Math.min(w, h), p, motion, fade);
            case "uhc" -> healingPulse(g, cx, hitY, Math.min(w, h), p, motion, fade);
            case "axe" -> axeArc(g, cx, cy, Math.min(w, h) * .34f * motion, p, fade);
            case "spear" -> spearThrust(g, cx, cy, w, p, motion, fade);
            case "sword" -> swordCut(g, cx, cy, w, h, p, motion, fade);
            case "cart", "potion", "shield" -> variantImpact(g, cx, cy, Math.min(w, h), p, motion, fade);
            default -> neutralReveal(g, cx, cy, w, h, p, motion, fade);
        }

        if (p >= .86f || "crystal".equals(mode) && p >= IMPACT) return;
        Flight flight = flight(p, w, h, motion);
        drawTrail(g, flight, p, w, h, motion, fade);
        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().translate(flight.x(), flight.y());
        g.pose().rotate(flight.angle());
        float fullScale = Math.min(5f, Math.max(2f, h / 48f));
        float scale = (1.45f + (fullScale - 1.45f) * motion) * flight.size();
        g.pose().scale(scale, scale);
        g.item(icon, -8, -8);
        g.pose().popMatrix();
    }

    private void variantImpact(GuiGraphicsExtractor g, int x, int y, int extent, float p, float motion, float fade) {
        if (motion <= 0f) return;
        float phase = UiKit.ease((p - IMPACT) / .42f);
        float light = UiKit.lightPulse((p - IMPACT) / .46f, motion) * fade;
        if (light <= .01f) return;
        float reach = extent * (.075f + .27f * phase) * motion;
        switch (mode) {
            case "cart" -> {
                int span = Math.round(reach * 1.5f);
                for (int side = -1; side <= 1; side += 2) {
                    int rail = y + Math.round(side * extent * .025f * motion);
                    UiKit.fadeLine(g, x - span, x + span, rail, UiKit.alpha(accent, .85f * light), .34f, .34f);
                }
                UiKit.glowEllipse(g, x, y, reach, reach * .42f, UiKit.alpha(accent, .55f * light));
            }
            case "potion" -> {
                UiKit.glowEllipse(g, x, y, reach, reach * .64f, UiKit.alpha(accent, .68f * light));
                UiKit.ring(g, x, y, reach, 1.5f, UiKit.alpha(accent, .62f * light));
            }
            case "shield" -> {
                UiKit.ring(g, x, y, reach, 3f, UiKit.alpha(accent, .86f * light));
                UiKit.ring(g, x, y, reach * .76f, 1f, UiKit.alpha(accent, .42f * light));
            }
        }
    }

    private void neutralReveal(GuiGraphicsExtractor g, int cx, int cy, int width, int height,
            float progress, float motion, float fade) {
        float converge = UiKit.ease(progress / IMPACT);
        float release = UiKit.ease((progress - IMPACT) / (1f - IMPACT));
        float glow = converge * fade * motion;
        if (glow <= .01f) return;
        float separation = width * (.26f * (1f - converge) + .18f * release);
        float radius = Math.max(2f, width * (.10f + .10f * release));
        for (int side = -1; side <= 1; side += 2) {
            UiKit.glowEllipse(g, cx + side * separation, cy, radius, height * .23f,
                    UiKit.alpha(accent, .31f * glow));
        }
        if (release > 0f) {
            int half = Math.round(width * .36f * release);
            UiKit.fadeLine(g, cx - half, cx + half, cy, UiKit.alpha(accent, .68f * glow), .45f, .45f);
            float radiusLimit = Math.min(width, height) * .32f;
            float wave = UiKit.lightPulse((progress - IMPACT) / .46f, motion);
            if (radiusLimit >= 8f && wave > .02f) {
                float ringRadius = Math.min(radiusLimit, 6f + radiusLimit * release);
                UiKit.ring(g, cx, cy, ringRadius, 1.4f, UiKit.alpha(accent, .48f * wave));
            }
        }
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
        float y = impactY(h, motion);
        float angle = 0f;
        switch (mode) {
            case "spear" -> {
                x += w * (exit * .75f * motion - offset * .62f);
                y += h * (.12f * offset - .14f * exit * motion);
                angle = -.26f * offset;
            }
            case "mace" -> {
                y += h * (exit * .57f * motion - offset * .62f);
                angle = -.75f * offset + .5f * exit * motion;
            }
            case "axe" -> {
                float arc = 2.35f * (travel - 1f);
                float radius = Math.min(w, h) * .34f * motion;
                x += radius * (1f - (float) Math.cos(arc)) - w * exit * .68f * motion;
                y += radius * (float) Math.sin(arc) + h * exit * .10f * motion;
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
            case "cart" -> x += w * (.66f * exit * motion - .65f * offset);
            case "potion" -> {
                x -= w * .31f * offset;
                y -= h * .31f * offset;
                angle = -2.1f * offset;
            }
            case "shield" -> y += h * (.34f * offset + .21f * exit * motion);
            default -> { }
        }
        float reveal = .52f + .48f * UiKit.settle(p / .21f);
        float size = reveal * (1f + .17f * motion * approach) * (1f - exit);
        return new Flight(x, y, angle, size);
    }

    private void drawTrail(GuiGraphicsExtractor g, Flight head, float p, int w, int h, float motion, float fade) {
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
                int halfWidth = Math.max(1, Math.round((2f + 3f * motion) * weight));
                float opacity = fade * motion * weight;
                g.fillGradient(0, -halfWidth, length, halfWidth, UiKit.alpha(accent, opacity * .22f),
                        UiKit.alpha(accent, opacity * .06f));
                g.fill(0, 0, length, 1, UiKit.alpha(accent, opacity * .45f));
                g.pose().popMatrix();
            }
            head = tail;
        }
    }

    private static void axeArc(GuiGraphicsExtractor g, int x, int y, float radius, float p, float fade) {
        float turn = Math.clamp((p - .26f) / .34f, 0f, 1f);
        int stride = ClientSettings.quality() == ClientSettings.Quality.LOW ? 2 : 1;
        for (int i = 0; i < 20; i += stride) {
            float position = turn - i * .029f;
            if (position < 0f || radius < 4f) break;
            float angle = -2.64f + 3.68f * position;
            float opacity = fade * (1f - i / 20f) * UiKit.ease(turn / .24f);
            float previous = -2.64f + 3.68f * Math.max(0f, position - stride * .029f);
            float startX = x + radius * (float) Math.cos(previous);
            float startY = y + radius * (float) Math.sin(previous);
            float endX = x + radius * (float) Math.cos(angle);
            float endY = y + radius * (float) Math.sin(angle);
            float tail = i / 20f;
            UiKit.line(g, startX, startY, endX, endY, Math.round(6f - 3f * tail),
                    UiKit.alpha(0xFFFFAD87, opacity * .34f));
            UiKit.line(g, startX, startY, endX, endY, 2,
                    UiKit.alpha(0xFFFFDCB7, opacity));
        }
    }

    private static void groundImpact(GuiGraphicsExtractor g, int x, int y, int extent, float p, float motion, float fade) {
        float age = Math.clamp((p - IMPACT) / (1f - IMPACT), 0f, 1f);
        if (age == 0f) return;
        float spread = UiKit.ease(age);
        float opacity = fade * (1f - age);
        int reach = Math.round(Math.min(134, extent * .65f) * spread * motion);
        if (reach < 2) return;
        float shock = UiKit.lightPulse(age, motion) * fade;
        if (shock > .02f) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(1f, .28f);
            UiKit.ring(g, 0, 0, reach * .82f, 2f, UiKit.alpha(0xFFFFC788, .48f * shock));
            g.pose().popMatrix();
        }
        int drift = Math.round(6f * spread * motion);
        int stride = ClientSettings.quality() == ClientSettings.Quality.LOW ? 2 : 1;
        for (int side = -1; side <= 1; side += 2) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().rotate(side * .045f);
            int edge = side * reach;
            g.fill(Math.min(0, edge), -2, Math.max(0, edge), 1, UiKit.alpha(0xFFFFC788, opacity * .75f));
            g.pose().popMatrix();
            if (!ClientSettings.particles()) continue;
            for (int i = 1; i <= 5; i += stride) {
                float px = x + side * reach * i / 6f;
                float leap = 4f * age * (1f - age) * (8 + i % 4 * 5) * motion;
                float py = y + (i % 2 == 0 ? drift : -drift) - leap;
                UiParticles.mote(g, px, py, 1.2f + i % 3 * .35f, 0xFFE5BB80, opacity * .52f);
            }
        }
    }

    private void spearThrust(GuiGraphicsExtractor g, int x, int y, int width, float p, float motion, float fade) {
        float thrust = Math.clamp((p - IMPACT + .24f) / .48f, 0f, 1f);
        if (thrust == 0f || thrust == 1f) return;
        float speed = thrust * thrust * (3f - 2f * thrust);
        int reach = Math.round(width * .63f * motion);
        int front = Math.round((2f * speed - 1f) * reach);
        int length = Math.round(reach * (.44f + .42f * speed));
        if (length < 2) return;
        float release = UiKit.ease((p - IMPACT) / .20f);
        float opacity = fade * (float) Math.sin(thrust * Math.PI) * (1f - .60f * release);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate(-.21f);
        g.fillGradient(front - length, -6, front, 6, UiKit.alpha(accent, opacity * .09f),
                UiKit.alpha(accent, opacity * .34f));
        UiKit.fadeLine(g, front - length, front, 0, UiKit.alpha(accent, opacity * .82f), .52f, .08f);
        if (length > 9) {
            int sideLength = Math.min(length / 2, Math.round(20f + 30f * release));
            int spread = 3 + Math.round(5f * release * motion);
            int streak = UiKit.alpha(accent, opacity * .36f);
            UiKit.fadeLine(g, front - sideLength, front - 3, spread, streak, .58f, .20f);
            if (ClientSettings.quality() != ClientSettings.Quality.LOW) {
                UiKit.fadeLine(g, front - sideLength, front - 3, -spread, streak, .58f, .20f);
            }
        }
        UiKit.round(g, front - 6, -2, front + 5, 2, 2, UiKit.alpha(0xFFD5FFF4, opacity));
        g.pose().popMatrix();
    }

    private static void swordCut(GuiGraphicsExtractor g, int cx, int cy, int width, int height,
            float progress, float motion, float fade) {
        int reach = (int) Math.ceil(Math.hypot(width, height));
        float split = UiKit.ease((progress - IMPACT) / .40f);
        float contact = UiKit.ease((progress - IMPACT + .11f) / .11f);
        float mask = contact * fade * (.51f - .45f * split) * motion;
        float opening = Math.min(reach * .6f, height * .72f + width * .11f);
        int separation = Math.round(opening * split * motion);
        int edge = UiKit.alpha(0xFFF5DCA6, fade * split);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(-.21f);
        if (mask > .025f) {
            g.fillGradient(-reach, -reach, reach, -separation,
                    UiKit.alpha(0xFA090A0E, mask), UiKit.alpha(0xFF1E191A, mask));
            g.fillGradient(-reach, separation, reach, reach,
                    UiKit.alpha(0xFF18151A, mask), UiKit.alpha(0xFF090A0E, mask));
        }
        if (separation > 0) {
            g.fill(-reach, -separation - 1, reach, -separation, edge);
            g.fill(-reach, separation, reach, separation + 1, edge);
            cutSplinters(g, width, height, progress, motion, fade);
        }
        g.pose().popMatrix();
        float slash = UiKit.ease((progress - IMPACT + .09f) / .17f);
        beam(g, cx, cy, reach * .59f, -.21f, 5, slash, fade * (1f - split), 0xFFFFE8BA);
    }

    private static void cutSplinters(GuiGraphicsExtractor g, int width, int height, float progress, float motion, float fade) {
        if (!ClientSettings.particles()) return;
        boolean low = ClientSettings.quality() == ClientSettings.Quality.LOW;
        for (int i = 0; i < 10; i++) {
            if (low && (i / 2) % 2 != 0) continue;
            float age = Math.clamp((progress - IMPACT - (i % 4) * .014f) / .29f, 0f, 1f);
            if (age == 0f || age == 1f) continue;
            float travel = UiKit.ease(age) * motion;
            int side = i % 2 == 0 ? 1 : -1;
            float along = (i - 4.5f) * width / 12f;
            float away = side * travel * Math.min(height * .31f, 23 + i % 5 * 7);
            float alpha = Math.min(age * 8f, 1f) * (1f - age) * fade;
            UiParticles.streak(g, along * (1f + .44f * travel), away,
                    95f * side, -35f * side, 6f + i % 3, 0xFFFFE8BA, alpha * .74f);
        }
    }

    private static void beam(GuiGraphicsExtractor g, int x, int y, float radius, float angle, int thickness,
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

    private void crystalBurst(GuiGraphicsExtractor g, int x, int y, int extent, float p, float motion, float fade) {
        boolean low = ClientSettings.quality() == ClientSettings.Quality.LOW;
        if (p < IMPACT) {
            float charge = UiKit.ease((p - .12f) / (IMPACT - .12f));
            if (charge == 0f || !ClientSettings.particles()) return;
            float range = Math.min(75, extent * .35f) * (1f - .82f * charge) * motion;
            int motes = low ? 4 : 7;
            for (int i = 0; i < motes; i++) {
                double angle = i * Math.PI * 2 / motes + charge * 1.7;
                float px = x + (float) Math.cos(angle) * range;
                float py = y + (float) Math.sin(angle) * range * .68f;
                UiParticles.mote(g, px, py, 1.3f, accent, charge * .68f);
            }
            return;
        }
        float progress = Math.clamp((p - IMPACT) / (1f - IMPACT), 0f, 1f);
        float spread = UiKit.ease(progress);
        float energy = fade * (1f - progress);
        int pulse = Math.round(Math.min(127, extent * .59f) * spread * motion);
        wave(g, x, y, pulse, energy, accent);
        float flash = (1f - UiKit.ease(progress / .18f)) * energy * motion;
        UiKit.glowEllipse(g, x, y, extent * .22f, extent * .15f, UiKit.alpha(accent, .55f * flash));
        float shardLight = energy * UiKit.ease(progress / .10f) * (1f - .62f * spread);
        if (shardLight < .02f || !ClientSettings.particles()) return;
        int shardCore = UiKit.mix(0xFFF2E9FF, accent, spread);
        float shardScale = Math.clamp(extent / 170f, .45f, 1f);
        int shards = low ? 6 : 11;
        for (int i = 0; i < shards; i++) {
            double angle = i * Math.PI * 2 / shards + (i % 3 - 1) * .10;
            float range = (Math.min(extent * .06f, 13f)
                    + Math.min(extent * .67f, 72 + i % 5 * 19) * spread) * motion;
            float fall = 27f * progress * progress * motion;
            float px = x + (float) Math.cos(angle) * range;
            float py = y + (float) Math.sin(angle) * range * .85f + fall;
            UiParticles.facet(g, px, py, (2.5f + i % 5) * shardScale,
                    (float) angle + spread * (i % 2 == 0 ? 2.5f : -2.5f), shardCore, shardLight);
        }
    }

    private static void healingPulse(GuiGraphicsExtractor g, int x, int y, int extent, float p, float motion, float fade) {
        float pulse = UiKit.ease((p - IMPACT + .06f) / .46f);
        float warmth = UiKit.lightPulse((p - IMPACT + .16f) / .47f, motion) * fade;
        if (warmth > .02f) {
            UiKit.glowEllipse(g, x, y, extent * (.15f + .12f * pulse), extent * .11f,
                    UiKit.alpha(0xFFF2B956, .46f * warmth));
        }
        wave(g, x, y, Math.round(Math.min(91, extent * .44f) * pulse * motion),
                fade * (1f - pulse) * .82f, 0xFFF2B956);
        if (!ClientSettings.particles()) return;
        boolean low = ClientSettings.quality() == ClientSettings.Quality.LOW;
        for (int i = 0; i < 7; i++) {
            if (low && i % 2 != 0) continue;
            float rise = Math.clamp((p - IMPACT - i % 3 * .036f) / .42f, 0f, 1f);
            if (rise <= 0f || rise >= 1f) continue;
            float eased = UiKit.ease(rise);
            float drift = (i - 3) * Math.min(17, extent * .074f) * (.58f + .42f * eased);
            float px = x + drift * motion;
            float py = y + (16 - eased * Math.min(84, extent * .43f) + i % 2 * 8) * motion;
            float opacity = fade * (float) Math.sin(Math.PI * rise) * motion;
            UiParticles.mote(g, px, py, 1.35f + i % 3 * .23f, 0xFFFFD881, opacity * .80f);
        }
    }

    private static void wave(GuiGraphicsExtractor g, int x, int y, int radius, float fade, int color) {
        if (radius < 2 || fade <= .015f) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(1f, .57f);
        UiKit.ring(g, 0, 0, radius, 2f, UiKit.alpha(color, fade * .56f));
        g.pose().popMatrix();
    }
}
