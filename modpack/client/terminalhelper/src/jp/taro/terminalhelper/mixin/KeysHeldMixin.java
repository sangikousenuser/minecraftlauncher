package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player may sneak or sprint while JEI reads the descriptions; it must see the ones without these keys. */
@Mixin(Screen.class)
abstract class KeysHeldMixin {
    @Inject(method = {"m_96637_", "m_96638_", "m_96639_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private static void terminalhelper$notForJei(CallbackInfoReturnable<Boolean> info) {
        if (JeiStart.isWorker()) {
            info.setReturnValue(false);
        }
    }
}
