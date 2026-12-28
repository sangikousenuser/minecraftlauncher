package jp.taro.terminalhelper.mixin;

import jp.taro.terminalhelper.Synced;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ConnectionProtocol.class)
abstract class PacketMixin {
    @Inject(method = "m_178321_", at = @At("RETURN"), remap = false)
    private void terminalhelper$note(PacketFlow flow, int id, FriendlyByteBuf data, CallbackInfoReturnable<Packet<?>> info) {
        if (flow == PacketFlow.CLIENTBOUND) {
            Synced.note(info.getReturnValue(), data);
        }
    }
}
