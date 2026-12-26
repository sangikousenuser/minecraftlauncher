package jp.taro.spelllimit;

import java.lang.reflect.Field;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;

/**
 * Gives every world the thread-safe variant of its shared random. The normal one crashes the server when
 * two threads use it at once, and TaCZ NPCs (tacznpcs 2.1.0) does that: it equips the NPCs of villages
 * and outposts from the chunk generation threads ("Accessing LegacyRandomSource from multiple threads").
 */
final class SafeRandom {
    private SafeRandom() {
    }

    /** Runs before the world generates its first chunk. */
    static void onLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        try {
            Field random = Level.class.getDeclaredField("f_46441_");
            random.setAccessible(true);
            random.set(level, RandomSource.m_216337_());
            SpellLimit.LOG.info("Thread-safe random in {}", level.m_46472_().m_135782_());
        } catch (ReflectiveOperationException | RuntimeException e) {
            SpellLimit.LOG.error("Cannot replace the random of a world; generating villages may crash the server", e);
        }
    }
}
