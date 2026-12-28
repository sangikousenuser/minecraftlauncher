package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
        JeiStart.stop(stop);
    }

    @Inject(method = "restart", at = @At("HEAD"), remap = false)
    private void terminalhelper$restart(CallbackInfo info) {
        JeiStart.restarting(true);
    }

    @Inject(method = "restart", at = @At("RETURN"), remap = false)
    private void terminalhelper$restarted(CallbackInfo info) {
        JeiStart.restarting(false);
    }
}
