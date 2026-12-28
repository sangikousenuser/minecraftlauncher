package jp.taro.terminalhelper;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import org.apache.logging.log4j.LogManager;

/**
 * Fingerprints of what a server sends before and with its recipes: settings, registries, tags, recipes and the other
 * mods' own data. Two joins with equal fingerprints give JEI the same contents. The order in which a server lists
 * things changes with every start of it and means nothing, so the fingerprints do not depend on it.
 */
public final class Synced {
    /** About the player, not about the game's contents. */
    private static final Set<String> PERSONAL = Set.of("curios:main", "carryon:carryonpackets");

    /** The slots in the tool stations; their icons are made of materials the server draws by lot when it starts. */
    private static final int TINKERS_LAYOUTS = 9;
    /** The guns; this starts with a number that is new every time the server starts. */
    private static final int TACZ_GUNS = 0x17;

    private static Map<String, Long> handshake = new HashMap<>();
    private static Map<String, Long> collected;
    private static Map<String, Long> complete;
    private static long recipes;
    private static int recipeStart;

    private Synced() {
    }

    /** Everything up to the recipes of this connection, or null if they have not come or came a second time. */
    static synchronized Map<String, Long> current() {
        return complete;
    }

    public static synchronized void beforeRecipe(FriendlyByteBuf data) {
        recipeStart = data.readerIndex();
    }

    public static synchronized void afterRecipe(FriendlyByteBuf data) {
        recipes += contents(data, recipeStart, data.readerIndex());
    }

    public static synchronized void note(Packet<?> packet, FriendlyByteBuf data) {
        try {
            read(packet, data);
        } catch (RuntimeException e) {
            collected = null;
            complete = null;
            LogManager.getLogger("terminalhelper").warn("JEI will be prepared anew at the next join", e);
        }
    }

    private static void read(Packet<?> packet, FriendlyByteBuf data) {
        if (packet instanceof ClientboundCustomQueryPacket query) {
            add(handshake, "handshake " + query.m_179811_(), data);
        } else if (packet instanceof ClientboundLoginPacket) {
            collected = handshake;
            handshake = new HashMap<>();
            complete = null;
            recipes = 0;
        } else if (packet instanceof ClientboundCustomPayloadPacket payload) {
            if (collected != null && !PERSONAL.contains(payload.m_132042_().toString())) {
                String channel = payload.m_132042_().toString();
                FriendlyByteBuf own = payload.getInternalData();
                int kind = own.writerIndex() == 0 ? -1 : own.getByte(0);
                if (channel.equals("tconstruct:network") && kind == TINKERS_LAYOUTS) {
                    return;
                }
                int skip = channel.equals("tacz:network") && kind == TACZ_GUNS ? 1 + 16 : 0;
                collected.merge(channel, contents(own, Math.min(skip, own.writerIndex()), own.writerIndex()), Long::sum);
            }
        } else if (packet instanceof ClientboundUpdateTagsPacket) {
            if (collected != null) {
                collected.merge("tags", tags(data), Long::sum);
            } else {
                complete = null;
            }
        } else if (packet instanceof ClientboundUpdateRecipesPacket) {
            if (collected != null) {
                collected.merge("recipes", recipes, Long::sum);
            }
            complete = collected;
            collected = null;
        }
    }

    private static void add(Map<String, Long> to, String name, FriendlyByteBuf data) {
        to.merge(name, contents(data, 0, data.writerIndex()), Long::sum);
    }

    /** How often each byte occurs. */
    private static long contents(FriendlyByteBuf data, int start, int end) {
        int[] counts = new int[256];
        for (int i = start; i < end; i++) {
            counts[data.getByte(i) & 255]++;
        }
        long hash = end - start;
        for (int count : counts) {
            hash = mix(hash * 31 + count);
        }
        return hash;
    }

    private static long tags(FriendlyByteBuf data) {
        FriendlyByteBuf in = new FriendlyByteBuf(data.duplicate().readerIndex(0));
        in.m_130242_();
        long all = 0;
        for (int registries = in.m_130242_(); registries > 0; registries--) {
            long registry = in.m_130277_().hashCode();
            for (int tags = in.m_130242_(); tags > 0; tags--) {
                long tag = mix(registry * 31 + in.m_130277_().hashCode());
                long members = 0;
                for (int ids = in.m_130242_(); ids > 0; ids--) {
                    members += mix(in.m_130242_() + 1);
                }
                all += mix(tag ^ members);
            }
        }
        return all;
    }

    private static long mix(long x) {
        x = (x ^ x >>> 30) * 0xbf58476d1ce4e5b9L;
        x = (x ^ x >>> 27) * 0x94d049bb133111ebL;
        return x ^ x >>> 31;
    }
}
