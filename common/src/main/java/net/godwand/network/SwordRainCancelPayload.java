package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SwordRainCancelPayload(long startedAt) implements CustomPacketPayload {
    public static final Type<SwordRainCancelPayload> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","sword_rain_cancel"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SwordRainCancelPayload> CODEC=new StreamCodec<>() {
        public SwordRainCancelPayload decode(RegistryFriendlyByteBuf buf) { return new SwordRainCancelPayload(buf.readLong()); }
        public void encode(RegistryFriendlyByteBuf buf,SwordRainCancelPayload value) { buf.writeLong(value.startedAt()); }
    };
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
