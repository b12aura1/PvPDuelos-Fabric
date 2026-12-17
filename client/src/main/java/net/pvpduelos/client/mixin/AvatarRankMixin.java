package net.pvpduelos.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarRankMixin {
    @Unique private AvatarRenderState pvpduelos$swappedState;

    @Inject(method = "submitNameTag(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
    private void pvpduelos$drawRankAboveName(AvatarRenderState state, PoseStack pose,
            SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if (level == null || state.nameTag == null || !pvpduelos$isRank(state.scoreText)) return;
        var objective = level.getScoreboard().getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (objective != null && "pvpduelos_rank".equals(objective.getName())) {
            pvpduelos$swap(state);
            pvpduelos$swappedState = state;
        }
    }

    @Inject(method = "submitNameTag(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("RETURN"))
    private void pvpduelos$restoreLabels(AvatarRenderState state, PoseStack pose,
            SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        if (pvpduelos$swappedState == state) {
            pvpduelos$swap(state);
            pvpduelos$swappedState = null;
        }
    }

    @Unique
    private static boolean pvpduelos$isRank(Component text) {
        if (text == null) return false;
        String label = text.getString();
        return !label.isEmpty() && label.charAt(0) >= '\uE100' && label.charAt(0) < '\uE148';
    }

    @Unique
    private static void pvpduelos$swap(AvatarRenderState state) {
        Component name = state.nameTag;
        state.nameTag = state.scoreText;
        state.scoreText = name;
    }
}
