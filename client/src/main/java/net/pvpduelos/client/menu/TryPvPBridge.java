package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.dialog.WaitingForResponseScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;
import net.pvpduelos.client.hud.Notices;
import net.pvpduelos.client.hud.VersusOverlay;
import net.pvpduelos.client.mixin.DialogScreenAccessor;
import net.pvpduelos.client.ui.UiKit;

/** Translates TryPvP's visible state into the original PvPDuelos presentation. */
public final class TryPvPBridge {
    enum Section {
        PLAY(""), KITS(""),
        TIERS("competitivo"), COMPETITIVE("competitivo"), PROFILE("competitivo"), NORMAL("partidas normales");

        final String label;

        Section(String label) {
            this.label = label;
        }
    }

    private record Destination(DialogScreen<?> screen, ClickEvent action, boolean opensKitLayout) {}
    private record RankedArrival(RankedCatalog catalog, Section section) {}

    private static final List<String> KIT_LAYOUT_LABELS = List.of(
            "distribución de kits", "distribución del kit", "distribucion de kits", "distribucion del kit",
            "kit layout", "kit layouts", "kit layout editor", "edit kit layout", "edit kit layouts",
            "kit editor", "editor de kits", "editor de distribución de kits", "editor de layout de kits",
            "editar distribución del kit", "editar distribución de kits", "editar la distribución del kit",
            "editar la distribución de kits", "ordenar inventario del kit");

    private static final Pattern HOST = Pattern.compile("(?:[a-z0-9-]+\\.)*trypvp\\.net\\.?(?::[0-9]+)?");
    private record CheckedHost(String address, boolean supported) {}
    private static volatile CheckedHost checkedHost;

    private static final String DRIVER = "PRACTICE » ";
    private static final Pattern ARRIVAL = Pattern.compile(
            "^([A-Za-z0-9_]{1,16}) se ha conectado a la partida \\(([1-9]\\d?)/([1-9]\\d?)\\)\\.$");
    private static final Pattern INCOMING_CHALLENGE = Pattern.compile(
            "^[A-Za-z0-9_]{1,16} te desafió a un duelo con el kit (.+)!$");
    private static final Pattern SENT_CHALLENGE = Pattern.compile(
            "^Desafío enviado a [A-Za-z0-9_]{1,16} para jugar con (.+?) \\(primero en ganar \\d+\\)\\.$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PARTY_INVITATION = Pattern.compile("(?m)^([A-Za-z0-9_]{1,16}) te invitó a su grupo");
    private static final String PARTY_INVITE_NOTICE = "Invitación a la party";
    private static final Pattern TWO_V_TWO = Pattern.compile("(?i)\\b2\\s*(?:vs?|x|contra)\\s*2\\b");
    private static final Mode DEFAULT_MODE = new Mode("Duelo", "", Items.DIAMOND_SWORD, UiKit.ACCENT);

    private static String queuedMode = "";
    private static String challengeMode = "";
    private static String matchMode = "";
    private static String lastFinishedMessage = "";
    private static long lastFinishedAt;
    private static final LinkedHashSet<String> arrivals = new LinkedHashSet<>();
    private static int matchSize = 2;
    private static String rival;
    private static boolean queuedRanked;
    private static boolean fighting;
    private static boolean versusPending;
    private static boolean versusShown;
    private static long versusDeadline;
    private static int countdown = 5;
    private static long resultTitleUntil;
    private static String partyInviter;
    private static long partyInviteUntil;
    private static boolean partyLeader;
    private static Screen inventoryReturn;
    private static String expectedInventory;
    private static Screen returnInventory;
    private static long inventoryOpenDeadline;
    private static Section requestedSection = Section.PLAY;
    private static long sectionDeadline;
    private static Screen routeOrigin;
    private static Destination destination;
    private static DialogScreen<?> routedDialog;
    private static boolean openingServerPractice;
    private static RankedCatalog rankedCatalog;
    private static RankedArrival pendingRanked;
    private static Screen rankedParent;
    private static Screen practiceParent;
    private static DialogScreen<?> pendingPractice;
    private static Mode requestedRankedMode;
    private static boolean requestedRankedOptions;

    private TryPvPBridge() {}

    public static void register() {
        PracticeStage.register();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            boolean awaitingInventory = inventoryOpenDeadline != 0 && System.nanoTime() - inventoryOpenDeadline < 0;
            if ((awaitingInventory || returnInventory != null) && matchesReturnInventory(screen)) {
                returnInventory = screen;
                inventoryOpenDeadline = 0;
            }
            if (screen instanceof DialogScreen<?> dialog && usesPracticeTheme(dialog)) {
                if (pendingRanked != null && pendingRanked.catalog().dialog() != dialog) pendingRanked = null;
                if (normalizedLabel(dialog.getTitle().getString()).startsWith("practice tiers")) {
                    var data = ((DialogScreenAccessor) dialog).pvpduelos$dialog();
                    PracticeTiers.remember(dialog, data);
                    if (requestedSection == Section.PLAY || isTierSection(requestedSection)) {
                        var catalog = RankedCatalog.read(dialog, data);
                        if (catalog != null) {
                            Section section = requestedSection == Section.PLAY
                                    && practiceParent instanceof PracticePanel parent && parent.isCompetitiveCatalog()
                                    ? Section.COMPETITIVE : requestedSection;
                            pendingRanked = new RankedArrival(catalog, section);
                            requestedSection = Section.PLAY;
                            routeOrigin = null;
                            destination = null;
                            return;
                        }
                    }
                }
                observeDialog(dialog);
                pendingPractice = dialog;
            }
        });
        // The player and server address can become available after JOIN. Confirm TryPvP on the lobby tick.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Session.LOBBY_PRESENTATION.connected());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(TryPvPBridge::followSection);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (Session.LOBBY_PRESENTATION.awaitingWelcome() && client.player != null && canOpenHome(client)
                    && isMenuSword(client.player.getInventory().getItem(0))) {
                Session.LOBBY_PRESENTATION.confirmPracticeLobby();
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(TryPvPBridge::expireInventoryReturn);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (partyInviter != null && partyInviter() == null) clearPartyInvitation();
        });
        ClientTickEvents.END_CLIENT_TICK.register(TryPvPBridge::presentPractice);
        ClientTickEvents.END_CLIENT_TICK.register(TryPvPBridge::tryVersus);
        UseItemCallback.EVENT.register((player, level, hand) ->
                openWithSword(player, level, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                openWithSword(player, level, hand));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && connected(Minecraft.getInstance())) receive(message.getString().strip());
        });
    }

    public static void showPracticeDialog() {
        Minecraft client = Minecraft.getInstance();
        if (destination != null && destination.screen() == client.gui.screen()) followSection(client);
        presentPractice(client);
    }

    private static void presentPractice(Minecraft client) {
        if (client.gui.screen() instanceof DialogScreen<?> custom && isCustomKitsMenu(custom.getTitle().getString())
                && (requestedSection == Section.KITS || "kit editor".equals(expectedInventory))) {
            Screen returnTo = routeOrigin != null ? routeOrigin : inventoryReturn;
            pendingPractice = null;
            cancelPracticeRoute();
            clearInventoryReturn();
            client.gui.setScreen(returnTo);
            notice("Editor de kits", "Usa el objeto de distribución del lobby cuando esté disponible",
                    Items.ENDER_CHEST, UiKit.ACCENT, "");
            return;
        }
        var arrival = pendingRanked;
        var catalog = arrival == null ? null : arrival.catalog();
        if (catalog != null && client.gui.screen() == catalog.dialog()) {
            pendingRanked = null;
            pendingPractice = null;
            rankedCatalog = catalog;
            Screen parent = rankedParent;
            if (parent == null && catalog.dialog().previousScreen() instanceof DuelPanel previous) parent = previous;
            if (parent == null) parent = new LobbyScreen();
            if (arrival.section() == Section.COMPETITIVE) {
                if (practiceParent instanceof PracticePanel previous && previous.isCompetitiveCatalog()) {
                    parent = previous.parent;
                }
                var data = ((DialogScreenAccessor) catalog.dialog()).pvpduelos$dialog();
                var competitive = new PracticePanel(catalog.dialog(), data, parent, true);
                practiceParent = competitive;
                client.gui.setScreen(competitive);
                return;
            }
            boolean profileView = arrival.section() == Section.PROFILE;
            if (profileView && requestedRankedMode == null && !requestedRankedOptions) {
                client.gui.setScreen(new ProfileScreen(parent, catalog));
                return;
            }
            var mode = requestedRankedMode;
            boolean options = requestedRankedOptions;
            requestedRankedMode = null;
            requestedRankedOptions = false;
            if (mode != null && practiceParent instanceof ProfileScreen profile) {
                profile.refreshPracticeCatalog(catalog);
                client.gui.setScreen(profile);
                if (!openRankedProfile(client, profile, catalog, mode)) {
                    notice("Perfil no disponible", mode.name(), Items.NAME_TAG, mode.accent(), "");
                }
                return;
            }
            var modes = new ModesScreen(Queue.RANKED, parent, catalog, profileView);
            if (mode != null) {
                modes.previewMode(mode);
            } else if (practiceParent instanceof ModesScreen previous) {
                modes.previewMode(previous.previewMode());
            }
            client.gui.setScreen(modes);
            if (mode != null) openRankedProfile(client, modes, catalog, mode);
            else if (options) openRankedOptions(client, modes, catalog);
            return;
        }
        var source = pendingPractice;
        if (source == null || client.gui.screen() != source) return;
        pendingPractice = null;
        if (requestedSection == Section.KITS && destination == null) {
            Screen returnTo = routeOrigin;
            cancelPracticeRoute();
            client.gui.setScreen(returnTo);
            notice("Editor de kits", "TryPvP no ofreció un acceso directo a la distribución", Items.ENDER_CHEST, UiKit.ACCENT, "");
            return;
        }
        var data = ((DialogScreenAccessor) source).pvpduelos$dialog();
        if (practiceParent instanceof DuelPanel parent && data.common().inputs().isEmpty()
                && data.common().body().stream().anyMatch(body -> body instanceof PlainMessage message
                    && normalizedLabel(message.contents().getString()).startsWith("cargando competitivo"))) {
            client.gui.setScreen(source.previousScreen() instanceof PracticeWaitingScreen waiting ? waiting : parent);
            return;
        }
        if (PracticePanel.supports(data)) {
            Screen parent = source.previousScreen() instanceof PracticePanel previous ? previous : practiceParent;
            if (parent == null || parent instanceof DialogScreen<?>) parent = new LobbyScreen();
            client.gui.setScreen(new PracticePanel(source, data, parent));
        }
    }

    private static InteractionResult openWithSword(net.minecraft.world.entity.player.Player player,
                                                   net.minecraft.world.level.Level level, InteractionHand hand) {
        Minecraft client = Minecraft.getInstance();
        if (!level.isClientSide() || player != client.player || hand != InteractionHand.MAIN_HAND ||
                openingServerPractice || !holdingMenuSword(client)) return InteractionResult.PASS;
        client.gui.setScreen(new LobbyScreen());
        return InteractionResult.FAIL;
    }

    static boolean canOpenHome(Minecraft client) {
        return connected(client) && !fighting && Session.versus == null;
    }

    public static boolean holdingMenuSword(Minecraft client) {
        if (!canOpenHome(client) || client.player == null || client.gui.screen() != null) return false;
        return client.player.getInventory().getSelectedSlot() == 0 &&
                isMenuSword(client.player.getMainHandItem());
    }

    private static boolean isMenuSword(ItemStack item) {
        if (!item.is(ItemTags.SWORDS)) return false;
        String name = normalizedLabel(item.getHoverName().getString());
        return name.contains("cola") || name.contains("queue") || name.equals("jugar") || name.equals("play");
    }

    static void openPractice(Minecraft client, Section section) {
        openPractice(client, section, null);
    }

    static void openKitDistribution(Minecraft client) {
        openPractice(client, Section.KITS);
    }

    static void openPractice(Minecraft client, Section section, Mode mode) {
        openPractice(client, section, mode, false);
    }

    private static boolean isTierSection(Section section) {
        return section == Section.TIERS || section == Section.COMPETITIVE || section == Section.PROFILE;
    }

    static String loadingSection(Screen screen) {
        if (screen != routeOrigin || requestedSection == Section.PLAY || System.nanoTime() >= sectionDeadline) return "";
        return switch (requestedSection) {
            case TIERS -> "Abriendo Ranked…";
            case COMPETITIVE -> "Abriendo perfiles competitivos…";
            case PROFILE -> "Consultando tu perfil…";
            case NORMAL -> "Abriendo Unranked…";
            case KITS -> "Abriendo el editor de distribución…";
            case PLAY -> "";
        };
    }

    private static void openPractice(Minecraft client, Section section, Mode mode, boolean options) {
        if (!canOpenHome(client) || client.player == null || client.gameMode == null) return;
        Screen current = client.gui.screen();
        long now = System.nanoTime();
        if (current == routeOrigin && requestedSection == section && requestedRankedMode == mode
                && requestedRankedOptions == options && now < sectionDeadline) return;
        if (section == Section.KITS) {
            int slot = kitLayoutSlot(client);
            if (slot >= 0) {
                cancelPracticeRoute();
                practiceParent = client.gui.screen();
                expectInventory(practiceParent, "kit editor");
                useHotbarItem(client, slot);
                return;
            }
        }
        if (!isMenuSword(client.player.getInventory().getItem(0))) {
            client.gui.hud.setOverlayMessage(Component.literal("Practice requiere la espada de cola del lobby."), false);
            return;
        }
        requestedSection = section;
        routeOrigin = current;
        requestedRankedOptions = options;
        practiceParent = client.gui.screen() instanceof PracticePanel panel ? panel.parent : client.gui.screen();
        if (isTierSection(section)) {
            rankedParent = practiceParent instanceof ModesScreen modes ? modes.parent : practiceParent;
            requestedRankedMode = mode;
        } else {
            rankedParent = null;
            requestedRankedMode = null;
        }
        pendingPractice = null;
        pendingRanked = null;
        sectionDeadline = now + 5_000_000_000L;
        destination = null;
        routedDialog = null;
        openingServerPractice = true;
        try {
            client.player.getInventory().setSelectedSlot(0);
            client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
        } finally {
            openingServerPractice = false;
        }
    }

    static boolean openRankedProfile(Minecraft client, DuelPanel screen, RankedCatalog catalog, Mode mode) {
        if (!connected(client) || client.gui.screen() != screen || rankedCatalog != catalog) return false;
        var row = catalog.modes().get(mode);
        if (row == null || row.profile() == null) return false;
        rankedCatalog = null;
        practiceParent = screen;
        catalog.dialog().runAction(Optional.of(row.profile()));
        if (client.gui.screen() == null || client.gui.screen() == catalog.dialog()) {
            pendingRanked = null;
            pendingPractice = null;
            client.gui.setScreen(screen);
        }
        stylePracticeWait(client, screen);
        return true;
    }

    static void openRankedOptions(Minecraft client, ModesScreen screen, RankedCatalog catalog) {
        if (!connected(client) || client.gui.screen() != screen) return;
        if (rankedCatalog != catalog) {
            openPractice(client, screen.profileView ? Section.PROFILE : Section.TIERS, null, true);
            return;
        }
        var source = catalog.dialog();
        var data = ((DialogScreenAccessor) source).pvpduelos$dialog();
        if (!PracticePanel.supports(data)) return;
        practiceParent = screen;
        client.gui.setScreen(new PracticePanel(source, data, screen, screen.profileView));
    }

    static void runPracticeAction(PracticePanel panel, Optional<ClickEvent> action) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() != panel || !connected(client)) return;
        cancelPracticeRoute();
        clearInventoryReturn();
        if (action.isPresent() && isKitDialog(panel.source.getTitle().getString())) {
            expectInventory(panel, "kit editor");
        }
        panel.source.runAction(action);
        stylePracticeWait(client, panel);
        if (client.gui.screen() == panel.source) {
            pendingPractice = null;
            client.gui.setScreen(panel);
        }
    }

    private static void stylePracticeWait(Minecraft client, Screen returnTo) {
        if (client.gui.screen() instanceof WaitingForResponseScreen waiting) {
            client.gui.setScreen(new PracticeWaitingScreen(waiting, returnTo));
        }
    }

    static void closePractice(PracticePanel panel, Optional<ClickEvent> action) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() != panel || !connected(client)) return;
        cancelPracticeRoute();
        if (action.isEmpty() && (panel.parent instanceof ModesScreen || panel.isCompetitiveCatalog()
                || panel.parent instanceof PracticePanel previous && previous.isCompetitiveCatalog())) {
            practiceParent = panel.parent;
            client.gui.setScreen(panel.parent);
            return;
        }
        panel.source.runAction(action, DialogAction.CLOSE);
        if (client.gui.screen() != panel.source.previousScreen()) return;
        if (action.isEmpty()) {
            client.gui.setScreen(panel.parent);
        }
    }

    public static void clearPracticeDialog() {
        Minecraft client = Minecraft.getInstance();
        if (!connected(client)) return;
        pendingPractice = null;
        pendingRanked = null;
        if (requestedSection != Section.PLAY && System.nanoTime() < sectionDeadline
                && client.gui.screen() == routeOrigin) return;
        if (client.gui.screen() instanceof PracticePanel panel) {
            client.gui.setScreen(panel.source.previousScreen() instanceof DuelPanel ? panel.parent : null);
        } else if (client.gui.screen() instanceof ModesScreen modes && modes.queue == Queue.RANKED
                && rankedCatalog != null) {
            rankedCatalog = null;
            client.gui.setScreen(null);
        }
    }

    static boolean leaveQueue(Minecraft client) {
        if (!canOpenHome(client) || Session.LOBBY_PRESENTATION.queueLabel().isEmpty()) return false;
        client.getConnection().sendCommand("leave");
        return true;
    }

    static boolean openParty(Minecraft client) {
        if (!canOpenHome(client)) return false;
        int slot = findHotbarItem(client, stack -> stack.is(Items.LECTERN));
        if (slot >= 0) {
            if (client.gui.screen() instanceof PartyScreen party) {
                expectInventory(party, "manage party");
            }
            useHotbarItem(client, slot);
            return true;
        }
        int horn = findHotbarItem(client, stack -> stack.is(Items.GOAT_HORN));
        if (horn >= 0) {
            Screen parent = client.gui.screen();
            useHotbarItem(client, horn);
            if (client.gui.screen() == null && parent instanceof PartyScreen) client.gui.setScreen(parent);
            return true;
        } else if (client.player != null) {
            client.gui.hud.setOverlayMessage(Component.literal("Usa el cuerno o el atril de grupo del lobby."), false);
        }
        return false;
    }

    public static void returnFromPracticeInventory(Minecraft client, Screen screen) {
        if (screen != returnInventory) return;
        Screen parent = inventoryReturn;
        clearInventoryReturn();
        if (parent != null && client.gui.screen() == null && canOpenHome(client)) client.gui.setScreen(parent);
    }

    private static void expireInventoryReturn(Minecraft client) {
        if (inventoryReturn == null) return;
        if (returnInventory != null ? client.gui.screen() != returnInventory : System.nanoTime() - inventoryOpenDeadline >= 0) {
            clearInventoryReturn();
        }
    }

    private static boolean matchesReturnInventory(Screen screen) {
        if (expectedInventory == null || !PracticeChrome.isPracticeInventory(screen)) return false;
        String title = screen.getTitle().getString();
        return switch (expectedInventory) {
            case "kit editor" -> PracticeChrome.isKitLayout(screen);
            case "settings" -> isServerSettingsTitle(title);
            case "manage party" -> {
                String name = normalizedLabel(title);
                yield name.equals("manage party") || name.equals("disband party");
            }
            default -> false;
        };
    }

    private static void expectInventory(Screen parent, String title) {
        inventoryReturn = parent;
        expectedInventory = title;
        returnInventory = null;
        inventoryOpenDeadline = System.nanoTime() + 3_000_000_000L;
    }

    private static void clearInventoryReturn() {
        inventoryReturn = null;
        expectedInventory = null;
        returnInventory = null;
        inventoryOpenDeadline = 0;
    }

    static boolean hasParty(Minecraft client) {
        return findHotbarItem(client, stack -> stack.is(Items.LECTERN)) >= 0;
    }

    static boolean leadsParty(Minecraft client) {
        return partyLeader && hasParty(client);
    }

    static String partyInviter() {
        return System.nanoTime() < partyInviteUntil ? partyInviter : null;
    }

    private static void clearPartyInvitation() {
        partyInviter = null;
        partyInviteUntil = 0;
        Session.NOTICES.dismiss(PARTY_INVITE_NOTICE);
    }

    static boolean inviteToParty(Minecraft client, String player) {
        if (!canOpenHome(client) || !hasParty(client) || !Players.validName(player)) return false;
        client.getConnection().sendCommand("p invite " + player);
        return true;
    }

    static void respondToParty(Minecraft client, String shownInviter, boolean accept) {
        String inviter = partyInviter();
        if (canOpenHome(client) && inviter != null && inviter.equals(shownInviter)
                && (!accept || !hasParty(client))) {
            client.getConnection().sendCommand("p " + (accept ? "accept " : "deny ") + inviter);
            clearPartyInvitation();
        }
    }

    static void leaveParty(Minecraft client, boolean disband) {
        if (!canOpenHome(client) || !hasParty(client) || disband && !leadsParty(client)) return;
        client.getConnection().sendCommand(disband ? "p disband" : "p leave");
    }

    public static boolean hasRematchItem(Minecraft client) {
        return rematchSlot(client) >= 0;
    }

    static int rematchSlot(Minecraft client) {
        if (!canOpenHome(client) || Session.COMBAT.lastResult() == null) return -1;
        return findHotbarItem(client, stack -> {
            String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (!name.contains("revancha") && !name.contains("rematch")) return false;
            String action = hotbarLabel(name);
            return action.equals("revancha") || action.equals("rematch");
        });
    }

    private static int findHotbarItem(Minecraft client, Predicate<ItemStack> matches) {
        if (client.player == null || client.gameMode == null) return -1;
        var inventory = client.player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && matches.test(stack)) return slot;
        }
        return -1;
    }

    static void useHotbarItem(Minecraft client, int slot) {
        if (slot < 0 || slot >= 9 || client.player == null || client.gameMode == null) return;
        client.gui.setScreen(null);
        client.player.getInventory().setSelectedSlot(slot);
        client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
    }

    private static void observeDialog(DialogScreen<?> screen) {
        if (requestedSection == Section.PLAY || screen == routedDialog || System.nanoTime() >= sectionDeadline) return;
        var dialog = ((DialogScreenAccessor) screen).pvpduelos$dialog();
        String title = normalizedLabel(screen.getTitle().getString());
        if (requestedSection == Section.NORMAL && title.startsWith("practice categorías")) {
            cancelPracticeRoute();
            return;
        }
        if (requestedSection == Section.KITS) {
            for (String label : KIT_LAYOUT_LABELS) {
                ClickEvent layoutAction = findDialogAction(dialog, label);
                if (layoutAction == null) continue;
                destination = new Destination(screen, layoutAction, true);
                return;
            }
            return;
        }
        ClickEvent action = findDialogAction(dialog, requestedSection.label);
        if (action != null) destination = new Destination(screen, action, false);
    }

    private static ClickEvent findDialogAction(net.minecraft.server.dialog.Dialog dialog, String label) {
        for (DialogBody body : dialog.common().body()) {
            ClickEvent action = findRowAction(body, label);
            if (action != null) return action;
        }
        if (dialog instanceof MultiActionDialog actions && dialog.common().inputs().isEmpty()) {
            for (var button : actions.actions()) {
                if (matchesLabel(button.button().label().getString(), label) &&
                        button.action().orElse(null) instanceof StaticAction action &&
                        isPracticeAction(action.value())) {
                    return action.value();
                }
            }
        }
        return null;
    }

    private static ClickEvent findRowAction(DialogBody body, String label) {
        Component row = switch (body) {
            case PlainMessage message -> message.contents();
            case ItemBody item -> item.description().map(PlainMessage::contents).orElse(null);
            default -> null;
        };
        if (row == null) return null;
        var labels = new LinkedHashMap<ClickEvent, StringBuilder>();
        row.visit((style, text) -> {
            ClickEvent click = style.getClickEvent();
            if (isPracticeAction(click)) {
                labels.computeIfAbsent(click, ignored -> new StringBuilder()).append(text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        for (var entry : labels.entrySet()) {
            if (matchesLabel(entry.getValue().toString(), label)) return entry.getKey();
        }
        return null;
    }

    private static boolean isPracticeAction(ClickEvent click) {
        return click instanceof ClickEvent.Custom custom && custom.id().getNamespace().equals("practice");
    }

    private static boolean matchesLabel(String text, String label) {
        if (normalizedLabel(text).equals(label)) return true;
        if (!KIT_LAYOUT_LABELS.contains(label)) return false;
        return text.lines().map(TryPvPBridge::normalizedLabel).filter(line -> !line.isBlank())
                .findFirst().filter(label::equals).isPresent();
    }

    static String visibleDialogLabel(String text) {
        return text.replace("\uFFFC", "").replaceAll("(?i)\\[Item/[^\\]\\r\\n]+\\]", "").strip();
    }

    private static String normalizedLabel(String text) {
        return visibleDialogLabel(text).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    static boolean isKitDialog(String title) {
        String name = normalizedLabel(title);
        return name.startsWith("reglas del kit") || isKitDistributionTitle(title);
    }

    static boolean isKitDistributionTitle(String title) {
        String name = normalizedLabel(title);
        return KIT_LAYOUT_LABELS.contains(name)
                || name.startsWith("kit layout editor ")
                || name.startsWith("editor de distribución de kits ")
                || name.startsWith("distribución de kits ");
    }

    static boolean isCustomKitsMenu(String text) {
        String name = normalizedLabel(text);
        return name.startsWith("custom kits") || name.startsWith("kits personalizados")
                || name.startsWith("crear y gestionar kits");
    }

    static boolean isServerSettingsTitle(String title) {
        return switch (normalizedLabel(title)) {
            case "settings", "player settings", "practice settings", "ajustes", "configuración",
                    "configuraciones", "ajustes del jugador", "configuración del jugador" -> true;
            default -> false;
        };
    }

    private static String hotbarLabel(ItemStack stack) {
        return hotbarLabel(stack.getHoverName().getString());
    }

    private static String hotbarLabel(String text) {
        String label = normalizedLabel(text);
        for (String suffix : List.of(" right click", " clic derecho", " click derecho",
                " clic derecho para abrir", " right click to open")) {
            if (label.endsWith(suffix)) return label.substring(0, label.length() - suffix.length());
        }
        return label;
    }

    static int kitLayoutSlot(Minecraft client) {
        int slot = findHotbarItem(client, stack -> isKitDistributionTitle(hotbarLabel(stack)));
        if (slot >= 0) return slot;
        return findHotbarItem(client, stack -> {
            if (!stack.is(Items.BOOK) && !stack.is(Items.WRITTEN_BOOK) && !stack.is(Items.WRITABLE_BOOK)) return false;
            var lore = stack.get(DataComponents.LORE);
            return lore != null && lore.lines().stream().map(line -> hotbarLabel(line.getString()))
                    .anyMatch(TryPvPBridge::isKitDistributionTitle);
        });
    }

    static boolean hasServerSettings(Minecraft client) {
        return canOpenHome(client) && findHotbarItem(client, stack -> isServerSettingsTitle(hotbarLabel(stack))) >= 0;
    }

    static void openServerSettings(Minecraft client, Screen parent) {
        if (!canOpenHome(client)) return;
        int slot = findHotbarItem(client, stack -> isServerSettingsTitle(hotbarLabel(stack)));
        if (slot < 0) return;
        cancelPracticeRoute();
        practiceParent = parent;
        expectInventory(parent, "settings");
        useHotbarItem(client, slot);
    }

    private static void followSection(Minecraft client) {
        if (requestedSection == Section.PLAY) return;
        if (System.nanoTime() >= sectionDeadline || !connected(client)) {
            if (connected(client) && (client.gui.screen() instanceof PracticePanel || client.gui.screen() == practiceParent)) {
                notice("TryPvP no abrió la sección", "Puedes volver a intentarlo", Items.CLOCK, 0xFFDEA975, "");
            }
            cancelPracticeRoute();
            return;
        }
        Destination next = destination;
        Screen current = client.gui.screen();
        DialogScreen<?> source = current instanceof PracticePanel panel ? panel.source
                : current instanceof DialogScreen<?> dialog ? dialog : null;
        if (next != null && source == next.screen()) {
            if (next.opensKitLayout()) expectInventory(current instanceof PracticePanel ? current : practiceParent, "kit editor");
            if (next.opensKitLayout()) {
                requestedSection = Section.PLAY;
                routeOrigin = null;
            }
            routedDialog = source;
            destination = null;
            next.screen().runAction(Optional.of(next.action()));
            Screen returnTo = current instanceof PracticePanel ? current : routeOrigin != null ? routeOrigin : practiceParent;
            stylePracticeWait(client, returnTo);
            if (client.gui.screen() == source && current instanceof PracticePanel) {
                pendingPractice = null;
                client.gui.setScreen(current);
            } else if (current == source && returnTo instanceof DuelPanel
                    && (next.opensKitLayout() || isTierSection(requestedSection) || requestedSection == Section.NORMAL)
                    && (client.gui.screen() == source || client.gui.screen() == null)) {
                pendingPractice = null;
                client.gui.setScreen(returnTo);
            }
        }
    }

    private static void cancelPracticeRoute() {
        requestedSection = Section.PLAY;
        routeOrigin = null;
        destination = null;
        routedDialog = null;
        requestedRankedMode = null;
        requestedRankedOptions = false;
    }

    static boolean connected(Minecraft client) {
        var server = client.getCurrentServer();
        if (server == null || client.getConnection() == null) return false;
        String address = server.ip;
        var known = checkedHost;
        if (known == null || !known.address().equals(address)) {
            known = new CheckedHost(address, HOST.matcher(address.strip().toLowerCase(Locale.ROOT)).matches());
            checkedHost = known;
        }
        return known.supported();
    }

    public static boolean usesPracticeTheme(Screen screen) {
        if (!(screen instanceof DialogScreen<?> dialog) || !connected(Minecraft.getInstance())) return false;
        if (isCustomKitsMenu(screen.getTitle().getString())) return false;
        if (dialog.previousScreen() instanceof PracticePanel) return true;
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        return title.startsWith("practice") || isKitDialog(title) || isServerSettingsTitle(title);
    }

    private static void receive(String message) {
        if (message.startsWith(DRIVER)) {
            practiceMessage(message.substring(DRIVER.length()).strip());
            return;
        }
        if (message.startsWith("Buscando rival en ") || message.startsWith("Saliste de la cola")
                || message.startsWith("Te uniste a la cola:") || message.startsWith("Buscando una partida →")) {
            practiceMessage(message);
            return;
        }
        if (message.startsWith("✦ PARTIDA TERMINADA ✦")) {
            finish(message);
            return;
        }
        for (String line : message.lines().toList()) {
            var challenge = INCOMING_CHALLENGE.matcher(line.strip());
            if (challenge.matches()) {
                challengeMode = challenge.group(1);
                challengeNotice("Desafío recibido", challengeMode, "Abre el chat para responder");
                return;
            }
        }
        if (message.contains("✦ INVITACIÓN AL GRUPO ✦")) {
            var invitation = PARTY_INVITATION.matcher(message);
            if (invitation.find()) {
                partyInviter = invitation.group(1);
                partyInviteUntil = System.nanoTime() + 30_000_000_000L;
            }
            String inviter = partyInviter();
            notice(PARTY_INVITE_NOTICE, inviter == null ? "" : "De " + inviter,
                    Items.NAME_TAG, 0xFF86E9B9, inviter == null ? "Responde en el chat" : "Abre Party para responder");
        } else if (message.startsWith("✦ INVITACIÓN ENVIADA ✦")) {
            notice("Invitación enviada", "", Items.NAME_TAG, 0xFF86E9B9, "");
        } else if (message.startsWith("✦ GRUPO CREADO ✦")) {
            partyLeader = true;
            notice("Party creada", "", Items.BANNER.white(), 0xFF86E9B9, "");
        } else if (message.startsWith("✦ TE UNISTE AL GRUPO ✦")) {
            partyLeader = false;
            clearPartyInvitation();
            notice("Entraste a la party", "", Items.BANNER.white(), 0xFF86E9B9, "");
        } else if (message.startsWith("✦ GRUPO DISUELTO ✦")) {
            partyLeader = false;
            notice("Party disuelta", "", Items.BANNER.white(), 0xFFE5A39C, "");
        }
    }

    private static void practiceMessage(String detail) {
        var arrival = ARRIVAL.matcher(detail);
        if (arrival.matches()) {
            int joined = Integer.parseInt(arrival.group(2));
            int total = Integer.parseInt(arrival.group(3));
            if (total < 2 || joined > total) return;
            if (joined == 1 && !fighting) arrivals.clear();
            matchSize = total;
            arrivals.add(arrival.group(1));
            if (joined == total) startVersus();
            return;
        }
        var sent = SENT_CHALLENGE.matcher(detail.replace('\n', ' '));
        if (sent.matches()) {
            challengeMode = sent.group(1);
            challengeNotice("Desafío enviado", challengeMode, "");
            return;
        }
        String action = detail.toLowerCase(Locale.ROOT);
        if (action.startsWith("te uniste a la cola:")) {
            search(detail.substring(detail.indexOf(':') + 1).strip(), false);
        } else if (action.startsWith("buscando rival en ")) {
            String name = detail.substring("Buscando rival en ".length()).split("\\.(?:\\s|$)", 2)[0].strip();
            search(name, true);
        } else if (action.startsWith("buscando una partida") && detail.contains("→")) {
            search(detail.substring(detail.indexOf('→') + 1).strip(), false);
        } else if (action.startsWith("saliste de la cola")) {
            Session.LOBBY_PRESENTATION.stopSearch();
            if (!fighting) {
                queuedMode = "";
                queuedRanked = false;
            }
        } else if (action.startsWith("¡desafío aceptado!")) {
            if (fighting) return;
            rival = null;
            arrivals.clear();
            matchSize = 2;
            matchMode = "";
            versusShown = false;
            countdown = 5;
            queuedMode = "";
            queuedRanked = false;
            Session.LOBBY_PRESENTATION.stopSearch();
        } else if (action.startsWith("revancha solicitada") || action.contains("quiere la revancha") ||
                action.startsWith("revancha cancelada")) {
            notice("Revancha", detail, Items.CLOCK, 0xFFDEA975, "");
        } else if (action.startsWith("has salido del grupo")) {
            partyLeader = false;
            notice("Saliste de la party", "", Items.BANNER.white(), 0xFFE5A39C, "");
        } else if (action.startsWith("estamos preparando tu regreso al lobby")) {
            fighting = false;
        }
    }

    private static void search(String name, boolean ranked) {
        if (name.isEmpty() || fighting) return;
        Minecraft client = Minecraft.getInstance();
        if (queuedMode.equalsIgnoreCase(name) && queuedRanked == ranked
                && Session.LOBBY_PRESENTATION.searchMode().equalsIgnoreCase(name)) {
            if (client.gui.screen() instanceof WaitingForResponseScreen) leaveSearchMenu(client);
            return;
        }
        if (!queuedMode.equals(name) || queuedRanked != ranked) resultTitleUntil = 0;
        queuedMode = name;
        queuedRanked = ranked;
        challengeMode = "";
        matchMode = "";
        rival = null;
        versusShown = false;
        versusPending = false;
        countdown = 5;
        arrivals.clear();
        matchSize = 2;
        Mode mode = versusMode(name);
        Session.LOBBY_PRESENTATION.searching(name, ranked, PracticeIcons.matchIcon(name, mode.icon()), mode.accent(), 0, 0);
        leaveSearchMenu(client);
    }

    private static void leaveSearchMenu(Minecraft client) {
        Screen screen = client.gui.screen();
        Screen origin = screen instanceof WaitingForResponseScreen waiting ? waiting.previousScreen() : screen;
        boolean queueMenu = origin instanceof ModesScreen || origin instanceof QueueScreen || origin instanceof LobbyScreen
                || origin instanceof PracticePanel panel && panel.canYieldToSearch();
        if (!queueMenu && origin instanceof DialogScreen<?> dialog && usesPracticeTheme(dialog)) {
            var data = ((DialogScreenAccessor) dialog).pvpduelos$dialog();
            String title = dialog.getTitle().getString();
            queueMenu = data.common().inputs().isEmpty() && !isKitDialog(title) && !isServerSettingsTitle(title);
        }
        if (!queueMenu) return;
        cancelPracticeRoute();
        pendingPractice = null;
        pendingRanked = null;
        client.gui.setScreen(null);
    }

    private static void startVersus() {
        Minecraft client = Minecraft.getInstance();
        if (!connected(client) || client.player == null || client.player.isSpectator() || fighting) return;
        String self = client.player.getGameProfile().name();
        if (arrivals.size() >= matchSize && arrivals.stream().noneMatch(self::equalsIgnoreCase)) return;
        fighting = true;
        cancelPracticeRoute();
        clearInventoryReturn();
        pendingPractice = null;
        pendingRanked = null;
        Screen screen = client.gui.screen();
        if (screen instanceof ActiveQueueScreen || screen instanceof QueueScreen || screen instanceof ModesScreen
                || screen instanceof LobbyScreen || screen instanceof PracticeWaitingScreen
                || screen instanceof PracticePanel panel && panel.canYieldToMatch()) {
            client.gui.setScreen(null);
        }
        Session.LOBBY_PRESENTATION.prioritizeCombat();
        Session.COMBAT.clearResult();
        versusPending = !versusShown;
        versusDeadline = System.nanoTime() + 3_000_000_000L;
        tryVersus(client);
    }

    private static void tryVersus(Minecraft client) {
        if (client.player == null || client.level == null || !connected(client)) return;
        if (versusShown && Session.versus != null && Session.versus.preparing()) {
            if (matchSize > 2 && Session.versus.awaitingTeams()) {
                var self = client.player.getGameProfile();
                var players = matchPlayers(client, self);
                var confirmed = resolveTwoVersusTwo(client, self, players, currentMode());
                Session.versus.updatePracticeTeams(confirmed == null ? VersusOverlay.Teams.participants(players) : confirmed);
            } else if (matchSize == 2 && rival == null) {
                rival = findDuelRival(client);
                if (rival != null) Session.versus.identifyOpponent(rival);
            }
        }
        if (!versusPending || versusShown) return;
        long remaining = versusDeadline - System.nanoTime();
        if (remaining <= 0) {
            versusPending = false;
            return;
        }
        String label = currentMode();
        if (label.isEmpty() && remaining > 2_650_000_000L) return;
        GameProfile self = client.player.getGameProfile();
        VersusOverlay.Teams roster = null;
        if (matchSize > 2) {
            var players = matchPlayers(client, self);
            if (players.size() < 2) return;
            roster = resolveTwoVersusTwo(client, self, players, label);
            if (roster == null) {
                // El aviso de llegada identifica participantes, pero no los equipos.
                if (matchSize == 4 && remaining > 2_380_000_000L && countdown > 2) return;
                roster = VersusOverlay.Teams.participants(players);
            }
        } else if (rival == null) {
            rival = arrivals.stream().filter(name -> !name.equalsIgnoreCase(self.name())).findFirst().orElse(null);
            if (rival == null) {
                // Practice can announce only our arrival. Start the reveal without a fabricated rival.
                if (remaining > 2_550_000_000L) return;
                rival = findDuelRival(client);
            }
        }
        versusShown = true;
        versusPending = false;
        Mode mode = versusMode(label);
        JsonObject localTier = queuedRanked ? PracticeTiers.rating(label) : null;
        Session.versus = new VersusOverlay(null, mode.command(), label.isEmpty() ? mode.name() : label,
                PracticeIcons.matchIcon(label, queuedMode, mode.icon()), mode.accent(), rival == null ? "" : rival, queuedRanked, countdown, localTier, null, roster);
    }

    private static List<GameProfile> matchPlayers(Minecraft client, GameProfile self) {
        var connection = client.getConnection();
        var participants = new LinkedHashMap<String, GameProfile>();
        participants.put(self.name().toLowerCase(Locale.ROOT), self);
        for (String name : arrivals) {
            participants.computeIfAbsent(name.toLowerCase(Locale.ROOT), ignored -> {
                var info = connection == null ? null : connection.getPlayerInfo(name);
                return info == null ? UUIDUtil.createOfflineProfile(name) : info.getProfile();
            });
        }
        return List.copyOf(participants.values());
    }

    private static VersusOverlay.Teams resolveTwoVersusTwo(Minecraft client, GameProfile self,
                                                           List<GameProfile> players, String mode) {
        if (matchSize != 4 || players.size() != 4) return null;
        String label = normalizedLabel(mode + " " + queuedMode);
        if (label.contains("1v1v1") || label.contains("todos contra todos")
                || label.contains("free for all") || label.matches(".*\\bffa\\b.*")) return null;

        var scoreboard = client.level.getScoreboard();
        PlayerTeam own = scoreboard.getPlayersTeam(self.name());
        if (own == null) return null;
        var teams = new LinkedHashMap<PlayerTeam, List<GameProfile>>();
        for (GameProfile player : players) {
            var team = scoreboard.getPlayersTeam(player.name());
            if (team == null) return null;
            teams.computeIfAbsent(team, ignored -> new ArrayList<>(2)).add(player);
        }
        var allies = new ArrayList<GameProfile>(2);
        var opponents = new ArrayList<GameProfile>(2);
        if (teams.size() == 2 && teams.values().stream().allMatch(side -> side.size() == 2)) {
            teams.forEach((team, side) -> (team == own ? allies : opponents).addAll(side));
        } else if (TWO_V_TWO.matcher(label).find()) {
            // Algunas etiquetas son individuales y comparten el color del bando.
            int ownColor = sideColor(own);
            if (ownColor == 0) return null;
            for (var entry : teams.entrySet()) {
                int color = sideColor(entry.getKey());
                if (color == 0) return null;
                (color == ownColor ? allies : opponents).addAll(entry.getValue());
            }
        }
        return allies.size() == 2 && opponents.size() == 2
                ? VersusOverlay.Teams.localTeams(List.copyOf(allies), List.copyOf(opponents)) : null;
    }

    private static int sideColor(PlayerTeam team) {
        TeamColor color = team.getColor().orElse(null);
        if (color == TeamColor.RED || color == TeamColor.DARK_RED) return -1;
        if (color == TeamColor.BLUE || color == TeamColor.DARK_BLUE) return 1;
        return 0;
    }

    private static String findDuelRival(Minecraft client) {
        String self = client.player.getGameProfile().name();
        for (String name : arrivals) {
            if (!name.equalsIgnoreCase(self)) return name;
        }
        String candidate = null;
        for (var player : client.level.players()) {
            if (player == client.player || player.isSpectator()) continue;
            if (candidate != null) return null;
            candidate = player.getGameProfile().name();
        }
        return candidate;
    }

    public static boolean receiveTitle(Component title) {
        Minecraft client = Minecraft.getInstance();
        if (title == null || !connected(client)) return false;
        String text = title.getString().strip();
        String normalized = normalizedLabel(text);
        if (normalized.equals("victoria") || normalized.equals("derrota")) {
            if (!fighting && !Session.COMBAT.showingResult()) return false;
            if (!Session.COMBAT.showingResult() && rival != null) {
                renderResult(normalized.equals("victoria"), rival, "");
                Session.versus = null;
            }
            if (!Session.COMBAT.showingResult()) return false;
            resultTitleUntil = System.nanoTime() + 4_000_000_000L;
            return true;
        }
        var versus = Session.versus;
        if (normalized.length() == 1 && normalized.charAt(0) >= '1' && normalized.charAt(0) <= '5') {
            countdown = normalized.charAt(0) - '0';
            if (!fighting && !matchMode.isEmpty() && (!queuedMode.isEmpty() || !challengeMode.isEmpty())) startVersus();
            if (!fighting) return false;
            tryVersus(client);
            versus = Session.versus;
            if (versus != null && versus.preparing()) {
                versus.countdown(countdown);
                return true;
            }
        } else if (normalized.equals("pelea")) {
            versusPending = false;
            if (versus != null && !versus.expired()) {
                versus.beginFight();
                return true;
            }
        }
        return false;
    }

    public static boolean receiveSubtitle(Component subtitle) {
        if (subtitle == null || !connected(Minecraft.getInstance())) return false;
        String text = subtitle.getString().strip();
        String normalized = normalizedLabel(text);
        if ((normalized.equals("ganaste la partida") || normalized.equals("perdiste la partida")) &&
                ((fighting && rival != null) || Session.COMBAT.showingResult() || System.nanoTime() < resultTitleUntil)) {
            return true;
        }
        String visible = visibleDialogLabel(text);
        String preparing = "Preparando ";
        if (!visible.regionMatches(true, 0, preparing, 0, preparing.length())) return false;
        int suffix = visible.endsWith("...") ? 3 : visible.endsWith("…") ? 1 : 0;
        if (suffix == 0 || visible.length() <= preparing.length() + suffix) return false;
        String mode = visible.substring(preparing.length(), visible.length() - suffix).strip();
        if (!mode.isEmpty()) matchMode = mode;
        return false;
    }

    private static String currentMode() {
        if (!matchMode.isEmpty()) return matchMode;
        return queuedMode.isEmpty() ? challengeMode : queuedMode;
    }

    private static void finish(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        String self = client.player.getGameProfile().name();
        var winners = resultPlayers(lineAfter(message, "Ganadores:"));
        var losers = resultPlayers(lineAfter(message, "Perdedores:"));
        if (winners.isEmpty() || losers.isEmpty()) return;
        boolean won = winners.stream().anyMatch(self::equalsIgnoreCase);
        boolean lost = losers.stream().anyMatch(self::equalsIgnoreCase);
        if (won == lost) return;
        long now = System.nanoTime();
        if (!fighting && message.equals(lastFinishedMessage) && now - lastFinishedAt < 8_000_000_000L) return;
        lastFinishedMessage = message;
        lastFinishedAt = now;
        fighting = false;
        versusPending = false;
        versusShown = false;
        countdown = 5;
        Session.versus = null;
        Session.LOBBY_PRESENTATION.stopSearch();
        String opponents = String.join(", ", won ? losers : winners);
        renderResult(won, opponents, lineAfter(message, "Puntuación final:"));
        arrivals.clear();
        matchSize = 2;
        rival = null;
        queuedMode = "";
        challengeMode = "";
        matchMode = "";
        queuedRanked = false;
    }

    private static void renderResult(boolean won, String opponent, String score) {
        var previous = Session.COMBAT.lastResult();
        if (score.isEmpty() && Session.COMBAT.showingResult() && previous != null &&
                previous.opponent().equalsIgnoreCase(opponent)) return;
        JsonObject result = new JsonObject();
        result.addProperty("outcome", won ? "win" : "loss");
        result.addProperty("opponent", opponent);
        result.addProperty("mode", currentMode());
        if (!score.isEmpty()) result.addProperty("score", score);
        Session.COMBAT.finished(result, !score.isEmpty());
    }

    private static String lineAfter(String message, String prefix) {
        return message.lines().map(String::stripLeading).filter(line -> line.startsWith(prefix))
                .map(line -> line.substring(prefix.length()).strip()).findFirst().orElse("");
    }

    private static List<String> resultPlayers(String list) {
        var players = java.util.Arrays.stream(list.split(",", -1)).map(String::strip).toList();
        return players.stream().allMatch(Players::validName) ? players : List.of();
    }

    static Mode resolveMode(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        // Spear Mace conserva el efecto de lanza aunque el nombre también contenga «Mace».
        if (lower.contains("spear") || lower.contains("lanza")) return Mode.byId("spear");
        if (lower.contains("mace") || lower.contains("maza")) return Mode.byId("mace");
        if (lower.contains("axe") || lower.contains("hacha")) return Mode.byId("axe");
        if (lower.contains("sword") || lower.contains("espada")) return Mode.byId("sword");
        if (lower.contains("uhc")) return Mode.byId("uhc");
        if (lower.contains("crystal") || lower.contains("cristal")) return Mode.byId("crystal");
        return DEFAULT_MODE;
    }

    private static Mode versusMode(String label) {
        Mode standard = resolveMode(label);
        if (standard != DEFAULT_MODE) return standard;
        String name = normalizedLabel(label).replace(" ", "");
        if (name.contains("pot") || name.contains("debuff") || name.contains("speed")) {
            return new Mode(label, "", Items.SPLASH_POTION, 0xFFBA86EA);
        }
        if (name.contains("cart")) return new Mode(label, "", Items.TNT_MINECART, 0xFFEA8972);
        if (name.contains("netherite") || name.contains("smp")) {
            return new Mode(label, "", Items.NETHERITE_CHESTPLATE, 0xFFAA98BE);
        }
        if (name.contains("diamond")) return new Mode(label, "", Items.DIAMOND, 0xFF69DFD7);
        if (name.contains("sumo")) return new Mode(label, "", Items.SLIME_BALL, 0xFFAADB7C);
        if (name.contains("bow")) return new Mode(label, "", Items.BOW, 0xFFE2A46E);
        if (name.contains("shield")) return new Mode(label, "", Items.SHIELD, 0xFF9FBCDD);
        return standard;
    }

    private static void challengeNotice(String title, String label, String hint) {
        Mode mode = versusMode(label);
        Session.NOTICES.push(new Notices.Notice(title, label, mode.accent(), mode.command(),
                PracticeIcons.matchIcon(label, mode.icon()), hint));
    }

    private static void notice(String title, String detail, net.minecraft.world.item.Item icon, int color, String hint) {
        Session.NOTICES.push(new Notices.Notice(title, detail, color, "", new ItemStack(icon), hint));
    }

    private static void reset() {
        lastFinishedMessage = "";
        lastFinishedAt = 0L;
        PracticeIcons.clearSelection();
        clearInventoryReturn();
        Session.reset();
        PracticeTiers.reset();
        versusPending = false;
        versusShown = false;
        countdown = 5;
        resultTitleUntil = 0;
        rankedCatalog = null;
        pendingRanked = null;
        rankedParent = null;
        practiceParent = null;
        pendingPractice = null;
        requestedRankedMode = null;
        requestedRankedOptions = false;
        partyInviter = null;
        partyInviteUntil = 0;
        partyLeader = false;
        requestedSection = Section.PLAY;
        routeOrigin = null;
        destination = null;
        queuedMode = "";
        challengeMode = "";
        matchMode = "";
        arrivals.clear();
        matchSize = 2;
        rival = null;
        queuedRanked = false;
        fighting = false;
    }
}
