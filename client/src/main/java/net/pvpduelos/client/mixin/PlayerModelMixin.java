package net.pvpduelos.client.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.pvpduelos.client.ui.MenuPoses;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tras la pose vanilla, añade las animaciones de los menús. Solo actúa sobre las copias de jugador de los menús
 * (identificador negativo, ver {@code Portrait}); los jugadores reales, también en combate, quedan intactos.
 */
@Mixin(PlayerModel.class)
abstract class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void pvpduelos$menuPose(AvatarRenderState state, CallbackInfo ci) {
        if (state.id < 0) MenuPoses.apply((PlayerModel) (Object) this, state);
    }
}
