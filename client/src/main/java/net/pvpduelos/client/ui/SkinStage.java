package net.pvpduelos.client.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Escenario de skin para los menús: se puede girar arrastrando (con inercia y vuelta suave al frente),
 * respira y adopta una pose según el modo. Replica lo que hace InventoryScreen pero con control del giro y la pose.
 */
public final class SkinStage {
    /** Pose del personaje en el escenario. */
    public enum Stance { IDLE, MACE, SPEAR, AXE, SWORD, UHC, CRYSTAL, WAVE, CHEER, CLAP, BOW, GUARD, BANNER, TROPHY, CHEST, NOD }

    private float yaw;
    private float velocity;
    private boolean pressed;
    private boolean dragged;
    private double pressX;
    private double lastX;
    private long lastMove;
    private long lastFrame = System.nanoTime();
    private long idleSince = System.nanoTime();

    public static Stance stanceFor(String modeCommand) {
        if (modeCommand == null) return Stance.IDLE;
        return switch (modeCommand) {
            case "mace" -> Stance.MACE;
            case "spear" -> Stance.SPEAR;
            case "axe" -> Stance.AXE;
            case "sword" -> Stance.SWORD;
            case "uhc" -> Stance.UHC;
            case "crystal" -> Stance.CRYSTAL;
            default -> Stance.IDLE;
        };
    }

    /** Pulsación dentro del escenario: empieza un posible arrastre. */
    public boolean press(double x, double y, int x1, int y1, int x2, int y2) {
        if (x < x1 || x >= x2 || y < y1 || y >= y2) return false;
        pressed = true;
        dragged = false;
        pressX = lastX = x;
        lastMove = System.nanoTime();
        velocity = 0f;
        return true;
    }

    public void drag(double x) {
        if (!pressed) return;
        long now = System.nanoTime();
        float dx = (float) (x - lastX);
        if (Math.abs(x - pressX) > 3) dragged = true;
        yaw += dx * 1.7f;
        float dt = Math.max(.004f, (now - lastMove) / 1_000_000_000f);
        velocity = Math.clamp(dx * 1.7f / dt, -900f, 900f);
        lastX = x;
        lastMove = now;
    }

    /** Suelta el ratón. Devuelve true si fue un clic sin arrastre. */
    public boolean release() {
        if (!pressed) return false;
        pressed = false;
        idleSince = System.nanoTime();
        if (System.nanoTime() - lastMove > 80_000_000L) velocity = 0f;
        return !dragged;
    }

    public boolean dragging() {
        return pressed && dragged;
    }

    private float spinTo = Float.NaN;

    /**
     * Fotograma de la entrada: desplazamiento en bloques, giro y pesos de las fases del gesto.
     * El retrato, el equipo y los efectos consumen el mismo fotograma.
     */
    public static final class Act {
        long startedAt;
        float t;
        float dx;
        public float dy;
        private float extraYaw;
        private float walkPos;
        private float walkSpeed;
        float motion;
        float load;
        float strike;
        float brace;
        float recover;
    }

    private static final float MACE_IMPACT = .50f;
    private static final float SPEAR_STEP = .42f;
    private static final float SPEAR_HIT = .36f;
    private static final float UHC_LAND = .62f;
    private static final float UHC_SCOOP = UHC_LAND + .30f;
    private static final float AXE_BLOCK = .12f;
    private static final float AXE_HIT = .55f;
    private static final float SWORD_FIRST = .20f;
    private static final float SWORD_SECOND = .48f;
    private static final ItemStack WATER_BUCKET = new ItemStack(Items.WATER_BUCKET);
    private static final ItemStack EMPTY_BUCKET = new ItemStack(Items.BUCKET);

    public Stance act;
    private long actStart;
    private int actEvents;
    private float nextTrailParticle;
    private final Act frame = new Act();

    public void perform(Stance stance, float motion) {
        if (motion <= 0f || stance == Stance.IDLE) {
            act = null;
            return;
        }
        act = stance;
        actStart = System.nanoTime();
        actEvents = 0;
        nextTrailParticle = 0f;
        velocity = 0f;
        spinTo = Float.NaN;
        idleSince = actStart;
    }

    private static float duration(Stance stance) {
        return switch (stance) {
            case MACE -> 1.16f;
            case SPEAR -> 1.04f;
            case UHC -> 1.42f;
            case AXE -> 1.10f;
            case SWORD -> .97f;
            case CRYSTAL -> CRYSTAL_END;
            case WAVE, CHEER, CLAP, BOW -> 1.20f;
            case GUARD, BANNER, TROPHY, CHEST -> .90f;
            case NOD -> .90f;
            default -> 0f;
        };
    }

    public ItemStack heldOverride(Act current) {
        if (current == null) return null;
        if (act == Stance.CRYSTAL) return crystalHeld(current.t);
        if (act != Stance.UHC || current.t > 1.18f) return null;
        return current.t < UHC_LAND || current.t >= UHC_SCOOP ? WATER_BUCKET : EMPTY_BUCKET;
    }

    private static float ease(float t) {
        return UiKit.ease(t);
    }

    private static float smooth(float time, float start, float end) {
        float p = Math.clamp((time - start) / (end - start), 0f, 1f);
        return p * p * (3f - 2f * p);
    }

    private static float impulse(float time, float start, float peak, float end) {
        return smooth(time, start, peak) * (1f - smooth(time, peak, end));
    }

    public Act act(float motion) {
        if (act == null) return null;
        float t = (System.nanoTime() - actStart) / 1_000_000_000f;
        if (motion <= 0f || t >= duration(act)) {
            act = null;
            return null;
        }
        Act f = frame;
        f.startedAt = actStart;
        f.t = t;
        f.motion = motion;
        f.dx = f.dy = f.extraYaw = f.walkPos = f.walkSpeed = 0f;
        f.load = f.strike = f.brace = f.recover = 0f;
        switch (act) {
            case MACE -> {
                float fall = Math.min(1f, t / MACE_IMPACT);
                f.load = 1f - smooth(t, .34f, MACE_IMPACT + .01f);
                f.strike = impulse(t, .34f, MACE_IMPACT, .76f);
                f.brace = impulse(t, .45f, .57f, .94f);
                f.dy = -3.4f * (1f - fall * fall) + .11f * f.brace;
                f.extraYaw = -24f * f.load + 13f * f.strike;
            }
            case SPEAR -> {
                float entry = Math.clamp(t / SPEAR_STEP, 0f, 1f);
                f.load = impulse(t, 0f, .20f, SPEAR_HIT);
                f.strike = impulse(t, .23f, SPEAR_HIT, .68f);
                f.brace = impulse(t, .37f, .49f, .77f);
                f.dx = -3.6f + 3.86f * entry * entry * (2f - entry);
                f.dx -= .26f * smooth(t, SPEAR_STEP, .94f);
                f.extraYaw = -66f * (1f - smooth(t, .37f, .94f));
                f.walkPos = t * 19f;
                f.walkSpeed = smooth(t, 0f, .08f) * (1f - smooth(t, .36f, .58f));
            }
            case AXE -> {
                f.brace = smooth(t, 0f, AXE_BLOCK) * (1f - smooth(t, .30f, .49f));
                f.load = impulse(t, .23f, .42f, AXE_HIT);
                f.strike = impulse(t, .43f, AXE_HIT, .91f);
                f.dx = -.20f * f.brace + .21f * f.strike;
                f.extraYaw = -15f * f.load + 25f * f.strike;
            }
            case SWORD -> {
                f.load = impulse(t, 0f, .10f, SWORD_FIRST);
                f.strike = impulse(t, .11f, SWORD_FIRST, .36f);
                f.recover = impulse(t, .33f, SWORD_SECOND, .78f);
                f.dx = .22f * f.strike - .18f * f.recover;
                f.extraYaw = -18f * f.load + 27f * f.strike - 26f * f.recover;
            }
            case UHC -> {
                float fall = Math.min(1f, t / UHC_LAND);
                f.load = impulse(t, .22f, .48f, UHC_LAND);
                f.strike = impulse(t, .47f, UHC_LAND, .79f);
                f.brace = impulse(t, .56f, .69f, 1.04f);
                f.recover = impulse(t, .81f, UHC_SCOOP, 1.19f);
                f.dy = -3.6f * (1f - fall * fall) + .13f * f.brace;
                f.extraYaw = 16f * (1f - fall) - 10f * f.recover;
            }
            case CRYSTAL -> {
                f.brace = impulse(t, PEARL_LAND - .04f, PEARL_LAND + .08f, PEARL_LAND + .38f);
                f.load = smooth(t, DRAW - .1f, DRAW + .22f) * (1f - smooth(t, SHOT + .34f, IMPACT + .95f));
                f.strike = impulse(t, SHOT, SHOT + .05f, SHOT + .31f);
                f.extraYaw = -14f * f.brace + 9f * f.strike;
                f.dx = .20f * f.brace - .13f * f.strike;
                f.dy = .10f * f.brace;
            }
            case CHEER -> {
                f.load = impulse(t, .08f, .32f, .92f);
                f.dy = -.42f * impulse(t, .08f, .32f, .62f);
            }
            case WAVE, CLAP, BOW -> f.load = impulse(t, 0f, .36f, 1.20f);
            case GUARD, BANNER, TROPHY, CHEST -> f.load = impulse(t, 0f, .32f, .90f);
            case NOD -> f.load = impulse(t, 0f, .18f, .90f);
            default -> {}
        }
        if (act == Stance.CRYSTAL && t < PEARL_LAND) {
            f.dy = -30f;
        } else {
            f.dy *= motion;
        }
        f.dx *= motion;
        f.extraYaw *= motion;
        f.walkSpeed *= motion;
        return f;
    }

    private static final float PEARL_LAND = .62f;
    private static final float DRAW = 1.05f;
    private static final float SHOT = 1.62f;
    private static final float IMPACT = 1.76f;
    private static final float CRACK_HOLD = 2.5f;
    private static final float CRYSTAL_END = IMPACT + CRACK_HOLD + .45f;
    private static final ItemStack PEARL = new ItemStack(Items.ENDER_PEARL);
    private static final ItemStack ARROW = new ItemStack(Items.ARROW);
    private static final ItemStack CROSSBOW = new ItemStack(Items.CROSSBOW);
    private static final ItemStack LOADED_CROSSBOW = new ItemStack(Items.CROSSBOW);

    static {
        LOADED_CROSSBOW.set(DataComponents.CHARGED_PROJECTILES,
                ChargedProjectiles.of(new ItemStack(Items.ARROW)));
    }

    private int boundsX1;
    private int boundsY1;
    private int boundsX2;
    private int boundsY2;

    /** Zona del escenario (la «lente» que se rompe en la entrada de Crystal). */
    public void bounds(int x1, int y1, int x2, int y2) {
        boundsX1 = x1;
        boundsY1 = y1;
        boundsX2 = x2;
        boundsY2 = y2;
    }

    private static final int RAYS = 14;
    private static final int STEPS = 6;
    private static final float[] crackAngle = new float[RAYS];
    private static final float[] crackReach = new float[RAYS];
    private static final float[][] crackWobble = new float[RAYS][STEPS + 1];

    static {
        var random = new Random(119_211L);
        for (int i = 0; i < RAYS; i++) {
            crackAngle[i] = (float) (i * Math.PI * 2 / RAYS + (random.nextFloat() - .5f) * .35f);
            crackReach[i] = .55f + random.nextFloat() * .55f;
            for (int k = 0; k <= STEPS; k++) crackWobble[i][k] = k == 0 ? 0f : (random.nextFloat() - .5f) * .16f;
        }
    }

    /** Punto k del rayo i de la grieta (k = 0 es el centro). */
    private float[] crackPoint(int i, int k, float ix, float iy, float reach, float grow) {
        float f = k / (float) STEPS * crackReach[i] * grow;
        double a = crackAngle[i] + crackWobble[i][k];
        return new float[] {ix + (float) Math.cos(a) * reach * f, iy + (float) Math.sin(a) * reach * f};
    }

    /** Lente rota: rayos desde el impacto, anillos quebrados, brillo del cristal y la flecha clavada. */
    private void renderCracks(GuiGraphics g, float ix, float iy, float px, float since, float fade) {
        if (boundsX2 - boundsX1 < 20) return;
        float grow = ease(since / .09f);
        float reach = (float) Math.hypot(boundsX2 - boundsX1, boundsY2 - boundsY1) * .75f;
        g.enableScissor(boundsX1, boundsY1, boundsX2, boundsY2);
        g.fill(boundsX1, boundsY1, boundsX2, boundsY2, UiKit.alpha(0xFFDDEBFF, .05f * fade));
        if (since < .12f) g.fill(boundsX1, boundsY1, boundsX2, boundsY2, UiKit.alpha(0xFFFFFFFF, .19f * fade * (1f - since / .12f)));
        UiKit.glow(g, ix, iy, px * 1.6f, UiKit.alpha(0xFFFFFFFF, .28f * fade));
        int shadow = UiKit.alpha(0xFF0A0C12, .55f * fade);
        int light = UiKit.alpha(0xFFF4F9FF, .9f * fade);
        int soft = UiKit.alpha(0xFFBFD8FF, .45f * fade);
        for (int i = 0; i < RAYS; i++) {
            for (int k = 0; k < STEPS; k++) {
                float[] a = crackPoint(i, k, ix, iy, reach, grow);
                float[] b = crackPoint(i, k + 1, ix, iy, reach, grow);
                UiKit.line(g, a[0] + 1, a[1] + 1, b[0] + 1, b[1] + 1, 1, shadow);
                UiKit.line(g, a[0], a[1], b[0], b[1], 1, k < 2 ? light : soft);
            }
        }
        int[] rings = {1, 2, 4};
        for (int ring : rings) {
            for (int i = 0; i < RAYS; i++) {
                if ((i + ring) % 3 == 0) continue;
                float[] a = crackPoint(i, ring, ix, iy, reach, grow);
                float[] b = crackPoint((i + 1) % RAYS, ring, ix, iy, reach, grow);
                UiKit.line(g, a[0], a[1], b[0], b[1], 1, ring == 1 ? light : soft);
            }
        }
        item(g, ARROW, ix, iy, px * 1.1f * (.85f + .15f * grow), (float) (Math.PI * .25));
        g.disableScissor();
    }

    /** Objeto vanilla dibujado centrado en (x, y) con {@code size} píxeles de lado. */
    private static void item(GuiGraphics g, ItemStack stack, float x, float y, float size, float spin) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        if (spin != 0f) g.pose().rotate(spin);
        g.pose().scale(size / 16f, size / 16f);
        g.renderItem(stack, -8, -8);
        g.pose().popMatrix();
    }

    /** Ballesta que usa el jugador en la entrada de Crystal (cargada hasta el disparo). */
    private ItemStack crystalHeld(float t) {
        if (t < PEARL_LAND + .3f || t > IMPACT + 1.0f) return null;
        return t < SHOT ? LOADED_CROSSBOW : CROSSBOW;
    }

    /** Perla que cae, llegada con partículas de portal, disparo, flecha hacia la cámara y lente rota. */
    private void crystalEffects(GuiGraphics g, float cx, float feet, float px, int accent, float motion, float t, boolean front) {
        UiParticles fx = UiParticles.SHARED;
        float chest = feet - px * 1.35f;
        if (front) impactLight(g, cx + px * .2f, chest, px, 0xFFFFDEAD, t - SHOT, .19f, motion);
        if (fire(1)) UiSound.stage(SoundEvents.ENDER_PEARL_THROW, 1f, .5f);
        if (t < PEARL_LAND) {
            if (!front) groundShadow(g, cx, feet, px, t / PEARL_LAND);
            if (front) {
                float p = t / PEARL_LAND;
                float y = feet - px * 4.2f + px * 4.0f * p * p;
                float x = cx + px * .6f * (1f - p);
                UiKit.glow(g, x, y, px * .55f, UiKit.alpha(0xFF9B4DFF, .45f));
                item(g, PEARL, x, y, px * .42f, t * 9f);
                if (trailParticle(t, .045f)) fx.emit(UiParticles.Kind.PORTAL, x, y, 0xFFB57BFF, 2, px * .25f, motion);
            }
            return;
        }
        if (fire(2)) {
            UiSound.stage(SoundEvents.PLAYER_TELEPORT, 1f, .5f);
            fx.emit(UiParticles.Kind.PORTAL, cx, feet - px * .9f, 0xFF9B4DFF, 46, px * .95f, motion);
            fx.emit(UiParticles.Kind.DUST, cx, feet - 1, 0xFF4A3D5C, 14, px * .35f, motion);
        }
        float landed = t - PEARL_LAND;
        if (front && landed < .35f) {
            float glow = 1f - landed / .35f;
            UiKit.glowEllipse(g, cx, feet - px, px * .9f, px * 1.4f, UiKit.alpha(0xFFB57BFF, .4f * glow));
        }
        if (front && landed < .6f && trailParticle(t, .085f)) fx.emit(UiParticles.Kind.PORTAL, cx, feet - px, 0xFF9B4DFF, 2, px * .7f, motion);
        if (t > DRAW + .1f && fire(4)) UiSound.stage(SoundEvents.CROSSBOW_LOADING_END.value(), 1f, .5f);
        if (t < SHOT) return;
        if (fire(8)) {
            UiSound.stage(SoundEvents.CROSSBOW_SHOOT, 1f, .6f);
            fx.emit(UiParticles.Kind.SMOKE, cx + px * .2f, chest, 0xFFCFCFD6, 7, px * .25f, motion);
            fx.emit(UiParticles.Kind.SPARK, cx + px * .2f, chest, 0xFFFFE2A8, 8, px * .3f, motion);
        }
        float shot = t - SHOT;
        if (front && shot < .08f) UiKit.glow(g, cx + px * .2f, chest, px * .7f, UiKit.alpha(0xFFFFF0C8, .6f * (1f - shot / .08f)));
        if (t < IMPACT) {
            if (front) {
                float p = (t - SHOT) / (IMPACT - SHOT);
                float size = px * (.35f + .8f * p * p);
                item(g, ARROW, cx + px * .2f * (1f - p), chest - px * .05f * p, size, (float) (Math.PI * .25));
            }
            return;
        }
        float since = t - IMPACT;
        if (fire(16)) {
            UiSound.stage(SoundEvents.GLASS_BREAK, 1f, .7f);
            UiSound.stage(SoundEvents.ARROW_HIT, .9f, .4f);
            fx.emit(UiParticles.Kind.SHARD, cx, chest, 0xFFBFD8FF, 34, px * .6f, motion);
        }
        float fade = since < CRACK_HOLD ? 1f : Math.max(0f, 1f - (since - CRACK_HOLD) / .45f);
        if (since >= CRACK_HOLD && fire(32)) {
            fx.emit(UiParticles.Kind.SHARD, cx, chest, 0xFFDDEBFF, 40, px * .9f, motion);
        }
        if (front && fade > 0f) renderCracks(g, cx, chest, px, since, fade);
    }

    private boolean trailParticle(float time, float interval) {
        if (time < nextTrailParticle) return false;
        nextTrailParticle = time + interval;
        return true;
    }

    private static void impactLight(GuiGraphics g, float x, float y, float size, int color, float age,
            float duration, float motion) {
        if (age < 0f || age >= duration) return;
        float peak = Math.min(1f, age / .035f);
        float fade = peak * (1f - ease(age / duration)) * motion;
        UiKit.glowEllipse(g, x, y, size * (1f + ease(age / duration)), size * .52f, UiKit.alpha(color, fade * .74f));
    }

    private boolean fire(int bit) {
        if ((actEvents & bit) != 0) return false;
        actEvents |= bit;
        return true;
    }

    /**
     * Efectos 2D de la entrada (sonidos, ondas, estelas, agua). {@code front} = false dibuja lo que va detrás del
     * personaje (suelo), true lo de delante. {@code px} son píxeles por bloque (la escala del escenario).
     */
    public void renderEffects(GuiGraphics g, float cx, float feet, float px, int accent, float motion, boolean front, Act f) {
        if (f == null || motion <= 0f) return;
        float t = f.t;
        UiParticles fx = UiParticles.SHARED;
        float bodyX = cx + f.dx * px;
        float bodyFeet = feet + f.dy * px;
        switch (act) {
            case MACE -> {
                if (t < MACE_IMPACT) {
                    if (front) fallStreaks(g, bodyX, bodyFeet, px, accent, t / MACE_IMPACT);
                    if (!front) groundShadow(g, cx, feet, px, 1f - (-f.dy / 3.4f));
                } else {
                    float since = t - MACE_IMPACT;
                    if (fire(1)) {
                        UiSound.stage(SoundEvents.MACE_SMASH_GROUND_HEAVY, 1f, .55f);
                        fx.emit(UiParticles.Kind.DUST, cx, feet - 1, 0xFF8A7A66, 34, px * .5f, motion);
                        fx.emit(UiParticles.Kind.DUST, cx, feet - 1, 0xFF6B6A6E, 16, px * .4f, motion);
                        fx.emit(UiParticles.Kind.SMOKE, cx, feet - px * .2f, 0xFFB8AE9E, 8, px * .45f, motion);
                        fx.emit(UiParticles.Kind.SPARK, cx, feet - px * .3f, UiKit.mix(accent, 0xFFFFFFFF, .4f), 8, px * .5f, motion);
                    }
                    if (!front) shockwave(g, cx, feet, px, accent, since / .55f);
                    else impactLight(g, cx, feet - px * .18f, px * 1.45f, accent, since, .26f, motion);
                }
            }
            case SPEAR -> {
                if (fire(1)) UiSound.stage(SoundEvents.SPEAR_USE.value(), 1.05f, .5f);
                if (t >= SPEAR_HIT && fire(2)) UiSound.stage(SoundEvents.SPEAR_ATTACK.value(), 1f, .55f);
                if (t > SPEAR_STEP && fire(4)) fx.emit(UiParticles.Kind.DUST, cx - px * .2f, feet - 1, 0xFF8A7A66, 18, px * .35f, motion);
                if (front && t < SPEAR_STEP && trailParticle(t, .055f)) fx.emit(UiParticles.Kind.DUST, bodyX - px * .3f, feet - 1, 0xFF8A7A66, 1, px * .2f, motion);
                if (front) impactLight(g, bodyX + px * .86f, bodyFeet - px * 1.22f, px, accent, t - SPEAR_HIT, .17f, motion);
                if (front && t < SPEAR_STEP + .2f) {
                    float strength = t < SPEAR_STEP ? 1f : 1f - (t - SPEAR_STEP) / .2f;
                    speedLines(g, bodyX, bodyFeet - px, px, accent, strength, t);
                    for (int i = 0; i < 3; i++) {
                        float pulse = (t - .1f - i * .09f) / .35f;
                        if (pulse <= 0f || pulse >= 1f) continue;
                        float r = px * (.35f + .9f * pulse);
                        float x = bodyX + px * (.6f + .5f * i * .3f);
                        g.pose().pushMatrix();
                        g.pose().translate(x, bodyFeet - px * 1.2f);
                        g.pose().scale(.35f, 1f);
                        UiKit.ring(g, 0, 0, r, 1.6f, UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .5f), .7f * (1f - pulse)));
                        g.pose().popMatrix();
                    }
                }
                if (!front && t > .38f && t < .9f) {
                    float dust = (t - .38f) / .52f;
                    g.pose().pushMatrix();
                    g.pose().translate(cx - px * .4f * dust, feet);
                    g.pose().scale(1f, .28f);
                    UiKit.ring(g, 0, 0, px * (.6f + .9f * dust), px * 4f, UiKit.alpha(0xFF8A7A66, .25f * (1f - dust)));
                    g.pose().popMatrix();
                }
            }
            case UHC -> {
                if (t < UHC_LAND) {
                    if (front) fallStreaks(g, bodyX, bodyFeet, px, 0xFF7FC8FF, t / UHC_LAND);
                    if (!front) groundShadow(g, cx, feet, px, 1f - (-f.dy / 3.6f));
                } else {
                    float since = t - UHC_LAND;
                    if (fire(1)) {
                        UiSound.stage(SoundEvents.BUCKET_EMPTY, 1f, .6f);
                        UiSound.stage(SoundEvents.GENERIC_SPLASH, 1.2f, .35f);
                        fx.emit(UiParticles.Kind.DROP, cx, feet - 2, 0xFF5AB4FF, 40, px * .5f, motion);
                        fx.emit(UiParticles.Kind.DROP, cx, feet - 2, 0xFF9FD8FF, 18, px * .3f, motion);
                    }
                    if (t >= UHC_SCOOP && fire(2)) {
                        UiSound.stage(SoundEvents.BUCKET_FILL, 1f, .45f);
                        fx.emit(UiParticles.Kind.DROP, cx + px * .3f, feet - 2, 0xFF7FC8FF, 8, px * .2f, motion);
                    }
                    if (front) impactLight(g, cx, feet - px * .12f, px * 1.25f, 0xFF7FC8FF, since, .24f, motion);
                    water(g, cx, feet, px, since, front);
                }
            }
            case AXE -> {
                if (t >= AXE_BLOCK && fire(1)) UiSound.stage(SoundEvents.SHIELD_BLOCK.value(), 1f, .4f);
                if (t >= AXE_HIT && fire(2)) {
                    UiSound.stage(SoundEvents.PLAYER_ATTACK_STRONG, .9f, .55f);
                    fx.emit(UiParticles.Kind.SPARK, bodyX + px * .5f, feet - px * .9f, 0xFFFFD8A0, 12, px * .45f, motion);
                    fx.emit(UiParticles.Kind.DUST, bodyX + px * .5f, feet - px * .9f, 0xFF9A7346, 12, px * .3f, motion);
                }
                if (front) {
                    impactLight(g, bodyX - px * .42f, feet - px * 1.18f, px * .7f, 0xFFE8BD85, t - AXE_BLOCK, .16f, motion);
                    impactLight(g, bodyX + px * .54f, feet - px * .92f, px, accent, t - AXE_HIT, .22f, motion);
                }
                if (front && t >= AXE_HIT && t < AXE_HIT + .3f)
                    slash(g, bodyX, feet - px, px, accent, (t - AXE_HIT) / .3f, true);
            }
            case CRYSTAL -> crystalEffects(g, cx, feet, px, accent, motion, t, front);
            case SWORD -> {
                if (t >= SWORD_FIRST && fire(1)) {
                    UiSound.stage(SoundEvents.PLAYER_ATTACK_SWEEP, 1.05f, .5f);
                    fx.emit(UiParticles.Kind.SPARK, bodyX + px * .7f, feet - px * 1.1f, 0xFFF2F2F2, 7, px * .35f, motion);
                }
                if (t >= SWORD_SECOND && fire(2)) {
                    UiSound.stage(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, .5f);
                    fx.emit(UiParticles.Kind.SPARK, bodyX - px * .7f, feet - px * 1.1f, 0xFFF2F2F2, 7, px * .35f, motion);
                }
                if (front) {
                    impactLight(g, bodyX + px * .65f, feet - px * 1.12f, px * .9f, accent, t - SWORD_FIRST, .15f, motion);
                    impactLight(g, bodyX - px * .65f, feet - px * 1.12f, px * .9f, accent, t - SWORD_SECOND, .18f, motion);
                }
                if (front && t >= SWORD_FIRST && t < SWORD_FIRST + .24f)
                    slash(g, bodyX, feet - px, px, accent, (t - SWORD_FIRST) / .24f, false);
                if (front && t >= SWORD_SECOND && t < SWORD_SECOND + .28f)
                    slash(g, bodyX, feet - px, px, accent, (t - SWORD_SECOND) / .28f, true);
            }
            default -> {}
        }
    }

    /** Estelas verticales de caída alrededor del cuerpo. */
    private static void fallStreaks(GuiGraphics g, float x, float feet, float px, int color, float progress) {
        float strength = .3f + .7f * progress;
        for (int i = 0; i < 7; i++) {
            float offset = ((i * 37) % 11 - 5) / 5f;
            float sx = x + offset * px * .75f;
            float length = px * (.9f + ((i * 13) % 5) * .25f) * strength;
            float top = feet - px * 2.1f - length + ((i * 29) % 7) * px * .08f;
            g.fillGradient(Math.round(sx), Math.round(top), Math.round(sx) + 1, Math.round(top + length),
                    0, UiKit.alpha(UiKit.mix(color, 0xFFFFFFFF, .4f), .55f * strength));
        }
    }

    /** Sombra en el suelo que crece al acercarse la caída. */
    private static void groundShadow(GuiGraphics g, float cx, float feet, float px, float closeness) {
        g.pose().pushMatrix();
        g.pose().translate(cx, feet);
        g.pose().scale(1f, .3f);
        UiKit.ring(g, 0, 0, px * (.25f + .45f * closeness), px * 4f, UiKit.alpha(0xFF000000, .15f + .35f * closeness));
        g.pose().popMatrix();
    }

    /** Onda expansiva y grietas del golpe del mazo. */
    private static void shockwave(GuiGraphics g, float cx, float feet, float px, int accent, float p) {
        if (p >= 1f) return;
        float e = ease(p);
        g.pose().pushMatrix();
        g.pose().translate(cx, feet);
        g.pose().scale(1f, .3f);
        UiKit.ring(g, 0, 0, px * (.5f + 2.2f * e), 2.5f + 3f * (1f - e), UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .35f), .8f * (1f - p)));
        UiKit.ring(g, 0, 0, px * (.3f + 1.4f * e), px * 4f, UiKit.alpha(accent, .18f * (1f - p)));
        g.pose().popMatrix();
        int crack = UiKit.alpha(0xFF2A2220, .7f * (1f - p));
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + .3;
            float len = px * (.5f + .25f * (i % 3)) * Math.min(1f, p * 4f);
            UiKit.line(g, cx, feet, cx + (float) Math.cos(a) * len, feet + (float) Math.sin(a) * len * .3f, 1, crack);
        }
    }

    /** Charco y salpicadura del water drop. */
    private static void water(GuiGraphics g, float cx, float feet, float px, float since, boolean front) {
        float spread = ease(since / .35f);
        float fade = since < .3f ? 1f : Math.max(0f, 1f - (since - .3f) / .5f);
        if (fade <= 0f) return;
        if (!front) {
            g.pose().pushMatrix();
            g.pose().translate(cx, feet);
            g.pose().scale(1f, .28f);
            UiKit.ring(g, 0, 0, px * (.4f + 1.1f * spread), px * 4f, UiKit.alpha(0xFF2F7FD6, .45f * fade));
            UiKit.ring(g, 0, 0, px * (.4f + 1.1f * spread), 2f, UiKit.alpha(0xFFBFE6FF, .7f * fade));
            g.pose().popMatrix();
            return;
        }
        float rise = since < .18f ? ease(since / .18f) : Math.max(0f, 1f - (since - .18f) / .3f);
        if (rise > 0f) {
            int top = Math.round(feet - px * 1.3f * rise);
            UiKit.beam(g, cx, top, Math.round(feet), px * .55f, 0xFF5AB4FF, .1f * fade, .45f * fade);
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.PI + i * Math.PI / 7;
            float r = px * (.3f + .9f * spread);
            float dropY = feet + (float) Math.sin(a) * px * .9f * (1f - spread) - px * .2f;
            UiKit.ring(g, cx + (float) Math.cos(a) * r, dropY, 1.6f, 1.6f, UiKit.alpha(0xFFBFE6FF, .9f * fade));
        }
    }

    /** Estelas horizontales de velocidad por detrás de la embestida. */
    private static void speedLines(GuiGraphics g, float x, float y, float px, int accent, float strength, float t) {
        if (strength <= 0f) return;
        for (int i = 0; i < 8; i++) {
            float row = y + (((i * 31) % 9) - 4) * px * .22f;
            float length = px * (1.4f + ((i * 17) % 5) * .35f);
            int end = Math.round(x - px * .3f - ((i * 7) % 3) * px * .15f);
            UiKit.fadeLine(g, end - Math.round(length), end, Math.round(row),
                    UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .5f), .65f * strength), .9f, .05f);
        }
    }

    /** Arco del tajo (barrido de espada o golpe de hacha). */
    private static void slash(GuiGraphics g, float x, float y, float px, int accent, float p, boolean backhand) {
        if (p <= 0f || p >= 1f) return;
        float e = ease(p);
        float head = backhand ? .15f + .5f * e : .85f - .5f * e;
        float tail = backhand ? Math.max(.1f, head - .22f) : Math.min(.9f, head + .22f);
        float from = Math.min(head, tail);
        float to = Math.max(head, tail);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(1f, .55f);
        UiKit.arcs(g, 0, 0, px * 1.25f, 2.6f, new float[] {0f, from, to, 1.0001f},
                new int[] {0, 0, UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .65f), .85f * (1f - p)), 0});
        g.pose().popMatrix();
    }

    /** Velocidad de giro (grados/s) del último {@link #update}; la recoge el siguiente {@link #render}. */
    private static float pendingSpin;

    private float spinRate;
    private float spinYaw = Float.NaN;

    /** Avanza la inercia y, tras un rato quieto, devuelve la skin al frente. Devuelve el giro actual en grados. */
    public float update(float motion) {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - lastFrame) / 1_000_000_000f);
        float result = advance(now, dt);
        // Velocidad de giro suavizada; MenuPoses la usa para la inercia del cuerpo.
        if (dt > 0f && !Float.isNaN(spinYaw)) {
            float rate = (yaw - spinYaw) / dt;
            spinRate += (rate - spinRate) * (1f - (float) Math.exp(-dt * 12f));
        }
        spinYaw = yaw;
        pendingSpin = motion > 0f ? spinRate : 0f;
        return result;
    }

    private float advance(long now, float dt) {
        lastFrame = now;
        if (pressed) {
            spinTo = Float.NaN;
            return yaw;
        }
        if (!Float.isNaN(spinTo)) {
            yaw += (spinTo - yaw) * (1f - (float) Math.exp(-5.5f * dt));
            if (Math.abs(spinTo - yaw) < .5f) {
                yaw = spinTo;
                spinTo = Float.NaN;
            }
            idleSince = now;
            return yaw;
        }
        yaw += velocity * dt;
        velocity *= (float) Math.exp(-3.2f * dt);
        if (Math.abs(velocity) < 8f) {
            velocity = 0f;
            if ((now - idleSince) / 1_000_000_000f > 2.2f) {
                float target = Math.round(yaw / 360f) * 360f;
                yaw += (target - yaw) * (1f - (float) Math.exp(-2.4f * dt));
            }
        } else {
            idleSince = now;
        }
        return yaw;
    }

    /**
     * Dibuja la entidad mirando al ratón, como el inventario de Minecraft: el cuerpo gira hacia el cursor y la cabeza
     * lo sigue. {@code extraYaw} se suma al giro del cuerpo (arrastre del jugador, balanceo).
     */
    /** Mirada suavizada por skin: x, y y el instante del último fotograma. */
    private static final Map<Integer, float[]> LOOKS = new LinkedHashMap<>(64, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, float[]> eldest) {
            return size() > 32;
        }
    };

    private static final long CLOCK_ZERO = System.nanoTime();

    /** Segundos desde que se cargó la clase (cabe en un float sin perder precisión). */
    private static float clock() {
        return (System.nanoTime() - CLOCK_ZERO) / 1_000_000_000f;
    }

    public static void renderLookingAt(GuiGraphics g, int x1, int y1, int x2, int y2, float scale, float yOffset,
            LivingEntity entity, float extraYaw, float mouseX, float mouseY, Stance stance, float time) {
        renderLookingAt(g, x1, y1, x2, y2, scale, yOffset, entity, extraYaw, mouseX, mouseY, stance, time, null);
    }

    public static void renderLookingAt(GuiGraphics g, int x1, int y1, int x2, int y2, float scale, float yOffset,
            LivingEntity entity, float extraYaw, float mouseX, float mouseY, Stance stance, float time, Act act) {
        float cx = (x1 + x2) / 2f;
        float eyeY = y1 + (y2 - y1) * .32f;
        float[] gaze = LOOKS.computeIfAbsent(entity.getId(), id -> new float[] {mouseX, mouseY, clock()});
        float now = clock();
        float dt = Math.min(.1f, now - gaze[2]);
        gaze[2] = now;
        // La mirada sigue al ratón con un poco de retraso, como un movimiento de ojos y cuello real.
        float follow = UiKit.motion(Minecraft.getInstance()) <= 0f ? 1f : 1f - (float) Math.exp(-dt * 9f);
        gaze[0] += (mouseX - gaze[0]) * follow;
        gaze[1] += (mouseY - gaze[1]) * follow;
        float ax = (float) Math.atan((cx - gaze[0]) / 40f);
        float ay = (float) Math.atan((eyeY - gaze[1]) / 40f);
        // Durante la entrada la mirada se relaja para que mande el movimiento.
        float look = act == null ? 1f : 1f - .65f * act.motion
                * Math.max(Math.max(act.load, act.strike), Math.max(act.brace, act.recover));
        render(g, x1, y1, x2, y2, scale, yOffset, entity, extraYaw + ax * 20f * look, ax * 20f / 28f * look,
                ay * 20f / 18f * look, stance, time, act);
    }

    /**
     * Dibuja {@code entity} en el rectángulo. {@code yaw} gira el cuerpo, {@code lookX/lookY} orientan la cabeza
     * (−1..1) y {@code time} anima la respiración y los gestos de la pose.
     */
    public static void render(GuiGraphics g, int x1, int y1, int x2, int y2, float scale, float yOffset,
            LivingEntity entity, float yaw, float lookX, float lookY, Stance stance, float time) {
        render(g, x1, y1, x2, y2, scale, yOffset, entity, yaw, lookX, lookY, stance, time, null);
    }

    public static void render(GuiGraphics g, int x1, int y1, int x2, int y2, float scale, float yOffset,
            LivingEntity entity, float yaw, float lookX, float lookY, Stance stance, float time, Act act) {
        if (act != null) yaw += act.extraYaw;
        float motion = UiKit.motion(Minecraft.getInstance());
        boolean animated = entity instanceof Portrait portrait && portrait.animate(stance, act, motion);
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderer<? super LivingEntity, ?> renderer = dispatcher.getRenderer(entity);
        float partial = animated ? act.t * 20f % 1f : 1f;
        EntityRenderState state = renderer.createRenderState(entity, partial);
        state.lightCoords = 15728880;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        if (state instanceof AvatarRenderState avatar) avatar.scoreText = null;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180f + yaw;
            living.yRot = Math.clamp(lookX, -1f, 1f) * 28f;
            living.xRot = living.pose == Pose.FALL_FLYING ? 0f : -Math.clamp(lookY, -1f, 1f) * 18f;
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1f;
            living.ageInTicks = time * 20f;
            living.walkAnimationSpeed = 0f;
            if (act != null) {
                living.walkAnimationPos = act.walkPos;
                living.walkAnimationSpeed = act.walkSpeed;
            }
        }
        if (state instanceof ArmedEntityRenderState armed) applyStance(armed);
        if (animated) MenuPoses.clear(entity.getId());
        else MenuPoses.plan(entity.getId(), time, act, stance, motion);
        MenuPoses.spin(entity.getId(), pendingSpin);
        pendingSpin = 0f;
        Quaternionf view = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf tilt = new Quaternionf().rotateX(Math.clamp(lookY, -1f, 1f) * 6f * ((float) Math.PI / 180f));
        view.mul(tilt);
        Vector3f translation = new Vector3f(act == null ? 0f : act.dx, state.boundingBoxHeight / 2f + yOffset + (act == null ? 0f : act.dy), 0f);
        // Minecraft dibuja la entidad en una capa aparte que ignora la transformación actual (paralaje, escalas,
        // desplazamientos del panel). Se convierte la zona y la escala al espacio real de la pantalla para que la
        // skin quede siempre dentro de su marco.
        var pose = g.pose();
        Vector2f a = pose.transformPosition(new Vector2f(x1, y1));
        Vector2f b = pose.transformPosition(new Vector2f(x2, y2));
        float poseScale = (float) Math.hypot(pose.m00(), pose.m01());
        g.submitEntityRenderState(state, scale * poseScale, translation, view, tilt,
                Math.round(Math.min(a.x, b.x)), Math.round(Math.min(a.y, b.y)),
                Math.round(Math.max(a.x, b.x)), Math.round(Math.max(a.y, b.y)));
    }

    private static void applyStance(ArmedEntityRenderState state) {
        state.attackTime = 0f;
        boolean right = state.rightHandItemStack != null && !state.rightHandItemStack.isEmpty();
        boolean left = state.leftHandItemStack != null && !state.leftHandItemStack.isEmpty();
        state.rightArmPose = right ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
        state.leftArmPose = left ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
    }

    /** Peana elíptica con borde del color del modo y un anillo de partículas que orbitan alrededor de los pies. */
    public static void pedestal(GuiGraphics g, float cx, float cy, float radius, int accent, float time, float motion, boolean front) {
        if (!front) {
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().scale(1f, .3f);
            UiKit.ring(g, 0, 3, radius + 4, radius + 4, 0x50000000);
            UiKit.ring(g, 0, 0, radius, radius, UiKit.mix(UiKit.PANEL_SHADE, accent, .22f));
            UiKit.ring(g, 0, 0, radius * .72f, radius * .72f, UiKit.alpha(accent, .16f));
            UiKit.ring(g, 0, 0, radius, 2.2f, UiKit.alpha(accent, .75f));
            g.pose().popMatrix();
        }
        int dots = 12;
        float spin = motion > 0f ? time * 1.1f : 0f;
        for (int i = 0; i < dots; i++) {
            double a = spin + i * Math.PI * 2 / dots;
            float sin = (float) Math.sin(a);
            if ((sin > 0f) != front) continue;
            float px = cx + (float) Math.cos(a) * (radius + 2f);
            float lift = motion > 0f ? 2.5f * (float) Math.sin(time * 2.3f + i) : 0f;
            float py = cy + sin * (radius + 2f) * .3f - 3f - lift;
            float depth = .45f + .55f * (sin + 1f) / 2f;
            int c = UiKit.alpha(UiKit.mix(accent, 0xFFFFFFFF, .35f), .85f * depth);
            int x = Math.round(px);
            int y = Math.round(py);
            g.fill(x, y, x + 1 + (i % 3 == 0 ? 1 : 0), y + 1 + (i % 3 == 0 ? 1 : 0), c);
        }
    }
}
