package jp.taro.spelllimit.mixin;

import appeng.menu.AEBaseMenu;
import appeng.menu.me.common.MEStorageMenu;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * An open AE2 terminal sends what changed in the storage once a tick, and again twice for every click. After each stack
 * put in, that meant reading every slot of every connected chest again. The clicked slots are still sent at once; the
 * storage list follows with the next tick, 1/20 second later.
 */
@Pseudo
@Mixin(value = MEStorageMenu.class, remap = false)
abstract class StorageScreenMixin extends AEBaseMenu {
    @Unique
    private int spelllimit$listedTick = -1;

    private StorageScreenMixin(MenuType<?> type, int id, Inventory inventory, Object host) {
        super(type, id, inventory, host);
    }

    @WrapMethod(method = "m_38946_()V", remap = false)
    private void spelllimit$listOncePerTick(Operation<Void> original) {
        MinecraftServer server = isServerSide() ? getPlayer().m_20194_() : null;
        if (server != null) {
            if (spelllimit$listedTick == server.m_129921_()) {
                super.m_38946_();
                return;
            }
            spelllimit$listedTick = server.m_129921_();
        }
        original.call();
    }
}
