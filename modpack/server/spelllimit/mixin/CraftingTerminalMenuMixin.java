package jp.taro.spelllimit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.tile.CraftingTerminalBlockEntity;
import java.util.function.Supplier;
import jp.taro.spelllimit.OwnGrid;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Everything a player does in the terminal's screen works on that player's grid; see {@link CraftingTerminalMixin}. */
@Pseudo
@Mixin(targets = "com.tom.storagemod.gui.CraftingTerminalMenu", remap = false)
abstract class CraftingTerminalMenuMixin extends StorageTerminalMenu implements OwnGrid.Menu {
    @Unique
    private static final String OPEN = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lcom/tom/storagemod/tile/CraftingTerminalBlockEntity;)V";
    @Unique
    private OwnGrid spelllimit$grid;

    private CraftingTerminalMenuMixin(int id, Inventory inventory) {
        super(id, inventory);
    }

    @Override
    public OwnGrid spelllimit$grid() {
        return spelllimit$grid;
    }

    @Unique
    private <T> T spelllimit$with(Supplier<T> action) {
        if (spelllimit$grid == null) {
            return action.get();
        }
        Object[] answer = new Object[1];
        ((OwnGrid.Terminal) te).spelllimit$with(spelllimit$grid, () -> answer[0] = action.get());
        @SuppressWarnings("unchecked")
        T typed = (T) answer[0];
        return typed;
    }

    @Redirect(method = OPEN, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/tom/storagemod/tile/CraftingTerminalBlockEntity;getCraftingInv()Lnet/minecraft/world/inventory/CraftingContainer;"))
    private CraftingContainer spelllimit$openGrid(CraftingTerminalBlockEntity terminal) {
        spelllimit$grid = ((OwnGrid.Terminal) terminal).spelllimit$open(pinv.f_35978_);
        return spelllimit$grid == null ? terminal.getCraftingInv() : spelllimit$grid.matrix;
    }

    @Redirect(method = OPEN, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/tom/storagemod/tile/CraftingTerminalBlockEntity;getCraftResult()Lnet/minecraft/world/inventory/ResultContainer;"))
    private ResultContainer spelllimit$openResult(CraftingTerminalBlockEntity terminal) {
        return spelllimit$grid == null ? terminal.getCraftResult() : spelllimit$grid.result;
    }

    @Redirect(method = OPEN, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/tom/storagemod/tile/CraftingTerminalBlockEntity;registerCrafting(Lcom/tom/storagemod/gui/CraftingTerminalMenu;)V"))
    private void spelllimit$listen(CraftingTerminalBlockEntity terminal, CraftingTerminalMenu menu) {
        if (spelllimit$grid == null) {
            terminal.registerCrafting(menu);
        } else {
            spelllimit$grid.menus.add(menu);
        }
    }

    @WrapMethod(method = "m_6366_", remap = false)
    private boolean spelllimit$button(Player player, int button, Operation<Boolean> original) {
        return spelllimit$with(() -> original.call(player, button));
    }

    @WrapMethod(method = "shiftClickItems", remap = false)
    private ItemStack spelllimit$shiftClick(Player player, int slot, Operation<ItemStack> original) {
        return spelllimit$with(() -> original.call(player, slot));
    }

    @WrapMethod(method = "receive", remap = false)
    private void spelllimit$message(CompoundTag message, Operation<Void> original) {
        spelllimit$with(() -> original.call(message));
    }

    /** The recipe book. */
    @Override
    public void m_6951_(boolean all, Recipe<?> recipe, ServerPlayer player) {
        spelllimit$with(() -> {
            super.m_6951_(all, recipe, player);
            return null;
        });
    }
}
