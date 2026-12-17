package net.pvpduelos.client.mixin;

import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.dialog.body.DialogBodyHandlers;
import net.minecraft.server.dialog.body.DialogBody;
import net.pvpduelos.client.menu.PracticeCard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DialogBodyHandlers.class)
abstract class DialogBodyMixin {
    @Inject(method = "createBodyElement", at = @At("HEAD"), cancellable = true)
    private static void replacePracticeRow(DialogScreen<?> screen, DialogBody body,
                                           CallbackInfoReturnable<LayoutElement> info) {
        PracticeCard card = PracticeCard.create(screen, body);
        if (card != null) info.setReturnValue(card);
    }
}

