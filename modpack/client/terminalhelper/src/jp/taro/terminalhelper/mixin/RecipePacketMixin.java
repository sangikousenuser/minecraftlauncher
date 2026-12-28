package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.Synced;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientboundUpdateRecipesPacket.class)
abstract class RecipePacketMixin {
    @Inject(method = "m_133647_", at = @At("HEAD"), remap = false)
    private static void terminalhelper$before(FriendlyByteBuf data, CallbackInfoReturnable<Recipe<?>> info) {
        Synced.beforeRecipe(data);
    }

    @Inject(method = "m_133647_", at = @At("RETURN"), remap = false)
    private static void terminalhelper$after(FriendlyByteBuf data, CallbackInfoReturnable<Recipe<?>> info) {
        Synced.afterRecipe(data);
    }
}
