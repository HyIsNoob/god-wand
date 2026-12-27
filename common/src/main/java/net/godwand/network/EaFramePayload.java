package net.godwand.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record EaFramePayload(int owner, long seed, int age, int release, int cancel, int length, int width, double x, double y, double z, float dx, float dy, float dz) implements CustomPacketPayload {
    public static final Type<EaFramePayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath("godwand", "ea_frame"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EaFramePayload> CODEC =
            StreamCodec.of((buf, packet) -> packet.write(buf), EaFramePayload::read);

    public Type<EaFramePayload> type() { return ID; }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(owner);
        b.writeLong(seed);
        b.writeVarInt(age);
        b.writeVarInt(release);
        b.writeVarInt(cancel);
        b.writeVarInt(length);
        b.writeVarInt(width);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(dx);
        b.writeFloat(dy);
        b.writeFloat(dz);
    }

    public static EaFramePayload read(FriendlyByteBuf b) {
        return new EaFramePayload(b.readVarInt(), b.readLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat());
    }
}
