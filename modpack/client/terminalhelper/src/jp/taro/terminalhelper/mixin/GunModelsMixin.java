package jp.taro.terminalhelper.mixin;

import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * TaCZ reads all its models again at every join and makes the game wait for them. It already copes with models that
 * are not there yet (its lazy loading does the same for other gun packs), so they can arrive while the world loads.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.resource.ClientIndexManager", remap = false)
abstract class GunModelsMixin {
    @Redirect(method = "preloadExternalModels", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
    private static Object terminalhelper$dontWait(CompletableFuture<?> models) {
        return null;
    }
}
