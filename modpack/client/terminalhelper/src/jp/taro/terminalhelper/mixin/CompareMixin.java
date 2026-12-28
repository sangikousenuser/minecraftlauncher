package jp.taro.terminalhelper.mixin;

import com.tom.storagemod.util.StoredItemStack;
import com.tom.storagemod.util.StoredItemStack.IStoredItemStackComparator;
import jp.taro.terminalhelper.SortNames;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Both orders of the list, by amount and by name; the third one, by mod, is left alone. */
@Pseudo
@Mixin(targets = {"com.tom.storagemod.util.StoredItemStack$ComparatorAmount",
        "com.tom.storagemod.util.StoredItemStack$ComparatorName"}, remap = false)
abstract class CompareMixin {
    @Inject(method = "compare(Lcom/tom/storagemod/util/StoredItemStack;Lcom/tom/storagemod/util/StoredItemStack;)I",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void terminalhelper$useKeptNames(StoredItemStack a, StoredItemStack b, CallbackInfoReturnable<Integer> info) {
        IStoredItemStackComparator self = (IStoredItemStackComparator) this;
        if (self.type() == 0 && a.getQuantity() != b.getQuantity()) {
            return;
        }
        String first = SortNames.get(a.getStack());
        if (first != null) {
            int order = first.compareTo(SortNames.get(b.getStack()));
            info.setReturnValue(self.isReversed() ? -order : order);
        }
    }
}
