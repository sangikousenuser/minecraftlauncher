package jp.taro.spelllimit.mixin;

import java.util.function.Consumer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.soulsweaponry.items.abilities.ChainLightning;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Soulslike Weaponry's Stormveil effect answers a hit with lightning on everyone nearby. Mobs standing together
 * that all have it (Random Effect gives it to them) set each other off until the stack overflows and the server
 * crashes. Here lightning does not set off more lightning.
 */
@Pseudo
@Mixin(targets = "net.soulsweaponry.items.abilities.userdamaged.ElectricCherry", remap = false)
abstract class ElectricCherryMixin {
    @Unique
    private static final ThreadLocal<Boolean> spelllimit$striking = ThreadLocal.withInitial(() -> false);

    @Redirect(method = "trigger", at = @At(value = "INVOKE",
            target = "Lnet/soulsweaponry/items/abilities/ChainLightning;trigger(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;FDLjava/util/function/Consumer;)V"), remap = false)
    private void spelllimit$strikeOnce(Level level, LivingEntity from, LivingEntity attacker, float damage, double range,
            Consumer<LivingEntity> onHit) {
        if (spelllimit$striking.get()) {
            return;
        }
        spelllimit$striking.set(true);
        try {
            ChainLightning.trigger(level, from, attacker, damage, range, onHit);
        } finally {
            spelllimit$striking.set(false);
        }
    }
}
