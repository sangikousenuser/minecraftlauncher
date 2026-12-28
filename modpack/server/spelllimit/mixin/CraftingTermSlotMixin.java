package jp.taro.spelllimit.mixin;

import appeng.api.inventories.InternalInventory;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.helpers.InventoryAction;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import jp.taro.spelllimit.CraftLoop;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Crafting 512 items in an AE2 crafting terminal lists the whole storage 512 times, which reads every slot of every
 * chest on a storage bus and stopped the server for 12 seconds. The list is only used to replace a missing
 * ingredient that has data or can take damage by a similar one (see Platform.extractItemsByRecipe).
 */
@Pseudo
@Mixin(targets = "appeng.menu.slot.CraftingTermSlot", remap = false)
abstract class CraftingTermSlotMixin {
    @Shadow(remap = false)
    abstract InternalInventory getPattern();

    @Redirect(method = "doClick", remap = false, require = 2, at = @At(value = "INVOKE",
            target = "Lappeng/api/storage/MEStorage;getAvailableStacks()Lappeng/api/stacks/KeyCounter;", remap = false))
    private KeyCounter spelllimit$listOnlyIfUsed(MEStorage storage) {
        InternalInventory grid = getPattern();
        for (int slot = 0; slot < grid.size(); slot++) {
            ItemStack stack = grid.getStackInSlot(slot);
            if (!stack.m_41619_() && (stack.m_41782_() || stack.m_41763_())) {
                return storage.getAvailableStacks();
            }
        }
        return new KeyCounter();
    }

    @WrapMethod(method = "doClick", remap = false)
    private void spelllimit$oneClick(InventoryAction action, Player player, Operation<Void> original) {
        boolean mine = CraftLoop.begin();
        try {
            original.call(action, player);
        } finally {
            if (mine) {
                CraftLoop.end();
            }
        }
    }
}
