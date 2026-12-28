package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.SortNames;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.tom.storagemod.gui.AbstractStorageTerminalScreen", remap = false)
abstract class ListSortMixin {
    @Inject(method = "updateSearch", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Ljava/util/Collections;sort(Ljava/util/List;Ljava/util/Comparator;)V"))
    private void terminalhelper$beforeSort(CallbackInfo info) {
        SortNames.begin();
    }

    @Inject(method = "updateSearch", remap = false, at = @At(value = "INVOKE", remap = false, shift = At.Shift.AFTER,
            target = "Ljava/util/Collections;sort(Ljava/util/List;Ljava/util/Comparator;)V"))
    private void terminalhelper$afterSort(CallbackInfo info) {
        SortNames.end();
    }
}
