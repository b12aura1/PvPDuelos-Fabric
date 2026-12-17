package net.pvpduelos.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.menu.PracticeChrome;
import net.pvpduelos.client.menu.TryPvPBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class PracticeBackgroundMixin {
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void drawInventoryBackdrop(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                       float delta, CallbackInfo info) {
        if (!PracticeChrome.isPracticeInventory((Screen) (Object) this)) return;
        if (ClientSettings.extraEffects() && Minecraft.getInstance().options.getMenuBackgroundBlurriness() > 0) {
            graphics.blurBeforeThisStratum();
        }
        info.cancel();
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void drawPracticePanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        Screen screen = (Screen) (Object) this;
        if (TryPvPBridge.usesPracticeTheme(screen)) PracticeChrome.drawDialog(screen, graphics);
    }
}
