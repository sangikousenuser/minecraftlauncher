package jp.taro.terminalhelper;

import com.tom.storagemod.gui.CraftingTerminalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;

public final class ClientEvents {
    private ClientEvents() {
    }

    public static Button backButton(CraftingTerminalScreen screen) {
        return new BackButton(screen);
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof TitleScreen && ModList.get().isLoaded("jeresources")) {
            LootPreload.start();
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        WirelessOpener.tick();
        if (Minecraft.m_91087_().f_91080_ instanceof CraftingTerminalScreen screen) {
            for (GuiEventListener widget : screen.m_6702_()) {
                if (widget instanceof BackButton button) {
                    button.update();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            JeiStart.frame();
        }
    }

    /** JEI's list is missing from the screens until it is ready; say why. */
    @SubscribeEvent
    public static void onDraw(ScreenEvent.Render.Post event) {
        if (JeiStart.isPending() && event.getScreen() instanceof AbstractContainerScreen<?>) {
            Font font = Minecraft.m_91087_().f_91062_;
            Component text = Component.m_237115_("terminalhelper.jei_loading");
            event.getGuiGraphics().m_280430_(font, text, event.getScreen().f_96543_ - font.m_92852_(text) - 6,
                    event.getScreen().f_96544_ - 16, 0xAAAAAA);
        }
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        Layouts.forget();
        WirelessOpener.forget();
    }
}
