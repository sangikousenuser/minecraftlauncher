package jp.taro.spelllimit.mixin;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import com.tom.storagemod.util.StoredItemStack;
import com.tom.storagemod.util.TerminalSyncManager;
import java.util.Map;
import java.util.function.Consumer;
import jp.taro.spelllimit.TerminalScans;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * An open terminal also compares its whole list with what the player has, 20 times a second. The list changes only
 * when the terminal reads its chests, so between two reads there is nothing to compare.
 */
@Pseudo
@Mixin(targets = "com.tom.storagemod.gui.StorageTerminalMenu", remap = false)
abstract class StorageTerminalMenuMixin {
    @Unique
    private long spelllimit$sentScan = Long.MIN_VALUE;

    @Shadow(remap = false)
    protected StorageTerminalBlockEntity te;

    @Redirect(method = "m_38946_()V", at = @At(value = "INVOKE",
            target = "Lcom/tom/storagemod/util/TerminalSyncManager;update(Ljava/util/Map;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V"), remap = false)
    private void spelllimit$compareAfterScan(TerminalSyncManager sync, Map<StoredItemStack, Long> items, ServerPlayer player,
            Consumer<CompoundTag> extra) {
        long scan = ((TerminalScans) te).spelllimit$lastScan();
        if (extra == null && scan == spelllimit$sentScan) {
            return;
        }
        spelllimit$sentScan = scan;
        sync.update(items, player, extra);
    }
}
