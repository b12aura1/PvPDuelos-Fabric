package net.pvpduelos.client.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.hud.Notices;
import net.pvpduelos.client.hud.VersusOverlay;
import net.pvpduelos.client.menu.ProfileScreen.SeasonCategory;
import net.pvpduelos.client.menu.Session.ArenaDraft;
import net.pvpduelos.client.menu.Session.ChallengeOffer;
import net.pvpduelos.client.menu.Session.ChatLine;
import net.pvpduelos.client.menu.Session.HistoryRow;
import net.pvpduelos.client.menu.Session.ObservableMatch;
import net.pvpduelos.client.menu.Session.PartyMember;
import net.pvpduelos.client.menu.Session.PartyView;
import net.pvpduelos.client.menu.Session.Placement;
import net.pvpduelos.client.menu.Session.QueueKey;
import net.pvpduelos.client.menu.Session.RematchOffer;
import net.pvpduelos.client.menu.Session.RestoreStatus;
import net.pvpduelos.client.menu.Session.Standing;
import net.pvpduelos.client.menu.Session.StandingsBoard;
import net.pvpduelos.client.menu.Session.TeamChallengeView;
import net.pvpduelos.client.menu.Session.TeamMember;
import net.pvpduelos.client.menu.StaffScreen.StaffPlayer;
import net.pvpduelos.client.menu.StaffScreen.StaffState;
import net.pvpduelos.client.menu.StaffScreen.StaffTab;
import net.pvpduelos.client.ui.RankLadder;

/**
 * Comunicación con el plugin de Paper. El servidor envía JSON por los canales {@code pvpduelos:*} y, en servidores
 * antiguos, líneas de chat con el prefijo {@code [PvPDuelos:UI]}.
 */
public final class ServerBridge {
    private static final String OPEN = "[PvPDuelos:UI] OPEN";
    private static final Pattern PROFILE = Pattern.compile(
            "\\[PvPDuelos:UI] PROFILE (mace|spear|axe|sword|uhc|crystal) ([0-5]) ([0-9]{3,4})");

    private record BridgeMessage(CustomPacketPayload.Type<BridgeMessage> type, String text)
            implements CustomPacketPayload {}

    private ServerBridge() {}

    public static void register() {
        listen("open", text -> {
            if ("main".equals(text)) {
                Session.compatibleServer = true;
                openMenu(Minecraft.getInstance());
            }
        });
        listen("event", ServerBridge::readEvent);
        listen("state", ServerBridge::readState);
        listen("arena_open", ServerBridge::openArenaScreen);
        listen("lobby", ServerBridge::readLobby);
        listen("duel_hud", ServerBridge::readCombatHud);
        listen("team_hud", ServerBridge::readCombatHud);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Session.LOBBY_PRESENTATION.connected());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Session.reset());
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            Minecraft client = Minecraft.getInstance();
            if (overlay || client.player == null || client.hasSingleplayerServer()) return true;
            String content = message.getString();
            if (content.startsWith("[Party] ")) rememberPartyChat(content);
            if (OPEN.equals(content)) {
                Session.compatibleServer = true;
                openMenu(client);
                return false;
            }
            var profile = PROFILE.matcher(content);
            if (!profile.matches()) return true;
            int elo = Integer.parseInt(profile.group(3));
            if (elo < RankLadder.MIN_ELO || elo > RankLadder.MAX_ELO) return true;
            Session.PLACEMENTS.put(profile.group(1), new Placement(Integer.parseInt(profile.group(2)), elo));
            return false;
        });
    }

    /** Guarda la última línea de cada jugador en el chat de party para mostrarla junto a su retrato. */
    private static void rememberPartyChat(String line) {
        int colon = line.indexOf(": ", 8);
        if (colon <= 8 || colon - 8 > 16) return;
        if (Session.PARTY_CHAT.size() > 32) Session.PARTY_CHAT.clear();
        Session.PARTY_CHAT.put(line.substring(8, colon), new ChatLine(line.substring(colon + 2), System.nanoTime()));
    }

    private static void listen(String channel, Consumer<String> receiver) {
        var type = new CustomPacketPayload.Type<BridgeMessage>(Identifier.fromNamespaceAndPath("pvpduelos", channel));
        PayloadTypeRegistry.clientboundPlay().register(type,
                ByteBufCodecs.STRING_UTF8.map(text -> new BridgeMessage(type, text), BridgeMessage::text));
        ClientPlayNetworking.registerGlobalReceiver(type, (message, context) -> receiver.accept(message.text()));
    }

    /** Cierra el menú abierto, p. ej. cuando empieza la presentación de un duelo. */
    private static void closePanel() {
        var client = Minecraft.getInstance();
        if (client.gui.screen() instanceof DuelPanel) client.gui.setScreen(null);
    }

    private static long deadlineIn(long seconds) {
        return System.nanoTime() + seconds * 1_000_000_000L;
    }

    private static void openMenu(Minecraft client) {
        if (client.player != null && client.gui.screen() == null && !client.hasSingleplayerServer()) {
            client.gui.setScreen(Session.restoreStatus == RestoreStatus.NONE ? new LobbyScreen() : new RecoveryScreen());
        }
    }

    private static void readLobby(String text) {
        try {
            var payload = JsonParser.parseString(text).getAsJsonObject();
            switch (payload.get("type").getAsString()) {
                case "queue_counts" -> readQueueCounts(payload);
                case "staff_state" -> {
                    StaffScreen.staffState = StaffState.read(payload);
                    if (Minecraft.getInstance().gui.screen() instanceof StaffScreen screen) screen.reload();
                }
                case "staff_player" -> {
                    StaffScreen.staffPlayer = StaffPlayer.read(payload);
                    if (Minecraft.getInstance().gui.screen() instanceof StaffScreen screen) screen.reload();
                }
                case "arena_states" -> {
                    var modes = payload.getAsJsonObject("modes");
                    Map<String, String> next = new HashMap<>();
                    for (Mode mode : Mode.ALL) {
                        if (modes.has(mode.command())) next.put(mode.command(), modes.get(mode.command()).getAsString());
                    }
                    Session.arenaStates = Map.copyOf(next);
                    Session.kitCapturePreview = payload.has("Session.kitCapturePreview") && payload.get("Session.kitCapturePreview").getAsBoolean();
                    Session.arenaEditAcknowledgements = payload.has("arenaEditAck") && payload.get("arenaEditAck").getAsBoolean();
                }
                case "arena_edit_failed" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof ArenaModes screen) {
                        screen.editFailed(payload.get("requestId").getAsString(), payload.get("reason").getAsString());
                    }
                }
                case "kit_capture_preview" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof CaptureKitScreen screen) screen.receivePreview(payload);
                }
                case "kit_capture_result" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof CaptureKitScreen screen) screen.receiveResult(payload);
                }
                case "party_state" -> readParty(payload);
                case "team_offer" -> readTeamChallenge(payload);
                case "arena_draft" -> Session.arenaDraft = new ArenaDraft(payload.get("mode").getAsString(),
                        payload.get("first").getAsString(), payload.get("second").getAsString(),
                        payload.get("cornerOne").getAsBoolean(), payload.get("cornerTwo").getAsBoolean(),
                        payload.get("issue").getAsString(), payload.has("publishAck") && payload.get("publishAck").getAsBoolean(),
                        payload.has("spawnPreview") && payload.get("spawnPreview").getAsBoolean(),
                        readText(payload, "third"), readText(payload, "fourth"));
                case "arena_publish_failed" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof ArenaEditor screen) {
                        screen.publishFailed(payload.get("requestId").getAsString(), payload.get("reason").getAsString());
                    }
                }
                case "observable_matches" -> {
                    List<ObservableMatch> matches = new ArrayList<>();
                    for (var value : payload.getAsJsonArray("rows")) {
                        if (matches.size() >= 12) break;
                        var row = value.getAsJsonObject();
                        String first = row.get("first").getAsString();
                        if (!Players.validName(first)) continue;
                        matches.add(new ObservableMatch(UUID.fromString(row.get("id").getAsString()), first,
                                row.get("second").getAsString(), row.get("mode").getAsString(),
                                row.has("teamSize") && row.get("teamSize").getAsInt() == 2,
                                readHealth(row, "firstHealth"), readHealth(row, "secondHealth")));
                    }
                    Session.observableMatches = List.copyOf(matches);
                    Session.observableReceivedAt = System.nanoTime();
                }
                case "kits" -> {
                    var modes = payload.getAsJsonObject("modes");
                    Map<String, List<ItemStack>> next = new HashMap<>();
                    for (Mode mode : Mode.ALL) {
                        var entries = modes.getAsJsonArray(mode.command());
                        if (entries == null || entries.size() != 41) continue;
                        next.put(mode.command(), readKitItems(entries));
                    }
                    boolean acknowledges = payload.has("kitAck") && payload.get("kitAck").getAsBoolean();
                    Session.KITS.putAll(next);
                    Session.kitAcknowledgements = acknowledges;
                    if (Minecraft.getInstance().gui.screen() instanceof KitScreen screen) screen.receiveKits(payload);
                }
                case "top" -> {
                    var entries = new ArrayList<Standing>();
                    for (var element : payload.getAsJsonArray("rows")) {
                        if (entries.size() >= 10) break;
                        var row = element.getAsJsonObject();
                        int elo = row.get("elo").getAsInt();
                        JsonObject rank = row.get("rank") instanceof JsonObject value ? value : null;
                        String label = rank != null && rank.has("label") ? rank.get("label").getAsString() : "";
                        int color = rank != null && rank.has("color")
                                ? 0xFF000000 | (rank.get("color").getAsInt() & 0xFFFFFF) : RankLadder.rankFor(elo).color();
                        entries.add(new Standing(row.get("name").getAsString(), elo,
                                row.has("modes") ? row.get("modes").getAsInt() : 0, label, color));
                    }
                    int position = payload.has("position") ? payload.get("position").getAsInt() : -1;
                    int total = payload.has("total") ? payload.get("total").getAsInt() : 0;
                    String key = payload.get("mode").getAsString();
                    if (!"global".equals(key) && Mode.byId(key) == null) break;
                    var rows = List.copyOf(entries);
                    var previous = Session.LAST_STANDING_ROWS.put(key, rows);
                    var changes = new HashMap<String, Integer>();
                    if (previous != null) {
                        var places = new HashMap<String, Integer>();
                        for (int i = 0; i < previous.size(); i++) places.put(previous.get(i).player(), i);
                        for (int i = 0; i < rows.size(); i++) {
                            String name = rows.get(i).player();
                            Integer before = places.get(name);
                            if (before != null && before != i) changes.put(name, before - i);
                        }
                    }
                    Session.STANDINGS.put(key, new StandingsBoard(rows, position, total, Map.copyOf(changes), System.nanoTime()));
                }
                case "history" -> {
                    var entries = new ArrayList<HistoryRow>();
                    for (var value : payload.getAsJsonArray("rows")) {
                        if (entries.size() >= 8) break;
                        var row = value.getAsJsonObject();
                        entries.add(new HistoryRow(row.get("outcome").getAsString(), row.get("opponent").getAsString(),
                                row.get("mode").getAsString(), row.get("ranked").getAsBoolean(),
                                row.get("seconds").getAsInt(), row.has("delta") ? row.get("delta").getAsInt() : null,
                                row.has("teamSize") && row.get("teamSize").getAsInt() == 2));
                    }
                    Session.historyRows = List.copyOf(entries);
                }
                default -> { }
            }
        } catch (RuntimeException ignored) {
            // Mensaje desconocido o mal formado: se ignora.
        }
    }

    private static void readParty(JsonObject data) {
        String message = data.has("message") ? data.get("message").getAsString() : "";
        var members = new ArrayList<PartyMember>();
        for (var value : data.getAsJsonArray("members")) {
            if (members.size() == 8) break;
            var row = value.getAsJsonObject();
            members.add(new PartyMember(row.get("name").getAsString(), row.get("leader").getAsBoolean()));
        }
        String token = data.has("inviteId") ? data.get("inviteId").getAsString() : null;
        if (token != null && !token.matches("[a-f0-9-]{36}")) token = null;
        long deadline = 0;
        if (token != null && data.has("inviteExpiresIn")) {
            int ttl = Math.clamp(data.get("inviteExpiresIn").getAsInt(), 0, 60);
            deadline = deadlineIn(ttl);
            if (Session.partyView != null && token.equals(Session.partyView.inviteId()) && Session.partyView.inviteDeadline() != 0) {
                deadline = Math.min(Session.partyView.inviteDeadline(), deadline);
            }
        }
        boolean rosterChanged = Session.partyView == null || !Session.partyView.members().equals(members);
        String previousInvite = Session.partyView == null ? null : Session.partyView.inviteId();
        if (token != null && !token.equals(previousInvite)) {
            String inviter = data.has("inviter") ? data.get("inviter").getAsString() : "Un jugador";
            float life = deadline == 0 ? 6f : Math.max(6f, (deadline - System.nanoTime()) / 1_000_000_000f);
            Session.NOTICES.push(new Notices.Notice("Invitación de party", inviter + " te invita a su party", 0xFF86E9B9,
                    null, new ItemStack(Items.BANNER.white()), Session.menuHint(), life));
        }
        var available = new ArrayList<String>();
        if (data.get("available") instanceof JsonArray list) {
            for (var value : list) {
                String name = value.getAsString();
                if (Players.validName(name) && available.size() < 12) available.add(name);
            }
        }
        Session.partyView = new PartyView(List.copyOf(members), data.get("leader").getAsBoolean(),
                Math.clamp(data.get("maxMembers").getAsInt(), 1, 8),
                data.has("inviter") ? data.get("inviter").getAsString() : null, token, deadline, List.copyOf(available));
        var screen = Minecraft.getInstance().gui.screen();
        if (screen instanceof PartyScreen partyScreen) partyScreen.receiveParty(message);
        if (rosterChanged && Session.seasonStats != null) {
            Session.seasonStats.remove(SeasonCategory.DUO.key);
            Session.seasonStats.remove("duoPartner");
        }
        if (rosterChanged && members.size() == 2 && screen instanceof ProfileScreen profile && profile.duoOnly) {
            profile.request("pvpduelos perfil");
        }
    }

    private static void readTeamChallenge(JsonObject payload) {
        TeamChallengeView offer = null;
        if (payload.has("id")) {
            String modeId = payload.get("mode").getAsString();
            Mode mode = Mode.byId(modeId);
            if (mode == null) return;
            var red = readTeamRoster(payload.getAsJsonArray("red"));
            var blue = readTeamRoster(payload.getAsJsonArray("blue"));
            if (red.size() != 2 || blue.size() != 2
                    || Stream.concat(red.stream(), blue.stream()).filter(TeamMember::self).count() != 1) return;
            var id = UUID.fromString(payload.get("id").getAsString());
            long deadline = deadlineIn(Math.clamp(payload.get("remaining").getAsInt(), 0, 45));
            if (Session.teamChallenge != null && id.equals(Session.teamChallenge.id())) deadline = Math.min(deadline, Session.teamChallenge.deadline());
            offer = new TeamChallengeView(id, mode, red, blue, deadline);
        }
        if (offer != null && !offer.selfReady() && (Session.teamChallenge == null || !Session.teamChallenge.id().equals(offer.id()))) {
            Session.NOTICES.push(new Notices.Notice("Reto 2 contra 2", offer.mode().name() + " · confírmalo en Party",
                    offer.mode().accent(), offer.mode().command(), null, Session.menuHint()));
        }
        Session.teamChallenge = offer;
        Session.teamChallengesSupported = true;
        String feedback = Objects.requireNonNullElse(readText(payload, "message"), "");
        var client = Minecraft.getInstance();
        if (client.gui.screen() instanceof TeamChallengeScreen screen) {
            screen.receive(feedback);
        } else if (client.gui.screen() instanceof SendChallengeScreen screen && screen.teams) {
            if (Session.activeTeamChallenge() != null && screen.parent instanceof TeamChallengeScreen parent) {
                parent.receive(feedback);
                client.gui.setScreen(parent);
            } else {
                screen.complete(feedback.isEmpty() ? "No hay un reto vigente." : feedback);
            }
        }
    }

    private static List<TeamMember> readTeamRoster(JsonArray rows) {
        if (rows == null || rows.size() != 2) return List.of();
        List<TeamMember> team = new ArrayList<>(2);
        for (var row : rows) {
            var member = row.getAsJsonObject();
            String name = readText(member, "name");
            if (name == null || name.isBlank()) return List.of();
            team.add(new TeamMember(name, member.get("ready").getAsBoolean(), member.get("self").getAsBoolean()));
        }
        return List.copyOf(team);
    }

    static List<ItemStack> readKitItems(JsonArray entries) {
        var items = new ArrayList<ItemStack>(entries.size());
        for (var entry : entries) {
            if (entry.isJsonNull()) {
                items.add(ItemStack.EMPTY);
                continue;
            }
            var item = entry.getAsJsonObject();
            Identifier id = Identifier.tryParse(item.get("id").getAsString());
            ItemStack stack = id == null ? ItemStack.EMPTY
                    : new ItemStack(BuiltInRegistries.ITEM.getValue(id), Math.clamp(item.get("count").getAsInt(), 1, 127));
            if (!stack.isEmpty() && item.has("glint") && item.get("glint").getAsBoolean()) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
            items.add(stack);
        }
        return List.copyOf(items);
    }

    private static void openArenaScreen(String message) {
        var client = Minecraft.getInstance();
        if (client.player == null || client.hasSingleplayerServer()) return;
        if ("arenas".equals(message)) {
            client.gui.setScreen(new ArenaModes());
        } else if ("staff".equals(message)) {
            client.gui.setScreen(new StaffScreen(StaffTab.SUMMARY));
        } else if ("editor:fin".equals(message)) {
            Session.editingMode = null;
            Session.arenaDraft = null;
            if (client.gui.screen() instanceof ArenaEditor || client.gui.screen() instanceof DiscardArenaScreen
                    || client.gui.screen() instanceof ArenaTeamSpawns) client.gui.setScreen(null);
        } else if (message.startsWith("editor:") && Mode.byId(message.substring(7)) instanceof Mode mode) {
            Session.editingMode = mode;
            client.gui.setScreen(new ArenaEditor(mode));
        }
    }

    static void replaceServerMenu(Minecraft client) {
        if (!Session.compatibleServer || client.player == null || client.hasSingleplayerServer()
                || !(client.gui.screen() instanceof ContainerScreen container)) return;
        String title = container.getTitle().getString();
        if ("PvPDuelos · Lobby".equals(title) || "⚔ Duelos PvP".equals(title)) {
            client.player.closeContainer();
            client.gui.setScreen(new LobbyScreen());
            return;
        }
        if ("✦ Editor de arenas".equals(title)) {
            client.player.closeContainer();
            client.gui.setScreen(new ArenaModes());
            return;
        }
        for (Mode mode : Mode.ALL) {
            if (title.equals("Editor · " + mode.name())) {
                client.player.closeContainer();
                client.gui.setScreen(new ArenaEditor(mode));
                return;
            }
        }
    }

    private static void readState(String text) {
        try {
            var state = JsonParser.parseString(text).getAsJsonObject();
            if (state.get("v").getAsInt() != 1) return;
            if (state.has("restoreStatus")) {
                Session.restoreStatus = switch (state.get("Session.restoreStatus").getAsString()) {
                    case "RETRYING" -> RestoreStatus.RETRYING;
                    case "NEEDS_ATTENTION" -> RestoreStatus.NEEDS_ATTENTION;
                    default -> RestoreStatus.NONE;
                };
            }
            var modes = state.getAsJsonObject("modes");
            if (modes == null) return;
            Session.calibrationGames = Math.max(1, state.get("Session.calibrationGames").getAsInt());
            Session.rankTable = RankLadder.readTable(state);
            Session.ratings = readRatings(modes);
            Session.seasonStats = state.get("Session.seasonStats") instanceof JsonObject profile ? readSeason(profile) : null;
            Session.eloAvailable = !state.has("Session.eloAvailable") || state.get("Session.eloAvailable").getAsBoolean();
            if (state.has("challenge")) {
                var offer = state.get("challenge");
                if (offer.isJsonNull()) Session.clearChallenge();
                else if (offer instanceof JsonObject value) readChallenge(value);
            }
            readRematch(state);
            if (state.has("teamChallenges")) Session.teamChallengesSupported = state.get("teamChallenges").getAsBoolean();
            readQueueCounts(state);
            Session.compatibleServer = true;
            if (state.has("combatHud")) {
                var hud = state.get("combatHud");
                if (hud.isJsonNull()) Session.COMBAT.sync(null);
                else if (hud instanceof JsonObject snapshot) Session.COMBAT.sync(snapshot);
            }
            if (state.get("match") instanceof JsonObject match) {
                Session.LOBBY_PRESENTATION.prioritizeCombat();
                if (match.get("teamIntro") instanceof JsonObject intro) showTeamVersus(intro);
                else if (match.has("countdown")) showVersus(match);
            } else {
                if (Session.versus != null && Session.versus.preparing()) Session.versus = null;
                if (state.get("queue") instanceof JsonObject queue) {
                    updateSearch(queue, queue.has("seconds") ? queue.get("seconds").getAsInt() : 0);
                } else if (Session.restoreStatus != RestoreStatus.NONE) {
                    Session.LOBBY_PRESENTATION.prioritizeCombat();
                } else {
                    Session.LOBBY_PRESENTATION.stopSearch();
                    Session.LOBBY_PRESENTATION.confirmServer();
                }
            }
        } catch (RuntimeException ignored) {
            // Estado desconocido o mal formado: se ignora.
        }
    }

    private static JsonObject readRatings(JsonObject modes) {
        var accepted = new JsonObject();
        for (Mode mode : Mode.ALL) {
            if (!(modes.get(mode.command()) instanceof JsonObject stats)) continue;
            if (!(stats.get("calibrated") instanceof JsonPrimitive calibrated) || !calibrated.isBoolean()) continue;
            Integer games = readNonNegativeInt(stats, "games");
            Integer elo = readNonNegativeInt(stats, "elo");
            if (games == null || elo == null) continue;
            var value = new JsonObject();
            value.addProperty("calibrated", calibrated.getAsBoolean());
            value.addProperty("games", games);
            value.addProperty("elo", elo);
            for (String key : new String[] {"wins", "losses", "draws"}) {
                Integer count = readNonNegativeInt(stats, key);
                if (count != null) value.addProperty(key, count);
            }
            if (calibrated.getAsBoolean() && stats.get("rank") instanceof JsonObject rank) {
                JsonObject validated = readRank(rank);
                if (validated != null) value.add("rank", validated);
            }
            accepted.add(mode.command(), value);
        }
        return accepted;
    }

    private static JsonObject readRank(JsonObject rank) {
        Integer index = readNonNegativeInt(rank, "index");
        String label = readText(rank, "label");
        if (index == null || label == null) return null;
        var accepted = new JsonObject();
        accepted.addProperty("index", index);
        accepted.addProperty("label", label);
        String name = readText(rank, "name");
        if (name != null) accepted.addProperty("name", name);
        Integer color = readNonNegativeInt(rank, "color");
        if (color != null) accepted.addProperty("color", color);
        Integer minimum = readNonNegativeInt(rank, "minElo");
        Integer target = readNonNegativeInt(rank, "targetElo");
        if (minimum != null && target != null && target > minimum) {
            accepted.addProperty("minElo", minimum);
            accepted.addProperty("targetElo", target);
            String next = readText(rank, "nextLabel");
            if (next != null) accepted.addProperty("nextLabel", next);
        }
        return accepted;
    }

    private static JsonObject readSeason(JsonObject profile) {
        String name = readText(profile, "name");
        if (name == null) return null;
        var accepted = new JsonObject();
        accepted.addProperty("name", name);
        if (profile.has("secondsLeft")) {
            long remaining = Math.clamp(profile.get("secondsLeft").getAsLong(), 0L, 31_536_000L);
            accepted.addProperty("deadline", deadlineIn(remaining));
        }
        for (SeasonCategory category : SeasonCategory.values()) {
            JsonObject modes = readSeasonModes(profile.get(category.key));
            if (!modes.isEmpty()) accepted.add(category.key, modes);
        }
        if (accepted.size() == 1) return null;
        String partner = readText(profile, "duoPartner");
        if (partner != null && accepted.has(SeasonCategory.DUO.key)) accepted.addProperty("duoPartner", partner);
        return accepted;
    }

    private static float readHealth(JsonObject row, String key) {
        if (!(row.get(key) instanceof JsonPrimitive number) || !number.isNumber()) return -1f;
        float ratio = number.getAsFloat();
        return Float.isFinite(ratio) && ratio >= 0f && ratio <= 1f ? ratio : -1f;
    }

    private static JsonObject readSeasonModes(JsonElement data) {
        var acceptedModes = new JsonObject();
        if (!(data instanceof JsonObject modes)) return acceptedModes;
        for (Mode mode : Mode.ALL) {
            if (!(modes.get(mode.command()) instanceof JsonObject stats)) continue;
            var accepted = new JsonObject();
            for (String field : List.of("wins", "losses", "draws", "streak", "bestStreak")) {
                Integer value = readNonNegativeInt(stats, field);
                if (value != null) accepted.addProperty(field, value);
            }
            if (accepted.size() == 5) acceptedModes.add(mode.command(), accepted);
        }
        return acceptedModes;
    }

    private static Integer readNonNegativeInt(JsonObject source, String field) {
        if (!(source.get(field) instanceof JsonPrimitive value) || !value.isNumber()) return null;
        try {
            int parsed = Integer.parseInt(value.getAsString());
            return parsed >= 0 ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String readText(JsonObject source, String field) {
        return source.get(field) instanceof JsonPrimitive value && value.isString() ? value.getAsString() : null;
    }

    private static void readQueueCounts(JsonObject data) {
        if (!(data.get("queues") instanceof JsonArray counts)) return;
        Map<QueueKey, Integer> next = new HashMap<>();
        for (var value : counts) {
            if (next.size() >= Mode.ALL.length * 2) break;
            if (!(value instanceof JsonObject row) || !row.has("mode") || !row.has("ranked") || !row.has("waiting")) continue;
            next.put(new QueueKey(row.get("mode").getAsString(), row.get("ranked").getAsBoolean()),
                    Math.max(0, row.get("waiting").getAsInt()));
        }
        Session.queueCounts = Map.copyOf(next);
    }

    private static void updateSearch(JsonObject queue, int elapsed) {
        var lobby = Session.LOBBY_PRESENTATION;
        String modeId = queue.get("mode").getAsString();
        Mode mode = Mode.byId(modeId);
        if (mode == null) {
            lobby.stopSearch();
            return;
        }
        boolean ranked = queue.get("ranked").getAsBoolean();
        int estimate = queue.has("estimate") ? Math.clamp(queue.get("estimate").getAsInt(), 1, 600) : 0;
        lobby.searching(mode.name(), ranked, new ItemStack(mode.icon()), mode.accent(), elapsed, estimate);
        if (queue.has("arenaReady")) lobby.arenaStatus(mode.name(), ranked, queue.get("arenaReady").getAsBoolean());
        var client = Minecraft.getInstance();
        if (client.gui.screen() instanceof ModesScreen screen && screen.awaiting(modeId, ranked)) client.gui.setScreen(null);
    }

    private static void readCombatHud(String text) {
        try {
            if (Session.COMBAT.active(JsonParser.parseString(text).getAsJsonObject()) && Session.versus != null) {
                var duel = Session.COMBAT.currentDuel();
                if (duel != null) beginFight(duel.id().toString());
            }
        } catch (RuntimeException ignored) {
            // Si el HUD llega mal formado se mantiene la presentación actual.
        }
    }

    private static void readEvent(String text) {
        try {
            var event = JsonParser.parseString(text).getAsJsonObject();
            if (event.get("v").getAsInt() != 1) return;
            String type = event.get("type").getAsString();
            String matchId = event.has("id") ? event.get("id").getAsString() : null;
            switch (type) {
                case "challenge_invite" -> readChallenge(event);
                case "rematch_closed" -> {
                    if (Session.rematchOffer != null && Session.rematchOffer.id().toString().equals(matchId)) Session.rematchOffer = null;
                }
                case "challenge_feedback" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof SendChallengeScreen screen && !screen.teams) {
                        screen.complete(event.get("message").getAsString());
                    } else if (Minecraft.getInstance().gui.screen() instanceof RematchScreen screen) {
                        screen.feedback = event.get("message").getAsString();
                    }
                }
                case "challenge_closed" -> {
                    if (Session.challengeOffer != null && Session.challengeOffer.token().toString().equals(event.get("token").getAsString())) {
                        Session.clearChallenge();
                    }
                }
                case "queue_join" -> updateSearch(event, 0);
                case "queue_arena" -> {
                    Mode mode = Mode.byId(event.get("mode").getAsString());
                    if (mode != null) {
                        Session.LOBBY_PRESENTATION.arenaStatus(mode.name(), event.get("ranked").getAsBoolean(),
                                event.get("ready").getAsBoolean());
                    }
                }
                case "queue_rejected" -> {
                    if (Minecraft.getInstance().gui.screen() instanceof ModesScreen screen
                            && screen.awaiting(event.get("mode").getAsString(), event.get("ranked").getAsBoolean())) {
                        screen.rejectSearch(event.get("message").getAsString());
                    }
                }
                case "queue_leave" -> Session.LOBBY_PRESENTATION.stopSearch();
                case "team_found" -> {
                    Session.LOBBY_PRESENTATION.prioritizeCombat();
                    if (event.has("countdown")) showTeamVersus(event);
                    else Session.versus = null;
                    closePanel();
                }
                case "match_found" -> {
                    Session.LOBBY_PRESENTATION.prioritizeCombat();
                    showVersus(event);
                }
                case "countdown" -> {
                    var versus = Session.versus;
                    if (versus != null && versus.preparing() && !versus.expired() && versus.accepts(matchId)) {
                        versus.countdown(event.get("value").getAsInt());
                        Minecraft.getInstance().gui.hud.clearTitles();
                    }
                }
                case "fight" -> beginFight(matchId);
                case "result" -> {
                    if (Session.versus != null && !Session.versus.accepts(matchId)) return;
                    Session.versus = null;
                    Session.COMBAT.finished(event);
                    readRematch(event);
                    var client = Minecraft.getInstance();
                    if (client.gui.screen() instanceof ActiveDuelControls controls
                            && (matchId == null || controls.duel.id().toString().equals(matchId))) client.gui.setScreen(null);
                    client.gui.hud.clearTitles();
                }
                default -> { }
            }
        } catch (RuntimeException ignored) {
            // Evento desconocido o mal formado: se ignora.
        }
    }

    private static void readRematch(JsonObject packet) {
        if (!packet.has("rematch")) return;
        if (!(packet.get("rematch") instanceof JsonObject data)) {
            Session.rematchOffer = null;
            return;
        }
        var id = UUID.fromString(data.get("id").getAsString());
        long deadline = deadlineIn(Math.clamp(data.get("expiresIn").getAsInt(), 0, 120));
        var previous = Session.rematchOffer;
        // La misma oferta llega en varios paquetes: nunca alargamos el plazo que ya se está mostrando.
        if (previous != null && previous.id().equals(id)) deadline = Math.min(deadline, previous.deadline());
        Session.rematchOffer = new RematchOffer(id, data.get("opponent").getAsString(), data.get("mode").getAsString(), deadline);
    }

    private static void readChallenge(JsonObject event) {
        int expires = Math.clamp(event.get("expiresIn").getAsInt(), 0, 30);
        Mode mode = Mode.byId(event.get("mode").getAsString());
        if (expires == 0 || mode == null) return;
        var token = UUID.fromString(event.get("token").getAsString());
        String sender = event.get("from").getAsString();
        long deadline = deadlineIn(expires);
        var previous = Session.challengeOffer;
        if (previous != null && previous.token().equals(token)) {
            deadline = Math.min(deadline, previous.expiresAt());
        } else {
            var key = Session.menuKey;
            String hint = key == null || key.isUnbound() ? "" : key.getTranslatedKeyMessage().getString() + " · Responder";
            Session.NOTICES.push(new Notices.Notice("Reto de " + sender, mode.name() + " · Unranked", mode.accent(),
                    mode.command(), null, hint, expires));
        }
        Session.challengeOffer = new ChallengeOffer(token, sender, mode, deadline);
    }

    private static void showVersus(JsonObject data) {
        int remaining = Math.clamp(data.get("countdown").getAsInt(), 0, 10);
        String id = data.has("id") ? data.get("id").getAsString() : null;
        if (remaining == 0) {
            Session.COMBAT.clearResult();
            if (id != null) beginFight(id);
            return;
        }
        String modeId = data.get("mode").getAsString();
        String opponent = data.get("opponent").getAsString();
        if (Session.versus != null && Session.versus.duplicates(id, modeId, opponent)) {
            Session.versus.countdown(remaining);
            return;
        }
        Mode mode = Mode.byId(modeId);
        if (mode == null) return;
        Session.COMBAT.clearResult();
        Session.versus = new VersusOverlay(id, modeId, mode.name(), new ItemStack(mode.icon()), mode.accent(),
                opponent, data.get("ranked").getAsBoolean(),
                remaining, data.getAsJsonObject("playerStats"), data.getAsJsonObject("opponentStats"));
        closePanel();
    }

    private static void showTeamVersus(JsonObject data) {
        int remaining = Math.clamp(data.get("countdown").getAsInt(), 0, 10);
        String id = UUID.fromString(data.get("id").getAsString()).toString();
        if (remaining == 0) {
            Session.COMBAT.clearResult();
            beginFight(id);
            return;
        }
        String modeId = data.get("mode").getAsString();
        if (Session.versus != null && Session.versus.duplicates(id, modeId, "")) {
            Session.versus.countdown(remaining);
            return;
        }
        Mode mode = Mode.byId(modeId);
        if (mode == null) return;
        List<GameProfile> red = readTeamProfiles(data.getAsJsonArray("red"));
        List<GameProfile> blue = readTeamProfiles(data.getAsJsonArray("blue"));
        if (red.size() != 2 || blue.size() != 2
                || Stream.concat(red.stream(), blue.stream()).map(GameProfile::id).distinct().count() != 4) return;
        Session.COMBAT.clearResult();
        Session.versus = new VersusOverlay(id, modeId, mode.name(), new ItemStack(mode.icon()), mode.accent(), remaining,
                new VersusOverlay.Teams(red, blue));
        closePanel();
    }

    private static List<GameProfile> readTeamProfiles(JsonArray entries) {
        if (entries == null || entries.size() != 2) return List.of();
        List<GameProfile> profiles = new ArrayList<>(2);
        for (var entry : entries) {
            var profile = entry.getAsJsonObject();
            String name = readText(profile, "name");
            String id = readText(profile, "id");
            if (name == null || name.isBlank() || id == null) return List.of();
            profiles.add(new GameProfile(UUID.fromString(id), name));
        }
        return List.copyOf(profiles);
    }

    static void beginFight(String matchId) {
        if (Session.versus != null && Session.versus.accepts(matchId) && Session.versus.beginFight()) {
            Minecraft.getInstance().gui.hud.clearTitles();
        }
    }
}
