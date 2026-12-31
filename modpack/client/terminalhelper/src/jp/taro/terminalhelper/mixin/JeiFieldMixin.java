package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.HistoryList;
import mezz.jei.common.util.ImmutableRect2i;
import mezz.jei.gui.input.GuiTextFieldFilter;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The text must not run below the arrow at the end of the field. */
@Mixin(value = GuiTextFieldFilter.class, remap = false)
abstract class JeiFieldMixin {
    @Inject(method = "updateBounds", at = @At("TAIL"), remap = false)
    private void terminalhelper$roomForArrow(ImmutableRect2i area, CallbackInfo info) {
        EditBox box = (EditBox) (Object) this;
        if (area.getWidth() > 3 * HistoryList.ARROW) {
            box.m_93674_(box.m_5711_() - HistoryList.ARROW);
        }
    }
}
