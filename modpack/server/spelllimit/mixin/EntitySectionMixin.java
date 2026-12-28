package jp.taro.spelllimit.mixin;

import java.util.Iterator;
import jp.taro.spelllimit.Solid;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** See {@link Solid}. */
@Mixin(value = EntitySection.class, remap = false)
abstract class EntitySectionMixin {
    @SuppressWarnings("unchecked")
    @Redirect(method = "m_260830_(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/AbortableIterationConsumer$Continuation;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ClassInstanceMultiMap;iterator()Ljava/util/Iterator;", remap = false), remap = false)
    private Iterator<?> spelllimit$withoutItems(ClassInstanceMultiMap<?> all) {
        return Solid.asked() ? ((Solid.Lists<Object>) (Object) all).spelllimit$withoutItems() : all.iterator();
    }
}
