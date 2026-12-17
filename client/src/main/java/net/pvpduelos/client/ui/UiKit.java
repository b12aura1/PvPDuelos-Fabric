package net.pvpduelos.client.ui;

import java.text.NumberFormat;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.pvpduelos.client.ClientSettings;

/** Primitivas de dibujo con esquinas redondeadas y una única curva de animación compartida. */
public final class UiKit {
    private static final Map<ClientSettings.MenuFont, FontDescription> MENU_FONTS =
            new EnumMap<>(ClientSettings.MenuFont.class);
    static {
        for (var font : ClientSettings.MenuFont.values()) {
            MENU_FONTS.put(font, new FontDescription.Resource(Identifier.parse(font.resource)));
        }
    }
    /** Cifras de marcador (segmentos biselados); el resto cae en la fuente arena. */
    private static final FontDescription SCORE_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("pvpduelos", "score"));
    private static final Map<String, Component> SCORE_TEXTS = textCache(256);

    public static Component scoreText(String text) {
        Component cached = SCORE_TEXTS.get(text);
        if (cached != null) return cached;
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
    public static void rolling(GuiGraphicsExtractor g, Font font, float value, float x, float y, float scale, int color, int shadow) {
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
                g.text(font, scoreText(glyph), 1, 1, shadow, false);
                g.text(font, scoreText(glyph), 0, 0, color, false);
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
        return ClientSettings.motion().factor;
    }

    public static float menuMotion(Minecraft client) {
        return ClientSettings.transition() == ClientSettings.MenuTransition.INSTANT ? 0f : motion(client);
    }

    public static float menuOffset(float phase, float strength) {
        return arrivalOffset(phase, ClientSettings.transition().recoil * strength) * strength;
    }

    /**
     * Los menús piden cientos de textos por fotograma, casi siempre los mismos: se guardan el componente con la fuente
     * y su ancho en cachés acotadas que conservan primero los textos usados recientemente.
     */
    private static final Map<String, Component> TEXTS = textCache(1024);
    private static final Map<String, Integer> WIDTHS = textCache(1024);

    private static <K, V> Map<K, V> textCache(int capacity) {
        return new LinkedHashMap<K, V>(16, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > capacity;
            }
        };
    }

    public static Component text(String text) {
        Component cached = TEXTS.get(text);
        if (cached != null) return cached;
        cached = fontSample(text, ClientSettings.menuFont());
        TEXTS.put(text, cached);
        return cached;
    }

    public static Component fontSample(String label, ClientSettings.MenuFont font) {
        return Component.literal(label).withStyle(style -> style.withFont(MENU_FONTS.get(font)));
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
    private static int fontRevision;

    public static int fontRevision() {
        return fontRevision;
    }

    public static void clearTextCache() {
        fontRevision++;
        TEXTS.clear();
        WIDTHS.clear();
        FITS.clear();
    }

    private static final float MIN_TEXT_SCALE = .72f;
    private record Fit(String label, int width) {}
    private static final Map<Fit, String> FITS = textCache(512);

    /** El texto más largo que cabe en {@code maxWidth} acabando en «…» (búsqueda binaria; resultado en caché). */
    private static String ellipsize(Font font, String label, float maxWidth) {
        Fit key = new Fit(label, (int) maxWidth);
        String cached = FITS.get(key);
        if (cached != null) return cached;
        int lo = 0;
        int hi = label.codePointCount(0, label.length());
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            String candidate = label.substring(0, label.offsetByCodePoints(0, mid)).stripTrailing() + "…";
            if (font.width(fontSample(candidate, ClientSettings.menuFont())) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        String result = lo <= 0 ? "…" : label.substring(0, label.offsetByCodePoints(0, lo)).stripTrailing() + "…";
        FITS.put(key, result);
        return result;
    }

    public static void fittedText(GuiGraphicsExtractor graphics, Font font, String label, int x, int y, int width, int color, boolean centered) {
        if (width <= 0 || label.isEmpty()) return;
        String shown = label;
        int textWidth = width(font, label);
        // Por debajo del 72 % la letra ya no se lee: los textos largos se cortan con «…» en lugar de encogerse más.
        // Los cortos (números, siglas) siguen encogiéndose para no perder información.
        if (label.length() > 6 && textWidth * MIN_TEXT_SCALE > width) {
            shown = ellipsize(font, label, width / MIN_TEXT_SCALE);
            textWidth = width(font, shown);
        }
        var caption = text(shown);
        boolean scaled = textWidth > width;
        if (scaled) {
            graphics.pose().pushMatrix();
            scaleAround(graphics, x, y + 4, width / (float) textWidth);
        }
        if (centered) graphics.centeredText(font, caption, x, y, color);
        else graphics.text(font, caption, x, y, color, false);
        if (scaled) graphics.pose().popMatrix();
    }

    private static double inset(int r, int row) {
        double dy = r - row - 0.5;
        return r - Math.sqrt(Math.max(0, r * r - dy * dy));
    }

    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
        roundGradient(g, x1, y1, x2, y2, r, color, color);
    }

    /**
     * Estilo angular de shooter competitivo: las «esquinas redondeadas» se dibujan como cortes en diagonal
     * arriba a la izquierda y abajo a la derecha. Con false vuelve el estilo redondeado.
     */
    private static final boolean ANGULAR = false;
    private static final Identifier PANEL_MASK = Identifier.fromNamespaceAndPath("pvpduelos", "textures/gui/panel_mask.png");
    private static final int PANEL_CORNER = 64;
    private static final int PANEL_MASK_SIZE = 3 * PANEL_CORNER;

    /** Rectángulo con esquinas (cortadas o redondeadas) y degradado vertical; ninguna fila se pinta dos veces. */
    public static void roundGradient(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int top, int bottom) {
        if (x2 <= x1 || y2 <= y1 || ((top | bottom) >>> 24) == 0) return;
        if (r <= 0) {
            if (top == bottom) g.fill(x1, y1, x2, y2, top);
            else g.fillGradient(x1, y1, x2, y2, top, bottom);
            return;
        }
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

    private static void roundGradientRaw(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int top, int bottom) {
        int h = y2 - y1;
        if (h <= 0 || x2 <= x1 || ((top | bottom) >>> 24) == 0) return;
        boolean flat = top == bottom;
        r = Math.max(0, Math.min(r, Math.min((x2 - x1) / 2, h / 2)));
        if (ANGULAR) {
            for (int i = 0; i < r; i++) {
                int cut = r - i;
                int upper = flat ? top : mix(top, bottom, (i + .5f) / h);
                g.fill(x1 + cut, y1 + i, x2, y1 + i + 1, upper);
                g.fill(x1 + cut - 1, y1 + i, x1 + cut, y1 + i + 1, alpha(upper, .45f));
                int lower = flat ? top : mix(top, bottom, (h - i - .5f) / h);
                g.fill(x1, y2 - 1 - i, x2 - cut, y2 - i, lower);
                g.fill(x2 - cut, y2 - 1 - i, x2 - cut + 1, y2 - i, alpha(lower, .45f));
            }
            if (h - 2 * r > 0) {
                if (flat) g.fill(x1, y1 + r, x2, y2 - r, top);
                else g.fillGradient(x1, y1 + r, x2, y2 - r,
                        mix(top, bottom, (float) r / h), mix(top, bottom, (float) (h - r) / h));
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

    private static void cornerRow(GuiGraphicsExtractor g, int x1, int x2, int y, double inset, int color) {
        int edge = (int) Math.ceil(inset);
        g.fill(x1 + edge, y, x2 - edge, y + 1, color);
        float coverage = (float) (edge - inset);
        if (coverage <= 0f) return;
        int softened = alpha(color, coverage);
        g.fill(x1 + edge - 1, y, x1 + edge, y + 1, softened);
        g.fill(x2 - edge, y, x2 - edge + 1, y + 1, softened);
    }

    /** Tarjeta con borde: el relleno interior va encima del borde, un píxel hacia dentro. */
    public static void framed(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int border, int top, int bottom) {
        var theme = ClientSettings.menuTheme();
        if (theme != ClientSettings.MenuTheme.BLACK_GOLD) {
            r = Math.round(r * theme.rounding);
            border = tintSurface(border, theme.accent, .19f);
            top = tintSurface(top, theme.surface, .57f);
            bottom = tintSurface(bottom, theme.shade, .70f);
        }
        if (r <= 1) {
            round(g, x1, y1, x2, y2, r, border);
            roundGradient(g, x1 + 1, y1 + 1, x2 - 1, y2 - 1, 0, top, bottom);
            return;
        }
        int highlight = mix(border, (border & 0xFF000000) | 0x00F5E3C1, .14f);
        int shade = mix(border, border & 0xFF000000, .22f);
        panelMask(g, x1, y1, x2, y2, r, highlight, shade);
        panelMask(g, x1 + 1, y1 + 1, x2 - 1, y2 - 1, r - 1, top, bottom);
    }

    private static int tintSurface(int original, int tint, float amount) {
        return mix(original, (original & 0xFF000000) | (tint & 0x00FFFFFF), amount);
    }

    private static void panelMask(GuiGraphicsExtractor g, int x, int y, int right, int bottom, int radius, int top, int base) {
        int w = right - x, h = bottom - y;
        if (w <= 0 || h <= 0 || ((top | base) >>> 24) == 0) return;
        int r = Math.min(radius, Math.min(w, h) / 2);
        if (r <= 0) {
            g.fillGradient(x, y, right, bottom, top, base);
            return;
        }
        int upper = mix(top, base, .5f * r / h);
        int lower = mix(top, base, 1f - .5f * r / h);
        corner(g, x, y, r, 0, 0, upper);
        corner(g, right - r, y, r, 2 * PANEL_CORNER, 0, upper);
        corner(g, x, bottom - r, r, 0, 2 * PANEL_CORNER, lower);
        corner(g, right - r, bottom - r, r, 2 * PANEL_CORNER, 2 * PANEL_CORNER, lower);
        if (w > 2 * r) {
            g.fill(x + r, y, right - r, y + r, upper);
            g.fill(x + r, bottom - r, right - r, bottom, lower);
        }
        if (h > 2 * r) g.fillGradient(x, y + r, right, bottom - r, upper, lower);
    }

    private static void corner(GuiGraphicsExtractor g, int x, int y, int radius, int u, int v, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(radius / (float) PANEL_CORNER, radius / (float) PANEL_CORNER);
        g.blit(RenderPipelines.GUI_TEXTURED, PANEL_MASK, 0, 0, u, v,
                PANEL_CORNER, PANEL_CORNER, PANEL_MASK_SIZE, PANEL_MASK_SIZE, color);
        g.pose().popMatrix();
    }

    /** Sombra suave en tres capas. */
    public static void shadow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r) {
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
    public static void vignette(GuiGraphicsExtractor g, int width, int height, float strength) {
        if (strength <= .01f) return;
        g.pose().pushMatrix();
        g.pose().scale(width / 256f, height / 256f);
        g.blit(RenderPipelines.GUI_TEXTURED, VIGNETTE, 0, 0, 0f, 0f, 256, 256, 256, 256,
                alpha(0xFFFFFFFF, Math.min(1f, strength)));
        g.pose().popMatrix();
    }

    /** Darkens the world around the focal point while keeping the scene visible through the center. */
    public static void cinemaBackdrop(GuiGraphicsExtractor g, int width, int height, float focusX, float focusY,
            int accent, float exposure, float opacity) {
        if (width <= 0 || height <= 0 || opacity <= .01f) return;
        int upper = mix(0x58090A0D, 0xBF09090D, exposure);
        int lower = mix(0x99060709, 0xE407080A, exposure);
        var theme = ClientSettings.menuTheme();
        if (theme != ClientSettings.MenuTheme.BLACK_GOLD) {
            upper = tintSurface(upper, theme.surface, .52f);
            lower = tintSurface(lower, theme.shade, .64f);
        }
        g.fillGradient(0, 0, width, height, alpha(upper, opacity), alpha(lower, opacity));
        vignette(g, width, height, opacity * (.60f + .20f * exposure));
        if (ClientSettings.ambient() && ClientSettings.quality() != ClientSettings.Quality.LOW) {
            glowEllipse(g, focusX, focusY, width * .52f, height * .55f,
                    alpha(mix(PANEL_LIGHT, accent, .35f), opacity * .24f));
        }
    }

    /**
     * Grano de cristal esmerilado sobre un rectángulo: la textura se repite a 1 texel por píxel real, recortada al
     * rectángulo. Con muy poca opacidad da textura de material y rompe las bandas de los degradados oscuros.
     */
    /** Lado de grain.png: con 256 px un panel a escala 3 necesita ~18 copias en vez de ~66. */
    private static final int GRAIN_SIZE = 256;

    public static void grain(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float strength) {
        grain(g, x1, y1, x2, y2, strength, 0);
    }

    public static void grain(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float strength, int phase) {
        if (strength <= .003f || x2 <= x1 || y2 <= y1) return;
        int k = guiScale();
        int color = alpha(0xFFFFFFFF, strength);
        g.pose().pushMatrix();
        g.pose().scale(1f / k, 1f / k);
        int px1 = x1 * k;
        int py1 = y1 * k;
        int px2 = x2 * k;
        int py2 = y2 * k;
        int firstU = Math.floorMod(phase * 17, GRAIN_SIZE);
        int v = Math.floorMod(phase * 29, GRAIN_SIZE);
        // Crop edge tiles in texture coordinates so the grain needs no additional scissor.
        for (int ty = py1; ty < py2; ) {
            int tileHeight = Math.min(GRAIN_SIZE - v, py2 - ty);
            int u = firstU;
            for (int tx = px1; tx < px2; ) {
                int tileWidth = Math.min(GRAIN_SIZE - u, px2 - tx);
                g.blit(RenderPipelines.GUI_TEXTURED, GRAIN, tx, ty, u, v,
                        tileWidth, tileHeight, GRAIN_SIZE, GRAIN_SIZE, color);
                tx += tileWidth;
                u = 0;
            }
            ty += tileHeight;
            v = 0;
        }
        g.pose().popMatrix();
    }

    /** Sombra difusa grande bajo un panel (un brillo negro), como la de una ventana flotante. */
    public static void softShadow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float strength) {
        if (strength <= .01f) return;
        float w = x2 - x1;
        float h = y2 - y1;
        glowEllipse(g, (x1 + x2) / 2f, (y1 + y2) / 2f + 10f, w * .86f, h * .9f, alpha(0xFF000000, .62f * strength));
    }

    /** Borde de luz: línea fina e iluminada bajo el canto superior, que se apaga en los extremos (cristal). */
    public static void rimLight(GuiGraphicsExtractor g, int x1, int x2, int y, int color, float strength) {
        if (strength <= .01f) return;
        fadeLine(g, x1, x2, y, alpha(color, strength), .3f, .4f);
    }

    public static void well(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r) {
        framed(g, x1, y1, x2, y2, r, WELL_EDGE, WELL, PANEL_SHADE);
    }

    public static void button(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, float h) {
        framed(g, x1, y1, x2, y2, r, mix(OUTLINE, ACCENT_EDGE, h * .65f),
                mix(BUTTON_LIGHT, 0xFF2D2A24, h), mix(BUTTON, 0xFF19191B, h));
    }

    /**
     * Foco de luz del color del modo en un escenario de skin: un resplandor elíptico que nace del suelo y un velo
     * suave arriba. Recortado al marco (esquinas cortadas incluidas) para que la luz nunca se salga de la tarjeta.
     */
    public static void stageGlow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int accent, float strength) {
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
    public static void sheen(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color, float strength) {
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
    public static void beam(GuiGraphicsExtractor g, float cx, int y1, int y2, float half, int color, float alphaTop, float alphaBottom) {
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
    public static void beamH(GuiGraphicsExtractor g, int x1, int x2, int y, int color) {
        fadeLine(g, x1, x2, y, color, .5f, .5f);
    }

    /**
     * Línea horizontal de 1 px con entrada y salida suaves: {@code fadeIn} y {@code fadeOut} son la fracción del
     * largo que tarda en encenderse y apagarse ({@code fillGradient} solo degrada en vertical).
     */
    public static void fadeLine(GuiGraphicsExtractor g, int x1, int x2, int y, int color, float fadeIn, float fadeOut) {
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
    public static void glowEllipse(GuiGraphicsExtractor g, float cx, float cy, float rx, float ry, int color) {
        if (rx < 2f || ry < 2f || ((color >>> 24) & 0xFF) == 0) return;
        g.pose().pushMatrix();
        g.pose().translate(cx - rx, cy - ry);
        g.pose().scale(rx * 2f / 256f, ry * 2f / 256f);
        g.blit(RenderPipelines.GUI_TEXTURED, GLOW, 0, 0, 0f, 0f, 256, 256, 256, 256, color);
        g.pose().popMatrix();
    }

    /** Dibuja un destello dentro del control y omite los que quedan fuera. */
    public static void clippedGlow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2,
            float cx, float cy, float rx, float ry, int color) {
        if (x2 <= x1 || y2 <= y1 || rx < 2f || ry < 2f || (color >>> 24) == 0
                || cx + rx <= x1 || cx - rx >= x2 || cy + ry <= y1 || cy - ry >= y2) return;
        boolean needsClip = cx - rx < x1 || cx + rx > x2 || cy - ry < y1 || cy + ry > y2;
        if (needsClip) g.enableScissor(x1, y1, x2, y2);
        glowEllipse(g, cx, cy, rx, ry, color);
        if (needsClip) g.disableScissor();
    }

    /** Anillo (o disco si {@code thickness >= radius}) dibujado por filas, con el borde exterior suavizado. */
    public static void ring(GuiGraphicsExtractor g, float cx, float cy, float radius, float thickness, int color) {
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

    private static void ringRaw(GuiGraphicsExtractor g, float cx, float cy, float radius, float thickness, int color, int stride) {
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
    static void arc(GuiGraphicsExtractor g, float cx, float cy, float radius, float thickness, float from, float to, int color) {
        if (to - from <= 0f) return;
        arcs(g, cx, cy, radius, thickness, new float[] {from, to}, new int[] {0, color});
    }

    /**
     * Varios arcos seguidos en una sola pasada: el tramo i va de {@code stops[i - 1]} a {@code stops[i]} con
     * {@code colors[i]} (colors[0] se ignora; un color con alfa 0 deja el hueco). Solo los píxeles del anillo
     * calculan ángulo, y cada fila se emite en tramos del mismo color.
     */
    public static void arcs(GuiGraphicsExtractor g, float cx, float cy, float radius, float thickness, float[] stops, int[] colors) {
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
    private static void arcsRaw(GuiGraphicsExtractor g, float cx, float cy, float radius, float thickness, float[] stops, int[] colors) {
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
    public static void line(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, int width, int color) {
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
    private static void lineRaw(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, int width, int color) {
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
    public static void glow(GuiGraphicsExtractor g, float cx, float cy, float radius, int color) {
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
    public static void borderRunner(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float t, int color, float strength, int length) {
        int w = x2 - x1 - 1;
        int h = y2 - y1 - 1;
        if (w <= 0 || h <= 0 || strength <= .02f || length <= 0) return;
        int perimeter = 2 * (w + h);
        int p = Math.round(((t % 1f) + 1f) % 1f * perimeter) % perimeter;
        int trail = Math.min(length, perimeter);
        for (int distance = 0; distance < trail; ) {
            float fade = 1f - distance / (float) length;
            int tint = alpha(color, strength * fade * fade);
            if ((tint >>> 24) == 0) break;
            int step = Math.min(3, trail - distance);
            // Corta exactamente en la esquina para girar con el siguiente tramo.
            if (p < w) {
                step = Math.min(step, p + 1);
                g.fill(x1 + p - step + 1, y1, x1 + p + 1, y1 + 1, tint);
            } else if (p < w + h) {
                int row = p - w;
                step = Math.min(step, row + 1);
                g.fill(x2 - 1, y1 + row - step + 1, x2, y1 + row + 1, tint);
            } else if (p < 2 * w + h) {
                int column = p - w - h;
                step = Math.min(step, column + 1);
                g.fill(x2 - 1 - column, y2 - 1, x2 - 1 - column + step, y2, tint);
            } else {
                int row = p - 2 * w - h;
                step = Math.min(step, row + 1);
                g.fill(x1, y2 - 1 - row, x1 + 1, y2 - 1 - row + step, tint);
            }
            distance += step;
            p -= step;
            if (p < 0) p += perimeter;
        }
    }

    /** Contorno rectangular de 1 px. */
    public static void outline(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y1 + 1, color);
        g.fill(x1, y2 - 1, x2, y2, color);
        g.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        g.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** Barra de progreso fina con extremos redondeados. */
    public static void progress(GuiGraphicsExtractor g, int x1, int y, int x2, float value, int color) {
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
        if (from == to || t <= 0f) return from;
        if (t >= 1f) return to;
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
    public static void scaleAround(GuiGraphicsExtractor g, float cx, float cy, float scale) {
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        g.pose().translate(-cx, -cy);
    }

    /** Entrada de superficies con velocidad cero al aparecer y al asentarse. */
    public static float settle(float phase) {
        float t = Math.clamp(phase, 0f, 1f);
        float rest = 1f - t;
        return 1f - rest * rest * rest * (1f + 3f * t);
    }

    /** Desplazamiento residual de una entrada con un contramovimiento amortiguado. */
    public static float arrivalOffset(float phase, float recoil) {
        float rebound = Math.clamp((phase - .49f) / .51f, 0f, 1f);
        float damping = 1f - rebound;
        return 1f - settle(phase / .82f)
                - recoil * (float) Math.sin(Math.PI * rebound) * damping * damping;
    }

    /** A moving shaft of light with embers. All positions use the same normalized shot time. */
    public static void cinematicSweep(GuiGraphicsExtractor g, int left, int top, int right, int bottom,
                                      int accent, int direction, float phase, float strength) {
        if (phase <= 0f || phase >= 1f || strength <= .01f || right - left < 24 || bottom - top < 12) return;
        int width = right - left;
        int height = bottom - top;
        float travel = settle(phase);
        float envelope = (float) Math.sin(Math.PI * phase) * strength;
        float centerX = left + width * (direction > 0 ? travel : 1f - travel);
        float centerY = top + height * .48f;
        int light = mix(accent, 0xFFFFE6BE, .37f);
        glowEllipse(g, centerX, centerY, width * .29f, height * .50f, alpha(accent, .30f * envelope));
        glowEllipse(g, centerX, centerY, width * .11f, height * .68f, alpha(light, .19f * envelope));
        int maxParticles = switch (ClientSettings.quality()) {
            case LOW -> 0;
            case MEDIUM -> 4;
            case HIGH -> 7;
        };
        if (!ClientSettings.particles() || maxParticles == 0) return;
        float particleBudget = maxParticles * UiParticles.SHARED.effectsBudget();
        for (int i = 0; i < Math.ceil(particleBudget); i++) {
            float lane = ((i * 37 + 11) % 83) / 83f;
            float lag = .07f + (i % 5) * .043f;
            float x = centerX - direction * width * lag + direction * phase * (i % 3) * 7f;
            float y = top + height * (.19f + lane * .62f) - phase * (i % 4) * 3f;
            if (x < left || x >= right || y < top || y >= bottom) continue;
            float edge = Math.min(x - left, right - x);
            float particleLight = envelope * Math.min(1f, particleBudget - i) * Math.clamp(edge / 12f, 0f, 1f);
            if (edge >= 5f && i % 2 == 0) {
                UiParticles.streak(g, x, y, direction * (75f + 85f * lane), -11f,
                        Math.min(edge, 8f), light, .68f * particleLight);
            }
            UiParticles.mote(g, x, y, .8f + lane * .36f, light, .72f * particleLight);
        }
    }

    /** Curva de salida suave (cúbica). */
    public static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        float r = 1f - t;
        return 1f - r * r * r;
    }
}
