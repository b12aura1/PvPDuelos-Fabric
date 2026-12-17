package net.pvpduelos.client.menu;

import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Keeps the items supplied by Practice and matches unlabeled item fallbacks to visible actions. */
final class PracticeIcons {
    private static final Pattern ITEM_MARKER = Pattern.compile("(?i)\\[Item/((?:minecraft:)?[a-z0-9_./]+)\\]");
    private static final Pattern MATCH_FORMAT = Pattern.compile("(?:\\s*\\[([0-9]+(?:V[0-9]+)+)\\]|\\s+([0-9]+(?:V[0-9]+)+))$");
    private static String selectedVariant = "";
    private static ItemStack selectedIcon = ItemStack.EMPTY;

    private PracticeIcons() {}

    static ItemStack forRow(Component text, ItemStack provided, String label) {
        if (!provided.isEmpty()) return provided;
        ItemStack inline = inlineItem(text);
        if (!inline.isEmpty()) return inline;
        var marker = ITEM_MARKER.matcher(text.getString());
        if (marker.find()) {
            ItemStack item = spriteItem(Identifier.tryParse(marker.group(1).toLowerCase(Locale.ROOT)));
            if (!item.isEmpty()) return item;
        }
        return new ItemStack(fallback(label));
    }

    private static ItemStack inlineItem(Component part) {
        if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowItem hover) {
            return hover.item().create();
        }
        if (part.getContents() instanceof ObjectContents object && object.contents() instanceof AtlasSprite sprite) {
            ItemStack item = spriteItem(sprite.sprite());
            if (!item.isEmpty()) return item;
        }
        for (Component child : part.getSiblings()) {
            ItemStack item = inlineItem(child);
            if (!item.isEmpty()) return item;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack spriteItem(Identifier sprite) {
        if (sprite == null || !sprite.getNamespace().equals("minecraft")) return ItemStack.EMPTY;
        String path = sprite.getPath();
        if (path.startsWith("item/")) path = path.substring("item/".length());
        if (path.startsWith("block/")) path = path.substring("block/".length());
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("minecraft", path))
                .map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static String key(String label) {
        String flat = TryPvPBridge.visibleDialogLabel(label).lines().findFirst().orElse("").strip().toUpperCase(Locale.ROOT);
        var format = MATCH_FORMAT.matcher(flat);
        if (!format.find()) return flat;
        return flat.substring(0, format.start()).strip() + " [" + (format.group(1) != null ? format.group(1) : format.group(2)) + "]";
    }

    static void selected(String label, ItemStack icon) {
        String variant = key(label);
        if (!MATCH_FORMAT.matcher(variant).find() || icon.isEmpty() || icon.is(Items.PAPER)) return;
        selectedVariant = variant;
        selectedIcon = icon.copy();
    }

    static void clearSelection() {
        selectedVariant = "";
        selectedIcon = ItemStack.EMPTY;
    }

    static ItemStack matchIcon(String label, Item defaultIcon) {
        return matchIcon(label, "", defaultIcon);
    }

    static ItemStack matchIcon(String label, String queuedLabel, Item defaultIcon) {
        String variant = key(label);
        if (!queuedLabel.isEmpty() && !variant.isEmpty()) {
            String queued = key(queuedLabel);
            if (variant.equals(MATCH_FORMAT.matcher(queued).replaceFirst("").strip())) variant = queued;
        }
        if (!selectedIcon.isEmpty() && variant.equals(selectedVariant)) return selectedIcon.copy();
        Item item = fallbackForKey(variant);
        return new ItemStack(item == Items.PAPER ? defaultIcon : item);
    }

    private static Item fallback(String label) {
        return fallbackForKey(key(label));
    }

    private static Item fallbackForKey(String flat) {
        String name = MATCH_FORMAT.matcher(flat).replaceFirst("").strip();
        if (name.equals("MLG") && flat.endsWith("[2V2]")) return Items.WOODEN_PICKAXE;
        return switch (name) {
            case "KIT LAYOUT EDITOR", "EDITOR DE DISTRIBUCIÓN DE KITS", "EDITOR DE LAYOUT DE KITS",
                    "EDITAR DISTRIBUCIÓN DEL KIT", "EDITAR DISTRIBUCIÓN DE KITS",
                    "ORDENAR INVENTARIO DEL KIT", "KITS PERSONALIZADOS", "CREAR Y GESTIONAR KITS" -> Items.ENDER_CHEST;
            case "EDITAR", "EDITAR KIT" -> Items.IRON_SHOVEL;
            case "GUARDAR", "GUARDAR KIT", "GUARDAR CAMBIOS" -> Items.DYE.lime();
            case "REGLAS DEL KIT", "CONFIGURACIÓN", "CONFIGURACIONES", "AJUSTES", "SETTINGS" -> Items.COMPARATOR;
            case "ATRÁS", "VOLVER", "CANCELAR" -> Items.ARROW;
            case "RANKED", "COMPETITIVO", "JUGAR TIERS" -> Items.NETHER_STAR;
            case "PARTIDAS NORMALES", "UNRANKED", "SWORD", "ONLY SWORD", "METACRYSTAL" -> Items.DIAMOND_SWORD;
            case "VER PERFIL", "PERFIL", "VINCULA TU CUENTA" -> Items.NAME_TAG;
            case "CRYSTAL PVP", "ONLYCRYSTAL" -> Items.END_CRYSTAL;
            case "CRYSTALPVP" -> Items.RESPAWN_ANCHOR;
            case "DIAMOND CRYSTAL" -> Items.ENDER_PEARL;
            case "TRIDENTCRYSTAL" -> Items.TRIDENT;
            case "NETHERITE PVP", "NETHERITEUHC", "NETHERITEPOTS" -> Items.NETHERITE_INGOT;
            case "NETHERITE TANK" -> Items.NETHERITE_CHESTPLATE;
            case "NETHERITE GAPPLE" -> Items.NETHERITE_HELMET;
            case "NETHERITEPOTSTIER" -> Items.NETHERITE_SWORD;
            case "SMPTIER" -> Items.NETHERITE_PICKAXE;
            case "SMP" -> Items.NETHERITE_AXE;
            case "PARTY KITS" -> Items.CAKE;
            case "ONETAP" -> Items.BLAZE_ROD;
            case "SUMO" -> Items.FEATHER;
            case "SUMO 1.8" -> Items.SLIME_BALL;
            case "TOTEMBREAKER" -> Items.TOTEM_OF_UNDYING;
            case "MINECARTPVP", "CART" -> Items.TNT_MINECART;
            case "GATLING", "ROCKET MACE" -> Items.FIREWORK_ROCKET;
            case "BOWPVP" -> Items.BOW;
            case "MINECART XBOW" -> Items.CROSSBOW;
            case "MLG" -> Items.SANDSTONE;
            case "AXE PVP", "AXE" -> Items.DIAMOND_AXE;
            case "SHIELD" -> Items.SHIELD;
            case "POT PVP", "POT", "UHCPOTS", "SPEED" -> Items.SPLASH_POTION;
            case "NETHPOT" -> Items.NETHERITE_SWORD;
            case "LOKAPRACTICE" -> Items.REDSTONE_BLOCK;
            case "DIAMOND PVP", "DIAMONDPOTS" -> Items.DIAMOND;
            case "NODEBUFF 1.8" -> Items.COMPASS;
            case "UHC KITS", "UHC", "BUILDUHC", "GAPPLEADOS" -> Items.GOLDEN_APPLE;
            case "FINALFIGHT" -> Items.APPLE;
            case "EARLYFIGHT" -> Items.IRON_HELMET;
            case "HSG" -> Items.LEATHER_HELMET;
            case "DIAMONDPOTIER" -> Items.DIAMOND_BOOTS;
            case "OPDIAMOND" -> Items.DIAMOND_HELMET;
            case "BEAST" -> Items.DIAMOND_BLOCK;
            case "SHIELDLESS" -> Items.DIAMOND_CHESTPLATE;
            case "DIAMONDSMP" -> Items.DIAMOND_SHOVEL;
            case "OGVANILLA" -> Items.FISHING_ROD;
            case "BOX PVP" -> Items.DYE.lime();
            case "SPAM" -> Items.DYE.red();
            case "COOLDOWN" -> Items.DYE.purple();
            case "MACE SPEAR KITS", "MACE" -> Items.MACE;
            case "SPEAR MACE", "SPEAR ROCKET", "SPEAR" -> Items.DIAMOND_SPEAR;
            default -> Items.PAPER;
        };
    }
}
