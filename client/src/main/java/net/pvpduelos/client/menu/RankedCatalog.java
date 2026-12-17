package net.pvpduelos.client.menu;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.world.item.ItemStack;

record RankedCatalog(DialogScreen<?> dialog, Map<Mode, Entry> modes) {
    private static final Pattern LIVE_COUNT = Pattern.compile("(\\d+)\\s+jugando", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROFILE_ACTION = Pattern.compile("(?i)^ver\\s+perfil(?:\\s*[·|]?\\s*[0-9]+\\s+jugando)?$");

    record Entry(ClickEvent profile, Integer playing, ItemStack icon, PracticeTiers.Profile summary) {}

    static RankedCatalog read(DialogScreen<?> screen, Dialog data) {
        var entries = new LinkedHashMap<Mode, Entry>();
        for (var row : data.common().body()) {
            if (!(row instanceof ItemBody item) || item.description().isEmpty()) continue;
            var text = item.description().orElseThrow().contents();
            String raw = TryPvPBridge.visibleDialogLabel(text.getString());
            Mode mode = modeOf(raw.lines().findFirst().orElse(""));
            if (mode == null) {
                String name = raw.lines().findFirst().orElse("").strip();
                if (name.isEmpty()) continue;
                mode = new Mode(name, name.toLowerCase(Locale.ROOT), item.item().item().value(), net.pvpduelos.client.ui.UiKit.ACCENT);
            }
            var labels = new LinkedHashMap<ClickEvent, StringBuilder>();
            text.visit((style, part) -> {
                if (style.getClickEvent() instanceof ClickEvent.Custom custom &&
                        custom.id().getNamespace().equals("practice")) {
                    labels.computeIfAbsent(custom, ignored -> new StringBuilder()).append(part);
                }
                return Optional.<Void>empty();
            }, Style.EMPTY);
            ClickEvent click = labels.entrySet().stream()
                    .filter(entry -> isProfileAction(entry.getValue().toString()))
                    .map(Map.Entry::getKey).findFirst().orElse(null);
            var playing = LIVE_COUNT.matcher(raw);
            Integer players = playing.find() && playing.group(1).length() < 9 ?
                    Integer.parseInt(playing.group(1)) : null;
            if (click != null || raw.toLowerCase(Locale.ROOT).contains("próximamente")) {
                Entry entry = new Entry(click, players, item.item().create(), PracticeTiers.summary(mode, raw));
                entries.merge(mode, entry, (existing, incoming) ->
                        existing.profile() == null && incoming.profile() != null ? incoming : existing);
            }
        }
        return entries.isEmpty() ? null : new RankedCatalog(screen, java.util.Collections.unmodifiableMap(entries));
    }

    static boolean isProfileAction(String label) {
        return PROFILE_ACTION.matcher(TryPvPBridge.visibleDialogLabel(label)).matches();
    }

    private static Mode modeOf(String header) {
        String title = header.toLowerCase(Locale.ROOT).replace("ó", "o").replaceAll("[^a-z0-9]", "");
        if (title.endsWith("proximamente")) title = title.substring(0, title.length() - "proximamente".length());
        if (title.equals("spearmace")) return Mode.byId("spear");
        if (title.equals("crystalpvp")) return Mode.byId("crystal");
        for (Mode mode : Mode.ALL) {
            if (title.equals(mode.command())) return mode;
        }
        return null;
    }
}
