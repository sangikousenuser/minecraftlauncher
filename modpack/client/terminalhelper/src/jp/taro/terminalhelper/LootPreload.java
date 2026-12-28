package jp.taro.terminalhelper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import jeresources.config.Settings;
import jeresources.platform.IModInfo;
import jeresources.platform.Services;
import jeresources.util.LootTableHelper;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.util.Unit;
import net.minecraft.world.level.storage.loot.LootDataManager;
import org.apache.logging.log4j.LogManager;

/**
 * Just Enough Resources reads the loot tables of all mods while the player joins a server, and the game stands still
 * for it. This does the same work in the background once the title screen is up. Joining earlier than that is fine:
 * the mod then reads them itself, as always.
 */
final class LootPreload {
    private static boolean started;

    private LootPreload() {
    }

    static void start() {
        if (started) {
            return;
        }
        started = true;
        try {
            Field kept = LootTableHelper.class.getDeclaredField("lootDataManager");
            kept.setAccessible(true);
            if (Settings.disableLootManagerReloading || kept.get(null) != null) {
                return;
            }
            Minecraft game = Minecraft.m_91087_();
            LootDataManager tables = new LootDataManager();
            CompletableFuture.supplyAsync(LootPreload::packs, Util.m_183991_()).thenCompose(packs -> {
                ReloadableResourceManager resources = new ReloadableResourceManager(PackType.SERVER_DATA);
                resources.m_7217_(tables);
                return resources.m_142463_(Util.m_183991_(), game, CompletableFuture.completedFuture(Unit.INSTANCE), packs)
                        .m_7237_();
            }).whenCompleteAsync((done, error) -> {
                try {
                    if (error != null) {
                        LogManager.getLogger("terminalhelper").warn("Loot tables will be read when joining", error);
                    } else if (kept.get(null) == null) {
                        kept.set(null, tables);
                    }
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }, game);
        } catch (ReflectiveOperationException | LinkageError e) {
            LogManager.getLogger("terminalhelper").warn("Loot tables will be read when joining", e);
        }
    }

    private static List<PackResources> packs() {
        List<PackResources> packs = new ArrayList<>();
        packs.add(new ServerPacksSource().m_246851_());
        for (IModInfo mod : Services.PLATFORM.getModsList().getMods()) {
            packs.addAll(mod.getPackResources());
        }
        return packs;
    }
}
