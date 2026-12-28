package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "mezz.jei.forge.startup.StartEventObserver", remap = false)
abstract class JeiObserverMixin {
    @Redirect(method = "transitionState", remap = false,
            at = @At(value = "INVOKE", target = "Ljava/lang/Runnable;run()V", ordinal = 0, remap = false))
    private void terminalhelper$startInPieces(Runnable start) {
        JeiStart.begin(start);
    }

    @Redirect(method = "transitionState", remap = false,
            at = @At(value = "INVOKE", target = "Ljava/lang/Runnable;run()V", ordinal = 1, remap = false))
    private void terminalhelper$finishBeforeStop(Runnable stop) {
        JeiStart.finish();
        stop.run();
    }
}
