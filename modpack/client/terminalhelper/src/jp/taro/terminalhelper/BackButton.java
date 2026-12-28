package jp.taro.terminalhelper;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.gui.CraftingTerminalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Shows what was being crafted before; a click lays it out again. */
final class BackButton extends Button {
    private static final int SIZE = 18;
    private final CraftingTerminalScreen screen;
    private ResourceLocation shown;
    private int shownCount;
    private ItemStack result = ItemStack.f_41583_;

    BackButton(CraftingTerminalScreen screen) {
        super(0, 0, SIZE, SIZE, Component.m_237119_(), button -> Layouts.goBack((CraftingTerminalMenu) screen.m_6262_()), f_252438_);
        this.screen = screen;
        update();
    }

    void update() {
        ResourceLocation recipe = Layouts.previous();
        f_93624_ = recipe != null;
        m_252865_(screen.getGuiLeft() + 92);
        m_253211_(screen.getGuiTop() + screen.getYSize() - 109);
        if (recipe == null || recipe.equals(shown) && shownCount == Layouts.count()) {
            return;
        }
        shown = recipe;
        shownCount = Layouts.count();
        var level = Minecraft.m_91087_().f_91073_;
        result = level.m_7465_().m_44043_(recipe).map(found -> found.m_8043_(level.m_9598_())).orElse(ItemStack.f_41583_);
        MutableComponent text = Component.m_237110_("terminalhelper.back", result.m_41786_());
        if (shownCount > 1) {
            text.m_130946_("\n").m_7220_(Component.m_237110_("terminalhelper.more", shownCount - 1));
        }
        m_93666_(text);
        m_257544_(Tooltip.m_257550_(text));
    }

    @Override
    protected void m_87963_(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.m_87963_(graphics, mouseX, mouseY, partial);
        int x = m_252754_();
        int y = m_252907_();
        graphics.m_280203_(result, x + 1, y + 1);
        graphics.m_280168_().m_85836_();
        graphics.m_280168_().m_252880_(0, 0, 200);
        // a small arrow to the left in the corner
        for (int width = 0; width < 3; width++) {
            graphics.m_280509_(x + 1 + width, y + 12 - width, x + 2 + width, y + 13 + width, 0xFFFFE060);
        }
        graphics.m_280509_(x + 4, y + 12, x + 8, y + 13, 0xFFFFE060);
        graphics.m_280168_().m_85849_();
    }

    @Override
    public void m_168797_(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        m_168802_(output);
    }
}
