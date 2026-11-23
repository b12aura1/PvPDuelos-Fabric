package net.pvpduelos.client.ui;

/**
 * Desenfoque del fondo que crece al abrir el menú y mengua al cerrarlo. Los paneles indican en cada fotograma cuánto
 * de la intensidad elegida por el jugador se aplica; si ningún panel lo indica (otras pantallas) vale la del jugador.
 * No cambia la opción guardada: solo el valor que lee el renderizador.
 */
public final class MenuBlur {
    private static float factor = 1f;
    private static long setAt;

    private MenuBlur() {}

    public static void set(float value) {
        factor = Math.clamp(value, 0f, 1f);
        setAt = System.nanoTime();
    }

    public static int scale(int radius) {
        if (System.nanoTime() - setAt > 150_000_000L) return radius;
        return Math.round(radius * factor);
    }
}
