package net.pvpduelos.client.menu;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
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
    private int nextGesture;
    private long drawAt;
    private ItemStack requestedHeld = ItemStack.EMPTY;
    private SkinStage.Stance gesture = SkinStage.Stance.IDLE;
    private static final SkinStage.Stance[] GREETINGS = {SkinStage.Stance.WAVE, SkinStage.Stance.CHEER,
            SkinStage.Stance.CLAP, SkinStage.Stance.BOW};

    LobbyScreen() {
        super("Try-pvp", "Inicio", null);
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
        int gap = height < 165 ? 4 : 7;
        var result = Session.COMBAT.lastResult();
        int rows = result == null ? 4 : 5;
        int gaps = rows - 2;
        int row = Math.clamp((height - 52 - gaps * gap) / rows, 21, 35);
        int playHeight = 2 * row;
        layout(480, 52 + gaps * gap + rows * row);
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
        heldItems.put(addRenderableWidget(new Card("Jugar", () -> "Ranked y Unranked", Items.DIAMOND_SWORD, UiKit.ACCENT,
                () -> minecraft.setScreen(new QueueScreen(this)), first, start, fullWidth, playHeight).hero().hdIcon("play")),
                new ItemStack(Items.DIAMOND_SWORD));
        heldItems.put(addRenderableWidget(new Card("Editar kit", () -> "Ordena tu inventario", Items.BUNDLE, 0xFFE0A36E,
                () -> minecraft.setScreen(new FeatureModes(FeatureModes.Feature.EDIT_KIT, this)), first, firstRow, column, row).hdIcon("kit")),
                new ItemStack(Items.CHEST));
        partyCard = addRenderableWidget(new Card("Party", this::partyLabel, Items.WHITE_BANNER, 0xFF86E9B9,
                () -> minecraft.setScreen(new PartyScreen(this)), second, firstRow, fullWidth - column - 8, row).hdIcon("party"));
        heldItems.put(partyCard, new ItemStack(Items.WHITE_BANNER));
        heldItems.put(addRenderableWidget(new Card("Clasificación", () -> "Mejores por modo", Items.WRITABLE_BOOK, 0xFFB9A2FF,
                () -> minecraft.setScreen(new FeatureModes(FeatureModes.Feature.LEADERBOARD, this)), first, lastRow, fullWidth, row).hdIcon("podium")),
                new ItemStack(Items.GOLD_BLOCK));
        if (result != null) {
            addRenderableWidget(new Card("Último duelo", () -> result.title() + " · " + result.opponent(), Items.CLOCK,
                    result.color(), () -> minecraft.setScreen(new ResultScreen(result, this)),
                    first, lastRow + row + gap, fullWidth, row).hdIcon("last_duel"));
        }
    }

    private String partyLabel() {
        if (Session.activeTeamChallenge() != null) return "Reto 2 contra 2 pendiente";
        if (Session.partyView == null) return "Invita a tus amigos";
        if (Session.partyView.hasInvitation()) return "Invitación pendiente";
        int count = Session.partyView.members().size();
        return count == 0 ? "Invita a tus amigos" : count + " / " + Session.partyView.limit() + " miembros";
    }

    @Override
    void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (Session.activeTeamChallenge() != null || Session.partyView != null && Session.partyView.hasInvitation()) {
            int x = partyCard.getX() + partyCard.getWidth() - 7;
            int y = partyCard.getY() + 6;
            UiKit.round(graphics, x - 3, y - 3, x + 3, y + 3, 3, UiKit.ACCENT_LIGHT);
        }
        if (!showStage || portrait == null) return;
        int x = stageLeft;
        int right = left + panelWidth - 12;
        int y = top + 44;
        int bottom = top + panelHeight - 8;
        int middle = (x + right) / 2;
        boolean overStage = mouseX >= x && mouseX < right && mouseY >= y && mouseY < bottom;
        UiKit.framed(graphics, x, y, right, bottom, 8,
                UiKit.mix(UiKit.OUTLINE, UiKit.ACCENT, overStage || stage.dragging() ? .55f : 0f), 0xFF1D1E23, UiKit.PANEL);
        UiKit.stageGlow(graphics, x, y, right, bottom, UiKit.ACCENT, 1f);
        int size = Math.min(45, (bottom - y - 26) / 2);
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        if (!greeted && time >= .18f) {
            greeted = true;
            performGesture(chainedOpen() ? SkinStage.Stance.NOD : SkinStage.Stance.WAVE, motion);
        }
        float yaw = stage.update(motion) + (float) Math.sin(time * .7) * 9f * motion;
        int areaTop = y + 4;
        int areaBottom = bottom - 20;
        float mid = (areaTop + areaBottom) / 2f;
        float feet = mid + size * .96f;
        SkinStage.pedestal(graphics, middle, feet, size * .62f, UiKit.ACCENT, time, motion, false);
        ItemStack held = ItemStack.EMPTY;
        for (var entry : heldItems.entrySet()) {
            if (entry.getKey().isHoveredOrFocused()) held = entry.getValue();
        }
        long now = System.nanoTime();
        if (held != requestedHeld) {
            requestedHeld = held;
            drawAt = now;
            performGesture(held.is(Items.DIAMOND_SWORD) ? SkinStage.Stance.GUARD
                    : held.is(Items.WHITE_BANNER) ? SkinStage.Stance.BANNER
                    : held.is(Items.GOLD_BLOCK) ? SkinStage.Stance.TROPHY
                    : held.is(Items.CHEST) ? SkinStage.Stance.CHEST : SkinStage.Stance.BOW, motion);
        }
        if (requestedHeld != shownHeld && (motion <= 0f || now - drawAt >= 120_000_000L)) {
            portrait.equip(EquipmentSlot.MAINHAND, requestedHeld);
            if (!requestedHeld.isEmpty()) UI_FX.glint(middle - size * .45f, mid + size * .15f, UiKit.ACCENT_LIGHT, motion);
            shownHeld = requestedHeld;
        }
        SkinStage.Act act = stage.act(motion);
        float contact = act == null ? 1f : 1f - .36f * Math.clamp(-act.dy / .42f, 0f, 1f);
        UiKit.glowEllipse(graphics, middle, feet, size * .55f * contact,
                Math.max(2f, size * .12f * contact), UiKit.alpha(0xFF000000, .62f * contact));
        UiKit.beam(graphics, middle, y + 3, bottom - 15, Math.min(28f, (right - x) * .24f),
                UiKit.ACCENT, .13f, 0f);
        SkinStage.renderLookingAt(graphics, x + 5, areaTop, right - 5, areaBottom, size, .0625f, portrait, yaw,
                mouseX, mouseY, act == null ? SkinStage.Stance.IDLE : gesture, time, act);
        SkinStage.pedestal(graphics, middle, feet, size * .62f, UiKit.ACCENT, time, motion, true);
        UiKit.fittedText(graphics, font, portrait.getGameProfile().name(), middle, bottom - 13, right - x - 12,
                UiKit.ACCENT_LIGHT, true);
        if (overStage && !stage.dragging()) {
            UiKit.fittedText(graphics, font, "Perfil · Clic derecho: gesto", middle, y + 6, right - x - 12,
                    UiKit.alpha(UiKit.TEXT_MUTED, .8f), true);
        }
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
    void stageClicked() {
        minecraft.setScreen(new EloScreen(this));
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
