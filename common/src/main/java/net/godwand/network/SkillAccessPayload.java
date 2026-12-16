package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SkillAccessPayload(int config, int domains, int gated) implements CustomPacketPayload {
    public int blocked() { return config | ~domains | gated; }
    public static final Type<SkillAccessPayload> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","skill_access"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SkillAccessPayload> CODEC=new StreamCodec<>() {
        public SkillAccessPayload decode(RegistryFriendlyByteBuf b) {return new SkillAccessPayload(b.readInt(), b.readInt(), b.readInt());}
        public void encode(RegistryFriendlyByteBuf b,SkillAccessPayload p) {b.writeInt(p.config);b.writeInt(p.domains);b.writeInt(p.gated);}
    };
    public Type<? extends CustomPacketPayload> type(){return ID;}
}
