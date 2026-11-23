package net.pvpduelos.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

public final class RankLadder {
    public static final int MIN_ELO = 100;
    public static final int MAX_ELO = 2500;
    public static final List<Rank> RANKS = List.of(
            new Rank("Hierro",        100,  185,  270, 0xFFC1CBD5),
            new Rank("Bronce",        350,  435,  520, 0xFFE3A071),
            new Rank("Plata",         600,  685,  770, 0xFFC9DEED),
            new Rank("Oro",           850,  935, 1020, 0xFFFFD362),
            new Rank("Platino",      1100, 1200, 1300, 0xFF83E8BF),
            new Rank("Diamante",     1400, 1500, 1600, 0xFF81D9FA),
            new Rank("Leyenda",      1700, 1800, 1900, 0xFFC7A4FF),
            new Rank("Campeón",      2000, 2100, 2200, 0xFFFF9DB6),
            new Rank("Gran Maestro", 2300, 2370, 2440, 0xFFFFDA91)
    );

    private RankLadder() {}

    public record Table(int minimum, int maximum, List<Rank> ranks) {
        public static final Table DEFAULT = new Table(MIN_ELO, MAX_ELO, RANKS);

        public int minimumForDivision(int index) {
            if (index < 0 || index >= ranks.size() * 3) return -1;
            Rank rank = ranks.get(index / 3);
            return switch (index % 3) {
                case 0 -> rank.first();
                case 1 -> rank.second();
                default -> rank.third();
            };
        }
    }

    public static Table readTable(JsonObject state) {
        if (!(state.get("rankLadder") instanceof JsonArray rows) || rows.isEmpty() || rows.size() > 32) {
            return Table.DEFAULT;
        }
        try {
            int minimum = state.get("minElo").getAsInt();
            int maximum = state.get("maxElo").getAsInt();
            if (minimum < 0 || maximum <= minimum) return Table.DEFAULT;
            List<Rank> parsed = new ArrayList<>();
            int previous = minimum - 1;
            for (var value : rows) {
                JsonObject row = value.getAsJsonObject();
                String name = row.get("name").getAsString();
                int first = row.get("first").getAsInt();
                int second = row.get("second").getAsInt();
                int third = row.get("third").getAsInt();
                if (name.isBlank() || name.length() > 48 || first <= previous || second <= first
                        || third <= second || third > maximum) return Table.DEFAULT;
                parsed.add(new Rank(name, first, second, third, 0xFF000000 | (row.get("color").getAsInt() & 0xFFFFFF)));
                previous = third;
            }
            if (parsed.getFirst().first() != minimum) return Table.DEFAULT;
            return new Table(minimum, maximum, List.copyOf(parsed));
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException | NullPointerException ex) {
            return Table.DEFAULT;
        }
    }

    public static Rank rankFor(int elo) {
        for (int i = RANKS.size() - 1; i > 0; i--) {
            if (elo >= RANKS.get(i).first()) return RANKS.get(i);
        }
        return RANKS.get(0);
    }

    public static String labelFor(int elo) {
        for (int i = RANKS.size() - 1; i >= 0; i--) {
            Rank rank = RANKS.get(i);
            if (elo >= rank.first()) {
                String level = elo >= rank.third() ? "III" : elo >= rank.second() ? "II" : "I";
                return rank.name() + " " + level;
            }
        }
        throw new IllegalArgumentException("Elo fuera de rango: " + elo);
    }

    public record Rank(String name, int first, int second, int third, int color) {}
}
