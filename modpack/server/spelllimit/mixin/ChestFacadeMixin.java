package jp.taro.spelllimit.mixin;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import jp.taro.spelllimit.CraftLoop;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** How AE2 reads a chest next to a storage bus. */
@Pseudo
@Mixin(targets = "appeng.me.storage.ExternalStorageFacade$ItemHandlerFacade", remap = false)
abstract class ChestFacadeMixin {
    /** During one click: the first slot that can still hold the item, or the number of slots if none does. */
    @Unique
    private final Map<AEKey, Integer> spelllimit$firstSlot = new HashMap<>();
    @Unique
    private int spelllimit$click;
    @Unique
    private boolean spelllimit$found;

    /**
     * To see if a slot can be emptied, AE2 copies its content up to twice. A plain inventory gives out everything
     * it holds, so there the content itself is the answer.
     */
    @Redirect(method = "getAvailableStacks", remap = false, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/items/IItemHandler;extractItem(IIZ)Lnet/minecraft/world/item/ItemStack;", remap = false))
    private ItemStack spelllimit$canTake(IItemHandler chest, int slot, int amount, boolean simulate) {
        if (simulate && amount > 0 && chest.getClass() == InvWrapper.class) {
            return chest.getStackInSlot(slot);
        }
        return chest.extractItem(slot, amount, simulate);
    }

    /** Many slots of a chest hold the same item; the key made for the last such slot is the same key. */
    @Unique
    private final Map<Item, AEItemKey> spelllimit$lastKeys = new IdentityHashMap<>();

    @Redirect(method = "getAvailableStacks", remap = false, at = @At(value = "INVOKE",
            target = "Lappeng/api/stacks/AEItemKey;of(Lnet/minecraft/world/item/ItemStack;)Lappeng/api/stacks/AEItemKey;", remap = false))
    private AEItemKey spelllimit$sameKey(ItemStack stack) {
        AEItemKey last = spelllimit$lastKeys.get(stack.m_41720_());
        if (last != null && last.matches(stack)) {
            return last;
        }
        AEItemKey key = AEItemKey.of(stack);
        spelllimit$lastKeys.put(stack.m_41720_(), key);
        return key;
    }

    @Inject(method = "getAvailableStacks", at = @At("RETURN"), remap = false)
    private void spelllimit$forgetKeys(KeyCounter out, CallbackInfo info) {
        spelllimit$lastKeys.clear();
    }

    @ModifyVariable(method = "extractExternal", at = @At("STORE"), index = 6, remap = false)
    private int spelllimit$startSlot(int first, AEKey wanted, int amount, Actionable mode) {
        spelllimit$found = false;
        if (!CraftLoop.active()) {
            return first;
        }
        if (spelllimit$click != CraftLoop.click()) {
            spelllimit$click = CraftLoop.click();
            spelllimit$firstSlot.clear();
        }
        return Math.max(first, spelllimit$firstSlot.getOrDefault(wanted, first));
    }

    @WrapOperation(method = "extractExternal", remap = false, at = @At(value = "INVOKE",
            target = "Lappeng/me/storage/ExternalStorageFacade$ItemHandlerFacade;extractFromHandler(Lnet/minecraftforge/items/IItemHandler;ILappeng/api/stacks/AEItemKey;ILappeng/api/config/Actionable;)I", remap = false))
    private int spelllimit$rememberSlot(IItemHandler chest, int slot, AEItemKey wanted, int amount, Actionable mode, Operation<Integer> original) {
        int got = original.call(chest, slot, wanted, amount, mode);
        if (got > 0 && !spelllimit$found) {
            spelllimit$found = true;
            if (CraftLoop.active() && spelllimit$click == CraftLoop.click()) {
                spelllimit$firstSlot.put(wanted, slot);
            }
        }
        return got;
    }

    @Inject(method = "extractExternal", at = @At("TAIL"), remap = false)
    private void spelllimit$rememberNone(AEKey wanted, int amount, Actionable mode, CallbackInfoReturnable<Integer> cir) {
        if (CraftLoop.active() && amount > 0 && !spelllimit$found && spelllimit$click == CraftLoop.click()) {
            spelllimit$firstSlot.put(wanted, Integer.MAX_VALUE);
        }
    }

    @Inject(method = "insertExternal", at = @At("HEAD"), remap = false)
    private void spelllimit$startOver(AEKey what, int amount, Actionable mode, CallbackInfoReturnable<Integer> cir) {
        if (mode == Actionable.MODULATE) {
            CraftLoop.changed();
        }
    }
}
