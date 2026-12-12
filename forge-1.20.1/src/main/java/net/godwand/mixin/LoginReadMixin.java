package net.godwand.mixin;

import io.netty.channel.Channel;
import io.netty.channel.socket.nio.NioSocketChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge 1.20.1 may queue a stale clearReadPending during the handshake. */
@Mixin(Connection.class)
public abstract class LoginReadMixin {
    @Inject(method = "setProtocol", at = @At("RETURN"))
    private void godwand$resumeLoginRead(ConnectionProtocol protocol, CallbackInfo ci) {
        Connection connection = (Connection) (Object) this;
        if (protocol != ConnectionProtocol.LOGIN || connection.getReceiving() != PacketFlow.CLIENTBOUND) return;
        Channel channel = connection.channel();
        if (!(channel instanceof NioSocketChannel)) return;

        // Run after Forge's queued setAutoRead(true). If autoRead was already true,
        // that call does not re-register OP_READ after a delayed clear.
        channel.eventLoop().execute(() -> {
            if (channel.isActive() && channel.config().isAutoRead()
                    && channel.attr(Connection.ATTRIBUTE_PROTOCOL).get() == ConnectionProtocol.LOGIN) {
                channel.read();
            }
        });
    }
}
