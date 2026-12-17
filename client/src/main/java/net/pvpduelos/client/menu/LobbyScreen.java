package net.pvpduelos.client.menu;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;

final class LobbyScreen extends DuelPanel {
    private Portrait portrait;
    private Card partyCard;
    private int stageLeft;
    private boolean showStage;
    private boolean greeted;
    private boolean pointerOverSkin;
    private int stageColor = UiKit.ACCENT;
    private long stageFrame;
    private int nextGesture;
    private long drawAt;
    private ItemStack requestedHeld = ItemStack.EMPTY;
    private SkinStage.Stance gesture = SkinStage.Stance.IDLE;
    private static final SkinStage.Stance[] GREETINGS = {SkinStage.Stance.WAVE, SkinStage.Stance.CHEER,
            SkinStage.Stance.CLAP, SkinStage.Stance.BOW};

    LobbyScreen() {
        super("TryPvP", "Inicio", null);
    }

    @Override
    String subtitle() {
        if (Session.seasonStats == null || !Session.seasonStats.has("deadline")) return super.subtitle();
        long remaining = Math.max(0L, (Session.seasonStats.get("deadline").getAsLong() - System.nanoTime()
                + 999_999_999L) / 1_000_000_000L);
        String season = Session.seasonStats.get("name").getAsString();
        if (remaining == 0) return season + " · Plazo cumplido";
        String endsIn = remaining >= 86_400 ? (remaining / 86_400) + " d · " + (remaining / 3_600 % 24) + " h"
                : remaining >= 3_600 ? (remaining / 3_600) + " h · " + (remaining / 60 % 60) + " min"
                : (remaining / 60) + " min · " + (remaining % 60) + " s";
        return season + " · Fin en " + endsIn;
    }

    @Override
    protected void init() {
        int gap = height < 165 ? 4 : 9;
        var result = Session.COMBAT.lastResult();
        int rows = 4;
        int gaps = rows - 2;
        int row = Math.clamp((height - 52 - gaps * gap) / rows, 21, 35);
        int playHeight = 2 * row;
        layout(516, 52 + gaps * gap + rows * row);
        showStage = panelWidth >= 352 && minecraft.player != null && minecraft.level != null;
        portrait = showStage ? new Portrait(minecraft.level, minecraft.player.getGameProfile()) : null;
        int first = left + 12;
        int fullWidth = showStage ? panelWidth * 57 / 100 - 16 : panelWidth - 24;
        stageLeft = first + fullWidth + 12;
        int column = (fullWidth - 8) / 2;
        int second = first + column + 8;
        int start = top + 44;
        int firstRow = start + playHeight + gap;
        int lastRow = firstRow + row + gap;
        heldItems.clear();
        shownHeld = requestedHeld = ItemStack.EMPTY;
        drawAt = 0;
        greeted = false;
        heldItems.put(addRenderableWidget(new Card("Jugar", this::playLabel, Items.DIAMOND_SWORD, UiKit.ACCENT,
                () -> minecraft.gui.setScreen(new QueueScreen(this)), first, start, fullWidth, playHeight).hero().hdIcon("play")),
                new ItemStack(Items.DIAMOND_SWORD));
        int kitSlot = TryPvPBridge.kitLayoutSlot(minecraft);
        ItemStack kitIcon = kitSlot < 0 ? new ItemStack(Items.BOOK) : minecraft.player.getInventory().getItem(kitSlot).copy();
        heldItems.put(addRenderableWidget(new Card("Editor de kits", () -> "Distribución de kits", kitIcon, 0xFFE0A36E,
                () -> TryPvPBridge.openKitDistribution(minecraft), first, firstRow, column, row)), kitIcon);
        partyCard = addRenderableWidget(new Card("Party", this::partyLabel, Items.BANNER.white(), 0xFF86E9B9,
                () -> minecraft.gui.setScreen(new PartyScreen(this)), second, firstRow, fullWidth - column - 8, row).hdIcon("party"));
        heldItems.put(partyCard, new ItemStack(Items.BANNER.white()));
        int settingsWidth = result == null ? fullWidth : column;
        heldItems.put(addRenderableWidget(new Card("Ajustes", () -> "Imagen, movimiento y sonido", Items.COMPARATOR, 0xFF91C9F3,
                () -> minecraft.gui.setScreen(new SettingsScreen(this)), first, lastRow, settingsWidth, row).hdIcon("settings")),
                new ItemStack(Items.COMPARATOR));
        if (result != null) {
            addRenderableWidget(new Card("Último duelo", () -> result.title() + " · " + result.opponent(), Items.CLOCK,
                    result.color(), () -> minecraft.gui.setScreen(new ResultScreen(result, this)),
                    second, lastRow, fullWidth - column - 8, row).hdIcon("last_duel"));
        }
    }

    private String playLabel() {
        String mode = Session.LOBBY_PRESENTATION.searchMode();
        return mode.isEmpty() ? "Ranked y Unranked" : "En cola · " + mode;
    }

    private String partyLabel() {
        if (TryPvPBridge.connected(minecraft)) {
            if (TryPvPBridge.partyInviter() != null) return "Invitación pendiente";
            return TryPvPBridge.hasParty(minecraft) ? "Gestiona tu grupo" : "Crea un grupo";
        }
        if (Session.activeTeamChallenge() != null) return "Reto 2 contra 2 pendiente";
        if (Session.partyView == null) return "Invita a tus amigos";
        if (Session.partyView.hasInvitation()) return "Invitación pendiente";
        int count = Session.partyView.members().size();
        return count == 0 ? "Invita a tus amigos" : count + " / " + Session.partyView.limit() + " miembros";
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (TryPvPBridge.partyInviter() != null || Session.activeTeamChallenge() != null
                || Session.partyView != null && Session.partyView.hasInvitation()) {
            int x = partyCard.getX() + partyCard.getWidth() - 7;
            int y = partyCard.getY() + 6;
            float motion = UiKit.motion(minecraft);
            if (motion > 0f) {
                float pulse = UiKit.lightPulse(seconds() % 1.4f / 1.4f, motion);
                UiKit.ring(graphics, x, y, 4f + pulse * 3f, 1f, UiKit.alpha(UiKit.ACCENT_LIGHT, pulse * .48f));
            }
            UiKit.round(graphics, x - 3, y - 3, x + 3, y + 3, 3, UiKit.ACCENT_LIGHT);
        }
        if (!showStage || portrait == null) return;
        int x = stageLeft;
        int right = left + panelWidth - 12;
        int y = top + 44;
        int bottom = top + panelHeight - 8;
        int middle = (x + right) / 2;
        boolean overStage = mouseX >= x && mouseX < right && mouseY >= y && mouseY < bottom;
        int stageTint = UiKit.ACCENT;
        ItemStack held = ItemStack.EMPTY;
        for (var entry : heldItems.entrySet()) {
            Card card = entry.getKey();
            if (!card.active) continue;
            if (card.coversPointer(mouseX, mouseY) || card.focusedFromKeyboard()) {
                held = entry.getValue();
                stageTint = card.tint();
                if (card.coversPointer(mouseX, mouseY)) break;
            }
        }
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        long now = System.nanoTime();
        float dt = Math.clamp((now - stageFrame) / 1e9f, 0f, .10f);
        float blend = motion <= 0f || stageFrame == 0 ? 1f : 1f - (float) Math.exp(-dt * 16f);
        stageFrame = now;
        stageColor = UiKit.mix(stageColor, stageTint, blend);
        stageTint = stageColor;
        float stageLight = UiKit.lightPulse((now - drawAt) / 520_000_000f, motion);
        UiKit.framed(graphics, x, y, right, bottom, 9,
                UiKit.mix(UiKit.OUTLINE, stageTint, overStage || stage.dragging() ? .67f : .36f), 0xFF1A1B23, 0xFF090A0E);
        graphics.enableScissor(x + 3, y + 3, right - 3, bottom - 3);
        UiKit.stageGlow(graphics, x + 2, y + 2, right - 2, bottom - 21, stageTint, .58f + .34f * stageLight);
        int stageWidth = right - x;
        UiKit.glowEllipse(graphics, middle, y + 20f, stageWidth * .52f, 34f, UiKit.alpha(stageTint, .16f));
        UiKit.fadeLine(graphics, x + 11, right - 11, bottom - 30, UiKit.alpha(stageTint, .44f), .36f, .36f);
        graphics.disableScissor();
        int size = Math.min(48, (bottom - y - 39) / 2);
        if (!greeted && time >= .18f) {
            greeted = true;
            performGesture(held.isEmpty() ? SkinStage.Stance.WAVE : SkinStage.Stance.NOD, motion);
        } else if (greeted && overStage && !pointerOverSkin && !stage.pressed() && stage.act(motion) == null) {
            performGesture(GREETINGS[nextGesture++ % GREETINGS.length], motion);
        }
        pointerOverSkin = overStage;
        float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 9f * motion;
        int areaTop = y + 13;
        int areaBottom = bottom - 33;
        float mid = (areaTop + areaBottom) / 2f;
        float feet = mid + size * .96f;
        SkinStage.pedestal(graphics, middle, feet, size * .62f, stageTint, time, motion, false);
        if (held != requestedHeld) {
            requestedHeld = held;
            drawAt = now;
        }
        if (requestedHeld != shownHeld && (motion <= 0f || now - drawAt >= 90_000_000L)) {
            portrait.equip(EquipmentSlot.MAINHAND, requestedHeld);
            if (!requestedHeld.isEmpty()) {
                performGesture(requestedHeld.is(Items.DIAMOND_SWORD) ? SkinStage.Stance.GUARD
                        : requestedHeld.is(Items.BANNER.white()) ? SkinStage.Stance.BANNER
                        : requestedHeld.is(Items.NETHER_STAR) ? SkinStage.Stance.TROPHY
                        : requestedHeld.is(Items.COMPARATOR) ? SkinStage.Stance.NOD : SkinStage.Stance.CHEST, motion);
                UI_FX.glint(middle - size * .45f, mid + size * .15f, UiKit.ACCENT_LIGHT, motion);
            }
            shownHeld = requestedHeld;
        }
        SkinStage.Act act = stage.act(motion);
        float contact = act == null ? 1f : 1f - .36f * Math.clamp(-act.dy / .42f, 0f, 1f);
        UiKit.glowEllipse(graphics, middle, feet, size * .55f * contact,
                Math.max(2f, size * .12f * contact), UiKit.alpha(0xFF000000, .62f * contact));
        UiKit.beam(graphics, middle, y + 3, bottom - 15, Math.min(28f, (right - x) * .24f),
                stageTint, .13f + .15f * stageLight, 0f);
        stage.renderPreview(graphics, x + 5, areaTop, right - 5, areaBottom, size, .0625f, portrait, yaw,
                mouseX, mouseY, act == null ? SkinStage.Stance.IDLE : gesture, time, act);
        SkinStage.pedestal(graphics, middle, feet, size * .62f, stageTint, time, motion, true);
        UiKit.fittedText(graphics, font, portrait.getGameProfile().name(), x + 11, bottom - 19,
                Math.max(20, stageWidth / 2 - 9), UiKit.TEXT_DARK, false);
        String link = stage.dragging() ? "Girando" : "Abrir perfil ›";
        int chip = Math.min(stageWidth / 2 - 6, UiKit.width(font, link) + 12);
        UiKit.round(graphics, right - chip - 7, bottom - 23, right - 7, bottom - 8, 5,
                UiKit.mix(UiKit.WELL, stageTint, overStage ? .34f : .15f));
        UiKit.fittedText(graphics, font, link, right - 7 - chip / 2, bottom - 19,
                chip - 5, overStage ? UiKit.ACCENT_LIGHT : UiKit.TEXT_MUTED, true);
    }

    private final SkinStage stage = new SkinStage();
    /** Objeto que la skin sostiene al señalar cada tarjeta. */
    private final Map<Card, ItemStack> heldItems = new HashMap<>();
    private ItemStack shownHeld = ItemStack.EMPTY;

    @Override
    SkinStage stage() {
        return showStage && portrait != null ? stage : null;
    }

    @Override
    int[] stageArea() {
        return showStage ? new int[] {stageLeft, top + 44, left + panelWidth - 12, top + panelHeight - 8} : null;
    }

    @Override
    boolean stageClicked() {
        TryPvPBridge.openPractice(minecraft, TryPvPBridge.Section.PROFILE);
        return true;
    }

    @Override
    boolean stageAlternateClicked() {
        performGesture(GREETINGS[nextGesture++ % GREETINGS.length], UiKit.motion(minecraft));
        return true;
    }

    private void performGesture(SkinStage.Stance stance, float motion) {
        gesture = stance;
        stage.perform(stance, motion);
    }
}
