package jp.taro.spelllimit.mixin;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.tile.CraftingTerminalBlockEntity;
import jp.taro.spelllimit.OwnGrid;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Taking the result uses up what is in the grid of the player who takes it; see {@link CraftingTerminalMixin}. */
@Pseudo
@Mixin(targets = "com.tom.storagemod.gui.CraftingTerminalMenu$Result", remap = false)
abstract class CraftingTerminalResultMixin {
    @Shadow(remap = false)
    @Final
    CraftingTerminalMenu this$0;

    @Redirect(method = "m_142406_", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/tom/storagemod/tile/CraftingTerminalBlockEntity;craft(Lnet/minecraft/world/entity/player/Player;)V"))
    private void spelllimit$craft(CraftingTerminalBlockEntity terminal, Player player) {
        OwnGrid grid = ((OwnGrid.Menu) this$0).spelllimit$grid();
        if (grid == null) {
            terminal.craft(player);
        } else {
            ((OwnGrid.Terminal) terminal).spelllimit$with(grid, () -> terminal.craft(player));
        }
    }
}
