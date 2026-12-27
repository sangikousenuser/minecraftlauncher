package jp.taro.spelllimit;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Ends hits that cause further hits without end. Many effects answer a hit with another one, and two that
 * answer each other multiply: a level 100 weapon against the wrong armor froze the server for 49 seconds.
 * The two known pairs are fixed where they start (see the mixins); this stops the ones nobody has met yet.
 */
public final class HurtLimit {
    /** Hits inside hits inside hits; about 500 of them overflow the stack and crash the server. */
    private static final int MAX_DEPTH = 32;
    /** Hits caused by one hit. The largest normal case is about 300: Multihits 100 with armor that splits damage. */
    private static final int MAX_CAUSED = 1000;
    private static final long LOG_EVERY = 60_000_000_000L;
    private static long lastLog = System.nanoTime() - LOG_EVERY;

    private static final ThreadLocal<HurtLimit> CURRENT = ThreadLocal.withInitial(HurtLimit::new);

    private int depth;
    private int caused;

    private HurtLimit() {
    }

    /** Runs LivingEntity.hurt, or skips it if the hit that caused it has already caused too many. */
    public static boolean hurt(LivingEntity target, DamageSource source, float amount, Operation<Boolean> original) {
        if (target.m_9236_().f_46443_) {
            return original.call(source, amount);
        }
        HurtLimit now = CURRENT.get();
        if (now.depth == 0) {
            now.caused = 0;
        } else if (now.depth >= MAX_DEPTH || ++now.caused > MAX_CAUSED) {
            now.log(target, source);
            return false;
        }
        now.depth++;
        try {
            return original.call(source, amount);
        } finally {
            now.depth--;
        }
    }

    private void log(LivingEntity target, DamageSource source) {
        long time = System.nanoTime();
        if (time - lastLog >= LOG_EVERY) {
            lastLog = time;
            SpellLimit.LOG.warn("One hit on {} at {} caused {} more, {} deep; skipping the rest. Last: {} by {} (logged once a minute at most)",
                    target.m_6095_(), target.m_20183_(), caused, depth, source.m_19385_(), source.m_7639_());
        }
    }
}
