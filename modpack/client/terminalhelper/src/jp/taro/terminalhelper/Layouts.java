package jp.taro.terminalhelper;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Remembers which recipe was laid out in the crafting terminal before another one was put there, so that it can be laid
 * out again after making an ingredient. Only the recipe is remembered: the terminal returns the items to the storage and
 * takes them out again itself, so nothing can be lost or doubled.
 */
public final class Layouts {
    private static final int MOST = 9;
    private static final Deque<ResourceLocation> PAST = new ArrayDeque<>();
    private static ResourceLocation now;

    private Layouts() {
    }

    /** The recipe to go back to, or null. */
    public static ResourceLocation previous() {
        return PAST.peek();
    }

    public static int count() {
        return PAST.size();
    }

    public static void forget() {
        PAST.clear();
        now = null;
    }

    /** Called before the terminal is told to lay out a recipe, by JEI or by {@link #goBack}. */
    public static void onFill(CraftingTerminalMenu menu, ResourceLocation next) {
        if (PAST.contains(next)) {
            // back to an earlier one: the later ones were steps on the way
            while (!PAST.pop().equals(next)) {
                continue;
            }
        } else {
            ResourceLocation current = current(menu);
            if (current != null && !current.equals(next)) {
                PAST.push(current);
                if (PAST.size() > MOST) {
                    PAST.removeLast();
                }
            }
        }
        now = next;
    }

    public static void goBack(CraftingTerminalMenu menu) {
        ResourceLocation recipe = PAST.peek();
        if (recipe != null) {
            fill(menu, recipe);
        }
    }

    /** The same message as JEI's button in the terminal sends. */
    public static void fill(CraftingTerminalMenu menu, ResourceLocation recipe) {
        CompoundTag message = new CompoundTag();
        message.m_128359_("fill", recipe.toString());
        menu.sendMessage(message);
    }

    /** What is laid out in the terminal: also a recipe of which some or all ingredients were missing. */
    private static ResourceLocation current(CraftingTerminalMenu menu) {
        Level level = Minecraft.m_91087_().f_91073_;
        CraftingContainer grid = (CraftingContainer) menu.m_38853_(1).f_40218_;
        Recipe<?> last = now == null ? null : level.m_7465_().m_44043_(now).orElse(null);
        if (last != null && belongsTo(grid, last)) {
            return now;
        }
        Optional<CraftingRecipe> laidOut = level.m_7465_().m_44015_(RecipeType.f_44107_, grid, level);
        return laidOut.map(Recipe::m_6423_).orElse(null);
    }

    private static boolean belongsTo(CraftingContainer grid, Recipe<?> recipe) {
        for (int slot = 0; slot < grid.m_6643_(); slot++) {
            ItemStack stack = grid.m_8020_(slot);
            boolean known = stack.m_41619_();
            for (Ingredient ingredient : recipe.m_7527_()) {
                known = known || ingredient.test(stack);
            }
            if (!known) {
                return false;
            }
        }
        return true;
    }
}
