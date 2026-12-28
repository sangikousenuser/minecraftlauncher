package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.sakurafuld.hyperdaimc.content.over.materializer.MaterializerHandler", remap = false)
abstract class PauseMaterializerMixin {
    @Inject(method = "addOrStack", at = @At("HEAD"), remap = false, require = 0)
    private static void terminalhelper$pause(CallbackInfo info) {
        JeiStart.pause();
    }
}
