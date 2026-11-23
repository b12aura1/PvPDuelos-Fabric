package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.hud.CombatPresentation;
import net.pvpduelos.client.hud.LobbyPresentation;
import net.pvpduelos.client.hud.Notices;
import net.pvpduelos.client.hud.VersusOverlay;
import net.pvpduelos.client.ui.RankLadder;
import net.pvpduelos.client.ui.UiParticles;

/** Todo lo que el servidor nos ha contado durante la conexión actual. Se vacía al desconectar. */
final class Session {
    record QueueKey(String mode, boolean ranked) {}

    record ArenaDraft(String mode, String first, String second, boolean cornerOne, boolean cornerTwo,
                      String issue, boolean publishAck, boolean spawnPreview, String third, String fourth) {
        boolean teamSpawns() {
            return third != null && fourth != null;
        }
    }

    record PartyMember(String name, boolean leader) {}

    record PartyView(List<PartyMember> members, boolean leader, int limit, String inviter,
                     String inviteId, long inviteDeadline, List<String> available) {
        boolean hasInvitation() {
            return inviteId != null && inviter != null && (inviteDeadline == 0 || System.nanoTime() - inviteDeadline < 0);
        }

        long remainingInvitation() {
            return secondsUntil(inviteDeadline);
        }
    }

    record TeamMember(String name, boolean ready, boolean self) {}

    record TeamChallengeView(UUID id, Mode mode, List<TeamMember> red, List<TeamMember> blue, long deadline) {
        int secondsLeft() {
            return secondsUntil(deadline);
        }

        boolean selfReady() {
            return members().anyMatch(member -> member.self() && member.ready());
        }

        long readyCount() {
            return members().filter(TeamMember::ready).count();
        }

        boolean allReady() {
            return readyCount() == red.size() + blue.size();
        }

        private Stream<TeamMember> members() {
            return Stream.concat(red.stream(), blue.stream());
        }
    }

    record HistoryRow(String outcome, String opponent, String mode, boolean ranked, int seconds,
                      Integer eloDelta, boolean teams) {}

    record ChallengeOffer(UUID token, String sender, Mode mode, long expiresAt) {
        int secondsLeft() {
            return secondsUntil(expiresAt);
        }
    }

    record RematchOffer(UUID id, String rival, String mode, long deadline) {}

    record ObservableMatch(UUID id, String first, String second, String mode, boolean teams,
                           float firstHealth, float secondHealth) {}

    record Standing(String player, int elo, int modes, String rank, int color) {}

    record StandingsBoard(List<Standing> rows, int position, int total, Map<String, Integer> changes, long updatedAt) {}

    record Placement(int played, int elo) {
        String label() {
            return played < 5 ? "Calibración " + played + "/5" : RankLadder.labelFor(elo);
        }
    }

    record ChatLine(String text, long at) {}

    enum RestoreStatus { NONE, RETRYING, NEEDS_ATTENTION }

    static final CombatPresentation COMBAT = new CombatPresentation();
    static final LobbyPresentation LOBBY_PRESENTATION = new LobbyPresentation();
    static final Notices NOTICES = new Notices();
    static final Map<String, Placement> PLACEMENTS = new HashMap<>();
    static final Map<String, List<ItemStack>> KITS = new HashMap<>();
    static final Map<String, StandingsBoard> STANDINGS = new HashMap<>();
    static final Map<String, List<Standing>> LAST_STANDING_ROWS = new HashMap<>();
    /** Último mensaje de party de cada jugador, para la burbuja sobre su tarjeta. */
    static final Map<String, ChatLine> PARTY_CHAT = new HashMap<>();
    static KeyMapping menuKey;
    static boolean compatibleServer;
    static RestoreStatus restoreStatus = RestoreStatus.NONE;
    static Map<QueueKey, Integer> queueCounts = Map.of();
    static Map<String, String> arenaStates = Map.of();
    static boolean kitCapturePreview;
    static boolean kitAcknowledgements;
    static boolean arenaEditAcknowledgements;
    static ArenaDraft arenaDraft;
    static Mode editingMode;
    static PartyView partyView;
    static boolean teamChallengesSupported;
    static TeamChallengeView teamChallenge;
    static ChallengeOffer challengeOffer;
    static RematchOffer rematchOffer;
    static VersusOverlay versus;
    static List<HistoryRow> historyRows;
    static List<ObservableMatch> observableMatches;
    static long observableReceivedAt;
    static JsonObject ratings = new JsonObject();
    static RankLadder.Table rankTable = RankLadder.Table.DEFAULT;
    static JsonObject seasonStats;
    static int calibrationGames = 5;
    static boolean eloAvailable = true;

    private Session() {}

    static void reset() {
        PLACEMENTS.clear();
        KITS.clear();
        STANDINGS.clear();
        LAST_STANDING_ROWS.clear();
        NOTICES.clear();
        COMBAT.reset();
        LOBBY_PRESENTATION.reset();
        UiParticles.SHARED.clear();
        compatibleServer = false;
        restoreStatus = RestoreStatus.NONE;
        queueCounts = Map.of();
        arenaStates = Map.of();
        kitCapturePreview = false;
        kitAcknowledgements = false;
        arenaEditAcknowledgements = false;
        arenaDraft = null;
        editingMode = null;
        partyView = null;
        teamChallengesSupported = false;
        teamChallenge = null;
        clearChallenge();
        rematchOffer = null;
        versus = null;
        historyRows = null;
        observableMatches = null;
        observableReceivedAt = 0;
        ratings = new JsonObject();
        rankTable = RankLadder.Table.DEFAULT;
        seasonStats = null;
        calibrationGames = 5;
        eloAvailable = true;
    }

    static void clearChallenge() {
        challengeOffer = null;
        NOTICES.dismiss("Reto de ");
    }

    /** Segundos enteros que faltan hasta {@code deadline} (en {@link System#nanoTime()}), redondeando hacia arriba. */
    private static int secondsUntil(long deadline) {
        return (int) Math.max(0L, (deadline - System.nanoTime() + 999_999_999L) / 1_000_000_000L);
    }

    static TeamChallengeView activeTeamChallenge() {
        return teamChallenge != null && teamChallenge.secondsLeft() > 0 ? teamChallenge : null;
    }

    /** Durante un duelo propio, o su presentación VS, las notificaciones esperan. */
    static boolean inDuel() {
        return COMBAT.currentDuel() != null || versus != null && !versus.expired();
    }

    /** Pista de la tecla del menú para las notificaciones, p. ej. «K · Abrir». */
    static String menuHint() {
        return menuKey == null || menuKey.isUnbound() ? "" : menuKey.getTranslatedKeyMessage().getString() + " · Abrir";
    }

    static ItemStack kitItem(Mode mode, int slot) {
        List<ItemStack> kit = KITS.get(mode.command());
        return kit == null ? ItemStack.EMPTY : kit.get(slot);
    }

    static boolean validRematch(RematchOffer offer) {
        return offer != null && rematchOffer != null && rematchOffer.id().equals(offer.id())
                && System.nanoTime() - Math.min(offer.deadline(), rematchOffer.deadline()) < 0;
    }
}
