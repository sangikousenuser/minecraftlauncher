package jp.taro.spelllimit;

import com.mojang.brigadier.context.CommandContext;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Iron's Spellbooks' Spectral Hammer digs a (2r+1) x (2r+1) x (d+1) box whose size follows the
 * caster's spell power. It searches, breaks and collects the whole box in one tick, so stacked gems
 * hang the server until the watchdog kills it. Hammers bigger than SMALL_* are taken over here: the
 * entity keeps its animation and sound, and a {@link DigJob} digs the same blocks over many ticks,
 * several chunks at a time.
 *
 * Minecraft members use their SRG names (m_..., f_...) because the jar is built without Gradle.
 */
@Mod("spelllimit")
public class SpellLimit {
    static final Logger LOG = LogManager.getLogger("spelllimit");
    /** Up to this size the spell's own code runs untouched; it is quick enough. */
    private static final int SMALL_RADIUS = 8;
    private static final int SMALL_DEPTH = 16;
    /** Spell power 500: a level 5 hammer at 100 times the normal power. */
    private static final int MAX_RADIUS = 250;
    private static final int MAX_DEPTH = 500;
    /** The entity hits the ground this many ticks after it appears. */
    private static final int IMPACT_DELAY = 13;
    /**
     * Digging fills each tick up to TICK_TARGET. When the world itself is that slow, mostly because of
     * water pouring into the hole, MIN_BUDGET keeps the dig alive without feeding it more water.
     */
    private static final long TICK_TARGET = 40_000_000L;
    private static final long MIN_BUDGET = 1_000_000L;
    private static final String HAMMER =
            "io.redspace.ironsspellbooks.entity.spells.spectral_hammer.SpectralHammer";

    /** How many chunks are dug at the same time, counting the server thread. More than the CPU has gains nothing. */
    static volatile int parallel = Math.max(1, Integer.getInteger("spelllimit.parallel",
            Math.min(16, Runtime.getRuntime().availableProcessors())));
    private static final AtomicInteger WORKERS = new AtomicInteger();
    /** Threads start when needed and end after a minute without work. */
    private static final ExecutorService POOL = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "spelllimit-" + WORKERS.incrementAndGet());
        thread.setContextClassLoader(SpellLimit.class.getClassLoader());
        thread.setDaemon(true);
        return thread;
    });

    private static final List<DigJob> JOBS = new ArrayList<>();
    private static final ArrayDeque<DigJob> NEW_JOBS = new ArrayDeque<>();
    private static long tickStart;

    public SpellLimit() {
        JoinGuard.register();
        MinecraftForge.EVENT_BUS.addListener(SpellLimit::onJoin);
        MinecraftForge.EVENT_BUS.addListener(SpellLimit::onTick);
        MinecraftForge.EVENT_BUS.addListener(SpellLimit::onStopping);
        MinecraftForge.EVENT_BUS.addListener(SpellLimit::onCommands);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TagsUpdatedEvent event) -> DamageCache.generation++);
        MinecraftForge.EVENT_BUS.addListener(SafeRandom::onLoad);
        MinecraftForge.EVENT_BUS.addListener(SafeGoals::onJoin);
        LOG.info("Spectral Hammer digs up to radius {} / depth {}, {} chunks at a time", MAX_RADIUS, MAX_DEPTH, parallel);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        Entity hammer = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || !hammer.getClass().getName().equals(HAMMER)) {
            return;
        }
        try {
            int radius = field(hammer, "radius").getInt(hammer);
            int depth = field(hammer, "depth").getInt(hammer);
            if (radius <= SMALL_RADIUS && depth <= SMALL_DEPTH) {
                return;
            }
            Field target = field(hammer, "blockHitResult");
            BlockHitResult hit = (BlockHitResult) target.get(hammer);
            Player owner = (Player) field(hammer, "owner").get(hammer);
            target.set(hammer, null); // the entity now digs nothing itself
            if (hit != null && hit.m_6662_() != HitResult.Type.MISS) {
                NEW_JOBS.add(new DigJob(level, owner, hit, hammer.m_20183_(), Math.min(radius, MAX_RADIUS),
                        Math.min(depth, MAX_DEPTH), level.m_7654_().m_129921_() + IMPACT_DELAY));
                LOG.info("Digging a Spectral Hammer of radius {} / depth {} by {} at {} over many ticks", radius, depth,
                        owner == null ? "nobody" : owner.m_6302_(), hit.m_82425_());
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            // The mod changed: drop the hammer rather than risk hanging the server.
            LOG.error("Cannot take over the Spectral Hammer, cancelling it", e);
            event.setCanceled(true);
        }
    }

    private static Field field(Entity hammer, String name) throws ReflectiveOperationException {
        Field field = hammer.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
            return;
        }
        int now = event.getServer().m_129921_();
        while (!NEW_JOBS.isEmpty() && NEW_JOBS.peek().startTick <= now) {
            DigJob job = NEW_JOBS.poll();
            if (job.start()) {
                JOBS.add(job);
            }
        }
        if (JOBS.isEmpty()) {
            return;
        }
        long begin = System.nanoTime();
        long budget = Math.max(MIN_BUDGET, TICK_TARGET - (begin - tickStart));
        int left = JOBS.size();
        for (Iterator<DigJob> it = JOBS.iterator(); it.hasNext(); left--) {
            DigJob job = it.next();
            // Time that one job leaves unused goes to the ones after it.
            long share = Math.max(0, begin + budget - System.nanoTime()) / left;
            try {
                if (job.tick(now, tickStart, System.nanoTime() + share)) {
                    it.remove();
                }
            } catch (RuntimeException e) {
                LOG.error("Giving up on a Spectral Hammer", e);
                it.remove();
                job.finishNow("failed");
            }
        }
    }

    /**
     * Runs the work on up to {@link #parallel} threads, this one included, and returns when all of it is
     * done. Nothing else happens on the server thread meanwhile, which is what makes it safe.
     */
    static void runAll(ServerLevel level, List<Runnable> work) {
        ConcurrentLinkedQueue<Runnable> open = new ConcurrentLinkedQueue<>(work);
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();
        Runnable worker = () -> {
            for (Runnable next; (next = open.poll()) != null;) {
                try {
                    next.run();
                } catch (Throwable e) {
                    errors.add(e);
                }
            }
        };
        int helpers = Math.min(parallel, work.size()) - 1;
        CountDownLatch running = new CountDownLatch(Math.max(0, helpers));
        for (int i = 0; i < helpers; i++) {
            POOL.execute(() -> {
                try {
                    worker.run();
                } finally {
                    running.countDown();
                }
            });
        }
        worker.run();
        try {
            while (!running.await(2, TimeUnit.SECONDS)) {
                // Not expected: a worker asked the server thread for a chunk. Answer, or both wait forever.
                LOG.warn("Digging threads are waiting for the server thread");
                while (level.m_7726_().m_8466_()) {
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Digging failed", errors.peek());
        }
    }

    private static void onStopping(ServerStoppingEvent event) {
        for (DigJob job : JOBS) {
            job.finishNow("stopped by the server shutting down");
        }
        JOBS.clear();
        NEW_JOBS.clear();
    }

    /** Ends the owner's digs, or everybody's if owner is null; what was dug so far is dropped. */
    private static int stop(Player owner, String why) {
        int stopped = 0;
        for (DigJob job : JOBS) {
            if (job.isDigging() && (owner == null || job.isOwnedBy(owner))) {
                job.finish(why);
                stopped++;
            }
        }
        return stopped;
    }

    /** /hammerstop ends your own digs; "/hammerstop all" (operators) ends everybody's. */
    private static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.m_82127_("hammerstop")
                .executes(c -> c.getSource().m_81373_() instanceof Player player ? reply(c, stop(player, "stopped")) : 0)
                .then(Commands.m_82127_("all").requires(s -> s.m_6761_(2)).executes(c -> reply(c, stop(null, "stopped")))));
    }

    private static int reply(CommandContext<CommandSourceStack> context, int stopped) {
        context.getSource().m_288197_(() -> Component.m_237113_("Spectral Hammer: stopped " + stopped), true);
        return stopped;
    }
}
