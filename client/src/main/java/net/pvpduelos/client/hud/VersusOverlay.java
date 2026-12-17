package net.pvpduelos.client.hud;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.pvpduelos.client.ui.ModeEmblem;
import net.pvpduelos.client.ui.Portrait;
import net.pvpduelos.client.ui.RankBadge;
import net.pvpduelos.client.ui.SkinStage;
import net.pvpduelos.client.ui.UiKit;
import net.pvpduelos.client.ui.UiSound;

public final class VersusOverlay {
    private static final float FIGHT_HOLD = .68f;
    private static final float COUNTDOWN_GRACE = 2.25f;
    private static final int RED = 0xFFECA39C;
    private static final int BLUE = 0xFFA2BBF6;

    private final long started = System.nanoTime();
    private final String mode;
    private final ItemStack emblem;
    private final int accent;
    public final String modeId;
    private final String matchId;
    private String opponent;
    private final boolean ranked;
    private final Rating playerRating;
    private final Rating opponentRating;
    private final int seconds;
    private final MatchTransition transition;
    private Teams teams;
    private record TeamPortrait(RemotePlayer player, long retryAt) {}
    private final Map<UUID, TeamPortrait> teamPortraits = new HashMap<>();
    private final Map<Integer, SkinStage> introductions = new HashMap<>();
    private final SkinStage.Stance readyPose;
    private int count;
    private long countChanged = started;
    private long fightStarted;
    private ClientLevel portraitLevel;
    private RemotePlayer localPortrait;
    private RemotePlayer rivalPortrait;
    private long rivalPortraitAt;
    private long nextRivalLookup;

    public record Teams(List<GameProfile> red, List<GameProfile> blue, Presentation presentation) {
        public enum Presentation { COLORS, LOCAL_TEAMS, PARTICIPANTS }

        public Teams(List<GameProfile> red, List<GameProfile> blue) {
            this(red, blue, Presentation.COLORS);
        }

        public static Teams participants(List<GameProfile> players) {
            return new Teams(players, List.of(), Presentation.PARTICIPANTS);
        }

        public static Teams localTeams(List<GameProfile> allies, List<GameProfile> opponents) {
            return new Teams(allies, opponents, Presentation.LOCAL_TEAMS);
        }

        public boolean grouped() {
            return presentation != Presentation.PARTICIPANTS;
        }

        String sideLabel(boolean left, boolean compact) {
            return switch (presentation) {
                case PARTICIPANTS -> "Participantes";
                case LOCAL_TEAMS -> left ? "Tu equipo" : "Rivales";
                case COLORS -> compact ? left ? "Rojo" : "Azul" : left ? "Equipo rojo" : "Equipo azul";
            };
        }
    }

    public boolean awaitingTeams() {
        return preparing() && teams != null && !teams.grouped();
    }

    public void updatePracticeTeams(Teams roster) {
        if (awaitingTeams()) teams = roster;
    }

    public VersusOverlay(String matchId, String modeId, String mode, ItemStack emblem, int accent, String opponent, boolean ranked, int seconds,
            JsonObject playerStats, JsonObject opponentStats) {
        this(matchId, modeId, mode, emblem, accent, opponent, ranked, seconds, playerStats, opponentStats, null);
    }

    public VersusOverlay(String matchId, String modeId, String mode, ItemStack emblem, int accent, int seconds, Teams teams) {
        this(matchId, modeId, mode, emblem, accent, "", false, seconds, null, null, teams);
    }

    public VersusOverlay(String matchId, String modeId, String mode, ItemStack emblem, int accent, String opponent, boolean ranked,
            int seconds, JsonObject playerStats, JsonObject opponentStats, Teams teams) {
        this.matchId = matchId;
        this.modeId = modeId;
        this.mode = mode;
        this.readyPose = SkinStage.stanceForMode(modeId, mode);
        this.emblem = emblem;
        this.accent = accent;
        this.opponent = opponent;
        this.ranked = ranked;
        this.seconds = seconds;
        this.transition = new MatchTransition(modeId, emblem, accent);
        this.teams = teams;
        this.count = seconds;
        this.playerRating = Rating.read(playerStats);
        this.opponentRating = Rating.read(opponentStats);
    }

    public boolean expired() {
        return preparing() ? countdownAge(System.nanoTime()) >= count + COUNTDOWN_GRACE : fightAge() >= FIGHT_HOLD;
    }

    public boolean preparing() {
        return fightStarted == 0;
    }

    public boolean beginFight() {
        if (!preparing() || expired()) return false;
        fightStarted = System.nanoTime();
        return true;
    }

    public String modeId() {
        return modeId;
    }

    public boolean accepts(String id) {
        return id == null || matchId == null || matchId.equals(id);
    }

    public boolean duplicates(String id, String mode, String rival) {
        if (id != null && matchId != null) return matchId.equals(id);
        return modeId.equals(mode) && opponent.equals(rival);
    }

    public void countdown(int value) {
        if (preparing() && value > 0 && value < count) {
            count = value;
            countChanged = System.nanoTime();
        }
    }

    public void identifyOpponent(String name) {
        if (opponent.isEmpty() && teams == null && preparing()) {
            opponent = name;
            nextRivalLookup = 0;
        }
    }

    private String opponentLabel() {
        return opponent.isEmpty() ? "Rival" : opponent;
    }

    public void render(GuiGraphicsExtractor graphics, Minecraft client, JsonObject localStats, int calibrationGames) {
        if (client.player == null || client.level == null) return;
        if (!preparing()) {
            renderFightStart(graphics, client);
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int center = width / 2;
        int gap = Math.clamp(width / 6, 42, 105);
        int portraitWidth = Math.min(216, (width - gap - 24) / 2);
        int stageHeight = Math.min(255, height - 62);
        Rating localRating = playerRating.known() || !ranked ? playerRating : Rating.read(localStats);
        int teamSize = teams == null ? 0 : Math.max(teams.red().size(), teams.blue().size());
        int minimumWidth = teams == null ? 45 : Math.max(104, teamSize * 55 - 6);
        if (portraitWidth < minimumWidth || stageHeight < 72 || teams != null && !teams.grouped()) {
            renderCompact(graphics, client, localRating, calibrationGames);
            return;
        }
        int top = (height - stageHeight) / 2;
        int bottom = top + stageHeight;
        int middle = top + stageHeight / 2;
        float time = (float) elapsed();
        float motion = UiKit.motion(client);
        float elapsedCue = cueElapsed(time, motion);
        float cue = cueDuration(motion);
        float impactAt = cue * MatchTransition.IMPACT;
        int headerStart = height / 2 - 9;
        float headingTravel = cue > 0f ? UiKit.ease(elapsedCue / impactAt) : 1f;
        int settledHeader = top - 28;
        int headerY = settledHeader + Math.round((headerStart - settledHeader) * (1f - headingTravel) * motion);

        float backdrop = UiKit.ease(time / .14f);
        UiKit.cinemaBackdrop(graphics, width, height, center, middle, accent, .78f, backdrop);
        float edgeLight = UiKit.ease(time / .3f) * (1f - UiKit.ease((elapsedCue - impactAt) / .42f)) * motion;
        if (edgeLight > .025f) {
            UiKit.vignette(graphics, width, height, .36f * edgeLight);
            int tint = UiKit.alpha(accent, .18f * edgeLight);
            UiKit.glowEllipse(graphics, center, 0, width * .48f, height * .13f, tint);
            UiKit.glowEllipse(graphics, center, height, width * .48f, height * .13f, tint);
        }
        UiKit.glow(graphics, center, middle, Math.min(width, height) * .55f, UiKit.alpha(accent, .16f * backdrop));
        if (impactAt > 0f && elapsedCue >= 0f) {
            float gather = UiKit.ease(elapsedCue / impactAt);
            float spread = UiKit.ease((elapsedCue - impactAt) / .75f);
            float distance = width * (.39f * (1f - gather) + .23f * spread);
            float weight = .24f * gather * (1f - .52f * spread) * motion;
            for (int side = -1; side <= 1; side += 2) {
                UiKit.glowEllipse(graphics, center + side * distance, middle - side * height * .13f,
                        width * (.24f + .17f * spread), height * .34f, UiKit.alpha(accent, weight));
            }
        }
        if (elapsedCue < 0f) {
            float shown = UiKit.ease(time / .10f) * (1f - UiKit.ease((elapsedCue + .085f) / .085f));
            if (shown > .08f) {
                int y = headerY - 16 + Math.round(6f * (1f - shown) * motion);
                UiKit.fittedText(graphics, client.font, "Partida encontrada", center, y, width - 24,
                        UiKit.alpha(UiKit.TEXT_DARK, shown), true);
            }
            if (backdrop > .3f) renderModeHeader(graphics, client, center, headerY, width - 24);
            renderCountdown(graphics, client, center, bottom + 8, width - 24, 0f);
            return;
        }

        renderTransition(graphics, elapsedCue, cue, motion);
        if (elapsedCue >= impactAt) {
            float stageTime = elapsedCue - impactAt;
            graphics.pose().pushMatrix();
            float approach = UiKit.arrivalOffset(stageTime / .55f, .32f * motion);
            float push = 1f + (.021f * UiKit.ease(stageTime / 2.4f) - .17f * approach) * motion;
            // El golpe y la entrada comparten el instante de impacto, incluso si se pierde un fotograma.
            if (stageTime < .32f && motion > 0f) {
                float recoil = UiKit.arrivalOffset(stageTime / .32f, .4f) * motion;
                graphics.pose().translate(transition.recoilX() * recoil, transition.recoilY() * recoil);
            }
            UiKit.scaleAround(graphics, center, middle, push);
            playImpact(width, height, stageTime, motion);
            int xLeft = center - gap / 2 - portraitWidth;
            int xRight = center + gap / 2;
            UiKit.cinematicSweep(graphics, xLeft, top + 2, xRight + portraitWidth, bottom - 2, accent, 1,
                    stageTime / .54f, motion * .80f);
            float sweepDuration = Math.clamp(seconds * .32f, .16f, .51f);
            float rivalTime = stageTime - Math.min(.085f, sweepDuration * .20f) * motion;
            float reveal = motion > 0f ? UiKit.settle(stageTime / sweepDuration) : 1f;
            float rightTurn = motion > 0f ? UiKit.settle(rivalTime / sweepDuration) : 1f;
            float travel = Math.min(70, width / 6) * motion;
            int leftSlide = Math.round(travel * UiKit.arrivalOffset(stageTime / sweepDuration, .44f * motion));
            int rightSlide = Math.round(travel * UiKit.arrivalOffset(rivalTime / sweepDuration, .44f * motion));
            int verticalTravel = switch (modeId) {
                case "mace", "axe" -> 18;
                case "uhc" -> 14;
                case "spear" -> 4;
                default -> 9;
            };
            int leftDrop = Math.round(verticalTravel * motion * (1f - reveal));
            int rightDrop = Math.round(verticalTravel * motion * (1f - rightTurn));
            if ("sword".equals(modeId)) rightDrop = -rightDrop;
            if (teams == null) {
                resolvePortraits(client);
                copyEquipment(localPortrait, client.player);
                if (rivalPortrait != null) {
                    copyEquipment(rivalPortrait, client.level.getPlayerByUUID(rivalPortrait.getGameProfile().id()));
                }
                fighter(graphics, client, xLeft - leftSlide, top + leftDrop, portraitWidth, stageHeight,
                        client.player.getGameProfile().name(), localPortrait, localRating, calibrationGames, 0, true, reveal, motion);
                fighter(graphics, client, xRight + rightSlide, top + rightDrop, portraitWidth, stageHeight,
                        opponentLabel(), rivalPortrait, opponentRating, calibrationGames, 0, false, rightTurn, motion);
            } else {
                teamFighters(graphics, client, teams.red(), xLeft - leftSlide, top + leftDrop, portraitWidth, stageHeight, true, reveal, motion);
                teamFighters(graphics, client, teams.blue(), xRight + rightSlide, top + rightDrop, portraitWidth, stageHeight, false, rightTurn, motion);
            }

            graphics.fill(xLeft, top - 5, xRight + portraitWidth, top - 4, UiKit.alpha(UiKit.WELL_EDGE, reveal));
            int shine = xLeft + Math.round((xRight + portraitWidth - xLeft) * reveal);
            graphics.fill(Math.max(xLeft, shine - 26), top - 5, shine, top - 4, UiKit.alpha(accent, 1f - reveal));

            float mark = motion > 0f ? UiKit.ease((stageTime - .08f) / .34f) : 1f;
            if (mark > .08f) {
                graphics.pose().pushMatrix();
                float kick = motion > 0f ? UiKit.spring(Math.max(0f, stageTime - .08f)) : 1f;
                UiKit.scaleAround(graphics, center, middle, 2.24f + 1.28f * (kick - 1f) * motion);
                graphics.centeredText(client.font, UiKit.text("VS"), center, middle - 5,
                        UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, accent, .45f), mark));
                graphics.pose().popMatrix();
            }
            graphics.pose().popMatrix();
        }

        transition.renderParticles(graphics, motion);
        graphics.nextStratum();
        renderModeHeader(graphics, client, center, headerY, width - 24);
        renderCountdown(graphics, client, center, bottom + 8, width - 24, motion);
    }

    private boolean clashed;

    private void playImpact(int width, int height, float age, float motion) {
        if (clashed) return;
        clashed = true;
        if (age >= .28f) return;
        UiSound.clash(transition.impactPitch(), motion);
        transition.emitImpact(width, height, motion);
    }

    private float cueElapsed(float time, float motion) {
        return time - Math.min(.20f, seconds * .13f) * motion;
    }

    private float cueDuration(float motion) {
        return motion > 0f ? Math.min(1.12f, seconds * .45f) * (.53f + .47f * motion) : 0f;
    }

    private void renderTransition(GuiGraphicsExtractor graphics, float elapsedCue, float cue, float motion) {
        if (cue <= 0f || elapsedCue < 0f || elapsedCue >= cue) return;
        graphics.nextStratum();
        transition.render(graphics, elapsedCue / cue, motion);
        graphics.nextStratum();
    }

    private void teamFighters(GuiGraphicsExtractor graphics, Minecraft client, List<GameProfile> side, int x, int y,
            int width, int height, boolean red, float reveal, float motion) {
        if (reveal <= 0f && motion >= 1f) return;
        int color = teamColor(red);
        UiKit.fittedText(graphics, client.font, teams.sideLabel(red, false), x + width / 2, y + 1, width - 10,
                UiKit.alpha(color, 1f - (1f - reveal) * motion), true);
        int count = side.size();
        int columns = Math.max(2, count);
        int card = (width - 6 * (columns - 1)) / columns;
        for (int index = 0; index < count; index++) {
            GameProfile profile = side.get(index);
            int offset = index * (card + 6);
            int position = count == 1 ? x + (width - card) / 2
                    : red ? x + width - card - offset : x + offset;
            float delay = .10f * Math.min(index, 3) * motion;
            float turn = Math.clamp((reveal - delay) / (1f - delay), 0f, 1f);
            int entryOffset = Math.round(7f * (1f - turn) * motion);
            position += red ? -entryOffset : entryOffset;
            var portrait = teamPortrait(client, profile);
            copyEquipment(portrait, client.level.getPlayerByUUID(portrait.getGameProfile().id()));
            fighter(graphics, client, position, y + 16, card, height - 16, profile.name(),
                    portrait, Rating.UNKNOWN, 0, color, red, turn, motion);
        }
    }

    private RemotePlayer teamPortrait(Minecraft client, GameProfile profile) {
        if (portraitLevel != client.level) {
            portraitLevel = client.level;
            teamPortraits.clear();
        }
        long now = System.nanoTime();
        TeamPortrait cached = teamPortraits.get(profile.id());
        if (cached != null && now < cached.retryAt()) return cached.player();
        var connection = client.getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(profile.name());
        GameProfile current = info == null ? profile : info.getProfile();
        RemotePlayer portrait = cached != null && cached.player().getGameProfile().equals(current)
                ? cached.player() : new Portrait(client.level, current);
        teamPortraits.put(profile.id(), new TeamPortrait(portrait, info == null ? now + 350_000_000L : Long.MAX_VALUE));
        return portrait;
    }

    private void renderCompact(GuiGraphicsExtractor graphics, Minecraft client, Rating localRating, int calibrationGames) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int center = width / 2;
        var font = client.font;
        UiKit.cinemaBackdrop(graphics, width, height, center, height * .5f, accent, .84f, 1f);
        float motion = UiKit.motion(client);
        if (motion > 0f) {
            float light = UiKit.lightPulse((float) elapsed() / .9f, motion);
            UiKit.glowEllipse(graphics, center, height / 2f, width * .46f, height * .44f,
                    UiKit.alpha(accent, .32f * light));
        }
        String playerName = client.player.getGameProfile().name();
        if (width < 92 || height < 82) {
            int y = Math.max(1, height / 2 - 18);
            if (height >= 23) {
                String label = matchLabel();
                if (UiKit.width(font, label) > width - 8) label = mode;
                UiKit.fittedText(graphics, font, label, center, y, width - 8, UiKit.ACCENT_LIGHT, true);
            }
            if (height >= 32 && teams != null && !teams.grouped()) {
                UiKit.fittedText(graphics, font, "Participantes", center, y + 10, width - 8, UiKit.TEXT_DARK, true);
            } else if (height >= 32) {
                int versusWidth = UiKit.width(font, "VS");
                int sideWidth = Math.max(0, (width - versusWidth - 16) / 2);
                if (sideWidth >= 8) {
                    UiKit.fittedText(graphics, font, teams == null ? playerName : teams.sideLabel(true, true),
                            4 + sideWidth / 2, y + 10, sideWidth, UiKit.TEXT_DARK, true);
                    UiKit.fittedText(graphics, font, teams == null ? opponentLabel() : teams.sideLabel(false, true),
                            width - 4 - sideWidth / 2, y + 10, sideWidth, UiKit.TEXT_DARK, true);
                }
                UiKit.fittedText(graphics, font, "VS", center, y + 10, width - 8, UiKit.ACCENT_LIGHT, true);
            }
            renderCountdown(graphics, client, center, Math.min(y + 21, Math.max(1, height - 10)), width - 8, 0f);
            return;
        }
        int available = Math.min(348, width - 12);
        int gap = Math.max(24, available / 9);
        int card = (available - gap) / 2;
        int top = (height - 82) / 2;
        float time = (float) elapsed();
        float cue = cueDuration(motion);
        float phase = cueElapsed(time, motion);
        float portraitsAt = cue * MatchTransition.IMPACT;
        if (cue > 0f && phase < portraitsAt) {
            renderTransition(graphics, phase, cue, motion);
            UiKit.fittedText(graphics, font, matchLabel(), center, top + 3, available, UiKit.ACCENT_LIGHT, true);
            renderCountdown(graphics, client, center, top + 67, available, motion);
            return;
        }
        renderTransition(graphics, phase, cue, motion);
        float entrance = cue <= 0f ? time : phase - portraitsAt;
        playImpact(width, height, entrance, motion);
        UiKit.cinematicSweep(graphics, center - available / 2, top + 14, center + available / 2,
                top + 63, accent, 1, entrance / .48f, motion * .64f);
        float leftOffset = UiKit.arrivalOffset(entrance / .29f, .3f * motion) * motion;
        float rightOffset = UiKit.arrivalOffset((entrance - .07f * motion) / .29f, .3f * motion) * motion;
        int leftX = center - gap / 2 - card - Math.round(6f * leftOffset);
        int rightX = center + gap / 2 + Math.round(6f * rightOffset);
        UiKit.fittedText(graphics, font, matchLabel(), center, top + 3, available, UiKit.TEXT_DARK, true);
        if (teams == null) {
            resolvePortraits(client);
            compactFighter(graphics, client, leftX, top + 16, card, playerName,
                    localPortrait, localRating, calibrationGames);
            compactFighter(graphics, client, rightX, top + 16, card, opponentLabel(),
                    rivalPortrait, opponentRating, calibrationGames);
        } else if (teams.grouped()) {
            compactTeam(graphics, client, teams.red(), leftX, top + 16, card, true);
            compactTeam(graphics, client, teams.blue(), rightX, top + 16, card, false);
        } else {
            compactTeam(graphics, client, teams.red(), center - available / 2, top + 16, available, true);
        }
        if (teams == null || teams.grouped()) {
            UiKit.fittedText(graphics, font, "VS", center, top + 35, gap - 4, UiKit.mix(UiKit.TEXT_DARK, accent, .45f), true);
        }
        transition.renderParticles(graphics, motion);
        graphics.nextStratum();
        renderCountdown(graphics, client, center, top + 67, available, motion);
    }

    private void compactTeam(GuiGraphicsExtractor graphics, Minecraft client, List<GameProfile> side, int x, int y, int width, boolean red) {
        int color = teamColor(red);
        UiKit.framed(graphics, x, y, x + width, y + 48, 7, UiKit.mix(UiKit.OUTLINE, color, .3f),
                UiKit.mix(UiKit.PANEL_LIGHT, color, .16f), UiKit.PANEL_SHADE);
        UiKit.fittedText(graphics, client.font, teams.sideLabel(red, true), x + width / 2, y + 4, width - 7, color, true);
        int innerWidth = width - 6;
        int count = Math.min(side.size(), Math.max(1, innerWidth / 26));
        boolean overflow = count < side.size() && count > 1;
        int shown = overflow ? count - 1 : count;
        for (int index = 0; index < count; index++) {
            int start = x + 3 + innerWidth * index / count;
            int end = x + 3 + innerWidth * (index + 1) / count;
            int slot = end - start;
            if (slot < 6) continue;
            int center = start + slot / 2;
            if (overflow && index == shown) {
                UiKit.fittedText(graphics, client.font, "+" + (side.size() - shown), center, y + 22,
                        slot - 2, color, true);
                continue;
            }
            int size = Math.min(17, slot - 3);
            GameProfile profile = side.get(index);
            var portrait = teamPortrait(client, profile);
            PlayerFaceExtractor.extractRenderState(graphics, portrait.getSkin(), center - size / 2, y + 15 + (17 - size) / 2, size);
            UiKit.fittedText(graphics, client.font, profile.name(), center, y + 34, slot - 2, UiKit.TEXT_DARK, true);
        }
    }

    private int teamColor(boolean left) {
        return switch (teams.presentation()) {
            case COLORS -> left ? RED : BLUE;
            case LOCAL_TEAMS -> left ? 0xFF97DCC0 : RED;
            case PARTICIPANTS -> UiKit.TEXT_MUTED;
        };
    }

    private void compactFighter(GuiGraphicsExtractor graphics, Minecraft client, int x, int y, int width, String name,
            RemotePlayer portrait, Rating rating, int calibrationGames) {
        int center = x + width / 2;
        boolean showRating = rating.known() || (ranked && teams == null);
        int accent = rating.calibrated() ? rating.color() : UiKit.TEXT_MUTED;
        UiKit.framed(graphics, x, y, x + width, y + 48, 7,
                UiKit.mix(UiKit.OUTLINE, accent, .24f), UiKit.PANEL_LIGHT, UiKit.PANEL_SHADE);
        int faceY = y + (showRating ? 13 : 7);
        if (portrait != null) {
            float appear = portraitArrival(portrait, UiKit.motion(client));
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, center, faceY + 7, 1f - .16f * appear);
            PlayerFaceExtractor.extractRenderState(graphics, portrait.getSkin(), center - 7, faceY, 14);
            graphics.pose().popMatrix();
        } else portraitLoading(graphics, client, center, faceY + 7, width - 8, false, accent, UiKit.motion(client));
        UiKit.fittedText(graphics, client.font, name, center, y + (showRating ? 29 : 26), width - 7, UiKit.TEXT_DARK, true);
        if (showRating) {
            String rank = rating.label(calibrationGames);
            int chipWidth = Math.min(width - 6, UiKit.width(client.font, rank) + 8);
            int chipX = center - chipWidth / 2;
            UiKit.framed(graphics, chipX, y + 2, chipX + chipWidth, y + 13, 4,
                    UiKit.mix(UiKit.WELL_EDGE, accent, .42f),
                    UiKit.mix(UiKit.WELL, accent, .15f), UiKit.PANEL_SHADE);
            UiKit.fittedText(graphics, client.font, rank, center, y + 3, chipWidth - 4,
                    UiKit.mix(UiKit.TEXT_DARK, accent, .68f), true);
            if (!rating.eloLabel().isEmpty()) {
                UiKit.fittedText(graphics, client.font, rating.eloLabel(), center, y + 38, width - 7, UiKit.TEXT_MUTED, true);
            }
        }
    }

    private String matchLabel() {
        if (teams != null && teams.grouped()) {
            return mode + "  /  " + teams.red().size() + " contra " + teams.blue().size();
        }
        return mode + (ranked ? "  /  Ranked" : "  /  Unranked");
    }

    private void renderModeHeader(GuiGraphicsExtractor graphics, Minecraft client, int center, int y, int available) {
        String label = matchLabel();
        if (UiKit.width(client.font, label) > available - 16) label = mode;
        int labelWidth = UiKit.width(client.font, label);
        boolean showEmblem = labelWidth <= available - 31;
        int size = Math.min(available, labelWidth + (showEmblem ? 36 : 16));
        int left = center - size / 2;
        UiKit.framed(graphics, left, y, left + size, y + 20, 7,
                UiKit.mix(UiKit.OUTLINE, accent, .41f), UiKit.mix(UiKit.PANEL_LIGHT, accent, .12f), UiKit.PANEL_SHADE);
        if (!showEmblem) {
            UiKit.fittedText(graphics, client.font, label, center, y + 6, size - 12, UiKit.TEXT_DARK, true);
            return;
        }
        if (ModeEmblem.has(modeId)) {
            ModeEmblem.draw(graphics, modeId, left + 4, y + 3, 14);
        } else {
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, left + 13, y + 10, .82f);
            graphics.item(emblem, left + 5, y + 2);
            graphics.pose().popMatrix();
        }
        UiKit.fittedText(graphics, client.font, label, left + 24, y + 6, size - 31, UiKit.TEXT_DARK, false);
    }

    private void renderCountdown(GuiGraphicsExtractor graphics, Minecraft client, int center, int y, int available, float motion) {
        float countAge = countdownAge(System.nanoTime());
        boolean waiting = countAge >= 1.25f;
        String countdownLabel = waiting ? "Esperando al servidor…" : Integer.toString(count);
        if (waiting && UiKit.width(client.font, countdownLabel) > available) countdownLabel = "Esperando…";
        float beat = waiting ? 1f : UiKit.spring(countAge * 2.4f);
        float pulse = waiting ? 0f : UiKit.lightPulse(countAge / .48f, motion);
        if (pulse > 0f) {
            UiKit.glowEllipse(graphics, center, y + 5, 23f, 12f, UiKit.alpha(accent, pulse * .45f));
        }
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, center, y + 5, 1f + .22f * (1f - beat) * motion);
        UiKit.fittedText(graphics, client.font, countdownLabel, center, y, available,
                waiting ? UiKit.TEXT_MUTED : UiKit.TEXT_DARK, true);
        graphics.pose().popMatrix();
        if (y + 14 > graphics.guiHeight() || available < 2) return;
        int trackWidth = Math.min(112, available);
        int track = center - trackWidth / 2;
        UiKit.round(graphics, track, y + 12, track + trackWidth, y + 14, 1, UiKit.WELL_EDGE);
        if (waiting) {
            float phase = ((countAge - 1.25f) % 1.4f) / 1.4f;
            float signal = .25f + .55f * UiKit.lightPulse(phase, motion);
            UiKit.fadeLine(graphics, track, track + trackWidth, y + 12, UiKit.alpha(accent, signal), .3f, .3f);
            return;
        }
        float confirmedStep = count - Math.clamp(countAge, 0f, 1f);
        int progress = Math.round(trackWidth * Math.clamp(confirmedStep / seconds, 0f, 1f));
        UiKit.roundGradient(graphics, track, y + 12, track + progress, y + 14, 1,
                UiKit.mix(accent, UiKit.TEXT_DARK, .26f), UiKit.mix(accent, UiKit.PANEL, .19f));
        if (progress > 0 && pulse > 0f) {
            UiKit.glowEllipse(graphics, track + progress, y + 13, 9f, 4f, UiKit.alpha(accent, pulse * .68f));
        }
    }

    private float countdownAge(long now) {
        return (now - countChanged) / 1_000_000_000f;
    }

    private void resolvePortraits(Minecraft client) {
        if (portraitLevel != client.level) {
            portraitLevel = client.level;
            localPortrait = new Portrait(portraitLevel, client.player.getGameProfile());
            rivalPortrait = null;
            nextRivalLookup = 0;
        }
        long now = System.nanoTime();
        if (opponent.isEmpty() || rivalPortrait != null || nextRivalLookup != 0 && now < nextRivalLookup) return;
        nextRivalLookup = now + 75_000_000L;
        if (client.getConnection() != null) {
            var info = client.getConnection().getPlayerInfo(opponent);
            if (info != null) {
                rivalPortrait = new Portrait(portraitLevel, info.getProfile());
                rivalPortraitAt = now;
                return;
            }
        }
        for (var player : portraitLevel.players()) {
            if (player.getGameProfile().name().equalsIgnoreCase(opponent)) {
                rivalPortrait = new Portrait(portraitLevel, player.getGameProfile());
                rivalPortraitAt = now;
                return;
            }
        }
    }

    private float portraitArrival(RemotePlayer portrait, float motion) {
        if (portrait != rivalPortrait || motion <= 0f) return 0f;
        float age = (System.nanoTime() - rivalPortraitAt) / 220_000_000f;
        return (1f - UiKit.ease(age)) * motion;
    }

    private static final EquipmentSlot[] PORTRAIT_EQUIPMENT = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static void copyEquipment(RemotePlayer model, Player player) {
        if (!(model instanceof Portrait portrait) || player == null) return;
        for (EquipmentSlot slot : PORTRAIT_EQUIPMENT) portrait.equip(slot, player.getItemBySlot(slot));
    }

    private void renderFightStart(GuiGraphicsExtractor graphics, Minecraft client) {
        float age = fightAge();
        float opacity = 1f - UiKit.ease((age - .28f) / (FIGHT_HOLD - .28f));
        if (opacity < .08f) return;
        float motion = UiKit.motion(client);
        int width = graphics.guiWidth();
        int center = width / 2;
        int height = graphics.guiHeight();
        int y = height >= 232 ? height / 3 : Math.min(height - 11, height / 2 + 21);
        float release = (1f - UiKit.ease(age / .20f)) * motion;
        if (release > .015f) {
            float openingOpacity = UiKit.ease(((float) elapsed() - age) / .14f);
            float backdrop = openingOpacity * release;
            graphics.fillGradient(0, 0, width, height,
                    tinted(0x14151C, .95f * backdrop), tinted(0x08090B, backdrop));
            UiKit.vignette(graphics, width, height, .72f * release);
            UiKit.glowEllipse(graphics, center, y, width * (.26f + .20f * (1f - release)), 28f,
                    UiKit.alpha(accent, .24f * release));
        }
        String title = "¡A luchar!";
        int titleWidth = UiKit.width(client.font, title);
        int emblemSpace = center - 3 >= (titleWidth + 17) / 2 + 12 ? 17 : 0;
        int half = Math.min(center - 3, (titleWidth + emblemSpace) / 2 + 12);
        if (half < 6 || height < 22) return;
        float pulse = UiKit.lightPulse(age / .55f, motion);
        if (pulse > 0f) {
            float span = half + UiKit.ease(age / .45f) * 70f;
            UiKit.glowEllipse(graphics, center, y, span, 21f, UiKit.alpha(accent, pulse * .58f));
        }
        int spread = Math.round(UiKit.ease(age / .32f) * 35 * motion);
        int reach = Math.min(18, center - half - spread - 5);
        if (reach > 0 && motion > 0f) {
            int left = center - half - spread - 4;
            int right = center + half + spread + 4;
            int light = UiKit.alpha(UiKit.mix(UiKit.ACCENT_LIGHT, accent, .45f), opacity * .65f);
            UiKit.fadeLine(graphics, left - reach, left, y, light, .80f, .20f);
            UiKit.fadeLine(graphics, right, right + reach, y, light, .20f, .80f);
        }
        graphics.pose().pushMatrix();
        float requestedScale = 1f + .18f * (1f - UiKit.spring(age * 2f)) * motion;
        float horizontalLimit = (center - 2f) / half;
        float verticalLimit = (Math.min(y, height - y) - 1f) / 10f;
        UiKit.scaleAround(graphics, center, y, Math.min(requestedScale, Math.min(horizontalLimit, verticalLimit)));
        UiKit.framed(graphics, center - half, y - 10, center + half, y + 10, 7,
                UiKit.alpha(UiKit.mix(UiKit.ACCENT_EDGE, accent, .65f), opacity * .65f),
                UiKit.alpha(UiKit.PANEL_LIGHT, opacity * .94f),
                UiKit.alpha(UiKit.PANEL_SHADE, opacity * .94f));
        if (emblemSpace > 0) {
            int emblemX = center - (titleWidth + emblemSpace) / 2;
            ModeEmblem.draw(graphics, modeId, emblemX, y - 6, 12f, opacity);
        }
        int titleColor = UiKit.mix(UiKit.TEXT_DARK, accent, .32f);
        UiKit.fittedText(graphics, client.font, title, center + emblemSpace / 2, y - 4, half * 2 - 6 - emblemSpace,
                UiKit.alpha(titleColor, opacity), true);
        graphics.pose().popMatrix();
    }

    private float fightAge() {
        return (System.nanoTime() - fightStarted) / 1_000_000_000f;
    }

    private void fighter(GuiGraphicsExtractor graphics, Minecraft client, int x, int y, int width, int height,
            String name, RemotePlayer portrait, Rating rating, int need, int teamColor, boolean left, float reveal, float motion) {
        var font = client.font;
        int right = x + width;
        int bottom = y + height;
        int center = (x + right) / 2;
        float opening = 1f - (1f - reveal) * motion;
        int exposed = Math.round((width + 8) * opening);
        if (exposed == 0) return;
        boolean clipped = opening < 1f;
        if (clipped) {
            int edge = left ? right + 4 : x - 4;
            graphics.enableScissor(left ? edge - exposed : edge, y - 5,
                    left ? edge : edge + exposed, bottom + 5);
        }
        boolean showRating = rating.known() || (ranked && teams == null);
        boolean compact = height < 110;
        int inset = compact ? 5 : 8;
        int footer = bottom - (showRating ? (compact ? 25 : 33) : 22);
        int portraitTop = y + (showRating ? (compact ? 18 : 35) : inset);
        int color = teamColor != 0 ? teamColor : rating.calibrated() ? rating.color() : UiKit.TEXT_MUTED;
        int border = UiKit.mix(UiKit.OUTLINE, color, teamColor != 0 || rating.calibrated() ? .27f : .1f);
        UiKit.shadow(graphics, x, y, right, bottom, 11);
        UiKit.framed(graphics, x, y, right, bottom, 11, border,
                UiKit.mix(UiKit.PANEL_LIGHT, color, .08f), UiKit.PANEL_SHADE);
        UiKit.roundGradient(graphics, x + inset, portraitTop, right - inset, footer - 1, 8,
                UiKit.mix(0xFF191A20, color, .13f), 0xFF0B0C0F);
        UiKit.glow(graphics, center, (portraitTop + footer) / 2f + 10, Math.min(width, footer - portraitTop) * .55f,
                UiKit.alpha(color, .18f * reveal));
        int frameY = portraitTop + Math.max(1, (footer - portraitTop) * 3 / 4);
        UiKit.fadeLine(graphics, x + inset * 2, right - inset * 2, frameY,
                UiKit.alpha(color, .27f * reveal), .42f, .42f);
        if (portrait != null) {
            float remainingTurn = (1f - reveal) * motion;
            int portraitWidth = width - 2 * inset;
            int portraitHeight = footer - portraitTop - 1;
            int size = Math.min(76, Math.min(portraitHeight / 2, portraitWidth * 3 / 4));
            float arrive = portraitArrival(portrait, motion);
            int portraitScale = Math.max(1, Math.round(size * (1f - .14f * remainingTurn) * (1f - .12f * arrive)));
            int side = left ? 1 : -1;
            float lookX = center + side * (24f - 54f * remainingTurn);
            float lookY = (portraitTop + footer) * .5f + 13f * remainingTurn;
            // Misma orientación que InventoryScreen (atan · 20), pero respetando la cámara y el temblor del VS.
            float turnX = (float) Math.atan((center - lookX) / 40f) * 20f;
            float turnY = (float) Math.atan(((portraitTop + footer - 1) / 2f - lookY) / 40f) * 20f;
            SkinStage stage = introductions.get(portrait.getId());
            if (stage == null && reveal > .36f && motion > 0f) {
                stage = new SkinStage();
                // Cada retrato entra con su propio reloj, incluso cuando la skin llega tarde.
                var entry = switch (readyPose) {
                    case AXE, BLOCK -> SkinStage.Stance.BLOCK;
                    case AIM, SWORD, SHOVE -> readyPose;
                    default -> SkinStage.Stance.GUARD;
                };
                stage.perform(entry, motion);
                introductions.put(portrait.getId(), stage);
            }
            var gesture = stage == null ? null : stage.act(motion);
            SkinStage.render(graphics, x + inset, portraitTop, right - inset, footer - 1, portraitScale, 0.0625f, portrait,
                    turnX, turnX / 28f, -turnY / 18f, gesture == null ? readyPose : stage.act, (float) elapsed(), gesture);
        } else {
            portraitLoading(graphics, client, center, (portraitTop + footer) / 2,
                    width - 2 * inset, footer - portraitTop >= 46, color, motion);
        }
        graphics.fill(x + inset, footer, right - inset, footer + 1, border);
        drawFitted(graphics, client, name, center, footer + (compact ? 4 : 6), width - 2 * inset,
                teamColor == 0 ? UiKit.TEXT_DARK : UiKit.mix(UiKit.TEXT_DARK, teamColor, .42f));
        if (showRating) {
            int badgeY = y + (compact ? 3 : 7);
            String rank = rating.label(need);
            int tier = rating.calibrated() ? RankBadge.tierOf(rank) : -1;
            int room = width - 2 * inset;
            int icon = tier >= 0 && room >= (compact ? 34 : 44) ? (compact ? 11 : 19) : 0;
            int badgeWidth = Math.min(room, UiKit.width(font, rank) + 16 + (icon > 0 ? icon + 3 : 0));
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, center, badgeY + 7, 1f - .11f * (1f - reveal) * motion);
            int badgeX = center - badgeWidth / 2;
            int badgeHeight = compact ? 13 : 22;
            UiKit.framed(graphics, badgeX, badgeY, badgeX + badgeWidth, badgeY + badgeHeight, 6,
                    border, UiKit.mix(UiKit.PANEL_LIGHT, color, .18f), UiKit.PANEL_SHADE);
            int textCenter = center + (icon > 0 ? (icon + 3) / 2 : 0);
            if (icon > 0) {
                RankBadge.draw(graphics, tier, badgeX + 5, badgeY + (badgeHeight - icon) / 2f, icon,
                        (float) elapsed(), left ? 0 : 3, true);
            }
            drawFitted(graphics, client, rank, textCenter, badgeY + (compact ? 3 : 7),
                    badgeWidth - 8 - (icon > 0 ? icon + 3 : 0), color);
            graphics.pose().popMatrix();
            if (!rating.eloLabel().isEmpty()) {
                drawFitted(graphics, client, rating.eloLabel(), center, footer + (compact ? 14 : 19),
                        width - 2 * inset, UiKit.TEXT_MUTED);
            }
        }
        if (clipped) graphics.disableScissor();
    }

    private void portraitLoading(GuiGraphicsExtractor graphics, Minecraft client, int center, int y, int width,
            boolean showLabel, int color, float motion) {
        int dotsY = showLabel ? y - 6 : y;
        float time = (float) elapsed();
        for (int i = 0; i < 3; i++) {
            float pulse = .62f + .28f * (float) Math.sin(time * 9f - i * 1.2f) * motion;
            int x = center + (i - 1) * 5;
            UiKit.round(graphics, x - 1, dotsY - 1, x + 2, dotsY + 2, 1, UiKit.alpha(color, pulse));
        }
        if (showLabel) {
            UiKit.fittedText(graphics, client.font, "Cargando skin", center, y + 5, width, UiKit.TEXT_MUTED, true);
        }
    }

    private static void drawFitted(GuiGraphicsExtractor graphics, Minecraft client, String label, int center, int y, int available, int color) {
        if (available <= 0 || label.isEmpty()) return;
        var text = UiKit.text(label);
        float scale = Math.min(1f, available / (float) Math.max(1, UiKit.width(client.font, label)));
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, center, y + 4, scale);
        graphics.centeredText(client.font, text, center, y, color);
        graphics.pose().popMatrix();
    }

    static int tinted(int rgb, float alpha) {
        return (Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    private double elapsed() {
        return (System.nanoTime() - started) / 1_000_000_000.0;
    }

    private record Rating(boolean known, boolean calibrated, int games, Integer elo, String serverRank, int color) {
        private static final Rating UNKNOWN = new Rating(false, false, 0, null, null, UiKit.ACCENT_LIGHT);

        static Rating read(JsonObject stats) {
            if (stats == null) return UNKNOWN;
            try {
                var rank = stats.getAsJsonObject("rank");
                String label = rank != null && rank.has("label") ? rank.get("label").getAsString() : null;
                int color = rank != null && rank.has("color") ? tinted(rank.get("color").getAsInt(), 1) : UiKit.ACCENT_LIGHT;
                if (label != null && !stats.has("elo")) {
                    if (label.matches("(?:LT|HT)[1-5]")) return new Rating(true, true, 0, null, label, color);
                    if (label.equalsIgnoreCase("En calibración")) return new Rating(true, false, 0, null, label, color);
                }
                if (!stats.has("elo") || !stats.has("calibrated") || !stats.has("games")) return UNKNOWN;
                return new Rating(true, stats.get("calibrated").getAsBoolean(),
                        stats.get("games").getAsInt(), stats.get("elo").getAsInt(), label, color);
            } catch (IllegalStateException | UnsupportedOperationException | IllegalArgumentException | ClassCastException ignored) {
                // Un rating que no entendemos no debe romper el HUD.
            }
            return UNKNOWN;
        }

        String label(int need) {
            if (!known) return "Sin datos de rango";
            if (calibrated) return serverRank == null ? "Rango pendiente" : serverRank;
            if (elo == null || need <= 0) return "En calibración";
            return "Calibración " + Math.clamp(games, 0, need) + "/" + need;
        }

        private String eloLabel() {
            return elo == null ? "" : calibrated ? elo + " Elo" : "Elo pendiente";
        }
    }
}
