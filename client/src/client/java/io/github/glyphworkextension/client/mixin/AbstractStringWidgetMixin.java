package io.github.glyphworkextension.client.mixin;

import io.github.glyphworkextension.client.ClientDialogs;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractStringWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractStringWidget.class)
abstract class AbstractStringWidgetMixin {
    @Redirect(method = "extractWidgetRenderState", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/AbstractStringWidget;visitLines(Lnet/minecraft/client/gui/ActiveTextCollector;)V"
    ))
    private void glyphworkext$tintLines(AbstractStringWidget widget, ActiveTextCollector collector,
                                        GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        widget.visitLines(ClientDialogs.tint(widget, collector, mouseX, mouseY));
    }
}
