package net.pvpduelos.client.menu;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.UiKit;

/** Draws the editor around TryPvP's real slots, leaving all inventory interaction to Minecraft. */
final class KitLayoutChrome {
    private static final int GOLD = 0xFFE4B474;
    private static final int PLAYER = 0xFF85A3B8;
    private static final int RULES = 0xFF82C0D9;
    private static final int SAVE = 0xFF8FC5A3;
    private static final int BASE = 0xFF101216;
    private static final int DEEP = 0xFF090B0E;
    private static final int EDGE = 0xFF34323B;
    private static final ItemStack EDITOR_ICON = new ItemStack(Items.CHEST);
    private static final ItemStack HOTBAR_ICON = new ItemStack(Items.IRON_SWORD);
    private static final Pattern ACTION_EDGES = Pattern.compile("^[^\\p{L}]+|[^\\p{L}\\p{N}]+$");
    private static final Map<ContainerScreen, Animation> ANIMATIONS = new WeakHashMap<>();

    private static final class Animation {
        final long openedAt = System.nanoTime();
        long hoveredAt;
        int hovered = -1;
        int lastX;
        int lastY;
        long rippleAt;
        int menuState = -1;
        Slot rules;
        Slot save;
        ItemStack describedItem = ItemStack.EMPTY;
        long itemChangedAt;
        String itemLabel = "";
        String itemDetail = "";

        void describe(ItemStack item, long now) {
            if (ItemStack.matches(describedItem, item)) return;
            describedItem = item.copy();
            itemChangedAt = now;
            itemLabel = item.isEmpty() ? "" : itemName(item);
            itemDetail = item.isEmpty() ? "" : selectionDetail(item);
        }

        float hover(Slot slot, long now, float motion) {
            int index = slot == null ? -1 : slot.index;
            if (index != hovered) {
                hovered = index;
                hoveredAt = now;
                if (slot != null) {
                    lastX = slot.x;
                    lastY = slot.y;
                    rippleAt = now;
                }
            }
            return 1f - motion + motion * UiKit.ease((now - hoveredAt) / 145_000_000f);
        }

        float ripple(Slot slot, long now, float motion) {
            if (motion <= 0f || rippleAt == 0 || now - rippleAt > 420_000_000L) return 0f;
            int distance = Math.abs(slot.x - lastX) + Math.abs(slot.y - lastY);
            if (distance == 0 || distance > 56) return 0f;
            float age = (now - rippleAt) / 1e9f - distance * .0027f;
            return UiKit.lightPulse(age / .26f, motion) * (1f - distance / 74f);
        }
    }

    private KitLayoutChrome() {}

    static void draw(ContainerScreen screen, GuiGraphicsExtractor graphics, Minecraft client,
            int left, int top, int width, int height, Slot hovered) {
        var slots = screen.getMenu().slots;
        var inventory = client.player == null ? null : client.player.getInventory();
        int playerTop = height;
        int hotbarTop = height;
        Animation animation = ANIMATIONS.computeIfAbsent(screen, ignored -> new Animation());
        int stateId = screen.getMenu().getStateId();
        boolean refreshActions = animation.menuState != stateId;
        if (refreshActions) {
            animation.menuState = stateId;
            animation.rules = null;
            animation.save = null;
        }
        for (Slot slot : slots) {
            if (!slot.isActive()) continue;
            if (inventory != null && slot.container == inventory) {
                playerTop = Math.min(playerTop, slot.y);
                if (slot.getContainerSlot() < 9) hotbarTop = Math.min(hotbarTop, slot.y);
            } else if (refreshActions && slot.hasItem()) {
                // The server names its real controls, including rules in the recorded slot 53.
                String action = TryPvPBridge.visibleDialogLabel(slot.getItem().getHoverName().getString())
                        .toLowerCase(Locale.ROOT);
                action = ACTION_EDGES.matcher(action).replaceAll("");
                if (hasActionName(action, "reglas del kit", "kit rules", "reglas")) animation.rules = slot;
                if (hasActionName(action, "guardar", "save kit", "save layout", "save")) animation.save = slot;
            }
        }

        Slot rules = animation.rules;
        Slot save = animation.save;
        long now = System.nanoTime();
        float motion = UiKit.motion(client);
        float hover = animation.hover(hovered, now, motion);
        float hoverPhase = (now - animation.hoveredAt) / 380_000_000f;
        float intro = Math.clamp((now - animation.openedAt) / 480_000_000f, 0f, 1f);
        int x1 = Math.max(1, left - 8);
        int x2 = Math.min(screen.width - 1, left + width + 8);
        int y1 = Math.max(1, top - 6);
        int y2 = Math.min(screen.height - 1, top + height + 6);
        boolean expandedHeader = top >= 40;
        if (expandedHeader) y1 = top - 37;

        UiKit.vignette(graphics, screen.width, screen.height, .62f);
        UiKit.shadow(graphics, x1, y1, x2, y2, 10);
        UiKit.framed(graphics, x1, y1, x2, y2, 10, UiKit.mix(EDGE, GOLD, .33f), BASE, DEEP);
        UiKit.stageGlow(graphics, x1 + 2, y1 + 2, x2 - 2, top + 15, GOLD, .42f);
        if (motion > 0f && intro < 1f) {
            graphics.enableScissor(x1 + 2, y1 + 2, x2 - 2, y2 - 2);
            UiKit.cinematicSweep(graphics, x1 + 4, y1 + 3, x2 - 4, y2 - 3, GOLD, 1, intro, motion * .64f);
            graphics.disableScissor();
        }
        drawHeader(graphics, client, left, top, width, expandedHeader, save != null);

        int kitEnd = playerTop < height ? top + playerTop - 13 : top + height - 2;
        UiKit.framed(graphics, left + 3, top + 14, left + width - 3, kitEnd,
                6, UiKit.mix(EDGE, GOLD, .22f), DEEP, BASE);
        if (playerTop < height) {
            int labelY = top + playerTop - 11;
            UiKit.fittedText(graphics, client.font, "Inventario del jugador", left + 8, labelY, width - 16,
                    UiKit.TEXT_MUTED, false);
            UiKit.framed(graphics, left + 3, top + playerTop - 1, left + width - 3, top + height - 3,
                    5, UiKit.mix(EDGE, PLAYER, .19f), DEEP, BASE);
        }
        if (hotbarTop < height) {
            UiKit.framed(graphics, left + 4, top + hotbarTop - 2, left + width - 4, top + hotbarTop + 18,
                    4, UiKit.mix(EDGE, PLAYER, .46f), 0xFF16202A, DEEP);
        }

        for (Slot slot : slots) {
            if (!slot.isActive()) continue;
            boolean inPlayer = inventory != null && slot.container == inventory;
            int tint = slot == rules ? RULES : slot == save ? SAVE : inPlayer ? PLAYER : GOLD;
            float shine = animation.ripple(slot, now, motion);
            if (intro < 1f) {
                float delay = .33f * slot.x / width + .30f * slot.y / height;
                shine = Math.max(shine, UiKit.lightPulse((intro - delay) / .37f, UiKit.menuMotion(client)));
            }
            drawSlot(graphics, slot, left + slot.x, top + slot.y, tint, slot == hovered ? hover : 0f,
                    slot == rules || slot == save, shine);
            if (slot == hovered) {
                float pulse = UiKit.lightPulse(hoverPhase, motion);
                if (pulse > .01f) {
                    int sx = left + slot.x;
                    int sy = top + slot.y;
                    int front = sx + Math.round(16f * UiKit.settle(hoverPhase));
                    UiKit.fadeLine(graphics, Math.max(sx, front - 7), Math.min(sx + 16, front + 4),
                            sy, UiKit.alpha(tint, .85f * pulse), .24f, .46f);
                }
            }
        }

        int rail = Math.min(120, Math.min(x1 - 13, screen.width - x2 - 13));
        ItemStack carried = screen.getMenu().getCarried();
        if (rail >= 86 && top + 110 <= screen.height) {
            drawGuide(graphics, client, x1 - rail - 8, x1 - 8, top, rules, save);
            int accent = carried.isEmpty() ? GOLD : PLAYER;
            if (carried.isEmpty() && hovered != null) {
                if (hovered == rules) accent = RULES;
                else if (hovered == save) accent = SAVE;
                else if (hovered.container == inventory) accent = PLAYER;
            }
            drawSelection(graphics, client, x2 + 8, x2 + 8 + rail, top,
                    hovered, carried, accent, animation);
        } else if (screen.height - y2 >= 13) {
            String hint = "Mueve objetos entre casillas";
            if (!carried.isEmpty()) hint = "En mano · " + itemName(carried) + (carried.getCount() > 1 ? " ×" + carried.getCount() : "");
            else if (hovered != null && hovered == rules) hint = "Reglas · " + itemName(rules.getItem());
            else if (hovered != null && hovered == save) hint = "Guardar · " + itemName(save.getItem());
            else if (hovered != null && inventory != null && hovered.container == inventory
                    && hovered.getContainerSlot() < 9) hint = "Barra rápida · " + (hovered.getContainerSlot() + 1);
            UiKit.fittedText(graphics, client.font, hint, left + width / 2, y2 + 3,
                    width - 10, UiKit.TEXT_MUTED, true);
        }
    }

    private static boolean hasActionName(String name, String... names) {
        for (String candidate : names) {
            if (name.equals(candidate) || name.startsWith(candidate + " ")) return true;
        }
        return false;
    }

    private static void drawHeader(GuiGraphicsExtractor graphics, Minecraft client, int left, int top, int width,
            boolean expanded, boolean canSave) {
        if (expanded) {
            UiKit.framed(graphics, left + 2, top - 28, left + 30, top, 7, UiKit.mix(EDGE, GOLD, .43f),
                    0xFF262016, BASE);
            graphics.item(EDITOR_ICON, left + 8, top - 22);
            UiKit.fittedText(graphics, client.font, "Editor de distribución", left + 39, top - 24, width - 46,
                    UiKit.TEXT_DARK, false);
            UiKit.fittedText(graphics, client.font, canSave ? "Guarda los cambios al terminar" : "Ordena las casillas del kit", left + 39, top - 12,
                    width - 46, UiKit.TEXT_MUTED, false);
        }
        UiKit.fittedText(graphics, client.font, expanded ? "Objetos del kit" : "Editor de distribución",
                left + 8, top + 4, width - 16, GOLD, false);
        UiKit.fadeLine(graphics, left + 8, left + width - 8, top + 14, UiKit.alpha(GOLD, .42f), .12f, .45f);
    }

    private static void drawSlot(GuiGraphicsExtractor graphics, Slot slot, int x, int y, int tint,
            float hover, boolean control, float shine) {
        int border = UiKit.mix(0xFF24252A, tint, hover > 0f ? .24f + .63f * hover : control ? .64f : .055f);
        int fill = UiKit.mix(DEEP, tint, hover > 0f ? .08f + .17f * hover : control ? .16f : .025f);
        UiKit.round(graphics, x - 1, y - 1, x + 17, y + 17, 4, UiKit.mix(border, tint, shine * .51f));
        UiKit.round(graphics, x, y, x + 16, y + 16, 2, UiKit.mix(fill, tint, shine * .14f));
        if (slot.hasItem() || hover > 0f) {
            int highlight = UiKit.alpha(tint, .28f + .47f * hover);
            graphics.fill(x + 3, y + 15, x + 13, y + 16, highlight);
        }
    }

    private static void drawGuide(GuiGraphicsExtractor graphics, Minecraft client, int x, int right, int y,
            Slot rules, Slot save) {
        int cardHeight = 64 + (rules == null ? 0 : 21) + (save == null ? 0 : 21);
        UiKit.framed(graphics, x, y, right, y + cardHeight, 8, EDGE, BASE, DEEP);
        graphics.item(HOTBAR_ICON, x + 9, y + 8);
        UiKit.fittedText(graphics, client.font, "Distribución", x + 30, y + 12, right - x - 38, GOLD, false);
        UiKit.fittedText(graphics, client.font, "Mueve los objetos", x + 10, y + 35, right - x - 20,
                UiKit.TEXT_DARK, false);
        UiKit.fittedText(graphics, client.font, "entre casillas.", x + 10, y + 47, right - x - 20,
                UiKit.TEXT_MUTED, false);
        if (rules != null) legend(graphics, client, x, right, y + 59, rules.getItem(), "Reglas", RULES);
        if (save != null) legend(graphics, client, x, right, y + (rules == null ? 59 : 80), save.getItem(), "Guardar", SAVE);
    }

    private static void legend(GuiGraphicsExtractor graphics, Minecraft client, int x, int right, int y, ItemStack item,
            String label, int accent) {
        UiKit.fadeLine(graphics, x + 9, right - 9, y, UiKit.alpha(accent, .46f), .12f, .34f);
        graphics.item(item, x + 9, y + 2);
        UiKit.fittedText(graphics, client.font, label, x + 32, y + 6, right - x - 40, accent, false);
    }

    private static void drawSelection(GuiGraphicsExtractor graphics, Minecraft client, int x, int right, int y,
            Slot hovered, ItemStack carried, int accent, Animation animation) {
        ItemStack pointed = hovered == null ? ItemStack.EMPTY : hovered.getItem();
        ItemStack item = carried.isEmpty() ? pointed : carried;
        String label = carried.isEmpty() ? "Objeto señalado" : "Objeto en mano";
        int center = (x + right) / 2;
        long now = System.nanoTime();
        animation.describe(item, now);
        float motion = UiKit.motion(client);
        float itemPhase = (now - animation.itemChangedAt) / 370_000_000f;
        float entry = UiKit.arrivalOffset(itemPhase, .3f * motion) * motion;
        float highlight = UiKit.lightPulse(itemPhase, motion);
        String detail = animation.itemDetail;
        int bottom = y + (detail.isEmpty() ? 80 : 94);
        UiKit.framed(graphics, x, y, right, bottom, 8,
                UiKit.mix(EDGE, accent, .25f + .31f * highlight), BASE, DEEP);
        UiKit.cinematicSweep(graphics, x + 4, y + 4, right - 4, y + 61,
                accent, carried.isEmpty() ? 1 : -1, itemPhase, .42f * motion);
        UiKit.fittedText(graphics, client.font, label, center, y + 8, right - x - 14, UiKit.TEXT_MUTED, true);
        UiKit.framed(graphics, center - 18, y + 23, center + 18, y + 59, 6, UiKit.mix(EDGE, accent, .38f), BASE, DEEP);
        if (!item.isEmpty()) {
            UiKit.glow(graphics, center, y + 41, 17f, UiKit.alpha(accent, .4f * highlight));
            graphics.enableScissor(center - 16, y + 25, center + 16, y + 57);
            graphics.pose().pushMatrix();
            graphics.pose().translate(center, y + 41 + 3f * entry);
            graphics.pose().rotate(-.24f * entry);
            float size = 2f - .48f * entry;
            graphics.pose().scale(size, size);
            graphics.item(item, -8, -8);
            graphics.pose().popMatrix();
            graphics.disableScissor();
            graphics.pose().pushMatrix();
            graphics.pose().translate(center - 16, y + 25);
            graphics.pose().scale(2f, 2f);
            graphics.itemDecorations(client.font, item, 0, 0);
            graphics.pose().popMatrix();
        }
        String name = !item.isEmpty() ? animation.itemLabel : hovered == null ? "Pasa por una casilla" : "Casilla vacía";
        UiKit.fittedText(graphics, client.font, name, center, y + 66, right - x - 12, UiKit.TEXT_DARK, true);
        if (!detail.isEmpty()) {
            UiKit.fittedText(graphics, client.font, detail, center, y + 79, right - x - 12, UiKit.TEXT_MUTED, true);
        }
    }

    private static String selectionDetail(ItemStack item) {
        var lore = item.get(DataComponents.LORE);
        if (lore != null) {
            for (var line : lore.lines()) {
                String text = TryPvPBridge.visibleDialogLabel(line.getString());
                if (!text.isBlank()) return text;
            }
        }
        return item.getCount() > 1 ? "Cantidad · " + item.getCount() : "";
    }

    private static String itemName(ItemStack stack) {
        String label = TryPvPBridge.visibleDialogLabel(stack.getHoverName().getString());
        return label.isBlank() ? stack.getItemName().getString() : label;
    }
}
