package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.JeiStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
abstract class PauseRecipesMixin {
    @Inject(method = "addRecipe", at = @At("HEAD"), remap = false)
    private void terminalhelper$pause(CallbackInfoReturnable<?> info) {
        JeiStart.pause();
    }
}
