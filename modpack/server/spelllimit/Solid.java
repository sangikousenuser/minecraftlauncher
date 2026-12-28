package jp.taro.spelllimit;

import java.util.Iterator;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

/**
 * Dropped items can never be bumped into (Entity.canBeCollidedWith is false for them), yet each one looked at every other
 * one in the same 16-block cube, two to four times a tick. While something asks what it bumps into, the entity lists leave
 * plain dropped items out.
 */
public final class Solid {
    /** The thread that is asking right now. Another thread in between only means that nothing is left out. */
    private static volatile Thread asking;

    /** False for the kinds (boats, minecarts) that decide for themselves what they bump into. */
    private static final ClassValue<Boolean> USUAL = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> kind) {
            try {
                return kind.getMethod("m_7337_", Entity.class).getDeclaringClass() == Entity.class;
            } catch (Throwable t) {
                return false;
            }
        }
    };

    private Solid() {
    }

    public static boolean usual(Entity asker) {
        return asker == null || USUAL.get(asker.getClass());
    }

    public static boolean plainItem(Object entity) {
        return entity.getClass() == ItemEntity.class;
    }

    public static Thread begin() {
        Thread before = asking;
        asking = Thread.currentThread();
        return before;
    }

    public static void end(Thread before) {
        asking = before;
    }

    public static boolean asked() {
        return asking == Thread.currentThread();
    }

    /** Implemented by the entity lists. */
    public interface Lists<T> {
        Iterator<T> spelllimit$withoutItems();
    }
}
