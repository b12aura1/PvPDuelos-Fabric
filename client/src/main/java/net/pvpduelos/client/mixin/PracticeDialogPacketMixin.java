package net.pvpduelos.client.mixin;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.pvpduelos.client.menu.TryPvPBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class PracticeDialogPacketMixin {
    @Inject(method = "handleShowDialog", at = @At("RETURN"))
    private void pvpduelos$showPracticeDialog(CallbackInfo callback) {
        TryPvPBridge.showPracticeDialog();
    }

    @Inject(method = "handleClearDialog", at = @At("RETURN"))
    private void pvpduelos$clearPracticeDialog(CallbackInfo callback) {
        TryPvPBridge.clearPracticeDialog();
    }
}
