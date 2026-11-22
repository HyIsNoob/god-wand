package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sword Rain state for the caster and everyone near: phase changes, and on rain ticks the swords that reached a creature (entity id, point).
 *  {@code f*} is where 開天 lands (valid from ATTACK on); {@code featured} the entity it is aimed at, or -1. */
public record SwordRainPayload(int casterId,long startedAt,long phaseAt,int phase,double x,double y,double z,float yaw,long seed,int skySwords,double radius,
        double fx,double fy,double fz,int featured,int[] hitIds,double[] hits) implements CustomPacketPayload {
    public static final int CANCEL=4, MAX_HITS=64, NO_FEATURED=-1;
    public SwordRainPayload {
        if(casterId<0 || phaseAt<startedAt || phase<0 || phase>CANCEL || skySwords<500 || skySwords>10000 || !(radius>=8 && radius<=256)
                || featured<NO_FEATURED || hitIds.length>MAX_HITS || hits.length!=3*hitIds.length)
            throw new IllegalArgumentException("Invalid Sword Rain lifecycle");
        for(double c:new double[]{x,y,z,fx,fy,fz}) if(!Double.isFinite(c) || Math.abs(c)>30_000_000) throw new IllegalArgumentException("Invalid Sword Rain coordinate");
        for(double c:hits) if(!Double.isFinite(c) || Math.abs(c)>30_000_000) throw new IllegalArgumentException("Invalid Sword Rain hit");
    }
    public static final Type<SwordRainPayload> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","sword_rain"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SwordRainPayload> CODEC=new StreamCodec<>() {
        public SwordRainPayload decode(RegistryFriendlyByteBuf buf) {
            int casterId=buf.readVarInt();long startedAt=buf.readLong(),phaseAt=buf.readLong();int phase=buf.readVarInt();
            double x=buf.readDouble(),y=buf.readDouble(),z=buf.readDouble();float yaw=buf.readFloat();long seed=buf.readLong();
            int sky=buf.readVarInt();double radius=buf.readDouble();
            double fx=buf.readDouble(),fy=buf.readDouble(),fz=buf.readDouble();int featured=buf.readVarInt()-1;
            int n=buf.readVarInt();
            if(n<0 || n>MAX_HITS) throw new IllegalArgumentException("Invalid Sword Rain hit count");
            int[] ids=new int[n];double[] hits=new double[3*n];
            for(int i=0;i<n;i++) ids[i]=buf.readVarInt()-1;
            for(int i=0;i<hits.length;i++) hits[i]=buf.readDouble();
            return new SwordRainPayload(casterId,startedAt,phaseAt,phase,x,y,z,yaw,seed,sky,radius,fx,fy,fz,featured,ids,hits);
        }
        public void encode(RegistryFriendlyByteBuf buf,SwordRainPayload v) {
            buf.writeVarInt(v.casterId);buf.writeLong(v.startedAt);buf.writeLong(v.phaseAt);buf.writeVarInt(v.phase);
            buf.writeDouble(v.x);buf.writeDouble(v.y);buf.writeDouble(v.z);buf.writeFloat(v.yaw);buf.writeLong(v.seed);
            buf.writeVarInt(v.skySwords);buf.writeDouble(v.radius);
            buf.writeDouble(v.fx);buf.writeDouble(v.fy);buf.writeDouble(v.fz);buf.writeVarInt(v.featured+1);
            buf.writeVarInt(v.hitIds.length);
            for(int id:v.hitIds) buf.writeVarInt(id+1);
            for(double h:v.hits) buf.writeDouble(h);
        }
    };
    public Type<? extends CustomPacketPayload> type() {return ID;}
}
