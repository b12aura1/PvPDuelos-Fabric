package net.pvpduelos.client.mixin;

import net.minecraft.client.Options;
import net.pvpduelos.client.ui.MenuBlur;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** El radio de desenfoque de los menús sigue la entrada y la salida de los paneles de PvPDuelos. */
@Mixin(Options.class)
abstract class MenuBlurMixin {
    @Inject(method = "getMenuBackgroundBlurriness()I", at = @At("RETURN"), cancellable = true)
    private void pvpduelos$rampBlur(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(MenuBlur.scale(cir.getReturnValue()));
    }
}
