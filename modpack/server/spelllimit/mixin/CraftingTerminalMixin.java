package jp.taro.spelllimit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.platform.PlatformRecipe;
import com.tom.storagemod.tile.CraftingTerminalBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import jp.taro.spelllimit.GridRecipes;
import jp.taro.spelllimit.OwnGrid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Everybody at a crafting terminal shares one 3x3 grid, so two people crafting at once overwrite each other. The first
 * one still gets the terminal's grid, with what was left in it; whoever comes while it is in use gets an empty grid of
 * their own, and what is in that goes back to the storage when they close the screen.
 */
@Pseudo
@Mixin(targets = "com.tom.storagemod.tile.CraftingTerminalBlockEntity", remap = false)
abstract class CraftingTerminalMixin implements OwnGrid.Terminal {
    @Shadow(remap = false)
    @Final
    @Mutable
    private CraftingContainer craftMatrix;
    @Shadow(remap = false)
    private ResultContainer craftResult;
    @Shadow(remap = false)
    private HashSet<CraftingTerminalMenu> craftingListeners;
    @Shadow(remap = false)
    private PlatformRecipe currentRecipe;
    @Shadow(remap = false)
    private boolean refillingGrid;
    @Shadow(remap = false)
    private int craftingCooldown;

    @Unique
    private List<OwnGrid> spelllimit$grids;
    /** The grid whose contents are in the fields above; null is the terminal's own one. */
    @Unique
    private OwnGrid spelllimit$used;

    @Shadow(remap = false)
    protected abstract void onCraftingMatrixChanged();

    @Unique
    private static boolean spelllimit$isOpen(CraftingTerminalMenu menu) {
        Player player = menu.getPlayer();
        return player.f_36096_ == menu && !player.m_213877_();
    }

    @Override
    public OwnGrid spelllimit$open(Player player) {
        boolean taken = false;
        for (CraftingTerminalMenu menu : craftingListeners) {
            taken |= menu.getPlayer() != player && spelllimit$isOpen(menu);
        }
        if (!taken) {
            return null;
        }
        OwnGrid[] made = new OwnGrid[1];
        OwnGrid grid = new OwnGrid(() -> spelllimit$with(made[0], this::onCraftingMatrixChanged));
        made[0] = grid;
        GridRecipes.attach((CraftingTerminalBlockEntity) (Object) this, grid);
        if (spelllimit$grids == null) {
            spelllimit$grids = new ArrayList<>();
        }
        spelllimit$grids.add(grid);
        return grid;
    }

    @Override
    public void spelllimit$with(OwnGrid grid, Runnable action) {
        OwnGrid before = spelllimit$used;
        if (grid == before) {
            action.run();
            return;
        }
        CraftingContainer matrix = craftMatrix;
        ResultContainer result = craftResult;
        HashSet<CraftingTerminalMenu> menus = craftingListeners;
        PlatformRecipe recipe = currentRecipe;
        boolean refilling = refillingGrid;
        int cooldown = craftingCooldown;
        spelllimit$used = grid;
        craftMatrix = grid.matrix;
        craftResult = grid.result;
        craftingListeners = grid.menus;
        currentRecipe = grid.recipe;
        refillingGrid = grid.refilling;
        craftingCooldown = grid.cooldown;
        try {
            action.run();
        } finally {
            grid.recipe = currentRecipe;
            grid.refilling = refillingGrid;
            grid.cooldown = craftingCooldown;
            spelllimit$used = before;
            craftMatrix = matrix;
            craftResult = result;
            craftingListeners = menus;
            currentRecipe = recipe;
            refillingGrid = refilling;
            craftingCooldown = cooldown;
        }
    }

    @WrapMethod(method = "getRecipe", remap = false)
    private PlatformRecipe spelllimit$ownChoice(Operation<PlatformRecipe> original) {
        OwnGrid grid = spelllimit$used;
        if (grid == null || grid.choices == null) {
            return original.call();
        }
        return PlatformRecipe.of(GridRecipes.find(grid, ((CraftingTerminalBlockEntity) (Object) this).m_58904_()).orElse(null));
    }

    @Inject(method = "updateServer", at = @At("TAIL"), remap = false)
    private void spelllimit$nextTick(CallbackInfo info) {
        if (spelllimit$grids != null) {
            for (OwnGrid grid : spelllimit$grids) {
                grid.cooldown = 0;
            }
        }
    }

    @Inject(method = "unregisterCrafting", at = @At("HEAD"), cancellable = true, remap = false)
    private void spelllimit$close(CraftingTerminalMenu menu, CallbackInfo info) {
        OwnGrid grid = ((OwnGrid.Menu) menu).spelllimit$grid();
        if (grid == null) {
            return;
        }
        info.cancel();
        if (!spelllimit$grids.remove(grid)) {
            return;
        }
        grid.menus.clear();
        CraftingTerminalBlockEntity terminal = (CraftingTerminalBlockEntity) (Object) this;
        Player player = menu.getPlayer();
        for (int slot = 0; slot < grid.matrix.m_6643_(); slot++) {
            ItemStack left = grid.matrix.m_8016_(slot);
            if (!left.m_41619_() && !terminal.m_58901_()) {
                left = terminal.pushStack(left);
            }
            if (left.m_41619_()) {
                continue;
            }
            // the same as a vanilla crafting table does when it is closed
            if (player.m_6084_() && !(player instanceof ServerPlayer online && online.m_9232_())) {
                player.m_150109_().m_150079_(left);
            } else {
                player.m_36176_(left, false);
            }
        }
    }
}
