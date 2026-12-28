package jp.taro.spelllimit.mixin;

import java.util.concurrent.locks.Lock;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reading one value of an entity (health, flags, pose ...) took a lock each time, thousands of times a tick. The table
 * it protects is only filled while the entity is being made, so reading needs none. (Later versions of the game have
 * no lock here either.)
 */
@Mixin(value = SynchedEntityData.class, remap = false)
abstract class EntityDataMixin {
    @Redirect(method = "m_135379_(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/locks/Lock;lock()V", remap = false), remap = false)
    private void spelllimit$noLock(Lock lock) {
    }

    @Redirect(method = "m_135379_(Lnet/minecraft/network/syncher/EntityDataAccessor;)Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/locks/Lock;unlock()V", remap = false), remap = false)
    private void spelllimit$noUnlock(Lock lock) {
    }
}
