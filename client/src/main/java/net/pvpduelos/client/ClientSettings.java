package net.pvpduelos.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** Ajustes del mod, guardados en config/pvpduelos-client.json. */
public final class ClientSettings {
    /** Nivel de animación: multiplica el ajuste «Efectos de pantalla» de Minecraft. */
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

    private static final class Data {
        public int volume = 100;
        public boolean particles = true;
        public boolean ambient = true;
        public boolean extraEffects;
        public Quality quality;
        public boolean notices = true;
        public Motion motion = Motion.FULL;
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
                    data = read;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            data = new Data();
        }
    }

    private static void save() {
        try {
            Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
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
        data.volume = data.volume <= 0 ? 100 : Math.max(0, data.volume - 25);
        save();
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
}
