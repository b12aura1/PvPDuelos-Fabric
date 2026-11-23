package net.pvpduelos.client.menu;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

final class Players {
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /**
     * {@code getPlayerInfo(String)} recorre toda la lista de jugadores y los menús la consultan por cada fila y
     * fotograma, así que el resultado (también la ausencia) se guarda medio segundo.
     */
    private static final Map<String, Optional<PlayerInfo>> PLAYER_INFO = new HashMap<>();
    private static long playerInfoAt;

    private Players() {}

    static boolean validName(String name) {
        return name != null && PLAYER_NAME.matcher(name).matches();
    }

    static PlayerInfo playerInfo(String name) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || name == null) return null;
        long now = System.nanoTime();
        if (now - playerInfoAt > 500_000_000L) {
            PLAYER_INFO.clear();
            playerInfoAt = now;
        }
        return PLAYER_INFO.computeIfAbsent(name, n -> Optional.ofNullable(connection.getPlayerInfo(n))).orElse(null);
    }
}
