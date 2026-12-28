package jp.taro.spelllimit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import jp.taro.spelllimit.HeldGrid;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Taking a crafted item removes one item from each of the 9 grid slots, and after each one the recipe is looked up
 * and sent to the player: 4608 times for 512 items. Look it up once, when all 9 are done.
 */
@Mixin(value = ResultSlot.class, remap = false)
abstract class CraftingResultMixin {
    @Shadow(remap = false)
    @Final
    private CraftingContainer f_40162_;

    @WrapMethod(method = "m_142406_", remap = false)
    private void spelllimit$lookUpOnce(Player player, ItemStack taken, Operation<Void> original) {
        if (!(f_40162_ instanceof HeldGrid grid)) {
            original.call(player, taken);
            return;
        }
        grid.spelllimit$hold();
        try {
            original.call(player, taken);
        } finally {
            grid.spelllimit$release();
        }
    }
}
