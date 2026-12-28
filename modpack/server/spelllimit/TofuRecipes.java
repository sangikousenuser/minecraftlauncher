package jp.taro.spelllimit;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import jp.taro.spelllimit.mixin.RecipeManagerAccessor;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;

/** The few TofuCraft recipes among all recipes. Read again after a data pack reload, and every 5 seconds anyway. */
public final class TofuRecipes {
    private static final long MAX_AGE = 5_000_000_000L;

    private record Found(RecipeManager manager, Object recipes, long time, List<Recipe<?>> list) {
    }

    private static volatile Found found;

    private TofuRecipes() {
    }

    public static Collection<Recipe<?>> of(RecipeManager manager, Predicate<Recipe<?>> isTofu) {
        Object recipes = ((RecipeManagerAccessor) manager).spelllimit$recipes();
        long now = System.nanoTime();
        Found last = found;
        if (last == null || last.manager != manager || last.recipes != recipes || now - last.time > MAX_AGE) {
            last = new Found(manager, recipes, now, manager.m_44051_().stream().filter(isTofu).toList());
            found = last;
        }
        return last.list;
    }
}
