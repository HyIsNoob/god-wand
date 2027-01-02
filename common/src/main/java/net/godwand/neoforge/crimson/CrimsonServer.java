package net.godwand.neoforge.crimson;

import net.godwand.api.SpellMove;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.skill.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import net.minecraft.world.effect.*;
import java.util.*;
import static net.godwand.neoforge.crimson.CrimsonNet.*;
import static net.godwand.neoforge.crimson.CrimsonNet.Kind.*;
import static java.lang.Math.*;

/** All decisions and costs are server-owned. The client supplies button edges and scroll direction only. */
public final class CrimsonServer {
    private static final Map<UUID,CrimsonServer> states=new HashMap<>();
    public static final int MODE=GodWandItem.MODE_CRIMSON_SHRINE;
    // Advance only on release. Cooldown state can expire between casts.
    private static final int[] PLANES={0,30,-30,60,-15,-60,45,-45,15,90};
    private static final Map<ServerPlayer,Integer> planes=new WeakHashMap<>();
    private final ServerPlayer p;
    private final ServerLevel level;
    private int keys,last,press,pending,step,next,expires,charge=-1,timeout,angle,blocked,rate,lastPacket;
    private int domain=-1,outside,radius,closing=-1;
    private boolean extra,boost,held,awaitUp;
    private Vec3 anchor,centre,facing;
    private LivingEntity locked;
    private record Shot(int due,Vec3 from,Vec3 at,Vec3 face,LivingEntity target,boolean block,int size){}
    private final List<Shot> shots=new ArrayList<>();
    private final List<Cut> cuts=new ArrayList<>();
    private final CrimsonTerrain terrain;
    private record Cut(int due,Vec3 from,Vec3 forward,float angle,float width,int stage,boolean world){}
    private CrimsonServer(ServerPlayer player){
        p=player;level=p.serverLevel();terrain=new CrimsonTerrain(player);
    }
    private int now(){return level.getServer().getTickCount();}
    private int domainEnd;
    private boolean active(){return domain>=0&&closing<0&&now()-domain>=ACTIVE;}
    private boolean opening(){return domain>=0&&closing<0&&now()-domain<ACTIVE;}
    public static boolean equipped(Player p){
        var wand=p.getMainHandItem();
        return wand.getItem() instanceof GodWandItem&&GodWandItem.getSkillMode(wand)==MODE;
    }
    private static boolean allowed(ServerPlayer p,boolean input){
        var cfg=GodWandConfig.SERVER;
        return p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&(input?net.godwand.skill.SkillAccess.request(p,MODE):net.godwand.skill.SkillAccess.allows(p,MODE))
                &&cfg.isDimensionAllowed(p.level().dimension().location().toString());
    }
    private void fx(Kind k,Vec3 at,Vec3 dir,float a,float width,int data){
        var f=new Fx(k,p.getId(),at,dir,a,width,data,0,k==OPEN?domainEnd:0);
        for(var q:level.players())if(q==p||q.distanceToSqr(at)<65536)net.godwand.platform.Services.NETWORK.sendToPlayer(q,f);
    }
    private void tell(Kind k,int data){
        net.godwand.platform.Services.NETWORK.sendToPlayer(p,new Fx(k,p.getId(),p.position(),p.getLookAngle(),angle,0,data,0));
    }
    public static void input(ServerPlayer p,int bits,int wheel){
        if(net.godwand.skill.DisintegrationServer.input(p,bits))return;
        if(KiServer.input(p,bits))return;
        if(bits!=8&&!net.godwand.skill.SkillAccess.request(p,MODE))return;
        if(bits==9){cancelDomain(p);return;}
        if(bits==10){net.godwand.neoforge.voidsky.VoidDomain.close(p);return;}
        if(bits==8){
            var old=states.get(p.getUUID());if(old!=null&&old.p==p)old.abort();
            return;
        }
        if(!allowed(p,true)||!equipped(p)||bits<0||bits>7||abs(wheel)>6)return;
        var s=states.computeIfAbsent(p.getUUID(),id->new CrimsonServer(p));
        if(s.p!=p||s.level!=p.level())return;
        s.accept(bits,wheel);
    }
    private void accept(int bits,int wheel){
        int t=now();
        if(t!=lastPacket){lastPacket=t;rate=0;}
        if(++rate>6){abort();return;}
        last=t;
        int old=keys;keys=bits&3;
        if(awaitUp){if(keys==0)awaitUp=false;return;}
        if(charge>=0){
            if(keys!=3){release(false);return;}
            if(wheel!=0){
                angle=Math.floorMod(angle+wheel*((bits&4)!=0?5:15),180);
                if(angle>90)angle-=180;
                fx(AIM,anchor,p.getLookAngle(),angle,0,angle);
            }
            return;
        }
        if(keys==old)return;
        if(old==0&&bits==5&&(opening()||active())){
            pending=0;held=false;awaitUp=true;cancelDomain(p);return;
        }
        if(keys==0){
            if(IceDomainManager.frozen(p)||p.isPassenger()){abort();return;}
            if(pending!=0)single(pending);
            if(held)cleave();
            return;
        }
        if(opening()||t<blocked||p.isPassenger()||IceDomainManager.frozen(p)){awaitUp=true;return;}
        if(keys==3){
            pending=0;held=false;locked=null;
            boost=active()&&extra;
            if(!boost&&!SkillCooldowns.ready(p,SkillCooldownState.WORLD_SLOT)){awaitUp=true;return;}
            angle=PLANES[planes.getOrDefault(p,0)];charge=t;timeout=worldCharge(boost);anchor=p.position();
            fx(CHARGE,anchor,p.getLookAngle(),angle,boost?100:80,timeout);
        }else if(old==0){
            pending=keys==1&&(bits&4)!=0?4:keys;
            press=t;
        }
    }
    private void single(int action){
        if(opening()||p.isPassenger()||IceDomainManager.frozen(p)){pending=0;return;}
        pending=0;
        if(action==4){
            if(active())end();
            else if(domain<0&&SkillCooldowns.ready(p,MODE)&&net.godwand.skill.SpellCasts.allow(p,SpellMove.CRIMSON_SHRINE)){
                centre=anchor=p.position();
                facing=Vec3.directionFromRotation(0,p.getYRot());
                domain=now();domainEnd=ACTIVE+GodWandConfig.SERVER.shrineDomainTicks;outside=0;radius=CrimsonRules.RADIUS.get();extra=true;
                net.godwand.skill.SkillAccess.cast(p, MODE);
                fx(OPEN,centre,facing,0,radius,0);
                int cd=GodWandConfig.SERVER.shrineCooldownTicks;
                if(cd<0)cd=CrimsonRules.DOMAIN_CD.get();
                SkillCooldowns.start(p,MODE,net.godwand.skill.SpellCasts.cooldown(p,SpellMove.CRIMSON_SHRINE,cd==0?0:min(720000,GodWandConfig.cooldownTicks(cd))));
            }
            awaitUp=keys!=0;return;
        }
        if(action==1){if(now()>=next)rend();}
        else if(SkillCooldowns.ready(p,SkillCooldownState.CLEAVE_SLOT)){held=true;locked=target(CLEAVE_RANGE);}
    }
    private int worldTicks(){
        int cd=GodWandConfig.SERVER.worldCooldownTicks;
        if(cd<0)cd=CrimsonRules.WORLD_CD.get();
        return cd==0?0:min(720000,GodWandConfig.cooldownTicks(cd));
    }
    private void worldCooldown(int ticks){
        SkillCooldowns.start(p,SkillCooldownState.WORLD_SLOT,ticks);
    }
    private void release(boolean cancel){
        boolean fire=!cancel&&now()-charge>=timeout&&(!boost||active());
        boolean denied=fire&&!net.godwand.skill.SpellCasts.allow(p,SpellMove.WORLD_SLASH,0,0,boost);
        charge=-1;awaitUp=keys!=0;blocked=now()+5;
        if(denied){
            fx(CANCEL,p.position(),p.getLookAngle(),0,0,0);
            return;
        }
        if(!fire){
            fx(CANCEL,p.position(),p.getLookAngle(),0,0,0);
            if(!boost)worldCooldown(min(60,worldTicks()));
            else blocked=now()+60;
            return;
        }
        if(boost)extra=false;
        else{
            worldCooldown(net.godwand.skill.SpellCasts.cooldown(p,SpellMove.WORLD_SLASH,worldTicks()));
        }
        planes.put(p,(planes.getOrDefault(p,0)+1)%PLANES.length);
        float width=boost?100:80;
        Vec3 from=p.getEyePosition(),d=p.getLookAngle();
        net.godwand.skill.SkillAccess.cast(p, MODE);
        fx(RELEASE,from,d,angle,width,boost?1:0);
        strike(new Cut(now(),from,d,angle,width,5,true));
    }
    private void cooldown(int slot,SpellMove move,int ticks){
        SkillCooldowns.start(p,slot,net.godwand.skill.SpellCasts.cooldown(p,move,
                ticks==0?0:min(SkillCooldownState.MAX_TICKS,GodWandConfig.cooldownTicks(ticks))));
    }
    private void rend(){
        // Holding RMB polls every tick. Do not echo a cooldown packet on every poll.
        if(SkillCooldowns.remaining(p,SkillCooldownState.REND_SLOT)>0)return;
        if(!net.godwand.skill.SpellCasts.allow(p,SpellMove.REND))return;
        int t=now();
        if(t>expires)step=0;
        int i=step;step=(i+1)%5;
        if(i==4)cooldown(SkillCooldownState.REND_SLOT,SpellMove.REND,GodWandConfig.SERVER.rendCooldownTicks);
        int delay=8;
        next=t+max(1,round(delay*(i==4?1.5f:active()?.75f:1f)));expires=max(t+19,next+5);
        float a=new float[]{28,-31,4,87,16}[i],w=new float[]{8,8.8f,9.4f,10,20}[i];
        var d=p.getLookAngle();var at=p.getEyePosition().add(0,-.17,0);
        net.godwand.skill.SkillAccess.cast(p, MODE);
        fx(REND,at,d,a,w,i+(active()?10:0));
        cuts.add(new Cut(t+3,at,d,a,w,i,false));
    }
    private boolean valid(LivingEntity e){
        if(!e.isAlive()||e.level()!=level||e==p||e instanceof ArmorStand||e.isSpectator()||e.isInvulnerable())return false;
        if(e instanceof Player q&&(q.isCreative()||!p.canHarmPlayer(q)||!level.getServer().isPvpAllowed()))return false;
        if(e instanceof OwnableEntity own&&(p.getUUID().equals(own.getOwnerUUID())||
            own.getOwner()!=null&&own.getOwner().isAlliedTo(p)))return false;
        if(e.isAlliedTo(p)&&(p.getTeam()==null||!p.getTeam().isAllowFriendlyFire()))return false;
        return SpellDamage.affects(e,p);
    }
    private boolean hurt(LivingEntity e,double raw){
        if(!valid(e))return false;
        float damage=(float)(raw*GodWandConfig.skillDamageMultiplier(MODE,1)
                *(e instanceof Player?CrimsonRules.PVP.get():1));
        return damage>0&&applyHit(e,p,damage);
    }
    private static final ThreadLocal<LivingEntity> protectedMotion=new ThreadLocal<>();
    static boolean protectedAI(Mob m){
        return m.getType().is(BOSSES)||m instanceof EnderDragon
            ||m instanceof net.minecraft.world.entity.boss.wither.WitherBoss||m instanceof FlyingMob
            ||m instanceof net.minecraft.world.entity.animal.FlyingAnimal||m.isNoGravity()
            ||m.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
    }
    public static boolean preventImpulse(LivingEntity entity){
        return entity==protectedMotion.get()||KiServer.steady(entity);
    }
    static boolean applyHit(LivingEntity e,ServerPlayer caster,float damage){
        var source=caster.damageSources().playerAttack(caster);
        if(!(e instanceof Mob m)||!protectedAI(m))return SpellDamage.hurt(e,source,damage);
        // Cancel only the knockback caused by this damage call. The mob owns its
        // velocity, phase and navigation, including dragon takeoff and death.
        var prior=protectedMotion.get();
        protectedMotion.set(e);
        // A command-summoned hovering dragon counts as sitting. At 25% accumulated
        // damage vanilla launches it toward the End podium, even in the Overworld.
        boolean localHover=m instanceof EnderDragon d && d.getDragonFight()==null
                && d.level().dimension()!=net.minecraft.world.level.Level.END
                && d.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.HOVERING;
        try{
            boolean hit=SpellDamage.hurt(e,source,damage);
            if(hit&&localHover&&m.isAlive()&&m instanceof EnderDragon dragon
                    &&dragon.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.TAKEOFF)
                dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            return hit;
        }
        finally{if(prior==null)protectedMotion.remove();else protectedMotion.set(prior);}
    }
    static final int CLEAVE_RANGE=32;
    private LivingEntity target(double reach){
        var at=p.getEyePosition();var d=p.getLookAngle();
        double best=Double.MAX_VALUE;LivingEntity found=null;
        for(var e:SpellDamage.collectLivingTargets(level,p.getBoundingBox().inflate(reach),this::valid)){
            Vec3 rel=e.getBoundingBox().getCenter().subtract(at);
            double z=rel.dot(d),off=rel.subtract(d.scale(z)).length();
            if(z<0||z>reach||off>e.getBbWidth()*.6+.9+z*.07||!p.hasLineOfSight(e))continue;
            if(z+off*3<best){best=z+off*3;found=e;}
        }
        return found;
    }
    private void cleave(){
        held=false;awaitUp=keys!=0;
        if(!SkillCooldowns.ready(p,SkillCooldownState.CLEAVE_SLOT))return;
        if(!net.godwand.skill.SpellCasts.allow(p,SpellMove.CLEAVE)){locked=null;return;}
        cooldown(SkillCooldownState.CLEAVE_SLOT,SpellMove.CLEAVE,GodWandConfig.SERVER.cleaveCooldownTicks);
        var hit=locked;locked=null;
        Vec3 origin=p.getEyePosition().add(0,-.12,0);
        boolean aimed=hit!=null&&valid(hit)&&p.distanceTo(hit)<=CLEAVE_RANGE&&p.hasLineOfSight(hit);
        var ray=p.pick(CLEAVE_RANGE,1,false);
        boolean block=!aimed&&ray.getType()==HitResult.Type.BLOCK;
        int size=5+2*min(10,max(0,now()-press-3)/3);
        Vec3 at=aimed?hit.getBoundingBox().getCenter():block?ray.getLocation():origin.add(p.getLookAngle().scale(CLEAVE_RANGE));
        Vec3 delta=at.subtract(origin);
        Vec3 dir=delta.lengthSqr()<1e-6?p.getLookAngle():delta.normalize();
        Vec3 face=block?Vec3.atLowerCornerOf(((BlockHitResult)ray).getDirection().getNormal()).reverse():dir;
        int flight=clamp((int)ceil(delta.length()/3.6),3,9);
        net.godwand.skill.SkillAccess.cast(p, MODE);
        fx(CLEAVE_SHOT,origin,dir,0,(float)delta.length(),flight);
        shots.add(new Shot(now()+CLEAVE_LAUNCH+flight,origin,at,face,aimed?hit:null,block,size));
    }
    private void land(Shot s){
        // Snapshot the aim. Stepping aside or closing a door during the flip can dodge the shot.
        var obstacle=level.clip(new net.minecraft.world.level.ClipContext(s.from,s.at,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        if(obstacle.getType()==HitResult.Type.BLOCK&&obstacle.getLocation().distanceToSqr(s.at)>.04){
            terrain.grid(obstacle.getLocation(),Vec3.atLowerCornerOf(obstacle.getDirection().getNormal()).reverse(),s.size,now());
            fx(CLEAVE,obstacle.getLocation(),s.face,23,2,-1);
            return;
        }
        cleaveExtras(level,p,s.from,s.at,terrain);
        terrain.grid(s.at,s.face,s.size,now());
        var hit=s.target;
        if(hit==null||!valid(hit)||!hit.getBoundingBox().inflate(.92).contains(s.at)){
            fx(CLEAVE,s.at,s.face,23,s.block?s.size:2,-1);
            return;
        }
        mark(hit,CLEAVE);
        if(hurt(hit,GodWandConfig.SERVER.cleaveDamage)&&hit instanceof Mob mob&&mob.isAlive()){
            Vec3 away=s.at.subtract(s.from).multiply(1,0,1).normalize();
            if(away.lengthSqr()<.01)away=Vec3.directionFromRotation(0,p.getYRot());
            pursue(mob,away,true);
        }
        if(active()){
            int n=0;
            for(var e:SpellDamage.collectLivingTargets(level,hit.getBoundingBox().inflate(10),this::valid)){
                if(e==hit||!inside(e.position())||!hit.hasLineOfSight(e))continue;
                mark(e,TARGET);hurt(e,GodWandConfig.SERVER.chainDamage);if(++n==6)break;
            }
        }
    }
    // A close-range tag follows this particular mob, never another creature in its place.
    // Respect the normal invulnerability interval and stop on a denied hit or lost target.
    private static final net.minecraft.tags.TagKey<EntityType<?>> BOSSES=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ENTITY_TYPE,net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c","bosses"));
    private record Pursuit(Vec3 away,int next,float health,int stalled,double launchY,int start){}
    static boolean liftable(Mob mob){
        return !mob.isPassenger()&&!protectedAI(mob)&&mob.getMaxHealth()<200&&
                mob.getType()!=EntityType.WITHER&&mob.getType()!=EntityType.ENDER_DRAGON&&
                mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)<1;
    }
    // Short impulses followed by vanilla drag and gravity. Pair opposite
    // sides so a long chain stays in the attack corridor, not in a hover.
    static void juggle(Mob mob,Vec3 away,double baseY,int age){
        if(age%3!=0||!liftable(mob))return;
        double factor=1-mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        int beat=age/3;
        double side=(beat%2==0?1:-1)*((mob.getId()&1)==0?1:-1);
        double width=.32+.095*Math.sin((beat/2)*2.37);
        double forward=switch(beat%4){case 0->.28;case 2->.18;case 1->-.094;default->.035;};
        double y=mob.getY()-baseY;
        // A downward cut lasts at most three ticks before the next upward catch.
        double vy=clamp((1.84-y)*.27+(beat%2==0?-.047:.25),-.19,.46);
        Vec3 across=new Vec3(-away.z,0,away.x);
        Vec3 kick=age==0?away.scale(.34).add(across.scale(-side*width*.5)):
                away.scale(forward).add(across.scale(-side*width));
        mob.setDeltaMovement(kick.x*factor,age==0?.46:vy,kick.z*factor);
        mob.hasImpulse=true;
        mob.hurtMarked=true;
    }
    private final Map<Mob,Pursuit> pursuit=new HashMap<>();
    private void pursue(Mob mob,Vec3 away,boolean first){
        if(first)juggle(mob,away,mob.getY(),0);
        fx(PURSUIT,mob.getBoundingBox().getCenter(),away,Math.floorMod(now()*37+mob.getId()*79,180),
                clamp(mob.getBbHeight(),.7f,3.4f),mob.getId());
        if(first)pursuit.put(mob,new Pursuit(away,now()+PURSUIT_PERIOD,mob.getHealth(),0,mob.getY(),now()));
    }
    private void tickPursuit(){
        for(var it=pursuit.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            Mob mob=entry.getKey();
            var tag=entry.getValue();
            if(now()-tag.start>=PURSUIT_LIMIT||!valid(mob)||mob.isRemoved()||p.distanceToSqr(mob)>48*48){
                it.remove();continue;
            }
            if(now()<tag.next){
                if(now()!=tag.start)juggle(mob,tag.away,tag.launchY,now()-tag.start);
                continue;
            }
            // A simultaneous Shrine hit may own this immunity window. Retry
            // without clearing vanilla invulnerability or bypassing protection.
            if(mob.invulnerableTime>10&&tag.stalled<5){
                pursue(mob,tag.away,false);
                entry.setValue(new Pursuit(tag.away,now()+min(5,mob.invulnerableTime-10),tag.health,tag.stalled+1,tag.launchY,tag.start));
                continue;
            }
            if(!hurt(mob,GodWandConfig.SERVER.pursuitDamage)||!mob.isAlive()){
                it.remove();continue;
            }
            int stalled=mob.getHealth()<tag.health?0:tag.stalled+1;
            if(stalled>=5){it.remove();continue;}
            juggle(mob,tag.away,tag.launchY,now()-tag.start);
            pursue(mob,tag.away,false);
            entry.setValue(new Pursuit(tag.away,now()+PURSUIT_PERIOD,mob.getHealth(),stalled,tag.launchY,tag.start));
        }
    }
    private void mark(LivingEntity e,Kind k){
        fx(k,e.getBoundingBox().getCenter(),p.getLookAngle(),23,max(.8f,e.getBbWidth()*1.3f),e.getId());
    }
    static void extras(ServerLevel level,LivingEntity caster,AABB box,double raw,boolean terrainEnabled,java.util.function.Predicate<Entity> intersects){
        float damage=(float)(raw*GodWandConfig.skillDamageMultiplier(MODE,1));
        if(!(damage>0))return;
        var source=caster instanceof ServerPlayer sp?sp.damageSources().playerAttack(sp):level.damageSources().mobAttack(caster);
        // Vanilla suppresses secondary crystal explosions for explosion damage.
        // Preserve caster attribution while respecting the skill's terrain switch.
        var crystalSource=terrainEnabled?source:level.damageSources().explosion(null,caster);
        for(var crystal:level.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class,box)){
            if(crystal.isAlive()&&!crystal.isInvulnerable()&&intersects.test(crystal))SpellDamage.hurt(crystal,crystalSource,damage);
        }
        SpellDamage.hurtExtras(level,box,source,e->intersects.test(e)?damage:0);
    }
    static void cleaveExtras(ServerLevel level,LivingEntity caster,Vec3 from,Vec3 to,CrimsonTerrain terrain){
        extras(level,caster,new AABB(from,to).inflate(1),GodWandConfig.SERVER.cleaveDamage,terrain!=null&&terrain.enabled(1),
            e->e.getBoundingBox().inflate(.9).clip(from,to).isPresent()||e.getBoundingBox().inflate(.9).contains(to));
    }
    static boolean onPlane(Vec3 rel,Vec3 dir,Vec3 u,Vec3 normal,double reach,double half,double r,boolean world){
        double z=rel.dot(dir);
        return z>=-r&&z<=reach+r&&abs(rel.dot(u))<=half+r&&abs(rel.dot(normal))<=r+(world?.95:.46);
    }
    static void strikeExtras(ServerLevel level,LivingEntity caster,AABB box,Vec3 start,Vec3 dir,Vec3 u,Vec3 normal,
                             double reach,double half,boolean world,int stage,boolean domain,CrimsonTerrain terrain){
        var cfg=GodWandConfig.SERVER;
        double raw=world?cfg.worldSlashDamage:stage==4?cfg.rendFinalDamage:domain?cfg.rendDomainDamage:cfg.rendDamage;
        extras(level,caster,box,raw,terrain!=null&&terrain.enabled(world?2:0),e->onPlane(e.getBoundingBox().getCenter().subtract(start),dir,u,normal,
            reach,half,max(e.getBbWidth(),e.getBbHeight())*.55,world)&&(world||caster.hasLineOfSight(e)));
    }
    private void strike(Cut cut){
        var start=cut.from;var d=cut.forward;var u=axis(d,cut.angle);var normal=u.cross(d);
        double reach=cut.world?192:rendRange(cut.stage);
        double half=cut.width/2;
        int contacts=0;
        var box=new AABB(start,start.add(d.scale(reach))).inflate(half+2);
        strikeExtras(level,p,box,start,d,u,normal,reach,half,cut.world,cut.stage,active(),terrain);
        for(var e:SpellDamage.collectLivingTargets(level,box,this::valid)){
            var rel=e.getBoundingBox().getCenter().subtract(start);
            double z=rel.dot(d),r=max(e.getBbWidth(),e.getBbHeight())*.55;
            if(z< -r||z>reach+r||abs(rel.dot(u))>half+r||abs(rel.dot(normal))>r+(cut.world?.95:.46))continue;
            if(!cut.world&&!p.hasLineOfSight(e))continue;

            var cfg=GodWandConfig.SERVER;
            boolean landed=hurt(e,cut.world?cfg.worldSlashDamage:cut.stage==4?cfg.rendFinalDamage:active()?cfg.rendDomainDamage:cfg.rendDamage);
            // Bound visual traffic independently of damage. Keep the actual plane and victim at contact.
            if(landed&&contacts++<6)
                fx(CONTACT,e.getBoundingBox().getCenter(),d,cut.angle,
                        Math.clamp(max(e.getBbWidth(),e.getBbHeight()*.69f),.7f,2.6f),e.getId());
        }
        terrain.line(start,d,u,(int)reach,(int)half,cut.world,now());
    }

    public static boolean contains(ServerPlayer player){
        for(var state:states.values())
            if(player.level()==state.level&&state.active()&&state.inside(player.position()))return true;
        return false;
    }
    private boolean inside(Vec3 point){
        return CrimsonNet.inside(point,centre,radius);
    }
    private void cutTargets(){
        int sent=0;
        var box=new AABB(centre.add(-radius,-50,-radius),centre.add(radius,100,radius));
        extras(level,p,box,GodWandConfig.SERVER.shrineDamage,terrain.enabled(3),e->inside(e.position()));
        for(var e:SpellDamage.collectLivingTargets(level,box,x->inside(x.position())&&valid(x))){
            // One damage event funds a burst. Respect immunity, PvP, cancellation and resistance.
            if(!hurt(e,GodWandConfig.SERVER.shrineDamage))continue;
            Vec3 away=e.position().subtract(centre).multiply(1,0,1);
            if(away.lengthSqr()<.01)away=facing;
            away=away.normalize();
            if(e.isAlive()&&!e.isPassenger()&&(!(e instanceof Mob m)||!protectedAI(m))){
                if(!KiServer.unmoved(e,p))
                e.knockback(.34,-away.x,-away.z);
            }
            if(sent++<24)fx(BARRAGE,e.getBoundingBox().getCenter(),away,
                    Math.floorMod(now()*41+e.getId()*73,180),clamp(e.getBbHeight(),.8f,3.4f),e.getId());
        }
    }
    public static void cancelDomain(ServerPlayer player){
        var s=states.get(player.getUUID());
        if(s==null||s.p!=player||(!s.active()&&!s.opening()))return;
        if(s.opening()){
            s.fx(CLEAR,s.centre,s.facing,0,s.radius,0);
            s.domain=-1;s.extra=false;s.terrain.clearDomain();
        }else s.end();
    }
    private void end(){
        if(boost&&charge>=0)release(true);
        extra=false;closing=now();
        fx(CLOSE,centre,facing,0,radius,0);
        terrain.clearDomain();
    }
    private void updateDomain(){
        if(closing>=0){
            if(now()-closing>=26)domain=closing=-1;
            return;
        }
        int t=now()-domain;
        if(t<ACTIVE)return;
        if(!inside(p.position())){if(++outside>100){end();return;}}
        else outside=0;
        int a=t-ACTIVE;
        if(a==0)GodWandAdvancements.award(p,"use_12");
        if(t>=domainEnd){end();return;}
        if(a%20==0&&inside(p.position())){
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,25,0,true,false));
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,25,0,true,false));
        }
        if(a%10==0)cutTargets();
        terrain.domain(centre,radius,a);
        if(a%60==0){
            var sync=new Fx(SYNC,p.getId(),centre,facing,0,radius,extra?1:0,t,domainEnd);
            for(var q:level.players())if(q.distanceToSqr(centre)<65536)net.godwand.platform.Services.NETWORK.sendToPlayer(q,sync);
        }
    }
    private void pin(){
        p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;
        if(p.position().distanceToSqr(anchor)>.0025)
            p.connection.teleport(anchor.x,anchor.y,anchor.z,p.getYRot(),p.getXRot());
    }
    private void abort(){
        keys=pending=0;held=false;locked=null;
        if(charge>=0)release(true);
    }
    private boolean tick(){
        if(!allowed(p,false)||p.level()!=level||level.getServer().getPlayerList().getPlayer(p.getUUID())!=p){
            discard();return true;
        }
        if(domain>=0)updateDomain();
        if(!equipped(p)||p.isPassenger()||IceDomainManager.frozen(p)||now()-last>16)abort();
        if(opening()||charge>=0){
            if(p.position().distanceToSqr(anchor)>25||p.isPassenger()){
                if(opening())end();
                abort();
            }else pin();
        }
        if(charge>=0){
            if(now()-charge==timeout)tell(READY,1);
            if(now()-charge>=timeout+100)release(false);
        }else if(!opening()&&!awaitUp){
            if(pending!=0&&now()-press>=3)single(pending);
            if(keys==1&&pending==0&&now()>=max(next,blocked)&&!opening()&&!awaitUp)rend();
            if(held){
                if(locked!=null&&(!valid(locked)||!p.hasLineOfSight(locked)||p.distanceTo(locked)>CLEAVE_RANGE+2))locked=null;
                if(locked!=null&&now()-press>=5&&!(locked instanceof Mob m&&protectedAI(m))){
                    if(p.distanceTo(locked)<2.8)cleave();
                    else{
                        p.setDeltaMovement(locked.position().subtract(p.position()).normalize().scale(1.25));
                        p.hurtMarked=true;
                    }
                }
                if(held&&now()-press>=34)cleave();
            }
        }
        cuts.removeIf(c->{if(c.due>now())return false;strike(c);return true;});
        shots.removeIf(s->{if(s.due>now())return false;land(s);return true;});
        tickPursuit();
        terrain.tick(now());
        return domain<0&&pursuit.isEmpty()&&shots.isEmpty()&&cuts.isEmpty()&&terrain.empty()&&now()>last+80;
    }
    private void discard(){
        if(charge>=0||domain>=0)fx(CLEAR,domain>=0?centre:p.position(),Vec3.ZERO,0,0,0);
        terrain.clear();cuts.clear();shots.clear();pursuit.clear();
    }
    public static void post(){
        states.values().removeIf(CrimsonServer::tick);
    }
    public static boolean damage(LivingEntity entity,net.minecraft.world.damagesource.DamageSource source){
        if(!(entity instanceof ServerPlayer player))return false;
        if(KiServer.damage(player,source))return true;
        var s=states.get(player.getUUID());
        return s!=null&&s.p==player&&s.level==player.level()&&(s.charge>=0||s.opening())
                &&!source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }
    public static void logout(ServerPlayer player){
        var s=states.remove(player.getUUID());if(s!=null)s.discard();
    }
    public static void stopped(){states.clear();planes.clear();CrimsonEntitySupport.clearAll();}
    public static boolean hasActiveDomain(UUID id){
        if(id==null)return false;
        var s=states.get(id);
        return s!=null&&(s.opening()||s.active());
    }
    public static boolean closeDomain(UUID id){
        if(id==null)return false;
        var s=states.get(id);
        if(s==null||(!s.opening()&&!s.active()))return false;
        cancelDomain(s.p);
        return true;
    }
    public static boolean isServerPvpAllowed(ServerLevel level){
        return level.getServer()==null||level.getServer().isPvpAllowed();
    }
    static void applyShrineBuffs(LivingEntity entity){
        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,25,0,true,false));
        entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,25,0,true,false));
    }
    static void markVelocity(Entity entity){
        entity.hurtMarked=true;
    }
    static int invulnTime(LivingEntity entity){
        return entity.invulnerableTime;
    }
    public static boolean validEntityTarget(ServerLevel level,LivingEntity caster,LivingEntity e){
        if(e==null||caster==null||!e.isAlive()||e.isRemoved()||e.level()!=level||SpellDamage.isCaster(e,caster)
                ||e instanceof ArmorStand||e.isSpectator()||e.isInvulnerable())return false;
        if(e.isAlliedTo(caster)&&(caster.getTeam()==null||!caster.getTeam().isAllowFriendlyFire()))return false;
        if(caster instanceof OwnableEntity own){
            LivingEntity owner=own.getOwner();
            if(owner!=null){
                if(SpellDamage.isCaster(e,owner))return false;
                if(e.isAlliedTo(owner)&&(owner.getTeam()==null||!owner.getTeam().isAllowFriendlyFire()))return false;
                if(e instanceof Player q&&owner instanceof ServerPlayer sp&&!sp.canHarmPlayer(q))return false;
            }
        }
        if(e instanceof Player q){
            if(q.isCreative())return false;
            if(!isServerPvpAllowed(level))return false;
            if(caster instanceof ServerPlayer sp&&!sp.canHarmPlayer(q))return false;
            if(!GodWandConfig.SERVER.pvp)return false;
        }
        return SpellDamage.affects(e,caster);
    }
    public static boolean applyEntityHit(ServerLevel level,LivingEntity target,LivingEntity caster,float damage){
        var source=caster instanceof ServerPlayer sp?sp.damageSources().playerAttack(sp):level.damageSources().mobAttack(caster);
        if(!(target instanceof Mob m)||!protectedAI(m))return SpellDamage.hurt(target,source,damage);
        var prior=protectedMotion.get();
        protectedMotion.set(target);
        boolean localHover=m instanceof EnderDragon d&&d.getDragonFight()==null
                &&d.level().dimension()!=net.minecraft.world.level.Level.END
                &&d.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.HOVERING;
        try{
            boolean hit=SpellDamage.hurt(target,source,damage);
            if(hit&&localHover&&m.isAlive()&&m instanceof EnderDragon dragon
                    &&dragon.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.TAKEOFF)
                dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            return hit;
        }finally{if(prior==null)protectedMotion.remove();else protectedMotion.set(prior);}
    }
    static void broadcastFx(ServerLevel level,Fx fx){
        for(var q:level.players())if(q.distanceToSqr(fx.pos())<65536)net.godwand.platform.Services.NETWORK.sendToPlayer(q,fx);
    }
}
