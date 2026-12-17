package net.pvpduelos.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.pvpduelos.client.ClientSettings;

/**
 * Sonidos de la interfaz. Los propios (assets/pvpduelos/sounds/ui) se registran en sounds.json. Usan la categoría de
 * interfaz, así que respetan el volumen general.
 */
public final class UiSound {
    private static final SoundEvent CONFIRM = event("ui.confirm");
    private static final SoundEvent FORWARD = event("ui.forward");
    private static final SoundEvent BACK = event("ui.back");
    private static final SoundEvent TICK = event("ui.tick");
    private static final SoundEvent VICTORY = event("ui.victory");
    private static final SoundEvent DEFEAT = event("ui.defeat");
    private static final SoundEvent RANK_UP = event("ui.rank_up");
    private static final SoundEvent RANK_DOWN = event("ui.rank_down");
    private static final SoundEvent NOTIFY = event("ui.notify");
    private static final SoundEvent CLASH = event("ui.clash");

    /** Choque de las tarjetas en la presentación VS. */
    public static void clash(float pitch, float motion) {
        play(CLASH, pitch, .37f + .24f * motion);
    }

    /** Aviso de invitación o reto. */
    public static void notifyIn() {
        play(NOTIFY, 1f, .6f);
    }

    private static long lastHover;
    private static long lastTick;

    private UiSound() {}

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("pvpduelos", path));
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        float scaled = volume * ClientSettings.volume();
        if (scaled <= .001f) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, scaled));
    }

    /** Tic muy suave al entrar el ratón en un control. */
    public static void hover() {
        long now = System.nanoTime();
        if (now - lastHover < 150_000_000L) return;
        lastHover = now;
        play(SoundEvents.UI_BUTTON_CLICK.value(), .82f, .045f);
    }

    /** Clic con un brillo cristalino. */
    public static void click() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), .94f, .19f);
    }

    /** Acción principal (Jugar, Ranked, buscar modo): campanilla. */
    public static void confirm() {
        play(CONFIRM, .92f, .24f);
    }

    /** Apertura del menú desde el juego. */
    public static void open() {
        play(FORWARD, .92f, .14f);
    }

    public static void victory() {
        play(VICTORY, 1f, .75f);
    }

    public static void defeat() {
        play(DEFEAT, 1f, .6f);
    }

    public static void neutral() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), .9f, .25f);
    }

    /** Tic del contador de Elo; sube de tono conforme avanza. */
    public static void tick(float progress) {
        long now = System.nanoTime();
        if (now - lastTick < 42_000_000L) return;
        lastTick = now;
        play(TICK, .85f + .5f * Math.clamp(progress, 0f, 1f), .35f);
    }

    public static void rankUp() {
        play(RANK_UP, 1f, .8f);
    }

    public static void rankDown() {
        play(RANK_DOWN, 1f, .55f);
    }

    /** Sonido vanilla de las entradas del escenario de skin (mazo, lanza, cubo, tajos), con el volumen de la interfaz. */
    static void stage(SoundEvent sound, float pitch, float volume) {
        play(sound, pitch, volume * .55f);
    }

    /** Paso entre paneles: golpe de aire, ascendente hacia delante y descendente al volver. */
    public static void swoosh(boolean forward) {
        play(forward ? FORWARD : BACK, .92f, .15f);
    }
}
