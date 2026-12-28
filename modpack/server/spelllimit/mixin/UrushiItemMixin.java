package jp.taro.spelllimit.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Empty: only makes the game call {@link jp.taro.spelllimit.ItemPatch} for this class, after every other mod's changes. */
@Mixin(value = ItemEntity.class, priority = 2000, remap = false)
abstract class UrushiItemMixin {
}
