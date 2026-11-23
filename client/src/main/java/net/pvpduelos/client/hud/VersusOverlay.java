package net.pvpduelos.client.hud;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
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
import net.pvpduelos.client.ui.UiParticles;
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
    private final String opponent;
    private final boolean ranked;
    private final Rating playerRating;
    private final Rating opponentRating;
    private final int seconds;
    private final MatchTransition transition;
    private final Teams teams;
    private final Map<UUID, RemotePlayer> teamPortraits = new HashMap<>();
    private int count;
    private long countChanged = started;
    private long fightStarted;
    private ClientLevel portraitLevel;
    private RemotePlayer localPortrait;
    private RemotePlayer rivalPortrait;

    public record Teams(List<GameProfile> red, List<GameProfile> blue) {}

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

    public void render(GuiGraphics graphics, Minecraft client, JsonObject localStats, int calibrationGames) {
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
        if (portraitWidth < (teams == null ? 45 : 104) || stageHeight < 72) {
            renderCompact(graphics, client, localRating, calibrationGames);
            return;
        }
        int top = (height - stageHeight) / 2;
        int bottom = top + stageHeight;
        int middle = top + stageHeight / 2;
        float time = (float) elapsed();
        float motion = UiKit.motion(client);
        float announcement = Math.min(.20f, seconds * .13f) * motion;
        float elapsedCue = time - announcement;
        float cue = motion > 0f ? Math.min(1.12f, seconds * .45f) : 0f;
        float impactAt = cue * MatchTransition.IMPACT;
        int headerStart = height / 2 - 9;
        float headingTravel = cue > 0f ? UiKit.ease(elapsedCue / impactAt) : 1f;
        int headerY = headerStart + Math.round((top - 28 - headerStart) * headingTravel);

        float backdrop = UiKit.ease(time / .14f);
        graphics.fillGradient(0, 0, width, height, tinted(0x14151C, .95f * backdrop), tinted(0x08090B, backdrop));
        UiKit.glow(graphics, center, middle, Math.min(width, height) * .55f, UiKit.alpha(accent, .16f * backdrop));
        float emblemSize = Math.min(width, height) * .42f * (1f + .03f * (float) Math.sin(time * .8f) * motion);
        ModeEmblem.draw(graphics, modeId, center - emblemSize / 2f, middle - emblemSize / 2f, emblemSize, .07f * backdrop);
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
        if (time < announcement) {
            float shown = UiKit.ease(time / .10f) * (1f - UiKit.ease((time - announcement + .085f) / .085f));
            if (shown > .08f) {
                int y = headerStart - 16 + Math.round(6f * (1f - shown) * motion);
                UiKit.fittedText(graphics, client.font, "Partida encontrada", center, y, width - 24,
                        UiKit.alpha(UiKit.TEXT_DARK, shown), true);
            }
            if (backdrop > .3f) renderModeHeader(graphics, client, center, headerY, width - 24);
            return;
        }

        boolean staged = false;
        if (elapsedCue >= impactAt) {
            float stageTime = elapsedCue - impactAt;
            staged = true;
            graphics.pose().pushMatrix();
            float push = 1f + .035f * UiKit.ease(stageTime / 2.6f) * motion;
            float shakeAge = clashAt == 0 ? 9f : (System.nanoTime() - clashAt) / 1_000_000_000f;
            if (shakeAge < .28f && motion > 0f) {
                float strength = (1f - shakeAge / .28f) * 3.2f * motion;
                graphics.pose().translate((float) Math.sin(shakeAge * 95f) * strength, (float) Math.cos(shakeAge * 71f) * strength);
            }
            UiKit.scaleAround(graphics, center, middle, push);
            if (!clashed) {
                clashed = true;
                clashAt = System.nanoTime();
                UiSound.clash();
                UiParticles.SHARED.ring(center, middle, accent, 44, 260f, motion);
                UiParticles.SHARED.ring(center, middle, 0xFFFFF4DC, 20, 150f, motion);
            }
            float flash = (System.nanoTime() - clashAt) / 1_000_000_000f;
            if (flash < .35f && motion > 0f) {
                float phase = flash / .35f;
                float strength = UiKit.lightPulse(phase, motion);
                float radius = Math.min(width, height) * (.11f + .37f * UiKit.ease(phase));
                UiKit.glowEllipse(graphics, center, middle, radius, radius * .56f, UiKit.alpha(accent, .64f * strength));
                UiKit.ring(graphics, center, middle, radius * .63f, 1.5f, UiKit.alpha(accent, .45f * strength));
            }
            float sweepDuration = Math.min(.51f, seconds * .32f);
            float rivalTime = stageTime - Math.min(.085f, sweepDuration * .20f) * motion;
            float reveal = motion > 0f ? UiKit.ease(stageTime / sweepDuration) : 1f;
            float rightTurn = motion > 0f ? UiKit.ease(rivalTime / sweepDuration) : 1f;
            float travel = Math.min(70, width / 6) * motion;
            int leftSlide = Math.round(travel * (1f - UiKit.spring(stageTime * .60f / sweepDuration)));
            int rightSlide = Math.round(travel * (1f - UiKit.spring(rivalTime * .60f / sweepDuration)));
            int approach = switch (modeId) {
                case "mace", "axe" -> 18;
                case "uhc" -> 14;
                case "spear" -> 4;
                default -> 9;
            };
            int leftDrop = Math.round(approach * motion * (1f - reveal));
            int rightDrop = Math.round(approach * motion * (1f - rightTurn));
            if ("sword".equals(modeId)) rightDrop = -rightDrop;
            int xLeft = center - gap / 2 - portraitWidth;
            int xRight = center + gap / 2;
            if (teams == null) {
                resolvePortraits(client);
                copyEquipment(localPortrait, client.player);
                copyEquipment(rivalPortrait, findPlayer(opponent));
                fighter(graphics, client, xLeft - leftSlide, top + leftDrop, portraitWidth, stageHeight,
                        client.player.getGameProfile().name(), localPortrait, localRating, calibrationGames, 0, true, reveal, motion);
                fighter(graphics, client, xRight + rightSlide, top + rightDrop, portraitWidth, stageHeight,
                        opponent, rivalPortrait, opponentRating, calibrationGames, 0, false, rightTurn, motion);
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
                graphics.drawCenteredString(client.font, UiKit.text("VS"), center, middle - 5,
                        UiKit.alpha(UiKit.mix(UiKit.TEXT_DARK, accent, .45f), mark));
                graphics.pose().popMatrix();
            }
            renderCountdown(graphics, client, center, bottom + 8, width - 24, motion);
        }
        if (staged) graphics.pose().popMatrix();

        if (cue > 0f && elapsedCue < cue) {
            graphics.nextStratum();
            transition.render(graphics, elapsedCue / cue, motion);
            graphics.nextStratum();
        }
        float frame = UiKit.ease(time / .3f) * (1f - UiKit.ease((elapsedCue - impactAt) / .42f)) * motion;
        int bar = Math.round(Math.max(0, Math.min(height * .07f, top - 34)) * frame);
        if (bar > 0) {
            graphics.fill(0, 0, width, bar, 0xF2000000);
            graphics.fill(0, height - bar, width, height, 0xF2000000);
            graphics.fill(0, bar, width, bar + 1, UiKit.alpha(accent, .45f));
            graphics.fill(0, height - bar - 1, width, height - bar, UiKit.alpha(accent, .45f));
        }
        renderModeHeader(graphics, client, center, headerY, width - 24);
        UiParticles.SHARED.tick(motion);
        UiParticles.SHARED.renderSparks(graphics);
    }

    private boolean clashed;
    private long clashAt;

    private void teamFighters(GuiGraphics graphics, Minecraft client, List<GameProfile> side, int x, int y,
            int width, int height, boolean red, float reveal, float motion) {
        if (reveal <= 0f && motion >= 1f) return;
        int color = red ? RED : BLUE;
        UiKit.fittedText(graphics, client.font, red ? "Equipo rojo" : "Equipo azul", x + width / 2, y + 1, width - 10,
                UiKit.alpha(color, 1f - (1f - reveal) * motion), true);
        int card = (width - 6) / 2;
        for (int index = 0; index < side.size(); index++) {
            GameProfile profile = side.get(index);
            boolean inner = index == 0;
            int position = (red == inner) ? x + width - card : x;
            float turn = inner ? reveal : reveal * reveal;
            var portrait = teamPortrait(client, profile);
            copyEquipment(portrait, client.level.getPlayerByUUID(profile.id()));
            fighter(graphics, client, position, y + 16, card, height - 16, profile.name(),
                    portrait, Rating.UNKNOWN, 0, color, red, turn, motion);
        }
    }

    private RemotePlayer teamPortrait(Minecraft client, GameProfile profile) {
        if (portraitLevel != client.level) {
            portraitLevel = client.level;
            teamPortraits.clear();
        }
        return teamPortraits.computeIfAbsent(profile.id(), ignored -> new Portrait(client.level, profile));
    }

    private void renderCompact(GuiGraphics graphics, Minecraft client, Rating localRating, int calibrationGames) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int center = width / 2;
        var font = client.font;
        graphics.fillGradient(0, 0, width, height, 0xE215151A, 0xF009090C);
        float motion = UiKit.motion(client);
        if (motion > 0f) {
            float light = UiKit.lightPulse((float) elapsed() / .9f, motion);
            UiKit.glowEllipse(graphics, center, height / 2f, width * .46f, height * .44f,
                    UiKit.alpha(accent, .32f * light));
        }
        String playerName = client.player.getGameProfile().name();
        if (width < 92 || height < 82) {
            int y = Math.max(1, height / 2 - 18);
            if (height >= 23) UiKit.fittedText(graphics, font, matchLabel(), center, y, width - 8, UiKit.ACCENT_LIGHT, true);
            if (height >= 32) {
                String matchup = teams == null ? playerName + " · VS · " + opponent : "Rojo · VS · Azul";
                UiKit.fittedText(graphics, font, matchup, center, y + 10, width - 8, UiKit.TEXT_DARK, true);
            }
            renderCountdown(graphics, client, center, Math.min(y + 21, Math.max(1, height - 10)), width - 8, 0f);
            return;
        }
        int available = Math.min(348, width - 12);
        int gap = Math.max(24, available / 9);
        int card = (available - gap) / 2;
        int top = (height - 82) / 2;
        UiKit.fittedText(graphics, font, matchLabel(), center, top + 3, available, UiKit.TEXT_DARK, true);
        if (teams == null) {
            resolvePortraits(client);
            compactFighter(graphics, client, center - gap / 2 - card, top + 16, card, playerName,
                    localPortrait, localRating, calibrationGames);
            compactFighter(graphics, client, center + gap / 2, top + 16, card, opponent,
                    rivalPortrait, opponentRating, calibrationGames);
        } else {
            compactTeam(graphics, client, teams.red(), center - gap / 2 - card, top + 16, card, true);
            compactTeam(graphics, client, teams.blue(), center + gap / 2, top + 16, card, false);
        }
        UiKit.fittedText(graphics, font, "VS", center, top + 35, gap - 4, UiKit.mix(UiKit.TEXT_DARK, accent, .45f), true);
        renderCountdown(graphics, client, center, top + 67, available, motion);
    }

    private void compactTeam(GuiGraphics graphics, Minecraft client, List<GameProfile> side, int x, int y, int width, boolean red) {
        int color = red ? RED : BLUE;
        UiKit.framed(graphics, x, y, x + width, y + 48, 7, UiKit.mix(UiKit.OUTLINE, color, .3f),
                UiKit.mix(UiKit.PANEL_LIGHT, color, .16f), UiKit.PANEL_SHADE);
        UiKit.fittedText(graphics, client.font, red ? "Rojo" : "Azul", x + width / 2, y + 4, width - 7, color, true);
        int slot = width / 2;
        int size = Math.min(17, slot - 3);
        for (int index = 0; index < side.size(); index++) {
            GameProfile profile = side.get(index);
            int center = x + slot * index + slot / 2;
            var portrait = teamPortrait(client, profile);
            PlayerFaceRenderer.draw(graphics, portrait.getSkin(), center - size / 2, y + 15, size);
            UiKit.fittedText(graphics, client.font, profile.name(), center, y + 34, slot - 3, UiKit.TEXT_DARK, true);
        }
    }

    private void compactFighter(GuiGraphics graphics, Minecraft client, int x, int y, int width, String name,
            RemotePlayer portrait, Rating rating, int calibrationGames) {
        int center = x + width / 2;
        boolean showRating = ranked || rating.known();
        int accent = rating.calibrated() ? rating.color() : UiKit.TEXT_MUTED;
        UiKit.framed(graphics, x, y, x + width, y + 48, 7,
                UiKit.mix(UiKit.OUTLINE, accent, .24f), UiKit.PANEL_LIGHT, UiKit.PANEL_SHADE);
        int faceY = y + (showRating ? 13 : 7);
        if (portrait != null) PlayerFaceRenderer.draw(graphics, portrait.getSkin(), center - 7, faceY, 14);
        else graphics.drawCenteredString(client.font, "…", center, faceY + 3, UiKit.TEXT_MUTED);
        UiKit.fittedText(graphics, client.font, name, center, y + (showRating ? 29 : 26), width - 7, UiKit.TEXT_DARK, true);
        if (showRating) {
            UiKit.fittedText(graphics, client.font, rating.label(calibrationGames), center, y + 3, width - 7, accent, true);
            UiKit.fittedText(graphics, client.font, rating.eloLabel(), center, y + 38, width - 7, UiKit.TEXT_MUTED, true);
        }
    }

    private String matchLabel() {
        return mode + (teams != null ? "  /  2 contra 2" : ranked ? "  /  Ranked" : "  /  Unranked");
    }

    private void renderModeHeader(GuiGraphics graphics, Minecraft client, int center, int y, int available) {
        String label = matchLabel();
        int size = Math.min(available, UiKit.width(client.font, label) + 36);
        int left = center - size / 2;
        UiKit.framed(graphics, left, y, left + size, y + 20, 7,
                UiKit.mix(UiKit.OUTLINE, accent, .41f), UiKit.mix(UiKit.PANEL_LIGHT, accent, .12f), UiKit.PANEL_SHADE);
        if (ModeEmblem.has(modeId)) {
            ModeEmblem.draw(graphics, modeId, left + 4, y + 3, 14);
        } else {
            graphics.pose().pushMatrix();
            UiKit.scaleAround(graphics, left + 13, y + 10, .82f);
            graphics.renderItem(emblem, left + 5, y + 2);
            graphics.pose().popMatrix();
        }
        UiKit.fittedText(graphics, client.font, label, left + 24, y + 6, size - 31, UiKit.TEXT_DARK, false);
    }

    private void renderCountdown(GuiGraphics graphics, Minecraft client, int center, int y, int available, float motion) {
        float countAge = countdownAge(System.nanoTime());
        boolean waiting = countAge >= 1.25f;
        String countdownLabel = waiting ? "Esperando al servidor…" : Integer.toString(count);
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
        }
        if (rivalPortrait != null) return;
        if (client.getConnection() != null) {
            var info = client.getConnection().getPlayerInfo(opponent);
            if (info != null) {
                rivalPortrait = new Portrait(portraitLevel, info.getProfile());
                return;
            }
        }
        for (var player : portraitLevel.players()) {
            if (player.getGameProfile().name().equalsIgnoreCase(opponent)) {
                rivalPortrait = new Portrait(portraitLevel, player.getGameProfile());
                return;
            }
        }
    }

    private static final EquipmentSlot[] PORTRAIT_EQUIPMENT = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static void copyEquipment(RemotePlayer model, Player player) {
        if (!(model instanceof Portrait portrait) || player == null) return;
        for (EquipmentSlot slot : PORTRAIT_EQUIPMENT) portrait.equip(slot, player.getItemBySlot(slot));
    }

    private void renderFightStart(GuiGraphics graphics, Minecraft client) {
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
            UiKit.vignette(graphics, width, height, .72f * release);
            UiKit.glowEllipse(graphics, center, y, width * (.26f + .20f * (1f - release)), 28f,
                    UiKit.alpha(accent, .24f * release));
        }
        var title = UiKit.text("¡A luchar!");
        int half = Math.min(center - 3, client.font.width(title) / 2 + 15);
        if (half < 6 || height < 22) return;
        float pulse = UiKit.lightPulse(age / .55f, motion);
        if (pulse > 0f) {
            float span = half + UiKit.ease(age / .45f) * 70f;
            UiKit.glowEllipse(graphics, center, y, span, 21f, UiKit.alpha(accent, pulse * .58f));
        }
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, center, y, 1f + .18f * (1f - UiKit.spring(age * 2f)) * motion);
        UiKit.framed(graphics, center - half, y - 10, center + half, y + 10, 7,
                UiKit.alpha(UiKit.mix(UiKit.ACCENT_EDGE, accent, .65f), opacity * .65f),
                UiKit.alpha(UiKit.PANEL_LIGHT, opacity * .94f),
                UiKit.alpha(UiKit.PANEL_SHADE, opacity * .94f));
        int spread = Math.round(UiKit.ease(age / .32f) * 35 * motion);
        int reach = Math.min(18, center - half - spread - 5);
        if (reach > 0 && motion > 0f) {
            int left = center - half - spread - 4;
            int right = center + half + spread + 4;
            int light = UiKit.alpha(UiKit.mix(UiKit.ACCENT_LIGHT, accent, .45f), opacity * .65f);
            UiKit.fadeLine(graphics, left - reach, left, y, light, .80f, .20f);
            UiKit.fadeLine(graphics, right, right + reach, y, light, .20f, .80f);
        }
        UiKit.fittedText(graphics, client.font, title.getString(), center, y - 4, half * 2 - 6,
                UiKit.alpha(UiKit.ACCENT_LIGHT, opacity), true);
        graphics.pose().popMatrix();
    }

    private float fightAge() {
        return (System.nanoTime() - fightStarted) / 1_000_000_000f;
    }

    private void fighter(GuiGraphics graphics, Minecraft client, int x, int y, int width, int height,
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
        boolean showRating = ranked || rating.known();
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
            int size = Math.min(76, (footer - portraitTop - 1) / 2);
            int portraitScale = Math.max(1, Math.round(size * (1f - .14f * remainingTurn)));
            int side = left ? 1 : -1;
            float lookX = center + side * (24f - 54f * remainingTurn);
            float lookY = (portraitTop + footer) * .5f + 13f * remainingTurn;
            // Misma orientación que InventoryScreen (atan · 20), pero respetando la cámara y el temblor del VS.
            float turnX = (float) Math.atan((center - lookX) / 40f) * 20f;
            float turnY = (float) Math.atan(((portraitTop + footer - 1) / 2f - lookY) / 40f) * 20f;
            SkinStage.render(graphics, x + inset, portraitTop, right - inset, footer - 1, portraitScale, 0.0625f, portrait,
                    turnX, turnX / 28f, -turnY / 18f, SkinStage.Stance.IDLE, (float) elapsed());
        } else {
            graphics.drawCenteredString(font, "…", center, (portraitTop + footer) / 2, UiKit.TEXT_MUTED);
        }
        graphics.fill(x + inset, footer, right - inset, footer + 1, border);
        drawFitted(graphics, client, name, center, footer + (compact ? 4 : 6), width - 2 * inset,
                teamColor == 0 ? UiKit.TEXT_DARK : UiKit.mix(UiKit.TEXT_DARK, teamColor, .42f));
        if (showRating) {
            int badgeY = y + (compact ? 3 : 7);
            var rank = UiKit.text(rating.label(need));
            int tier = rating.calibrated() ? RankBadge.tierOf(rating.label(need)) : -1;
            int icon = tier >= 0 ? (compact ? 11 : 19) : 0;
            int badgeWidth = Math.min(width - 2 * inset, font.width(rank) + 16 + (icon > 0 ? icon + 3 : 0));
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
            drawFitted(graphics, client, rating.label(need), textCenter, badgeY + (compact ? 3 : 7),
                    badgeWidth - 8 - (icon > 0 ? icon + 3 : 0), color);
            graphics.pose().popMatrix();
            drawFitted(graphics, client, rating.eloLabel(), center, footer + (compact ? 14 : 19),
                    width - 2 * inset, UiKit.TEXT_MUTED);
        }
        if (clipped) graphics.disableScissor();
    }

    private static void drawFitted(GuiGraphics graphics, Minecraft client, String label, int center, int y, int available, int color) {
        var text = UiKit.text(label);
        float scale = Math.min(1f, available / (float) Math.max(1, client.font.width(text)));
        graphics.pose().pushMatrix();
        UiKit.scaleAround(graphics, center, y + 4, scale);
        graphics.drawCenteredString(client.font, text, center, y, color);
        graphics.pose().popMatrix();
    }

    static int tinted(int rgb, float alpha) {
        return (Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    private double elapsed() {
        return (System.nanoTime() - started) / 1_000_000_000.0;
    }

    private record Rating(boolean known, boolean calibrated, int games, int elo, String serverRank, int color) {
        private static final Rating UNKNOWN = new Rating(false, false, 0, 0, null, UiKit.ACCENT_LIGHT);

        static Rating read(JsonObject stats) {
            if (stats == null || !stats.has("elo") || !stats.has("calibrated") || !stats.has("games")) {
                return UNKNOWN;
            }
            try {
                var rank = stats.getAsJsonObject("rank");
                String label = rank != null && rank.has("label") ? rank.get("label").getAsString() : null;
                int color = rank != null && rank.has("color") ? tinted(rank.get("color").getAsInt(), 1) : UiKit.ACCENT_LIGHT;
                return new Rating(true, stats.get("calibrated").getAsBoolean(),
                        stats.get("games").getAsInt(), stats.get("elo").getAsInt(), label, color);
            } catch (IllegalStateException | UnsupportedOperationException | IllegalArgumentException | ClassCastException ignored) {
                // Un rating que no entendemos no debe romper el HUD.
            }
            return UNKNOWN;
        }

        String label(int need) {
            if (!known) return "Rango pendiente";
            if (calibrated) return serverRank == null ? "Rango pendiente" : serverRank;
            return "Calibración " + Math.clamp(games, 0, need) + "/" + need;
        }

        private String eloLabel() {
            return calibrated ? elo + " Elo" : "Elo pendiente";
        }
    }

    private Player findPlayer(String name) {
        for (Player player : portraitLevel.players()) {
            if (player.getGameProfile().name().equalsIgnoreCase(name)) return player;
        }
        return null;
    }
}
