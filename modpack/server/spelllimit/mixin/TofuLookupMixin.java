package jp.taro.spelllimit.mixin;

import baguchan.tofucraft.recipe.BitternRecipe;
import baguchan.tofucraft.recipe.HardenRecipe;
import java.util.Collection;
import jp.taro.spelllimit.TofuRecipes;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Every Create press looks for a tofu recipe 20 times a second, and each time all 16,000 recipes are collected. */
@Pseudo
@Mixin(targets = "baguchan.tofucraft.utils.RecipeHelper", remap = false)
abstract class TofuLookupMixin {
    @Redirect(method = {"getTofu", "getBitternResult"}, remap = false, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager;m_44051_()Ljava/util/Collection;", remap = false))
    private static Collection<Recipe<?>> spelllimit$onlyTofu(RecipeManager manager) {
        return TofuRecipes.of(manager, recipe -> recipe instanceof HardenRecipe || recipe instanceof BitternRecipe);
    }
}
