package crits.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import crits.TagFormatter;
import crits.gui.GuiIcons;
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
    private void afritiers$drawTaggedRow(GuiGraphicsExtractor graphics, Font font, Component name,
                                                int x, int y, int colour, Operation<Void> draw) {
        if (name.getSiblings().size() == 2) {
            // TagFormatter puts the mode icon first in the tier prefix.
            var parts = name.getSiblings().getFirst().getSiblings();
            if (!parts.isEmpty()) {
                Component iconGlyph = parts.getFirst();
                var icon = ModeIcons.iconForFont(iconGlyph.getStyle().getFont());
                if (icon != null) {
                    GuiIcons.draw(graphics, ModeIcons.sprite(icon).spriteId(), x, y, 9);
                    var tierText = Component.empty();
                    for (int i = 1; i < parts.size(); i++) tierText.append(parts.get(i));
                    draw.call(graphics, font, tierText, x + font.width(iconGlyph), y, 0xFFFFFFFF);
                    int nameX = x + font.width(name.getSiblings().getFirst());
                    draw.call(graphics, font, name.getSiblings().getLast(), nameX, y, colour);
                    return;
                }
            }
        }
        draw.call(graphics, font, name, x, y, colour);
    }
}
