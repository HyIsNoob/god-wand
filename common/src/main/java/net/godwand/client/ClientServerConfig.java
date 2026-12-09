package net.godwand.client;

import net.godwand.config.GodWandConfig;
import net.godwand.network.ServerConfigSyncPayload;

/**
 * Client-side cache of the connected server's live configuration and edit permission.
 * Cleared on disconnect so title-screen edits revert cleanly to local {@code godwand-server.json}.
 */
public final class ClientServerConfig {
    private static boolean synced;
    private static boolean canEdit;
    private static GodWandConfig.Server snapshot = new GodWandConfig.Server();
    private static int revision;

    private ClientServerConfig() {}

    public static void receive(ServerConfigSyncPayload payload) {
        if (payload == null) return;
        GodWandConfig.Server parsed = GodWandConfig.parseServerFromSync(payload.json());
        if (parsed == null) return;
        synced = true;
        canEdit = payload.canEdit();
        snapshot = parsed;
        revision++;
        // Mirror live server values locally so client HUDs/wheel/checks reflect server state immediately.
        GodWandConfig.SERVER = GodWandConfig.copyServer(parsed);
    }

    public static void reset() {
        if (!synced && !canEdit) return;
        synced = false;
        canEdit = false;
        snapshot = new GodWandConfig.Server();
        revision++;
        GodWandConfig.reloadServer();
    }

    public static boolean isSynced() { return synced; }
    public static boolean canEdit() { return canEdit; }
    public static GodWandConfig.Server snapshot() { return snapshot; }
    public static int revision() { return revision; }

    public static GodWandConfig.Server workingCopy() {
        return GodWandConfig.copyServer(synced ? snapshot : GodWandConfig.SERVER);
    }
}
