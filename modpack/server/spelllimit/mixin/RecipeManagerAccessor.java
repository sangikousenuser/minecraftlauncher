package jp.taro.spelllimit.mixin;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = RecipeManager.class, remap = false)
public interface RecipeManagerAccessor {
    @Accessor(value = "f_44007_", remap = false)
    Map<RecipeType<?>, Map<ResourceLocation, Recipe<?>>> spelllimit$recipes();
}
