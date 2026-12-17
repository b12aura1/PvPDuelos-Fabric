package net.pvpduelos.client.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.UiKit;

/** Respuesta visual de foco y pulsación de los controles del menú. */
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
        float elapsed = Math.min(.05f, (now - last) / 1_000_000_000f);
        last = now;
        float target = active ? 1f : 0f;
        float speed = active ? 24f : 16f;
        if (ClientSettings.motion() == ClientSettings.Motion.OFF) value = target;
        else value += (target - value) * (1f - (float) Math.exp(-elapsed * speed));
        if (Math.abs(target - value) < .002f) value = target;
        return value;
    }

    /** Anticipación, impulso y regreso a la posición de reposo del objeto. */
    static void animateIcon(GuiGraphicsExtractor g, float x, float y, float phase, float strength, float direction) {
        if (strength <= .001f || phase <= 0f || phase >= 1f) return;
        float draw = UiKit.settle(phase / .24f);
        float swing = UiKit.settle((phase - .20f) / .32f);
        float rest = UiKit.settle((phase - .48f) / .52f);
        float angle = (-.38f * draw + .62f * swing - .24f * rest) * direction * strength;
        float lift = (draw - rest) * strength;
        float scale = 1f + .13f * lift;
        g.pose().translate(x, y - 1.9f * lift);
        g.pose().rotate(angle);
        g.pose().scale(scale, scale);
        g.pose().translate(-x, -y);
    }

    float phase() {
        return (System.nanoTime() - since) / 520_000_000f;
    }

    private long pressFrame;
    private float depth;

    /** La pulsación y su salida parten siempre de la escala que ya tiene el control. */
    float press(boolean hovered, float motion) {
        long now = System.nanoTime();
        float elapsed = pressFrame == 0 ? 0f : Math.min(.05f, (now - pressFrame) / 1_000_000_000f);
        pressFrame = now;
        if (motion <= 0f) {
            depth = 0f;
            return 1f;
        }
        boolean pressed = hovered && Minecraft.getInstance().mouseHandler.isLeftPressed();
        float target = pressed ? 1f : 0f;
        float speed = pressed ? 36f : 23f;
        depth += (target - depth) * (1f - (float) Math.exp(-elapsed * speed));
        if (Math.abs(target - depth) < .002f) depth = target;
        return 1f - .05f * depth * motion;
    }
}
