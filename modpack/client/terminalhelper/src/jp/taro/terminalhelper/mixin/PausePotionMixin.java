package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Create asks this for every item in the game when it makes its filling and emptying recipes. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.potion.PotionFluidHandler", remap = false)
abstract class PausePotionMixin {
    @Inject(method = "isPotionItem", at = @At("HEAD"), remap = false, require = 0)
    private static void terminalhelper$pause(CallbackInfoReturnable<Boolean> info) {
        JeiStart.pause();
    }
}
