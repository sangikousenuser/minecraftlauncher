package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI asks a pretend grindstone thousands of times for its result. Putting each of the two items in already worked
 * out the result, and then JEI works it out once more. Only that last time counts, so only that one is done.
 */
@Pseudo
@Mixin(targets = "mezz.jei.forge.platform.RecipeHelper", remap = false)
abstract class GrindstoneMixin {
    @Inject(method = "getGrindstoneResult", at = @At("HEAD"), remap = false)
    private void terminalhelper$pause(CallbackInfoReturnable<ItemStack> info) {
        JeiStart.pause();
    }

    @Redirect(method = "getGrindstoneResult", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/inventory/Slot;m_5852_(Lnet/minecraft/world/item/ItemStack;)V"))
    private void terminalhelper$putQuietly(Slot slot, ItemStack stack) {
        if (stack.m_41613_() <= 1 && slot.f_40218_ instanceof ContainerItems container) {
            container.terminalhelper$items().set(slot.getSlotIndex(), stack);
        } else {
            slot.m_5852_(stack);
        }
    }
}
