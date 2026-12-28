package jp.taro.terminalhelper.mixin;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import jp.taro.terminalhelper.Layouts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every message of a terminal's screen to the server passes here; "fill" lays out a recipe. */
@Pseudo
@Mixin(targets = "com.tom.storagemod.gui.StorageTerminalMenu", remap = false)
abstract class FillMixin {
    @Inject(method = "sendMessage", at = @At("HEAD"), remap = false)
    private void terminalhelper$remember(CompoundTag message, CallbackInfo info) {
        if ((Object) this instanceof CraftingTerminalMenu menu && message.m_128441_("fill")) {
            ResourceLocation recipe = ResourceLocation.m_135820_(message.m_128461_("fill"));
            if (recipe != null) {
                Layouts.onFill(menu, recipe);
            }
        }
    }
}
