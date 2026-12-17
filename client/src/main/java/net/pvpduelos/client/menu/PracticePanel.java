package net.pvpduelos.client.menu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.dialog.DialogControlSet;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.ButtonListDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogListDialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.ServerLinksDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.pvpduelos.client.mixin.DialogScreenAccessor;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiIcon;
import net.pvpduelos.client.ui.UiKit;

/** Original PvPDuelos controls backed by the current Practice dialog. */
final class PracticePanel extends DuelPanel {
    private record Row(String label, String detail, ItemStack icon, Runnable click,
                       Component tooltip, Mode mode) {
        Row(String label, String detail, ItemStack icon, Runnable click, Component tooltip) {
            this(label, detail, icon, click, tooltip, TryPvPBridge.resolveMode(label + " " + detail));
        }
    }

    final DialogScreen<?> source;
    private final Dialog dialog;
    private final boolean profileCatalog;
    private final boolean kitCatalog;
    private final List<Row> rows = new ArrayList<>();
    private final List<LayoutElement> fields = new ArrayList<>();
    private final DialogControlSet controls;
    private final List<List<Runnable>> pages = new ArrayList<>();
    private int page;
    private final int bodyRows;
    private final LinkedHashMap<Card, Row> visibleCards = new LinkedHashMap<>();
    private PracticeStage stage;
    private Row pointedRow;
    private int[] previewBounds;
    private boolean kitPreview;
    private Row displayedKit;
    private long kitChangedAt;
    private int cardLeft;
    private CompetitiveProfileView competitiveView;
    private Row profileBack;
    private Row profileGuide;
    private Component guideNotes;

    static boolean supports(Dialog dialog) {
        return dialog instanceof MultiActionDialog || dialog instanceof SimpleDialog
                || dialog instanceof DialogListDialog || dialog instanceof ServerLinksDialog;
    }

    boolean isCompetitiveCatalog() {
        return profileCatalog;
    }

    boolean isKitCatalog() {
        return kitCatalog;
    }

    PracticePanel(DialogScreen<?> source, Dialog dialog, Screen parent) {
        this(source, dialog, parent, false);
    }

    PracticePanel(DialogScreen<?> source, Dialog dialog, Screen parent, boolean profileCatalog) {
        super(profileCatalog ? "Perfiles competitivos" : PracticeTiers.forScreen(source) != null
                        ? "Perfil competitivo" : source.getTitle().getString(),
                profileCatalog ? "Consulta tu rango por modalidad" : "TryPvP", parent);
        this.source = source;
        this.dialog = dialog;
        this.profileCatalog = profileCatalog;
        kitCatalog = !profileCatalog && TryPvPBridge.isKitDialog(source.getTitle().getString());
        controls = new DialogControlSet(source);
        for (var body : dialog.common().body()) {
            switch (body) {
                case PlainMessage text -> {
                    if (!profileCatalog) addBody(text.contents(), ItemStack.EMPTY);
                }
                case ItemBody item -> addBody(item.description().map(PlainMessage::contents)
                        .orElseGet(() -> item.item().create().getHoverName()), item.item().create());
                default -> { }
            }
        }
        bodyRows = rows.size();
        if (profileCatalog) return;
        for (var input : dialog.common().inputs()) controls.addInput(input, fields::add);
        var connection = ((DialogScreenAccessor) source).pvpduelos$connectionAccess();
        if (dialog instanceof DialogListDialog list) {
            list.dialogs().stream().forEach(entry -> rows.add(new Row(
                    entry.value().common().computeExternalTitle().getString(), "", new ItemStack(Items.BOOK),
                    () -> {
                        if (minecraft.gui.screen() == this && TryPvPBridge.connected(minecraft)) {
                            connection.openDialog(entry, this);
                        }
                    }, null)));
        } else if (dialog instanceof ServerLinksDialog) {
            for (var link : connection.serverLinks().entries()) {
                rows.add(new Row(link.displayName().getString(), "", new ItemStack(Items.PAPER),
                        () -> TryPvPBridge.runPracticeAction(this, Optional.of(new ClickEvent.OpenUrl(link.link()))), null));
            }
        }
        List<ActionButton> buttons = switch (dialog) {
            case MultiActionDialog multi -> multi.actions();
            case SimpleDialog simple -> simple.mainActions();
            default -> List.of();
        };
        for (var button : buttons) {
            var click = controls.bindAction(button.action());
            Component label = button.button().label();
            String name = TryPvPBridge.visibleDialogLabel(label.getString());
            if (TryPvPBridge.isCustomKitsMenu(name)) continue;
            rows.add(new Row(name, "", PracticeIcons.forRow(label, ItemStack.EMPTY, name),
                    () -> TryPvPBridge.runPracticeAction(this, click.get()), button.button().tooltip().orElse(null)));
        }
        if (fields.isEmpty()) arrangeRows(PracticeTiers.forScreen(source));
    }

    private void arrangeRows(PracticeTiers.Profile profile) {
        if (profile != null) {
            rows.removeIf(row -> row.click() == null && row.detail().isBlank()
                    && (row.label().equalsIgnoreCase(profile.mode()) || row.label().equalsIgnoreCase(profile.tier())
                    || profile.progress() != null
                    && row.label().replaceAll("[^\\p{L}\\p{N}%]", "").equals(profile.progress() + "%")));
            profileBack = rows.stream().filter(row -> row.click() != null && backLabel(row.label()))
                    .findFirst().orElse(null);
            if (profileBack != null) {
                rows.removeIf(row -> row.click() != null && (backLabel(row.label())
                        || row.label().equalsIgnoreCase("Cerrar") || row.label().equalsIgnoreCase("Close")));
            }
            rows.removeIf(row -> row.click() != null && (row.label().equalsIgnoreCase("Competitivo")
                    || row.label().equalsIgnoreCase("Partidas normales")));
            profileGuide = rows.stream().filter(row -> row.click() != null
                    && row.label().toLowerCase(java.util.Locale.ROOT).contains("funcionan los tiers"))
                    .findFirst().orElse(null);
            if (profileGuide != null) {
                var notes = Component.empty();
                rows.removeIf(row -> {
                    if (row.click() != null || !quickRule(row.label())) return false;
                    if (!notes.getString().isBlank()) notes.append("\n");
                    notes.append(row.label());
                    if (!row.detail().isBlank()) notes.append(" ").append(row.detail());
                    return true;
                });
                if (!notes.getString().isBlank()) guideNotes = notes;
            }
        }
        rows.sort(Comparator.comparingInt(row -> {
            if (profile != null && row.click() != null && row.label().equalsIgnoreCase("Jugar TIERS")) return 0;
            if (row.click() != null && (row.label().equalsIgnoreCase("Competitivo")
                    || row.label().equalsIgnoreCase("Partidas normales"))) return 2;
            return 1;
        }));
    }

    private static boolean quickRule(String label) {
        String text = label.strip().toLowerCase(java.util.Locale.ROOT);
        return text.startsWith("alcanza el umbral de rating")
                || text.startsWith("ft3") || text.startsWith("ft5");
    }

    private static boolean backLabel(String label) {
        return switch (label.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "").strip().toLowerCase(java.util.Locale.ROOT)) {
            case "atrás", "volver", "back" -> true;
            default -> false;
        };
    }

    private void addBody(Component text, ItemStack icon) {
        List<String> lines = text.getString().lines().map(TryPvPBridge::visibleDialogLabel)
                .filter(line -> !line.isBlank()).toList();
        if (lines.isEmpty()) return;
        var actions = new LinkedHashMap<ClickEvent, StringBuilder>();
        var hints = new LinkedHashMap<ClickEvent, Component>();
        var actionIcons = new LinkedHashMap<ClickEvent, ItemStack>();
        text.visit((style, part) -> {
            ClickEvent click = style.getClickEvent();
            if (click != null) {
                actions.computeIfAbsent(click, ignored -> new StringBuilder()).append(part);
                if (style.getHoverEvent() instanceof HoverEvent.ShowText hint) hints.putIfAbsent(click, hint.value());
                if (style.getHoverEvent() instanceof HoverEvent.ShowItem item) {
                    actionIcons.putIfAbsent(click, item.item().create());
                }
            }
            return Optional.<Void>empty();
        }, Style.EMPTY);
        String heading = lines.getFirst();
        String detail = String.join(" · ", lines.subList(1, lines.size()));
        actions.values().removeIf(label -> label.toString().isBlank());
        if (profileCatalog) {
            for (var action : actions.entrySet()) {
                if (RankedCatalog.isProfileAction(action.getValue().toString())) {
                    rows.add(new Row(heading, detail, PracticeIcons.forRow(text, icon, heading),
                            () -> TryPvPBridge.runPracticeAction(this, Optional.of(action.getKey())),
                            hints.get(action.getKey())));
                    return;
                }
            }
            return;
        }
        if (actions.isEmpty()) {
            if (TryPvPBridge.isCustomKitsMenu(heading)) return;
            rows.add(new Row(heading, detail, icon.isEmpty() ? new ItemStack(Items.PAPER) : icon, null, null));
            return;
        }
        for (var action : actions.entrySet()) {
            String label = action.getValue().toString().lines().map(TryPvPBridge::visibleDialogLabel)
                    .filter(line -> !line.isBlank()).findFirst().orElse(heading);
            if (TryPvPBridge.isCustomKitsMenu(label)) continue;
            boolean primary = actions.size() == 1 || label.equals(heading);
            ItemStack provided = actionIcons.getOrDefault(action.getKey(), primary ? icon : ItemStack.EMPTY);
            Component iconSource = primary ? text : Component.literal(action.getValue().toString());
            ItemStack shownIcon = PracticeIcons.forRow(iconSource, provided, primary ? heading : label);
            if (primary && shownIcon.is(Items.PAPER) && !label.equals(heading)) {
                shownIcon = PracticeIcons.forRow(iconSource, ItemStack.EMPTY, label);
            }
            ItemStack slotIcon = shownIcon;
            String selectedLabel = primary ? heading : label;
            rows.add(new Row(label, heading.equals(label) ? detail : heading, shownIcon,
                    () -> {
                        PracticeIcons.selected(selectedLabel, slotIcon);
                        TryPvPBridge.runPracticeAction(this, Optional.of(action.getKey()));
                    },
                    hints.get(action.getKey())));
        }
    }

    @Override
    protected void init() {
        var tier = PracticeTiers.forScreen(source);
        var stats = rows.stream().filter(row -> row.click() == null && competitiveMetric(row) != null).toList();
        competitiveView = !profileCatalog && tier != null && fields.isEmpty()
                ? new CompetitiveProfileView(tier, stats.stream().map(PracticePanel::competitiveMetric).toList()) : null;
        int preferredHeight = 380;
        if (competitiveView != null) {
            int actions = rows.stream().filter(row -> !stats.contains(row))
                    .mapToInt(row -> row == profileGuide ? 24 : isCompetitivePlay(row) ? 45 : 35).sum();
            int metricsHeight = competitiveView.metricsHeight();
            preferredHeight = Math.clamp(78 + competitiveView.rankHeight()
                    + (metricsHeight > 0 ? metricsHeight + 7 : 0) + actions, 239, 342);
        }
        int minimumHeight = competitiveView == null ? 106 : 190;
        layout(544, Math.max(minimumHeight, Math.min(height - 12, preferredHeight)));
        boolean wide = panelWidth >= (competitiveView == null ? 400 : 370)
                && panelHeight >= (competitiveView == null ? 210 : 192) && fields.isEmpty();
        kitPreview = wide && kitCatalog;
        stage = wide && !kitCatalog
                && minecraft.level != null && minecraft.player != null ? new PracticeStage(minecraft) : null;
        cardLeft = left + (stage == null && !kitPreview ? 12 : panelWidth * (competitiveView == null ? 40 : 45) / 100);
        previewBounds = stage == null && !kitPreview ? null : new int[]{left + 12, top + 42, cardLeft - 9, top + panelHeight - 31};
        pages.clear();
        pages.add(new ArrayList<>());
        int start = top + 42;
        int end = top + panelHeight - 29;
        int y = start;
        var elements = new ArrayList<Object>(rows);
        if (!fields.isEmpty()) elements.addAll(bodyRows, fields);
        if (competitiveView != null) {
            int right = left + panelWidth - 12;
            CompetitiveProfileView view = competitiveView;
            pages.getLast().add(() -> addRenderableOnly((g, mx, my, delta) ->
                    view.rank(g, minecraft, cardLeft, start, right, stage != null, seconds())));
            y += view.rankHeight() + 7;
            elements.removeAll(stats);
            Row play = rows.stream().filter(this::isCompetitivePlay).findFirst().orElse(null);
            if (play != null) {
                int playY = y;
                pages.getLast().add(() -> addRow(play, playY));
                elements.remove(play);
                y += 45;
            }
            int statsHeight = view.metricsHeight();
            if (statsHeight > 0) {
                if (y + statsHeight > end) {
                    pages.add(new ArrayList<>());
                    y = start;
                }
                int metricsY = y;
                pages.getLast().add(() -> addRenderableOnly((g, mx, my, delta) ->
                        view.metrics(g, font, cardLeft, metricsY, right, seconds(), UiKit.motion(minecraft))));
                y += statsHeight + 7;
            }
        }
        for (Object element : elements) {
            if (element instanceof Layout field) field.arrangeElements();
            List<FormattedCharSequence> info = element instanceof Row row && row.click() == null
                    && row.icon().is(Items.PAPER) ? information(row) : List.of();
            if (!info.isEmpty() && element instanceof Row row) {
                for (int first = 0; first < info.size(); ) {
                    int capacity = (end - y - 15) / 11;
                    if (capacity < 1 && y > start) {
                        pages.add(new ArrayList<>());
                        y = start;
                        capacity = (end - y - 15) / 11;
                    }
                    int last = Math.min(info.size(), first + Math.max(1, capacity));
                    List<FormattedCharSequence> part = info.subList(first, last);
                    int at = y;
                    int blockHeight = 10 + part.size() * 11;
                    pages.getLast().add(() -> addInformation(row, part, at, blockHeight));
                    y += blockHeight + 5;
                    first = last;
                }
                continue;
            }
            int size = element instanceof LayoutElement field ? field.getHeight() + 7
                    : element == profileGuide ? 24
                    : element instanceof Row row && isCompetitivePlay(row) ? 47 : 35;
            if (y > start && y + size > end) {
                pages.add(new ArrayList<>());
                y = start;
            }
            int at = y;
            pages.getLast().add(() -> {
                if (element instanceof LayoutElement field) {
                    field.setPosition(left + Math.max(12, (panelWidth - field.getWidth()) / 2), at);
                    field.visitWidgets(this::addRenderableWidget);
                } else if (element instanceof Row row) {
                    addRow(row, at);
                }
            });
            y += size;
        }
        page = Math.min(page, pages.size() - 1);
        showPage(0);
        if (stage == null) return;
        var profile = tier;
        if (profile != null) {
            Mode mode = TryPvPBridge.resolveMode(profile.mode());
            ItemStack icon = PracticeIcons.matchIcon(profile.mode(), mode.icon());
            stage.preview(icon, mode, profile.mode());
        } else {
            previewFirstMode();
        }
    }

    private void previewFirstMode() {
        for (Row row : visibleCards.values()) {
            if (row.click() != null && !row.mode().command().isEmpty() && !row.icon().isEmpty()) {
                stage.preview(row.icon(), row.mode(), row.label());
                return;
            }
        }
    }

    private List<FormattedCharSequence> information(Row row) {
        String message = row.detail().isBlank() ? row.label() : row.label() + "\n" + row.detail();
        return font.split(UiKit.text(message), Math.max(24, left + panelWidth - cardLeft - 35));
    }

    private static String competitiveMetric(Row row) {
        String text = (row.label() + " " + row.detail()).strip().replaceFirst("^[^\\p{L}\\p{N}]+", "");
        for (String prefix : List.of("Margen de descenso", "Series", "Ascenso a ")) {
            if (text.regionMatches(true, 0, prefix, 0, prefix.length())) return text;
        }
        return null;
    }

    private void addInformation(Row row, List<FormattedCharSequence> lines, int y, int height) {
        int right = left + panelWidth - 12;
        int accent = row.mode().accent();
        int order = nextReveal();
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            float shown = Math.clamp(reveal(order), 0f, 1f);
            if (shown < .025f) return;
            int offset = Math.round((1f - shown) * 6f);
            int start = cardLeft + offset;
            graphics.fillGradient(start, y, right + offset, y + height,
                    UiKit.alpha(0x551A1E27, shown), UiKit.alpha(0x3510151A, shown));
            graphics.fill(start, y + 2, start + 1, y + height - 2, UiKit.alpha(accent, .50f * shown));
            for (int i = 0; i < lines.size(); i++) {
                graphics.text(font, lines.get(i), start + 9, y + 5 + i * 11,
                        UiKit.alpha(UiKit.TEXT_MUTED, shown), false);
            }
        });
    }

    private boolean isCompetitivePlay(Row row) {
        return row.click() != null && row.label().equalsIgnoreCase("Jugar TIERS")
                && PracticeTiers.forScreen(source) != null;
    }

    @Override
    int accent() {
        var profile = PracticeTiers.forScreen(source);
        return profile == null ? super.accent() : profile.color();
    }

    private void addRow(Row row, int y) {
        if (row == profileGuide) {
            var guide = action("Reglas de la serie", row.click(), cardLeft, y, left + panelWidth - cardLeft - 12);
            Component notes = guideNotes == null ? row.tooltip() : guideNotes;
            if (notes != null) guide.setTooltip(Tooltip.create(notes));
            return;
        }
        boolean play = isCompetitivePlay(row);
        var profile = play ? PracticeTiers.forScreen(source) : null;
        String label = play ? "Buscar partida" : row.label();
        var card = new Card(label, play ? () -> "Ranked de TryPvP" : row::detail,
                row.icon(), play ? profile.color() : row.mode().accent(),
                () -> { if (row.click() != null) row.click().run(); },
                cardLeft, y, left + panelWidth - cardLeft - 12, play ? 42 : 30);
        if (play) card.hero();
        card.active = row.click() != null;
        Component tooltip = row.tooltip();
        int textWidth = card.getWidth() - 54;
        boolean clipped = UiKit.width(font, label) > textWidth
                || UiKit.width(font, row.detail()) > textWidth;
        if (clipped) {
            var expanded = Component.literal(label);
            if (!row.detail().isBlank()) expanded.append("\n").append(row.detail());
            if (tooltip != null && !tooltip.getString().isBlank()) expanded.append("\n").append(tooltip);
            tooltip = expanded;
        }
        if (tooltip != null) card.setTooltip(Tooltip.create(tooltip));
        addRenderableWidget(card);
        visibleCards.put(card, row);
    }

    @Override
    void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (kitPreview) renderKitPreview(graphics, mouseX, mouseY);
        if (stage == null) return;
        var profile = PracticeTiers.forScreen(source);
        if (profile == null && !stage.controller().pressed()) updateStageSelection(mouseX, mouseY);
        if (competitiveView != null) {
            stage.renderCompetitive(minecraft, graphics, mouseX, mouseY, profile,
                    previewBounds[0], previewBounds[1], previewBounds[2], previewBounds[3]);
        } else {
            stage.render(minecraft, graphics, mouseX, mouseY, profile,
                    previewBounds[0], previewBounds[1], previewBounds[2], previewBounds[3]);
        }
    }

    private void renderKitPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = previewBounds[0];
        int y = previewBounds[1];
        int right = previewBounds[2];
        int bottom = previewBounds[3];
        int center = (x + right) / 2;
        int width = right - x;
        int middle = (y + bottom) / 2;
        int tint = 0xFFD9A874;
        float motion = UiKit.motion(minecraft);
        float offset = (float) Math.sin(seconds() * 1.6f) * 2f * motion;
        UiKit.framed(graphics, x, y, right, bottom, 11, UiKit.mix(UiKit.OUTLINE, tint, .36f),
                0xFF222125, UiKit.PANEL_SHADE);
        UiKit.stageGlow(graphics, x, y, right, bottom, tint, .63f);
        Row selected = null;
        for (var entry : visibleCards.entrySet()) {
            Card card = entry.getKey();
            if (card.active && (card.focusedFromKeyboard() || card.coversPointer(mouseX, mouseY))) {
                selected = entry.getValue();
                break;
            }
        }
        long now = System.nanoTime();
        if (selected != displayedKit) {
            displayedKit = selected;
            kitChangedAt = now;
        }
        float phase = (now - kitChangedAt) / 460_000_000f;
        float arrival = UiKit.arrivalOffset(phase, .38f) * motion;
        float size = Math.max(8f, Math.min(48f, Math.min(width - 14f, bottom - y - 64f)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(center, middle - 19 + offset + arrival * 5f);
        graphics.pose().rotate(-.45f * arrival + .06f * motion * (float) Math.sin(seconds() * 2f));
        float scale = size / 16f * (1f - .36f * arrival);
        graphics.pose().scale(scale, scale);
        if (selected == null) UiIcon.draw(graphics, "kit", -8, -8, 16);
        else graphics.item(selected.icon(), -8, -8);
        graphics.pose().popMatrix();
        UiKit.fittedText(graphics, font, selected == null ? "Editor de kits" : selected.label(),
                center, middle + 11, width - 22, UiKit.TEXT_DARK, true);
        UiKit.fittedText(graphics, font, selected == null ? "Selecciona una opción" : selected.detail(),
                center, middle + 27, width - 22, UiKit.TEXT_MUTED, true);
    }

    @Override
    SkinStage stage() {
        return stage == null ? null : stage.controller();
    }

    @Override
    int[] stageArea() {
        return stage == null ? null : previewBounds;
    }

    @Override
    boolean stageClicked() {
        return stage != null && stage.replay(UiKit.motion(minecraft));
    }

    private void updateStageSelection(int mouseX, int mouseY) {
        Row selection = null;
        for (var entry : visibleCards.entrySet()) {
            Card card = entry.getKey();
            if (!card.active) continue;
            if (card.focusedFromKeyboard()) {
                selection = entry.getValue();
                break;
            }
            if (selection == null && card.coversPointer(mouseX, mouseY)) selection = entry.getValue();
        }
        if (selection != null && selection != pointedRow && (!selection.mode().command().isEmpty()
                || !selection.icon().is(Items.PAPER) && !selection.detail().isBlank())) {
            stage.onPoint(selection.icon(), selection.mode(), selection.label(), UiKit.motion(minecraft));
        }
        pointedRow = selection;
    }

    private void showPage(int direction) {
        pointedRow = null;
        setFocused(null);
        clearWidgets();
        resetRevealOrder();
        visibleCards.clear();
        pages.get(page).forEach(Runnable::run);
        int available = panelWidth - 24;
        int width = paged() ? Math.min(110, available / 3) : available;
        int x = left + 12;
        int y = top + panelHeight - 22;
        ActionButton exit = dialog instanceof ButtonListDialog list ? list.exitAction().orElse(null) : null;
        if (profileBack != null) {
            var back = action("Atrás", profileBack.click(), x, y, width);
            if (profileBack.tooltip() != null) back.setTooltip(Tooltip.create(profileBack.tooltip()));
        } else if (exit != null) {
            var click = controls.bindAction(exit.action());
            var button = action(exit.button().label().getString(),
                    () -> TryPvPBridge.runPracticeAction(this, click.get()), x, y, width);
            exit.button().tooltip().ifPresent(tip -> button.setTooltip(Tooltip.create(tip)));
        } else {
            action("Atrás", this::onClose, x, y, width).active = shouldCloseOnEsc();
        }
        if (paged()) {
            int navigationX = x + width + 6;
            int right = x + available;
            int step = Math.min(94, (right - navigationX) / 3);
            String count = (page + 1) + " / " + pages.size();
            var previous = action(step >= 58 ? "‹ Anterior" : "‹", () -> wheelPage(-1), navigationX, y, step);
            var next = action(step >= 58 ? "Siguiente ›" : "›", () -> wheelPage(1), right - step, y, step);
            previous.active = page > 0;
            next.active = page + 1 < pages.size();
            if (direction != 0 && minecraft.getLastInputType().isKeyboard()) {
                var preferred = direction < 0 ? previous : next;
                if (preferred.active) {
                    setFocused(preferred);
                } else {
                    visibleCards.keySet().stream().filter(card -> card.active).findFirst().ifPresent(this::setFocused);
                }
            }
            int center = (navigationX + right) / 2;
            int countWidth = right - navigationX - 2 * step - 4;
            addRenderableOnly((graphics, mouseX, mouseY, delta) -> UiKit.fittedText(graphics, font,
                    count, center, y + 5, countWidth, UiKit.TEXT_MUTED, true));
        }
    }

    @Override
    boolean paged() {
        return pages.size() > 1;
    }

    @Override
    void wheelPage(int direction) {
        int next = Math.clamp(page + direction, 0, pages.size() - 1);
        if (page == next) {
            pageEdge(direction);
            return;
        }
        page = next;
        pageTurned(direction);
        showPage(direction);
        if (stage != null && !stage.controller().pressed() && PracticeTiers.forScreen(source) == null) {
            previewFirstMode();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return dialog.common().canCloseWithEscape();
    }

    boolean canYieldToMatch() {
        return dialog.common().inputs().isEmpty() && shouldCloseOnEsc();
    }

    boolean canYieldToSearch() {
        return dialog.common().inputs().isEmpty() && !kitCatalog
                && !TryPvPBridge.isServerSettingsTitle(source.getTitle().getString());
    }

    @Override
    public void onClose() {
        if (!shouldCloseOnEsc()) return;
        TryPvPBridge.closePractice(this, controls.bindAction(dialog.onCancel()).get());
    }
}
