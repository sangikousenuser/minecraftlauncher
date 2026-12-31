package jp.taro.terminalhelper;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import mezz.jei.common.network.packets.PacketRecipeTransferResult;
import mezz.jei.common.util.RegistryUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.apache.logging.log4j.LogManager;

/**
 * JEI prepares all its recipes and its search while the player joins, and the game stands still for that. Here it
 * starts as soon as before, but does its work in small pieces between the frames, so the world appears first.
 *
 * <p>The work runs on a thread of its own only to be able to pause in the middle of it. That thread and the game's
 * thread take turns; they never run at the same time, so nothing changes while the other one is using it. Plugins of
 * other mods are handed back to the game's thread, one per turn. Leaving, or anything else that needs JEI complete or
 * gone, first does the rest at once.
 *
 * <p>After leaving a server JEI is kept, and used again if the next join brings exactly the same data (see
 * {@link Synced}).
 */
public final class JeiStart {
    private static final boolean ENABLED = !Boolean.getBoolean("terminalhelper.jeiAtOnce");
    /** The only plugin calls that are long and known to work on the other thread, as "phase/plugin". */
    private static final Set<String> LONG_CALLS = Set.of(
            "Registering recipes/jei:minecraft",
            "Registering recipes/irons_spellbooks:jei_plugin",
            "Registering recipes/create:jei_plugin",
            "Registering recipes/tconstruct:jei_plugin",
            "Registering recipes/hyperdaimc:jei",
            "Registering Runtime/jei:forge_gui");
    /** The plugin that, at the end of its part, lets JEI draw on the screens. */
    private static final String SCREENS = "jei:forge_gui";
    private static final boolean KEEP = !Boolean.getBoolean("terminalhelper.jeiAnew");
    private static final boolean DEBUG = Boolean.getBoolean("terminalhelper.debug");
    private static final long MILLI = 1_000_000L;

    private static final Object LOCK = new Object();
    private static volatile Thread worker;
    private static boolean workersTurn;
    private static boolean done;
    private static Runnable errand;
    private static Throwable errandError;
    private static Throwable startError;
    private static volatile long deadline;
    private static volatile boolean noPause;
    private static boolean running;
    private static long begun;
    private static long lastFrame;

    private JeiStart() {
    }

    /** Between two joins: how to stop the JEI that is still there, and what the server had sent for it. */
    private static Runnable keptStop;
    private static Map<String, Object> keptFor;
    private static Map<String, Object> startedFor;
    private static boolean restarting;

    public static boolean isPending() {
        return worker != null;
    }

    public static boolean isWorker() {
        return Thread.currentThread() == worker;
    }

    /** JEI itself starts anew, for example because the languages or textures were loaded again. */
    public static void restarting(boolean now) {
        restarting = now;
        if (now) {
            dropKept();
        }
    }

    /** Leaving a server: JEI stays as it is, in case the next join needs the very same contents. */
    public static void stop(Runnable stop) {
        finish();
        if (!KEEP || restarting || startedFor == null) {
            startedFor = null;
            stop.run();
            return;
        }
        PacketRecipeTransferResult.clearPendingRecipeTransfers();
        keptStop = stop;
        keptFor = startedFor;
        startedFor = null;
    }

    private static void dropKept() {
        Runnable stop = keptStop;
        keptStop = null;
        keptFor = null;
        if (stop != null) {
            stop.run();
        }
    }

    private static Map<String, Object> wanted(Minecraft game) {
        Map<String, Long> synced = Synced.current();
        if (synced == null || game.m_91090_() || game.f_91073_ == null || game.f_91074_ == null) {
            return null;
        }
        Map<String, Object> all = new HashMap<>(synced);
        all.put("server", game.m_91089_() == null ? "" : game.m_91089_().f_105363_);
        all.put("operator items", game.f_91066_.m_257871_().m_231551_());
        all.put("features", game.f_91073_.m_246046_());
        all.put("language", game.m_91102_().m_264236_());
        return all;
    }

    public static void begin(Runnable start) {
        Minecraft game = Minecraft.m_91087_();
        Map<String, Object> wanted = wanted(game);
        if (keptStop != null) {
            if (wanted != null && wanted.equals(keptFor)) {
                keptStop = null;
                keptFor = null;
                startedFor = wanted;
                RegistryUtil.setRegistryAccess(game.f_91073_.m_9598_());
                LogManager.getLogger("terminalhelper").info("Same recipes as before, JEI stays");
                return;
            }
            if (wanted != null) {
                Map<String, Object> before = keptFor;
                LogManager.getLogger("terminalhelper").info("JEI is prepared anew, different: {}",
                        wanted.keySet().stream().filter(k -> !wanted.get(k).equals(before.get(k))).toList());
            }
            dropKept();
        }
        startedFor = wanted;
        if (!ENABLED || worker != null || !game.m_18695_() || game.m_91265_() != null) {
            start.run();
            return;
        }
        done = false;
        noPause = false;
        startError = null;
        begun = System.nanoTime();
        Thread thread = new Thread(() -> work(start), "JEI start");
        thread.setDaemon(true);
        thread.setContextClassLoader(Thread.currentThread().getContextClassLoader());
        worker = thread;
        thread.start();
    }

    private static void work(Runnable start) {
        synchronized (LOCK) {
            awaitTurn(true);
        }
        try {
            start.run();
        } catch (Throwable e) {
            startError = e;
        }
        synchronized (LOCK) {
            done = true;
            workersTurn = false;
            LOCK.notifyAll();
        }
    }

    /** Called once per frame. */
    static void frame() {
        long now = System.nanoTime();
        long frame = Math.min(now - lastFrame, 100 * MILLI);
        lastFrame = now;
        if (worker == null) {
            return;
        }
        Minecraft game = Minecraft.m_91087_();
        long share;
        if (game.f_91080_ instanceof ReceivingLevelScreen) {
            share = 40 * MILLI;
        } else if (game.f_91080_ != null) {
            share = 25 * MILLI;
        } else {
            share = Math.max(8 * MILLI, Math.min(20 * MILLI, frame / 3));
        }
        run(now + share);
        lastFrame = System.nanoTime();
    }

    /** Does all that is left, now. */
    public static void finish() {
        if (worker != null && !running && !isWorker()) {
            run(Long.MAX_VALUE);
        }
    }

    private static void run(long until) {
        running = true;
        deadline = until;
        synchronized (LOCK) {
            workersTurn = true;
            LOCK.notifyAll();
            while (true) {
                awaitTurn(false);
                if (errand == null) {
                    break;
                }
                try {
                    errand.run();
                } catch (Throwable e) {
                    errandError = e;
                }
                errand = null;
                workersTurn = true;
                LOCK.notifyAll();
            }
        }
        running = false;
        if (done) {
            worker = null;
            LogManager.getLogger("terminalhelper").info("JEI was ready {} ms after joining",
                    (System.nanoTime() - begun) / MILLI);
            if (startError != null) {
                startedFor = null;
                throw JeiStart.<RuntimeException>sneaky(startError);
            }
        }
    }

    /** Inside JEI's long loops: lets the game draw a frame when this turn's time is up. */
    public static void pause() {
        if (isWorker() && !noPause && System.nanoTime() > deadline) {
            if (DEBUG && System.nanoTime() - deadline > 30 * MILLI) {
                LogManager.getLogger("terminalhelper").info("{} ms too long before", (System.nanoTime() - deadline) / MILLI,
                        new Throwable());
            }
            handOver();
        }
    }

    /** One plugin's part in one phase of the start. */
    public static void call(String phase, String plugin, Runnable part) {
        if (!isWorker()) {
            part.run();
            return;
        }
        if (phase.equals("Sending Runtime")) {
            noPause = true;
        }
        pause();
        if (LONG_CALLS.contains(phase + '/' + plugin)) {
            part.run();
            if (plugin.equals(SCREENS)) {
                // From here on JEI draws on the screens although JEI is not complete, which ends the game if a recipe
                // is bookmarked. So all that is left has to be done before the next frame.
                noPause = true;
            }
            return;
        }
        errand = DEBUG ? timed(phase + '/' + plugin, part) : part;
        handOver();
        Throwable error = errandError;
        errandError = null;
        if (error != null) {
            throw JeiStart.<RuntimeException>sneaky(error);
        }
    }

    private static Runnable timed(String name, Runnable part) {
        return () -> {
            long start = System.nanoTime();
            part.run();
            long took = (System.nanoTime() - start) / MILLI;
            if (took > 30) {
                LogManager.getLogger("terminalhelper").info("{} ms in one turn: {}", took, name);
            }
        };
    }

    private static void handOver() {
        synchronized (LOCK) {
            workersTurn = false;
            LOCK.notifyAll();
            awaitTurn(true);
        }
    }

    private static void awaitTurn(boolean mine) {
        boolean interrupted = false;
        while (workersTurn != mine) {
            try {
                LOCK.wait();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneaky(Throwable error) throws T {
        throw (T) error;
    }
}
