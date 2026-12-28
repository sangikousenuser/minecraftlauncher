package jp.taro.spelllimit.mixin;

import jp.taro.spelllimit.Vehicles;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link Vehicles}. Goes before Hyperlink, which can end both methods early. */
@Mixin(value = EntityLookup.class, priority = 500, remap = false)
abstract class EntityLookupMixin {
    @Inject(method = "m_156814_(Lnet/minecraft/world/level/entity/EntityAccess;)V", at = @At("HEAD"), remap = false)
    private void spelllimit$add(EntityAccess entity, CallbackInfo info) {
        Vehicles.changed(entity);
    }

    @Inject(method = "m_156822_(Lnet/minecraft/world/level/entity/EntityAccess;)V", at = @At("HEAD"), remap = false)
    private void spelllimit$remove(EntityAccess entity, CallbackInfo info) {
        Vehicles.changed(entity);
    }
}
