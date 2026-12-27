package jp.taro.spelllimit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import jp.taro.spelllimit.HurtLimit;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/** LivingEntity.hurt; see {@link HurtLimit}. */
@Mixin(value = LivingEntity.class, remap = false)
abstract class LivingEntityMixin {
    @WrapMethod(method = "m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z", remap = false)
    private boolean spelllimit$limitHits(DamageSource source, float amount, Operation<Boolean> original) {
        return HurtLimit.hurt((LivingEntity) (Object) this, source, amount, original);
    }
}
