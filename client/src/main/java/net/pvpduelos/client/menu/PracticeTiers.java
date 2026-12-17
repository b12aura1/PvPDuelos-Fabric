package net.pvpduelos.client.menu;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.pvpduelos.client.ui.UiKit;

final class PracticeTiers {
    private static final Pattern TIER = Pattern.compile("(?i)\\b(LT|HT)\\s*([1-5])\\b");
    private static final Pattern SUMMARY_PROGRESS = Pattern.compile("(?i)progreso\\s*[:·-]?\\s*([0-9]{1,3})\\s*%");
    private static final Pattern PROGRESS = Pattern.compile("(?<![0-9])([0-9]{1,3})\\s*%");
    private static final LinkedHashMap<String, Profile> PROFILES = new LinkedHashMap<>();
    private static final Map<Screen, Profile> VISIBLE_PROFILES = new WeakHashMap<>();
    private static Profile sidebar;
    record Metrics(String series, String margin, String promotion) {
        String description() {
            return java.util.stream.Stream.of(series, margin, promotion).filter(value -> !value.isBlank())
                    .collect(java.util.stream.Collectors.joining(" · "));
        }
    }
    private static final Map<String, Metrics> DETAILS = new HashMap<>();
    private static final Pattern SERIES = Pattern.compile("(?iu)\\bSeries[ ·:]+([0-9]+)");
    private static final Pattern MARGIN = Pattern.compile("(?iu)Margen de descenso[ ·:]+([0-9]+(?:[.,][0-9]+)?\\s*pts?)");
    private static final Pattern PROMOTION = Pattern.compile("(?iu)Ascenso a [LH]T[1-5][ ·:]+[0-9]+\\s*/\\s*[0-9]+(?: victorias)?(?: FT[0-9]+)?");

    static Metrics metrics(Profile profile) { return DETAILS.get(key(profile.mode())); }

    record Profile(String mode, String tier, int color, Integer progress) {
        int badge() {
            return tier.startsWith("HT") ? 3 : tier.startsWith("LT") ? 2 : -1;
        }

        JsonObject rating() {
            JsonObject stats = new JsonObject();
            JsonObject rank = new JsonObject();
            rank.addProperty("label", tier);
            rank.addProperty("color", color);
            stats.add("rank", rank);
            return stats;
        }
    }

    private PracticeTiers() {}

    static Profile summary(Mode mode, String text) {
        var match = TIER.matcher(text);
        if (!match.find()) return null;
        String tier = match.group(1).toUpperCase(Locale.ROOT) + match.group(2);
        var percentage = SUMMARY_PROGRESS.matcher(text);
        Integer progress = percentage.find() ? Integer.valueOf(percentage.group(1)) : null;
        return new Profile(mode.name(), tier, tierColor(tier),
                progress != null && progress <= 100 ? progress : null);
    }

    private static int tierColor(String tier) {
        if (tier.length() != 3) return 0xFFCFC5B3;
        boolean high = tier.startsWith("HT");
        int level = tier.charAt(2) - '0';
        float intensity = (5 - level) / 4f;
        return high ? UiKit.mix(0xFFE6AC69, 0xFFFFE9B0, intensity)
                : UiKit.mix(0xFF8FADD9, 0xFFC6DEFF, intensity);
    }

    static void remember(Screen screen, Dialog dialog) {
        String series = "", margin = "", promotion = "";
        String previous = "";
        String mode = null;
        String tier = null;
        Integer progress = null;
        for (var row : dialog.common().body()) {
            String contents = switch (row) {
                case PlainMessage text -> text.contents().getString();
                case ItemBody item -> item.description().map(text -> text.contents().getString()).orElse("");
                default -> "";
            };
            for (String line : contents.lines().toList()) {
                String text = TryPvPBridge.visibleDialogLabel(line);
                var sm = SERIES.matcher(text);
                var mm = MARGIN.matcher(text);
                var pm = PROMOTION.matcher(text);
                if (sm.find()) series = "Series: " + sm.group(1);
                if (mm.find()) margin = "Margen: " + mm.group(1);
                if (pm.find()) promotion = pm.group();
                if (text.isEmpty()) continue;
                var match = TIER.matcher(text);
                boolean calibrating = text.equalsIgnoreCase("En calibración");
                if (tier == null && (match.matches() || calibrating)
                        && previous.matches("[\\p{L}0-9 _.-]{1,30}")) {
                    mode = previous;
                    tier = calibrating ? "En calibración" : match.group(1).toUpperCase(Locale.ROOT) + match.group(2);
                } else if (tier != null && progress == null) {
                    var percentage = PROGRESS.matcher(text);
                    if (percentage.find()) {
                        int value = Integer.parseInt(percentage.group(1));
                        if (value <= 100) progress = value;
                    }
                }
                previous = text;
            }
        }
        if (mode != null && tier != null) {
            var profile = new Profile(mode, tier, tierColor(tier), progress);
            DETAILS.put(key(mode), new Metrics(series, margin, promotion));
            PROFILES.putLast(key(mode), profile);
            VISIBLE_PROFILES.put(screen, profile);
            sidebar = PROFILES.reversed().values().stream()
                    .filter(entry -> entry.badge() >= 0).findFirst().orElse(profile);
        }
    }

    static Profile forScreen(Screen screen) {
        return VISIBLE_PROFILES.get(screen);
    }

    static Profile latest() {
        return sidebar;
    }

    static JsonObject rating(String mode) {
        Profile profile = profile(mode);
        return profile == null ? null : profile.rating();
    }

    static Profile profile(String mode) {
        String id = key(mode);
        Profile direct = PROFILES.get(id);
        if (direct != null) return direct;
        // Only these ranked catalog names have a distinct identifier (see RankedCatalog.modeOf).
        return switch (id) {
            case "crystal" -> PROFILES.get("crystalpvp");
            case "crystalpvp" -> PROFILES.get("crystal");
            case "spear" -> PROFILES.get("spearmace");
            case "spearmace" -> PROFILES.get("spear");
            default -> null;
        };
    }

    static void reset() {
        sidebar = null;
        DETAILS.clear();
        PROFILES.clear();
        VISIBLE_PROFILES.clear();
    }

    private static String key(String mode) {
        String lower = mode.toLowerCase(Locale.ROOT);
        StringBuilder cleaned = null;
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                if (cleaned != null) cleaned.append(ch);
            } else if (cleaned == null) {
                cleaned = new StringBuilder(lower.length()).append(lower, 0, i);
            }
        }
        return cleaned == null ? lower : cleaned.toString();
    }
}
