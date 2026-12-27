package jp.taro.spelllimit.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Crazy Enchant's Multihits repeats a hit up to 99 times. It does not repeat its own repeats, but it knows them
 * only by their damage type. Tinkers' Thinking's Magic Transform armor turns part of each into magic damage,
 * which Multihits then repeated 99 times again, and so on. Here nothing is repeated while it is repeating.
 */
@Pseudo
@Mixin(targets = "nfactory.crazyenchant.procedure.ExtraHitsOnAttackProcedure", remap = false)
abstract class ExtraHitsMixin {
    @Unique
    private static final ThreadLocal<Boolean> spelllimit$repeating = ThreadLocal.withInitial(() -> false);

    @Inject(method = "onLivingDamage", at = @At("HEAD"), cancellable = true, remap = false)
    private static void spelllimit$skipRepeats(LivingDamageEvent event, CallbackInfo ci) {
        if (spelllimit$repeating.get()) {
            ci.cancel();
        }
    }

    @Redirect(method = "onLivingDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), remap = false)
    private static boolean spelllimit$repeat(LivingEntity target, DamageSource source, float amount) {
        spelllimit$repeating.set(true);
        try {
            return target.m_6469_(source, amount);
        } finally {
            spelllimit$repeating.set(false);
        }
    }
}
