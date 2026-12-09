package net.godwand.config;

import net.godwand.item.WandSkillLock;
import net.godwand.network.ServerConfigSyncPayload;
import net.godwand.network.ServerConfigUpdatePayload;
import net.godwand.platform.Services;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side authority for synchronizing and live-updating {@link GodWandConfig#SERVER}
 * between the server and authorized clients (Singleplayer owner or OP Level 4).
 */
public final class GodWandConfigSync {
    private GodWandConfigSync() {}

    /**
     * Returns true if {@code player} may edit server settings live:
     * local un-published singleplayer, singleplayer host, or OP level 4 on a server.
     */
    public static boolean canEditServerConfig(ServerPlayer player) {
        if (player == null) return false;
        MinecraftServer server = player.level().getServer();
        if (server != null && server.isSingleplayer() && !server.isPublished()) return true;
        if (server != null && server.isSingleplayerOwner(player.getGameProfile())) return true;
        return player.hasPermissions(4);
    }

    /** Sends the current authoritative server config and edit permission to {@code player}. */
    public static void sendToPlayer(ServerPlayer player) {
        if (player == null) return;
        Services.NETWORK.sendToPlayer(player, new ServerConfigSyncPayload(
                canEditServerConfig(player), GodWandConfig.serializeServerForSync()));
    }

    /** Broadcasts updated server config to every online player and re-stamps held wands. */
    public static void broadcastAll(MinecraftServer server) {
        if (server == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            WandSkillLock.stampHeld(level);
        }
        String json = GodWandConfig.serializeServerForSync();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Services.NETWORK.sendToPlayer(player, new ServerConfigSyncPayload(canEditServerConfig(player), json));
        }
    }

    /** Validates, applies, persists, and broadcasts a client-submitted server config update. */
    public static boolean handleClientUpdate(ServerPlayer player, ServerConfigUpdatePayload payload) {
        if (player == null || payload == null) return false;
        if (!canEditServerConfig(player)) {
            sendToPlayer(player);
            return false;
        }
        GodWandConfig.Server parsed = GodWandConfig.parseServerFromSync(payload.json());
        if (parsed == null) return false;
        GodWandConfig.SERVER = parsed;
        GodWandConfig.saveServer();
        broadcastAll(player.level().getServer());
        return true;
    }
}
