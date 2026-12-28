package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.anvil.AnvilHelper", remap = false)
abstract class PauseAnvilMixin {
    @Inject(method = "setAnvilMenu", at = @At("HEAD"), remap = false)
    private static void terminalhelper$pause(CallbackInfoReturnable<?> info) {
        JeiStart.pause();
    }
}
