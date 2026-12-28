package jp.taro.spelllimit;

import com.illusivesoulworks.polymorph.common.capability.AbstractBlockEntityRecipeData;
import com.tom.storagemod.StorageMod;
import com.tom.storagemod.tile.CraftingTerminalBlockEntity;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/** Polymorph's choice between recipes with the same ingredients, for one player's own grid. */
public final class GridRecipes extends AbstractBlockEntityRecipeData<CraftingTerminalBlockEntity> {
    private final CraftingContainer matrix;

    private GridRecipes(CraftingTerminalBlockEntity terminal, CraftingContainer matrix) {
        super(terminal);
        this.matrix = matrix;
    }

    public static void attach(CraftingTerminalBlockEntity terminal, OwnGrid grid) {
        if (StorageMod.polymorph) {
            grid.choices = new GridRecipes(terminal, grid.matrix);
        }
    }

    public static Optional<CraftingRecipe> find(OwnGrid grid, Level level) {
        return ((GridRecipes) grid.choices).getRecipe(RecipeType.f_44107_, grid.matrix, level, List.of());
    }

    @Override
    protected NonNullList<ItemStack> getInput() {
        NonNullList<ItemStack> input = NonNullList.m_122780_(matrix.m_6643_(), ItemStack.f_41583_);
        for (int slot = 0; slot < input.size(); slot++) {
            input.set(slot, matrix.m_8020_(slot));
        }
        return input;
    }
}
