package net.pvpduelos.client.hud;

import com.google.gson.JsonObject;
import java.lang.String;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;
import net.pvpduelos.client.ui.UiSound;

/** HUD de combate y tarjeta de resultado. Solo muestra lo que confirma el servidor; si dejan de llegar datos, caduca. */
public final class CombatPresentation {
    private static final long HIDE_AFTER = 6_000_000_000L;

    private record State(String id, int revision, int remaining, String opponent,
                         boolean spectator, String camera, int teamSize, long received) {}
    private record Division(String label, int index, int color, int minimum, int target) {
        static Division read(JsonObject data) {
            if (data == null) return null;
            return new Division(data.get("label").getAsString(), data.get("index").getAsInt(),
                    data.has("color") ? VersusOverlay.tinted(data.get("color").getAsInt(), 1f) : UiKit.ACCENT_LIGHT,
                    data.has("minElo") ? data.get("minElo").getAsInt() : 0,
                    data.has("targetElo") ? data.get("targetElo").getAsInt() : 0);
        }
    }

    private record RatingChange(Integer elo, Integer delta, int games, int calibration,
                                Division before, Division after, String transition) {
        static RatingChange read(JsonObject data) {
            if (!data.has("calibrated")) return null;
            int calibration = data.has("calibrationGames") ? Math.max(1, data.get("calibrationGames").getAsInt()) : 5;
            int games = data.has("games") ? Math.clamp(data.get("games").getAsInt(), 0, calibration) : 0;
            if (!data.get("calibrated").getAsBoolean()) {
                return data.has("games") ? new RatingChange(null, null, games, calibration, null, null, "") : null;
            }
            if (!data.has("eloAfter")) return null;
            Division before = Division.read(data.getAsJsonObject("rankBefore"));
            Division after = Division.read(data.getAsJsonObject("rankAfter"));
            String transition = "";
            if (after != null && data.has("placement") && data.get("placement").getAsBoolean()) {
                transition = "Rango obtenido";
            } else if (before != null && after != null && before.index() != after.index()) {
                transition = after.index() > before.index() ? "Ascenso" : "Descenso";
            }
            return new RatingChange(data.get("eloAfter").getAsInt(),
                    data.has("delta") ? data.get("delta").getAsInt() : null, games, calibration, before, after, transition);
        }
    }

    public record Result(String id, String title, int color, String opponent, String detail, RatingChange rating,
                         int bestCombo, boolean flawless, long received) {
        public float remaining(float age) {
            float end = placement() ? PLACEMENT_LENGTH : rating == null ? 2.9f : rating.transition().isEmpty() ? 3.7f : 4.5f;
            return end - age;
        }

        /** Rango obtenido tras calibrar o ascenso: se muestra la revelación a pantalla completa. */
        boolean placement() {
            if (rating == null || rating.after() == null) return false;
            return "Rango obtenido".equals(rating.transition())
                    || "Ascenso".equals(rating.transition()) && rating.before() != null;
        }

        public int summaryHeight() {
            return (rating == null ? 49 : 104) + (bestCombo >= 3 || flawless ? 19 : 0);
        }

        float age() {
            return (System.nanoTime() - received) / 1_000_000_000f;
        }
    }
    private State state;
    private Result result;
    private String finishedId;
    /** Resultado cuya celebración (sonido, confeti) ya se lanzó, para no repetirla al reabrir la tarjeta. */
    private String celebrated;
    private long celebratedAt;
    private String crossed;
    private long crossedAt;
    private int lastCountedElo = Integer.MIN_VALUE;

    private static String key(Result value) {
        return value.id() != null ? value.id() : value.title() + "@" + value.received();
    }

    public boolean active(JsonObject data) {
        if (data.get("v").getAsInt() != 1 || !"active".equals(data.get("type").getAsString())) return false;
        String id = data.get("id").getAsString();
        int revision = data.get("revision").getAsInt();
        if (id.equals(finishedId) || state != null && revision < state.revision()) return false;
        state = new State(id, revision, data.get("remaining").getAsInt(),
                data.getAsJsonObject("opponent").get("name").getAsString(),
                data.has("spectator") && data.get("spectator").getAsBoolean(),
                data.has("camera") ? data.get("camera").getAsString() : "",
                data.has("teamSize") ? Math.clamp(data.get("teamSize").getAsInt(), 1, 2) : 1, System.nanoTime());
        return true;
    }

    public void finished(JsonObject data) {
        String id = data.has("id") ? data.get("id").getAsString() : null;
        if (id != null && (id.equals(finishedId) || state != null && !id.equals(state.id()))) return;
        String outcome = data.get("outcome").getAsString();
        String title = switch (outcome) {
            case "win" -> "Victoria";
            case "loss" -> "Derrota";
            case "draw" -> "Empate";
            default -> "Duelo cancelado";
        };
        int color = switch (outcome) {
            case "win" -> UiKit.ACCENT_LIGHT;
            case "loss" -> 0xFFE5AAA2;
            default -> UiKit.TEXT_DARK;
        };
        String mode = data.has("mode") ? data.get("mode").getAsString() : "";
        String detail = mode.toUpperCase(Locale.ROOT);
        if (data.has("teamSize") && data.get("teamSize").getAsInt() == 2) detail += "  ·  2 contra 2";
        if (data.has("duration")) detail += "  ·  " + UiKit.clock(data.get("duration").getAsInt());
        int bestCombo = data.has("bestCombo") ? Math.clamp(data.get("bestCombo").getAsInt(), 0, 10_000) : 0;
        boolean flawless = data.has("flawless") && data.get("flawless").getAsBoolean();
        result = new Result(id, title, color, data.get("opponent").getAsString(), detail,
                RatingChange.read(data), bestCombo, flawless, System.nanoTime());
        finishedId = id;
        state = null;
    }

    public void reset() {
        state = null;
        result = null;
        finishedId = null;
    }

    public void clearResult() {
        result = null;
    }

    public Result lastResult() {
        return result;
    }

    public boolean showingResult() {
        return result != null && result.remaining(result.age()) > 0f;
    }

    public void sync(JsonObject snapshot) {
        if (snapshot == null) state = null;
        else active(snapshot);
    }

    public boolean observing() {
        return state != null && state.spectator() && System.nanoTime() - state.received() <= HIDE_AFTER;
    }

    public record DuelView(UUID id, String opponent, int remaining, int teamSize) {}

    public DuelView currentDuel() {
        if (state == null || state.spectator() || System.nanoTime() - state.received() > HIDE_AFTER) return null;
        try {
            return new DuelView(UUID.fromString(state.id()), state.opponent(), state.remaining(), state.teamSize());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public void render(GuiGraphics graphics, KeyMapping menuKey) {
        var client = Minecraft.getInstance();
        if (observing() && client.screen == null) {
            int center = graphics.guiWidth() / 2;
            String label = state.camera().isEmpty() ? "Espectador" : "Siguiendo a " + state.camera();
            if (state.teamSize() == 2) label = "2 contra 2 · " + label;
            label += " · " + UiKit.clock(state.remaining());
            int half = Math.min(center - 6, UiKit.width(client.font, label) / 2 + 9);
            if (half > 8) {
                UiKit.well(graphics, center - half, 27, center + half, 45, 5);
                UiKit.fittedText(graphics, client.font, label, center, 30, half * 2 - 12, UiKit.TEXT_DARK, true);
            }
        } else if (showingResult() && client.screen == null) {
            if (result.placement()) renderPlacement(graphics, result, result.age(), menuKey);
            else renderResult(graphics, result, result.age(), menuKey);
        }
    }

    private static final float PLACEMENT_LENGTH = 6.5f;

    /**
     * Revelación del rango tras la calibración: partidas que se encienden, insignia girando en silueta, destello,
     * chispas y confeti, y la insignia a color con el nombre del rango, sus marcas y el Elo contando.
     */
    private void renderPlacement(GuiGraphics g, Result value, float age, KeyMapping menuKey) {
        var client = Minecraft.getInstance();
        var font = client.font;
        var rating = value.rating();
        Division division = rating.after();
        int tier = RankBadge.tierOf(division.label());
        int level = RankBadge.levelOf(division.label());
        int color = division.color();
        float motion = UiKit.motion(client);
        int width = g.guiWidth();
        int height = g.guiHeight();
        int cx = width / 2;
        int cy = height / 2 - 24;
        float fade = UiKit.ease(Math.min(age / .4f, (PLACEMENT_LENGTH - age) / .6f));
        if (fade < .02f) return;
        String key = key(value);
        // Marca la celebración como vista para que «Último duelo» no la repita.
        celebrated = key;
        crossed = key;
        g.fillGradient(0, 0, width, height, UiKit.alpha(0xEE0A0A10, fade), UiKit.alpha(0xF5050508, fade));
        boolean ascent = "Ascenso".equals(rating.transition()) && rating.before() != null;
        Division previous = ascent ? rating.before() : null;
        int oldColor = ascent ? previous.color() : color;
        float revealAt = 1.9f * motion;
        boolean revealed = age >= revealAt;
        float since = age - revealAt;
        UiParticles.SHARED.tick(motion);
        g.pose().pushMatrix();
        float fit = Math.min(1f, Math.max(1, height - 14) / 202f);
        UiKit.scaleAround(g, cx, cy + 24f, fit);

        // 1. Partidas de calibración.
        float intro = UiKit.ease(age / .5f);
        if (!ascent || !revealed || motion > 0f) {
            UiKit.fittedText(g, font, ascent ? "SUBES DE RANGO" : "CALIBRACIÓN COMPLETADA", cx, cy - 74, width - 24,
                    UiKit.alpha(UiKit.TEXT_MUTED, fade * intro * (ascent && revealed ? Math.max(0f, 1f - since / .3f) : 1f)), true);
        }
        if (ascent) {
            int barHalf = Math.min(70, cx - 16);
            float fill = motion > 0f ? UiKit.ease((age - .2f) / 1.5f) : 1f;
            UiKit.round(g, cx - barHalf, cy - 60, cx + barHalf, cy - 56, 2, UiKit.alpha(UiKit.WELL_EDGE, fade));
            int fillTo = cx - barHalf + Math.round(barHalf * 2 * fill);
            if (fillTo > cx - barHalf + 2) {
                UiKit.round(g, cx - barHalf, cy - 60, fillTo, cy - 56, 2,
                        UiKit.alpha(revealed ? color : UiKit.mix(oldColor, color, fill), fade));
                UiKit.glow(g, fillTo, cy - 58, 10f, UiKit.alpha(color, .5f * fade * fill));
            }
        }
        int games = ascent ? 0 : Math.max(1, rating.calibration());
        int pipGap = 12;
        int pipStart = cx - (games - 1) * pipGap / 2;
        for (int i = 0; i < games; i++) {
            float lit = motion > 0f ? UiKit.ease((age - .25f - i * .18f) / .2f) : 1f;
            int px = pipStart + i * pipGap;
            UiKit.ring(g, px, cy - 58, 3.5f, 3.5f, UiKit.alpha(UiKit.WELL_EDGE, fade));
            if (lit > 0f) UiKit.ring(g, px, cy - 58, 3.5f * lit, 3.5f * lit, UiKit.alpha(revealed ? color : UiKit.ACCENT_LIGHT, fade));
        }

        // 2. Rayos detrás de la insignia.
        float rayStrength = (revealed ? 1f : UiKit.ease((age - .9f) / .8f) * .45f) * fade;
        if (rayStrength > .02f) {
            float spin = age * .35f * motion;
            int rayColor = revealed ? color : UiKit.ACCENT;
            for (int i = 0; i < 12; i++) {
                double a = spin + i * Math.PI / 6;
                float len = 70f + (revealed ? 25f * (float) Math.sin(age * 2 + i) * motion : 0f);
                UiKit.line(g, cx, cy, cx + (float) Math.cos(a) * len, cy + (float) Math.sin(a) * len, 2,
                        UiKit.alpha(rayColor, .10f * rayStrength));
            }
            UiKit.glow(g, cx, cy, revealed ? 110f : 70f, UiKit.alpha(rayColor, (revealed ? .35f : .15f) * rayStrength));
        }

        // 3. Insignia: silueta antes del cambio, a color después.
        float base = 64f;
        if (!revealed && ascent) {
            float charge = motion > 0f ? Math.clamp(age / revealAt, 0f, 1f) : 1f;
            float shake = charge * charge * 2.4f * motion;
            float sx = (float) Math.sin(age * 53f) * shake;
            float sy = (float) Math.cos(age * 47f) * shake;
            UiKit.glow(g, cx, cy, 50f + 40f * charge, UiKit.alpha(color, .1f + .35f * charge * fade));
            float size = base * (1f + .06f * charge);
            RankBadge.draw(g, Math.max(0, RankBadge.tierOf(previous.label())), cx - size / 2f + sx, cy - size / 2f + sy,
                    size, age, 0, true, fade);
            int cracks = Math.round(charge * 7);
            for (int i = 0; i < cracks; i++) {
                double a = i * 2.39996 + .4;
                float len = size * (.25f + .3f * ((i * 37) % 10) / 10f) * Math.min(1f, charge * 1.4f);
                float mx = cx + sx + (float) Math.cos(a + .35) * len * .5f;
                float my = cy + sy + (float) Math.sin(a + .35) * len * .5f;
                int crack = UiKit.alpha(UiKit.mix(0xFFFFFFFF, color, .3f), (.5f + .5f * charge) * fade);
                UiKit.line(g, cx + sx, cy + sy, mx, my, 1, crack);
                UiKit.line(g, mx, my, cx + sx + (float) Math.cos(a) * len, cy + sy + (float) Math.sin(a) * len, 1, crack);
            }
            UiKit.fittedText(g, font, previous.label(), cx, cy + 46, width - 24,
                    UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, oldColor, .5f), fade * intro), true);
        } else if (!revealed) {
            float turn = (float) Math.cos(age * 7f);
            float suspense = UiKit.ease((age - .6f) / .6f);
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().scale(1f - (1f - Math.max(.08f, Math.abs(turn))) * motion, 1f);
            RankBadge.drawTinted(g, Math.max(0, tier), -base / 2f, -base / 2f, base, age, 0, false,
                    UiKit.alpha(0xFF2A2630, fade * suspense));
            g.pose().popMatrix();
            UiKit.fittedText(g, font, "Tu rango es…", cx, cy + 46, width - 24,
                    UiKit.alpha(UiKit.TEXT_DARK, fade * UiKit.ease((age - .9f) / .4f)), true);
        } else {
            if (since >= 0f && !key.equals(revealedKey)) {
                revealedKey = key;
                UiSound.rankUp();
                if (ascent) UiParticles.SHARED.ring(cx, cy, oldColor, 40, 380f, motion);
                UiParticles.SHARED.ring(cx, cy, color, 56, 280f, motion);
                UiParticles.SHARED.ring(cx, cy, 0xFFFFF4DC, 24, 170f, motion);
                UiParticles.SHARED.confetti(cx - 120, cx + 120, cy - 40,
                        new int[] {color, 0xFFFFFFFF, UiKit.mix(color, 0xFFFFFFFF, .45f), UiKit.ACCENT_LIGHT}, 90, motion);
            }
            if (since < .4f && motion > 0f) {
                float phase = since / .4f;
                float light = UiKit.lightPulse(phase, motion) * fade;
                float radius = Math.min(width, height) * (.16f + .37f * UiKit.ease(phase));
                UiKit.glowEllipse(g, cx, cy, radius, radius * .7f, UiKit.alpha(color, .7f * light));
            }
            float pop = motion > 0f ? UiKit.spring(since) : 1f;
            float size = base * (1.25f + .35f * (1f - pop) * motion) * (1f + .02f * (float) Math.sin(age * 2.4f) * motion);
            RankBadge.draw(g, Math.max(0, tier), cx - size / 2f, cy - size / 2f, size, age, 0, true, fade);
            float text = motion > 0f ? UiKit.ease((since - .15f) / .4f) : 1f;
            if (ascent && text > .02f) {
                float slam = motion > 0f ? UiKit.spring(since * 1.3f) : 1f;
                centered(g, "¡ASCENSO!", cx, cy - 74 - Math.round(4 * (1f - text)), width - 24, color, fade * text,
                        2.2f * (1.35f - .35f * slam));
                centered(g, previous.label() + "  →  " + division.label(), cx, cy + 98, width - 24,
                        UiKit.mix(UiKit.TEXT_DARK, color, .35f), fade * text, 1f);
            }
            if (text > .02f) {
                centered(g, division.label().toUpperCase(Locale.ROOT), cx, cy + 50 + Math.round(6 * (1f - text) * motion),
                        width - 24, color, fade * text, 2f);
                RankBadge.pips(g, level, cx, cy + 74, UiKit.alpha(color, fade * text));
                float count = motion > 0f ? UiKit.ease((since - .3f) / 1.1f) : 1f;
                int elo = rating.elo() == null ? 0 : Math.round(rating.elo() * Math.clamp(count, 0f, 1f));
                if (count > 0f && count < 1f && elo != lastCountedElo) UiSound.tick(count);
                lastCountedElo = elo;
                centered(g, elo + " Elo  ·  " + value.detail().split("  ")[0], cx, cy + 86, width - 24,
                        UiKit.TEXT_MUTED, fade * text, 1f);
                if (motion <= 0f || since > 1.6f) {
                    float hint = motion <= 0f ? 1f : UiKit.ease((since - 1.6f) / .4f);
                    String label = menuKey.isUnbound() ? "Abre el menú para ver tus rangos"
                            : menuKey.getTranslatedKeyMessage().getString() + " · Ver rangos y resultado";
                    centered(g, label, cx, cy + (ascent ? 114 : 104), width - 24, UiKit.TEXT_MUTED, fade * hint * .9f, .92f);
                }
            }
        }
        UiParticles.SHARED.renderSparks(g);
        g.pose().popMatrix();
    }

    private String revealedKey;

    private void renderResult(GuiGraphics graphics, Result value, float age, KeyMapping menuKey) {
        float opacity = UiKit.ease(Math.min(age, value.remaining(age)) / .26f);
        if (opacity < .08f) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int center = width / 2;
        int cardWidth = Math.min(278, width - 20);
        if (cardWidth < 90) return;
        int cardHeight = value.summaryHeight() + 17;
        int left = center - cardWidth / 2;
        float motion = UiKit.motion(Minecraft.getInstance());
        float arrival = UiKit.spring(age * 1.45f);
        int top = (height - cardHeight) / 2 + Math.round(14 * motion * (1f - arrival));
        graphics.fillGradient(0, 0, width, height, UiKit.alpha(0x700A0B10, opacity), UiKit.alpha(0xB20A0B10, opacity));
        UiKit.vignette(graphics, width, height, .56f * opacity);
        graphics.pose().pushMatrix();
        float fit = Math.clamp((height - 12) / (float) cardHeight, .1f, 1f);
        UiKit.scaleAround(graphics, center, height / 2f, fit * (1f - .06f * motion * (1f - arrival)));
        UiKit.framed(graphics, left, top, left + cardWidth, top + cardHeight, 10,
                UiKit.alpha(UiKit.mix(UiKit.OUTLINE, value.color(), .3f), opacity),
                UiKit.alpha(UiKit.PANEL_LIGHT, opacity), UiKit.alpha(UiKit.PANEL_SHADE, opacity));
        float progress = motion > 0f ? UiKit.ease((age - .35f) / 1.05f) : 1f;
        renderSummary(graphics, value, center, top, cardWidth, opacity, progress);
        String hint = menuKey.isUnbound() ? "Jugar  /  Último duelo" : menuKey.getTranslatedKeyMessage().getString() + " · Ver resultado";
        centered(graphics, hint, center, top + cardHeight - 14, cardWidth - 24, UiKit.TEXT_MUTED, opacity, .92f);
        UiParticles.SHARED.tick(motion);
        UiParticles.SHARED.renderSparks(graphics);
        graphics.pose().popMatrix();
    }

    public void renderSummary(GuiGraphics graphics, Result value, int center, int top, int width, float opacity, float progress) {
        var rating = value.rating();
        int left = center - width / 2;
        float motion = UiKit.motion(Minecraft.getInstance());
        String key = key(value);
        long now = System.nanoTime();
        if (progress > 0f && !key.equals(celebrated)) {
            celebrated = key;
            celebratedAt = now;
            celebrate(value, left, top, width, motion);
        }
        float since = key.equals(celebrated) ? (now - celebratedAt) / 1_000_000_000f : 0f;
        float pop = motion > 0f && key.equals(celebrated) ? 1f - UiKit.spring(since) : 0f;

        var font = Minecraft.getInstance().font;
        int bandHalf = Math.min(width / 2 - 12, Math.round(UiKit.width(font, value.title()) * .83f) + 34);
        float glow = (.13f + .25f * Math.max(0f, pop)) * opacity;
        UiKit.glowEllipse(graphics, center, top + 17, bandHalf * 1.15f, 15f, UiKit.alpha(value.color(), Math.min(1f, glow * 1.6f)));
        centered(graphics, value.title(), center, top + 13, width - 24, value.color(), opacity, 1.65f * (1f + .35f * pop));
        float detail = motion > 0f ? UiKit.ease((since + .14f) / .35f) : 1f;
        centered(graphics, value.opponent() + "  /  " + value.detail(), center,
                top + 34 + Math.round(4f * motion * (1f - detail)),
                width - 24, UiKit.TEXT_MUTED, opacity * detail, 1f);
        if (rating != null) {
            graphics.fill(left + 13, top + 48, left + width - 13, top + 49, UiKit.alpha(UiKit.OUTLINE, opacity));
            renderRating(graphics, rating, key, center, top, width, opacity, progress);
        }
        if (value.bestCombo() >= 3 || value.flawless()) {
            int y = top + (rating == null ? 49 : 104);
            int half = value.bestCombo() >= 3 && value.flawless() ? Math.min(55, (width - 24) / 4) : 0;
            if (value.bestCombo() >= 3) drawMedal(graphics, "Combo ×" + value.bestCombo(),
                    center - half, y, half > 0 ? half * 2 - 4 : width - 20, value.color(), opacity, since, motion);
            if (value.flawless()) drawMedal(graphics, "Sin daño recibido",
                    center + half, y, half > 0 ? half * 2 - 4 : width - 20, 0xFF9ADDB6, opacity, since - (half > 0 ? .15f : 0f), motion);
        }
    }

    private static void drawMedal(GuiGraphics graphics, String medal, int x, int y, int available,
            int color, float opacity, float age, float motion) {
        float shown = motion > 0f ? UiKit.ease((age - .21f) / .29f) : 1f;
        if (available < 12 || shown <= .08f) return;
        int lift = Math.round(8f * (1f - UiKit.spring(Math.max(0f, age - .21f))) * motion);
        int w = Math.min(available, UiKit.width(Minecraft.getInstance().font, medal) + 16);
        int left = x - w / 2;
        float alpha = opacity * shown;
        UiKit.framed(graphics, left, y - lift, left + w, y + 14 - lift, 5,
                UiKit.alpha(color, .52f * alpha), UiKit.alpha(UiKit.mix(UiKit.WELL, color, .19f), alpha),
                UiKit.alpha(UiKit.PANEL_SHADE, alpha));
        centered(graphics, medal, x, y + 3 - lift, w - 8, color, alpha, 1f);
    }

    private static void celebrate(Result value, int left, int top, int width, float motion) {
        switch (value.title()) {
            case "Victoria" -> {
                UiSound.victory();
                UiParticles.SHARED.confetti(left + 14, left + width - 14, top + 14,
                        new int[] {UiKit.ACCENT_LIGHT, UiKit.ACCENT, 0xFFFFFFFF, 0xFFB3DFBC, 0xFF86AAFF, 0xFFE5A5FF}, 80, motion);
            }
            case "Derrota" -> UiSound.defeat();
            default -> UiSound.neutral();
        }
    }

    private void renderRating(GuiGraphics graphics, RatingChange rating, String key, int center, int top, int width,
            float opacity, float progress) {
        int available = width - 24;
        if (rating.elo() == null) {
            centered(graphics, "Calibración", center, top + 58, available, UiKit.TEXT_DARK, opacity, 1.1f);
            centered(graphics, rating.games() + " / " + rating.calibration() + " partidas", center, top + 77,
                    available, UiKit.TEXT_MUTED, opacity, 1f);
            float played = Math.max(0, rating.games() - 1) + (rating.games() > 0 ? progress : 0f);
            meter(graphics, center, top + 95, available, played / rating.calibration(), UiKit.ACCENT_LIGHT, opacity);
            return;
        }
        int elo = rating.elo();
        float motion = UiKit.motion(Minecraft.getInstance());
        Integer delta = rating.delta();
        if (delta != null) {
            elo -= Math.round(delta * (1f - progress));
            if (progress > 0f && progress < 1f && elo != lastCountedElo) UiSound.tick(progress);
            lastCountedElo = elo;
        }
        renderEloLine(graphics, elo, delta, progress, center, top + 55, available, opacity);
        Division division = rating.after();
        if (division == null) return;
        var before = rating.before();
        boolean changing = !rating.transition().isEmpty();
        boolean showBefore = changing && before != null && progress < 1f
                && division.target() > division.minimum() && before.target() > before.minimum()
                && (division.index() > before.index() ? elo < division.minimum() : elo >= before.minimum());
        if (showBefore) division = before;
        boolean rising = !"Descenso".equals(rating.transition());
        long now = System.nanoTime();
        if (changing && !showBefore && progress > 0f && !key.equals(crossed)) {
            crossed = key;
            crossedAt = now;
            if (rising) {
                UiSound.rankUp();
                UiParticles.SHARED.ring(center, top + 81, division.color(), 40, 170f, motion);
                UiParticles.SHARED.confetti(center - 50, center + 50, top + 76,
                        new int[] {division.color(), 0xFFFFFFFF, UiKit.mix(division.color(), 0xFFFFFFFF, .4f)}, 34, motion);
            } else {
                UiSound.rankDown();
            }
        }
        String caption = changing && !showBefore ? rating.transition() + "  ·  " + division.label() : division.label();
        float ceremony = changing && !showBefore && key.equals(crossed) ? (now - crossedAt) / 1_000_000_000f : 9f;
        float scale = 1f;
        if (rising && ceremony < 1.6f && motion > 0f) {
            float fade = 1f - UiKit.ease(ceremony / 1.6f);
            scale = 1f + .55f * (1f - UiKit.spring(ceremony));
            var font = Minecraft.getInstance().font;
            int half = Math.min(available / 2, Math.round(UiKit.width(font, caption) * scale / 2f) + 10);
            UiKit.round(graphics, center - half, top + 72, center + half, top + 89, 6,
                    UiKit.alpha(division.color(), (.10f + .25f * fade) * opacity));
            int grow = Math.round(26 * UiKit.ease(ceremony / .8f));
            float ringAlpha = Math.max(0f, 1f - ceremony / .8f) * .8f * opacity;
            if (ringAlpha > .02f) {
                UiKit.outline(graphics, center - half - grow, top + 72 - grow / 3, center + half + grow, top + 89 + grow / 3,
                        UiKit.alpha(division.color(), ringAlpha));
            }
        } else if (changing && !showBefore && rising) {
            var font = Minecraft.getInstance().font;
            int half = Math.min(available / 2, UiKit.width(font, caption) / 2 + 10);
            UiKit.round(graphics, center - half, top + 72, center + half, top + 89, 6, UiKit.alpha(division.color(), .10f * opacity));
        } else if (!rising && ceremony < .56f && motion > 0f) {
            float settle = UiKit.ease(ceremony / .56f);
            scale = 1f - .14f * (1f - settle) * motion;
            UiKit.glowEllipse(graphics, center, top + 81, Math.min(70f, available * .45f), 12f,
                    UiKit.alpha(division.color(), .34f * opacity * UiKit.lightPulse(ceremony / .56f, motion)));
        }
        int badgeTier = RankBadge.tierOf(division.label());
        if (badgeTier >= 0) {
            var font = Minecraft.getInstance().font;
            int textWidth = UiKit.width(font, caption);
            float fitted = Math.min(scale, available / (float) Math.max(1, textWidth));
            float badge = 18f * Math.max(1f, scale);
            float bx = center - textWidth * fitted / 2f - 5f - badge;
            if (bx >= center - available / 2f) {
                RankBadge.draw(graphics, badgeTier, bx, top + 80.5f - badge / 2f, badge,
                        System.nanoTime() / 1_000_000_000f, 0, true, opacity);
            }
        }
        centered(graphics, caption, center, top + 77, available, division.color(), opacity, scale);
        if (division.target() > division.minimum()) {
            float fill = (elo - division.minimum()) / (float) (division.target() - division.minimum());
            meter(graphics, center, top + 95, available, fill, division.color(), opacity);
        }
    }

    /** Elo grande y, a su derecha, una cápsula con el cambio (+18 en verde, -14 en rojo) que rebota al terminar. */
    private static void renderEloLine(GuiGraphics graphics, int elo, Integer delta, float progress, int center, int y,
            int available, float opacity) {
        var font = Minecraft.getInstance().font;
        var eloText = UiKit.text(UiKit.score(elo) + " Elo");
        String chip = delta == null ? null : (delta > 0 ? "+" : "") + UiKit.score(delta);
        int chipColor = delta == null ? UiKit.TEXT_DARK : delta < 0 ? 0xFFE5A39C : delta > 0 ? 0xFFB3DFBC : UiKit.TEXT_DARK;
        int chipWidth = chip == null ? 0 : UiKit.width(font, chip) + 12;
        float scale = Math.min(1.5f, Math.max(.5f, (available - chipWidth - 8) / (float) Math.max(1, font.width(eloText))));
        int eloWidth = Math.round(font.width(eloText) * scale);
        int total = eloWidth + (chip == null ? 0 : 7 + chipWidth);
        int x = center - total / 2;
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, y + 4, scale);
        graphics.drawString(font, eloText, x, y, UiKit.alpha(UiKit.TEXT_DARK, opacity), false);
        graphics.pose().popMatrix();
        if (chip == null) return;
        int chipX = x + eloWidth + 7;
        float bounce = progress >= 1f ? 1f : .92f;
        graphics.pose().pushMatrix();
        graphics.pose().translate(0f, 6f * (1f - progress));
        UiKit.scaleAround(graphics, chipX + chipWidth / 2f, y + 4, bounce);
        UiKit.framed(graphics, chipX, y - 3, chipX + chipWidth, y + 11, 5,
                UiKit.alpha(UiKit.mix(UiKit.OUTLINE, chipColor, .6f), opacity),
                UiKit.alpha(UiKit.mix(UiKit.PANEL_LIGHT, chipColor, .22f), opacity),
                UiKit.alpha(UiKit.mix(UiKit.PANEL_SHADE, chipColor, .08f), opacity));
        graphics.drawCenteredString(font, UiKit.text(chip), chipX + chipWidth / 2, y, UiKit.alpha(chipColor, opacity));
        graphics.pose().popMatrix();
    }

    private static void meter(GuiGraphics graphics, int center, int y, int width, float progress, int color, float opacity) {
        int left = center - width / 2;
        UiKit.round(graphics, left, y, left + width, y + 4, 2, UiKit.alpha(UiKit.WELL_EDGE, opacity));
        int filled = Math.round(width * Math.clamp(progress, 0f, 1f));
        UiKit.round(graphics, left, y, left + filled, y + 4, 2, UiKit.alpha(color, opacity));
        if (filled > 3) {
            UiKit.round(graphics, left + filled - 4, y - 2, left + filled + 2, y + 6, 2, UiKit.alpha(color, .30f * opacity));
            graphics.fill(left + filled - 2, y, left + filled, y + 4, UiKit.alpha(0xFFFFFFFF, .75f * opacity));
        }
    }

    private static void centered(GuiGraphics graphics, String label, int x, int y, int width, int color, float opacity, float scale) {
        var font = Minecraft.getInstance().font;
        var text = UiKit.text(label);
        float fitted = Math.min(scale, width / (float) Math.max(1, font.width(text)));
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, y, fitted);
        graphics.drawCenteredString(font, text, x, y, UiKit.alpha(color, opacity));
        graphics.pose().popMatrix();
    }
}
