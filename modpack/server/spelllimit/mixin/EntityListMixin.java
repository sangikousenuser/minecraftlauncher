package jp.taro.spelllimit.mixin;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import jp.taro.spelllimit.Solid;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps, next to all entities of a 16-block cube, a list without plain dropped items, in the same order. See {@link Solid}. */
@Mixin(value = ClassInstanceMultiMap.class, remap = false)
abstract class EntityListMixin<T> implements Solid.Lists<T> {
    @Unique
    private final List<T> spelllimit$others = new ArrayList<>(0);

    @Inject(method = "add(Ljava/lang/Object;)Z", at = @At("RETURN"), remap = false)
    private void spelllimit$add(T entity, CallbackInfoReturnable<Boolean> info) {
        if (!Solid.plainItem(entity)) {
            spelllimit$others.add(entity);
        }
    }

    @Inject(method = "remove(Ljava/lang/Object;)Z", at = @At("RETURN"), remap = false)
    private void spelllimit$remove(Object entity, CallbackInfoReturnable<Boolean> info) {
        if (!Solid.plainItem(entity)) {
            spelllimit$others.remove(entity);
        }
    }

    @Override
    public Iterator<T> spelllimit$withoutItems() {
        return spelllimit$others.iterator();
    }
}
