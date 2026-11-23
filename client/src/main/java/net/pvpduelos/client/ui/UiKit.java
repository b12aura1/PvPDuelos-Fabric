package net.pvpduelos.client.ui;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.pvpduelos.client.ClientSettings;

/** Primitivas de dibujo con esquinas redondeadas y una única curva de animación compartida. */
public final class UiKit {
    private static final FontDescription ARENA_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("pvpduelos", "arena"));
    /** Cifras de marcador (segmentos biselados); el resto cae en la fuente arena. */
    private static final FontDescription SCORE_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("pvpduelos", "score"));
    private static final Map<String, Component> SCORE_TEXTS = new HashMap<>();

    public static Component scoreText(String text) {
        Component cached = SCORE_TEXTS.get(text);
        if (cached != null) return cached;
        if (SCORE_TEXTS.size() > 256) SCORE_TEXTS.clear();
        cached = Component.literal(text).withStyle(style -> style.withFont(SCORE_FONT));
        SCORE_TEXTS.put(text, cached);
        return cached;
    }

    private static int digitsOf(float value) {
        return Integer.toString(Math.max(0, (int) Math.ceil(Math.max(0f, value) - 1e-4f))).length();
    }

    /** Ancho en pantalla del número que dibuja {@link #rolling}. */
    public static int rollingWidth(Font font, float value, float scale) {
        return Math.round(font.width(scoreText("0")) * digitsOf(value) * scale);
    }

    /**
     * Número de marcador con efecto de rodillo: cada cifra gira hacia la siguiente como un cuentakilómetros mientras
     * {@code value} avanza (las unidades ruedan continuas; las decenas solo al pasar de 9 a 0).
     */
    public static void rolling(GuiGraphics g, Font font, float value, float x, float y, float scale, int color, int shadow) {
        float v = Math.max(0f, value);
        int digits = digitsOf(v);
        int advance = font.width(scoreText("0"));
        int line = 10;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.enableScissor(-1, -1, advance * digits + 2, 9);
        for (int i = 0; i < digits; i++) {
            double power = Math.pow(10, digits - 1 - i);
            double whole = Math.floor(v / power);
            int digit = (int) (whole % 10);
            double rest = v - whole * power;
            float roll = (float) Math.clamp(rest - (power - 1), 0d, 1d);
            for (int k = 0; k < 2; k++) {
                String glyph = Integer.toString((digit + k) % 10);
                float dy = (k - roll) * line;
                if (Math.abs(dy) >= line) continue;
                g.pose().pushMatrix();
                g.pose().translate(i * advance, dy);
                g.drawString(font, scoreText(glyph), 1, 1, shadow, false);
                g.drawString(font, scoreText(glyph), 0, 0, color, false);
                g.pose().popMatrix();
            }
        }
        g.disableScissor();
        g.pose().popMatrix();
    }

    /** Muelle amortiguado (con algo de rebote) para barras y valores que cambian: avanza con el tiempo real. */
    public static final class Spring {
        private float value;
        public float velocity;
        private long last;
        private boolean started;

        public float update(float target, float motion) {
            long now = System.nanoTime();
            if (motion <= 0f) {
                value = target;
                velocity = 0f;
                started = true;
                last = now;
                return value;
            }
            if (!started) {
                started = true;
                last = now;
                value = 0f;
            }
            float dt = Math.min(.05f, (now - last) / 1_000_000_000f);
            last = now;
            int steps = Math.max(1, (int) Math.ceil(dt / .008f));
            float h = dt / steps;
            for (int i = 0; i < steps; i++) {
                float acceleration = 170f * (target - value) - 13f * velocity;
                velocity += acceleration * h;
                value += velocity * h;
            }
            return value;
        }

        public float velocity() {
            return velocity;
        }
    }

    private UiKit() {}

    private static final NumberFormat SCORE_FORMAT = NumberFormat.getIntegerInstance(Locale.US);

    public static String score(int value) {
        return SCORE_FORMAT.format(value).replace(',', ' ');
    }

    /** Escala de interfaz real (píxeles de pantalla por píxel de interfaz), al menos 1. */
    static int guiScale() {
        return Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()));
    }

    /** Pulso breve con entrada y salida suaves, escalado por el ajuste de movimiento. */
    public static float lightPulse(float phase, float motion) {
        if (motion <= 0f || phase <= 0f || phase >= 1f) return 0f;
        return ease(phase / .18f) * (1f - ease((phase - .18f) / .82f)) * motion;
    }

    public static float motion(Minecraft client) {
        float intensity = client.options.screenEffectScale().get().floatValue();
        float scaled = intensity * ClientSettings.motion().factor;
        return scaled > .05f ? Math.clamp(scaled, 0f, 1f) : 0f;
    }

    /**
     * Los menús piden cientos de textos por fotograma, casi siempre los mismos: se guardan el componente con la fuente
     * y su ancho (caché acotada; se vacía sola al llenarse).
     */
    private static final Map<String, Component> TEXTS = new HashMap<>();
    private static final Map<String, Integer> WIDTHS = new HashMap<>();

    public static Component text(String text) {
        Component cached = TEXTS.get(text);
        if (cached != null) return cached;
        if (TEXTS.size() > 1024) {
            TEXTS.clear();
            WIDTHS.clear();
        }
        cached = Component.literal(text).withStyle(style -> style.withFont(ARENA_FONT));
        TEXTS.put(text, cached);
        return cached;
    }

    /** Ancho del texto con la fuente de los menús (en caché). */
    public static int width(Font font, String text) {
        Integer cached = WIDTHS.get(text);
        if (cached != null) return cached;
        int width = font.width(text(text));
        WIDTHS.put(text, width);
        return width;
    }

    /** Tras recargar recursos (cambio de fuente o de escala), los anchos guardados dejan de valer. */
    public static void clearTextCache() {
        TEXTS.clear();
        WIDTHS.clear();
        FITS.clear();
    }

    private static final float MIN_TEXT_SCALE = .72f;
    private static final Map<String, String> FITS = new HashMap<>();

    /** El texto más largo que cabe en {@code maxWidth} acabando en «…» (búsqueda binaria; resultado en caché). */
    private static String ellipsize(Font font, String label, float maxWidth) {
        String key = label + '\u0000' + (int) maxWidth;
        String cached = FITS.get(key);
        if (cached != null) return cached;
        int lo = 0;
        int hi = label.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            String candidate = label.substring(0, mid).stripTrailing() + "…";
            if (font.width(Component.literal(candidate).withStyle(style -> style.withFont(ARENA_FONT))) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        String result = lo <= 0 ? "…" : label.substring(0, lo).stripTrailing() + "…";
        if (FITS.size() > 512) FITS.clear();
        FITS.put(key, result);
        return result;
    }

    public static void fittedText(GuiGraphics graphics, Font font, String label, int x, int y, int width, int color, boolean centered) {
        if (width <= 0 || label.isEmpty()) return;
        String shown = label;
        // Por debajo del 72 % la letra ya no se lee: los textos largos se cortan con «…» en lugar de encogerse más.
        // Los cortos (números, siglas) siguen encogiéndose para no perder información.
        if (label.length() > 6 && width(font, label) * MIN_TEXT_SCALE > width) shown = ellipsize(font, label, width / MIN_TEXT_SCALE);
        var caption = text(shown);
        float scale = Math.min(1f, width / (float) Math.max(1, width(font, shown)));
        graphics.pose().pushMatrix();
        scaleAround(graphics, x, y + 4, scale);
        if (centered) graphics.drawCenteredString(font, caption, x, y, color);
        else graphics.drawString(font, caption, x, y, color, false);
        graphics.pose().popMatrix();
    }

    private static double inset(int r, int row) {
        double dy = r - row - 0.5;
        return r - Math.sqrt(Math.max(0, r * r - dy * dy));
    }

    public static void round(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color) {
        roundGradient(g, x1, y1, x2, y2, r, color, color);
    }

    /**
     * Estilo angular de shooter competitivo: las «esquinas redondeadas» se dibujan como cortes en diagonal
     * arriba a la izquierda y abajo a la derecha. Con false vuelve el estilo redondeado.
     */
    private static final boolean ANGULAR = true;

    /** Rectángulo con esquinas (cortadas o redondeadas) y degradado vertical; ninguna fila se pinta dos veces. */
    public static void roundGradient(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int top, int bottom) {
        // Se dibuja en píxeles reales de pantalla: cortes y curvas suaves en vez de escalones de interfaz.
        int k = guiScale();
        if (k <= 1) {
            roundGradientRaw(g, x1, y1, x2, y2, r, top, bottom);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        roundGradientRaw(g, x1 * k, y1 * k, x2 * k, y2 * k, r * k, top, bottom);
        g.pose().popMatrix();
    }

    private static void roundGradientRaw(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int top, int bottom) {
        int h = y2 - y1;
        if (h <= 0 || x2 <= x1) return;
        r = Math.max(0, Math.min(r, Math.min((x2 - x1) / 2, h / 2)));
        if (ANGULAR) {
            for (int i = 0; i < r; i++) {
                int cut = r - i;
                int upper = mix(top, bottom, (i + .5f) / h);
                g.fill(x1 + cut, y1 + i, x2, y1 + i + 1, upper);
                g.fill(x1 + cut - 1, y1 + i, x1 + cut, y1 + i + 1, alpha(upper, .45f));
                int lower = mix(top, bottom, (h - i - .5f) / h);
                g.fill(x1, y2 - 1 - i, x2 - cut, y2 - i, lower);
                g.fill(x2 - cut, y2 - 1 - i, x2 - cut + 1, y2 - i, alpha(lower, .45f));
            }
            if (h - 2 * r > 0) {
                g.fillGradient(x1, y1 + r, x2, y2 - r, mix(top, bottom, (float) r / h), mix(top, bottom, (float) (h - r) / h));
            }
            return;
        }
        for (int i = 0; i < r; i++) {
            double edge = inset(r, i);
            cornerRow(g, x1, x2, y1 + i, edge, mix(top, bottom, (i + .5f) / h));
            cornerRow(g, x1, x2, y2 - 1 - i, edge, mix(top, bottom, (h - i - .5f) / h));
        }
        if (h - 2 * r > 0) {
            g.fillGradient(x1, y1 + r, x2, y2 - r, mix(top, bottom, (float) r / h), mix(top, bottom, (float) (h - r) / h));
        }
    }

    private static void cornerRow(GuiGraphics g, int x1, int x2, int y, double inset, int color) {
        int edge = (int) Math.ceil(inset);
        g.fill(x1 + edge, y, x2 - edge, y + 1, color);
        float coverage = (float) (edge - inset);
        if (coverage <= 0f) return;
        int softened = alpha(color, coverage);
        g.fill(x1 + edge - 1, y, x1 + edge, y + 1, softened);
        g.fill(x2 - edge, y, x2 - edge + 1, y + 1, softened);
    }

    /** Tarjeta con borde: el relleno interior va encima del borde, un píxel hacia dentro. */
    public static void framed(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int border, int top, int bottom) {
        round(g, x1, y1, x2, y2, r, border);
        roundGradient(g, x1 + 1, y1 + 1, x2 - 1, y2 - 1, Math.max(0, r - 1), top, bottom);
    }

    /** Sombra suave en tres capas. */
    public static void shadow(GuiGraphics g, int x1, int y1, int x2, int y2, int r) {
        round(g, x1 - 2, y1, x2 + 2, y2 + 5, r + 2, 0x18000000);
        round(g, x1 - 1, y1 + 1, x2 + 1, y2 + 3, r + 1, 0x28000000);
        round(g, x1, y1 + 1, x2, y2 + 2, r, 0x40000000);
    }

    public static final int OUTLINE = 0xFF303136;
    public static final int PANEL = 0xFF0B0C0E;
    public static final int PANEL_LIGHT = 0xFF15161A;
    public static final int PANEL_SHADE = 0xFF08090B;
    public static final int WELL = 0xFF0E0F12;
    public static final int WELL_EDGE = 0xFF27292F;
    public static final int BUTTON = 0xFF111216;
    public static final int BUTTON_LIGHT = 0xFF1C1E23;
    public static final int ACCENT = 0xFFCDA35C;
    public static final int ACCENT_LIGHT = 0xFFF5D595;
    public static final int ACCENT_EDGE = 0xFFAD8244;
    public static final int TEXT_DARK = 0xFFF5ECD9;
    public static final int TEXT_MUTED = 0xFFBFB39D;
    private static final Identifier GRAIN = Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/grain.png");
    private static final Identifier VIGNETTE = Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/vignette.png");

    /** Viñeta de cine: oscurece los bordes de la pantalla detrás de los menús (una sola textura estirada). */
    public static void vignette(GuiGraphics g, int width, int height, float strength) {
        if (strength <= .01f) return;
        g.pose().pushMatrix();
        g.pose().scale(width / 256f, height / 256f);
        g.blit(RenderPipelines.GUI_TEXTURED, VIGNETTE, 0, 0, 0f, 0f, 256, 256, 256, 256,
                alpha(0xFFFFFFFF, Math.min(1f, strength)));
        g.pose().popMatrix();
    }

    /**
     * Grano de cristal esmerilado sobre un rectángulo: la textura se repite a 1 texel por píxel real, recortada al
     * rectángulo. Con muy poca opacidad da textura de material y rompe las bandas de los degradados oscuros.
     */
    /** Lado de grain.png: con 256 px un panel a escala 3 necesita ~18 copias en vez de ~66. */
    private static final int GRAIN_SIZE = 256;

    public static void grain(GuiGraphics g, int x1, int y1, int x2, int y2, float strength) {
        grain(g, x1, y1, x2, y2, strength, 0);
    }

    public static void grain(GuiGraphics g, int x1, int y1, int x2, int y2, float strength, int phase) {
        if (strength <= .003f || x2 <= x1 || y2 <= y1) return;
        int k = guiScale();
        int color = alpha(0xFFFFFFFF, strength);
        g.enableScissor(x1, y1, x2, y2);
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int px1 = x1 * k - Math.floorMod(phase * 17, GRAIN_SIZE);
        int py1 = y1 * k - Math.floorMod(phase * 29, GRAIN_SIZE);
        int px2 = x2 * k;
        int py2 = y2 * k;
        for (int ty = py1; ty < py2; ty += GRAIN_SIZE) {
            for (int tx = px1; tx < px2; tx += GRAIN_SIZE) {
                g.blit(RenderPipelines.GUI_TEXTURED, GRAIN, tx, ty, 0f, 0f,
                        GRAIN_SIZE, GRAIN_SIZE, GRAIN_SIZE, GRAIN_SIZE, color);
            }
        }
        g.pose().popMatrix();
        g.disableScissor();
    }

    /** Sombra difusa grande bajo un panel (un brillo negro), como la de una ventana flotante. */
    public static void softShadow(GuiGraphics g, int x1, int y1, int x2, int y2, float strength) {
        if (strength <= .01f) return;
        float w = x2 - x1;
        float h = y2 - y1;
        glowEllipse(g, (x1 + x2) / 2f, (y1 + y2) / 2f + 10f, w * .86f, h * .9f, alpha(0xFF000000, .62f * strength));
    }

    /** Borde de luz: línea fina e iluminada bajo el canto superior, que se apaga en los extremos (cristal). */
    public static void rimLight(GuiGraphics g, int x1, int x2, int y, int color, float strength) {
        if (strength <= .01f) return;
        fadeLine(g, x1, x2, y, alpha(color, strength), .3f, .4f);
    }

    public static void well(GuiGraphics g, int x1, int y1, int x2, int y2, int r) {
        framed(g, x1, y1, x2, y2, r, WELL_EDGE, WELL, PANEL_SHADE);
    }

    public static void button(GuiGraphics g, int x1, int y1, int x2, int y2, int r, float h) {
        framed(g, x1, y1, x2, y2, r, mix(OUTLINE, ACCENT_EDGE, h * .65f),
                mix(BUTTON_LIGHT, 0xFF2D2A24, h), mix(BUTTON, 0xFF19191B, h));
    }

    /**
     * Foco de luz del color del modo en un escenario de skin: un resplandor elíptico que nace del suelo y un velo
     * suave arriba. Recortado al marco (esquinas cortadas incluidas) para que la luz nunca se salga de la tarjeta.
     */
    public static void stageGlow(GuiGraphics g, int x1, int y1, int x2, int y2, int accent, float strength) {
        int w = x2 - x1;
        int h = y2 - y1;
        if (w < 8 || h < 8) return;
        g.enableScissor(x1 + 1, y1 + 1, x2 - 1, y2 - 1);
        glowEllipse(g, (x1 + x2) / 2f, y2 - h * .12f, w * .62f, h * .58f, alpha(accent, Math.min(1f, .34f * strength)));
        if (ClientSettings.quality() != ClientSettings.Quality.LOW) {
            glowEllipse(g, x1 + w * .16f, y1 + h * .10f, w * .61f, h * .70f,
                    alpha(mix(accent, 0xFFFFFFFF, .24f), .10f * strength));
            glowEllipse(g, x2 - w * .08f, y1 + h * .48f, w * .39f, h * .61f, alpha(accent, .07f * strength));
        }
        float motion = motion(Minecraft.getInstance());
        if (motion > 0f && ClientSettings.quality() != ClientSettings.Quality.LOW) {
            float time = (System.nanoTime() % 3_600_000_000_000L) / 1_000_000_000f;
            float cx = (x1 + x2) / 2f;
            int ray = alpha(mix(accent, 0xFFFFFFFF, .45f), 1f);
            for (int i = 0; i < 4; i++) {
                float angle = -.40f + i * .27f + (float) Math.sin(time * .35f + i * 1.7f) * .06f;
                float pulse = .6f + .4f * (float) Math.sin(time * .8f + i * 2.3f);
                g.pose().pushMatrix();
                g.pose().translate(cx + (i - 1.5f) * w * .08f, y1 - 2);
                g.pose().rotate(angle);
                glowEllipse(g, 0f, h * .55f, Math.max(4f, w * .07f), h * .62f, alpha(ray, .055f * strength * pulse * motion));
                g.pose().popMatrix();
            }
        }
        g.disableScissor();
        sheen(g, x1 + 1, y1 + 1, x2 - 1, y1 + Math.min(28, h / 3), 7, accent, .08f * strength);
    }

    /**
     * Velo de luz que se apaga hacia abajo (curva suave, no lineal) respetando la esquina superior cortada o
     * redondeada de la tarjeta. Se pinta en píxeles reales para que el degradado no tenga escalones.
     */
    public static void sheen(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color, float strength) {
        if (y2 <= y1 || x2 <= x1 || strength <= .005f) return;
        int k = guiScale();
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int px1 = x1 * k;
        int px2 = x2 * k;
        int top = y1 * k;
        int rows = (y2 - y1) * k;
        int radius = Math.min(r * k, rows);
        // Filas de la esquina (cortada o redondeada) una a una…
        for (int i = 0; i < radius; i++) {
            float a = sheenAlpha(strength, i + .5f, rows);
            if (a < .002f) continue;
            int cut = ANGULAR ? radius - i : (int) Math.ceil(inset(radius, i));
            g.fill(px1 + cut, top + i, px2, top + i + 1, alpha(color, a));
        }
        // …y el resto en 6 bandas de degradado que siguen la curva.
        int bands = 6;
        int rest = rows - radius;
        for (int b = 0; b < bands && rest > 0; b++) {
            int from = radius + rest * b / bands;
            int to = radius + rest * (b + 1) / bands;
            if (to <= from) continue;
            float aTop = sheenAlpha(strength, from, rows);
            float aBottom = sheenAlpha(strength, to, rows);
            if (aTop < .002f && aBottom < .002f) continue;
            g.fillGradient(px1, top + from, px2, top + to, alpha(color, aTop), alpha(color, aBottom));
        }
        g.pose().popMatrix();
    }

    private static float sheenAlpha(float strength, float row, int rows) {
        float t = Math.clamp(1f - row / rows, 0f, 1f);
        return strength * t * t * (3f - 2f * t);
    }

    /** Haz de luz vertical con bordes laterales difuminados (sin cantos de rectángulo). */
    public static void beam(GuiGraphics g, float cx, int y1, int y2, float half, int color, float alphaTop, float alphaBottom) {
        if (y2 <= y1 || half < 1f || Math.max(alphaTop, alphaBottom) <= .005f) return;
        int k = guiScale();
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int from = (int) Math.floor((cx - half) * k);
        int to = (int) Math.ceil((cx + half) * k);
        float span = half * k;
        // Columnas de 2 px reales: el borde sigue siendo suave y se dibuja la mitad de rectángulos.
        for (int x = from; x < to; x += 2) {
            float u = (x + 1f - cx * k) / span;
            if (u <= -1f || u >= 1f) continue;
            float f = (1f - u * u) * (1f - u * u);
            g.fillGradient(x, y1 * k, Math.min(x + 2, to), y2 * k, alpha(color, alphaTop * f), alpha(color, alphaBottom * f));
        }
        g.pose().popMatrix();
    }

    /** Línea horizontal de 1 px que se desvanece hacia los dos extremos. */
    public static void beamH(GuiGraphics g, int x1, int x2, int y, int color) {
        fadeLine(g, x1, x2, y, color, .5f, .5f);
    }

    /**
     * Línea horizontal de 1 px con entrada y salida suaves: {@code fadeIn} y {@code fadeOut} son la fracción del
     * largo que tarda en encenderse y apagarse ({@code fillGradient} solo degrada en vertical).
     */
    public static void fadeLine(GuiGraphics g, int x1, int x2, int y, int color, float fadeIn, float fadeOut) {
        int length = x2 - x1;
        if (length <= 0 || ((color >>> 24) & 0xFF) == 0) return;
        int k = guiScale();
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int total = length * k;
        // Tramos de 2 px reales: suficiente para un degradado limpio con la mitad de rectángulos.
        for (int i = 0; i < total; i += 2) {
            float t = (i + 1f) / total;
            float a = 1f;
            if (fadeIn > 0f && t < fadeIn) a = t / fadeIn;
            if (fadeOut > 0f && t > 1f - fadeOut) a = Math.min(a, (1f - t) / fadeOut);
            a = a * a * (3f - 2f * a);
            if (a > .01f) g.fill(x1 * k + i, y * k, Math.min(x1 * k + i + 2, x2 * k), (y + 1) * k, alpha(color, a));
        }
        g.pose().popMatrix();
    }

    /** Brillo radial estirado: {@link #glow} con radios horizontal y vertical distintos. */
    public static void glowEllipse(GuiGraphics g, float cx, float cy, float rx, float ry, int color) {
        if (rx < 2f || ry < 2f || ((color >>> 24) & 0xFF) == 0) return;
        g.pose().pushMatrix();
        g.pose().translate(cx - rx, cy - ry);
        g.pose().scale(rx * 2f / 256f, ry * 2f / 256f);
        g.blit(RenderPipelines.GUI_TEXTURED, GLOW, 0, 0, 0f, 0f, 256, 256, 256, 256, color);
        g.pose().popMatrix();
    }

    /** Anillo (o disco si {@code thickness >= radius}) dibujado por filas, con el borde exterior suavizado. */
    public static void ring(GuiGraphics g, float cx, float cy, float radius, float thickness, int color) {
        int k = guiScale();
        // Con la transformación aplastada en vertical (peanas, sombras y ondas en el suelo) muchas filas caen en el
        // mismo píxel: se dibuja una de cada «stride», más alta.
        // Cada fila del dibujo ocupa |m11| píxeles reales (ya sea en el espacio de interfaz con k = 1 o en el físico).
        float squash = Math.abs(g.pose().m11());
        int stride = squash >= 1f ? 1 : Math.max(1, (int) (1f / Math.max(.05f, squash)));
        if (k <= 1) {
            ringRaw(g, cx, cy, radius, thickness, color, stride);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        ringRaw(g, cx * k, cy * k, radius * k, thickness * k, color, stride);
        g.pose().popMatrix();
    }

    private static void ringRaw(GuiGraphics g, float cx, float cy, float radius, float thickness, int color, int stride) {
        if (radius < 1f || ((color >>> 24) & 0xFF) == 0) return;
        float inner = Math.max(0f, radius - thickness);
        int top = (int) Math.floor(cy - radius);
        int bottom = (int) Math.ceil(cy + radius);
        for (int y = top; y < bottom; y += stride) {
            float dy = y + stride / 2f - cy;
            float outerHalf = (float) Math.sqrt(Math.max(0f, radius * radius - dy * dy));
            if (outerHalf <= 0f) continue;
            int x1 = Math.round(cx - outerHalf);
            int x2 = Math.round(cx + outerHalf);
            int y2 = Math.min(bottom, y + stride);
            if (Math.abs(dy) >= inner) {
                g.fill(x1, y, x2, y2, color);
                continue;
            }
            float innerHalf = (float) Math.sqrt(inner * inner - dy * dy);
            int i1 = Math.round(cx - innerHalf);
            int i2 = Math.round(cx + innerHalf);
            if (i1 > x1) g.fill(x1, y, i1, y2, color);
            if (x2 > i2) g.fill(i2, y, x2, y2, color);
        }
    }

    /**
     * Arco de anillo entre las fracciones {@code from} y {@code to} (0 = arriba, sentido horario, 1 = vuelta
     * completa). Se pinta por tramos horizontales contiguos para no emitir un rectángulo por píxel.
     */
    static void arc(GuiGraphics g, float cx, float cy, float radius, float thickness, float from, float to, int color) {
        if (to - from <= 0f) return;
        arcs(g, cx, cy, radius, thickness, new float[] {from, to}, new int[] {0, color});
    }

    /**
     * Varios arcos seguidos en una sola pasada: el tramo i va de {@code stops[i - 1]} a {@code stops[i]} con
     * {@code colors[i]} (colors[0] se ignora; un color con alfa 0 deja el hueco). Solo los píxeles del anillo
     * calculan ángulo, y cada fila se emite en tramos del mismo color.
     */
    public static void arcs(GuiGraphics g, float cx, float cy, float radius, float thickness, float[] stops, int[] colors) {
        int k = guiScale();
        if (k <= 1) {
            arcsRaw(g, cx, cy, radius, thickness, stops, colors);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        arcsRaw(g, cx * k, cy * k, radius * k, thickness * k, stops, colors);
        g.pose().popMatrix();
    }

    /**
     * Arcos de anillo dibujados como tramos cortos girados a lo largo de la circunferencia (un rectángulo cada ~2 px
     * de arco). Antes se evaluaba un atan2 por cada píxel del cuadro: ~19 000 por anillo y fotograma.
     */
    private static void arcsRaw(GuiGraphics g, float cx, float cy, float radius, float thickness, float[] stops, int[] colors) {
        if (radius < 1f || stops.length < 2) return;
        float width = Math.min(thickness, radius);
        float mid = radius - width / 2f;
        float circumference = (float) (Math.PI * 2 * mid);
        int half = Math.max(1, Math.round(width / 2f));
        for (int i = 1; i < stops.length; i++) {
            int color = colors[i];
            if ((color >>> 24) == 0) continue;
            float from = Math.max(0f, stops[i - 1]);
            float to = Math.min(1f, stops[i]);
            if (to <= from) continue;
            float length = (to - from) * circumference;
            int pieces = Math.max(1, (int) Math.ceil(length / 2f));
            float step = (to - from) / pieces;
            float piece = length / pieces;
            for (int k = 0; k < pieces; k++) {
                double angle = (from + step * (k + .5f)) * Math.PI * 2;
                float x = cx + (float) Math.sin(angle) * mid;
                float y = cy - (float) Math.cos(angle) * mid;
                g.pose().pushMatrix();
                g.pose().translate(x, y);
                g.pose().rotate((float) angle);
                int reach = (int) Math.ceil(piece / 2f + .5f);
                g.fill(-reach, -half, reach, half, color);
                g.pose().popMatrix();
            }
        }
    }

    /** Línea de {@code width} px entre dos puntos: un solo rectángulo girado, en píxeles reales. */
    public static void line(GuiGraphics g, float x1, float y1, float x2, float y2, int width, int color) {
        int k = guiScale();
        if (k <= 1) {
            lineRaw(g, x1, y1, x2, y2, width, color);
            return;
        }
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        lineRaw(g, x1 * k, y1 * k, x2 * k, y2 * k, width * k, color);
        g.pose().popMatrix();
    }

    /**
     * Un solo rectángulo girado por línea (antes se pintaba un cuadrado por píxel: las grietas de la entrada de Crystal
     * llegaban a ~25 000 rectángulos por fotograma y daban tirones).
     */
    private static void lineRaw(GuiGraphics g, float x1, float y1, float x2, float y2, int width, int color) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.hypot(dx, dy);
        int half = width / 2;
        if (length < .5f) {
            int x = Math.round(x1);
            int y = Math.round(y1);
            g.fill(x - half, y - half, x - half + width, y - half + width, color);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate((float) Math.atan2(dy, dx));
        g.fill(0, -half, Math.max(1, Math.round(length)), width - half, color);
        g.pose().popMatrix();
    }

    private static final Identifier GLOW =
            Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/glow.png");

    /**
     * Brillo radial suave de radio {@code radius} teñido con {@code color} (su alfa es la intensidad en el centro).
     * Es una sola textura escalada: mucho más barato que pintar discos fila a fila y con un degradado más limpio.
     */
    public static void glow(GuiGraphics g, float cx, float cy, float radius, int color) {
        if (radius < 2f || ((color >>> 24) & 0xFF) == 0) return;
        g.pose().pushMatrix();
        g.pose().translate(cx - radius, cy - radius);
        float scale = radius * 2f / 256f;
        g.pose().scale(scale, scale);
        g.blit(RenderPipelines.GUI_TEXTURED, GLOW, 0, 0, 0f, 0f, 256, 256, 256, 256, color);
        g.pose().popMatrix();
    }

    /**
     * Luz que recorre el borde de un rectángulo: un tramo brillante de {@code length} px en la posición
     * {@code t} (0..1) del perímetro, con cola que se apaga.
     */
    public static void borderRunner(GuiGraphics g, int x1, int y1, int x2, int y2, float t, int color, float strength, int length) {
        int w = x2 - x1 - 1;
        int h = y2 - y1 - 1;
        int perimeter = 2 * (w + h);
        if (perimeter <= 0 || strength <= .02f) return;
        int head = Math.round(((t % 1f) + 1f) % 1f * perimeter);
        // Tramos de 3 px: la misma cola con un tercio de rectángulos.
        for (int i = 0; i < length; i += 3) {
            int p = Math.floorMod(head - i, perimeter);
            int px;
            int py;
            if (p < w) { px = x1 + p; py = y1; }
            else if (p < w + h) { px = x2 - 1; py = y1 + (p - w); }
            else if (p < 2 * w + h) { px = x2 - 1 - (p - w - h); py = y2 - 1; }
            else { px = x1; py = y2 - 1 - (p - 2 * w - h); }
            float fade = 1f - i / (float) length;
            int c = alpha(color, strength * fade * fade);
            if (p < w) g.fill(px - 2, py, px + 1, py + 1, c);
            else if (p < w + h) g.fill(px, py - 2, px + 1, py + 1, c);
            else if (p < 2 * w + h) g.fill(px, py, px + 3, py + 1, c);
            else g.fill(px, py, px + 1, py + 3, c);
        }
    }

    /** Contorno rectangular de 1 px. */
    public static void outline(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y1 + 1, color);
        g.fill(x1, y2 - 1, x2, y2, color);
        g.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        g.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** Barra de progreso fina con extremos redondeados. */
    public static void progress(GuiGraphics g, int x1, int y, int x2, float value, int color) {
        if (x2 - x1 < 6) return;
        round(g, x1, y, x2, y + 3, 1, 0x30FFFFFF);
        int fill = x1 + Math.round((x2 - x1) * Math.clamp(value, 0f, 1f));
        if (fill > x1 + 1) round(g, x1, y, fill, y + 3, 1, color);
    }

    /** Tiempo como «m:ss». Se llama en cada fotograma, así que evita String.format. */
    public static String clock(int seconds) {
        int time = Math.max(0, seconds);
        int rest = time % 60;
        return time / 60 + (rest < 10 ? ":0" : ":") + rest;
    }

    public static int mix(int from, int to, float t) {
        t = Math.clamp(t, 0f, 1f);
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = (from >>> shift) & 0xFF;
            int b = (to >>> shift) & 0xFF;
            out |= Math.round(a + (b - a) * t) << shift;
        }
        return out;
    }

    public static int alpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.clamp(factor, 0f, 1f));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /**
     * Muelle amortiguado al estilo iOS: va de 0 a 1, se pasa un ~6 % hacia los 0,2 s y se asienta
     * hacia los 0,4 s. {@code seconds} es el tiempo desde el inicio.
     */
    public static float spring(float seconds) {
        if (seconds <= 0f) return 0f;
        if (seconds >= 0.6f) return 1f;
        return 1f - (float) (Math.exp(-14 * seconds) * Math.cos(16 * seconds));
    }

    /** Escala {@code pose} alrededor de un punto. */
    public static void scaleAround(GuiGraphics g, float cx, float cy, float scale) {
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        g.pose().translate(-cx, -cy);
    }

    /** Curva de salida suave (cúbica). */
    public static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        float r = 1f - t;
        return 1f - r * r * r;
    }
}
