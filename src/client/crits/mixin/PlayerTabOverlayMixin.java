package crits.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import crits.TagFormatter;
import crits.render.ModeIcons;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void afritiers$decorateName(PlayerInfo info, CallbackInfoReturnable<Component> callback) {
        callback.setReturnValue(TagFormatter.decorate(info.getProfile().name(), callback.getReturnValue(), true));
    }

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void afritiers$drawTierAtFullOpacity(GuiGraphicsExtractor graphics, Font font, Component name,
                                                int x, int y, int colour, Operation<Void> draw) {
        if (colour != 0xFFFFFFFF && name.getSiblings().size() == 2) {
            // TagFormatter wraps the tier prefix and the original name in separate siblings.
            Component prefix = name.getSiblings().getFirst();
            if (!prefix.getSiblings().isEmpty()
                    && ModeIcons.iconForFont(prefix.getSiblings().getFirst().getStyle().getFont()) != null) {
                draw.call(graphics, font, prefix, x, y, 0xFFFFFFFF);
                draw.call(graphics, font, name.getSiblings().getLast(), x + font.width(prefix), y, colour);
                return;
            }
        }
        draw.call(graphics, font, name, x, y, colour);
    }
}
