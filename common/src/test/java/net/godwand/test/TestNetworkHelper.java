package net.godwand.test;

import net.godwand.platform.INetworkHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TestNetworkHelper implements INetworkHelper {
    public record Sent(ServerLevel level, ServerPlayer player, Vec3 pos, CustomPacketPayload payload) {}

    public static final List<Sent> SENT = new CopyOnWriteArrayList<>();

    public static void clear() {
        SENT.clear();
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        SENT.add(new Sent(null, player, null, payload));
    }

    @Override
    public void sendToNearby(ServerLevel level, Vec3 pos, double radius, CustomPacketPayload payload) {
        SENT.add(new Sent(level, null, pos, payload));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        SENT.add(new Sent(null, null, null, payload));
    }
}
