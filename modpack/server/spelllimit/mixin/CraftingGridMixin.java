package jp.taro.spelllimit.mixin;

import jp.taro.spelllimit.HeldGrid;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** See {@link CraftingResultMixin}. */
@Mixin(value = TransientCraftingContainer.class, remap = false)
abstract class CraftingGridMixin implements HeldGrid {
    @Shadow(remap = false)
    @Final
    private AbstractContainerMenu f_286998_;
    @Unique
    private int spelllimit$holds;
    @Unique
    private boolean spelllimit$changed;

    @Redirect(method = {"m_7407_", "m_6836_"}, remap = false, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;m_6199_(Lnet/minecraft/world/Container;)V", remap = false))
    private void spelllimit$tellMenu(AbstractContainerMenu menu, Container grid) {
        if (spelllimit$holds > 0) {
            spelllimit$changed = true;
        } else {
            menu.m_6199_(grid);
        }
    }

    @Override
    public void spelllimit$hold() {
        spelllimit$holds++;
    }

    @Override
    public void spelllimit$release() {
        if (--spelllimit$holds == 0 && spelllimit$changed) {
            spelllimit$changed = false;
            f_286998_.m_6199_((Container) (Object) this);
        }
    }
}
