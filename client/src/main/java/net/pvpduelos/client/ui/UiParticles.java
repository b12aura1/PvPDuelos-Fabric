package net.pvpduelos.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.pvpduelos.client.ClientSettings;

/**
 * Partículas 2D de los menús. Hay dos capas: polvo luminoso que flota detrás de los widgets y chispas que salen
 * al pulsar, dibujadas encima con una estela según su velocidad (motion blur). Es un sistema compartido por
 * todos los paneles, así que las chispas de un clic siguen animándose en la pantalla siguiente.
 * Con «Efectos de pantalla» a 0 no se genera nada.
 */
public final class UiParticles {
    /** Sistema común a menús y tarjeta de resultado. */
    public static final UiParticles SHARED = new UiParticles();
    private static final int MAX_DUST = 34;
    private static final int MAX_SPARKS = 260;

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
        float share = performanceShare();
        return Math.max(1, Math.round(count * share));
    }

    private float performanceShare() {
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
        if (dustClock < .09f || dust.size() >= Math.max(1f, MAX_DUST * motion * performanceShare())) return;
        dustClock = 0f;
        var random = ThreadLocalRandom.current();
        Particle p = new Particle();
        p.x = x1 + 8 + random.nextFloat() * (x2 - x1 - 16);
        p.y = y1 + 40 + random.nextFloat() * (y2 - y1 - 44);
        p.vx = (random.nextFloat() - .5f) * 5f;
        p.vy = -3f - random.nextFloat() * 7f;
        p.maxLife = 2.6f + random.nextFloat() * 2.4f;
        p.depth = random.nextFloat();
        p.size = p.depth > .54f ? 2f : 1f;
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
            float speed = 55f + random.nextFloat() * 120f;
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(angle) * speed;
            p.vy = (float) Math.sin(angle) * speed - 25f;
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
            p.maxLife = 1.6f + random.nextFloat() * 1.1f;
            p.size = 2f;
            p.drag = 1.8f;
            p.gravity = 150f;
            p.spin = 6f + random.nextFloat() * 10f;
            p.confetti = true;
            p.color = palette[random.nextInt(palette.length)];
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
            p.color = i % 4 == 0 ? 0xFFFFF6E0 : color;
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
        burst(x, y, color, 5, motion * .8f);
    }

    public void renderDust(GuiGraphics g) {
        boolean depthEffects = ClientSettings.quality() != ClientSettings.Quality.LOW;
        for (Particle p : dust) {
            float t = p.life / p.maxLife;
            float fade = Math.min(1f, Math.min(t * 4f, (1f - t) * 2.5f));
            float twinkle = .75f + .25f * (float) Math.sin(p.life * 6 + p.x);
            int c = UiKit.alpha(p.color, (.19f + .27f * p.depth) * fade * twinkle);
            int px = Math.round(p.x);
            int py = Math.round(p.y);
            int s = Math.round(p.size);
            if (depthEffects && p.depth < .30f) {
                UiKit.glow(g, p.x + .5f, p.y + .5f, 3.2f, UiKit.alpha(p.color, .16f * fade));
            } else {
                g.fill(px, py, px + s, py + s, c);
                if (depthEffects && p.depth > .85f) {
                    UiKit.glow(g, p.x + 1f, p.y + 1f, 5f, UiKit.alpha(p.color, .22f * fade * twinkle));
                }
            }
        }
    }

    public void renderSparks(GuiGraphics g) {
        for (Particle p : sparks) {
            float t = p.life / p.maxLife;
            float fade = 1f - t * t;
            if (p.confetti) {
                // Papel girando: el ancho oscila entre 1 y 3 px y el tono se oscurece al ponerse de canto.
                float turn = (float) Math.sin(p.life * p.spin + p.x * .1f);
                int w = 1 + Math.round(Math.abs(turn) * 2f);
                int px = Math.round(p.x);
                int py = Math.round(p.y);
                int c = UiKit.mix(p.color, 0xFF000000, .35f * (1f - Math.abs(turn)));
                g.fill(px - w / 2, py, px - w / 2 + w, py + 3, UiKit.alpha(c, Math.min(1f, (1f - t) * 2.5f)));
                continue;
            }
            if (p.kind != Kind.SPARK) {
                renderKind(g, p, t);
                continue;
            }
            int s = Math.round(p.size);
            float exposure = Math.min(.036f, p.life);
            float tailX = p.x - p.vx * exposure;
            float tailY = p.y - p.vy * exposure;
            float half = s / 2f;
            if (Math.abs(p.x - tailX) + Math.abs(p.y - tailY) > 1.2f) {
                UiKit.line(g, tailX + half, tailY + half, p.x + half, p.y + half, s, UiKit.alpha(p.color, .4f * fade));
            }
            int px = Math.round(p.x);
            int py = Math.round(p.y);
            g.fill(px, py, px + s, py + s, UiKit.alpha(p.color, .95f * fade));
        }
    }

    private static void renderKind(GuiGraphics g, Particle p, float t) {
        int px = Math.round(p.x);
        int py = Math.round(p.y);
        switch (p.kind) {
            case DUST -> {
                int s = Math.round(p.size);
                g.fill(px, py, px + s, py + s, UiKit.alpha(p.color, .85f * (1f - t * t)));
            }
            case SMOKE -> {
                float radius = p.size * (1f + 2.2f * t);
                UiKit.glow(g, p.x, p.y, radius * 2.2f, UiKit.alpha(p.color, .32f * (1f - t)));
            }
            case DROP -> {
                // Gota alargada en la dirección de caída.
                float a = 1f - t * t;
                float exposure = Math.min(.02f, p.life);
                float tailX = p.x - Math.clamp(p.vx * exposure, -3f, 3f);
                float tailY = p.y - Math.clamp(p.vy * exposure, -4f, 4f);
                UiKit.line(g, tailX, tailY, p.x, p.y, 1, UiKit.alpha(p.color, .55f * a));
                g.fill(px, py, px + 1, py + 1, UiKit.alpha(p.color, a));
            }
            case PORTAL -> {
                float twinkle = .6f + .4f * (float) Math.sin(p.life * 22f + p.cx);
                int s = Math.round(p.size);
                float a = Math.min(1f, (1f - t) * 2f) * twinkle;
                g.fill(px, py, px + s, py + s, UiKit.alpha(p.color, a));
                if (s > 1) UiKit.glow(g, p.x + .5f, p.y + .5f, 4f, UiKit.alpha(p.color, .35f * a));
            }
            case SHARD -> {
                // Triángulo fino que gira: se dibuja como dos trazos cortos según el ángulo.
                float angle = p.life * p.spin;
                float len = p.size + 1f;
                float cx = (float) Math.cos(angle) * len;
                float cy = (float) Math.sin(angle) * len;
                float a = Math.min(1f, (1f - t) * 2.5f);
                int c = UiKit.alpha(p.color, .9f * a * (.55f + .45f * Math.abs((float) Math.sin(angle * 1.7f))));
                UiKit.line(g, p.x - cx, p.y - cy, p.x + cx, p.y + cy, 1, c);
                UiKit.line(g, p.x + cx, p.y + cy, p.x - cy * .5f, p.y + cx * .5f, 1, UiKit.alpha(c, .6f));
            }
            default -> {}
        }
    }

    static float motion() {
        return UiKit.motion(Minecraft.getInstance());
    }
}
