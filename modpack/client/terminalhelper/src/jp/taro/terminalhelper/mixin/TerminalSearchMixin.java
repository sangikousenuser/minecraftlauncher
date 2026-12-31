package jp.taro.terminalhelper.mixin;

import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import com.tom.storagemod.platform.PlatformEditBox;
import jp.taro.terminalhelper.HistoryList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the search when a terminal is closed and opened again, whatever the terminal's own setting is. */
@Mixin(value = AbstractStorageTerminalScreen.class, remap = false)
abstract class TerminalSearchMixin {
    @Shadow(remap = false)
    protected PlatformEditBox searchField;
    @Shadow(remap = false)
    protected boolean loadedSearch;

    @Inject(method = "m_7856_", at = @At("TAIL"), remap = false)
    private void terminalhelper$sameSearch(CallbackInfo info) {
        if (HistoryList.onTerminalField(searchField)) {
            // otherwise the terminal's own memory, which all players share, would replace it
            loadedSearch = true;
        }
    }
}
