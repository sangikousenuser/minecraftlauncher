package jp.taro.spelllimit.mixin;

import appeng.api.stacks.AEItemKey;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import jp.taro.spelllimit.DamageCache;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * AE2 asks for an item's highest damage value whenever it counts a stack, and builds a full copy of the item for
 * that. Counting a big chest builds tens of thousands. Remember the answer for the same item with the same data.
 */
@Pseudo
@Mixin(targets = "appeng.api.stacks.AEItemKey", remap = false)
abstract class ItemKeyMixin {
    @Shadow(remap = false)
    @Final
    private Item item;
    @Shadow(remap = false)
    @Final
    private AEItemKey.InternedTag internedTag;
    @Shadow(remap = false)
    @Final
    private AEItemKey.InternedTag internedCaps;

    @WrapMethod(method = "getFuzzySearchMaxValue", remap = false)
    private int spelllimit$rememberMaxDamage(Operation<Integer> original) {
        int generation = DamageCache.generation;
        boolean plain = internedTag.tag == null;
        if (plain && internedCaps.tag != null) {
            return original.call();
        }
        DamageCache.Holder data = (DamageCache.Holder) (Object) internedTag;
        DamageCache.Entry known = plain ? DamageCache.PLAIN.get(item) : data.spelllimit$entry();
        if (known != null && known.item() == item && known.caps() == internedCaps && known.generation() == generation) {
            return known.value();
        }
        int value = original.call();
        known = new DamageCache.Entry(item, internedCaps, generation, value);
        if (plain) {
            DamageCache.PLAIN.put(item, known);
        } else {
            data.spelllimit$entry(known);
        }
        return value;
    }
}
