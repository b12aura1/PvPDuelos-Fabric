package net.pvpduelos.client.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.pvpduelos.client.menu.TryPvPBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class PracticeTitleMixin {
    @Inject(method = "setTitle", at = @At("HEAD"), cancellable = true)
    private void capturePracticeTitle(Component title, CallbackInfo callback) {
        if (TryPvPBridge.receiveTitle(title)) callback.cancel();
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"), cancellable = true)
    private void capturePracticeSubtitle(Component subtitle, CallbackInfo callback) {
        if (TryPvPBridge.receiveSubtitle(subtitle)) callback.cancel();
    }
}
