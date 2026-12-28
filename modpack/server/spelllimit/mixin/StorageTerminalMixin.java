package jp.taro.spelllimit.mixin;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import com.tom.storagemod.util.StoredItemStack;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.stream.IntStream;
import jp.taro.spelllimit.SlotKind;
import jp.taro.spelllimit.TerminalScans;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Crafting 512 items at once takes every ingredient out one by one, and each time Tom's Simple Storage searches the
 * whole storage from the end. Look first in the slots that had the item before.
 *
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

    /** Slots that items were last taken from; only a place to look first, so an outdated one does no harm. */
    @Unique
    private final int[] spelllimit$lastSlots = new int[9];
    @Unique
    private int spelllimit$nextSlot;

    @Shadow(remap = false)
    private boolean updateItems;
    @Shadow(remap = false)
    private IItemHandler itemHandler;
    @Shadow(remap = false)
    private Map<StoredItemStack, Long> items;

    @Inject(method = "pullStack", at = @At("HEAD"), cancellable = true, remap = false)
    private void spelllimit$pullFromLastSlots(StoredItemStack wanted, long amount, CallbackInfoReturnable<StoredItemStack> cir) {
        IItemHandler chests = itemHandler;
        if (wanted == null || chests == null || amount <= 0) {
            return;
        }
        ItemStack kind = wanted.getStack();
        StoredItemStack taken = null;
        for (int slot : spelllimit$lastSlots) {
            if (slot < chests.getSlots()) {
                ItemStack got = spelllimit$take(chests, slot, kind, amount);
                if (!got.m_41619_()) {
                    taken = spelllimit$add(taken, got);
                    amount -= got.m_41613_();
                    if (amount < 1) {
                        cir.setReturnValue(taken);
                        return;
                    }
                }
            }
        }
        for (int slot = chests.getSlots() - 1; slot >= 0; slot--) {
            ItemStack got = spelllimit$take(chests, slot, kind, amount);
            if (!got.m_41619_()) {
                spelllimit$lastSlots[spelllimit$nextSlot] = slot;
                spelllimit$nextSlot = (spelllimit$nextSlot + 1) % spelllimit$lastSlots.length;
                taken = spelllimit$add(taken, got);
                amount -= got.m_41613_();
                if (amount < 1) {
                    break;
                }
            }
        }
        cir.setReturnValue(taken);
    }

    @Unique
    private static ItemStack spelllimit$take(IItemHandler chests, int slot, ItemStack kind, long amount) {
        return ItemStack.m_150942_(chests.getStackInSlot(slot), kind)
                ? chests.extractItem(slot, (int) amount, false) : ItemStack.f_41583_;
    }

    @Unique
    private static StoredItemStack spelllimit$add(StoredItemStack taken, ItemStack got) {
        if (taken == null) {
            return new StoredItemStack(got);
        }
        taken.grow(got.m_41613_());
        return taken;
    }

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

    /**
     * The same list as before, made faster: every slot's item was copied with all its data only to see that the same item
     * was already in the list. Now each kind is copied once, for its first slot, as the list keeps only that copy anyway.
     */
    @Redirect(method = "updateServer", remap = false, at = @At(value = "INVOKE",
            target = "Ljava/util/stream/IntStream;range(II)Ljava/util/stream/IntStream;", remap = false))
    private IntStream spelllimit$readSlots(int from, int to) {
        IItemHandler chests = itemHandler;
        Map<StoredItemStack, long[]> counts = new HashMap<>();
        Map<Item, SlotKind> last = new IdentityHashMap<>();
        for (int slot = from; slot < to; slot++) {
            ItemStack stack = chests.getStackInSlot(slot);
            if (stack.m_41619_()) {
                continue;
            }
            SlotKind kind = last.get(stack.m_41720_());
            if (kind == null || !ItemStack.m_150942_(kind.stack(), stack)) {
                StoredItemStack probe = new StoredItemStack(stack, 1);
                long[] count = counts.get(probe);
                if (count == null) {
                    count = new long[1];
                    probe = new StoredItemStack(stack);
                    counts.put(probe, count);
                    kind = new SlotKind(probe.getStack(), count);
                } else {
                    kind = new SlotKind(stack, count);
                }
                last.put(stack.m_41720_(), kind);
            }
            kind.count()[0] += stack.m_41613_();
        }
        counts.forEach((kind, count) -> items.put(kind, count[0]));
        return IntStream.empty();
    }

    @Override
    public long spelllimit$lastScan() {
        return spelllimit$lastScan;
    }
}
