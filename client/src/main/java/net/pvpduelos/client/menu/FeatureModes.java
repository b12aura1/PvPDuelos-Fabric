package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.UiKit;

/** Rejilla de modos que lleva a una pantalla por modo: editor de kit, clasificación o kits del torneo. */
final class FeatureModes extends DuelPanel {
    enum Feature {
        EDIT_KIT("Edit Kit", "Elige el modo cuyo inventario quieres ordenar"),
        LEADERBOARD("Leaderboard", "Elige un modo para ver a los mejores"),
        TOURNAMENT_KITS("Kits del torneo", "Información y ajustes por modo");

        final String title;
        final String subtitle;

        Feature(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    final Feature feature;

    FeatureModes(Feature feature, Screen parent) {
        super(feature.title, feature.subtitle, parent);
        this.feature = feature;
    }

    private final List<Button> tiles = new ArrayList<>();
    private final List<Touch> touches = new ArrayList<>();

    @Override
    protected void init() {
        boolean leaderboard = feature == Feature.LEADERBOARD;
        int columns = leaderboard && width >= 380 && height >= 232 ? 2 : 3;
        int rows = (Mode.ALL.length + columns - 1) / columns;
        int fixedHeight = 74 + (leaderboard ? 24 : 0);
        int rowHeight = Math.clamp((height - fixedHeight) / rows, 30, 62);
        layout(width >= 500 ? 470 : 360, fixedHeight + rows * rowHeight);
        int w = (panelWidth - 24 - (columns - 1) * 8) / columns;
        tiles.clear();
        touches.clear();
        for (int i = 0; i < Mode.ALL.length; i++) {
            Mode mode = Mode.ALL[i];
            Touch touch = new Touch();
            touches.add(touch);
            int x = left + 12 + (i % columns) * (w + 8);
            int y = top + 43 + (i / columns) * rowHeight;
            tiles.add(addRenderableWidget(new Button(x, y, w, rowHeight - 6, Component.literal(mode.name()), b -> choose(mode),
                    Supplier::get) {
                @Override
                public void playDownSound(SoundManager sounds) {
                    touch.press();
                    pressed(getX() + getWidth() / 2f, getY() + getHeight() / 2f, mode.accent(), false);
                }

                @Override
                protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {}
            }));
        }
        if (leaderboard) {
            action("Clasificación global", () -> minecraft.gui.setScreen(new StandingsScreen(null, this)),
                    left + 12, top + panelHeight - 49, panelWidth - 24);
        }
        action("Atrás", this::onClose, left + 12, top + panelHeight - 25, panelWidth - 24);
        if (!leaderboard) request("pvpduelos kit");
        if (leaderboard) request("pvpduelos perfil");
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        float motion = UiKit.motion(minecraft);
        float time = seconds();
        for (int i = 0; i < tiles.size(); i++) {
            touches.get(i).track(mouseX, mouseY);
            renderTile(graphics, Mode.ALL[i], tiles.get(i), i, motion, time);
        }
    }

    /** Tarjeta de modo: emblema, nombre y, según la pantalla, la barra rápida del kit o tu rango y Elo. */
    private void renderTile(GuiGraphicsExtractor g, Mode mode, Button tile, int order, float motion, float time) {
        int x = tile.getX();
        int y = tile.getY();
        int right = x + tile.getWidth();
        int bottom = y + tile.getHeight();
        int h = bottom - y;
        int accent = mode.accent();
        boolean over = tile.isHoveredOrFocused();
        float phase = (time - .035f * order) / .43f;
        float appear = motion > 0f ? UiKit.ease(phase) : 1f;
        if (over) {
            UiKit.glowEllipse(g, (x + right) / 2f, bottom + 3, (right - x) * .55f, 8f, UiKit.alpha(0xFF000000, .5f * motion));
            UiKit.glow(g, (x + right) / 2f, (y + bottom) / 2f, (right - x) * .6f, UiKit.alpha(accent, .22f));
        }
        UiKit.framed(g, x, y, right, bottom, 7, UiKit.mix(UiKit.OUTLINE, accent, over ? .75f : .38f),
                UiKit.mix(UiKit.PANEL_LIGHT, accent, over ? .16f : .09f), UiKit.PANEL_SHADE);
        UiKit.sheen(g, x + 1, y + 1, right - 1, y + h / 2, 6, accent, (over ? .16f : .08f) * appear);
        UiKit.cinematicSweep(g, x + 4, y + 2, right - 4, bottom - 2, accent,
                order % 2 == 0 ? 1 : -1, phase, motion * .48f);
        touches.get(order).render(g, x, y, right, bottom, over ? 1f : 0f, accent);
        g.fill(x + 1, y + 6, x + 3, bottom - 6, UiKit.alpha(accent, .85f));
        int emblem = Math.min(26, h - 10);
        float ey = h >= 44 ? y + 6 : y + (h - emblem) / 2f;
        if (over) UiKit.glow(g, x + 7 + emblem / 2f, ey + emblem / 2f, emblem * .9f, UiKit.alpha(accent, .3f));
        ModeEmblem.draw(g, mode.command(), x + 7, ey, emblem);
        int textX = x + 12 + emblem;
        UiKit.fittedText(g, font, mode.name().toUpperCase(Locale.ROOT), textX, (int) ey + (h >= 44 ? 4 : emblem / 2 - 4),
                right - textX - 6, UiKit.mix(UiKit.TEXT_DARK, accent, over ? .5f : .3f), false);
        if (h >= 44) {
            if (feature == Feature.LEADERBOARD) renderRankInfo(g, mode, x, right, bottom, accent, time);
            else renderHotbar(g, mode, x, right, bottom, accent);
        } else if (over) {
            UiKit.fittedText(g, font, "›", right - 8, y + (h - 9) / 2, 6, accent, true);
        }
    }

    /** Las primeras casillas de la barra rápida del kit de ese modo. */
    private void renderHotbar(GuiGraphicsExtractor g, Mode mode, int x, int right, int bottom, int accent) {
        List<ItemStack> kit = Session.KITS.get(mode.command());
        int cell = 15;
        int count = Math.min(9, (right - x - 14) / (cell + 1));
        int y = bottom - cell - 5;
        for (int i = 0; i < count; i++) {
            int cx = x + 8 + i * (cell + 1);
            UiKit.round(g, cx, y, cx + cell, y + cell, 2, i == 0 ? UiKit.mix(UiKit.WELL, accent, .3f) : UiKit.WELL);
            ItemStack stack = kit == null || kit.size() < 9 ? ItemStack.EMPTY : kit.get(i);
            if (stack.isEmpty()) continue;
            g.pose().pushMatrix();
            g.pose().translate(cx + cell / 2f, y + cell / 2f);
            g.pose().scale(.75f, .75f);
            g.item(stack, -8, -8);
            g.pose().popMatrix();
        }
        if (kit == null) UiKit.fittedText(g, font, "Cargando kit…", x + 8, y + 3, right - x - 16, UiKit.TEXT_MUTED, false);
    }

    /** Tu insignia, Elo y rango en el modo (o el progreso de calibración). */
    private void renderRankInfo(GuiGraphicsExtractor g, Mode mode, int x, int right, int bottom, int accent, float time) {
        int y = bottom - 18;
        if (Session.ratings.get(mode.command()) instanceof JsonObject stats && stats.get("rank") instanceof JsonObject rank
                && rank.has("label") && stats.has("elo")) {
            String label = rank.get("label").getAsString();
            int tint = rank.has("color") ? 0xFF000000 | (rank.get("color").getAsInt() & 0xFFFFFF) : accent;
            int tier = RankBadge.tierOf(label);
            if (tier >= 0) RankBadge.draw(g, tier, x + 8, y - 1, 15, time, 0, false);
            UiKit.fittedText(g, font, stats.get("elo").getAsInt() + " Elo", x + 27, y + 3, (right - x) / 2 - 20, UiKit.TEXT_DARK, false);
            UiKit.fittedText(g, font, label, right - 6 - Math.min((right - x) / 2 - 6, UiKit.width(font, label)), y + 3,
                    (right - x) / 2 - 6, tint, false);
        } else {
            UiKit.fittedText(g, font, ModeStats.profileLabel(mode), x + 8, y + 3, right - x - 16, UiKit.TEXT_MUTED, false);
        }
    }

    private void choose(Mode mode) {
        minecraft.gui.setScreen(switch (feature) {
            case EDIT_KIT -> new KitScreen(mode, this);
            case LEADERBOARD -> new StandingsScreen(mode, this);
            case TOURNAMENT_KITS -> new CaptureKitScreen(mode, this);
        });
    }
}
