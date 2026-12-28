package jp.taro.terminalhelper;

import com.tom.storagemod.gui.CraftingTerminalMenu;
import com.tom.storagemod.gui.CraftingTerminalScreen;
import com.tom.storagemod.item.WirelessTerminal;
import com.tom.storagemod.network.NetworkHandler;
import com.tom.storagemod.util.PlayerInvUtil;
import java.util.List;
import java.util.function.Function;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Opens the wireless terminal the player carries, the way its key does, and lays out a recipe in it. */
public final class WirelessOpener {
    /** The slots of a 3x3 recipe that fit in the inventory's 2x2 grid; the same as in JEI. */
    private static final List<Integer> SMALL = List.of(0, 1, 3, 4);
    private static final int GIVE_UP = 100;
    private static final int LIST_WAIT = 20;
    private static ResourceLocation wanted;
    private static int waited;
    private static int shown;

    private WirelessOpener() {
    }

    public static boolean tooBigForInventory(IRecipeSlotsView recipe) {
        List<IRecipeSlotView> slots = recipe.getSlotViews(RecipeIngredientRole.INPUT);
        for (int slot = 0; slot < slots.size(); slot++) {
            if (!SMALL.contains(slot) && !slots.get(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Whether the terminal's key would open something: the same search as the server does for it. */
    public static boolean hasTerminal(Player player) {
        ItemStack found = PlayerInvUtil.findItem(player,
                stack -> stack.m_41720_() instanceof WirelessTerminal terminal && terminal.canOpen(stack)
                        && stack.m_41782_() && stack.m_41783_().m_128441_("BindX"),
                ItemStack.f_41583_, Function.identity());
        return !found.m_41619_();
    }

    public static void open(ResourceLocation recipe) {
        wanted = recipe;
        waited = 0;
        shown = 0;
        NetworkHandler.openTerminal();
    }

    static void tick() {
        if (wanted == null) {
            return;
        }
        if (Minecraft.m_91087_().f_91080_ instanceof CraftingTerminalScreen screen) {
            CraftingTerminalMenu menu = screen.m_6262_();
            // the server can take ingredients out only once it has read the storage, and then it sends the list
            if (!menu.itemList.isEmpty() || ++shown > LIST_WAIT) {
                ResourceLocation recipe = wanted;
                wanted = null;
                Layouts.fill(menu, recipe);
            }
        } else if (++waited > GIVE_UP) {
            wanted = null;
        }
    }

    static void forget() {
        wanted = null;
    }
}
