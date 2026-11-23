package net.pvpduelos.client.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.item.Items;

/**
 * Animaciones procedurales de las skins de los menús (nunca de jugadores reales): respiración, peso que cambia de
 * pierna, brazos sueltos, una forma de sostener cada arma y gestos durante las entradas de modo (brazos que se
 * agitan al caer, equilibrio al aterrizar, cuerpo inclinado al embestir). Todo son pequeños giros sobre la pose
 * vanilla, en radianes.
 */
public final class MenuPoses {
    private MenuPoses() {}

    private record Plan(float time, float motion, float load, float strike, float brace,
                        float recover, float airborne, SkinStage.Stance stance) {}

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
        Plan next = act == null ? new Plan(time, motion, 0f, 0f, 0f, 0f, 0f, stance)
                : new Plan(time, motion, act.load, act.strike, act.brace, act.recover,
                        Math.clamp(-act.dy / 1.5f, 0f, 1f), stance);
        Blend blend = PLANS.get(id);
        if (blend == null || motion == 0f) {
            PLANS.put(id, new Blend(next, null, 0L));
        } else if (blend.current().stance() != stance) {
            PLANS.put(id, new Blend(next, blend.current(), System.nanoTime()));
        } else {
            PLANS.put(id, new Blend(next, blend.previous(), blend.changedAt()));
        }
    }

    static void clear(int id) {
        PLANS.remove(id);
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
        if (blend == null) return;
        Plan pose = blend.current();
        float breath = (float) Math.sin(pose.time() * 2f) * pose.motion();
        float sway = (float) Math.sin(pose.time() * .9f) * pose.motion();
        model.body.zRot += .027f * sway;
        model.head.zRot -= .02f * sway;
        model.head.xRot += .035f * breath;
        model.rightArm.zRot += .055f + .023f * breath;
        model.leftArm.zRot -= .055f + .023f * breath;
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
        float weight = blend.previous() == null ? 1f : UiKit.ease((System.nanoTime() - blend.changedAt()) / 180_000_000f);
        if (weight < 1f) applyStance(model, state, blend.previous(), 1f - weight);
        applyStance(model, state, pose, weight);
    }

    private static void applyStance(PlayerModel model, AvatarRenderState state, Plan pose, float weight) {
        float motion = pose.motion();
        float load = pose.load() * motion;
        float hit = pose.strike() * motion;
        float brace = pose.brace() * motion;
        float recover = pose.recover() * motion;
        float air = pose.airborne();
        switch (pose.stance()) {
            case MACE -> {
                model.rightArm.xRot += (.16f - 2.15f * load - .72f * hit) * weight;
                model.rightArm.zRot += (.17f + .30f * load) * weight;
                model.leftArm.zRot -= (.62f * air + .32f * brace) * weight;
                model.body.xRot += (-.16f * load + .48f * hit + .23f * brace) * weight;
                model.head.xRot += (.21f * hit) * weight;
                model.leftLeg.xRot -= (.36f * air + .22f * brace) * weight;
                model.rightLeg.xRot += (.23f * air - .16f * brace) * weight;
            }
            case SPEAR -> {
                model.rightArm.xRot += (-.28f + .47f * load - 1.24f * hit) * weight;
                model.rightArm.yRot -= (.22f - .30f * load) * weight;
                model.leftArm.xRot += (.35f * hit - .39f * brace) * weight;
                model.body.xRot += (.16f + .24f * hit - .12f * brace) * weight;
                model.head.xRot -= (.18f * hit) * weight;
                model.leftLeg.xRot -= (.36f * brace) * weight;
                model.rightLeg.xRot += (.35f * brace) * weight;
            }
            case AXE -> {
                boolean shield = state.leftHandItemStack != null && state.leftHandItemStack.is(Items.SHIELD);
                model.leftArm.xRot -= ((shield ? .32f : .09f) + .99f * brace) * weight;
                model.leftArm.yRot += ((shield ? .37f : .09f) + .46f * brace) * weight;
                model.rightArm.xRot += (.12f - 2.12f * load - .87f * hit) * weight;
                model.rightArm.zRot += (.11f + .66f * load - .36f * hit) * weight;
                model.body.yRot += (-.22f * load + .41f * hit) * weight;
                model.body.xRot += (.23f * brace + .21f * hit) * weight;
                model.leftLeg.xRot -= (.27f * brace) * weight;
                model.rightLeg.xRot += (.24f * hit) * weight;
            }
            case SWORD -> {
                model.rightArm.xRot -= (.21f + .70f * load + .74f * hit + .88f * recover) * weight;
                model.rightArm.yRot += (-.20f + .64f * load - 1.02f * hit + .74f * recover) * weight;
                model.rightArm.zRot += (.15f + .45f * load + .42f * recover) * weight;
                model.leftArm.xRot += (.43f * hit - .35f * recover) * weight;
                model.body.yRot += (-.24f * load + .49f * hit - .49f * recover) * weight;
                model.head.yRot -= (.22f * (hit - recover)) * weight;
                model.rightLeg.xRot -= (.25f * hit) * weight;
                model.leftLeg.xRot -= (.25f * recover) * weight;
            }
            case UHC -> {
                model.rightArm.xRot -= (.34f + .57f * load + .68f * hit + .46f * recover) * weight;
                model.rightArm.zRot += (.15f + .26f * recover) * weight;
                model.leftArm.zRot -= (.79f * air + .28f * brace) * weight;
                model.body.xRot += (.31f * hit + .24f * brace + .47f * recover) * weight;
                model.head.xRot += (.19f * hit + .21f * recover) * weight;
                model.leftLeg.xRot -= (.33f * air + .20f * brace) * weight;
                model.rightLeg.xRot += (.26f * air - .19f * brace) * weight;
            }
            case CRYSTAL -> {
                model.rightArm.xRot -= (.41f + .83f * load + .29f * hit) * weight;
                model.leftArm.xRot -= (.15f + 1.06f * load + .22f * hit) * weight;
                model.rightArm.yRot -= (.22f * load) * weight;
                model.leftArm.yRot += (.48f * load) * weight;
                model.body.xRot += (.37f * brace - .13f * hit) * weight;
                model.head.xRot -= (.17f * hit) * weight;
                model.leftLeg.xRot -= (.22f * brace) * weight;
                model.rightLeg.xRot += (.24f * brace) * weight;
            }
            case WAVE, BANNER -> {
                model.rightArm.xRot -= 1.9f * load * weight;
                model.rightArm.zRot += (.30f + .24f * (float) Math.sin(pose.time() * 21f)) * load * weight;
            }
            case CHEER, TROPHY -> {
                model.rightArm.xRot -= 2.1f * load * weight;
                if (pose.stance() == SkinStage.Stance.CHEER) model.leftArm.xRot -= 2.1f * load * weight;
            }
            case CLAP, CHEST, GUARD -> {
                model.rightArm.xRot -= 1.2f * load * weight;
                model.leftArm.xRot -= .9f * load * weight;
                float close = pose.stance() == SkinStage.Stance.CLAP ? .22f + .20f * (float) Math.sin(pose.time() * 23f) : .22f;
                model.rightArm.yRot -= close * load * weight;
                model.leftArm.yRot += close * load * weight;
            }
            case NOD -> {
                // Asentir: la cabeza baja y sube dos veces y el cuerpo acompaña apenas.
                model.head.xRot += .38f * (float) Math.abs(Math.sin(pose.time() * 8f)) * load * weight;
                model.body.xRot += .04f * load * weight;
            }
            case BOW -> {
                model.body.xRot += .53f * load * weight;
                model.head.xRot += .18f * load * weight;
            }
            case IDLE -> {
                model.rightLeg.yRot += (.05f) * weight;
                model.leftLeg.zRot -= (.04f) * weight;
            }
        }
    }
}
