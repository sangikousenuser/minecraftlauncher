package jp.taro.terminalhelper;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

/** The last searches of one search field, newest first, also after the game was closed. */
final class SearchHistory {
    static final int MOST = 5;
    private static final int SETTLED_TICKS = 20;
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("terminalhelper-searches.json");

    static final SearchHistory TERMINAL = new SearchHistory("terminal");
    static final SearchHistory JEI = new SearchHistory("jei");
    /** What was last searched for in a terminal, or null if none was opened yet. */
    private static String terminalText;
    private static boolean changed;

    static {
        load();
    }

    private final String name;
    private final List<String> entries = new ArrayList<>();
    private String text = "";
    private int unchanged;
    /** The entry that is still being typed: a longer version of it replaces it. */
    private String typing;

    private SearchHistory(String name) {
        this.name = name;
    }

    List<String> entries() {
        return entries;
    }

    static String terminalText() {
        return terminalText;
    }

    static void terminalText(String now) {
        if (!now.equals(terminalText)) {
            terminalText = now;
            changed = true;
        }
    }

    /** Called every tick with what is in the field. A text counts as searched for once it stays for a second. */
    void watch(String now, boolean typingIt) {
        if (!now.equals(text)) {
            text = now;
            unchanged = 0;
        } else if (++unchanged == SETTLED_TICKS || !typingIt && unchanged < SETTLED_TICKS) {
            unchanged = SETTLED_TICKS;
            add(now, false);
        }
        if (now.isEmpty()) {
            typing = null;
        }
    }

    /** The screen closes: what is in the field now was really searched for. */
    void closed(String now) {
        text = now;
        unchanged = SETTLED_TICKS;
        add(now, true);
        typing = null;
        save();
    }

    void chosen(String entry) {
        text = entry;
        unchanged = SETTLED_TICKS;
        add(entry, true);
        typing = null;
    }

    private void add(String found, boolean last) {
        String entry = found.strip();
        if (entry.isEmpty() || !entries.isEmpty() && entries.get(0).equals(entry)) {
            return;
        }
        if (typing != null && entry.startsWith(typing)) {
            entries.remove(typing);
        } else if (typing != null && typing.startsWith(entry) && !last) {
            return;
        }
        entries.remove(entry);
        entries.add(0, entry);
        while (entries.size() > MOST) {
            entries.remove(MOST);
        }
        typing = entry;
        changed = true;
    }

    private static void load() {
        try {
            if (!Files.exists(FILE)) {
                return;
            }
            JsonObject all = new Gson().fromJson(Files.readString(FILE), JsonObject.class);
            for (SearchHistory history : List.of(TERMINAL, JEI)) {
                if (all.has(history.name)) {
                    for (JsonElement entry : all.getAsJsonArray(history.name)) {
                        if (history.entries.size() < MOST) {
                            history.entries.add(entry.getAsString());
                        }
                    }
                }
            }
            if (all.has("terminal text")) {
                terminalText = all.get("terminal text").getAsString();
            }
        } catch (Exception e) {
            LogManager.getLogger("terminalhelper").warn("The searches could not be read, starting without them", e);
        }
    }

    static void save() {
        if (!changed) {
            return;
        }
        changed = false;
        JsonObject all = new JsonObject();
        for (SearchHistory history : List.of(TERMINAL, JEI)) {
            JsonArray entries = new JsonArray();
            history.entries.forEach(entries::add);
            all.add(history.name, entries);
        }
        if (terminalText != null) {
            all.addProperty("terminal text", terminalText);
        }
        try {
            Files.writeString(FILE, new Gson().toJson(all));
        } catch (Exception e) {
            LogManager.getLogger("terminalhelper").warn("The searches could not be saved", e);
        }
    }
}
