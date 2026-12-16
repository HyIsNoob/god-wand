package net.godwand.neoforge.voidsky;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.skill.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.*;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import java.util.*;

public final class VoidDomain {
    public static final int OPEN=112, FADE=20, RADIUS=32;
    private static final Map<UUID,Field> fields=new HashMap<>();
    private static final Map<ServerPlayer,Integer> requests=new WeakHashMap<>();

    private VoidDomain(){}
    public record Cast() implements CustomPacketPayload {
        public static final StreamCodec<RegistryFriendlyByteBuf,Cast> CODEC=StreamCodec.unit(new Cast());
        public static final Type<Cast> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","void_cast"));
        public Type<Cast> type(){return ID;}
    }
    public record Stasis(boolean active) implements CustomPacketPayload {
        public static final StreamCodec<RegistryFriendlyByteBuf,Stasis> CODEC=StreamCodec.of((b,s)->b.writeBoolean(s.active),b->new Stasis(b.readBoolean()));
        public static final Type<Stasis> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","void_stasis"));
        public Type<Stasis> type(){return ID;}
    }
    public record Sky(int owner,Vec3 center,Vec3 axis,int age,int end) implements CustomPacketPayload {
        public static final StreamCodec<RegistryFriendlyByteBuf,Sky> CODEC=StreamCodec.of((b,s)->{
            b.writeVarInt(s.owner);b.writeVec3(s.center);b.writeVec3(s.axis);b.writeVarInt(s.age);b.writeVarInt(s.end);
        },b->new Sky(b.readVarInt(),b.readVec3(),b.readVec3(),b.readVarInt(),b.readVarInt()));
        public static final Type<Sky> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("godwand","void_sky"));
        public Type<Sky> type(){return ID;}
    }
    public static boolean selected(Player p){
        var stack=p.getMainHandItem();
        return stack.getItem() instanceof GodWandItem&&GodWandItem.getSkillMode(stack)==GodWandItem.MODE_BLUE_RED;
    }
    private static boolean permitted(ServerPlayer p){
        var cfg=GodWandConfig.SERVER;
        return p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&!p.isSpectator()
            &&net.godwand.skill.SkillAccess.allows(p,GodWandItem.MODE_BLUE_RED)&&cfg.isDimensionAllowed(p.level().dimension().location().toString());
    }
    // Only a full, self-owned fusion can break the seal. A beam, a small
    // fusion or another player's Blue must stay confined to the room.
    public static Vec3 releaseNuke(ServerPlayer caster,Vec3 blue){
        var f=fields.get(caster.getUUID());
        if(f==null||f.owner!=caster||!f.room.member(caster)||!inside(blue,f.room.center))return null;
        var target=f.center.add(blue.subtract(f.room.center));
        if(!f.level.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(target)))return null;
        close(caster);
        return caster.serverLevel()==f.level&&permitted(caster)?target:null;
    }
    public static void close(ServerPlayer p){
        var field=fields.get(p.getUUID());
        if(field==null||field.owner!=p)return;
        fields.remove(p.getUUID());
        field.finish();
    }
    public static void cast(ServerPlayer p){
        Field old=fields.get(p.getUUID());
        if(old!=null&&old.owner==p&&selected(p)){
            close(p);return;
        }
        if(p.level().dimension()==HorizonRoom.KEY)return;
        for(var f:fields.values())if(f.level==p.level()&&f.center.distanceToSqr(p.position())<4*RADIUS*RADIUS)return;
        int tick=p.serverLevel().getServer().getTickCount();
        if(tick<requests.getOrDefault(p,0))return;
        requests.put(p,tick+8);
        if(!net.godwand.skill.SkillAccess.request(p,GodWandItem.MODE_BLUE_RED)||!selected(p)||!permitted(p)||p.isPassenger()||p.isUsingItem()||IceDomainManager.frozen(p)
                ||BlueRedManager.movementLocked(p)||fields.containsKey(p.getUUID()))return;
        long now=p.serverLevel().getGameTime();
        if(!SkillCooldowns.ready(p,SkillCooldownState.HORIZON_SLOT))return;
        int cd=GodWandConfig.SERVER.horizonCooldownTicks;
        int ticks=cd==0?0:Math.min(720000,GodWandConfig.cooldownTicks(cd));
        net.godwand.skill.SkillAccess.cast(p, GodWandItem.MODE_BLUE_RED);
        SkillCooldowns.start(p,SkillCooldownState.HORIZON_SLOT,ticks);
        Field f=new Field(p,p.serverLevel(),p.position(),Vec3.directionFromRotation(0,p.getYRot()),now,OPEN+GodWandConfig.SERVER.horizonDomainTicks,new HorizonRoom(p.serverLevel(),p.position()));
        fields.put(p.getUUID(),f);
        f.room.prepare();
        f.send(0);
    }
    // A swept segment catches fast movement even when both endpoints lie outside.
    public static boolean enters(Vec3 from,Vec3 to,Vec3 center){
        if(inside(from,center))return false;
        Vec3 d=to.subtract(from);
        if(d.lengthSqr()<1e-16)return false;
        double u=Math.clamp(center.subtract(from).dot(d)/d.lengthSqr(),0,1);
        return inside(from.add(d.scale(u)),center);
    }
    static boolean occupied(Vec3 at){
        for(var f:fields.values())if(f.room.occupies(at))return true;
        return false;
    }
    static boolean admitted(Entity e){
        for(var f:fields.values())if(f.room.member(e))return true;
        return false;
    }
    public static boolean contains(ServerPlayer player){return admitted(player);}
    public static boolean crosses(Vec3 from,Vec3 to,Vec3 center){
        return inside(from,center)?!inside(to,center):enters(from,to,center);
    }
    public static boolean present(){return !fields.isEmpty();}
    public static boolean blocked(Entity e,Vec3 to){
        if(e.level().isClientSide||fields.isEmpty()||e.isSpectator())return false;
        for(var f:fields.values())if(live(f.age(),f.end)){
            if(e.level()==f.level&&enters(e.position(),to,f.center))return true;
            if(e.level()==f.room.world&&f.room.center!=null&&crosses(e.position(),to,f.room.center))return true;
        }
        return false;
    }
    public static boolean locked(Entity e){
        if(e==null||e.level().isClientSide||fields.isEmpty()||!(e instanceof LivingEntity living))return false;
        for(var f:fields.values())if(live(f.age(),f.end)&&(e instanceof Mob||f.room.member(e))&&f.affects(living))return true;
        return false;
    }
    // Room membership tracks return tickets. Mobs born inside have no ticket but still enter stasis.
    // Keep ticking health, effects and death. Pin both interpolation endpoints after passive look updates.
    record Pose(float yaw,float pitch,float head,float body){
        Pose(Mob m){this(m.getYRot(),m.getXRot(),m.yHeadRot,m.yBodyRot);}
        void apply(Mob m){
            // Suppress residual steering, not velocity from gravity, hits or Blue.
            m.xxa=m.yya=m.zza=0;
            m.setJumping(false);
            m.setYRot(yaw);m.yRotO=yaw;
            m.setXRot(pitch);m.xRotO=pitch;
            m.yHeadRot=m.yHeadRotO=head;
            m.yBodyRot=m.yBodyRotO=body;
        }
    }
    private static final Set<ServerPlayer> restrained=new HashSet<>();
    private static void restrain(ServerPlayer p){
        boolean first=restrained.add(p);
        if(first){
            if(p.containerMenu!=p.inventoryMenu)p.closeContainer();
            BlueRedManager.cancelRed(p);
        }
        if(first||p.tickCount%10==0)net.godwand.platform.Services.NETWORK.sendToPlayer(p,new Stasis(true));
        if(p.isUsingItem())p.stopUsingItem();
    }
    public static boolean before(Entity entity){
        if(entity.level().isClientSide||fields.isEmpty())return false;
        if(entity instanceof Mob m&&m.level().dimension()==HorizonRoom.KEY){
            for(var f:fields.values())if(live(f.age(),f.end)&&f.affects(m)){
                f.room.poses.computeIfAbsent(m,Pose::new).apply(m);
                break;
            }
        }
        if(entity instanceof Projectile p&&blocked(p,p.position().add(p.getDeltaMovement()))){
            p.discard();
            return true;
        }
        return false;
    }
    public static boolean inside(Vec3 point,Vec3 center){
        return point.distanceToSqr(center)<=RADIUS*RADIUS;
    }
    public static boolean live(long age,int end){return age>=OPEN&&age<end;}
    private record Field(ServerPlayer owner,ServerLevel level,Vec3 center,Vec3 axis,long born,int end,HorizonRoom room){
        long age(){return level.getGameTime()-born;}
        void send(int age){
            var packet=new Sky(owner.getId(),center,axis,age,end);
            for(var player:level.players())if(age<0||player.distanceToSqr(center)<192*192)net.godwand.platform.Services.NETWORK.sendToPlayer(player,packet);
        }
        void finish(){
            room.close();
            send(room.center==null?-1:-2);
        }
        boolean affects(LivingEntity e){
            if(room.center==null||e==owner||e.level()!=room.world||!e.isAlive()||e.isInvulnerable()||e.isSpectator()
                    ||e.isAlliedTo(owner)||!inside(e.position(),room.center))return false;
            if(e instanceof Player q) {
                if(q.isCreative()||!owner.canHarmPlayer(q)||!level.getServer().isPvpAllowed())return false;
            }else if(!(e instanceof Mob))return false;
            return SpellDamage.affects(e,owner);
        }
        boolean tick(){
            long t=age();
            if(!permitted(owner)||t>=end||t<=OPEN&&(owner.level()!=level||!inside(owner.position(),center))
                    ||t>OPEN&&!room.member(owner)||t==OPEN&&!room.open(owner)){
                finish();
                return false;
            }
            if(t<OPEN){
                owner.setDeltaMovement(Vec3.ZERO);owner.fallDistance=0;
                if(owner.position().distanceToSqr(center)>.04)
                    owner.connection.teleport(center.x,center.y,center.z,owner.getYRot(),owner.getXRot());
            }
            if(t>0&&t%20==0)send((int)t);
            if(live(t,end)){
                if(t==OPEN||t%20==0){
                    var packet=new Sky(owner.getId(),room.center,axis,(int)t,end);
                    for(var p:room.world.players())if(room.member(p))net.godwand.platform.Services.NETWORK.sendToPlayer(p,packet);
                }
                var box=new AABB(room.center,room.center).inflate(RADIUS);
                room.poses.keySet().removeIf(m->m.isRemoved()||!affects(m));
                int sparks=0;
                for(var e:room.world.getEntitiesOfClass(LivingEntity.class,box,this::affects)){
                    if(e.isPassenger())e.stopRiding();
                    if(e instanceof ServerPlayer p)restrain(p);
                    if(e instanceof Mob mob){
                        if(!mob.getNavigation().isDone())mob.getNavigation().stop();
                        if(mob.getTarget()!=null)mob.setTarget(null);
                        if(mob.isUsingItem())mob.stopUsingItem();
                        room.poses.computeIfAbsent(mob,Pose::new).apply(mob);
                    }
                    if((t-OPEN)%20==0&&GodWandConfig.SERVER.horizonDamage>0)
                        e.hurt(owner.damageSources().playerAttack(owner),GodWandConfig.SERVER.horizonDamage*GodWandConfig.skillDamageMultiplier(GodWandItem.MODE_BLUE_RED,1));
                    if((t-OPEN)%15==0&&sparks++<16)
                        room.world.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                            e.getX(),e.getEyeY()+.12,e.getZ(),3,.24,.25,.24,.008);
                }
            }
            return true;
        }
    }
    public static void tick(){
        fields.values().removeIf(f->!f.tick());
        restrained.removeIf(p->{
            if(locked(p))return false;
            if(!p.hasDisconnected())net.godwand.platform.Services.NETWORK.sendToPlayer(p,new Stasis(false));
            return true;
        });
    }
    public static boolean attack(LivingEntity victim,net.minecraft.world.damagesource.DamageSource damage){
        // The owner already has a field during the intro, before room admission.
        if(victim instanceof ServerPlayer player){
            var field=fields.get(player.getUUID());
            if(field!=null&&field.owner==player&&field.age()<OPEN
                    &&player.level()==field.level
                    &&!damage.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)){
                return true;
            }
        }
        Entity source=damage.getEntity();
        return locked(source)||source!=null&&(source.level()!=victim.level()&&(source.level().dimension()==HorizonRoom.KEY||victim.level().dimension()==HorizonRoom.KEY)||blocked(source,victim.position()));
    }
    public static void leave(ServerPlayer victim){
        Field f=fields.remove(victim.getUUID());
        if(f!=null)f.finish();
        requests.remove(victim);
        restrained.remove(victim);
    }
    public static void stopping(){
        for(var f:List.copyOf(fields.values()))f.finish();
        fields.clear();
    }
    public static void stop(){fields.clear();requests.clear();restrained.clear();}
}
