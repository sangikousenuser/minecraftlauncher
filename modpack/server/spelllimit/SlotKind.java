package jp.taro.spelllimit;

import net.minecraft.world.item.ItemStack;

/** An item found while reading a storage, and how many there are so far. */
public record SlotKind(ItemStack stack, long[] count) {
}
