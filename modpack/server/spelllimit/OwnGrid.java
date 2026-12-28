package jp.taro.spelllimit;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.platform.PlatformRecipe;
import com.tom.storagemod.util.CraftingMatrix;
import java.util.HashSet;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;

/**
 * A crafting grid of one player's own at a Tom's Simple Storage crafting terminal that somebody else is using already.
 * The terminal has one grid, and its code works on the fields that hold it; see CraftingTerminalMixin for the exchange.
 */
public final class OwnGrid {
    public final CraftingContainer matrix;
    public final ResultContainer result = new ResultContainer();
    public final HashSet<CraftingTerminalMenu> menus = new HashSet<>();
    public PlatformRecipe recipe;
    public boolean refilling;
    public int cooldown;
    /** What Polymorph knows about this grid (GridRecipes), or null without that mod. */
    public Object choices;

    public OwnGrid(Runnable changed) {
        matrix = new CraftingMatrix(3, 3, changed);
    }

    /** Added to the terminal's block entity. */
    public interface Terminal {
        /** The grid for a player who opens the terminal; null is the terminal's own one. */
        OwnGrid spelllimit$open(Player player);

        /** Runs an action of a player with that player's grid in place of the terminal's. */
        void spelllimit$with(OwnGrid grid, Runnable action);
    }

    /** Added to the terminal's menu. */
    public interface Menu {
        OwnGrid spelllimit$grid();
    }
}
