package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.OpensTerminal;
import jp.taro.terminalhelper.WirelessOpener;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI's button says "recipe is too large" for a 3x3 recipe when it was opened from the inventory. With a wireless
 * terminal at hand it opens that and lays out the recipe there. Recipes that fit in 2x2 still go to the inventory.
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.transfer.PlayerRecipeTransferHandler", remap = false)
abstract class SmallGridMixin {
    @Inject(method = "transferRecipe(Lmezz/jei/api/recipe/transfer/IRecipeTransferContext;Z)Lmezz/jei/api/recipe/transfer/IRecipeTransferError;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void terminalhelper$useTerminal(IRecipeTransferContext<CraftingRecipe, InventoryMenu> context, boolean transfer,
            CallbackInfoReturnable<IRecipeTransferError> info) {
        var recipe = context.getRecipe().m_6423_();
        var player = context.getPlayer();
        if (recipe == null || !WirelessOpener.tooBigForInventory(context.getRecipeSlots()) || !WirelessOpener.hasTerminal(player)
                || player.m_9236_().m_7465_().m_44043_(recipe).isEmpty()) {
            return;
        }
        if (transfer) {
            WirelessOpener.open(recipe);
        }
        info.setReturnValue(OpensTerminal.NOTE);
    }
}
