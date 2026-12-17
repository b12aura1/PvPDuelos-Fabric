package net.pvpduelos.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.pvpduelos.client.menu.PracticeChrome;
import net.pvpduelos.client.menu.PracticeSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ContainerScreen.class)
abstract class PracticeChestMixin extends AbstractContainerScreen<ChestMenu> {
    protected PracticeChestMixin(ChestMenu menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }

    @Inject(method = "extractBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            shift = At.Shift.AFTER), cancellable = true)
    private void drawPracticeInventory(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta,
                                       CallbackInfo callback) {
        ContainerScreen screen = (ContainerScreen) (Object) this;
        if (PracticeSelector.matches(screen)) {
            callback.cancel();
        } else if (PracticeChrome.isPracticeInventory(screen)) {
            Slot pointerSlot = null;
            for (Slot slot : menu.slots) {
                if (slot.isActive() && isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)) {
                    pointerSlot = slot;
                    break;
                }
            }
            PracticeChrome.drawInventory(screen, graphics, leftPos, topPos, imageWidth, imageHeight, pointerSlot);
            callback.cancel();
        }
    }
}
