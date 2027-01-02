package net.godwand.neoforge.crimson;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class CrimsonNet {
    private CrimsonNet(){}
    public enum Kind { REND, CLEAVE, CHARGE, RELEASE, CANCEL, OPEN, CLOSE, FINISH, CLEAR, TARGET, WAVE, READY, AIM, SYNC, COOLDOWN, CONTACT, CLEAVE_SHOT, BARRAGE, PURSUIT, FRACTURE,
        KI_TELEPORT, KI_CHARGE, KI_BEAM, KI_CANCEL, KI_INSTINCT, KI_DODGE, KI_BOMB, KI_BOMB_HIT, KI_END, KI_STEP, KI_LAND,
        DISINTEGRATION_AIM, DISINTEGRATION_CAST, DISINTEGRATION_CANCEL }
    public static final int CLEAVE_LAUNCH=6;
    // Frame 54 of Bone Hill closes the jaw. Hold only the impact before returning control.
    public static final int BITE=45+54, ACTIVE=BITE+1;
    public static final int PURSUIT_LIMIT=7*20, PURSUIT_PERIOD=10, DISSOLVE=54;
    public static boolean inside(Vec3 pos,Vec3 center,double radius){
        Vec3 d=pos.subtract(center);
        return d.y>=-50&&d.y<=100&&d.horizontalDistanceSqr()<=radius*radius;
    }
    public static int worldCharge(boolean boosted){return boosted?20:36;}
    public static int rendRange(int stage){return stage%10==4?64:40;}
    public record Input(int keys,int scroll) implements CustomPacketPayload {
        public static final Type<Input> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","crimson_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.of(
            (b,i)->{b.writeByte(i.keys);b.writeByte(i.scroll);}, b->new Input(b.readByte(),b.readByte()));
        public Type<Input> type(){return ID;}
    }
    public record Fx(Kind kind,int source,Vec3 pos,Vec3 look,float angle,float width,int data,int age,int end)
            implements CustomPacketPayload {
        public Fx(Kind kind,int source,Vec3 pos,Vec3 look,float angle,float width,int data,int age){
            this(kind,source,pos,look,angle,width,data,age,0);
        }
        public static final Type<Fx> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","crimson_effect"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Fx> CODEC=StreamCodec.of((b,x)->{
            b.writeEnum(x.kind);b.writeVarInt(x.source);b.writeVec3(x.pos);b.writeVec3(x.look);
            b.writeFloat(x.angle);b.writeFloat(x.width);b.writeVarInt(x.data);b.writeVarInt(x.age);b.writeVarInt(x.end);
        },b->new Fx(b.readEnum(Kind.class),b.readVarInt(),b.readVec3(),b.readVec3(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readVarInt(),b.readVarInt()));
        public Type<Fx> type(){return ID;}
    }
    // Stable local frame, including when the caster looks vertically.
    public static Vec3 axis(Vec3 direction,double degrees){
        Vec3 a=direction.cross(new Vec3(0,1,0));
        if(a.lengthSqr()<1e-8)a=direction.cross(new Vec3(0,0,1));
        return a.normalize().scale(Math.cos(Math.toRadians(degrees)))
            .add(a.normalize().cross(direction).scale(Math.sin(Math.toRadians(degrees))));
    }
}
