package net.pvpduelos.client.mixin;

import net.minecraft.client.Minecraft;
import net.pvpduelos.client.menu.TryPvPBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MenuSwordMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void skipMenuSwordAttack(CallbackInfoReturnable<Boolean> callback) {
        if (TryPvPBridge.holdingMenuSword((Minecraft) (Object) this)) callback.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void skipMenuSwordHold(boolean attack, CallbackInfo callback) {
        if (attack && TryPvPBridge.holdingMenuSword((Minecraft) (Object) this)) callback.cancel();
    }
}
