package net.pvpduelos.client.menu;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Modo de duelo. {@code command} es el identificador que usa el servidor («mace», «uhc»…). */
record Mode(String name, String command, Item icon, int accent) {
    static final Mode[] ALL = {
            new Mode("Mace", "mace", Items.MACE, 0xFF79D3EA),
            new Mode("Spear", "spear", Items.DIAMOND_SPEAR, 0xFF86E9B9),
            new Mode("Axe", "axe", Items.DIAMOND_AXE, 0xFFFFA978),
            new Mode("Sword", "sword", Items.DIAMOND_SWORD, 0xFF86AAFF),
            new Mode("UHC", "uhc", Items.GOLDEN_APPLE, 0xFFFFCF65),
            new Mode("Crystal", "crystal", Items.END_CRYSTAL, 0xFFE5A5FF)
    };

    static Mode byId(String id) {
        for (Mode mode : ALL) {
            if (mode.command.equals(id)) return mode;
        }
        return null;
    }
}
