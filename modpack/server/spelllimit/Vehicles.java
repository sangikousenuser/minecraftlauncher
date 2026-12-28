package jp.taro.spelllimit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Superb Warfare goes through every entity of the world each time a projectile looks for something to hit, to find its
 * own vehicles. Here it is given only the vehicles. The list is made anew after any vehicle came or went, in the order
 * in which the world lists them, so the outcome is the same.
 */
public final class Vehicles {
    private static final Class<?> VEHICLE = find();
    private static volatile int changes;

    private Vehicles() {
    }

    /** What a level remembers. */
    public interface Holder {
        Known spelllimit$vehicles();

        void spelllimit$vehicles(Known known);

        Iterable<Entity> spelllimit$everything();
    }

    public record Known(int changes, List<Entity> vehicles) {
    }

    /** Called before an entity is listed in, or taken off the list of, a world. */
    public static void changed(Object entity) {
        if (VEHICLE != null && VEHICLE.isInstance(entity)) {
            changes++;
        }
    }

    /** Called by Superb Warfare instead of asking for all entities; see {@link ItemPatch}. */
    public static Iterable<Entity> in(Level level) {
        Holder holder = (Holder) level;
        if (VEHICLE == null) {
            return holder.spelllimit$everything();
        }
        int now = changes;
        Known known = holder.spelllimit$vehicles();
        if (known == null || known.changes() != now) {
            List<Entity> found = new ArrayList<>();
            for (Entity entity : holder.spelllimit$everything()) {
                if (VEHICLE.isInstance(entity)) {
                    found.add(entity);
                }
            }
            known = new Known(now, List.copyOf(found));
            holder.spelllimit$vehicles(known);
        }
        return known.vehicles();
    }

    private static Class<?> find() {
        try {
            return Class.forName("com.atsuishio.superbwarfare.entity.OBBEntity", false, Vehicles.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }
}
