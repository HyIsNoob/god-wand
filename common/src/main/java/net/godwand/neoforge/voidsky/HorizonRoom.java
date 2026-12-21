package net.godwand.neoforge.voidsky;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;

public final class HorizonRoom {
    public static final ResourceKey<Level> KEY=ResourceKey.create(Registries.DIMENSION,
        ResourceLocation.fromNamespaceAndPath("godwand","horizon"));
    private static final String RETURN="godwand_horizon_return";
    private static final Set<UUID> transit=new HashSet<>();
    // Cycle a small pool of already generated cells. Never reuse a live cell.
    private static int cursor;
    private final UUID instance=UUID.randomUUID();
    private final ServerLevel home;
    private final Vec3 anchor;
    final Map<Mob,VoidDomain.Pose> poses=new IdentityHashMap<>();
    private final Set<UUID> members=new LinkedHashSet<>();
    ServerLevel world;
    Vec3 center;
    private boolean casterInRoom;
    HorizonRoom(ServerLevel home,Vec3 anchor){this.home=home;this.anchor=anchor;}

    // A private cell per cast. Avoid reusing a cell while a previous projectile is still alive.
    private Vec3 reserved;
    boolean hasReserved(){return reserved!=null&&world!=null;}
    boolean isCasterInRoom(){return casterInRoom;}
    boolean occupies(Vec3 at){return at.equals(center)||at.equals(reserved);}
    // Enqueue the arrival floor during the cutscene. No synchronous chunk loads.
    void prepare(){
        world=home.getServer().getLevel(KEY);
        if(world==null||home==world)return;
        int slot=cursor++ & 3;
        for(int i=0;i<16384;i++){
            int k=(slot+i)%16384;
            Vec3 candidate=new Vec3((k%128-1)*2048+.5,HorizonBlue.FLOOR_Y,(k/128)*2048+.5);
            if(world.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(candidate))
                &&!VoidDomain.occupied(candidate)){
                reserved=candidate;
                var pos=net.minecraft.core.BlockPos.containing(candidate);
                world.getChunkSource().addRegionTicket(TicketType.PORTAL,new net.minecraft.world.level.ChunkPos(pos),3,pos);
                break;
            }
        }
    }
    private void releaseFloor(){
        if(reserved==null)return;
        var pos=net.minecraft.core.BlockPos.containing(reserved);
        world.getChunkSource().removeRegionTicket(TicketType.PORTAL,new net.minecraft.world.level.ChunkPos(pos),3,pos);
        reserved=null;
    }
    boolean open(ServerPlayer owner){
        if(reserved==null)return false;
        center=reserved;
        var group=home.getEntitiesOfClass(LivingEntity.class,VoidDomain.captureBox(anchor),
            e->eligible(e)
                &&VoidDomain.capturable(e.position(),anchor));
        if(!enter(owner)){center=null;return false;}
        for(var e:group)if(e!=owner && e.level()==home && !net.godwand.skill.SpellTeams.protectedPlayer(e,owner))safeEnter(e);
        releaseFloor();
        return true;
    }
    private boolean enter(LivingEntity e){
        if(net.godwand.neoforge.DomainSkills.data.apply(e).contains(RETURN))return false; // no portal-permission gate: bosses (Wither, modded) refuse portals, not this room
        Vec3 pos=e.position();
        var tag=new CompoundTag();
        tag.putString("level",home.dimension().location().toString());
        tag.putUUID("session",instance);
        tag.putDouble("x",pos.x);tag.putDouble("y",pos.y);tag.putDouble("z",pos.z);
        net.godwand.neoforge.DomainSkills.data.apply(e).put(RETURN,tag);
        Vec3 dest=center.add(pos.subtract(anchor).multiply(.94,0,.94));
        if(dest.distanceToSqr(center)>30*30)dest=center.add(dest.subtract(center).normalize().scale(30)); // same rim contain() uses
        if(pos.y-anchor.y>3&&dest.distanceToSqr(center)<16){ // a flier straight overhead would land on the caster
            double a=dest.distanceToSqr(center)>1e-4?Math.atan2(dest.z-center.z,dest.x-center.x):e.getId()*2.39996;
            dest=center.add(Math.cos(a)*4,0,Math.sin(a)*4);
        }
        UUID id=e.getUUID();
        Entity moved=transfer(e,world,dest);
        if(moved==null){net.godwand.neoforge.DomainSkills.data.apply(e).remove(RETURN);return false;}
        net.godwand.neoforge.DomainSkills.data.apply(moved).put(RETURN,tag);
        members.add(id);
        return true;
    }
    private static Entity transfer(Entity e,ServerLevel target,Vec3 dest){
        UUID id=e.getUUID();
        transit.add(id);
        try{
            e.stopRiding();e.ejectPassengers();
            if(e instanceof ServerPlayer p){
                if(p.hasDisconnected())return null;
                p.teleportTo(target,dest.x,dest.y,dest.z,p.getYRot(),p.getXRot());
            }else{
                e=e.changeDimension(new DimensionTransition(target,dest,Vec3.ZERO,e.getYRot(),e.getXRot(),
                    DimensionTransition.DO_NOTHING));
            }
            if(e==null||e.level()!=target)return null;
            e.setDeltaMovement(Vec3.ZERO);e.fallDistance=0;
            return e;
        }finally{transit.remove(id);}
    }
    boolean member(Entity e){
        return e.level()==world&&members.contains(e.getUUID())&&instance.equals(session(e));
    }
    private static UUID session(Entity e){
        var t=net.godwand.neoforge.DomainSkills.data.apply(e).getCompound(RETURN);
        return t.hasUUID("session")?t.getUUID("session"):null;
    }
    static void restore(Entity e){
        var t=net.godwand.neoforge.DomainSkills.data.apply(e).getCompound(RETURN);
        if(!t.hasUUID("session")||!e.isAlive()||e.getServer()==null)return;
        var id=ResourceLocation.tryParse(t.getString("level"));
        if(id==null)return;
        var level=e.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,id));
        if(level==null)return;
        Vec3 dest=new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
        level.getChunkAt(net.minecraft.core.BlockPos.containing(dest));
        if(!level.noCollision(e,e.getBoundingBox().move(dest.subtract(e.position())))){
            var free=level.findFreePosition(e,net.minecraft.world.phys.shapes.Shapes.create(
                new AABB(dest,dest).inflate(4)),dest.add(0,e.getBbHeight()/2.,0),e.getBbWidth(),e.getBbHeight(),e.getBbWidth());
            if(free.isPresent())dest=free.get().subtract(0,e.getBbHeight()/2.,0);
        }
        Entity back=transfer(e,level,dest);
        if(back!=null)net.godwand.neoforge.DomainSkills.data.apply(back).remove(RETURN);
    }
    static boolean eligible(LivingEntity e){
        return e.isAlive()&&!e.isSpectator()
            &&!(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
            &&(!(e instanceof net.minecraft.world.entity.player.Player)||e instanceof ServerPlayer);
    }

    void contain(Mob mob){
        if(center==null||!members.contains(mob.getUUID())||VoidDomain.inside(mob.position(),center)||!member(mob))return;
        Vec3 delta=mob.position().subtract(center).multiply(1,0,1);
        mob.setPos(center.add(delta.normalize().scale(Math.min(30,delta.length()))));
        mob.setDeltaMovement(Vec3.ZERO);
    }

    void close(){
        releaseFloor();
        if(center==null)return;
        for(UUID id:members){
            Entity e=world.getEntity(id);
            if(e!=null&&member(e)){
                boolean captured=poses.containsKey(e);
                restore(e);
                if(captured&&home.getEntity(id) instanceof Mob mob)VoidDomain.stun(mob);
            }
        }
        // Return loot from dead targets instead of leaving it in an unloaded cell.
        for(var e:world.getEntitiesOfClass(Entity.class,new AABB(center,center).inflate(36),
                e->e instanceof ItemEntity||e instanceof ExperienceOrb))transfer(e,home,anchor.add(0,.35,0));
        for(var projectile:world.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,
                new AABB(center,center).inflate(36))){
            if(VoidDomain.recall(projectile)){
                Vec3 dest=anchor.add(projectile.position().subtract(center));
                home.getChunkAt(net.minecraft.core.BlockPos.containing(dest));
                transfer(projectile,home,dest);
            }else projectile.discard();
        }
        poses.clear();
        members.clear();
        casterInRoom=false;
    }
    private boolean safeEnter(LivingEntity e){
        try{
            return enter(e);
        }catch(Throwable t){
            net.godwand.neoforge.DomainSkills.data.apply(e).remove(RETURN);
            return false;
        }
    }
    boolean openForEntity(LivingEntity caster,java.util.function.Predicate<LivingEntity> targetFilter){
        if(reserved==null||world==null||caster==null||!caster.isAlive()||caster.isRemoved())return false;
        center=reserved;
        casterInRoom=false;
        try{
            var group=home.getEntitiesOfClass(LivingEntity.class,VoidDomain.captureBox(anchor),
                e->eligible(e)
                    &&e!=caster&&VoidDomain.capturable(e.position(),anchor)
                    &&(targetFilter==null||targetFilter.test(e)));
            // Modded companions (e.g. Touhou Little Maid) may override changeDimension and return null;
            // keep the room active with casterInRoom=false instead of aborting or casting to ServerPlayer.
            casterInRoom=safeEnter(caster);
            for(var e:group){
                if(e.level()==home&&e.isAlive())safeEnter(e);
            }
            releaseFloor();
            return true;
        }catch(Throwable t){
            close();
            center=null;
            casterInRoom=false;
            return false;
        }
    }
    List<LivingEntity> liveTargets(UUID ownerId,java.util.function.Predicate<LivingEntity> filter){
        if(center==null||world==null)return List.of();
        List<LivingEntity> out=new ArrayList<>();
        for(UUID id:members){
            if(ownerId!=null&&ownerId.equals(id))continue;
            Entity e=world.getEntity(id);
            if(e instanceof LivingEntity living&&member(living)&&living.isAlive()&&!living.isRemoved()
                    &&VoidDomain.inside(living.position(),center)
                    &&(filter==null||filter.test(living))){
                out.add(living);
            }
        }
        return List.copyOf(out);
    }
    public static boolean deferBossHome(Entity boss){
        return boss.level().dimension()==KEY && session(boss)!=null;
    }
    public static boolean denyTravel(Entity entity,ResourceKey<Level> destination){
        return (entity.level().dimension()==KEY||destination==KEY)&&!transit.contains(entity.getUUID());
    }
    // A saved return ticket also works after disconnect or an interrupted server shutdown.
    public static void recover(net.minecraft.server.MinecraftServer server){
        var level=server.getLevel(KEY);
        if(level==null||server.getTickCount()%10!=0)return;
        var pending=new ArrayList<Entity>();
        for(var e:level.getAllEntities())if(session(e)!=null&&!VoidDomain.admitted(e))pending.add(e);
        pending.forEach(HorizonRoom::restore);
    }
}
