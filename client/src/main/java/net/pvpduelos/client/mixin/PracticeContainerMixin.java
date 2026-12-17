package net.pvpduelos.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.pvpduelos.client.menu.PracticeSelector;
import net.pvpduelos.client.menu.PracticeChrome;
import net.pvpduelos.client.ClientSettings;
import net.pvpduelos.client.ui.MenuBlur;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.pvpduelos.client.menu.PracticeChrome;
import net.pvpduelos.client.menu.TryPvPBridge;
import net.pvpduelos.client.ui.UiKit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
abstract class PracticeContainerMixin implements MenuBlur {
    @Unique private PracticeSelector pvpduelos$selector;
    @Shadow protected abstract void slotClicked(Slot slot, int index, int button, ContainerInput type);

    @Override
    public float blurFactor() {
        var client = Minecraft.getInstance();
        if (!((Object) this instanceof ContainerScreen screen) || !PracticeChrome.isPracticeInventory(screen)) return 1f;
        if (!ClientSettings.extraEffects()) return 0f;
        float motion = UiKit.menuMotion(client);
        float progress = pvpduelos$selector != null ? pvpduelos$selector.blurProgress()
                : PracticeSelector.matches(screen) ? 0f : 1f;
        return 1f - motion * (1f - progress);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void renderSelector(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if ((Object) this instanceof ContainerScreen screen && PracticeSelector.matches(screen)) {
            if (pvpduelos$selector == null) pvpduelos$selector = new PracticeSelector();
            pvpduelos$selector.render(screen, g, mx, my);
            ci.cancel();
        } else pvpduelos$selector = null;
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void selectTile(MouseButtonEvent event, boolean twice, CallbackInfoReturnable<Boolean> ci) {
        if (pvpduelos$selector == null) return;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT
                && (event.button() != InputConstants.MOUSE_BUTTON_RIGHT || pvpduelos$selector.disbandConfirmation())) {
            ci.setReturnValue(true);
            return;
        }
        Slot slot = pvpduelos$selector.target(event.x(), event.y());
        if (slot != null && pvpduelos$selector.acceptClick()) {
            int pickupButton = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? 0 : 1;
            slotClicked(slot, slot.index, pickupButton, ContainerInput.PICKUP);
        }
        ci.setReturnValue(true);
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void releaseTile(MouseButtonEvent event, CallbackInfoReturnable<Boolean> ci) {
        if (pvpduelos$selector != null) ci.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void navigateSelector(KeyEvent event, CallbackInfoReturnable<Boolean> ci) {
        if (pvpduelos$selector == null) return;
        if (event.key() == InputConstants.KEY_ESCAPE || Minecraft.getInstance().options.keyInventory.matches(event)) {
            if (pvpduelos$selector.disbandConfirmation()) {
                Slot slot = pvpduelos$selector.backSlot();
                if (slot != null) {
                    if (pvpduelos$selector.acceptClick()) slotClicked(slot, slot.index, 0, ContainerInput.PICKUP);
                    ci.setReturnValue(true);
                }
            }
            return;
        }
        switch (event.key()) {
            case InputConstants.KEY_BACKSPACE -> {
                Slot slot = pvpduelos$selector.backSlot();
                if (slot != null && pvpduelos$selector.acceptClick()) slotClicked(slot, slot.index, 0, ContainerInput.PICKUP);
            }
            case InputConstants.KEY_PAGEUP -> pvpduelos$selector.turnPageFromKeyboard(-1);
            case InputConstants.KEY_PAGEDOWN -> pvpduelos$selector.turnPageFromKeyboard(1);
            case InputConstants.KEY_TAB -> pvpduelos$selector.advance(event.hasShiftDown() ? -1 : 1);
            case InputConstants.KEY_RIGHT -> pvpduelos$selector.moveColumn(1);
            case InputConstants.KEY_LEFT -> pvpduelos$selector.moveColumn(-1);
            case InputConstants.KEY_DOWN -> pvpduelos$selector.moveRow(1);
            case InputConstants.KEY_UP -> pvpduelos$selector.moveRow(-1);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                Slot slot = pvpduelos$selector.focusedSlot();
                if (slot != null && pvpduelos$selector.acceptClick()) slotClicked(slot, slot.index, 0, ContainerInput.PICKUP);
            }
        }
        ci.setReturnValue(true);
    }
    @Shadow protected int imageWidth;
    @Shadow protected int titleLabelX;
    @Shadow protected int titleLabelY;
    @Shadow protected int inventoryLabelX;
    @Shadow protected int inventoryLabelY;

    @Inject(method = "onClose", at = @At("TAIL"))
    private void returnToPractice(CallbackInfo callback) {
        if ((Object) this instanceof ContainerScreen screen) {
            TryPvPBridge.returnFromPracticeInventory(Minecraft.getInstance(), screen);
        }
    }

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true)
    private void drawPracticeLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo callback) {
        if ((Object) this instanceof ContainerScreen screen && PracticeChrome.isPracticeInventory(screen)) {
            if (PracticeChrome.isKitLayout(screen)) {
                callback.cancel();
                return;
            }
            var font = Minecraft.getInstance().font;
            UiKit.fittedText(graphics, font, PracticeChrome.inventoryHeading(screen), titleLabelX, titleLabelY,
                    imageWidth - 2 * titleLabelX, UiKit.ACCENT_LIGHT, false);
            graphics.text(font, UiKit.text("Inventario"), inventoryLabelX, inventoryLabelY,
                    UiKit.TEXT_MUTED, false);
            callback.cancel();
        }
    }
}
