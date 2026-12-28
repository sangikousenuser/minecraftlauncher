package jp.taro.spelllimit;

/**
 * Set while an AE2 crafting terminal handles one click. AE2 searches a chest from its first slot for every single
 * ingredient; during one click the chest changes only by what is taken out, so a search can go on where the last
 * search for the same item found it. Anything AE2 puts in starts the searches over.
 */
public final class CraftLoop {
    private static Thread running;
    private static int click;

    private CraftLoop() {
    }

    public static boolean begin() {
        if (running != null) {
            return false;
        }
        click++;
        running = Thread.currentThread();
        return true;
    }

    public static void end() {
        running = null;
        click++;
    }

    public static boolean active() {
        return running == Thread.currentThread();
    }

    public static int click() {
        return click;
    }

    public static void changed() {
        if (active()) {
            click++;
        }
    }
}
