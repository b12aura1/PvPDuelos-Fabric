package net.pvpduelos.client.menu;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.pvpduelos.client.ui.UiKit;

public final class PracticeChrome {
    private static final Map<ContainerScreen, Long> INVENTORY_OPENED = new WeakHashMap<>();

    private PracticeChrome() {}

    public static boolean isPracticeInventory(Screen screen) {
        if (!(screen instanceof ContainerScreen) || !TryPvPBridge.connected(Minecraft.getInstance())) return false;
        if (isKitLayout(screen) || TryPvPBridge.isServerSettingsTitle(screen.getTitle().getString())) return true;
        return switch (title(screen)) {
            case "manage party", "disband party" -> true;
            default -> false;
        };
    }

    public static boolean isKitLayout(Screen screen) {
        return screen instanceof ContainerScreen && TryPvPBridge.isKitDistributionTitle(screen.getTitle().getString());
    }

    public static void drawInventory(ContainerScreen screen, GuiGraphicsExtractor graphics,
                                     int left, int top, int width, int height, Slot hovered) {
        var client = Minecraft.getInstance();
        String title = title(screen);
        if (isKitLayout(screen)) {
            KitLayoutChrome.draw(screen, graphics, client, left, top, width, height, hovered);
            return;
        }
        int accent = switch (title) {
            case "manage party" -> 0xFF86C6B1;
            case "disband party" -> 0xFFE7A39D;
            default -> 0xFF91C9F3;
        };
        int x = left - 9;
        int y = top - 12;
        int right = left + width + 9;
        int bottom = top + height + 8;
        UiKit.shadow(graphics, x, y, right, bottom, 11);
        UiKit.framed(graphics, x, y, right, bottom, 11, UiKit.mix(UiKit.OUTLINE, accent, .38f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, .08f), UiKit.PANEL_SHADE);
        UiKit.grain(graphics, x + 4, y + 4, right - 4, bottom - 4, .045f);
        float motion = UiKit.motion(client);
        long now = System.nanoTime();
        long openedAt = INVENTORY_OPENED.computeIfAbsent(screen, ignored -> now);
        float phase = Math.clamp((now - openedAt) / 420_000_000f, 0f, 1f);
        UiKit.stageGlow(graphics, x, y, right, top + 31, accent, .17f);
        UiKit.fadeLine(graphics, left + 8, left + width - 8, top + 13, accent, .12f, .45f);
        UiKit.cinematicSweep(graphics, x + 4, y + 4, right - 4, top + 14, accent, 1, phase, motion * .68f);

        var slots = screen.getMenu().slots;
        var inventory = client.player == null ? null : client.player.getInventory();
        int inventoryTop = height;
        if (inventory != null) {
            for (Slot slot : slots) {
                if (slot.container == inventory) inventoryTop = Math.min(inventoryTop, slot.y);
            }
        }
        if (inventoryTop < height) {
            UiKit.framed(graphics, left + 3, top + inventoryTop - 14, left + width - 3, top + height - 1,
                    7, UiKit.WELL_EDGE, UiKit.WELL, UiKit.PANEL);
        }

        for (Slot slot : slots) {
            if (!slot.isActive()) continue;
            int slotX = left + slot.x;
            int slotY = top + slot.y;
            boolean focused = slot == hovered;
            boolean filled = slot.hasItem();
            boolean serverSlot = slot.y < inventoryTop;
            if (!focused && (!serverSlot || !filled)) {
                graphics.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, UiKit.WELL_EDGE);
                graphics.fill(slotX, slotY, slotX + 16, slotY + 16, UiKit.WELL);
                continue;
            }
            float emphasis = focused ? .82f : .42f;
            int edge = UiKit.mix(UiKit.WELL_EDGE, accent, emphasis);
            int fill = UiKit.mix(UiKit.WELL, accent, emphasis * .22f);
            UiKit.framed(graphics, slotX - 1, slotY - 1, slotX + 17, slotY + 17, 3, edge, fill, UiKit.PANEL);
            if (focused && filled && serverSlot) {
                UiKit.rimLight(graphics, slotX + 1, slotX + 15, slotY + 15, accent, .66f);
            }
        }
    }

    public static String inventoryHeading(Screen screen) {
        if (isKitLayout(screen)) return "Distribución de kits";
        if (TryPvPBridge.isServerSettingsTitle(screen.getTitle().getString())) return "Ajustes del servidor";
        return switch (title(screen)) {
            case "manage party" -> "Gestionar party";
            case "disband party" -> "Disolver party";
            default -> screen.getTitle().getString();
        };
    }

    private static String title(Screen screen) {
        return screen.getTitle().getString().strip().toLowerCase(Locale.ROOT);
    }

    public static void drawDialog(Screen screen, GuiGraphicsExtractor graphics) {
        if (screen.width < 160 || screen.height < 104) return;
        int half = Math.min(208, screen.width / 2 - 6);
        int center = screen.width / 2;
        int x = center - half;
        int right = center + half;
        int bottom = screen.height - 4;
        UiKit.vignette(graphics, screen.width, screen.height, 0.64f);
        UiKit.shadow(graphics, x, 4, right, bottom, 14);
        UiKit.framed(graphics, x, 4, right, bottom, 14, UiKit.OUTLINE, UiKit.PANEL_LIGHT, UiKit.PANEL_SHADE);
        UiKit.stageGlow(graphics, x + 3, 7, right - 3, 33, UiKit.ACCENT, 0.52f);
        UiKit.grain(graphics, x + 6, 11, right - 6, bottom - 7, 0.11f);
        graphics.fill(x + 14, 22, right - 14, 23, UiKit.ACCENT_EDGE);
    }
}
