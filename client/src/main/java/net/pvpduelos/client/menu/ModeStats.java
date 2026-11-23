package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.Session.Placement;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.RankLadder;

/** Textos y valores derivados del Elo de cada modo que comparten varias pantallas. */
final class ModeStats {
    record Progress(float value, int color) {}

    private static RankLadder.Table stepsTable;
    private static int[] stepsCache;

    private ModeStats() {}

    static String profileLabel(Mode mode) {
        if (!Session.eloAvailable) return "Elo no disponible";
        if (Session.ratings.get(mode.command()) instanceof JsonObject stats && stats.has("calibrated")) {
            if (!stats.get("calibrated").getAsBoolean() && stats.has("games")) {
                return "Calibración " + stats.get("games").getAsInt() + "/" + Session.calibrationGames;
            }
            if (stats.get("rank") instanceof JsonObject rank && rank.has("label") && stats.has("elo")) {
                return rank.get("label").getAsString() + " · " + stats.get("elo").getAsInt() + " Elo";
            }
            if (stats.has("elo") && !Session.PLACEMENTS.containsKey(mode.command())) return stats.get("elo").getAsInt() + " Elo";
        }
        Placement placement = Session.PLACEMENTS.get(mode.command());
        return placement == null ? "Cargando…" : placement.played() < 5 ? placement.label()
                : placement.label() + " · " + placement.elo();
    }

    /** Líneas de tooltip para un Elo: rango (con su color), Elo y lo que falta para la siguiente división. */
    static List<Component> rankTooltip(String title, int elo) {
        var lines = new ArrayList<Component>();
        if (title != null) lines.add(Component.literal(title).withStyle(style -> style.withColor(0xF5ECD9)));
        String label = elo >= RankLadder.MIN_ELO ? RankLadder.labelFor(elo) : "Sin rango";
        int color = RankLadder.rankFor(Math.max(elo, RankLadder.MIN_ELO)).color() & 0xFFFFFF;
        lines.add(Component.literal(label + " · " + elo + " Elo").withStyle(style -> style.withColor(color)));
        int next = -1;
        for (int step : divisionSteps()) {
            if (step > elo) {
                next = step;
                break;
            }
        }
        if (next < 0 || next >= Session.rankTable.maximum()) {
            lines.add(Component.literal(next < 0 ? "Elo máximo alcanzado" : "Faltan " + (next - elo) + " para el máximo")
                    .withStyle(style -> style.withColor(0xBFB39D)));
        } else {
            lines.add(Component.literal("Faltan " + (next - elo) + " para " + RankLadder.labelFor(next))
                    .withStyle(style -> style.withColor(0xBFB39D)));
        }
        return lines;
    }

    static List<Component> modeTooltip(Mode mode) {
        if (!(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !stats.has("elo")) return List.of();
        return rankTooltip(mode.name(), stats.get("elo").getAsInt());
    }

    /** Insignia del rango calibrado en un modo, o −1 si aún calibra o no hay datos. */
    static int modeTier(Mode mode) {
        if (!Session.eloAvailable || !(Session.ratings.get(mode.command()) instanceof JsonObject stats)
                || !stats.has("calibrated") || !stats.get("calibrated").getAsBoolean()) return -1;
        if (stats.get("rank") instanceof JsonObject rank && rank.has("label")) {
            int tier = RankBadge.tierOf(rank.get("label").getAsString());
            if (tier >= 0) return tier;
        }
        return stats.has("elo") ? RankBadge.tierOfElo(stats.get("elo").getAsInt()) : -1;
    }

    /** Calibración (partidas jugadas / necesarias) o avance desde el mínimo de la división actual al de la siguiente. */
    static Progress modeProgress(Mode mode) {
        if (!Session.eloAvailable || !(Session.ratings.get(mode.command()) instanceof JsonObject stats) || !stats.has("calibrated")) return null;
        if (!stats.get("calibrated").getAsBoolean()) {
            if (!stats.has("games")) return null;
            return new Progress(stats.get("games").getAsInt() / (float) Math.max(1, Session.calibrationGames), mode.accent());
        }
        if (!stats.has("elo")) return null;
        int elo = stats.get("elo").getAsInt();
        int color = mode.accent();
        for (RankLadder.Rank rank : Session.rankTable.ranks()) {
            if (elo >= rank.first()) color = rank.color();
        }
        int[] steps = divisionSteps();
        for (int i = 0; i + 1 < steps.length; i++) {
            int from = steps[i];
            int to = steps[i + 1];
            if (elo >= from && elo < to) return new Progress((elo - from) / (float) (to - from), color);
        }
        return new Progress(elo >= Session.rankTable.maximum() ? 1f : 0f, color);
    }

    /** Mínimos de todas las divisiones más el Elo máximo, ordenados; se recalculan solo si cambia la escalera. */
    private static int[] divisionSteps() {
        if (stepsTable != Session.rankTable || stepsCache == null) {
            var ranks = Session.rankTable.ranks();
            int[] steps = new int[ranks.size() * 3 + 1];
            int i = 0;
            for (RankLadder.Rank rank : ranks) {
                steps[i++] = rank.first();
                steps[i++] = rank.second();
                steps[i++] = rank.third();
            }
            steps[i] = Session.rankTable.maximum();
            Arrays.sort(steps);
            stepsCache = steps;
            stepsTable = Session.rankTable;
        }
        return stepsCache;
    }
}
