package net.pvpduelos.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.pvpduelos.client.menu.Menus;
import net.pvpduelos.client.menu.ServerBridge;
import org.lwjgl.glfw.GLFW;

public final class DuelsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientSettings.load();
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pvpduelos", "general"));
        var menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.pvpduelos.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));
        Menus.register(menuKey);
        ServerBridge.register();
    }
}
