package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server-to-client snapshot of the authoritative {@code godwand-server.json} configuration
 * plus whether the receiving player is authorized to edit it live (OP Level 4 or Singleplayer owner).
 */
public record ServerConfigSyncPayload(boolean canEdit, String json) implements CustomPacketPayload {
    public static final int MAX_JSON_LENGTH = 32768;

    public ServerConfigSyncPayload {
        if (json == null) json = "{}";
        if (json.length() > MAX_JSON_LENGTH) {
            throw new IllegalArgumentException("Server config sync payload exceeds max length: " + json.length());
        }
    }

    public static final Type<ServerConfigSyncPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("godwand", "server_config_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigSyncPayload> CODEC = new StreamCodec<>() {
        @Override
        public ServerConfigSyncPayload decode(RegistryFriendlyByteBuf buf) {
            return new ServerConfigSyncPayload(buf.readBoolean(), buf.readUtf(MAX_JSON_LENGTH));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ServerConfigSyncPayload value) {
            buf.writeBoolean(value.canEdit());
            buf.writeUtf(value.json(), MAX_JSON_LENGTH);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
