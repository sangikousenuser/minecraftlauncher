package jp.taro.terminalhelper.mixin;

import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import com.tom.storagemod.platform.PlatformEditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = AbstractStorageTerminalScreen.class, remap = false)
public interface TerminalSearchAccess {
    @Accessor(value = "searchField", remap = false)
    PlatformEditBox terminalhelper$searchField();
}
