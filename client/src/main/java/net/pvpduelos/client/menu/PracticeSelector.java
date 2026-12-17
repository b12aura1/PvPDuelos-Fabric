package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

/** Presents server-owned menu choices. Editing an inventory still uses Minecraft's inventory controls. */
public final class PracticeSelector {
    private record Tile(Slot slot, ItemStack drawn, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x+w && py >= y && py < y+h;
        }
    }
    private final List<Tile> tiles = new ArrayList<>();
    private final long opened = System.nanoTime();
    private int focused;
    private int columns = 1;
    private int page;
    private int pages = 1;
    private int pageFocus;
    private long pageChangedAt;
    private int pageDirection = 1;
    private Tile previousPage;
    private Tile nextPage;
    private Tile backTile;
    private Tile disbandCancel;
    private boolean disbandConfirmation;
    private long lastDisbandChoiceAt;
    private boolean keyboardFocus;
    private int lastMouseX;
    private int lastMouseY;
    private record Choice(ItemStack item, String label, String detail, int tint) {}
    private final Choice[] snapshots = new Choice[54];
    private final long[] itemRevealedAt = new long[54];
    private final float[] highlights = new float[54];
    private final long[] focusStarted = new long[54];
    private int litSlot = -1;
    private long litAt;
    private final List<Slot> choices = new ArrayList<>(36);
    private long frameAt = opened;

    public float blurProgress() {
        return UiKit.settle((System.nanoTime() - opened) / (ClientSettings.transition().duration * 1_000_000_000f));
    }

    public static boolean matches(ContainerScreen screen) {
        if (!TryPvPBridge.connected(Minecraft.getInstance())) return false;
        String title = screen.getTitle().getString().strip();
        if (title.equalsIgnoreCase("Manage Party") || title.equalsIgnoreCase("Disband Party")) return true;
        if (TryPvPBridge.isServerSettingsTitle(title)) return true;
        if (screen.getMenu().getRowCount() != 4) return false;
        if (!PracticeChrome.isKitLayout(screen)) return false;
        return screen.getMenu().getSlot(31).getItem().is(Items.IRON_DOOR)
                || screen.getMenu().getSlot(27).getItem().is(Items.STAINED_GLASS_PANE.gray())
                || screen.getMenu().getSlot(27).getItem().is(Items.STAINED_GLASS_PANE.black());
    }

    public void render(ContainerScreen screen, GuiGraphicsExtractor g, int mx, int my) {
        var client = Minecraft.getInstance();
        String title = screen.getTitle().getString().strip();
        boolean kits = PracticeChrome.isKitLayout(screen);
        boolean disband = title.equalsIgnoreCase("Disband Party");
        boolean party = title.equalsIgnoreCase("Manage Party");
        boolean settings = TryPvPBridge.isServerSettingsTitle(title);
        disbandConfirmation = disband;
        if (disband) {
            renderDisband(screen, g, client, mx, my);
            return;
        }
        int tint = party ? 0xFF86C6B1 : UiKit.ACCENT;
        Slot back = null;
        choices.clear();
        int serverSlots = screen.getMenu().getRowCount() * 9;
        for (int i = 0; i < serverSlots; i++) {
            Slot slot = screen.getMenu().getSlot(i);
            ItemStack item = slot.getItem();
            if (!slot.isActive() || item.isEmpty()) continue;
            String label = item.getHoverName().getString().strip();
            if ((item.is(Items.STAINED_GLASS_PANE.gray()) || item.is(Items.STAINED_GLASS_PANE.black()))
                    && (label.isBlank() || item.getHoverName().equals(item.getItemName()))) continue;
            if ((kits || settings) && screen.width >= 172 && item.is(Items.IRON_DOOR)) {
                String action = TryPvPBridge.visibleDialogLabel(label)
                        .replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "")
                        .replaceFirst("(?i)^menú[^\\p{L}]+", "");
                if (action.equalsIgnoreCase("Volver") || action.equalsIgnoreCase("Atrás") || action.equalsIgnoreCase("Back")) {
                    back = slot;
                    continue;
                }
            }
            choices.add(slot);
        }
        int w = Math.max(42, Math.min(kits ? 520 : 438, screen.width - 16));
        int cols = kits ? Math.clamp(w / 142, 1, 3)
                : settings && w >= 300 ? 2 : 1;
        if (kits) {
            int galleryLimit = Math.max(cols, w / 72);
            while (cols < galleryLimit && Math.ceilDiv(choices.size(), cols) * 47 > screen.height - 60) cols++;
        }
        if (!kits && (choices.size() > 7 || choices.size() * 28 > screen.height - 58)) {
            cols = w >= 260 ? 2 : 1;
        }
        // Dense server menus use more columns before sacrificing readable row height.
        int maxCols = Math.max(cols, w / 60);
        while (cols < maxCols && Math.ceilDiv(choices.size(), cols) * 19 > screen.height - 62) cols++;
        columns = cols;
        int gap = kits || settings ? 6 : 2;
        int maxRows = Math.max(1, (screen.height - 77) / (22 + gap));
        int perPage = maxRows * cols;
        pages = Math.max(1, Math.ceilDiv(choices.size(), perPage));
        page = Math.clamp(page, 0, pages - 1);
        int first = page * perPage;
        var visible = choices.subList(first, Math.min(first + perPage, choices.size()));
        Tile previousFocus = focused >= 0 && focused < tiles.size() ? tiles.get(focused) : null;
        int restored = previousFocus == null ? -1 : visible.indexOf(previousFocus.slot());
        focused = restored >= 0 ? restored : Math.clamp(focused, 0, Math.max(0, visible.size() - 1));
        if (keyboardFocus && (restored < 0
                || valid(previousFocus) == null)) keyboardFocus = false;
        if (mx != lastMouseX || my != lastMouseY) keyboardFocus = false;
        if (pageFocus != 0 && !visible.isEmpty()) {
            focused = pageFocus < 0 ? visible.size() - 1 : 0;
            keyboardFocus = true;
        }
        pageFocus = 0;
        lastMouseX = mx;
        lastMouseY = my;
        int rows = Math.max(1, Math.ceilDiv(visible.size(), cols));
        int footer = pages > 1 || back != null ? 23 : 0;
        int h = Math.max(1, Math.min(kits ? 53 : settings ? 49 : 35, (screen.height - 64 - footer) / rows - gap));
        int panelH = Math.max(61, 50 + footer + rows * (h + gap));
        int x=(screen.width-w)/2, y=(screen.height-panelH)/2;
        int cell=(w-20-(cols-1)*gap)/cols;
        long now = System.nanoTime();
        float motion = UiKit.motion(client);
        float navigationMotion = UiKit.menuMotion(client);
        var transition = ClientSettings.transition();
        float blend = motion <= 0f ? 1f : 1f - (float) Math.exp(-18 * Math.clamp((now - frameAt) / 1e9f, 0f, .2f));
        frameAt = now;
        float phase = (now - opened) / (transition.duration * 1_000_000_000f);
        float offset = UiKit.menuOffset(phase, navigationMotion);
        float pagePhase = pageChangedAt == 0 ? 1f : (now - pageChangedAt) / (transition.duration * 1_000_000_000f);
        x += Math.clamp(Math.round(offset * 20f * transition.horizontal), -Math.max(0, x),
                Math.max(0, screen.width - x - w));
        y += Math.clamp(Math.round(offset * 32f * transition.vertical), -Math.max(0, y),
                Math.max(0, screen.height - y - panelH));
        UiKit.cinemaBackdrop(g, screen.width, screen.height, screen.width / 2f, y + panelH * .4f,
                tint, .32f, 1f);
        UiKit.shadow(g, x, y, x + w, y + panelH, 10);
        UiKit.framed(g,x,y,x+w,y+panelH,10,UiKit.mix(UiKit.OUTLINE,tint,.38f),
                UiKit.mix(0xFF19181D, tint, .07f), 0xFF101116);
        UiKit.stageGlow(g, x + 2, y + 2, x + w - 2, y + 39, tint, .35f);
        UiKit.fadeLine(g, x + 12, x + w - 12, y + 36, UiKit.alpha(tint, .62f), 0f, .8f);
        float sweep = pageChangedAt == 0 ? phase : pagePhase;
        if (navigationMotion > 0f && sweep > 0f && sweep < 1f) {
            g.enableScissor(x + 4, y + 4, x + w - 4, y + panelH - 4);
            UiKit.cinematicSweep(g, x + 7, y + 6, x + w - 7, y + panelH - 6, tint,
                    pageChangedAt == 0 || pageDirection > 0 ? 1 : -1, sweep, motion * .66f);
            g.disableScissor();
        }
        String heading = kits ? PracticeChrome.inventoryHeading(screen) : party ? "Tu party" : "Ajustes del servidor";
        String hint = kits ? "Categorías de TryPvP · " + choices.size() : party ? "Miembros y controles del grupo"
                : "Perfil, jugabilidad y preferencias";
        UiKit.fittedText(g,client.font,heading,x+12,y+10,w-24,UiKit.TEXT_DARK,false);
        UiKit.fittedText(g,client.font,hint,x+12,y+24,w-24,UiKit.TEXT_MUTED,false);
        if (choices.isEmpty()) {
            UiKit.fittedText(g, client.font, "Esperando opciones de TryPvP", x + w / 2,
                    y + 43, w - 24, UiKit.TEXT_MUTED, true);
        }
        tiles.clear();
        int nextLit = -1;
        int index=0;
        for (Slot slot : visible) {
            int row = index / cols;
            float rowOffset = UiKit.menuOffset(sweep - Math.min(row, 4) * .085f
                    - (index % cols) * .04f, navigationMotion);
            int tx = x + 10 + (index % cols) * (cell + gap)
                    + Math.round(rowOffset * pageDirection * Math.min(8f, 9f * transition.horizontal));
            int ty = y + 40 + row * (h + gap) + Math.round(rowOffset * 5f * transition.vertical);
            Choice choice = snapshots[slot.index];
            if (choice == null || !ItemStack.matches(choice.item(), slot.getItem())) {
                choice = describe(slot.getItem(), tint);
                snapshots[slot.index] = choice;
                itemRevealedAt[slot.index] = now;
            }
            var tile=new Tile(slot,choice.item(),tx,ty,cell,h);
            tiles.add(tile);
            boolean over = !keyboardFocus && tile.contains(mx, my);
            if (over) focused = index;
            boolean active = keyboardFocus ? index == focused : over;
            if (active) {
                nextLit = slot.index;
                if (litSlot != nextLit) {
                    litAt = now;
                    focusStarted[nextLit] = now;
                }
            }
            float light = highlights[slot.index] += ((active ? 1f : 0f) - highlights[slot.index]) * blend;
            float itemPhase = Math.min((now - itemRevealedAt[slot.index]) / 410_000_000f,
                    (pageChangedAt == 0 ? phase : pagePhase) - Math.min(index, 8) * .032f);
            float itemOffset = UiKit.arrivalOffset(itemPhase, .24f * motion) * motion;
            float focusPhase = (now - focusStarted[slot.index]) / 520_000_000f;
            if (kits && h >= 37 && cell >= 82) drawKit(client, g, tile, choice, light, motion, itemOffset, focusPhase);
            else drawPreference(client, g, tile, choice, light, itemOffset, focusPhase);
            if (party && cell >= 44 && h >= 18) {
                float entryLight = UiKit.lightPulse(itemPhase, motion);
                UiKit.fadeLine(g, tx + 5, tx + cell - 5, ty + h - 2,
                        UiKit.alpha(choice.tint(), .68f * entryLight), .28f, .48f);
            }
            ItemStack icon=slot.getItem();
            if (active) {
                float hoverPhase = (now - litAt) / 380_000_000f;
                float wave = UiKit.lightPulse(hoverPhase, motion);
                if (wave > .02f && cell >= 44 && h >= 18
                        && ClientSettings.quality() != ClientSettings.Quality.LOW) {
                    int reflection = tx + 6 + Math.round((cell - 12) * UiKit.settle(hoverPhase));
                    UiKit.fadeLine(g, Math.max(tx + 6, reflection - 17), Math.min(tx + cell - 6, reflection + 17), ty + 2,
                            UiKit.alpha(choice.tint(), .72f * wave), .36f, .57f);
                }
                int tipX = keyboardFocus ? tx + 8 : mx;
                int tipY = keyboardFocus ? ty + h : my;
                g.setTooltipForNextFrame(client.font, icon, tipX, tipY);
            }
            index++;
        }
        litSlot = nextLit;
        previousPage = nextPage = null;
        backTile = null;
        int footerTop = y + panelH - 21;
        int footerWidth = w - 20;
        int footerGap = footerWidth >= 38 ? 4 : 2;
        int backWidth = back == null ? 0 : Math.min(62, pages > 1 ? footerWidth / 3 : footerWidth);
        if (back != null) {
            backTile = new Tile(back, back.getItem().copy(), x + 10, footerTop, backWidth, 15);
            boolean over = backTile.contains(mx, my);
            UiKit.framed(g, x + 10, footerTop, x + 10 + backWidth, footerTop + 15,
                    Math.min(5, backWidth / 2), over ? tint : UiKit.WELL_EDGE,
                    UiKit.BUTTON_LIGHT, UiKit.WELL);
            UiKit.fittedText(g, client.font, backWidth >= 36 ? "‹ Volver" : "↶",
                    x + 10 + backWidth / 2, footerTop + 4, backWidth - 2, UiKit.TEXT_DARK, true);
        }
        if (pages > 1) {
            int previousX = x + 10 + (back == null ? 0 : backWidth + footerGap);
            int right = x + w - 10;
            int buttonWidth = Math.min(24, (right - previousX - footerGap) / 2);
            int nextX = right - buttonWidth;
            previousPage = pageButton(g, client, previousX, footerTop, buttonWidth, "‹", page > 0, mx, my, tint);
            nextPage = pageButton(g, client, nextX, footerTop, buttonWidth, "›", page + 1 < pages, mx, my, tint);
            int labelStart = previousX + buttonWidth;
            if (nextX - labelStart >= 17) {
                UiKit.fittedText(g, client.font, (page + 1) + "/" + pages, (labelStart + nextX) / 2,
                        footerTop + 4, nextX - labelStart - 4, UiKit.TEXT_MUTED, true);
            }
        }
    }

    private static Tile pageButton(GuiGraphicsExtractor g, Minecraft client, int x, int y, int width, String label,
            boolean active, int mouseX, int mouseY, int tint) {
        Tile bounds = new Tile(null, ItemStack.EMPTY, x, y, width, 15);
        int edge = active && bounds.contains(mouseX, mouseY) ? tint : UiKit.WELL_EDGE;
        UiKit.framed(g, x, y, x + width, y + 15, Math.min(4, width / 2), edge, UiKit.BUTTON_LIGHT, UiKit.WELL);
        UiKit.fittedText(g, client.font, label, x + width / 2, y + 4, width - 2, active ? tint : UiKit.TEXT_MUTED, true);
        return active ? bounds : null;
    }

    public void turnPage(int direction) {
        turnPage(direction, 0);
    }

    public void turnPageFromKeyboard(int direction) {
        turnPage(direction, direction);
    }

    private void turnPage(int direction, int focus) {
        int next = Math.clamp(page + direction, 0, pages - 1);
        if (next == page) return;
        page = next;
        pageFocus = focus;
        pageDirection = direction;
        litSlot = -1;
        java.util.Arrays.fill(highlights, 0f);
        pageChangedAt = System.nanoTime();
        focused = 0;
        keyboardFocus = false;
        tiles.clear();
        previousPage = nextPage = null;
    }

    private static Choice describe(ItemStack stack, int tint) {
        var name = stack.getHoverName();
        String label = TryPvPBridge.visibleDialogLabel(name.getString());
        if (label.isBlank()) label = stack.getItemName().getString();
        var color = name.getStyle().getColor();
        if (color != null) tint = UiKit.mix(tint, 0xFF000000 | color.getValue(), .65f);
        var lore = stack.get(DataComponents.LORE);
        String detail = "";
        if (lore != null) {
            for (var line : lore.lines()) {
                detail = TryPvPBridge.visibleDialogLabel(line.getString());
                if (!detail.isBlank() && !detail.equalsIgnoreCase(label)) break;
                detail = "";
            }
        }
        return new Choice(stack.copy(), label, detail, tint);
    }

    private static void drawKit(Minecraft client, GuiGraphicsExtractor g, Tile t, Choice choice, float light,
            float motion, float entry, float focusPhase) {
        int center = t.x + 22;
        int centerY = t.y + t.h / 2;
        int tint = choice.tint;
        UiKit.framed(g, t.x, t.y, t.x+t.w, t.y+t.h, 7, UiKit.mix(UiKit.WELL_EDGE, tint, .24f+.67f*light),
                UiKit.mix(0xFF19191D, tint, .055f+.12f*light), 0xFF0F0F12);
        UiKit.glowEllipse(g, center, centerY, 24f, t.h * .40f, UiKit.alpha(tint, .10f + .18f * light));
        float scale = Math.min(1.65f, (t.h - 12) / 16f) * (1f - .32f * entry + .08f * light * motion);
        g.pose().pushMatrix();
        Hover.animateIcon(g, center, centerY, focusPhase, light * motion, 1f);
        g.pose().translate(center, centerY - 1.7f * light * motion + 3f * entry);
        g.pose().rotate(-.27f * entry);
        g.pose().scale(scale,scale);
        g.item(choice.item, -8, -8);
        g.pose().popMatrix();
        UiKit.fittedText(g, client.font, choice.label, t.x + 43, centerY - 4,
                t.w - 53, UiKit.TEXT_DARK, false);
    }

    private static void drawPreference(Minecraft client, GuiGraphicsExtractor g, Tile t, Choice choice,
            float light, float entry, float focusPhase) {
        int mid = t.y+t.h/2;
        int right = t.x+t.w;
        int iconSize = Math.min(16, Math.max(1, Math.min(t.h - 4, t.w - 10)));
        UiKit.framed(g, t.x, t.y, right, t.y + t.h, 6,
                UiKit.mix(UiKit.OUTLINE, choice.tint, .15f + .42f * light),
                UiKit.mix(UiKit.PANEL_LIGHT, choice.tint, .035f + .09f * light), UiKit.PANEL_SHADE);
        int iconX = t.x+7;
        UiKit.round(g, iconX-3,mid-iconSize/2-2,iconX+iconSize+3,mid+iconSize/2+2, 4,
                UiKit.mix(0xFF21272D,choice.tint,.12f+.23f*light));
        g.pose().pushMatrix();
        Hover.animateIcon(g, iconX + iconSize * .5f, mid, focusPhase, light * UiKit.motion(client) * .78f, -1f);
        g.pose().translate(iconX + iconSize * .5f, mid + 2f * entry);
        float iconScale = iconSize / 16f * (1f - .22f * entry);
        g.pose().scale(iconScale, iconScale);
        g.item(choice.item, -8, -8);
        g.pose().popMatrix();
        int textX = iconX+iconSize+9;
        boolean twoLines = t.h >= 27 && !choice.detail.isEmpty();
        UiKit.fittedText(g,client.font,choice.label,textX,mid-(twoLines?9:4),right-textX-8,UiKit.TEXT_DARK,false);
        if (twoLines) UiKit.fittedText(g,client.font,choice.detail,textX,mid+3,right-textX-8,UiKit.TEXT_MUTED,false);
        if (light > .02f && t.h > 6) g.fill(t.x+1,t.y+3,t.x+3,t.y+t.h-3,UiKit.alpha(choice.tint,light));
    }

    private void renderDisband(ContainerScreen screen, GuiGraphicsExtractor g, Minecraft client, int mx, int my) {
        Slot cancel = null;
        Slot confirm = null;
        int count = screen.getMenu().getRowCount() * 9;
        for (int i = 0; i < count; i++) {
            Slot slot = screen.getMenu().getSlot(i);
            if (!slot.isActive() || !slot.hasItem()) continue;
            String label = TryPvPBridge.visibleDialogLabel(slot.getItem().getHoverName().getString())
                    .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").strip();
            if (cancel == null && (label.equals("cancelar") || label.equals("menú cancelar") || label.equals("cancel"))) {
                cancel = slot;
            }
            if (confirm == null && (label.contains("confirmar disolución")
                    || label.contains("confirmar disolucion") || label.contains("confirm disband"))) {
                confirm = slot;
            }
        }
        int width = Math.min(282, screen.width - 12);
        tiles.clear();
        pages = 1;
        disbandCancel = previousPage = nextPage = backTile = null;
        if (width < 56 || screen.height < 68) return;
        boolean icons = screen.height >= 124;
        int height = icons ? 108 : 67;
        int x = (screen.width - width) / 2;
        int y = (screen.height - height) / 2;
        int center = screen.width / 2;
        int warning = 0xFFE5A49A;
        float motion = UiKit.motion(client);
        float phase = (System.nanoTime() - opened) / (ClientSettings.transition().duration * 1_000_000_000f);
        float arrival = UiKit.menuOffset(phase, UiKit.menuMotion(client));
        y += Math.round(arrival * Math.min(y - 2f, 16f * ClientSettings.transition().vertical));
        UiKit.cinemaBackdrop(g, screen.width, screen.height, center, y + height / 2f, warning, .28f, 1f);
        UiKit.shadow(g, x, y, x + width, y + height, 12);
        UiKit.framed(g, x, y, x + width, y + height, 10, UiKit.mix(UiKit.OUTLINE, warning, .39f),
                0xFF1D181B, UiKit.PANEL_SHADE);
        if (icons) {
            UiKit.round(g, center - 15, y + 7, center + 15, y + 30, 6, 0xFF352226);
            UiKit.glow(g, center, y + 18, 21f, UiKit.alpha(warning, .17f + .20f * UiKit.lightPulse(phase, motion)));
            g.pose().pushMatrix();
            Hover.animateIcon(g, center, y + 19, phase, UiKit.menuMotion(client), -1f);
            UiIcon.draw(g, "party", center - 8, y + 11, 16);
            g.pose().popMatrix();
        }
        int titleY = y + (icons ? 38 : 8);
        UiKit.fittedText(g, client.font, "¿Disolver la party?", center, titleY, width - 16, UiKit.TEXT_DARK, true);
        String explanation = confirm == null ? "Esperando la confirmación de TryPvP…" : "Los miembros saldrán del grupo.";
        UiKit.fittedText(g, client.font, explanation, center, titleY + 14, width - 16, UiKit.TEXT_MUTED, true);

        int buttonWidth = (width - 24) / 2;
        int buttonY = y + height - 29;
        if (cancel != null) {
            disbandCancel = new Tile(cancel, cancel.getItem().copy(), x + 9, buttonY, buttonWidth, 21);
            tiles.add(disbandCancel);
        }
        if (confirm != null && cancel != null) {
            tiles.add(new Tile(confirm, confirm.getItem().copy(), x + 15 + buttonWidth, buttonY, buttonWidth, 21));
        }
        columns = 2;
        if (mx != lastMouseX || my != lastMouseY) keyboardFocus = false;
        lastMouseX = mx;
        lastMouseY = my;
        focused = Math.clamp(focused, 0, Math.max(0, tiles.size() - 1));
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            if (!keyboardFocus && tile.contains(mx, my)) focused = i;
            boolean active = keyboardFocus ? focused == i : tile.contains(mx, my);
            boolean positive = tile != disbandCancel;
            int tint = positive ? warning : UiKit.TEXT_MUTED;
            UiKit.framed(g, tile.x, tile.y, tile.x + tile.w, tile.y + tile.h, 5,
                    UiKit.mix(UiKit.OUTLINE, tint, active ? .84f : .34f),
                    UiKit.mix(UiKit.PANEL_LIGHT, tint, positive ? active ? .26f : .14f : .04f), UiKit.WELL);
            UiKit.fittedText(g, client.font, positive ? "Disolver" : "Cancelar",
                    tile.x + tile.w / 2, tile.y + 7, tile.w - 8, positive ? 0xFFFFCEC3 : UiKit.TEXT_DARK, true);
        }
    }

    public boolean disbandConfirmation() {
        return disbandConfirmation;
    }

    public boolean acceptClick() {
        if (!disbandConfirmation) return true;
        long now = System.nanoTime();
        if (lastDisbandChoiceAt != 0L && now - lastDisbandChoiceAt < 450_000_000L) return false;
        lastDisbandChoiceAt = now;
        return true;
    }

    public Slot target(double x,double y) {
        keyboardFocus = false;
        if (backTile != null && backTile.contains(x, y)) return valid(backTile);
        if (previousPage != null && previousPage.contains(x, y)) {
            turnPage(-1);
            return null;
        }
        if (nextPage != null && nextPage.contains(x, y)) {
            turnPage(1);
            return null;
        }
        for (int index = 0; index < tiles.size(); index++) {
            Tile tile = tiles.get(index);
            if (tile.contains(x, y)) {
                focused = index;
                return valid(tile);
            }
        }
        return null;
    }

    public Slot backSlot() {
        if (disbandCancel != null) return valid(disbandCancel);
        return backTile == null ? null : valid(backTile);
    }

    private Slot valid(Tile tile) {
        return tile.slot.isActive() && ItemStack.matches(tile.drawn,tile.slot.getItem()) ? tile.slot : null;
    }

    public void advance(int direction) {
        if (tiles.isEmpty()) return;
        if (keyboardFocus || tiles.get(focused).contains(lastMouseX, lastMouseY)) {
            int next = focused + direction;
            if ((next < 0 && page > 0) || (next >= tiles.size() && page + 1 < pages)) {
                turnPageFromKeyboard(direction);
                return;
            }
            focused = Math.floorMod(next, tiles.size());
        } else {
            focused = direction > 0 ? 0 : tiles.size() - 1;
        }
        keyboardFocus = true;
    }

    public void moveColumn(int direction) {
        keyboardFocus = true;
        if (tiles.isEmpty()) return;
        int first = focused / columns * columns;
        int last = Math.min(first + columns, tiles.size()) - 1;
        focused = Math.clamp(focused + direction, first, last);
    }

    public void moveRow(int direction) {
        keyboardFocus = true;
        if (tiles.isEmpty()) return;
        int row = focused / columns + direction;
        if (row >= 0 && row * columns < tiles.size()) {
            focused = Math.min(row * columns + focused % columns, tiles.size() - 1);
        }
    }

    public Slot focusedSlot() {
        if (focused >= tiles.size()) return null;
        Tile tile = tiles.get(focused);
        return keyboardFocus || tile.contains(lastMouseX, lastMouseY) ? valid(tile) : null;
    }
}
