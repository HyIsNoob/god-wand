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
    private static final Map<UUID,EntityField> entityFields=new LinkedHashMap<>();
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
    public static boolean canReleaseNuke(ServerPlayer caster,Vec3 blue){return nukeTarget(caster,blue)!=null;}
    private static Vec3 nukeTarget(ServerPlayer caster,Vec3 blue){
        var f=fields.get(caster.getUUID());
        if(f==null||f.owner!=caster||!f.room.member(caster)||!inside(blue,f.room.center))return null;
        var target=f.center.add(blue.subtract(f.room.center));
        if(!f.level.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(target)))return null;
        return target;
    }
    public static Vec3 releaseNuke(ServerPlayer caster,Vec3 blue){
        var target=nukeTarget(caster,blue);
        if(target==null)return null;
        var f=fields.get(caster.getUUID());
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
        if(!net.godwand.skill.SpellCasts.allow(p,net.godwand.api.SpellMove.EVENT_HORIZON))return;
        net.godwand.skill.SkillAccess.cast(p, GodWandItem.MODE_BLUE_RED);
        SkillCooldowns.start(p,SkillCooldownState.HORIZON_SLOT,net.godwand.skill.SpellCasts.cooldown(p,net.godwand.api.SpellMove.EVENT_HORIZON,ticks));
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
        for(var f:entityFields.values())if(f.room.occupies(at))return true;
        return false;
    }
    static boolean admitted(Entity e){
        for(var f:fields.values())if(f.room.member(e))return true;
        for(var f:entityFields.values())if(f.room.member(e))return true;
        return false;
    }
    public static boolean contains(ServerPlayer player){return admitted(player);}
    public static boolean crosses(Vec3 from,Vec3 to,Vec3 center){
        return inside(from,center)?!inside(to,center):enters(from,to,center);
    }
    public static boolean present(){return !fields.isEmpty()||!entityFields.isEmpty();}
    public static boolean blocked(Entity e,Vec3 to){
        if(e.level().isClientSide||(fields.isEmpty()&&entityFields.isEmpty())||e.isSpectator())return false;
        for(var f:fields.values())if(live(f.age(),f.end)){
            if(e.level()==f.level&&enters(e.position(),to,f.center))return true;
            if(e.level()==f.room.world&&f.room.center!=null&&crosses(e.position(),to,f.room.center))return true;
        }
        for(var f:entityFields.values())if(live(f.age(),f.end)){
            if(e.level()==f.level&&enters(e.position(),to,f.center))return true;
            if(e.level()==f.room.world&&f.room.center!=null&&crosses(e.position(),to,f.room.center))return true;
        }
        return false;
    }
    private static final Map<Mob,Long> stunnedUntil=new WeakHashMap<>();
    static void stun(Mob mob){
        stunnedUntil.put(mob,mob.level().getGameTime()+100);
        mob.setDeltaMovement(Vec3.ZERO);
    }
    public static boolean stunned(Entity e){
        if(!(e instanceof Mob mob)||e.level().isClientSide)return false;
        Long until=stunnedUntil.get(mob);
        if(until==null)return false;
        if(mob.level().getGameTime()<until)return true;
        stunnedUntil.remove(mob);
        return false;
    }
    public static boolean locked(Entity e){
        if(stunned(e))return true;
        if(e==null||e.level().isClientSide||(fields.isEmpty()&&entityFields.isEmpty())||!(e instanceof LivingEntity living))return false;
        for(var f:fields.values())if(live(f.age(),f.end)&&(e instanceof Mob||f.room.member(e))&&f.affects(living))return true;
        for(var f:entityFields.values())if(live(f.age(),f.end)&&(e instanceof Mob||f.room.member(e))&&f.affects(living))return true;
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
        if(entity.level().isClientSide||(fields.isEmpty()&&entityFields.isEmpty()))return false;
        if(entity instanceof Mob m&&m.level().dimension()==HorizonRoom.KEY){
            for(var field:fields.values())field.room.contain(m);
            for(var field:entityFields.values())field.room.contain(m);
            boolean applied=false;
            for(var f:fields.values())if(live(f.age(),f.end)&&f.affects(m)){
                f.room.poses.computeIfAbsent(m,Pose::new).apply(m);
                applied=true;
                break;
            }
            if(!applied){
                for(var f:entityFields.values())if(live(f.age(),f.end)&&f.affects(m)){
                    f.room.poses.computeIfAbsent(m,Pose::new).apply(m);
                    break;
                }
            }
        }
        if(entity instanceof Projectile p&&blocked(p,p.position().add(p.getDeltaMovement()))){
            if(recall(p))return false;
            p.discard();
            return true;
        }
        return false;
    }
    public interface Returnable { void godwand$recall(); }

    // Let vanilla Loyalty handle owner lookup, pickup permissions and full inventories.
    static boolean recall(Projectile p){
        if(!(p instanceof Returnable trident))return false;
        trident.godwand$recall();
        p.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    public static boolean inside(Vec3 point,Vec3 center){
        return point.distanceToSqr(center)<=RADIUS*RADIUS;
    }
    // Pull-in reach at the moment the room opens: a cylinder, so a Wither hovering overhead is caught.
    // The room itself stays RADIUS; HorizonRoom.enter folds wider offsets back inside it.
    public static final int CAPTURE_RADIUS=48, CAPTURE_UP=40, CAPTURE_DOWN=16;
    public static boolean capturable(Vec3 point,Vec3 anchor){
        double dx=point.x-anchor.x, dy=point.y-anchor.y, dz=point.z-anchor.z;
        return dy>=-CAPTURE_DOWN&&dy<=CAPTURE_UP&&dx*dx+dz*dz<=CAPTURE_RADIUS*CAPTURE_RADIUS;
    }
    static AABB captureBox(Vec3 a){
        return new AABB(a.x-CAPTURE_RADIUS,a.y-CAPTURE_DOWN,a.z-CAPTURE_RADIUS,a.x+CAPTURE_RADIUS,a.y+CAPTURE_UP,a.z+CAPTURE_RADIUS);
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
                    ||(!(e instanceof Player) && e.isAlliedTo(owner))||!inside(e.position(),room.center))return false;
            if(e instanceof Player q) {
                if(q.isCreative()||!owner.canHarmPlayer(q)||!level.getServer().isPvpAllowed())return false;
            }else if(!(e instanceof Mob)&&!room.member(e))return false;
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
    public record PurpleRoute(ServerLevel world,Vec3 castOrigin,Vec3 aimPos){}
    private static final class EntityField {
        final UUID ownerId;
        LivingEntity ownerRef;
        final ServerLevel level;
        final Vec3 center,axis;
        final long born;
        final int end;
        final HorizonRoom room;
        final boolean allowTerrain;
        boolean opened,finished;

        EntityField(LivingEntity owner,ServerLevel level,Vec3 center,Vec3 axis,long born,int end,HorizonRoom room,boolean allowTerrain){
            this.ownerId=owner.getUUID();
            this.ownerRef=owner;
            this.level=level;
            this.center=center;
            this.axis=axis;
            this.born=born;
            this.end=end;
            this.room=room;
            this.allowTerrain=allowTerrain;
        }
        long age(){return level.getGameTime()-born;}
        LivingEntity liveOwner(){
            if(opened&&room.world!=null){
                Entity inRoom=room.world.getEntity(ownerId);
                if(inRoom instanceof LivingEntity living&&living.isAlive()&&!living.isRemoved()){
                    ownerRef=living;
                    return living;
                }
            }
            Entity inHome=level.getEntity(ownerId);
            if(inHome instanceof LivingEntity living&&living.isAlive()&&!living.isRemoved()){
                ownerRef=living;
                return living;
            }
            if(ownerRef!=null&&ownerRef.isAlive()&&!ownerRef.isRemoved()
                    &&(ownerRef.level()==level||(opened&&room.world!=null&&ownerRef.level()==room.world))){
                return ownerRef;
            }
            return null;
        }
        int ownerEntityId(){
            LivingEntity live=liveOwner();
            return live!=null?live.getId():(ownerRef!=null?ownerRef.getId():-1);
        }
        void send(int age){
            var packet=new Sky(ownerEntityId(),center,axis,age,end);
            for(var player:level.players())if(age<0||player.distanceToSqr(center)<192*192)net.godwand.platform.Services.NETWORK.sendToPlayer(player,packet);
        }
        void finish(){
            if(finished)return;
            finished=true;
            room.close();
            send(room.center==null?-1:-2);
        }
        boolean affects(LivingEntity e){
            LivingEntity live=liveOwner();
            if(live==null||room.center==null||room.world==null||e==null||e.level()!=room.world
                    ||!inside(e.position(),room.center))return false;
            if(!(e instanceof Player)&&!(e instanceof Mob)&&!room.member(e))return false;
            return net.godwand.neoforge.crimson.CrimsonServer.validEntityTarget(room.world,live,e);
        }
        boolean tick(){
            long t=age();
            LivingEntity live=liveOwner();
            if(finished||live==null||t>=end){
                finish();
                return false;
            }
            if(!opened&&(live.level()!=level||!inside(live.position(),center))){
                finish();
                return false;
            }
            if(!opened&&t>=OPEN){
                final LivingEntity opener=live;
                if(!room.openForEntity(opener,e->net.godwand.neoforge.crimson.CrimsonServer.validEntityTarget(level,opener,e))){
                    finish();
                    return false;
                }
                opened=true;
                live=liveOwner();
                if(live==null){finish();return false;}
            }
            if(opened){
                if(room.isCasterInRoom()&&!room.member(live)){finish();return false;}
                if(!room.isCasterInRoom()&&live.level()!=level){finish();return false;}
            }
            if(t<OPEN){
                live.setDeltaMovement(Vec3.ZERO);
                live.fallDistance=0;
            }
            if(t>0&&t%20==0)send((int)t);
            if(live(t,end)&&room.center!=null&&room.world!=null){
                if(t==OPEN||t%20==0){
                    var packet=new Sky(ownerEntityId(),room.center,axis,(int)t,end);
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
                    if((t-OPEN)%20==0&&GodWandConfig.SERVER.horizonDamage>0){
                        net.godwand.neoforge.crimson.CrimsonServer.applyEntityHit(room.world,e,live,
                                GodWandConfig.SERVER.horizonDamage*GodWandConfig.skillDamageMultiplier(GodWandItem.MODE_BLUE_RED,1));
                    }
                    if((t-OPEN)%15==0&&sparks++<16)
                        room.world.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                            e.getX(),e.getEyeY()+.12,e.getZ(),3,.24,.25,.24,.008);
                }
            }
            return true;
        }
    }
    public static boolean castAsEntity(ServerLevel level,LivingEntity caster,Vec3 targetPos,boolean allowTerrain){
        if(level==null||caster==null||!caster.isAlive()||caster.isRemoved()||caster.level()!=level)return false;
        if(level.dimension()==HorizonRoom.KEY)return false;
        if(hasActiveDomain(caster.getUUID()))return false;
        if(!GodWandConfig.SERVER.isDimensionAllowed(net.godwand.api.GodWandApi.dimensionId(level)))return false;
        for(var f:fields.values())if(f.level==level&&f.center.distanceToSqr(caster.position())<4*RADIUS*RADIUS)return false;
        for(var f:entityFields.values())if(f.level==level&&f.center.distanceToSqr(caster.position())<4*RADIUS*RADIUS)return false;
        if(level.getServer()==null||level.getServer().getLevel(HorizonRoom.KEY)==null)return false;
        HorizonRoom room=new HorizonRoom(level,caster.position());
        room.prepare();
        if(!room.hasReserved())return false;
        Vec3 flat=targetPos==null?Vec3.ZERO:new Vec3(targetPos.x-caster.getX(),0,targetPos.z-caster.getZ());
        Vec3 axis=flat.lengthSqr()>1e-4?flat.normalize():Vec3.directionFromRotation(0,caster.getYRot());
        long now=level.getGameTime();
        EntityField ef=new EntityField(caster,level,caster.position(),axis,now,OPEN+GodWandConfig.SERVER.horizonDomainTicks,room,allowTerrain);
        entityFields.put(caster.getUUID(),ef);
        ef.send(0);
        return true;
    }
    public static boolean hasActiveDomain(UUID id){
        return id!=null&&(fields.containsKey(id)||entityFields.containsKey(id));
    }
    public static boolean isEntityOpening(UUID id){
        var ef=entityFields.get(id);
        return ef!=null&&!ef.finished&&ef.age()<OPEN;
    }
    public static boolean closeByUuid(UUID id){
        if(id==null)return false;
        Field f=fields.remove(id);
        if(f!=null){f.finish();return true;}
        EntityField ef=entityFields.remove(id);
        if(ef!=null){ef.finish();return true;}
        return false;
    }
    public static List<LivingEntity> roomTargets(UUID casterId){
        if(casterId==null)return List.of();
        EntityField ef=entityFields.get(casterId);
        if(ef!=null&&!ef.finished&&ef.room.center!=null){
            return ef.room.liveTargets(casterId,ef::affects);
        }
        Field f=fields.get(casterId);
        if(f!=null&&f.room.center!=null){
            return f.room.liveTargets(casterId,f::affects);
        }
        return List.of();
    }
    public static PurpleRoute routeForPurple(UUID casterId,LivingEntity targetEntity,Vec3 targetPos){
        if(casterId==null)return null;
        EntityField ef=entityFields.get(casterId);
        if(ef==null||ef.finished||!ef.opened||ef.room.center==null||ef.room.world==null||ef.room.isCasterInRoom())return null;
        Vec3 aim=null;
        if(targetEntity!=null){
            if(targetEntity.level()==ef.room.world&&targetEntity.isAlive()&&inside(targetEntity.position(),ef.room.center)){
                aim=targetEntity.getBoundingBox().getCenter();
            }else{
                return null;
            }
        }else if(targetPos!=null&&inside(targetPos,ef.room.center)){
            aim=targetPos;
        }else{
            return null;
        }
        Vec3 fromCenter=aim.subtract(ef.room.center);
        Vec3 flat=new Vec3(fromCenter.x,0,fromCenter.z);
        Vec3 shootDir=flat.lengthSqr()>1e-4?flat.normalize():ef.axis;
        double standoff=Math.max(8.5,BlueRedRules.SHOT_AHEAD+2.5);
        Vec3 castOrigin=aim.subtract(shootDir.scale(standoff));
        castOrigin=new Vec3(castOrigin.x,Math.max(ef.room.center.y+1.6,aim.y+0.4),castOrigin.z);
        return new PurpleRoute(ef.room.world,castOrigin,aim);
    }
    private static boolean isOwnerAttackingOwnRoom(Entity source,LivingEntity victim){
        if(source==null||victim==null||victim.level().dimension()!=HorizonRoom.KEY)return false;
        EntityField ef=entityFields.get(source.getUUID());
        return ef!=null&&!ef.finished&&ef.room.world==victim.level()&&ef.room.center!=null&&inside(victim.position(),ef.room.center);
    }
    public static void tick(){
        fields.values().removeIf(f->!f.tick());
        entityFields.values().removeIf(f->!f.tick());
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
        if(isOwnerAttackingOwnRoom(source,victim))return false;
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
        for(var f:List.copyOf(entityFields.values()))f.finish();
        entityFields.clear();
    }
    public static void stop(){fields.clear();entityFields.clear();requests.clear();restrained.clear();stunnedUntil.clear();}
}
