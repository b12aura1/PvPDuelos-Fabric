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
                Screens.getButtons(screen).add(Button.builder(Component.literal("PvP Duelos…"),
                        button -> client.setScreen(new SettingsScreen(screen))).bounds(width - 94, 6, 88, 20).build());
            }
            if (NOTICE_SCREENS.add(screen)) {
                ScreenEvents.afterRender(screen).register((shown, graphics, mouseX, mouseY, delta) ->
                        Session.NOTICES.render(graphics, Session.inDuel()));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ServerBridge.replaceServerMenu(client);
            while (key.consumeClick()) {
                if (client.player == null || client.screen != null || client.hasSingleplayerServer()) continue;
                if (!Session.compatibleServer) {
                    client.player.displayClientMessage(Component.literal("PvPDuelos no está disponible en este servidor."), true);
                    continue;
                }
                Screen screen = screenForCurrentState();
                if (screen != null) client.setScreen(screen);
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
                    if (Minecraft.getInstance().screen == null) Session.NOTICES.render(graphics, Session.inDuel());
                });
    }

    /** Lo que abre la tecla depende de lo que esté pasando: duelo, cola, editor, reto pendiente o el lobby. */
    private static Screen screenForCurrentState() {
        var versus = Session.versus;
        if (versus != null && versus.preparing() && !versus.expired()) return null;
        var combat = Session.COMBAT;
        var duel = combat.currentDuel();
        if (Session.restoreStatus != Session.RestoreStatus.NONE) return new RecoveryScreen();
        if (duel != null) return new ActiveDuelControls(duel, false);
        if (combat.observing()) return new SpectatorControls();
        if (!Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) return new ActiveQueueScreen();
        if (Session.editingMode != null) return new ArenaEditor(Session.editingMode);
        if (combat.showingResult()) return new ResultScreen(combat.lastResult(), new LobbyScreen());
        var challenge = Session.challengeOffer;
        if (challenge != null && challenge.secondsLeft() > 0) return new ChallengeScreen(new LobbyScreen());
        return new LobbyScreen();
    }
}
