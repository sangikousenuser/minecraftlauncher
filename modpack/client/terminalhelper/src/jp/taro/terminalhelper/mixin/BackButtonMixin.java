package jp.taro.terminalhelper.mixin;

import com.tom.storagemod.gui.CraftingTerminalScreen;
import jp.taro.terminalhelper.ClientEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The terminal sets up its buttons again by itself, for example in tall mode, without telling Forge. */
@Mixin(value = CraftingTerminalScreen.class, remap = false)
abstract class BackButtonMixin extends Screen {
    private BackButtonMixin() {
        super(Component.m_237119_());
    }

    @Inject(method = "m_7856_", at = @At("TAIL"), remap = false)
    private void terminalhelper$addButton(CallbackInfo info) {
        m_142416_(ClientEvents.backButton((CraftingTerminalScreen) (Object) this));
    }
}
