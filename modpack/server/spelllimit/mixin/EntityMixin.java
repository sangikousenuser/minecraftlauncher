package jp.taro.spelllimit.mixin;

import jp.taro.spelllimit.MobSpeed;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Entity.move; see {@link MobSpeed}. The SRG name is written out, so no refmap is needed. */
@Mixin(value = Entity.class, remap = false)
abstract class EntityMixin {
    @ModifyVariable(method = "m_6478_(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), argsOnly = true, remap = false)
    private Vec3 spelllimit$limitMobSpeed(Vec3 move, MoverType type) {
        return MobSpeed.limit((Entity) (Object) this, type, move);
    }
}
