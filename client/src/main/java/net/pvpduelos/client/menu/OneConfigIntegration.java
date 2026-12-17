package net.pvpduelos.client.menu;

import net.minecraft.client.Minecraft;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.annotations.Button;
import org.slf4j.LoggerFactory;

/** Optional entry in OneConfig that opens the same live settings as the in-game menu. */
public final class OneConfigIntegration extends Config {
    private OneConfigIntegration() {
        super("pvpduelos", "/assets/pvpduelos/textures/gui/trypvp_logo.png", "PvP Duelos", Category.VISUALS);
    }

    public static void register() {
        try {
            new OneConfigIntegration().preload();
        } catch (RuntimeException | LinkageError error) {
            LoggerFactory.getLogger(OneConfigIntegration.class)
                    .warn("Could not register PvP Duelos with OneConfig", error);
        }
    }

    @Button(title = "Ajustes de PvP Duelos", description = "Temas, letras, poses, transiciones y efectos",
            text = "Abrir ajustes")
    public void openSettings() {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> client.gui.setScreen(new SettingsScreen(client.gui.screen())));
    }
}
