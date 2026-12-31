package jp.taro.terminalhelper.mixin;

import mezz.jei.gui.input.GuiTextFieldFilter;
import mezz.jei.gui.overlay.IngredientListOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = IngredientListOverlay.class, remap = false)
public interface JeiOverlayAccess {
    @Accessor(value = "searchField", remap = false)
    GuiTextFieldFilter terminalhelper$searchField();

    @Invoker(value = "isSearchDisplayed", remap = false)
    boolean terminalhelper$isSearchDisplayed();
}
