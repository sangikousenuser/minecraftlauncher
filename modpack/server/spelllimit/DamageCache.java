package jp.taro.spelllimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.item.Item;

/** Highest damage value of an item with given data, worked out once by AE2's own method and then remembered. */
public final class DamageCache {
    public record Entry(Item item, Object caps, int generation, int value) {
    }

    /** Implemented by AE2's shared copies of item data. */
    public interface Holder {
        Entry spelllimit$entry();

        void spelllimit$entry(Entry entry);
    }

    /** Items without any data. */
    public static final Map<Item, Entry> PLAIN = new ConcurrentHashMap<>();
    /** Data packs can change items, so a reload starts over. */
    public static volatile int generation;

    private DamageCache() {
    }
}
