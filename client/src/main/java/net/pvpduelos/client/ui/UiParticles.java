package net.pvpduelos.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.pvpduelos.client.ClientSettings;

/**
 * Partículas 2D de los menús. Hay dos capas: polvo luminoso que flota detrás de los widgets y chispas que salen
 * al pulsar, dibujadas encima con una estela según su velocidad (motion blur). Es un sistema compartido por
 * todos los paneles, así que las chispas de un clic siguen animándose en la pantalla siguiente.
 * Las partículas respetan los ajustes de movimiento y calidad del mod.
 */
public final class UiParticles {
    /** Sistema común a menús y tarjeta de resultado. */
    public static final UiParticles SHARED = new UiParticles();
    private static final int MAX_DUST = 15;
    private static final int MAX_SPARKS = 112;

    /**
     * Clase de partícula: cada efecto usa la suya para que se vea como lo que representa (polvo que se asienta, humo
     * que sube y se abre, gotas que caen alargadas, motas de portal que giran, esquirlas de cristal que giran y caen).
     */
    public enum Kind { SPARK, DUST, SMOKE, DROP, PORTAL, SHARD }

    private static final class Particle {
        float x, y, vx, vy, life, maxLife, size, drag, gravity, spin;
        int color;
        public boolean confetti;
        private Kind kind = Kind.SPARK;
        float cx, cy;
        float depth;
    }

    private final List<Particle> dust = new ArrayList<>();
    private final List<Particle> sparks = new ArrayList<>();
    private long last = System.nanoTime();
    private float dustClock;
    private float frame;
    /** FPS suavizados: si el equipo va justo, se emiten menos partículas (nunca menos del 35 %). */
    private float fps = 60f;
    private float stirX = Float.NaN;
    private float stirY;

    /** Onda de un clic: el polvo cercano sale despedido hacia fuera. */
    public void shock(float x, float y) {
        for (Particle p : dust) {
            float dx = p.x - x;
            float dy = p.y - y;
            float d2 = dx * dx + dy * dy;
            if (d2 > 6400f || d2 < .01f) continue;
            float d = (float) Math.sqrt(d2);
            float push = (1f - d / 80f) * 70f;
            p.vx += dx / d * push;
            p.vy += dy / d * push;
        }
    }

    /** Posición del ratón (en coordenadas del panel): el polvo cercano se aparta con suavidad. */
    public void stir(float x, float y) {
        stirX = x;
        stirY = y;
    }

    private int budget(int count) {
        long now = System.nanoTime();
        if (now - last > 500_000_000L) {
            clear();
            last = now;
        }
        float share = effectsBudget();
        return count <= 0 ? 0 : Math.max(1, Math.round(count * share * .62f));
    }

    float effectsBudget() {
        var window = Minecraft.getInstance().getWindow();
        float area = window.getGuiScaledWidth() * (float) window.getGuiScaledHeight();
        float resolution = Math.clamp((float) Math.sqrt(area / (480f * 270f)), .55f, 1f);
        float speed = Math.clamp((fps - 22f) / 30f, .30f, 1f);
        return speed * resolution * ClientSettings.quality().particles;
    }
    public void clear() {
        dust.clear();
        sparks.clear();
        dustClock = 0f;
        stirX = Float.NaN;
    }

    /** Avanza la simulación. Se llama una vez por fotograma, antes de dibujar. */
    public void tick(float motion) {
        long now = System.nanoTime();
        float elapsed = (now - last) / 1_000_000_000f;
        last = now;
        if (motion <= 0f || !ClientSettings.particles() || elapsed > .5f) {
            clear();
            frame = 0f;
            return;
        }
        frame = elapsed;
        // Otra capa puede dibujar en el mismo fotograma: los intervalos diminutos no cuentan como FPS.
        if (elapsed >= .004f) {
            float response = 1f - (float) Math.exp(-elapsed * 4f);
            fps += (1f / elapsed - fps) * response;
        }
        float dt = Math.min(.05f, elapsed);
        if (!Float.isNaN(stirX)) {
            for (Particle p : dust) {
                float dx = p.x - stirX;
                float dy = p.y - stirY;
                float d2 = dx * dx + dy * dy;
                if (d2 > 900f || d2 < .01f) continue;
                float d = (float) Math.sqrt(d2);
                float push = (1f - d / 30f) * 90f * dt;
                p.vx += dx / d * push;
                p.vy += dy / d * push;
            }
        }
        step(dust, elapsed);
        step(sparks, elapsed);
    }

    private static void step(List<Particle> list, float dt) {
        for (int i = list.size() - 1; i >= 0; i--) {
            Particle p = list.get(i);
            p.life += dt;
            if (p.life >= p.maxLife) {
                int last = list.size() - 1;
                list.set(i, list.get(last));
                list.remove(last);
                continue;
            }
            if (p.kind == Kind.PORTAL) {
                float t = p.life / p.maxLife;
                float dx = p.x - p.cx;
                float dy = p.y - p.cy;
                float pull = 1f - (float) Math.exp(-dt * (2.5f + 4f * t));
                double turn = p.spin * dt;
                float rx = (float) (dx * Math.cos(turn) - dy * Math.sin(turn));
                float ry = (float) (dx * Math.sin(turn) + dy * Math.cos(turn));
                p.x = p.cx + rx * (1f - pull);
                p.y = p.cy + ry * (1f - pull);
                continue;
            }
            if (p.drag <= 0f) {
                p.x += p.vx * dt;
                p.y += p.vy * dt + .5f * p.gravity * dt * dt;
                p.vy += p.gravity * dt;
                continue;
            }
            float damping = (float) Math.exp(-p.drag * dt);
            float velocityTime = -((float) Math.expm1(-p.drag * dt)) / p.drag;
            float terminal = p.gravity / p.drag;
            p.x += p.vx * velocityTime;
            p.y += p.vy * velocityTime + terminal * (dt - velocityTime);
            p.vx *= damping;
            p.vy = p.vy * damping + terminal * (1f - damping);
        }
    }

    /** Mantiene polvo flotando dentro del rectángulo del panel, teñido con {@code accent}. */
    public void ambient(int x1, int y1, int x2, int y2, int accent, float motion) {
        if (!ClientSettings.particles()) motion = 0f;
        if (motion <= 0f || x2 - x1 < 40 || y2 - y1 < 45) return;
        dustClock += frame;
        if (dustClock < .18f || dust.size() >= Math.max(1f, MAX_DUST * motion * effectsBudget())) return;
        dustClock = 0f;
        var random = ThreadLocalRandom.current();
        Particle p = new Particle();
        p.x = x1 + 8 + random.nextFloat() * (x2 - x1 - 16);
        p.y = y1 + 40 + random.nextFloat() * (y2 - y1 - 44);
        p.vx = (random.nextFloat() - .5f) * 6f;
        p.vy = -4f - random.nextFloat() * 5f;
        p.maxLife = 2.6f + random.nextFloat() * 2.4f;
        p.depth = random.nextFloat();
        p.size = .8f + 1.2f * p.depth;
        p.vx *= .55f + p.depth;
        p.vy *= .55f + p.depth;
        p.drag = .2f;
        p.color = UiKit.mix(0xFFFFF4DC, accent, .35f + random.nextFloat() * .5f);
        dust.add(p);
    }

    /** Estallido de chispas desde un punto (clic en una tarjeta o botón). */
    public void burst(float x, float y, int color, int count, float motion) {
        if (motion <= 0f || !ClientSettings.particles()) return;
        var random = ThreadLocalRandom.current();
        count = budget(Math.round(count * motion));
        for (int i = 0; i < count && sparks.size() < MAX_SPARKS; i++) {
            Particle p = new Particle();
            double angle = random.nextDouble() * Math.PI * 2;
            float speed = 43f + random.nextFloat() * 77f;
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(angle) * speed;
            p.vy = (float) Math.sin(angle) * speed * .66f - 15f;
            p.maxLife = .35f + random.nextFloat() * .4f;
            p.size = random.nextFloat() < .3f ? 2f : 1f;
            p.drag = 5.5f;
            p.gravity = 90f;
            p.color = random.nextFloat() < .3f ? 0xFFFFF6E0 : color;
            sparks.add(p);
        }
    }

    /** Confeti que sale hacia arriba a lo ancho de [x1, x2] y cae girando. */
    public void confetti(float x1, float x2, float y, int[] palette, int count, float motion) {
        if (motion <= 0f || palette.length == 0 || !ClientSettings.particles()) return;
        var random = ThreadLocalRandom.current();
        count = budget(Math.round(count * motion));
        for (int i = 0; i < count && sparks.size() < MAX_SPARKS; i++) {
            Particle p = new Particle();
            p.x = x1 + random.nextFloat() * (x2 - x1);
            p.y = y + random.nextFloat() * 6f;
            p.vx = (random.nextFloat() - .5f) * 90f;
            p.vy = -70f - random.nextFloat() * 120f;
            p.maxLife = .7f + random.nextFloat() * .55f;
            p.size = 2f;
            p.drag = 1.8f;
            p.gravity = 150f;
            p.spin = 6f + random.nextFloat() * 10f;
            p.confetti = true;
            p.color = UiKit.mix(palette[random.nextInt(palette.length)], 0xFFFFE3BC, .26f);
            sparks.add(p);
        }
    }

    /** Anillo de chispas que se abre en todas direcciones a la misma velocidad (subida de rango). */
    public void ring(float x, float y, int color, int count, float speed, float motion) {
        if (motion <= 0f || !ClientSettings.particles()) return;
        count = budget(Math.round(count * motion));
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < count && sparks.size() < MAX_SPARKS; i++) {
            Particle p = new Particle();
            double angle = Math.PI * 2 * i / Math.max(1, count);
            float v = speed * (.9f + random.nextFloat() * .2f);
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(angle) * v;
            p.vy = (float) Math.sin(angle) * v * .55f;
            p.maxLife = .7f + random.nextFloat() * .3f;
            p.size = i % 3 == 0 ? 2f : 1f;
            p.drag = 3.2f;
            p.color = i % 4 == 0 ? UiKit.mix(color, 0xFFFFF6E0, .56f) : color;
            sparks.add(p);
        }
    }

    public void fan(float x, float y, int color, int count, float direction, float angle, float speed, float motion) {
        if (motion <= 0f || !ClientSettings.particles()) return;
        var random = ThreadLocalRandom.current();
        count = budget(Math.round(count * motion));
        for (int i = 0; i < count && sparks.size() < MAX_SPARKS; i++) {
            float t = (i + .5f) / count - .5f;
            double heading = direction + t * angle + (random.nextFloat() - .5f) * .12f;
            float thrust = speed * (.58f + random.nextFloat() * .42f);
            Particle p = new Particle();
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(heading) * thrust;
            p.vy = (float) Math.sin(heading) * thrust;
            p.drag = 4.4f;
            p.gravity = 38f;
            p.size = .8f + random.nextFloat() * .85f;
            p.maxLife = .31f + random.nextFloat() * .27f;
            p.color = color;
            sparks.add(p);
        }
    }

    /**
     * Emite {@code count} partículas de la clase {@code kind} desde (x, y). {@code spread} es el radio de salida
     * aproximado en píxeles (la velocidad se ajusta a él).
     */
    public void emit(Kind kind, float x, float y, int color, int count, float spread, float motion) {
        if (motion <= 0f || !ClientSettings.particles()) return;
        var random = ThreadLocalRandom.current();
        count = budget(Math.round(count * motion));
        for (int i = 0; i < count && sparks.size() < MAX_SPARKS; i++) {
            Particle p = new Particle();
            p.kind = kind;
            p.x = x;
            p.y = y;
            p.color = color;
            double angle = random.nextDouble() * Math.PI * 2;
            float r = random.nextFloat();
            switch (kind) {
                case DUST -> {
                    float dir = random.nextBoolean() ? 1f : -1f;
                    float speed = spread * (1.2f + r * 2.2f);
                    p.vx = dir * speed;
                    p.vy = -spread * (.4f + random.nextFloat() * 1.6f);
                    p.gravity = spread * 6f;
                    p.drag = 4f;
                    p.maxLife = .55f + random.nextFloat() * .5f;
                    p.size = random.nextFloat() < .4f ? 2f : 1f;
                    p.color = UiKit.mix(color, 0xFF000000, random.nextFloat() * .35f);
                }
                case SMOKE -> {
                    p.vx = (float) Math.cos(angle) * spread * (.6f + r);
                    p.vy = (float) Math.sin(angle) * spread * .5f - spread * .8f;
                    p.gravity = -spread * .6f;
                    p.drag = 2.6f;
                    p.maxLife = .8f + random.nextFloat() * .7f;
                    p.size = 2f + random.nextFloat() * 2f;
                    p.color = UiKit.mix(color, 0xFF8A8A92, random.nextFloat() * .5f);
                }
                case DROP -> {
                    double up = -Math.PI / 2 + (random.nextDouble() - .5) * 2.1;
                    float speed = spread * (2.4f + r * 2.4f);
                    p.vx = (float) Math.cos(up) * speed;
                    p.vy = (float) Math.sin(up) * speed;
                    p.gravity = spread * 14f;
                    p.drag = .8f;
                    p.maxLife = .5f + random.nextFloat() * .45f;
                    p.size = 1f;
                    p.color = random.nextFloat() < .35f ? 0xFFDDF2FF : color;
                }
                case PORTAL -> {
                    float radius = spread * (.6f + r * .6f);
                    p.cx = x;
                    p.cy = y;
                    p.x = x + (float) Math.cos(angle) * radius;
                    p.y = y + (float) Math.sin(angle) * radius * .8f;
                    p.spin = (random.nextBoolean() ? 1f : -1f) * (2.5f + random.nextFloat() * 2f);
                    p.maxLife = .55f + random.nextFloat() * .45f;
                    p.size = random.nextFloat() < .3f ? 2f : 1f;
                    p.color = UiKit.mix(color, random.nextFloat() < .5f ? 0xFFE2B8FF : 0xFF3B0E6B, random.nextFloat() * .5f);
                }
                case SHARD -> {
                    // Esquirlas de cristal: salen despedidas, giran y caen.
                    float speed = spread * (1.5f + r * 2.5f);
                    p.vx = (float) Math.cos(angle) * speed;
                    p.vy = (float) Math.sin(angle) * speed - spread * .8f;
                    p.gravity = spread * 9f;
                    p.drag = 1.2f;
                    p.spin = 4f + random.nextFloat() * 10f;
                    p.maxLife = .9f + random.nextFloat() * .8f;
                    p.size = 1f + random.nextFloat() * 2.5f;
                    p.color = random.nextFloat() < .5f ? 0xFFFFFFFF : color;
                }
                default -> {
                    float speed = spread * (1.5f + r * 3f);
                    p.vx = (float) Math.cos(angle) * speed;
                    p.vy = (float) Math.sin(angle) * speed - spread * .5f;
                    p.maxLife = .35f + random.nextFloat() * .4f;
                    p.size = random.nextFloat() < .3f ? 2f : 1f;
                    p.drag = 5.5f;
                    p.gravity = spread * 2.5f;
                    p.color = random.nextFloat() < .3f ? 0xFFFFF6E0 : color;
                }
            }
            sparks.add(p);
        }
    }

    /** Brillo pequeño al pasar el ratón por un icono. */
    public void glint(float x, float y, int color, float motion) {
        emit(Kind.SPARK, x, y, color, 3, 9f, motion);
    }

    public void renderDust(GuiGraphicsExtractor g) {
        renderDust(g, 1f);
    }

    /** Soft point with a concentrated core at fractional GUI coordinates. */
    public static void mote(GuiGraphicsExtractor g, float x, float y, float size, int color, float opacity) {
        if (opacity <= .02f || size <= 0f) return;
        float radius = Math.max(2f, size * 2.4f);
        UiKit.glow(g, x, y, radius, UiKit.alpha(color, opacity * .61f));
        UiKit.glow(g, x, y, Math.max(2f, radius * .52f),
                UiKit.alpha(UiKit.mix(color, 0xFFFFF3DA, .46f), opacity * .68f));
    }

    /** Two faces of a rotating fragment. */
    public static void facet(GuiGraphicsExtractor g, float x, float y, float size, float angle, int color, float opacity) {
        if (opacity <= .02f || size <= 0f) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate(angle);
        g.pose().scale(size / 4f, size / 4f);
        int upper = UiKit.alpha(UiKit.mix(color, 0xFFFFF4E1, .56f), opacity);
        int lower = UiKit.alpha(color, opacity * .66f);
        g.fill(-3, -1, 1, 0, upper);
        g.fill(-4, 0, 4, 1, upper);
        g.fill(-2, 1, 3, 2, lower);
        g.fill(0, 2, 2, 3, lower);
        g.pose().popMatrix();
    }

    public static void streak(GuiGraphicsExtractor g, float x, float y, float vx, float vy,
                              float maxLength, int color, float opacity) {
        if (opacity <= .02f || maxLength < 2f) return;
        float speed = (float) Math.hypot(vx, vy);
        if (speed < .1f) return;
        float length = Math.clamp(speed * .046f, 2f, maxLength);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.atan2(vy, vx));
        g.pose().scale(length / 8f, .24f);
        UiKit.glow(g, -4, 0, 5f, UiKit.alpha(color, opacity * .78f));
        g.pose().popMatrix();
    }

    public void renderDust(GuiGraphicsExtractor g, float intensity) {
        if (intensity < .02f || dust.isEmpty() || !ClientSettings.particles()) return;
        for (Particle p : dust) {
            float t = p.life / p.maxLife;
            float fade = UiKit.ease(t / .30f) * (1f - UiKit.ease((t - .50f) / .50f)) * intensity;
            float twinkle = .82f + .18f * (float) Math.sin(p.life * 3f + p.depth * 7f);
            int color = UiKit.mix(p.color, 0xFFFFCD8C, .25f);
            mote(g, p.x, p.y, p.size, color, (.19f + .27f * p.depth) * fade * twinkle);
        }
    }

    public void renderSparks(GuiGraphicsExtractor g) {
        if (sparks.isEmpty() || !ClientSettings.particles()) return;
        boolean trails = ClientSettings.quality() != ClientSettings.Quality.LOW && effectsBudget() > .42f;
        for (Particle p : sparks) {
            float t = p.life / p.maxLife;
            float fade = (1f - UiKit.settle(t)) * UiKit.ease(t / .075f);
            if (p.confetti) {
                facet(g, p.x, p.y, 1.6f, p.life * p.spin + p.x * .07f, p.color, fade * .84f);
                continue;
            }
            switch (p.kind) {
                case DUST -> mote(g, p.x, p.y, .8f + t * p.size, p.color, .46f * fade);
                case SMOKE -> UiKit.glowEllipse(g, p.x, p.y, p.size * (1.2f + t * 2.2f),
                        p.size * (1f + t * 1.3f), UiKit.alpha(p.color, .29f * fade));
                case DROP -> {
                    if (trails) streak(g, p.x, p.y, p.vx, p.vy, 7f, p.color, fade * .55f);
                    mote(g, p.x, p.y, 1.05f, p.color, fade * .62f);
                }
                case PORTAL -> {
                    float twinkle = .76f + .24f * (float) Math.sin(p.life * 9f + p.cx);
                    mote(g, p.x, p.y, p.size * (.95f - .35f * t), p.color, twinkle * fade);
                }
                case SHARD -> facet(g, p.x, p.y, p.size, p.life * p.spin + p.x * .08f, p.color, fade);
                case SPARK -> {
                    if (trails) streak(g, p.x, p.y, p.vx, p.vy, 12f, p.color, .65f * fade);
                    mote(g, p.x, p.y, p.size * .68f, p.color, .86f * fade);
                }
            }
        }
    }

    static float motion() {
        return UiKit.motion(Minecraft.getInstance());
    }
}
