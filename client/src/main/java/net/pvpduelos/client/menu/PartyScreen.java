package net.pvpduelos.client.menu;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.menu.Session.ChatLine;
import net.pvpduelos.client.menu.Session.PartyMember;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;
import com.mojang.blaze3d.platform.InputConstants;

final class PartyScreen extends DuelPanel {
    private Portrait partyPortrait;
    private final SkinStage partyStage = new SkinStage();
    private String feedback = "";
    private String typedName = "";
    private String chatText = "";
    private long requestedAt;
    private long actionAt;
    private EditBox recipient;
    private EditBox chat;
    private final Map<String, Portrait> busts = new HashMap<>();
    private final Map<String, Long> memberReveals = new HashMap<>();
    private long envelopeAt;
    private float envelopeX;
    private float envelopeY;
    private boolean envelopeLanded = true;
    private int lastMouseX;
    private int lastMouseY;

    private static final ItemStack ENVELOPE = new ItemStack(Items.PAPER);

    private Button create;
    private Button accept;
    private Button leave;
    private Button invite;
    private Button teams;
    /** Miembro pulsado para gestionarlo (retar, hacer líder, expulsar). */
    private String selected;

    private static Mode challengeMode = Mode.ALL[0];

    private String armed;
    private long armedAt;
    private boolean tryPvP;
    private boolean validRecipient;
    private boolean practiceInParty;
    private long groupChangedAt;
    private long createRequestedAt;
    private boolean createTimedOut;
    private static final int PARTY_TINT = 0xFF8BCDB9;
    private static final int INVITE_TINT = 0xFFE2B78A;
    private static final ItemStack INVITE_ICON = new ItemStack(Items.NAME_TAG);
    private int controlsLeft;
    private int controlsWidth;
    private String practiceStatus = "";
    private String invitedPlayer = "";
    private long inviteSentAt;
    private Card practiceGroup;
    private Button practiceAccept;
    private Button practiceDeny;
    private Button practiceLeave;
    private Button practiceDisband;
    private String shownInvitation;
    private long invitationShownAt;

    PartyScreen(Screen parent) {
        super("Party", "Crea, invita o acepta una invitación", parent);
    }

    private boolean tall() {
        return panelHeight >= 220;
    }

    private int membersBottom() {
        return tall() ? top + 42 + 66 : top + panelHeight - 52;
    }

    /** Posición de la tarjeta del miembro {index}: {x, y, ancho, alto}. Se usa al dibujar y al crear los botones. */
    private int[] tile(int index, int count) {
        int inner = panelWidth - 24;
        int columns = panelWidth >= 298 ? 4 : 2;
        int rows = Math.max(1, (count + columns - 1) / columns);
        int bodyHeight = membersBottom() - (top + 42);
        int gap = rows > 2 && bodyHeight < 55 ? 2 : 5;
        int tileHeight = Math.clamp((bodyHeight - (rows - 1) * gap) / rows, 14, 34);
        int tileWidth = (inner - (columns - 1) * 5) / columns;
        return new int[] {left + 12 + (index % columns) * (tileWidth + 5), top + 42 + (index / columns) * (tileHeight + gap),
                tileWidth, tileHeight};
    }

    @Override
    protected void init() {
        tryPvP = TryPvPBridge.connected(minecraft);
        if (tryPvP) {
            initPractice();
            return;
        }
        layout(480, Math.clamp(height - 4, 150, 250));
        int inner = panelWidth - 24;
        int x = left + 12;
        boolean inParty = Session.partyView != null && !Session.partyView.members().isEmpty();
        if (inParty) {
            var members = Session.partyView.members();
            for (int i = 0; i < members.size(); i++) {
                String name = members.get(i).name();
                int[] r = tile(i, members.size());
                addRenderableWidget(new Button(r[0], r[1], r[2], r[3], Component.literal(name), button -> {
                    selected = name.equals(selected) ? null : name;
                    rebuildWidgets();
                }, Supplier::get) {
                    @Override
                    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {}
                });
            }
        }
        String self = minecraft.player == null ? "" : minecraft.player.getGameProfile().name();
        boolean manageable = inParty && selected != null && !selected.equals(self)
                && Session.partyView.members().stream().anyMatch(m -> m.name().equals(selected));
        if (!manageable) selected = null;
        if (manageable && tall()) {
            int y = top + 114;
            int bw = (inner - 3 * 5) / 4;
            action("Retar · " + challengeMode.name(), () -> {
                request("pvpduelos retar " + selected + " " + challengeMode.command());
                feedback = "Reto de " + challengeMode.name() + " enviado a " + selected + ".";
            }, x, y, bw);
            action("Cambiar modo", () -> {
                challengeMode = Mode.ALL[(Arrays.asList(Mode.ALL).indexOf(challengeMode) + 1) % Mode.ALL.length];
                rebuildWidgets();
            }, x + bw + 5, y, bw);
            if (Session.partyView.leader()) {
                action("Hacer líder", () -> sendParty("lider " + selected), x + 2 * (bw + 5), y, bw);
                action(armedLabel("kick", "Expulsar"), () -> {
                    if (confirm("kick")) sendParty("expulsar " + selected);
                }, x + 3 * (bw + 5), y, bw);
            }
        } else if (inParty && tall() && Session.partyView.leader() && Session.partyView.members().size() >= 2) {
            // Modos de party: el líder elige modo y lanza la partida para todos.
            int y = top + 114;
            int bw = (inner - 3 * 5) / 4;
            int size = Session.partyView.members().size();
            action("Modo: " + challengeMode.name(), () -> {
                challengeMode = Mode.ALL[(Arrays.asList(Mode.ALL).indexOf(challengeMode) + 1) % Mode.ALL.length];
                rebuildWidgets();
            }, x, y, bw);
            Button ffa = action("Todos contra todos", () -> {
                request("pvpduelos party partida todos " + challengeMode.command());
                feedback = "Preparando todos contra todos en " + challengeMode.name() + "…";
            }, x + bw + 5, y, bw);
            ffa.active = size >= 3;
            if (size < 3) ffa.setTooltip(Tooltip.create(
                    Component.literal("Necesita al menos 3 integrantes")));
            action(size == 2 ? "Duelo 1 contra 1" : "Dividir equipos", () -> {
                request("pvpduelos party partida dividir " + challengeMode.command());
                feedback = (size == 2 ? "Preparando el duelo" : "Repartiendo equipos") + " en " + challengeMode.name() + "…";
            }, x + 2 * (bw + 5), y, bw);
            Button versus = action("Party vs Party", () -> minecraft.gui.setScreen(new TeamChallengeScreen(this)),
                    x + 3 * (bw + 5), y, bw);
            versus.active = Session.teamChallengesSupported;
        }
        if (inParty && tall() && Session.partyView.leader() && !Session.partyView.available().isEmpty()) {
            int y = top + 140;
            int chip = 70;
            int fit = Math.max(1, (inner - 52) / (chip + 4));
            for (int i = 0; i < Math.min(fit, Session.partyView.available().size()); i++) {
                String name = Session.partyView.available().get(i);
                action(name, () -> {
                    typedName = name;
                    sendParty("invitar " + name);
                }, x + 52 + i * (chip + 4), y, chip);
            }
        }
        int inputY = top + panelHeight - 47;
        int half = inParty ? (inner - 6) / 2 : inner;
        int inviteWidth = Math.max(37, half / 3);
        recipient = new EditBox(font, x, inputY, half - inviteWidth - 4, 18, Component.literal("Nombre del jugador"));
        recipient.setMaxLength(16);
        recipient.setHint(Component.literal("Invitar por nombre"));
        recipient.setValue(typedName);
        recipient.setResponder(value -> typedName = value);
        addRenderableWidget(recipient);
        invite = action("Invitar", () -> sendParty("invitar " + typedName), x + half - inviteWidth, inputY, inviteWidth);
        if (inParty) {
            int cx = x + half + 6;
            int sendWidth = Math.max(37, half / 3);
            chat = new EditBox(font, cx, inputY, half - sendWidth - 4, 18, Component.literal("Mensaje a la party"));
            chat.setMaxLength(200);
            chat.setHint(Component.literal("Mensaje a la party"));
            chat.setValue(chatText);
            chat.setResponder(value -> chatText = value);
            addRenderableWidget(chat);
            action("Enviar", () -> {
                if (chatText.isBlank()) return;
                request("pvpduelos party chat " + chatText.trim());
                chatText = "";
                chat.setValue("");
            }, cx + half - sendWidth, inputY, sendWidth);
        }
        int footer = top + panelHeight - 23;
        int slots = Session.teamChallengesSupported ? 5 : 4;
        int button = (inner - (slots - 1) * 5) / slots;
        int step = button + 5;
        action("Atrás", this::onClose, x, footer, button);
        create = action("Crear party", () -> sendParty("crear"), x + step, footer, button);
        accept = action("Aceptar", () -> answerInvite(true), x + 2 * step, footer, button);
        leave = action("Salir de party", this::leaveOrDecline, x + 3 * step, footer, button);
        teams = Session.teamChallengesSupported ? action("Party vs Party", () -> minecraft.gui.setScreen(new TeamChallengeScreen(this)),
                x + 4 * step, footer, button) : null;
        if (requestedAt == 0) {
            requestedAt = System.nanoTime();
            request("pvpduelos party estado interfaz");
        }
        updateButtons();
    }

    private void initPractice() {
        layout(492, 167);
        int identityWidth = panelWidth >= 348 ? Math.min(132, panelWidth / 3) : 0;
        controlsLeft = left + 12 + (identityWidth > 0 ? identityWidth + 8 : 0);
        controlsWidth = left + panelWidth - 12 - controlsLeft;
        int x = controlsLeft;
        int inner = controlsWidth;
        int column = (inner - 6) / 2;
        int second = x + column + 6;
        int inviteWidth = Math.min(80, inner / 3);
        int y = top + 46;
        practiceGroup = addRenderableWidget(new Card(practiceGroupLabel(TryPvPBridge.hasParty(minecraft)),
                () -> practiceInParty ? "Miembros y opciones del grupo" : "Invita jugadores al crearla",
                Items.BANNER.white(), PARTY_TINT, this::openPracticeParty,
                x, y, inner, 32).hdIcon("party"));
        int fieldInset = inner >= 195 ? 24 : 5;
        recipient = new EditBox(font, x + fieldInset, y + 38, Math.max(1, inner - inviteWidth - fieldInset - 11), 18, Component.literal("Jugador")) {
            @Override
            public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                int leftEdge = getX() - fieldInset;
                int rightEdge = getX() + getWidth() + 5;
                int topEdge = getY();
                boolean invalidName = !getValue().isBlank() && !validRecipient;
                int highlight = invalidName ? 0xFFE5A39C : isFocused() ? PARTY_TINT : UiKit.WELL_EDGE;
                UiKit.framed(graphics, leftEdge, topEdge, rightEdge, topEdge + getHeight(), 4,
                        highlight, UiKit.WELL, UiKit.PANEL_SHADE);
                if (fieldInset > 5) graphics.item(INVITE_ICON, leftEdge + 3, topEdge + 1);
                graphics.pose().pushMatrix();
                graphics.pose().translate(0, 5);
                super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
                graphics.pose().popMatrix();
            }
        };
        recipient.setBordered(false);
        recipient.setTextColor(UiKit.TEXT_DARK);
        recipient.setHint(Component.literal(inner < 180 ? "Jugador" : "Nombre para invitar"));
        // Keep an overlong pasted name visible for correction instead of inviting its first 16 characters.
        recipient.setMaxLength(256);
        recipient.setValue(typedName);
        validRecipient = canInvitePracticePlayer(typedName);
        addRenderableWidget(recipient);
        invite = action("Invitar", this::invitePracticePlayer, x + inner - inviteWidth, y + 38, inviteWidth);
        invite.setTooltip(Tooltip.create(Component.literal("También puedes pulsar Enter en el campo del jugador")));
        recipient.setResponder(value -> {
            typedName = value;
            validRecipient = canInvitePracticePlayer(value);
            invite.active = practiceInParty && validRecipient;
        });
        practiceAccept = action("Aceptar invitación", () -> respondToPracticeInvite(true), x, y + 64, column);
        practiceDeny = action("Rechazar invitación", () -> respondToPracticeInvite(false), second, y + 64, column);
        shownInvitation = null;
        practiceLeave = action("Salir", () -> TryPvPBridge.leaveParty(minecraft, false), x, y + 92, column);
        practiceDisband = action("Disolver", () -> {
            if (confirm("practice_disband")) TryPvPBridge.leaveParty(minecraft, true);
            updatePracticeButtons();
        }, x, y + 92, column);
        action("Atrás", this::onClose, second, y + 92, inner - column - 6);
        updatePracticeButtons();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (tryPvP && recipient != null && recipient.visible && recipient.isFocused()
                && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)) {
            invitePracticePlayer();
            return true;
        }
        return super.keyPressed(event);
    }

    private void respondToPracticeInvite(boolean accept) {
        TryPvPBridge.respondToParty(minecraft, shownInvitation, accept);
        updatePracticeButtons();
    }

    private boolean canInvitePracticePlayer(String value) {
        String name = value.strip();
        return Players.validName(name) && minecraft.player != null
                && !name.equalsIgnoreCase(minecraft.player.getGameProfile().name());
    }

    private void invitePracticePlayer() {
        if (!invite.active || !canInvitePracticePlayer(typedName)) return;
        String name = typedName.strip();
        long now = System.nanoTime();
        if (name.equalsIgnoreCase(invitedPlayer) && now - inviteSentAt < 600_000_000L) return;
        if (TryPvPBridge.inviteToParty(minecraft, name)) {
            invitedPlayer = name;
            inviteSentAt = now;
            envelopeAt = now;
            envelopeX = invite.getX() + invite.getWidth() / 2f;
            envelopeY = invite.getY() + invite.getHeight() / 2f;
            envelopeLanded = false;
            recipient.setValue("");
            setFocused(recipient);
        }
    }

    private static String practiceGroupLabel(boolean inParty) {
        return inParty ? "Gestionar party" : "Crear party";
    }

    private boolean confirm(String key) {
        long now = System.nanoTime();
        if (key.equals(armed) && now - armedAt < 3_000_000_000L) {
            armed = null;
            return true;
        }
        armed = key;
        armedAt = now;
        if (!tryPvP) rebuildWidgets();
        return false;
    }

    private String armedLabel(String key, String label) {
        return key.equals(armed) && System.nanoTime() - armedAt < 3_000_000_000L ? "¿Seguro?" : label;
    }

    void receiveParty(String message) {
        feedback = message;
        actionAt = 0;
        // La formación puede haber cambiado: se rehacen las tarjetas y acciones.
        rebuildWidgets();
    }

    private boolean legacy() {
        return Session.partyView == null && System.nanoTime() - requestedAt >= 3_000_000_000L;
    }

    /** Burbuja con el último mensaje de chat de cada miembro, sobre su tarjeta, durante 6 s. */
    private void renderBubbles(GuiGraphicsExtractor g, List<PartyMember> members) {
        long now = System.nanoTime();
        float motion = UiKit.motion(minecraft);
        for (int index = 0; index < members.size(); index++) {
            ChatLine line = Session.PARTY_CHAT.get(members.get(index).name());
            if (line == null) continue;
            float age = (now - line.at()) / 1_000_000_000f;
            if (age < 0f || age > 6f) continue;
            float fade = Math.clamp((6f - age) / .4f, 0f, 1f);
            if (fade < .05f) continue;
            float pop = motion > 0f ? UiKit.spring(age * 1.2f) : 1f;
            int[] r = tile(index, members.size());
            int textW = Math.min(Math.max(40, r[2] + 30) - 10, UiKit.width(font, line.text()));
            int bubbleW = textW + 10;
            float cx = r[0] + r[2] / 2f;
            int bx = Math.round(cx - bubbleW / 2f);
            int by = r[1] - 15;
            int paper = UiKit.alpha(0xFFF2EEE6, .95f * fade);
            g.pose().pushMatrix();
            UiKit.scaleAround(g, cx, r[1] - 2, Math.max(.05f, pop) * (.85f + .15f * fade));
            UiKit.round(g, bx, by, bx + bubbleW, by + 12, 4, paper);
            int tip = Math.round(cx);
            g.fill(tip - 3, by + 12, tip + 3, by + 13, paper);
            g.fill(tip - 2, by + 13, tip + 2, by + 14, paper);
            g.fill(tip - 1, by + 14, tip + 1, by + 15, paper);
            UiKit.fittedText(g, font, line.text(), bx + 5, by + 2, textW, UiKit.alpha(0xFF15161A, fade), false);
            g.pose().popMatrix();
        }
    }

    /** Sobre (papel) que vuela desde «Invitar» hacia arriba en arco y estalla al llegar. */
    @Override
    void renderOverlay(GuiGraphicsExtractor g) {
        if (envelopeLanded) return;
        float motion = UiKit.motion(minecraft);
        float t = (System.nanoTime() - envelopeAt) / 1_000_000_000f / .85f;
        float tx = left + panelWidth - 26;
        float ty = top + 14;
        if (motion <= 0f || t >= 1f) {
            envelopeLanded = true;
            UI_FX.burst(tx, ty, 0xFF86E9B9, 16, motion);
            return;
        }
        float e = t < .5f ? 2f * t * t : 1f - (float) Math.pow(-2f * t + 2f, 2) / 2f;
        float cx = (envelopeX + tx) / 2f;
        float cy = Math.min(envelopeY, ty) - 50f;
        float u = 1f - e;
        float px = u * u * envelopeX + 2f * u * e * cx + e * e * tx;
        float py = u * u * envelopeY + 2f * u * e * cy + e * e * ty;
        UI_FX.emit(UiParticles.Kind.DUST, px, py, 0xFFBFF5DA, 1, 3f, motion);
        UiKit.glow(g, px, py, 12f, UiKit.alpha(0xFF86E9B9, .3f));
        g.pose().pushMatrix();
        g.pose().translate(px, py);
        g.pose().rotate(-.6f * (1f - t) + .25f * (float) Math.sin(t * Math.PI * 2));
        float s = 1.4f - .6f * t;
        g.pose().scale(s, s);
        g.item(ENVELOPE, -8, -8);
        g.pose().popMatrix();
    }

    private void sendParty(String subcommand) {
        if (subcommand.startsWith("invitar ") && !Players.validName(typedName)) return;
        if (subcommand.startsWith("invitar ")) {
            envelopeAt = System.nanoTime();
            envelopeX = lastMouseX;
            envelopeY = lastMouseY;
            envelopeLanded = false;
        }
        if (Session.partyView == null) {
            if (legacy()) send("party " + subcommand);
        } else if (actionAt == 0) {
            actionAt = System.nanoTime();
            request("pvpduelos party " + subcommand);
            updateButtons();
        }
    }

    private boolean hasInvitation() {
        return Session.partyView != null && Session.partyView.hasInvitation();
    }

    private void answerInvite(boolean confirm) {
        if (hasInvitation()) sendParty((confirm ? "aceptar " : "rechazar ") + Session.partyView.inviteId());
        else if (confirm && legacy()) sendParty("aceptar");
    }

    private void leaveOrDecline() {
        if (hasInvitation() && Session.partyView.inviteDeadline() != 0) answerInvite(false);
        else if (legacy() || Session.partyView != null && !Session.partyView.members().isEmpty()) sendParty("salir");
    }

    private void updateButtons() {
        boolean fallback = legacy();
        boolean ready = Session.partyView != null && actionAt == 0;
        boolean inParty = Session.partyView != null && !Session.partyView.members().isEmpty();
        create.active = fallback || ready && !inParty;
        accept.active = fallback || ready && !inParty && hasInvitation();
        boolean decline = hasInvitation() && Session.partyView.inviteDeadline() != 0;
        leave.active = fallback || ready && (inParty || decline);
        String leaveLabel = decline ? "Rechazar" : "Salir de party";
        if (!leaveLabel.equals(leave.getMessage().getString())) leave.setMessage(Component.literal(leaveLabel));
        boolean allowInvite = fallback || ready && Session.partyView.leader() && Session.partyView.members().size() < Session.partyView.limit();
        recipient.setEditable(allowInvite);
        invite.active = allowInvite && Players.validName(typedName);
        if (teams != null) {
            String label = Session.activeTeamChallenge() == null ? "Party vs Party" : "• Party vs Party";
            if (!label.equals(teams.getMessage().getString())) teams.setMessage(Component.literal(label));
        }
    }

    @Override
    String subtitle() {
        if (tryPvP) {
            if (practiceInParty && inviteSentAt != 0L && System.nanoTime() - inviteSentAt < 2_500_000_000L) {
                return "Solicitud de invitación enviada a " + invitedPlayer;
            }
            return practiceStatus;
        }
        if (actionAt != 0) return "Esperando respuesta de Paper…";
        if (!feedback.isEmpty()) return feedback;
        if (Session.partyView == null) return legacy() ? "El servidor responde por el chat." : "Consultando la party…";
        if (Session.partyView.members().isEmpty()) {
            return hasInvitation() ? "Invitación de " + Session.partyView.inviter() : "Crea una party o espera una invitación.";
        }
        String hint = selected != null ? "  ·  " + selected + " seleccionado" : "  ·  Pulsa un miembro para gestionarlo";
        return Session.partyView.members().size() + " / " + Session.partyView.limit() + " miembros" + (Session.partyView.leader() ? "  ·  Eres líder" : "") + hint;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (tryPvP) updatePracticeButtons();
        super.extractBackground(graphics, mouseX, mouseY, delta);
    }

    private void updatePracticeButtons() {
        boolean inParty = TryPvPBridge.hasParty(minecraft);
        if (inParty != practiceInParty) {
            groupChangedAt = System.nanoTime();
            if (partyPortrait != null) partyStage.perform(inParty ? SkinStage.Stance.CHEER : SkinStage.Stance.BOW,
                    UiKit.motion(minecraft));
        }
        practiceInParty = inParty;
        if (inParty) {
            createRequestedAt = 0;
            createTimedOut = false;
        } else if (createRequestedAt != 0 && System.nanoTime() - createRequestedAt >= 3_000_000_000L) {
            createRequestedAt = 0;
            createTimedOut = true;
        }
        boolean creating = createRequestedAt != 0;
        practiceGroup.active = !creating;
        String groupLabel = creating ? "Creando party…" : practiceGroupLabel(inParty);
        if (!practiceGroup.getMessage().getString().equals(groupLabel)) {
            practiceGroup.setMessage(Component.literal(groupLabel));
        }
        String inviter = TryPvPBridge.partyInviter();
        boolean pending = inviter != null;
        practiceGroup.setHeight(!inParty && !pending ? 80 : 32);
        if (!java.util.Objects.equals(shownInvitation, inviter)) {
            shownInvitation = inviter;
            invitationShownAt = System.nanoTime();
            Tooltip tooltip = pending ? Tooltip.create(Component.literal("Invitación de " + inviter)) : null;
            practiceAccept.setTooltip(tooltip);
            practiceDeny.setTooltip(tooltip);
        }
        recipient.visible = inParty;
        invite.visible = inParty;
        invite.active = inParty && validRecipient;
        practiceAccept.visible = practiceAccept.active = pending && !inParty;
        practiceDeny.visible = practiceDeny.active = pending;
        boolean leadsParty = inParty && TryPvPBridge.leadsParty(minecraft);
        practiceStatus = inParty ? (leadsParty ? "Party activa · Eres líder" : "Party activa · Eres miembro")
                : pending ? "Invitación pendiente" : creating ? "Esperando a TryPvP"
                : createTimedOut ? "TryPvP aún no confirmó el grupo. Puedes reintentar."
                : "Crea una party o espera una invitación.";
        practiceLeave.visible = practiceLeave.active = inParty && !leadsParty;
        practiceDisband.visible = practiceDisband.active = leadsParty;
        if ("practice_disband".equals(armed)
                && (!leadsParty || System.nanoTime() - armedAt >= 3_000_000_000L)) {
            armed = null;
        }
        if (getFocused() instanceof AbstractWidget widget && (!widget.visible || !widget.active)) {
            if (minecraft.getLastInputType().isKeyboard()) {
                setFocused(practiceAccept.visible ? practiceAccept : practiceGroup);
            } else {
                setFocused(null);
            }
        }
        String disbandLabel = armedLabel("practice_disband", "Disolver");
        if (!practiceDisband.getMessage().getString().equals(disbandLabel)) {
            practiceDisband.setMessage(Component.literal(disbandLabel));
        }
    }

    private void openPracticeParty() {
        if (createRequestedAt != 0) return;
        boolean creating = !TryPvPBridge.hasParty(minecraft);
        if (TryPvPBridge.openParty(minecraft) && creating) {
            createRequestedAt = System.nanoTime();
            createTimedOut = false;
        }
    }

    @Override
    SkinStage stage() {
        return stageArea() == null ? null : partyStage;
    }

    @Override
    int[] stageArea() {
        if (!tryPvP || partyPortrait == null || controlsLeft - 8 <= left + 12 || panelHeight < 151) return null;
        return new int[] {left + 16, top + 49, controlsLeft - 12, top + panelHeight - 43};
    }

    @Override
    boolean stageClicked() {
        float motion = UiKit.motion(minecraft);
        if (motion <= 0f) return false;
        partyStage.perform(switch (partyGesture) {
            case 0 -> SkinStage.Stance.CLAP;
            case 1 -> SkinStage.Stance.CHEER;
            default -> SkinStage.Stance.WAVE;
        }, motion);
        partyGesture = (partyGesture + 1) % 3;
        return true;
    }

    private int partyGesture;
    private boolean overIdentity;

    private void renderPracticeIdentity(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = left + 12;
        int right = controlsLeft - 8;
        if (right <= x || minecraft.player == null) return;
        int y = top + 46;
        int bottom = top + panelHeight - 10;
        int width = right - x;
        int center = (x + right) / 2;
        boolean incoming = shownInvitation != null && !practiceInParty;
        int tint = incoming ? INVITE_TINT : PARTY_TINT;
        var local = minecraft.player;
        var inviterInfo = incoming ? Players.playerInfo(shownInvitation) : null;
        String name = incoming ? shownInvitation : local.getGameProfile().name();
        float motion = UiKit.motion(minecraft);
        long revealAt = incoming ? invitationShownAt : groupChangedAt;
        float change = revealAt == 0L ? 1f : (System.nanoTime() - revealAt) / 490_000_000f;
        float light = UiKit.lightPulse(change, motion);
        UiKit.framed(g, x, y, right, bottom, 8, UiKit.mix(UiKit.OUTLINE, tint, .34f),
                UiKit.mix(UiKit.PANEL_LIGHT, tint, .10f), UiKit.PANEL_SHADE);
        UiKit.stageGlow(g, x + 2, y + 2, right - 2, bottom - 15, tint, .44f + .35f * light);
        UiKit.cinematicSweep(g, x + 4, y + 4, right - 4, bottom - 35, tint, 1, change, .58f * motion);
        var profile = incoming ? inviterInfo == null ? null : inviterInfo.getProfile() : local.getGameProfile();
        if (profile != null && minecraft.level != null && bottom - y >= 95) {
            if (partyPortrait == null || partyPortrait.level() != minecraft.level
                    || !partyPortrait.getGameProfile().id().equals(profile.id())) {
                partyPortrait = new Portrait(minecraft.level, profile);
                partyStage.perform(SkinStage.Stance.WAVE, motion);
            }
            int feet = bottom - 39;
            int size = Math.min(36, (feet - y) / 2);
            var act = partyStage.act(motion);
            boolean pointed = mouseX >= x && mouseX < right && mouseY >= y && mouseY < feet + 6;
            if (pointed && !overIdentity && act == null && !partyStage.pressed()) {
                partyStage.perform(incoming ? SkinStage.Stance.WAVE : SkinStage.Stance.NOD, motion);
                act = partyStage.act(motion);
            }
            overIdentity = pointed;
            SkinStage.pedestal(g, center, feet, size * .64f, tint, seconds(), motion, false);
            partyStage.renderPreview(g, x + 4, y + 3, right - 4, feet + 6, size, .0625f,
                    partyPortrait, partyStage.update(motion) - 18f, mouseX, mouseY,
                    act == null ? SkinStage.Stance.IDLE : partyStage.act, seconds(), act);
            SkinStage.pedestal(g, center, feet, size * .64f, tint, seconds(), motion, true);
        } else {
            partyPortrait = null;
            int faceSize = Math.min(26, Math.max(12, bottom - y - 53));
            int fx = center - faceSize / 2;
            int fy = y + 10;
            UiKit.framed(g, fx - 4, fy - 4, fx + faceSize + 4, fy + faceSize + 4, 6,
                    UiKit.mix(UiKit.OUTLINE, tint, .68f), UiKit.PANEL_LIGHT, UiKit.WELL);
            if (incoming && inviterInfo == null) UiIcon.draw(g, "party", fx, fy, faceSize);
            else PlayerFaceExtractor.extractRenderState(g, incoming ? inviterInfo.getSkin() : local.getSkin(), fx, fy, faceSize);
        }
        UiKit.fittedText(g, font, name, center, bottom - 33, width - 14, UiKit.TEXT_DARK, true);
        String role = incoming ? "Te ha invitado" : practiceInParty ? "En la party" : "Sin grupo";
        int chipWidth = Math.min(width - 10, UiKit.width(font, role) + 14);
        int chipLeft = center - chipWidth / 2;
        UiKit.round(g, chipLeft, bottom - 21, chipLeft + chipWidth, bottom - 7,
                5, UiKit.mix(UiKit.WELL, tint, .14f));
        UiKit.fittedText(g, font, role, center, bottom - 18, chipWidth - 6, tint, true);
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (tryPvP) {
            renderPracticeIdentity(graphics, mouseX, mouseY);
            if (practiceInParty && shownInvitation != null) {
                renderInvitation(graphics, controlsLeft, top + 110, (controlsWidth - 6) / 2);
            } else if (shownInvitation != null) {
                renderInvitation(graphics, controlsLeft, top + 84, controlsWidth);
            } else if (practiceInParty && !typedName.isBlank() && !validRecipient) {
                String name = typedName.strip();
                boolean self = minecraft.player != null && name.equalsIgnoreCase(minecraft.player.getGameProfile().name());
                String issue = self ? "Ya estás en la party." : name.length() > 16
                        ? "El nombre supera los 16 caracteres." : "Usa letras, números y guion bajo.";
                UiKit.fittedText(graphics, font, issue,
                        controlsLeft + 5, top + 113, controlsWidth - 10, 0xFFE5A39C, false);
            }
            return;
        }
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        if (actionAt != 0 && System.nanoTime() - actionAt >= 4_000_000_000L) {
            actionAt = 0;
            feedback = "Sin confirmación. Consultando el estado…";
            request("pvpduelos party estado interfaz");
        }
        if (armed != null && System.nanoTime() - armedAt >= 3_000_000_000L) {
            armed = null;
            rebuildWidgets();
        }
        updateButtons();
        int first = left + 12;
        int y = top + 42;
        int inner = panelWidth - 24;
        int bodyBottom = top + panelHeight - 52;
        if (Session.partyView == null || Session.partyView.members().isEmpty()) {
            memberReveals.clear();
            if (!hasInvitation()) {
                if (Session.partyView != null && bodyBottom - y >= 64) {
                    emptyState(graphics, left + panelWidth / 2, y + Math.max(0, (bodyBottom - y - 64) / 2), "party",
                            "No estás en una party", "Crea una con «Crear party» o espera una invitación.", 0xFF86E9B9);
                }
                return;
            }
            int cardBottom = Math.min(bodyBottom, y + 46);
            UiKit.framed(graphics, first, y, first + inner, cardBottom, 8, UiKit.mix(UiKit.OUTLINE, 0xFF86E9B9, .55f),
                    UiKit.mix(UiKit.PANEL_LIGHT, 0xFF86E9B9, .12f), UiKit.PANEL_SHADE);
            float cy = (y + cardBottom) / 2f;
            UiKit.glow(graphics, first + 24, cy, 30f, UiKit.alpha(0xFF86E9B9, .25f));
            UiIcon.draw(graphics, "party", first + 8, cy - 16, 32);
            int textX = first + 48;
            int textEnd = first + inner - 10;
            if (Session.partyView.inviteDeadline() != 0) {
                int ringX = textEnd - 14;
                float share = Math.clamp(Session.partyView.remainingInvitation() / 60f, 0f, 1f);
                UiKit.arcs(graphics, ringX, cy, 13, 3f, new float[] {0f, share, 1.0001f},
                        new int[] {0, 0xFF86E9B9, UiKit.alpha(UiKit.WELL_EDGE, .95f)});
                UiKit.fittedText(graphics, font, Long.toString(Session.partyView.remainingInvitation()), ringX,
                        Math.round(cy) - 4, 18, UiKit.TEXT_DARK, true);
                textEnd = ringX - 20;
            }
            UiKit.fittedText(graphics, font, Session.partyView.inviter(), textX, Math.round(cy) - 10, textEnd - textX, UiKit.TEXT_DARK, false);
            UiKit.fittedText(graphics, font, "te invita a su party", textX, Math.round(cy) + 2, textEnd - textX,
                    UiKit.TEXT_MUTED, false);
            return;
        }
        var members = Session.partyView.members();
        memberReveals.keySet().removeIf(name -> members.stream().noneMatch(member -> member.name().equals(name)));
        long now = System.nanoTime();
        float motion = UiKit.motion(minecraft);
        var connection = minecraft.getConnection();
        String self = minecraft.player == null ? "" : minecraft.player.getGameProfile().name();
        for (int index = 0; index < members.size(); index++) {
            var member = members.get(index);
            int[] r = tile(index, members.size());
            int x = r[0];
            int tileY = r[1];
            int tileWidth = r[2];
            int tileHeight = r[3];
            boolean picked = member.name().equals(selected);
            boolean hovered = mouseX >= x && mouseX < x + tileWidth && mouseY >= tileY && mouseY < tileY + tileHeight;
            int accent = member.leader() ? UiKit.ACCENT : 0xFF86E9B9;
            long joined = memberReveals.computeIfAbsent(member.name(), name -> now);
            float phase = (now - joined) / 460_000_000f - Math.min(index, 5) * .07f;
            float arrive = UiKit.arrivalOffset(phase, .26f * motion) * motion;
            float flash = UiKit.lightPulse(phase, motion);
            if (picked) UiKit.glow(graphics, x + tileWidth / 2f, tileY + tileHeight / 2f, tileWidth * .6f, UiKit.alpha(accent, .25f));
            UiKit.framed(graphics, x, tileY, x + tileWidth, tileY + tileHeight, 6,
                    UiKit.mix(UiKit.OUTLINE, accent, picked ? .9f : hovered ? .65f : .45f),
                    UiKit.mix(UiKit.PANEL_LIGHT, accent, picked ? .2f : .10f), UiKit.PANEL_SHADE);
            UiKit.cinematicSweep(graphics, x + 3, tileY + 2, x + tileWidth - 3, tileY + tileHeight - 2,
                    accent, 1, phase, .55f * motion);
            var info = connection != null && tileHeight >= 16 && tileWidth >= 47 ? Players.playerInfo(member.name()) : null;
            int face = Math.min(20, tileHeight - 8);
            int textX = x + 6;
            if (info != null && tileHeight >= 30 && minecraft.level != null) {
                int bustW = Math.min(30, tileHeight - 4);
                Portrait bust = busts.computeIfAbsent(member.name(), n -> new Portrait(minecraft.level, info.getProfile()));
                int by1 = tileY + 2;
                int by2 = tileY + tileHeight - 2;
                UiKit.glowEllipse(graphics, x + 4 + bustW / 2f, by2, bustW * .6f, 6f, UiKit.alpha(accent, .25f));
                SkinStage.renderLookingAt(graphics, x + 4, by1, x + 4 + bustW, by2,
                        (by2 - by1) * (1.05f - .19f * arrive), .5f, bust,
                        arrive * 29f, mouseX, mouseY, SkinStage.Stance.IDLE, seconds() + index * 1.7f);
                textX = x + bustW + 9;
            } else if (info != null && face >= 8) {
                int faceY = tileY + (tileHeight - face) / 2;
                UiKit.round(graphics, x + 4, faceY - 1, x + 6 + face, faceY + face + 1, 3, UiKit.alpha(accent, .5f + .5f * flash));
                PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), x + 5, faceY, face);
                textX = x + face + 10;
            }
            int textRight = x + tileWidth - 5;
            if (member.leader() && tileWidth >= 70) {
                UiIcon.draw(graphics, "crown", textRight - 13, tileY + (tileHeight - 13) / 2f, 13);
                textRight -= 16;
            }
            boolean showRole = tileHeight >= 26;
            int nameY = tileY + (showRole ? tileHeight / 2 - 9 : (tileHeight - 9) / 2);
            UiKit.fittedText(graphics, font, member.name(), textX, nameY, textRight - textX,
                    member.leader() ? UiKit.ACCENT_LIGHT : UiKit.TEXT_DARK, false);
            if (showRole) {
                String role = (member.leader() ? "Líder" : "Miembro") + (member.name().equals(self) ? " · Tú" : "");
                UiKit.fittedText(graphics, font, role, textX, nameY + 11, textRight - textX, UiKit.TEXT_MUTED, false);
            }
        }
        renderBubbles(graphics, members);
        if (tall() && Session.partyView.leader() && !Session.partyView.available().isEmpty()) {
            UiKit.fittedText(graphics, font, "Invitar:", first, top + 145, 48, UiKit.TEXT_MUTED, false);
        } else if (tall() && selected == null && !Session.partyView.leader()) {
            UiKit.fittedText(graphics, font, "El líder elige el modo de party · Pulsa un miembro para retarle",
                    first + inner / 2, top + 120, inner, UiKit.alpha(UiKit.TEXT_MUTED, .8f), true);
        }
    }

    private void renderInvitation(GuiGraphicsExtractor graphics, int x, int y, int width) {
        float motion = UiKit.motion(minecraft);
        float phase = (System.nanoTime() - invitationShownAt) / 550_000_000f;
        float pulse = UiKit.lightPulse(phase, motion);
        int edge = UiKit.mix(0xFF38695D, INVITE_TINT, .20f + .55f * pulse);
        UiKit.framed(graphics, x, y, x + width, y + 18, 4, edge, UiKit.WELL, UiKit.PANEL_SHADE);
        UiKit.cinematicSweep(graphics, x + 2, y + 1, x + width - 2, y + 17,
                INVITE_TINT, 1, phase, motion * .62f);
        if (width >= 48) UiIcon.draw(graphics, "party", x + 5, y + 3, 12);
        int inset = width >= 48 ? 22 : 5;
        UiKit.fittedText(graphics, font, "Invitación de " + shownInvitation,
                x + inset, y + 5, width - inset - 6, UiKit.TEXT_DARK, false);
    }
}
