package net.godwand.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record EaInputPayload(int serial, int action) implements CustomPacketPayload {
    public static final Type<EaInputPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath("godwand", "ea_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EaInputPayload> CODEC =
            StreamCodec.of((buf, packet) -> packet.write(buf), EaInputPayload::read);

    public Type<EaInputPayload> type() { return ID; }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(serial);
        b.writeVarInt(action);
    }

    public static EaInputPayload read(FriendlyByteBuf b) {
        return new EaInputPayload(b.readVarInt(), b.readVarInt());
    }
}
