package jp.taro.spelllimit.mixin;

import jp.taro.spelllimit.DamageCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** See {@link ItemKeyMixin}. */
@Pseudo
@Mixin(targets = "appeng.api.stacks.AEItemKey$InternedTag", remap = false)
abstract class ItemDataMixin implements DamageCache.Holder {
    @Unique
    private DamageCache.Entry spelllimit$entry;

    @Override
    public DamageCache.Entry spelllimit$entry() {
        return spelllimit$entry;
    }

    @Override
    public void spelllimit$entry(DamageCache.Entry entry) {
        spelllimit$entry = entry;
    }
}
