package net.pvpduelos.client.ui;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/** Reposo, inercia y versiones de movimiento reducido para los retratos del menú. */
public final class MenuPoses {
    private MenuPoses() {}

    private record Plan(float time, float gestureTime, float motion, SkinStage.Stance stance) {}

    private record Blend(Plan current, Plan previous, long changedAt) {}

    private static final Map<Integer, Blend> PLANS = bounded(48);

    /** Mapa que conserva las {@code limit} entradas usadas más recientemente. */
    private static <V> Map<Integer, V> bounded(int limit) {
        return new LinkedHashMap<>(limit * 2, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, V> eldest) {
                return size() > limit;
            }
        };
    }

    /** Guarda una copia de los valores porque Minecraft dibuja la entidad en otra capa. */
    static void plan(int id, float time, SkinStage.Act act, SkinStage.Stance stance, float motion) {
        if (id >= 0) return;
        Plan next = new Plan(time, act == null ? -1f : act.t, motion, stance);
        Blend blend = PLANS.get(id);
        if (blend == null || motion == 0f) {
            PLANS.put(id, new Blend(next, null, 0L));
        } else if (blend == PAL_ACTIVE || blend.current().stance() != stance
                || (next.gestureTime() < 0f) != (blend.current().gestureTime() < 0f)) {
            PLANS.put(id, new Blend(next, blend.current(), System.nanoTime()));
        } else {
            PLANS.put(id, new Blend(next, blend.previous(), blend.changedAt()));
        }
    }

    private static final Blend PAL_ACTIVE = new Blend(new Plan(0f, -1f, 0f, SkinStage.Stance.IDLE), null, 0L);

    static void playingClip(int id) {
        if (id >= 0 || PLANS.get(id) == PAL_ACTIVE) return;
        PLANS.put(id, PAL_ACTIVE);
    }

    private static final Map<Integer, Float> SPINS = bounded(48);

    /** Velocidad de giro de la skin (grados/s) mientras la arrastran o vuelve al frente. */
    static void spin(int id, float degreesPerSecond) {
        if (id >= 0) return;
        if (Math.abs(degreesPerSecond) < 20f) SPINS.remove(id);
        else SPINS.put(id, degreesPerSecond);
    }

    public static void apply(PlayerModel model, AvatarRenderState state) {
        Blend blend = PLANS.get(state.id);
        if (blend == null || blend == PAL_ACTIVE) return;
        Plan pose = blend.current();
        float time = pose.time() + (state.id & 15) * .61f;
        float weight = blend.previous() == null ? 1f : UiKit.ease((System.nanoTime() - blend.changedAt()) / 180_000_000f);
        float rest = pose.motion() * (pose.gestureTime() < 0f ? 1f : .14f);
        if (blend.previous() == PAL_ACTIVE.current()) rest *= weight;
        float breath = (float) Math.sin(time * 2.15f) * rest;
        float weightShift = (float) Math.sin(time * 1.03f) * rest;
        float follow = (float) Math.sin(time * 1.03f - .48f) * rest;
        float step = (float) Math.sin(time * 1.03f - .85f) * rest;
        model.body.xRot += .062f * breath;
        model.body.yRot += .075f * weightShift;
        model.body.zRot += .069f * weightShift;
        model.head.zRot -= .048f * follow;
        model.head.yRot -= .052f * follow;
        model.head.xRot += .034f * breath;
        model.rightArm.xRot += .092f * follow;
        model.leftArm.xRot -= .092f * follow;
        model.rightLeg.xRot += .044f * step;
        model.leftLeg.xRot -= .044f * step;
        model.rightArm.zRot += .055f * rest + .044f * breath;
        model.leftArm.zRot -= .055f * rest + .031f * breath;
        Float spin = SPINS.get(state.id);
        if (spin != null) {
            // Inercia: al girar rápido los brazos se abren, el cuerpo se inclina hacia fuera y la cabeza se queda atrás.
            float k = Math.clamp(Math.abs(spin) / 700f, 0f, 1f) * pose.motion();
            float side = Math.signum(spin);
            model.rightArm.zRot += .55f * k;
            model.leftArm.zRot -= .55f * k;
            model.body.zRot -= .06f * side * k;
            model.head.yRot -= .35f * side * k;
        }
        if (weight < 1f) applyStance(model, blend.previous(), 1f - weight);
        applyStance(model, pose, weight);
    }

    private static void applyStance(PlayerModel model, Plan pose, float weight) {
        if (weight <= 0f || pose.motion() <= 0f) return;
        if (pose.gestureTime() >= 0f) {
            var clip = ReducedClips.TRACKS.get(pose.stance());
            if (clip != null) {
                for (Track track : clip) track.apply(model, pose.gestureTime(), weight * pose.motion());
                return;
            }
        }

        // La postura se mantiene entre gestos. La respiración no se reinicia al cambiar de objeto.
        float intensity = Math.min(1f, pose.motion()) * weight;
        float shift = (float) Math.sin(pose.time() * 1.03f) * intensity;
        float reset = UiKit.lightPulse((pose.time() % 5.7f) / 1.35f, intensity);
        model.rightLeg.yRot += .10f * intensity;
        model.leftLeg.yRot -= .09f * intensity;
        model.rightLeg.xRot += .06f * Math.max(0f, shift);
        model.leftLeg.xRot += .06f * Math.max(0f, -shift);
        model.head.yRot += .15f * reset;
        model.head.xRot -= .055f * reset;
        switch (pose.stance()) {
            case SWORD, GUARD, SHOVE -> {
                model.body.yRot -= .22f * intensity;
                model.rightArm.xRot -= .41f * intensity + .35f * reset;
                model.rightArm.yRot += .23f * intensity;
                model.leftArm.xRot -= .34f * intensity - .12f * shift;
                model.leftLeg.xRot -= .18f * intensity;
                model.rightLeg.xRot += .12f * intensity;
            }
            case MACE, AXE, BLOCK -> {
                model.body.xRot += .09f * intensity;
                model.rightArm.zRot += .17f * intensity;
                model.rightArm.xRot -= .12f * intensity + .4f * reset;
                model.leftArm.xRot -= (pose.stance() == SkinStage.Stance.MACE ? .21f : .62f) * intensity;
                model.leftArm.yRot += .26f * intensity;
                model.leftLeg.zRot -= .09f * intensity;
                model.rightLeg.zRot += .09f * intensity;
            }
            case SPEAR, AIM -> {
                model.body.yRot -= .26f * intensity;
                model.head.yRot += .12f * intensity;
                model.rightArm.xRot -= .54f * intensity + .16f * shift;
                model.rightArm.yRot -= .21f * intensity;
                model.leftArm.xRot -= .47f * intensity + .26f * reset;
                model.leftLeg.xRot -= .22f * intensity;
                model.rightLeg.xRot += .16f * intensity;
            }
            case UHC, CRYSTAL, DRINK, CAST, CART -> {
                model.rightArm.xRot -= .43f * intensity + .34f * reset;
                model.rightArm.yRot += .19f * intensity + .21f * reset;
                model.head.xRot += .19f * reset;
                model.body.yRot += .13f * intensity;
                model.leftArm.zRot -= .12f * intensity + .06f * shift;
            }
            default -> {
                model.rightArm.xRot -= .13f * reset;
                model.leftArm.xRot += .10f * reset;
                model.body.zRot += .05f * shift;
            }
        }
    }

    // En Suave, o si PAL no inicia el clip, muestreamos las mismas rotaciones a menor amplitud.
    private record Key(float time, float pitch, float yaw, float roll, String easing) {}

    private record Track(String bone, Key[] keys) {
        void apply(PlayerModel model, float time, float weight) {
            var part = switch (bone) {
                case "right_arm" -> model.rightArm;
                case "left_arm" -> model.leftArm;
                case "right_leg" -> model.rightLeg;
                case "left_leg" -> model.leftLeg;
                case "head" -> model.head;
                case "torso" -> model.body;
                default -> null;
            };
            if (part == null || keys.length < 2) return;
            int i = 1;
            while (i < keys.length - 1 && keys[i].time() < time) i++;
            Key from = keys[i - 1];
            Key to = keys[i];
            float t = Math.clamp((time - from.time()) / (to.time() - from.time()), 0f, 1f);
            float progress = switch (to.easing()) {
                case "easeinoutsine" -> .5f - .5f * (float) Math.cos(Math.PI * t);
                case "easeoutsine" -> (float) Math.sin(Math.PI * .5 * t);
                default -> t;
            };
            float factor = weight * (float) (Math.PI / 180);
            part.xRot += (from.pitch() + (to.pitch() - from.pitch()) * progress) * factor;
            part.yRot += (from.yaw() + (to.yaw() - from.yaw()) * progress) * factor;
            part.zRot += (from.roll() + (to.roll() - from.roll()) * progress) * factor;
        }
    }

    private static final class ReducedClips {
        static final Map<SkinStage.Stance, Track[]> TRACKS = load();

        private static Map<SkinStage.Stance, Track[]> load() {
            var clips = new EnumMap<SkinStage.Stance, Track[]>(SkinStage.Stance.class);
            String path = "/assets/pvpduelos/player_animations/mode_poses.json";
            try (var stream = MenuPoses.class.getResourceAsStream(path)) {
                if (stream == null) return Map.of();
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
                var animations = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("animations");
                for (var animation : animations.entrySet()) {
                    var stance = SkinStage.Stance.valueOf(animation.getKey().toUpperCase(Locale.ROOT));
                    var bones = animation.getValue().getAsJsonObject().getAsJsonObject("bones");
                    var tracks = new ArrayList<Track>();
                    for (var bone : bones.entrySet()) {
                        var rotations = bone.getValue().getAsJsonObject().getAsJsonObject("rotation");
                        var keys = new ArrayList<Key>();
                        for (var point : rotations.entrySet()) {
                            var frame = point.getValue().getAsJsonObject();
                            var vector = frame.getAsJsonArray("vector");
                            keys.add(new Key(Float.parseFloat(point.getKey()), vector.get(0).getAsFloat(),
                                    vector.get(1).getAsFloat(), vector.get(2).getAsFloat(), frame.get("easing").getAsString()));
                        }
                        keys.sort(Comparator.comparingDouble(Key::time));
                        tracks.add(new Track(bone.getKey(), keys.toArray(Key[]::new)));
                    }
                    clips.put(stance, tracks.toArray(Track[]::new));
                }
            } catch (IOException | RuntimeException error) {
                System.getLogger(MenuPoses.class.getName()).log(System.Logger.Level.WARNING, "Error al leer las poses del menú", error);
            }
            return clips;
        }
    }
}
