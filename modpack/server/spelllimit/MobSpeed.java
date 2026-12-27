package jp.taro.spelllimit;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps mobs from moving absurdly far in one tick. The game looks at every block in the box a move spans,
 * so one mob thrown at 270 blocks per tick stops the server for seconds. Apotheosis' Rebounding does
 * that at level 100: it pushes attackers by 200 times their distance, once per piece of armor.
 */
public final class MobSpeed {
    /** Blocks per tick; the game itself drops anything faster per axis when it loads an entity. */
    private static final double MAX = 10;
    private static final long LOG_EVERY = 60_000_000_000L;
    private static long lastLog = System.nanoTime() - LOG_EVERY;

    private MobSpeed() {
    }

    /**
     * Called at the start of every Entity.move. It has to be here: a mob is pushed by its own attack in
     * the middle of its tick and moves right after, with no event in between.
     */
    public static Vec3 limit(Entity entity, MoverType type, Vec3 move) {
        if (type != MoverType.SELF || move.m_82556_() <= MAX * MAX
                || !(entity instanceof Mob) || entity.m_9236_().f_46443_) {
            return move;
        }
        long now = System.nanoTime();
        if (now - lastLog >= LOG_EVERY) {
            lastLog = now;
            SpellLimit.LOG.info("Slowed {} at {} from {} to {} blocks per tick (logged once a minute at most)",
                    entity.m_6095_(), entity.m_20183_(), Math.round(move.m_82553_()), Math.round(MAX));
        }
        // The stored speed too, or the mob would keep flying at the limit until it has worn off.
        entity.m_20256_(shorten(entity.m_20184_()));
        return shorten(move);
    }

    /** Same direction, at most MAX long. Also ends speeds that are infinite or not a number. */
    private static Vec3 shorten(Vec3 speed) {
        double length = speed.m_82553_();
        if (length <= MAX) {
            return speed;
        }
        return Double.isFinite(length) ? speed.m_82490_(MAX / length) : Vec3.f_82478_;
    }
}
