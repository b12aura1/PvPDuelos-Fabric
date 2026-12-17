package net.pvpduelos.client.menu;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Tecla del menú, HUD y botón de ajustes en Opciones. */
public final class Menus {
    private static final Set<Screen> NOTICE_SCREENS = Collections.newSetFromMap(new WeakHashMap<>());

    private Menus() {}

    public static void register(KeyMapping key) {
        Session.menuKey = key;
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof OptionsScreen) {
                Screens.getWidgets(screen).add(Button.builder(Component.literal("PvP Duelos…"),
                        button -> client.gui.setScreen(new SettingsScreen(screen))).bounds(width - 94, 6, 88, 20).build());
            }
            if (NOTICE_SCREENS.add(screen)) {
                ScreenEvents.afterForeground(screen).register((shown, graphics, mouseX, mouseY, delta) ->
                        Session.NOTICES.render(graphics, Session.inDuel(), false));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) {
                if (client.player == null || client.gui.screen() != null || client.hasSingleplayerServer()) continue;
                if (TryPvPBridge.canOpenHome(client)) client.gui.setScreen(new LobbyScreen());
            }
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR,
                Identifier.fromNamespaceAndPath("pvpduelos", "rank_reveal"), (graphics, delta) -> {
                    var versus = Session.versus;
                    if (versus != null && versus.expired()) versus = Session.versus = null;
                    if (versus != null) {
                        if (!versus.preparing()) Session.COMBAT.render(graphics, key);
                        var entry = Session.ratings.get(versus.modeId());
                        versus.render(graphics, Minecraft.getInstance(),
                                entry != null && entry.isJsonObject() ? entry.getAsJsonObject() : null, Session.calibrationGames);
                    } else {
                        Session.COMBAT.render(graphics, key);
                        Session.LOBBY_PRESENTATION.render(graphics);
                    }
                    if (Minecraft.getInstance().gui.screen() == null) {
                        boolean queueVisible = !Session.LOBBY_PRESENTATION.queueLabel().isEmpty();
                        Session.NOTICES.render(graphics, Session.inDuel(), queueVisible);
                    }
                });
    }

}
