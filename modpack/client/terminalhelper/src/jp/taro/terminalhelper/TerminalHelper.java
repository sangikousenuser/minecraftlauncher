package jp.taro.terminalhelper;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Client-side comforts for Tom's Simple Storage crafting terminals. Needs nothing on the server. */
@Mod("terminalhelper")
public final class TerminalHelper {
    public TerminalHelper() {
        if (FMLEnvironment.dist.isClient()) {
            MinecraftForge.EVENT_BUS.register(ClientEvents.class);
            MinecraftForge.EVENT_BUS.register(HistoryList.class);
        }
    }
}
