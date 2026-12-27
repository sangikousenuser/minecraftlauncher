package jp.taro.spelllimit.mixin;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import jp.taro.spelllimit.TerminalScans;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * An open Tom's Simple Storage terminal reads every slot of every connected chest 20 times a second. Four times
 * is enough for the list; taking items out and putting them in does not use the list. The first look at a
 * terminal is not delayed.
 */
@Pseudo
@Mixin(targets = "com.tom.storagemod.tile.StorageTerminalBlockEntity", remap = false)
abstract class StorageTerminalMixin implements TerminalScans {
    @Unique
    private static final int spelllimit$INTERVAL = 5;
    @Unique
    private long spelllimit$lastScan = Long.MIN_VALUE;

    @Shadow(remap = false)
    private boolean updateItems;

    @Redirect(method = "updateServer", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/tom/storagemod/tile/StorageTerminalBlockEntity;updateItems:Z"), remap = false)
    private boolean spelllimit$scanLessOften(StorageTerminalBlockEntity self) {
        if (!updateItems) {
            return false;
        }
        long now = ((BlockEntity) self).m_58904_().m_46467_();
        if (now >= spelllimit$lastScan && now < spelllimit$lastScan + spelllimit$INTERVAL) {
            return false;
        }
        spelllimit$lastScan = now;
        return true;
    }

    @Override
    public long spelllimit$lastScan() {
        return spelllimit$lastScan;
    }
}
