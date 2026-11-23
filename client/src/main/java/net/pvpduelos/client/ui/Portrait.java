package net.pvpduelos.client.ui;

import com.mojang.authlib.GameProfile;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.enums.PlayState;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Copia de un jugador solo para dibujarla en menús. Minecraft no le pinta nametag ni la línea de rango
 * (el renderizador oculta el nombre de quien es «invisible para» el jugador local); el cuerpo se dibuja
 * igual porque la entidad no es invisible.
 */
public final class Portrait extends RemotePlayer {
    /** Identificadores negativos: nunca coinciden con entidades del servidor (las poses de menú se aplican solo a estos). */
    private static final AtomicInteger NEXT_ID = new AtomicInteger(-1000);

    private PlayerAnimationController menuAnimation;
    private SkinStage.Stance animatedStance;
    private long animationStartedAt;
    private int animationTick;

    public Portrait(ClientLevel level, GameProfile profile) {
        super(level, profile);
        setId(NEXT_ID.getAndDecrement());
    }

    /** Pone el objeto solo si es distinto del que ya lleva: los menús lo llaman en cada fotograma. */
    public void equip(EquipmentSlot slot, ItemStack stack) {
        ItemStack value = stack == null ? ItemStack.EMPTY : stack;
        ItemStack current = getItemBySlot(slot);
        if (current == value || current.isEmpty() && value.isEmpty()) return;
        setItemSlot(slot, value);
    }

    /** Los retratos no forman parte del nivel. Avanza PAL con el mismo reloj que los efectos del escenario. */
    boolean animate(SkinStage.Stance stance, SkinStage.Act act, float motion) {
        if (act == null || motion < .99f || stance == SkinStage.Stance.IDLE) {
            if (animatedStance != null && menuAnimation != null) menuAnimation.stop();
            animatedStance = null;
            return false;
        }
        if (animatedStance != stance || act.startedAt != animationStartedAt) {
            var manager = PlayerAnimationAccess.getPlayerAnimManager(this);
            if (menuAnimation != null) manager.removeLayer(menuAnimation);
            menuAnimation = new PlayerAnimationController(this, (controller, state, setter) -> PlayState.STOP);
            manager.addAnimLayer(1000, menuAnimation);
            Identifier id = Identifier.fromNamespaceAndPath("pvpduelos", stance.name().toLowerCase(Locale.ROOT));
            animatedStance = stance;
            animationStartedAt = act.startedAt;
            animationTick = 0;
            if (!menuAnimation.triggerAnimation(id)) {
                manager.removeLayer(menuAnimation);
                menuAnimation = null;
            }
        }
        if (menuAnimation == null) return false;
        float ticks = act.t * 20f;
        int wholeTicks = (int) ticks;
        while (animationTick < wholeTicks) {
            menuAnimation.tick(new AnimationData(0f, 0f, false));
            animationTick++;
        }
        menuAnimation.setupAnim(new AnimationData(0f, ticks - wholeTicks, false));
        return menuAnimation.isActive();
    }

    @Override
    public boolean isInvisibleTo(Player player) {
        return true;
    }
}
