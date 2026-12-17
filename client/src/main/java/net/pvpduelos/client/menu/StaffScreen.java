package net.pvpduelos.client.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.UiKit;

/**
 * Panel de staff: resumen con accesos (arenas, kits, holograma, anuncio), duelos en curso (observar, cancelar,
 * dar la victoria), jugadores (ficha, penalizar, perdonar, sacar de cola, reiniciar Elo) y colas por modo (abrir,
 * cerrar, vaciar, colocar portal). Las acciones destructivas piden un segundo clic.
 */
final class StaffScreen extends DuelPanel {
    private record StaffMatch(String id, Mode mode, boolean ranked, boolean teams, String red, String blue,
                              int elapsed, boolean preparing, int remaining) {}

    private record StaffQueue(Mode mode, int ranked, int unranked, boolean closed, boolean arena) {}

    record StaffState(int online, int penalized, List<StaffMatch> matches, List<StaffQueue> queues,
                      int boards, List<String> portals, Set<String> customKits) {
        static StaffState read(JsonObject data) {
            var matches = new ArrayList<StaffMatch>();
            for (var value : data.getAsJsonArray("matches")) {
                var row = value.getAsJsonObject();
                Mode mode = Mode.byId(row.get("mode").getAsString());
                if (mode == null) continue;
                matches.add(new StaffMatch(row.get("id").getAsString(), mode, row.get("ranked").getAsBoolean(),
                        row.get("teams").getAsBoolean(), row.get("red").getAsString(), row.get("blue").getAsString(),
                        row.get("elapsed").getAsInt(), row.get("preparing").getAsBoolean(), row.get("remaining").getAsInt()));
            }
            var queues = new ArrayList<StaffQueue>();
            for (var value : data.getAsJsonArray("queues")) {
                var row = value.getAsJsonObject();
                Mode mode = Mode.byId(row.get("mode").getAsString());
                if (mode == null) continue;
                queues.add(new StaffQueue(mode, row.get("ranked").getAsInt(), row.get("unranked").getAsInt(),
                        row.get("closed").getAsBoolean(), row.get("arena").getAsBoolean()));
            }
            var portals = new ArrayList<String>();
            if (data.get("portals") instanceof JsonArray list) list.forEach(v -> portals.add(v.getAsString()));
            var custom = new HashSet<String>();
            if (data.get("customKits") instanceof JsonArray list) list.forEach(v -> custom.add(v.getAsString()));
            return new StaffState(data.get("online").getAsInt(), data.get("penalized").getAsInt(),
                    List.copyOf(matches), List.copyOf(queues), data.has("boards") ? data.get("boards").getAsInt() : 0,
                    List.copyOf(portals), Set.copyOf(custom));
        }

        int queued() {
            return queues.stream().mapToInt(q -> q.ranked() + q.unranked()).sum();
        }
    }

    private record StaffRating(Mode mode, int elo, int games, boolean calibrated, String rank) {}

    record StaffPlayer(boolean found, String query, String name, boolean online, String match, String queue,
                       int penalty, List<StaffRating> ratings) {
        static StaffPlayer read(JsonObject data) {
            String query = data.get("query").getAsString();
            if (!data.get("found").getAsBoolean()) return new StaffPlayer(false, query, query, false, "", "", 0, List.of());
            var ratings = new ArrayList<StaffRating>();
            for (var value : data.getAsJsonArray("ratings")) {
                var row = value.getAsJsonObject();
                Mode mode = Mode.byId(row.get("mode").getAsString());
                if (mode == null) continue;
                ratings.add(new StaffRating(mode, row.get("elo").getAsInt(), row.get("games").getAsInt(),
                        row.get("calibrated").getAsBoolean(), row.has("rank") ? row.get("rank").getAsString() : ""));
            }
            return new StaffPlayer(true, query, data.get("name").getAsString(), data.get("online").getAsBoolean(),
                    data.get("match").getAsString(), data.get("queue").getAsString(), data.get("penalty").getAsInt(),
                    List.copyOf(ratings));
        }
    }

    static StaffState staffState;
    static StaffPlayer staffPlayer;

    enum StaffTab {
        SUMMARY("Resumen"), MATCHES("Duelos"), PLAYERS("Jugadores"), QUEUES("Colas"), LOBBY("Lobby");

        final String label;

        StaffTab(String label) {
            this.label = label;
        }
    }

    private final StaffTab tab;

    private static String searchText = "";
    private static String announceText = "";
    private static Mode resetMode = Mode.ALL[0];

    private String armed;
    private long armedAt;
    private EditBox search;
    private EditBox announce;
    private long requestedAt;

    StaffScreen(StaffTab tab) {
        super("Panel de staff", "Gestiona duelos, jugadores y colas en directo", null);
        this.tab = tab;
    }

    void reload() {
        rebuildWidgets();
    }

    /** Primer clic arma la acción; el segundo, antes de 3 s, la ejecuta. */
    private boolean confirm(String key) {
        long now = System.nanoTime();
        if (key.equals(armed) && now - armedAt < 3_000_000_000L) {
            armed = null;
            return true;
        }
        armed = key;
        armedAt = now;
        rebuildWidgets();
        return false;
    }

    private String armedLabel(String key, String label) {
        return key.equals(armed) && System.nanoTime() - armedAt < 3_000_000_000L ? "¿Seguro?" : label;
    }

    private void staff(String args) {
        request("modmenu staff " + args);
    }

    @Override
    protected void init() {
        layout(480, Math.clamp(height - 8, 200, 290));
        int x = left + 12;
        int inner = panelWidth - 24;
        int tabWidth = (inner - 4 * 5) / 5;
        for (StaffTab choice : StaffTab.values()) {
            Button button = action(choice.label,
                    () -> { if (choice != tab) minecraft.gui.setScreen(new StaffScreen(choice)); },
                    x + choice.ordinal() * (tabWidth + 5), top + 40, tabWidth);
            if (choice == tab) markTab(button);
        }
        int footer = top + panelHeight - 24;
        int half = (inner - 5) / 2;
        action("Cerrar", this::onClose, x, footer, half);
        action("Actualizar", () -> { requestedAt = System.nanoTime(); staff("estado"); }, x + half + 5, footer, half);
        if (staffState == null && requestedAt == 0) {
            requestedAt = System.nanoTime();
            staff("estado");
        }
        int y = top + 66;
        switch (tab) {
            case SUMMARY -> initSummary(x, y, inner, footer);
            case MATCHES -> initMatches(x, y, inner, footer);
            case PLAYERS -> initPlayers(x, y, inner, footer);
            case QUEUES -> initQueues(x, y, inner, footer);
            case LOBBY -> initLobby(x, y, inner);
        }
    }

    /** Modo de la clasificación a colocar: null = rotativa. */
    private static Mode boardMode;
    private static Mode portalMode = Mode.ALL[0];

    private void initLobby(int x, int y, int inner) {
        int bw = (inner - 4 * 5) / 5;
        int row1 = y + 30;
        action("Modo: " + (boardMode == null ? "Rotativa" : boardMode.name()), () -> {
            int index = boardMode == null ? -1 : Arrays.asList(Mode.ALL).indexOf(boardMode);
            boardMode = index + 1 >= Mode.ALL.length ? null : Mode.ALL[index + 1];
            rebuildWidgets();
        }, x, row1, bw);
        action("Colocar aquí", () -> staff("holograma " + (boardMode == null ? "todos" : boardMode.command())), x + (bw + 5), row1, bw);
        action(armedLabel("bq", "Quitar cercana"), () -> {
            if (confirm("bq")) staff("holograma quitar");
        }, x + 2 * (bw + 5), row1, bw);
        action("Subir", () -> staff("holograma subir"), x + 3 * (bw + 5), row1, bw);
        action("Bajar", () -> staff("holograma bajar"), x + 4 * (bw + 5), row1, bw);
        int row2 = y + 92;
        int pw = (inner - 2 * 5) / 3;
        action("Modo: " + portalMode.name(), () -> {
            portalMode = Mode.ALL[(Arrays.asList(Mode.ALL).indexOf(portalMode) + 1) % Mode.ALL.length];
            rebuildWidgets();
        }, x, row2, pw);
        action("Portal aquí", () -> staff("portal " + portalMode.command()), x + pw + 5, row2, pw);
        action(armedLabel("pq", "Quitar portal"), () -> {
            if (confirm("pq")) staff("portal " + portalMode.command() + " quitar");
        }, x + 2 * (pw + 5), row2, pw);
        action(armedLabel("bl", "Quitar todas las clasificaciones"), () -> {
            if (confirm("bl")) staff("holograma limpiar");
        }, x, y + 134, inner);
    }

    private void renderLobby(GuiGraphicsExtractor g, int x, int y, int inner) {
        UiKit.fittedText(g, font, "CLASIFICACIONES", x, y + 4, inner / 2, UiKit.ACCENT_LIGHT, false);
        UiKit.fittedText(g, font, staffState.boards() + " colocadas · Colócate donde quieras que aparezca y pulsa «Colocar aquí»",
                x, y + 16, inner, UiKit.TEXT_MUTED, false);
        UiKit.fittedText(g, font, "PORTALES DE MODO", x, y + 66, inner / 2, UiKit.ACCENT_LIGHT, false);
        String portals = staffState.portals().isEmpty() ? "Ninguno colocado"
                : String.join(", ", staffState.portals().stream().map(id -> {
                    Mode mode = Mode.byId(id);
                    return mode == null ? id : mode.name();
                }).toList());
        UiKit.fittedText(g, font, portals + " · Mira hacia donde quieras que quede de frente", x, y + 78, inner,
                UiKit.TEXT_MUTED, false);
        UiKit.fittedText(g, font, "Entrar en un portal busca Unranked; agachado, Ranked.", x, y + 118, inner,
                UiKit.alpha(UiKit.TEXT_MUTED, .8f), false);
    }

    private void initSummary(int x, int y, int inner, int footer) {
        int cardY = y + 40;
        int third = (inner - 10) / 3;
        addRenderableWidget(new Card("Arenas", () -> "Editar y publicar arenas", Items.GRASS_BLOCK, 0xFF86E9B9,
                () -> {
                    request("modmenu estado");
                    minecraft.gui.setScreen(new ArenaModes());
                }, x, cardY, third, 30));
        addRenderableWidget(new Card("Kits", () -> "Kit base de cada modo", Items.CHEST, 0xFFE0A36E,
                () -> minecraft.gui.setScreen(new FeatureModes(FeatureModes.Feature.TOURNAMENT_KITS, this)), x + third + 5, cardY, third, 30));
        addRenderableWidget(new Card("Lobby", () -> "Clasificaciones y portales", Items.GOLD_BLOCK, UiKit.ACCENT,
                () -> minecraft.gui.setScreen(new StaffScreen(StaffTab.LOBBY)), x + 2 * (third + 5), cardY, inner - 2 * (third + 5), 30));
        int annY = cardY + 46;
        int sendWidth = 70;
        announce = new EditBox(font, x, annY, inner - sendWidth - 5, 18, Component.literal("Anuncio"));
        announce.setMaxLength(120);
        announce.setHint(Component.literal("Escribe un anuncio para todo el servidor"));
        announce.setValue(announceText);
        announce.setResponder(value -> announceText = value);
        addRenderableWidget(announce);
        action(armedLabel("anuncio", "Anunciar"), () -> {
            if (announceText.isBlank()) return;
            if (!confirm("anuncio")) return;
            staff("anuncio " + announceText.trim());
            announceText = "";
            rebuildWidgets();
        }, x + inner - sendWidth, annY, sendWidth);
    }

    private int rowsFit(int y, int footer, int row) {
        return Math.max(1, (footer - 6 - y) / row);
    }

    private void initMatches(int x, int y, int inner, int footer) {
        if (staffState == null) return;
        int row = 30;
        int fit = rowsFit(y, footer, row);
        var matches = staffState.matches();
        for (int i = 0; i < Math.min(fit, matches.size()); i++) {
            StaffMatch match = matches.get(i);
            int ry = y + i * row;
            int bw = 52;
            int bx = x + inner - 4 * (bw + 4);
            action("Ver", () -> staff("observar " + match.id()), bx, ry + 5, bw);
            action(armedLabel("c" + match.id(), "Cancelar"), () -> {
                if (confirm("c" + match.id())) staff("cancelar " + match.id());
            }, bx + bw + 4, ry + 5, bw);
            action(armedLabel("r" + match.id(), "Gana rojo"), () -> {
                if (confirm("r" + match.id())) staff("ganador " + match.id() + " rojo");
            }, bx + 2 * (bw + 4), ry + 5, bw);
            action(armedLabel("a" + match.id(), "Gana azul"), () -> {
                if (confirm("a" + match.id())) staff("ganador " + match.id() + " azul");
            }, bx + 3 * (bw + 4), ry + 5, bw);
        }
    }

    private void initPlayers(int x, int y, int inner, int footer) {
        int searchWidth = 70;
        search = new EditBox(font, x, y, inner - searchWidth - 5, 18, Component.literal("Jugador"));
        search.setMaxLength(16);
        search.setHint(Component.literal("Nombre del jugador"));
        search.setValue(searchText);
        search.setResponder(value -> searchText = value);
        addRenderableWidget(search);
        action("Buscar", () -> {
            if (Players.validName(searchText)) {
                requestedAt = System.nanoTime();
                staff("jugador " + searchText);
            }
        }, x + inner - searchWidth, y, searchWidth);
        var info = staffPlayer;
        if (info == null || !info.found()) return;
        int by = footer - 26;
        int bw = (inner - 4 * 5) / 5;
        action("Penalizar 5 min", () -> staff("penalizar " + info.name() + " 300"), x, by, bw);
        action("Perdonar", () -> staff("perdonar " + info.name()), x + (bw + 5), by, bw);
        action("Sacar de cola", () -> staff("sacarcola " + info.name()), x + 2 * (bw + 5), by, bw);
        action("Modo: " + resetMode.name(), () -> {
            resetMode = Mode.ALL[(Arrays.asList(Mode.ALL).indexOf(resetMode) + 1) % Mode.ALL.length];
            rebuildWidgets();
        }, x + 3 * (bw + 5), by, bw);
        action(armedLabel("elo", "Reiniciar Elo"), () -> {
            if (confirm("elo")) staff("resetelo " + info.name() + " " + resetMode.command());
        }, x + 4 * (bw + 5), by, bw);
    }

    private void initQueues(int x, int y, int inner, int footer) {
        if (staffState == null) return;
        int row = Math.clamp((footer - 6 - y) / Math.max(1, staffState.queues().size()), 20, 30);
        int bw = 60;
        for (int i = 0; i < staffState.queues().size(); i++) {
            StaffQueue queue = staffState.queues().get(i);
            int ry = y + i * row;
            int by = ry + (row - 18) / 2;
            int bx = x + inner - 3 * (bw + 4);
            String key = "m" + queue.mode().command();
            action(queue.closed() ? "Abrir" : armedLabel(key, "Cerrar"), () -> {
                if (queue.closed()) staff("modo " + queue.mode().command() + " abrir");
                else if (confirm(key)) staff("modo " + queue.mode().command() + " cerrar");
            }, bx, by, bw);
            action("Vaciar cola", () -> staff("vaciarcola " + queue.mode().command()), bx + bw + 4, by, bw);
            action("Portal aquí", () -> staff("portal " + queue.mode().command()), bx + 2 * (bw + 4), by, bw);
        }
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int x = left + 12;
        int inner = panelWidth - 24;
        int y = top + 66;
        int footer = top + panelHeight - 24;
        if (staffState == null) {
            statusLine(graphics, x + inner / 2, y + 5, inner, "Consultando el servidor…", true);
            skeleton(graphics, x, y + 26, x + inner, 20, 5, 3);
            return;
        }
        switch (tab) {
            case SUMMARY -> renderSummary(graphics, x, y, inner);
            case MATCHES -> renderMatches(graphics, x, y, inner, footer);
            case PLAYERS -> renderPlayer(graphics, x, y + 26, inner, footer - 30);
            case QUEUES -> renderQueues(graphics, x, y, inner, footer);
            case LOBBY -> renderLobby(graphics, x, y, inner);
        }
    }

    private void stat(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int color) {
        UiKit.framed(g, x, y, x + w, y + 32, 6, UiKit.mix(UiKit.OUTLINE, color, .4f),
                UiKit.mix(UiKit.PANEL_LIGHT, color, .10f), UiKit.PANEL_SHADE);
        UiKit.cinematicSweep(g, x + 3, y + 2, x + w - 3, y + 18, color, 1,
                (seconds() - .05f) / .51f, UiKit.motion(minecraft) * .54f);
        g.pose().pushMatrix();
        float scale = Math.min(1.5f, Math.max(1, w - 10) / (float) Math.max(1, UiKit.width(font, value)));
        UiKit.scaleAround(g, x + w / 2f, y + 9, scale);
        g.centeredText(font, UiKit.text(value), x + w / 2, y + 5, color);
        g.pose().popMatrix();
        UiKit.fittedText(g, font, label, x + w / 2, y + 21, w - 8, UiKit.TEXT_MUTED, true);
    }

    private void renderSummary(GuiGraphicsExtractor g, int x, int y, int inner) {
        var state = staffState;
        int w = (inner - 15) / 4;
        stat(g, x, y, w, "Conectados", Integer.toString(state.online()), 0xFF86E9B9);
        stat(g, x + (w + 5), y, w, "Duelos activos", Integer.toString(state.matches().size()), 0xFF86AAFF);
        stat(g, x + 2 * (w + 5), y, w, "En cola", Integer.toString(state.queued()), UiKit.ACCENT);
        stat(g, x + 3 * (w + 5), y, w, "Penalizados", Integer.toString(state.penalized()), 0xFFF08A8A);
        UiKit.fittedText(g, font, "Anuncio global (título y chat para todos)", x, y + 76, inner, UiKit.TEXT_MUTED, false);
    }

    private void renderMatches(GuiGraphicsExtractor g, int x, int y, int inner, int footer) {
        var matches = staffState.matches();
        if (matches.isEmpty()) {
            emptyState(g, x + inner / 2, y + 10, "observe", "No hay duelos en curso", "Aquí aparecerán en cuanto empiece uno.", 0xFF86AAFF);
            return;
        }
        int row = 30;
        int fit = rowsFit(y, footer, row);
        int textRight = x + inner - 4 * 56 - 6;
        for (int i = 0; i < Math.min(fit, matches.size()); i++) {
            StaffMatch match = matches.get(i);
            int ry = y + i * row;
            UiKit.framed(g, x, ry, x + inner, ry + row - 3, 5, UiKit.mix(UiKit.OUTLINE, match.mode().accent(), .4f),
                    UiKit.mix(UiKit.PANEL_LIGHT, match.mode().accent(), .06f), UiKit.PANEL_SHADE);
            ModeEmblem.draw(g, match.mode().command(), x + 4, ry + 3, 21);
            String versus = match.red() + "  vs  " + match.blue();
            String meta = match.mode().name() + (match.teams() ? " · 2v2" : match.ranked() ? " · Ranked" : " · Unranked")
                    + "  ·  " + (match.preparing() ? "Preparando" : UiKit.clock(match.elapsed()) + " · quedan " + UiKit.clock(match.remaining()));
            UiKit.fittedText(g, font, versus, x + 30, ry + 4, textRight - x - 30, UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, meta, x + 30, ry + 15, textRight - x - 30, UiKit.TEXT_MUTED, false);
        }
        if (matches.size() > fit) {
            UiKit.fittedText(g, font, "+" + (matches.size() - fit) + " duelos más", x + inner / 2, footer - 12, inner, UiKit.TEXT_MUTED, true);
        }
    }

    private void renderPlayer(GuiGraphicsExtractor g, int x, int y, int inner, int bottom) {
        var info = staffPlayer;
        if (info == null) {
            statusLine(g, x + inner / 2, y + 20, inner, "Busca un jugador por su nombre.", false);
            return;
        }
        if (!info.found()) {
            statusLine(g, x + inner / 2, y + 20, inner, "No se encontró a " + info.query() + ".", false);
            return;
        }
        UiKit.framed(g, x, y, x + inner, y + 34, 6, UiKit.OUTLINE, UiKit.PANEL_LIGHT, UiKit.PANEL_SHADE);
        var connection = minecraft.getConnection();
        var player = connection == null ? null : Players.playerInfo(info.name());
        int textX = x + 8;
        if (player != null) {
            PlayerFaceExtractor.extractRenderState(g, player.getSkin(), x + 6, y + 5, 24);
            textX = x + 38;
        }
        UiKit.fittedText(g, font, info.name(), textX, y + 6, inner / 2, UiKit.TEXT_DARK, false);
        UiKit.round(g, textX + Math.min(inner / 2, UiKit.width(font, info.name())) + 6, y + 9, textX
                + Math.min(inner / 2, UiKit.width(font, info.name())) + 11, y + 14, 2, info.online() ? 0xFF86E9B9 : 0xFF8A8A8A);
        String where = !info.match().isEmpty() ? "En duelo · " + info.match()
                : !info.queue().isEmpty() ? "En cola · " + info.queue() : info.online() ? "En el lobby" : "Desconectado";
        if (info.penalty() > 0) where += "  ·  Penalizado " + info.penalty() + " s";
        UiKit.fittedText(g, font, where, textX, y + 19, x + inner - textX - 8, info.penalty() > 0 ? 0xFFF08A8A : UiKit.TEXT_MUTED, false);
        int gy = y + 40;
        int cw = (inner - 10) / 3;
        int ch = Math.max(20, Math.min(30, (bottom - gy - 5) / 2));
        for (int i = 0; i < info.ratings().size(); i++) {
            StaffRating rating = info.ratings().get(i);
            int cx = x + (i % 3) * (cw + 5);
            int cy = gy + (i / 3) * (ch + 5);
            boolean selected = rating.mode() == resetMode;
            UiKit.framed(g, cx, cy, cx + cw, cy + ch, 5, UiKit.mix(UiKit.OUTLINE, rating.mode().accent(), selected ? .8f : .3f),
                    UiKit.mix(UiKit.PANEL_LIGHT, rating.mode().accent(), selected ? .14f : .05f), UiKit.PANEL_SHADE);
            ModeEmblem.draw(g, rating.mode().command(), cx + 3, cy + (ch - 16) / 2f, 16);
            String line = rating.calibrated() ? rating.rank() + " · " + rating.elo() : "Calibración " + Math.min(rating.games(), 5) + "/5";
            UiKit.fittedText(g, font, rating.mode().name(), cx + 23, cy + ch / 2 - 9, cw - 27, UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, line, cx + 23, cy + ch / 2 + 1, cw - 27, UiKit.TEXT_MUTED, false);
        }
    }

    private void renderQueues(GuiGraphicsExtractor g, int x, int y, int inner, int footer) {
        var queues = staffState.queues();
        int row = Math.clamp((footer - 6 - y) / Math.max(1, queues.size()), 20, 30);
        int textRight = x + inner - 3 * 64 - 6;
        for (int i = 0; i < queues.size(); i++) {
            StaffQueue queue = queues.get(i);
            int ry = y + i * row;
            int accent = queue.closed() ? 0xFF8A8A8A : queue.mode().accent();
            UiKit.framed(g, x, ry, x + inner, ry + row - 3, 5, UiKit.mix(UiKit.OUTLINE, accent, .4f),
                    UiKit.mix(UiKit.PANEL_LIGHT, accent, .06f), UiKit.PANEL_SHADE);
            ModeEmblem.draw(g, queue.mode().command(), x + 4, ry + (row - 3 - 16) / 2f, 16);
            String status = (queue.closed() ? "Cerrado · " : "") + "Ranked " + queue.ranked() + " · Unranked " + queue.unranked()
                    + (queue.arena() ? "" : " · Sin arena");
            UiKit.fittedText(g, font, queue.mode().name(), x + 26, ry + (row - 3) / 2 - 9, textRight - x - 26,
                    queue.closed() ? 0xFFB0B0B0 : UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, status, x + 26, ry + (row - 3) / 2 + 1, textRight - x - 26,
                    queue.closed() ? 0xFFF08A8A : UiKit.TEXT_MUTED, false);
        }
    }
}
