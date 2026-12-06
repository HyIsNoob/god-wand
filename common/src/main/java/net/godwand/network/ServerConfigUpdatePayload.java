package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-to-server live server configuration update sent from {@code GodWandConfigScreen}.
 * The server validates OP Level 4 / singleplayer ownership before applying and saving.
 */
public record ServerConfigUpdatePayload(String json) implements CustomPacketPayload {
    public static final int MAX_JSON_LENGTH = 32768;

    public ServerConfigUpdatePayload {
        if (json == null) json = "{}";
        if (json.length() > MAX_JSON_LENGTH) {
            throw new IllegalArgumentException("Server config update payload exceeds max length: " + json.length());
        }
    }

    public static final Type<ServerConfigUpdatePayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath("godwand", "server_config_update"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerConfigUpdatePayload> CODEC = new StreamCodec<>() {
        @Override
        public ServerConfigUpdatePayload decode(RegistryFriendlyByteBuf buf) {
            return new ServerConfigUpdatePayload(buf.readUtf(MAX_JSON_LENGTH));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, ServerConfigUpdatePayload value) {
            buf.writeUtf(value.json(), MAX_JSON_LENGTH);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
