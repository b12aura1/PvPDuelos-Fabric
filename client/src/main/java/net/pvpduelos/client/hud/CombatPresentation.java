package net.pvpduelos.client.hud;

import com.google.gson.JsonObject;
import java.lang.String;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.pvpduelos.client.menu.TryPvPBridge;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiParticles;
import net.pvpduelos.client.ui.UiSound;

/** HUD de combate y tarjeta de resultado. Solo muestra lo que confirma el servidor; si dejan de llegar datos, caduca. */
public final class CombatPresentation {
    private static final long HIDE_AFTER = 6_000_000_000L;
    private static final String SCORE_SEPARATOR = "  –  ";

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

    public record Result(String id, String title, int color, String opponent, String detail, String score, RatingChange rating,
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
            return bodyHeight() + (bestCombo >= 3 || flawless ? 19 : 0);
        }

        private boolean separateDetails() {
            return !opponent.isBlank() && !detail.isBlank();
        }

        private int scoreSpace() { return score.isBlank() ? 0 : 26; }

        private int bodyHeight() {
            return (rating != null ? 104 : 49) + (separateDetails() ? 13 : 0) + scoreSpace();
        }

        float age() {
            return (System.nanoTime() - received) / 1_000_000_000f;
        }
    }
    private State state;
    private Result result;
    private String finishedId;
    private final UiParticles resultParticles = new UiParticles();
    /** Resultado cuya celebración (sonido, confeti) ya se lanzó, para no repetirla al reabrir la tarjeta. */
    private String celebrated;
    private long celebratedAt;
    private String crossed;
    private long crossedAt;
    private int lastCountedElo = Integer.MIN_VALUE;
    private long spectatorEnteredAt;
    private long spectatorCameraChangedAt;

    private static String key(Result value) {
        return value.id() != null ? value.id() : value.title() + "@" + value.received();
    }

    public boolean active(JsonObject data) {
        if (data.get("v").getAsInt() != 1 || !"active".equals(data.get("type").getAsString())) return false;
        String id = data.get("id").getAsString();
        int revision = data.get("revision").getAsInt();
        if (id.equals(finishedId) || state != null && revision < state.revision()) return false;
        boolean spectator = data.has("spectator") && data.get("spectator").getAsBoolean();
        long now = System.nanoTime();
        String camera = data.has("camera") ? data.get("camera").getAsString() : "";
        if (spectator) {
            if (!observing() || !id.equals(state.id())) {
                spectatorEnteredAt = now;
                spectatorCameraChangedAt = 0L;
            } else if (!camera.equals(state.camera())) {
                spectatorCameraChangedAt = now;
            }
        }
        state = new State(id, revision, data.get("remaining").getAsInt(),
                data.getAsJsonObject("opponent").get("name").getAsString(), spectator,
                camera,
                data.has("teamSize") ? Math.clamp(data.get("teamSize").getAsInt(), 1, 2) : 1, now);
        return true;
    }

    public void finished(JsonObject data) {
        finished(data, false);
    }

    public void finished(JsonObject data, boolean preserveIntro) {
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
        var detail = new StringJoiner("  ·  ");
        if (!mode.isBlank()) detail.add(mode.toUpperCase(Locale.ROOT));
        if (data.has("teamSize") && data.get("teamSize").getAsInt() == 2) detail.add("2 contra 2");
        if (data.has("duration")) detail.add(UiKit.clock(data.get("duration").getAsInt()));
        String score = data.has("score") ? data.get("score").getAsString().strip() : "";
        if (score.matches("\\d{1,3}\\s*[-–:]\\s*\\d{1,3}")) {
            score = score.replaceAll("\\s*[-–:]\\s*", SCORE_SEPARATOR);
        }
        int bestCombo = data.has("bestCombo") ? Math.clamp(data.get("bestCombo").getAsInt(), 0, 10_000) : 0;
        boolean flawless = data.has("flawless") && data.get("flawless").getAsBoolean();
        String opponent = data.get("opponent").getAsString();
        long received = preserveIntro && id == null && showingResult()
                && result.id() == null && result.title().equals(title) && result.opponent().equalsIgnoreCase(opponent)
                ? result.received() : System.nanoTime();
        result = new Result(id, title, color, opponent, detail.toString(), score, RatingChange.read(data), bestCombo, flawless, received);
        finishedId = id;
        state = null;
    }

    public void reset() {
        state = null;
        result = null;
        finishedId = null;
        resultParticles.clear();
    }

    public void clearResult() {
        result = null;
        resultParticles.clear();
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

    public void render(GuiGraphicsExtractor graphics, KeyMapping menuKey) {
        var client = Minecraft.getInstance();
        if (observing() && client.gui.screen() == null) {
            int center = graphics.guiWidth() / 2;
            String label = state.camera().isEmpty() ? "Espectador" : "Siguiendo a " + state.camera();
            String time = UiKit.clock(state.remaining());
            int timeWidth = UiKit.width(client.font, time);
            int timerWidth = Math.max(timeWidth, UiKit.width(client.font, "00:00"));
            int maxWidth = graphics.guiWidth() - 12;
            if (state.teamSize() == 2) {
                String teamLabel = "2 contra 2 · " + label;
                if (UiKit.width(client.font, teamLabel) + timerWidth + 24 <= maxWidth) label = teamLabel;
            }
            int width = Math.min(maxWidth, UiKit.width(client.font, label) + timerWidth + 24);
            if (width >= timerWidth + 22) {
                int left = center - width / 2;
                int right = left + width;
                int timerX = right - timerWidth - 8;
                float motion = UiKit.motion(client);
                float age = (System.nanoTime() - spectatorEnteredAt) / 260_000_000f;
                int y = 27 - Math.round(5f * motion * (1f - UiKit.ease(age)));
                UiKit.well(graphics, left, y, right, y + 18, 5);
                float cameraAge = (System.nanoTime() - spectatorCameraChangedAt) / 410_000_000f;
                float cameraPulse = spectatorCameraChangedAt == 0L ? 0f : UiKit.lightPulse(cameraAge, motion);
                int labelColor = UiKit.mix(UiKit.TEXT_DARK, UiKit.ACCENT_LIGHT, .55f * cameraPulse);
                UiKit.fittedText(graphics, client.font, label, left + 8, y + 4, timerX - left - 14, labelColor, false);
                graphics.fill(timerX - 4, y + 4, timerX - 3, y + 14, UiKit.WELL_EDGE);
                boolean ending = state.remaining() <= 10;
                int timerColor = ending ? 0xFFF3A49B : UiKit.ACCENT_LIGHT;
                UiKit.round(graphics, timerX - 2, y + 2, right - 4, y + 16, 4,
                        UiKit.mix(UiKit.PANEL_SHADE, timerColor, ending ? .22f : .11f));
                graphics.text(client.font, UiKit.text(time), right - 8 - timeWidth, y + 4, timerColor, false);
            }
        } else if (showingResult() && client.gui.screen() == null) {
            if (result.placement()) renderPlacement(graphics, result, result.age(), menuKey);
            else renderResult(graphics, result, result.age(), menuKey);
        }
    }

    private static final float PLACEMENT_LENGTH = 6.5f;

    /**
     * Revelación del rango tras la calibración: partidas que se encienden, insignia girando en silueta, destello,
     * chispas y confeti, y la insignia a color con el nombre del rango, sus marcas y el Elo contando.
     */
    private void renderPlacement(GuiGraphicsExtractor g, Result value, float age, KeyMapping menuKey) {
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
                if (ascent) UiParticles.SHARED.ring(cx, cy, oldColor, 14, 120f, motion);
                UiParticles.SHARED.ring(cx, cy, color, 22, 176f, motion);
                UiParticles.SHARED.fan(cx, cy, UiKit.mix(color, 0xFFFFE1AD, .44f), 22,
                        (float) (-Math.PI / 2), 1.36f, 132f, motion);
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

    private void renderResult(GuiGraphicsExtractor graphics, Result value, float age, KeyMapping menuKey) {
        float motion = UiKit.motion(Minecraft.getInstance());
        float opacity = motion <= 0f ? 1f : UiKit.ease(Math.min(age, value.remaining(age)) / .26f);
        if (opacity < .08f) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int center = width / 2;
        int cardWidth = Math.min(278, width - 20);
        if (cardWidth < 90) return;
        int cardHeight = value.summaryHeight() + 17;
        int left = center - cardWidth / 2;
        int safeTop = 6;
        int safeBottom = height - 28;
        int safeHeight = safeBottom - safeTop;
        if (safeHeight < 28) return;
        int anchor = (safeTop + safeBottom) / 2;
        int top = anchor - cardHeight / 2;
        float fit = Math.min(1f, (safeHeight - 2f) / cardHeight);
        float entrance = UiKit.arrivalOffset(age / .53f, .33f * motion) * motion;
        float scale = fit * (1f - .06f * (fit < 1f ? Math.max(0f, entrance) : entrance));
        float room = Math.max(0f, safeBottom - anchor - (top + cardHeight - anchor) * scale);
        boolean victory = "Victoria".equals(value.title());
        boolean defeat = "Derrota".equals(value.title());
        int atmosphere = victory ? 0xFFB08755 : defeat ? 0xFF753B47 : value.color();
        UiKit.cinemaBackdrop(graphics, width, height, center, anchor, atmosphere, defeat ? .48f : .31f, opacity);
        if (motion > 0f && (victory || defeat)) {
            float light = UiKit.lightPulse(age / .84f, motion) * opacity;
            UiKit.glowEllipse(graphics, center, anchor + (victory ? -25f : 20f),
                    width * .40f, height * .28f, UiKit.alpha(atmosphere, light * (victory ? .30f : .22f)));
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(0f, Math.min(14f, room) * Math.max(0f, entrance));
        UiKit.scaleAround(graphics, center, anchor, scale);
        UiKit.framed(graphics, left, top, left + cardWidth, top + cardHeight, 10,
                UiKit.alpha(UiKit.mix(UiKit.OUTLINE, atmosphere, .54f), opacity),
                UiKit.alpha(UiKit.mix(0xFF161922, atmosphere, .17f), opacity), UiKit.alpha(UiKit.PANEL_SHADE, opacity));
        UiKit.cinematicSweep(graphics, left + 6, top + 4, left + cardWidth - 6, top + cardHeight - 4,
                value.color(), value.title().equals("Derrota") ? -1 : 1, age / .62f, motion * opacity);
        float progress = motion > 0f ? UiKit.ease((age - .35f) / 1.05f) : 1f;
        renderSummary(graphics, value, center, top, cardWidth, opacity, progress);
        String hint;
        if (TryPvPBridge.hasRematchItem(Minecraft.getInstance())) hint = "Usa el objeto de revancha";
        else if (menuKey == null || menuKey.isUnbound()) hint = "Ve a Último duelo en el menú";
        else hint = menuKey.getTranslatedKeyMessage().getString() + " · Abre el menú del mod";
        centered(graphics, hint, center, top + cardHeight - 14, cardWidth - 24, UiKit.TEXT_MUTED, opacity, .92f);
        graphics.pose().popMatrix();
    }

    public void renderSummary(GuiGraphicsExtractor graphics, Result value, int center, int top, int width, float opacity, float progress) {
        if (width < 28) return;
        var rating = value.rating();
        int left = center - width / 2;
        float motion = UiKit.motion(Minecraft.getInstance());
        String key = key(value);
        long now = System.nanoTime();
        resultParticles.tick(motion);
        if (!key.equals(celebrated)) {
            resultParticles.clear();
            celebrated = key;
            celebratedAt = now;
            celebrate(value, left, top, width, motion);
        }
        float since = key.equals(celebrated) ? (now - celebratedAt) / 1_000_000_000f : 0f;
        float pop = motion > 0f && key.equals(celebrated) ? 1f - UiKit.spring(since) : 0f;

        graphics.enableScissor(left + 3, top + 2, left + width - 3, top + value.summaryHeight());
        resultParticles.renderSparks(graphics);
        graphics.disableScissor();
        renderOutcome(graphics, value, center, top, width, opacity, pop);
        if (!value.score().isBlank()) drawFinalScore(graphics, value, center, top + 30, width, opacity, since, motion);
        float detail = motion > 0f ? UiKit.ease((since + .14f) / .35f) : 1f;
        int detailWidth = width - 24;
        String opponent = value.opponent();
        String context = value.detail();
        String detailLabel = opponent.isBlank() ? context : "vs " + opponent;
        int detailsTop = top + value.scoreSpace();
        centered(graphics, detailLabel, center, detailsTop + 34 + Math.round(4f * motion * (1f - detail)),
                detailWidth, UiKit.TEXT_MUTED, opacity * detail, 1f);
        if (value.separateDetails()) {
            centered(graphics, context, center, detailsTop + 47, detailWidth, UiKit.TEXT_DARK, opacity * detail, 1f);
        }
        if (rating != null) {
            int ratingTop = detailsTop + (value.separateDetails() ? 13 : 0);
            graphics.fill(left + 13, ratingTop + 48, left + width - 13, ratingTop + 49, UiKit.alpha(UiKit.OUTLINE, opacity));
            renderRating(graphics, rating, key, center, ratingTop, width, opacity, progress);
        }
        if (value.bestCombo() >= 3 || value.flawless()) {
            int y = top + value.bodyHeight();
            int half = value.bestCombo() >= 3 && value.flawless() ? Math.min(55, (width - 24) / 4) : 0;
            if (value.bestCombo() >= 3) drawMedal(graphics, "Combo ×" + value.bestCombo(),
                    center - half, y, half > 0 ? half * 2 - 4 : width - 20, value.color(), opacity, since, motion);
            if (value.flawless()) drawMedal(graphics, "Sin daño recibido",
                    center + half, y, half > 0 ? half * 2 - 4 : width - 20, 0xFF9ADDB6, opacity, since - (half > 0 ? .15f : 0f), motion);
        }
    }

    public static void renderOutcome(GuiGraphicsExtractor g, Result value, int center, int top,
                                     int width, float opacity, float pop) {
        boolean victory = "Victoria".equals(value.title());
        boolean defeat = "Derrota".equals(value.title());
        int color = value.color();
        int side = Math.min(90, width / 2 - 9);
        if (side >= 51 && (victory || defeat)) {
            UiKit.glowEllipse(g, center, top + 17, side, 21f,
                    UiKit.alpha(color, (.16f + .18f * Math.max(0f, pop)) * opacity));
            int emblem = Math.max(31, side - 16);
            for (int sign = -1; sign <= 1; sign += 2) {
                int x = center + sign * emblem;
                int lift = victory ? -5 : 5;
                int ink = UiKit.alpha(color, .64f * opacity);
                UiKit.line(g, x - sign * 9, top + 17 - lift, x, top + 12, 1, ink);
                UiKit.line(g, x, top + 12, x + sign * 6, top + 17 + lift, 1, ink);
            }
        }
        int budget = side >= 51 && (victory || defeat) ? Math.min(width - 22, (side - 24) * 2) : width - 22;
        String title = victory || defeat ? value.title().toUpperCase(Locale.ROOT) : value.title();
        centered(g, title, center, top + 10, budget, color, opacity, (victory ? 1.82f : 1.68f) + .32f * pop);
    }

    private static void drawFinalScore(GuiGraphicsExtractor g, Result value, int center, int y, int width,
                                       float opacity, float age, float motion) {
        int half = Math.min(61, width / 2 - 8);
        if (half < 16) return;
        float beat = UiKit.lightPulse(age / .54f, motion);
        int border = UiKit.mix(UiKit.OUTLINE, value.color(), .37f + .32f * beat);
        UiKit.framed(g, center - half, y, center + half, y + 23, 6, UiKit.alpha(border, opacity),
                UiKit.alpha(UiKit.mix(0xFF191B22, value.color(), .09f), opacity),
                UiKit.alpha(UiKit.PANEL_SHADE, opacity));
        int divider = value.score().indexOf(SCORE_SEPARATOR);
        if (divider >= 0 && half >= 29) {
            int pocket = half - 8;
            UiKit.roundGradient(g, center - half + 4, y + 3, center - 4, y + 19, 4,
                    UiKit.alpha(0xFF252730, opacity), UiKit.alpha(0xFF111318, opacity));
            UiKit.roundGradient(g, center + 4, y + 3, center + half - 4, y + 19, 4,
                    UiKit.alpha(0xFF252730, opacity), UiKit.alpha(0xFF111318, opacity));
            centered(g, value.score().substring(0, divider), center - half / 2, y + 5,
                    pocket - 3, UiKit.TEXT_DARK, opacity, 1.48f + .12f * beat);
            centered(g, value.score().substring(divider + SCORE_SEPARATOR.length()), center + half / 2, y + 5,
                    pocket - 3, UiKit.TEXT_DARK, opacity, 1.48f + .12f * beat);
            g.fill(center - 3, y + 11, center + 3, y + 12, UiKit.alpha(value.color(), .72f * opacity));
        } else {
            centered(g, value.score(), center, y + 5, 2 * half - 14, UiKit.TEXT_DARK, opacity, 1.55f + .12f * beat);
        }
        UiKit.fadeLine(g, center - half + 9, center + half - 9, y + 20,
                UiKit.alpha(value.color(), (.42f + .34f * beat) * opacity), .26f, .26f);
    }

    private static void drawMedal(GuiGraphicsExtractor graphics, String medal, int x, int y, int available,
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

    private void celebrate(Result value, int left, int top, int width, float motion) {
        switch (value.title()) {
            case "Victoria" -> {
                UiSound.victory();
                if (width > 28) {
                    int color = value.color();
                    int count = Math.clamp(width / 14, 7, 23);
                    resultParticles.confetti(left + width * .18f, left + width * .82f, top + 15,
                            new int[] {color, UiKit.mix(color, UiKit.PANEL_LIGHT, .35f),
                                    UiKit.mix(color, UiKit.TEXT_DARK, .45f)}, count, motion);
                }
            }
            case "Derrota" -> UiSound.defeat();
            default -> UiSound.neutral();
        }
    }

    private void renderRating(GuiGraphicsExtractor graphics, RatingChange rating, String key, int center, int top, int width,
            float opacity, float progress) {
        int available = width - 24;
        if (rating.elo() == null) {
            centered(graphics, "Calibración", center, top + 58, available, UiKit.TEXT_DARK, opacity, 1.1f);
            int games = rating.calibration();
            centered(graphics, rating.games() + " / " + games + " partidas", center, top + 77,
                    available, UiKit.TEXT_MUTED, opacity, 1f);
            float previous = Math.max(0, rating.games() - 1);
            float played = previous + (rating.games() > 0 ? progress : 0f);
            int meterY = top + 95;
            meter(graphics, center, meterY, available, played / games, previous / games, UiKit.ACCENT_LIGHT, opacity);
            if (games <= 10 && available >= games * 5) {
                int left = center - available / 2;
                int divider = UiKit.alpha(UiKit.PANEL_SHADE, .72f * opacity);
                for (int i = 1; i < games; i++) {
                    int x = left + i * available / games;
                    graphics.fill(x, meterY, x + 1, meterY + 4, divider);
                }
            }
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
                UiParticles.SHARED.ring(center, top + 81, division.color(), 18, 138f, motion);
                int spread = Math.min(50, available / 2);
                if (spread >= 6) {
                    UiParticles.SHARED.confetti(center - spread, center + spread, top + 76,
                            new int[] {division.color(), UiKit.ACCENT_LIGHT}, 13, motion);
                }
            } else {
                UiSound.rankDown();
            }
        }
        String caption = changing && !showBefore ? rating.transition() + "  ·  " + division.label() : division.label();
        float ceremony = changing && !showBefore && key.equals(crossed) ? (now - crossedAt) / 1_000_000_000f : 9f;
        float scale = 1f;
        int captionOffset = 0;
        int captionColor = division.color();
        if (rising && ceremony < 1.6f && motion > 0f) {
            float fade = 1f - UiKit.ease(ceremony / 1.6f);
            scale = 1f + .55f * (1f - UiKit.spring(ceremony));
            var font = Minecraft.getInstance().font;
            int half = Math.min(available / 2, Math.round(UiKit.width(font, caption) * scale / 2f) + 10);
            UiKit.round(graphics, center - half, top + 72, center + half, top + 89, 6,
                    UiKit.alpha(division.color(), (.10f + .25f * fade) * opacity));
            float travel = UiKit.ease(ceremony / .8f);
            int horizontalRoom = Math.max(0, width / 2 - half - 4);
            int grow = Math.round(Math.min(26, horizontalRoom) * travel * motion);
            int verticalGrow = Math.round(4f * travel * motion);
            float ringAlpha = Math.max(0f, 1f - ceremony / .8f) * .8f * opacity * motion;
            if (ringAlpha > .02f) {
                UiKit.outline(graphics, center - half - grow, top + 72 - verticalGrow,
                        center + half + grow, top + 89 + verticalGrow, UiKit.alpha(division.color(), ringAlpha));
            }
        } else if (changing && !showBefore && rising) {
            var font = Minecraft.getInstance().font;
            int half = Math.min(available / 2, UiKit.width(font, caption) / 2 + 10);
            UiKit.round(graphics, center - half, top + 72, center + half, top + 89, 6, UiKit.alpha(division.color(), .10f * opacity));
        } else if (!rising && ceremony < .56f && motion > 0f) {
            float settle = UiKit.ease(ceremony / .56f);
            scale = 1f - .14f * (1f - settle) * motion;
            float pulse = UiKit.lightPulse(ceremony / .56f, motion);
            captionOffset = Math.round(4f * pulse);
            int lossColor = 0xFFE5A39C;
            captionColor = UiKit.mix(division.color(), lossColor, .6f * pulse);
            UiKit.glowEllipse(graphics, center, top + 81 + captionOffset, Math.min(70f, available * .45f), 12f,
                    UiKit.alpha(lossColor, .34f * opacity * pulse));
        }
        int badgeTier = RankBadge.tierOf(division.label());
        int captionCenter = center;
        int captionWidth = available;
        if (badgeTier >= 0) {
            var font = Minecraft.getInstance().font;
            int textWidth = UiKit.width(font, caption);
            float badge = 18f * Math.max(1f, scale);
            int reserved = (int) Math.ceil(badge) + 5;
            if (textWidth + reserved <= available) {
                captionWidth -= reserved;
                captionCenter += reserved / 2;
                float fitted = Math.min(scale, captionWidth / (float) Math.max(1, textWidth));
                float bx = captionCenter - textWidth * fitted / 2f - reserved;
                RankBadge.draw(graphics, badgeTier, bx, top + 80.5f + captionOffset - badge / 2f, badge,
                        now / 1_000_000_000f, 0, true, opacity);
            }
        }
        centered(graphics, caption, captionCenter, top + 77 + captionOffset, captionWidth, captionColor, opacity, scale);
        if (division.target() > division.minimum()) {
            float span = division.target() - division.minimum();
            float fill = (elo - division.minimum()) / span;
            float previous = delta == null ? fill : ((long) rating.elo() - delta - division.minimum()) / span;
            meter(graphics, center, top + 95, available, fill, previous, division.color(), opacity);
        }
    }

    /** Elo grande y, a su derecha, una cápsula con el cambio (+18 en verde, -14 en rojo) que se asienta al terminar. */
    private static void renderEloLine(GuiGraphicsExtractor graphics, int elo, Integer delta, float progress, int center, int y,
            int available, float opacity) {
        var font = Minecraft.getInstance().font;
        String eloLabel = UiKit.score(elo) + " Elo";
        var eloText = UiKit.text(eloLabel);
        String chip = delta == null ? null : (delta > 0 ? "+" : "") + UiKit.score(delta);
        int chipColor = delta == null ? UiKit.TEXT_DARK : delta < 0 ? 0xFFE5A39C : delta > 0 ? 0xFFB3DFBC : UiKit.TEXT_DARK;
        int chipWidth = chip == null ? 0 : UiKit.width(font, chip) + 12;
        int gap = chip == null ? 0 : 7;
        int eloBudget = available - chipWidth - gap;
        int measuredElo = Math.max(1, font.width(eloText));
        if (eloBudget < measuredElo * .75f) {
            String compact = chip == null ? eloLabel : eloLabel + " (" + chip + ")";
            centered(graphics, compact, center, y, available, UiKit.TEXT_DARK, opacity, 1f);
            return;
        }
        float scale = Math.min(1.5f, eloBudget / (float) measuredElo);
        int eloWidth = Math.min(eloBudget, Math.round(measuredElo * scale));
        int total = eloWidth + gap + chipWidth;
        int x = center - total / 2;
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, y + 4, scale);
        graphics.text(font, eloText, x, y, UiKit.alpha(UiKit.TEXT_DARK, opacity), false);
        graphics.pose().popMatrix();
        if (chip == null) return;
        int chipX = x + eloWidth + 7;
        float remaining = 1f - Math.clamp(progress, 0f, 1f);
        float settle = remaining * remaining;
        graphics.pose().pushMatrix();
        graphics.pose().translate(0f, 5f * settle);
        UiKit.scaleAround(graphics, chipX + chipWidth / 2f, y + 4, 1f - .08f * settle);
        UiKit.framed(graphics, chipX, y - 3, chipX + chipWidth, y + 11, 5,
                UiKit.alpha(UiKit.mix(UiKit.OUTLINE, chipColor, .6f), opacity),
                UiKit.alpha(UiKit.mix(UiKit.PANEL_LIGHT, chipColor, .22f), opacity),
                UiKit.alpha(UiKit.mix(UiKit.PANEL_SHADE, chipColor, .08f), opacity));
        graphics.centeredText(font, UiKit.text(chip), chipX + chipWidth / 2, y, UiKit.alpha(chipColor, opacity));
        graphics.pose().popMatrix();
    }

    private static void meter(GuiGraphicsExtractor graphics, int center, int y, int width, float progress, float previous,
            int color, float opacity) {
        if (width < 1) return;
        int left = center - width / 2;
        int right = left + width;
        UiKit.round(graphics, left, y, right, y + 4, 2, UiKit.alpha(UiKit.WELL_EDGE, opacity));
        int filled = Math.round(width * Math.clamp(progress, 0f, 1f));
        int end = left + filled;
        int highlight = UiKit.mix(color, UiKit.TEXT_DARK, .28f);
        if (filled > 0) {
            UiKit.roundGradient(graphics, left, y, end, y + 4, 2,
                    UiKit.alpha(highlight, opacity), UiKit.alpha(UiKit.mix(color, UiKit.PANEL_SHADE, .24f), opacity));
        }
        int oldEnd = left + Math.round(width * Math.clamp(previous, 0f, 1f));
        if (oldEnd != end) {
            boolean gained = end > oldEnd;
            int changeColor = gained ? highlight : 0xFFE5A39C;
            UiKit.round(graphics, Math.min(oldEnd, end), y + 1, Math.max(oldEnd, end), y + 3, 1,
                    UiKit.alpha(changeColor, opacity * (gained ? .85f : .52f)));
        }
        if (filled >= 5 && end < right) {
            UiKit.round(graphics, end - 4, y - 1, Math.min(end + 2, right), y + 5, 2,
                    UiKit.alpha(color, .27f * opacity));
            graphics.fill(end - 2, y + 1, end, y + 3, UiKit.alpha(highlight, opacity));
        }
    }

    private static void centered(GuiGraphicsExtractor graphics, String label, int x, int y, int width, int color, float opacity, float scale) {
        var font = Minecraft.getInstance().font;
        var text = UiKit.text(label);
        float fitted = Math.min(scale, width / (float) Math.max(1, font.width(text)));
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, x, y, fitted);
        graphics.centeredText(font, text, x, y, UiKit.alpha(color, opacity));
        graphics.pose().popMatrix();
    }
}
