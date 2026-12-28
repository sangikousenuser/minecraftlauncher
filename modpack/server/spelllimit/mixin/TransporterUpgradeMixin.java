package jp.taro.spelllimit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Empty: only makes the game call {@link jp.taro.spelllimit.ItemPatch} for this class. */
@Pseudo
@Mixin(targets = "com.jerry.mekanism_extras.common.item.ItemAlloyRadiance", remap = false)
abstract class TransporterUpgradeMixin {
}
