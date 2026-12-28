package jp.taro.terminalhelper;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;

/**
 * Tom's terminal sorts its whole list each time an amount changes and builds the names of both items for every
 * single comparison. While one sort runs, each name is built once here instead. The order stays exactly the same.
 */
public final class SortNames {
    private static final ThreadLocal<Map<ItemStack, String>> NAMES = new ThreadLocal<>();

    private SortNames() {
    }

    public static void begin() {
        NAMES.set(new IdentityHashMap<>());
    }

    public static void end() {
        NAMES.remove();
    }

    /** The name, or null when no sort of a terminal's screen is running. */
    public static String get(ItemStack stack) {
        Map<ItemStack, String> names = NAMES.get();
        return names == null ? null : names.computeIfAbsent(stack, key -> key.m_41786_().getString());
    }
}
