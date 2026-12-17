package net.pvpduelos.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.pvpduelos.client.menu.Menus;
import net.pvpduelos.client.menu.OneConfigIntegration;
import net.pvpduelos.client.menu.TryPvPBridge;
import net.pvpduelos.client.ui.UiKit;

public final class DuelsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientSettings.load();
        if (FabricLoader.getInstance().isModLoaded("oneconfig")) {
            ClientLifecycleEvents.CLIENT_STARTED.register(client -> OneConfigIntegration.register());
        }
        var textCache = Identifier.fromNamespaceAndPath("pvpduelos", "menu_text_cache");
        var resources = ResourceLoader.get(PackType.CLIENT_RESOURCES);
        resources.registerReloadListener(textCache, (ResourceManagerReloadListener) ignored -> UiKit.clearTextCache());
        resources.addListenerOrdering(ResourceReloaderKeys.Client.FONTS, textCache);
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pvpduelos", "general"));
        var menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pvpduelos.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, category));
        Menus.register(menuKey);
        TryPvPBridge.register();
    }
}
