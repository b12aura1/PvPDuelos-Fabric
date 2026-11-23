package net.pvpduelos.client.menu;

import net.minecraft.client.Minecraft;
import net.pvpduelos.client.ui.UiKit;

/** Transición de hover de 120 ms con curva suave, independiente de los FPS. */
final class Hover {
    private float value;
    private long last = System.nanoTime();
    private boolean was;
    private long availabilityAt;
    private float available = 1f;

    float availability(boolean active, float motion) {
        long now = System.nanoTime();
        float target = active ? 1f : 0f;
        if (availabilityAt == 0L || motion <= 0f) available = target;
        else {
            float dt = Math.min(.1f, (now - availabilityAt) / 1_000_000_000f);
            available += (target - available) * (1f - (float) Math.exp(-dt * 19f));
        }
        availabilityAt = now;
        return available;
    }

    /** true solo en el fotograma en que el ratón entra en el control. */
    boolean entered(boolean hovered) {
        boolean rising = hovered && !was;
        was = hovered;
        if (rising) since = System.nanoTime();
        return rising;
    }

    private long since = System.nanoTime();

    /** Momento en que el ratón entró por última vez (para animaciones que arrancan al pasar). */
    long since() {
        return since;
    }

    float update(boolean active) {
        long now = System.nanoTime();
        float step = Math.min(1f, (now - last) / 120_000_000f);
        last = now;
        value = Math.clamp(value + (active ? step : -step), 0f, 1f);
        return UiKit.ease(value);
    }

    private long pressedAt;
    private long releasedAt;
    private float depth;

    /** Escala de pulsación: se encoge al mantener el clic y rebota con muelle al soltar. */
    float press(boolean hovered, float motion) {
        if (motion == 0f) {
            pressedAt = 0;
            releasedAt = 0;
            depth = 0f;
            return 1f;
        }
        boolean pressed = hovered && Minecraft.getInstance().mouseHandler.isLeftPressed();
        long now = System.nanoTime();
        if (pressed) {
            if (pressedAt == 0) pressedAt = now;
            depth = UiKit.ease((now - pressedAt) / 85_000_000f);
            return 1f - .05f * depth * motion;
        }
        if (pressedAt != 0) {
            pressedAt = 0;
            releasedAt = now;
        }
        if (releasedAt == 0) return 1f;
        float t = (now - releasedAt) / 1_000_000_000f;
        if (t >= 0.6f) {
            depth = 0f;
            return 1f;
        }
        return 1f - .05f * depth * motion * (1f - UiKit.spring(t));
    }
}
