package net.pvpduelos.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import net.pvpduelos.client.ui.UiKit;

/** Ajustes del mod, guardados en config/pvpduelos-client.json. */
public final class ClientSettings {
    /** Nivel de animación propio de los menús de PvPDuelos. */
    public enum Motion {
        FULL("Completas", 1f), SOFT("Suaves", .5f), OFF("Apagadas", 0f);

        public final String label;
        public final float factor;

        Motion(String label, float factor) {
            this.label = label;
            this.factor = factor;
        }
    }

    public enum Quality {
        LOW("Baja", .48f), MEDIUM("Media · Equilibrada", .76f), HIGH("Alta · Desenfoque y estelas", 1f);

        public final String label;
        public final float particles;

        Quality(String label, float particles) {
            this.label = label;
            this.particles = particles;
        }
    }

    public enum MenuTheme {
        BLACK_GOLD("Black & Gold", 0xFFCDA35C, 0xFF18191E, 0xFF08090B, 1f),
        AURORA("Aurora", 0xFF87E4C5, 0xFF173238, 0xFF07161C, 1.35f),
        OBSIDIAN("Obsidiana", 0xFFB69BF7, 0xFF291F37, 0xFF101019, .85f),
        EMBER("Brasas", 0xFFFFA373, 0xFF36221F, 0xFF180F12, .45f),
        GLACIER("Glaciar", 0xFFA2DDFC, 0xFF1D3044, 0xFF0C141F, 1.55f),
        ARCADE("Arcade", 0xFFF492CF, 0xFF2C1B3B, 0xFF130F22, 0f),
        JADE("Jade", 0xFFA9D188, 0xFF243222, 0xFF101810, .90f),
        GRAPHITE("Grafito", 0xFFC7D0DB, 0xFF252932, 0xFF101117, .30f);

        public final String label;
        public final int accent;
        public final int surface;
        public final int shade;
        public final float rounding;

        MenuTheme(String label, int accent, int surface, int shade, float rounding) {
            this.label = label;
            this.accent = accent;
            this.surface = surface;
            this.shade = shade;
            this.rounding = rounding;
        }
    }

    public enum MenuFont {
        BARLOW("Barlow", "pvpduelos:arena"),
        SOURCE("Source Sans", "pvpduelos:source_sans"),
        HEAVY("Source Black", "pvpduelos:source_black"),
        MONO("Fira Mono", "pvpduelos:fira_mono"),
        PIXEL("Minecraft", "minecraft:default"),
        UNICODE("Unicode", "minecraft:uniform");

        public final String label;
        public final String resource;

        MenuFont(String label, String resource) {
            this.label = label;
            this.resource = resource;
        }
    }

    public enum MenuTransition {
        CINEMA("Cine", .28f, 1f, .75f, .9f, .27f),
        SLIDE("Deslizamiento", .31f, 1.25f, 0f, .15f, 0f),
        RISE("Ascenso", .34f, 0f, 1.3f, .35f, .10f),
        ZOOM("Zoom", .38f, 0f, 0f, 2.4f, .16f),
        BOUNCE("Rebote", .46f, .72f, 1f, 1.2f, .66f),
        FADE("Fundido", .35f, 0f, 0f, 0f, 0f),
        INSTANT("Instantánea", .001f, 0f, 0f, 0f, 0f);

        public final String label;
        public final float duration;
        public final float horizontal;
        public final float vertical;
        public final float zoom;
        public final float recoil;

        MenuTransition(String label, float duration, float horizontal, float vertical, float zoom, float recoil) {
            this.label = label;
            this.duration = duration;
            this.horizontal = horizontal;
            this.vertical = vertical;
            this.zoom = zoom;
            this.recoil = recoil;
        }
    }

    public enum PoseStyle {
        DUEL("Combate", 1f, 1f),
        HERO("Heroico", 1.35f, .84f),
        SWIFT("Ágil", 1f, 1.40f),
        CALM("Sereno", .44f, .77f),
        SHOWCASE("Exhibición", 1.65f, 1.02f),
        STILL("Estático", 0f, 0f);

        public final String label;
        public final float idle;
        public final float tempo;

        PoseStyle(String label, float idle, float tempo) {
            this.label = label;
            this.idle = idle;
            this.tempo = tempo;
        }
    }

    private static final class Data {
        public int volume = 100;
        public boolean particles = true;
        public boolean ambient = true;
        public boolean extraEffects;
        public Quality quality;
        public boolean notices = true;
        public Motion motion = Motion.FULL;
        public MenuTheme menuTheme = MenuTheme.BLACK_GOLD;
        public MenuFont menuFont = MenuFont.BARLOW;
        public MenuTransition transition = MenuTransition.CINEMA;
        public PoseStyle poseStyle = PoseStyle.DUEL;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("pvpduelos-client.json");
    private static Data data = new Data();

    private ClientSettings() {}

    static void load() {
        try {
            if (Files.exists(FILE)) {
                Data read = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
                if (read != null) {
                    read.volume = Math.clamp(read.volume, 0, 100);
                    if (read.motion == null) read.motion = Motion.FULL;
                    if (read.menuTheme == null) read.menuTheme = MenuTheme.BLACK_GOLD;
                    if (read.menuFont == null) read.menuFont = MenuFont.BARLOW;
                    if (read.transition == null) read.transition = MenuTransition.CINEMA;
                    if (read.poseStyle == null) read.poseStyle = PoseStyle.DUEL;
                    data = read;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            data = new Data();
        }
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(data), StandardCharsets.UTF_8);
            try {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException ignored) {
            // Si no se puede escribir, los ajustes siguen activos durante esta sesión.
        }
    }

    public static float volume() {
        return data.volume / 100f;
    }

    public static int volumePercent() {
        return data.volume;
    }

    /** Pasa al siguiente volumen: 100 → 75 → 50 → 25 → 0 → 100. */
    public static void cycleVolume() {
        setVolumePercent(data.volume <= 0 ? 100 : Math.max(0, data.volume - 25));
    }

    public static void setVolumePercent(int value) {
        int normalized = Math.clamp(value, 0, 100);
        if (normalized != data.volume) {
            data.volume = normalized;
            save();
        }
    }

    public static boolean particles() {
        return data.particles;
    }

    public static void toggleParticles() {
        data.particles = !data.particles;
        save();
    }

    public static boolean ambient() {
        return data.ambient;
    }

    public static void toggleAmbient() {
        data.ambient = !data.ambient;
        save();
    }

    public static boolean notices() {
        return data.notices;
    }

    public static boolean extraEffects() {
        return quality() == Quality.HIGH;
    }

    public static Quality quality() {
        return data.quality != null ? data.quality : data.extraEffects ? Quality.HIGH : Quality.MEDIUM;
    }

    public static void cycleQuality() {
        data.quality = switch (quality()) {
            case LOW -> Quality.MEDIUM;
            case MEDIUM -> Quality.HIGH;
            case HIGH -> Quality.LOW;
        };
        save();
    }

    public static void toggleNotices() {
        data.notices = !data.notices;
        save();
    }

    public static Motion motion() {
        return data.motion;
    }

    public static void cycleMotion() {
        data.motion = Motion.values()[(data.motion.ordinal() + 1) % Motion.values().length];
        save();
    }

    public static MenuTheme menuTheme() { return data.menuTheme; }
    public static MenuFont menuFont() { return data.menuFont; }
    public static MenuTransition transition() { return data.transition; }
    public static PoseStyle poseStyle() { return data.poseStyle; }

    public static void setMenuTheme(MenuTheme theme) {
        if (data.menuTheme == theme) return;
        data.menuTheme = theme;
        save();
    }

    public static void setMenuFont(MenuFont font) {
        if (data.menuFont == font) return;
        data.menuFont = font;
        UiKit.clearTextCache();
        save();
    }

    public static void setTransition(MenuTransition transition) {
        if (data.transition == transition) return;
        data.transition = transition;
        save();
    }

    public static void setPoseStyle(PoseStyle style) {
        if (data.poseStyle == style) return;
        data.poseStyle = style;
        save();
    }
}
