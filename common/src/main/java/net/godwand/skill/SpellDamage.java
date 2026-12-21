package net.godwand.skill;

import net.godwand.GodWandMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Keeps configured spell damage out of ordinary boss caps without replacing their death hooks. */
public final class SpellDamage {
    static final ResourceKey<DamageType> TYPE=ResourceKey.create(Registries.DAMAGE_TYPE,ResourceLocation.fromNamespaceAndPath("godwand","spell"));
    private static final String WORM="net.jelly.sandworm_mod.entity.IK.worm.";
    private static final Set<Class<?>> WARNED=new HashSet<>();

    private static final Map<Class<?>,Optional<Method>> PARENT_METHODS=new ConcurrentHashMap<>();
    private static final Map<Class<?>,Optional<Method>> PARTS_METHODS=new ConcurrentHashMap<>();

    public static boolean isCaster(Entity target, Entity caster) {
        if (target == null || caster == null) return false;
        UUID tid = target.getUUID(), cid = caster.getUUID();
        return tid != null && tid.equals(cid);
    }

    private static UUID ownerUuid(net.minecraft.world.entity.OwnableEntity owned) {
        return owned.getOwnerUUID();
    }

    /** Whether a spell cast by {@code caster} may hurt or push {@code target} (owner, 2026-11-20: never a pet, a villager or a house). */
    public static boolean affects(Entity target,Entity caster) {
        if(target==null||target==caster||caster!=null&&target.getUUID()!=null&&isCaster(target,caster))return false;
        if(SpellTeams.protectedPlayer(target,caster))return false;
        if(!net.godwand.api.GodWandApi.allowsDamage(target,caster))return false;
        var cfg=net.godwand.config.GodWandConfig.SERVER;
        if(caster instanceof net.minecraft.world.entity.OwnableEntity ownedCaster) {
            UUID ownerId=ownerUuid(ownedCaster);
            LivingEntity owner=ownedCaster.getOwner();
            if(ownerId!=null||owner!=null) {
                if(owner!=null&&(target==owner||isCaster(target,owner)))return false;
                if(ownerId!=null&&ownerId.equals(target.getUUID()))return false;
                if(target instanceof net.minecraft.world.entity.OwnableEntity ownedTarget) {
                    if(owner!=null&&ownedTarget.getOwner()==owner)return false;
                    UUID targetOwnerId=ownerUuid(ownedTarget);
                    if(ownerId!=null&&ownerId.equals(targetOwnerId))return false;
                }
                if(target instanceof Player)return cfg.pvp && !SpellTeams.protectedPlayer(target,owner);
            }
        }
        if(target instanceof Player)return cfg.pvp||!(caster instanceof Player);
        if(!(target instanceof LivingEntity living))return true;
        String mode=cfg.spellTargets==null?"no_pets":cfg.spellTargets;
        if("all".equals(mode))return true;
        if("hostile".equals(mode))return isHostileTarget(living,caster);
        if(living instanceof net.minecraft.world.entity.OwnableEntity owned&&ownerUuid(owned)!=null)return false;
        // Only tamed pets and leashed mobs are spared; named mobs (including modded elites/bosses with custom names) take damage.
        return !(living instanceof net.minecraft.world.entity.Mob mob&&mob.isLeashed());
    }

    /**
     * Hostile target classifier that catches third-party modded mobs and bosses that extend {@code Mob}/{@code PathfinderMob}/{@code LivingEntity}
     * or high-HP beasts instead of implementing vanilla {@link net.minecraft.world.entity.monster.Enemy}, while still sparing pets, villagers,
     * aquatic/ambient mobs, armor stands, peaceful golems, and ordinary farm animals.
     */
    public static boolean isHostileTarget(LivingEntity living,Entity caster) {
        if(living==null||living==caster||isCaster(living,caster)||living instanceof Player)return false;
        if(living instanceof net.minecraft.world.entity.OwnableEntity owned&&ownerUuid(owned)!=null)return false;
        if(living instanceof net.minecraft.world.entity.Mob mob&&mob.isLeashed())return false;
        if(living instanceof net.minecraft.world.entity.decoration.ArmorStand)return false;
        if(living instanceof net.minecraft.world.entity.monster.Enemy)return true;
        var entityType=living.getType();
        if(entityType!=null&&entityType.getCategory()==net.minecraft.world.entity.MobCategory.MONSTER)return true;
        if(living instanceof net.minecraft.world.entity.NeutralMob neutral&&neutral.isAngry())return true;
        if(living instanceof net.minecraft.world.entity.Mob mob&&(mob.getTarget()!=null||mob.isAggressive()))return true;
        if(living instanceof net.minecraft.world.entity.npc.AbstractVillager
                ||living instanceof net.minecraft.world.entity.ambient.AmbientCreature
                ||living instanceof net.minecraft.world.entity.animal.WaterAnimal
                ||living instanceof net.minecraft.world.entity.animal.AbstractGolem
                ||living instanceof net.minecraft.world.entity.animal.allay.Allay)return false;
        if(living instanceof net.minecraft.world.entity.animal.Animal)return living.getMaxHealth()>=50.0f;
        return true;
    }

    /** Resolves a hit entity (including EnderDragonPart or modded multipart {@code getParent()} sub-entities) to its owning {@link LivingEntity}. */
    public static LivingEntity resolveLivingTarget(Entity entity) {
        if(entity==null)return null;
        if(entity instanceof LivingEntity living)return living;
        if(entity instanceof net.minecraft.world.entity.boss.EnderDragonPart part)return part.parentMob;
        Method getter=PARENT_METHODS.computeIfAbsent(entity.getClass(),type -> {
            try { return Optional.of(type.getMethod("getParent")); }
            catch(NoSuchMethodException e) { return Optional.empty(); }
        }).orElse(null);
        if(getter!=null) {
            try {
                if(getter.invoke(entity) instanceof LivingEntity parent)return parent;
            } catch(ReflectiveOperationException ignored) {}
        }
        return null;
    }

    /** Collects living targets in {@code box} plus deduplicated parent living entities of any overlapping multipart sub-entities. */
    public static List<LivingEntity> collectLivingTargets(ServerLevel world,AABB box,Predicate<LivingEntity> filter) {
        Set<LivingEntity> out=new LinkedHashSet<>();
        List<LivingEntity> direct=world.getEntitiesOfClass(LivingEntity.class,box,filter);
        if(direct!=null)out.addAll(direct);
        List<Entity> raw=world.getEntities((Entity)null,box,e -> !(e instanceof LivingEntity)&&e.isAlive());
        if(raw!=null) {
            for(Entity e:raw) {
                LivingEntity parent=resolveLivingTarget(e);
                if(parent!=null&&!out.contains(parent)&&filter.test(parent))out.add(parent);
            }
        }
        return new ArrayList<>(out);
    }

    /** Shortest distance from {@code point} to {@code entity}'s bounding box (0 when inside, falling back to position if unstubbed in tests). */
    public static double distanceToBox(Entity entity,Vec3 point) {
        if(entity==null||point==null)return Double.POSITIVE_INFINITY;
        AABB bb=entity.getBoundingBox();
        if(bb==null) {
            Vec3 pos=entity.position();
            return pos==null?Double.POSITIVE_INFINITY:pos.distanceTo(point);
        }
        double cx=Mth.clamp(point.x,bb.minX,bb.maxX);
        double cy=Mth.clamp(point.y,bb.minY,bb.maxY);
        double cz=Mth.clamp(point.z,bb.minZ,bb.maxZ);
        double dx=point.x-cx,dy=point.y-cy,dz=point.z-cz;
        return Math.sqrt(dx*dx+dy*dy+dz*dz);
    }

    /** Shortest horizontal XZ distance from {@code (x, z)} to {@code entity}'s bounding box (falling back to getX/getZ if unstubbed in tests). */
    public static double horizontalDistanceToBox(Entity entity,double x,double z) {
        if(entity==null)return Double.POSITIVE_INFINITY;
        AABB bb=entity.getBoundingBox();
        if(bb==null)return Math.hypot(entity.getX()-x,entity.getZ()-z);
        double cx=Mth.clamp(x,bb.minX,bb.maxX);
        double cz=Mth.clamp(z,bb.minZ,bb.maxZ);
        return Math.hypot(x-cx,z-cz);
    }

    private static net.minecraft.core.Holder<DamageType> damageType(ServerLevel world) {
        return world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TYPE);
    }

    private static boolean hurtEntity(ServerLevel world,Entity target,DamageSource source,float amount) {
        if(target instanceof EnderDragon dragon)return dragon.hurt(dragon.head,source,amount);
        return target.hurt(source,amount);
    }

    private static boolean hurtPlayer(Player player,DamageSource original,float amount) {
        return player.hurt(original,amount);
    }

    private static boolean hurtCrystal(EndCrystal crystal,DamageSource original,float amount) {
        return crystal.hurt(original,amount);
    }

    private static boolean tryMultipartParts(ServerLevel world,LivingEntity living,DamageSource source,float amount) {
        Method getter=PARTS_METHODS.computeIfAbsent(living.getClass(),type -> {
            try { return Optional.of(type.getMethod("getParts")); }
            catch(NoSuchMethodException e) { return Optional.empty(); }
        }).orElse(null);
        if(getter==null)return false;
        try {
            if(!(getter.invoke(living) instanceof Entity[] parts))return false;
            for(Entity part:parts) {
                if(part!=null&&part!=living&&part.isAlive()&&hurtEntity(world,part,source,amount))return true;
            }
        } catch(ReflectiveOperationException ignored) {}
        return false;
    }

    public static boolean hurt(Entity target,DamageSource original,float amount) {
        if(!Float.isFinite(amount)||amount<=0)return false;
        LivingEntity resolved=target instanceof LivingEntity?null:resolveLivingTarget(target);
        Entity policyTarget=resolved!=null?resolved:target;
        if(!affects(policyTarget,original.getEntity()))return false;
        // Keep PvP, creative immunity and player-protection hooks on the original damage path.
        // PvP off (owner, 2026-11-20): one player's spells leave the others unharmed.
        if(target instanceof Player player)return net.godwand.config.GodWandConfig.SERVER.pvp||!(original.getEntity() instanceof Player)||isCaster(target,original.getEntity())?hurtPlayer(player,original,amount):false;
        if(target instanceof LivingEntity living) {
            if(!(living.level() instanceof ServerLevel world))return false;
            var source=new DamageSource(damageType(world),original.getDirectEntity(),original.getEntity());
            boolean hit=hurtEntity(world,living,source,amount);
            if(!hit&&!(living instanceof EnderDragon)&&living.isAlive()) {
                hit=tryMultipartParts(world,living,source,amount);
            }
            if(!hit&&living.isAlive()&&amount>=200.0f&&living.invulnerableTime>0) {
                living.invulnerableTime=0;
                hit=hurtEntity(world,living,source,amount);
                if(!hit&&!(living instanceof EnderDragon)&&living.isAlive()) {
                    hit=tryMultipartParts(world,living,source,amount);
                }
            }
            if(hit&&living.isDeadOrDying()){noteKill(world,living);GodWandAdvancements.spellKill(original.getEntity(),living);}
            return hit;
        }
        if(resolved!=null) {
            if(!(resolved.level() instanceof ServerLevel world))return false;
            var source=new DamageSource(damageType(world),original.getDirectEntity(),original.getEntity());
            boolean hit=hurtEntity(world,target,source,amount);
            if(!hit&&resolved.isAlive())hit=hurt(resolved,original,amount);
            else if(hit&&resolved.isDeadOrDying()){noteKill(world,resolved);GodWandAdvancements.spellKill(original.getEntity(),resolved);}
            return hit;
        }
        if(target instanceof EndCrystal crystal)return hurtCrystal(crystal,original,amount);
        Entity owner=wormOwner(target);
        if(owner==null)return false;
        try {
            // Sandworm has a separate blast counter, not LivingEntity health; keep its escape/drop logic.
            try { owner.getClass().getMethod("blastHit",int.class).invoke(owner,Math.max(1,(int)Math.min(Integer.MAX_VALUE,amount))); }
            catch(NoSuchMethodException legacy) { owner.getClass().getMethod("blastHit").invoke(owner); }
            return true;
        } catch(ReflectiveOperationException error) {
            warn(target,error);return false;
        }
    }

    /** 32-block columns where spells killed something recently: {kill height, last kill tick}. */
    private static final Map<ServerLevel,Map<Long,double[]>> KILLS=new WeakHashMap<>();
    private static void noteKill(ServerLevel world,Entity dead) {
        long key=(long)Math.floor(dead.getX()/32)<<32^((long)Math.floor(dead.getZ()/32)&0xFFFFFFFFL);
        KILLS.computeIfAbsent(world,w->new HashMap<>()).put(key,new double[]{dead.getY(),world.getGameTime()});
    }
    /** Mass spell kills leave thousands of experience orbs, each scanning block collisions and its neighbours every
     *  tick on every client (most of the frame on large packs). Once a second, where spells killed recently, pool them
     *  per 8-block cell into vanilla's few large orbs, keeping every point and roughly where it fell. */
    public static void poolExperience(ServerLevel world) {
        var spots=KILLS.get(world);
        long now=world.getGameTime();
        if(spots==null||spots.isEmpty()||now%20!=10)return;
        spots.values().removeIf(s->now-(long)s[1]>200);
        for(var spot:spots.entrySet()) {
            double x=(int)(spot.getKey()>>32)*32+16,z=(int)(long)spot.getKey()*32+16,y=spot.getValue()[0];
            var orbs=world.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,new AABB(x-40,y-48,z-40,x+40,y+48,z+40),Entity::isAlive);
            if(orbs.size()<24)continue;
            Map<Long,List<net.minecraft.world.entity.ExperienceOrb>> cells=new LinkedHashMap<>();
            for(var orb:orbs)
                cells.computeIfAbsent((long)Math.floor(orb.getX()/8)<<32^((long)Math.floor(orb.getZ()/8)&0xFFFFFFFFL),c->new ArrayList<>()).add(orb);
            for(var cell:cells.values()) {
                // A cell already pooled holds one orb: leave it be, or it would be re-spawned (and bounce) every second.
                if(cell.size()<2)continue;
                long total=0;
                for(var orb:cell) { total+=(long)orb.getValue()*((net.godwand.mixin.ExperienceOrbAccessor)orb).godwand$getCount(); orb.discard(); }
                var first=cell.get(0);
                var pooled=new net.minecraft.world.entity.ExperienceOrb(world,first.getX(),first.getY(),first.getZ(),(int)Math.min(Integer.MAX_VALUE,total));
                pooled.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                world.addFreshEntity(pooled);
            }
        }
    }
    private static boolean wormPart(Entity target) {
        // Also match subclasses used by proxies, without linking the optional mod at startup.
        for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass())
            if(type.getName().equals(WORM+"WormSegment")||type.getName().equals(WORM+"WormHeadSegment"))return true;
        return false;
    }
    private static Entity wormOwner(Entity target) {
        if(!wormPart(target))return null;
        try { return (Entity)target.getClass().getMethod("getOwner").invoke(target); }
        catch(ReflectiveOperationException error) { warn(target,error);return null; }
    }
    public static UUID identity(Entity target) {
        Entity owner=wormOwner(target);
        return (owner==null?target:owner).getUUID();
    }
    public static List<Entity> extraTargets(ServerLevel world,AABB area) {
        return world.getEntities((Entity)null,area,SpellDamage::wormPart);
    }
    public static void hurtExtras(ServerLevel world,AABB area,DamageSource source,ToDoubleFunction<Entity> damage) {
        Set<UUID> struck=new HashSet<>();
        for(Entity part:extraTargets(world,area)) {
            UUID id=identity(part);
            float amount=(float)damage.applyAsDouble(part);
            if(!struck.contains(id)&&hurt(part,source,amount))struck.add(id);
        }
    }
    private static void warn(Entity target,ReflectiveOperationException error) {
        if(WARNED.add(target.getClass()))GodWandMod.LOGGER.warn("God Wand could not damage optional boss part {}",target.getClass().getName(),error instanceof InvocationTargetException?error.getCause():error);
    }
}
