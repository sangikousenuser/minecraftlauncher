package jp.taro.terminalhelper;

import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** Not an error: JEI's way to add a line to the tooltip of its button and leave the button usable. */
public final class OpensTerminal implements IRecipeTransferError {
    public static final OpensTerminal NOTE = new OpensTerminal();

    @Override
    public Type getType() {
        return Type.COSMETIC;
    }

    @Override
    public int getButtonHighlightColor() {
        return 0;
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip) {
        tooltip.add(Component.m_237115_("terminalhelper.opens_terminal").m_130940_(ChatFormatting.GRAY));
    }
}
