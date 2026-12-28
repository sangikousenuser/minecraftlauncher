package jp.taro.spelllimit.mixin;

import java.util.Set;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every chunk read from disk goes through here for the height maps its file lacks. Mostly it lacks none, and then the
 * game still walked down through all the air of the chunk, for nothing. (Later versions of the game skip this too.)
 */
@Mixin(value = Heightmap.class, remap = false)
abstract class HeightmapMixin {
    @Inject(method = "m_64256_(Lnet/minecraft/world/level/chunk/ChunkAccess;Ljava/util/Set;)V", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void spelllimit$nothingToMake(ChunkAccess chunk, Set<Heightmap.Types> missing, CallbackInfo info) {
        if (missing.isEmpty()) {
            info.cancel();
        }
    }
}
