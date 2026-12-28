package jp.taro.terminalhelper.mixin;

import java.util.List;
import java.util.function.Consumer;
import jp.taro.terminalhelper.JeiStart;
import mezz.jei.api.IModPlugin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "mezz.jei.library.load.PluginCaller", remap = false)
abstract class JeiPluginsMixin {
    @Redirect(method = "callOnPlugins", remap = false,
            at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V", remap = false))
    private static void terminalhelper$onePerTurn(Consumer<Object> part, Object plugin, String phase,
            List<IModPlugin> plugins, Consumer<IModPlugin> samePart) {
        JeiStart.call(phase, ((IModPlugin) plugin).getPluginUid().toString(), () -> part.accept(plugin));
    }
}
