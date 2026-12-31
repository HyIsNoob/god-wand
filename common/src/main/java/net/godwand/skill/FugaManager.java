package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.FugaFxPayload;
import net.godwand.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Server owns every flight segment, impact and terrain slice. */
public final class FugaManager {
    private static final Map<UUID,Task> TASKS=new LinkedHashMap<>();
    private static final double VIEW_RADIUS = 256;
    private static final Map<ServerLevel, Map<Long, Integer>> CHUNK_OWNERS = new java.util.IdentityHashMap<>();
    /** Craters whose rim is still settling after the cast ended; terrain work only, no caster state. */
    private record Settling(ServerLevel world,FugaCrater crater,long impactAt,List<Long> forced) {}
    private static final List<Settling> SETTLING=new ArrayList<>();
    private static final class Task {
        final ServerPlayer caster;
        final ServerLevel world;
        final InteractionHand hand;
        final ItemStack wand;
        final long started;
        final Vec3 anchor;
        Vec3 origin,target,position;
        long phaseAt;
        int phase=FugaFxPayload.CHARGE;
        FugaCrater crater;
        final Set<UUID> struck=new HashSet<>();
        final Set<ServerPlayer> viewers = new HashSet<>();
        /** Chunks this cast force-loaded around its far impact; released once the crater work is done. */
        List<Long> forced=new ArrayList<>();
        /** Chunks still to force, nearest first: a few per tick, since forcing them all at once stalled the server. */
        final java.util.ArrayDeque<Long> toForce=new java.util.ArrayDeque<>();
        Task(ServerPlayer player,InteractionHand hand) {
            caster=player;world=player.serverLevel();this.hand=hand;wand=player.getItemInHand(hand);
            started=phaseAt=world.getGameTime();anchor=origin=position=player.position();
            target=FugaSequence.launchTarget(player.getEyePosition(),player.getLookAngle());
        }
    }
    private FugaManager() {}
    public static boolean beginCharge(ServerPlayer player,InteractionHand hand) {
        if (!SkillAccess.request(player, GodWandItem.MODE_FUGA)) return false;
        if(!player.isAlive() || player.isSpectator() || player.isPassenger()
                || !GodWandConfig.SERVER.isDimensionAllowed(player.level().dimension().location().toString())
                || TASKS.containsKey(player.getUUID()) || TASKS.values().stream().filter(t->t.world==player.serverLevel()).count()>=4)return false;
        if(!(player.getItemInHand(hand).getItem() instanceof GodWandItem)
                || GodWandItem.getSkillMode(player.getItemInHand(hand))!=GodWandItem.MODE_FUGA)return false;
        var task=new Task(player,hand);TASKS.put(player.getUUID(),task);broadcast(task,FugaFxPayload.CHARGE);
        return true;
    }
    /** First click forms the bow, a second one looses once it is drawn. An early second click does nothing. */
    public static boolean click(ServerPlayer player,InteractionHand hand) {
        Task task=TASKS.get(player.getUUID());
        if(task==null)return beginCharge(player,hand);
        if(task.phase!=FugaFxPayload.CHARGE || invalid(task) || !FugaSequence.ready(task.world.getGameTime(),task.started))return false;
        if(!releaseCharge(player))return false;
        SkillCooldowns.start(player,GodWandItem.MODE_FUGA,cooldown(player));
        return true;
    }
    public static boolean movementLocked(ServerPlayer player) {
        Task task=TASKS.get(player.getUUID());
        return task!=null && FugaSequence.movementLocked(task.phase) && player.isAlive() && !player.isSpectator() && task.world==player.serverLevel();
    }
    public static boolean invulnerable(ServerPlayer player) {
        Task task=TASKS.get(player.getUUID());return task!=null && !invalid(task);
    }
    public static void cancelCharge(ServerPlayer player) {
        Task task=TASKS.remove(player.getUUID());
        if (task != null) {
            broadcast(task, FugaFxPayload.CANCEL);
            release(task.world, task.forced);
        }
    }
    private static int cooldown(ServerPlayer player) {
        return SpellCasts.cooldown(player,net.godwand.api.SpellMove.FUGA,GodWandConfig.skillCooldownTicks(GodWandItem.MODE_FUGA,1));
    }
    /** False only if an addon denied the cast: it is cancelled and costs no cooldown. */
    public static boolean releaseCharge(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_FUGA)) return true;
        Task task=TASKS.get(player.getUUID());
        if(task==null || task.phase!=FugaFxPayload.CHARGE)return true;
        if(invalid(task) || !FugaSequence.ready(task.world.getGameTime(),task.started)) {cancelCharge(player);return true;}
        if(!SpellCasts.allow(player,net.godwand.api.SpellMove.FUGA)) {cancelCharge(player);return false;}
        task.origin=task.position=player.getEyePosition();
        task.target=FugaSequence.launchTarget(task.origin,player.getLookAngle());
        task.phase=FugaFxPayload.FIRE;task.phaseAt=task.world.getGameTime();broadcast(task,FugaFxPayload.FIRE);
        SkillAccess.cast(player, GodWandItem.MODE_FUGA);
        // Recoil: a short shove back along the shot line, never stronger than a knockback hit.
        Vec3 kick=player.getLookAngle().scale(-.55);
        player.setDeltaMovement(kick.x,Math.max(.12,kick.y*.3),kick.z);player.hurtMarked=true;
        return true;
    }
    private static boolean invalid(Task task) {
        return !task.caster.isAlive() || task.caster.hasDisconnected() || task.caster.isSpectator()
                || task.caster.serverLevel()!=task.world || task.caster.getItemInHand(task.hand)!=task.wand
                || GodWandItem.getSkillMode(task.wand)!=GodWandItem.MODE_FUGA;
    }
    public static void tick(ServerLevel world) {
        // Every loader calls this world tick after all other skills, so it also pools what any skill's kills dropped.
        SpellDamage.poolExperience(world);
        EntitySkillRunner.tick(world);
        int budget=32768;long deadline=System.nanoTime()+8_000_000L;
        for(var iterator=TASKS.values().iterator();iterator.hasNext();) {
            Task task=iterator.next();if(task.world!=world)continue;
            if(invalid(task)) {
                // Putting the wand away before the bow is drawn costs nothing.
                if (task.caster.isAlive() && !task.caster.hasDisconnected() && !task.caster.isSpectator()
                        && (task.phase != FugaFxPayload.CHARGE || FugaSequence.ready(world.getGameTime(), task.started))
                        && (task.caster.getItemInHand(task.hand) != task.wand || GodWandItem.getSkillMode(task.wand) != GodWandItem.MODE_FUGA)) {
                    SkillCooldowns.start(task.caster, GodWandItem.MODE_FUGA, cooldown(task.caster));
                }
                broadcast(task,FugaFxPayload.CANCEL);release(task.world,task.forced);iterator.remove();continue;
            }
            if(FugaSequence.movementLocked(task.phase)) {
                if(task.caster.isFallFlying()) task.caster.stopFallFlying();
                task.caster.setDeltaMovement(Vec3.ZERO);task.caster.fallDistance=0;
                if(task.caster.position().distanceToSqr(task.anchor)>.0001)
                    task.caster.connection.teleport(task.anchor.x,task.anchor.y,task.anchor.z,task.caster.getYRot(),task.caster.getXRot());
            }
            if(task.phase==FugaFxPayload.FIRE)advance(task);
            long now = world.getGameTime();
            if (now % 5 == 0 && (task.phase != FugaFxPayload.IMPACT || now - task.phaseAt < FugaSequence.END_TICK))
                syncViewers(task);
            if(task.phase!=FugaFxPayload.IMPACT)continue;
            forceSome(world,task.toForce,task.forced,FORCE_PER_TICK);
            long age=now-task.phaseAt;
            if(age<FugaSequence.ORB_TICKS && world.getGameTime()%10==0)slow(task);
            if(age>=FugaSequence.END_TICK) {
                broadcast(task,FugaFxPayload.END);iterator.remove();
                if(task.crater!=null && !task.crater.finished() && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage))SETTLING.add(new Settling(world,task.crater,task.phaseAt,task.forced));
                else release(world,task.forced);
                continue;
            }
            if(age>=FugaSequence.ORB_TICKS) {
                damage(task,age);
                outflow(task,age);
            }
            // The ground heaves up into rock spires under the descending mass, before the crater tears them out.
            if(age>=8 && age<FugaSequence.ORB_TICKS-8 && budget>0 && task.crater!=null && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage))
                budget-=task.crater.upheave(world,budget,age);
            // The ground sinks and buckles under the sphere as it presses down, just before the blast tears it out.
            if(age>=FugaSequence.ORB_TICKS-36 && age<FugaSequence.ORB_TICKS+4 && budget>0 && task.crater!=null && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage))
                budget-=task.crater.press(world,budget,age);
            if(FugaSequence.terrainActive(age) && budget>0 && GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage))
                budget-=task.crater.carve(world,budget,deadline,age);
        }
        settle(world,budget,deadline);
    }
    private static void settle(ServerLevel world,int budget,long deadline) {
        for(var iterator=SETTLING.iterator();iterator.hasNext();) {
            var s=iterator.next();if(s.world()!=world)continue;
            double age=world.getGameTime()-s.impactAt();
            if(s.crater().finished() || !FugaSequence.terrainActive(age) || !GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage)) {release(s.world(),s.forced());iterator.remove();continue;}
            if(budget>0)budget-=s.crater().carve(world,budget,deadline,age);
        }
    }
    private static void advance(Task task) {
        Vec3 from=task.position;
        Vec3 desired=FugaSequence.arrowPosition(task.origin,task.target,task.world.getGameTime()-task.phaseAt);
        Vec3 end=loadedEndpoint(task.world,from,desired);
        boolean boundary=end.distanceToSqr(desired)>1e-12;
        var block=task.world.clip(new ClipContext(from,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,task.caster));
        boolean collided=block.getType()!=HitResult.Type.MISS;
        if(collided)end=block.getLocation();
        double nearest=from.distanceToSqr(end);
        for(var entity:task.world.getEntities(task.caster,new AABB(from,end).inflate(1),e->e.isAlive() && e.isPickable())) {
            var box=entity.getBoundingBox().inflate(.5);
            var hit=box.contains(from)?Optional.of(from):box.clip(from,end);
            if(hit.isPresent() && from.distanceToSqr(hit.get())<=nearest) {
                end=hit.get();nearest=from.distanceToSqr(end);collided=true;
            }
        }
        task.position=end;
        if(collided || boundary || end.distanceToSqr(task.target)<1e-6) {
            var ground=task.world.getChunkSource().getChunkNow(net.minecraft.util.Mth.floor(end.x)>>4,net.minecraft.util.Mth.floor(end.z)>>4);
            if(ground!=null) {
                int surface=ground.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,net.minecraft.util.Mth.floor(end.x)&15,net.minecraft.util.Mth.floor(end.z)&15)+1;
                end=new Vec3(end.x,Math.max(task.world.getMinBuildHeight(),surface),end.z);task.position=end;
            }
            task.origin=end;task.phase=FugaFxPayload.IMPACT;task.phaseAt=task.world.getGameTime()+FugaSequence.TRANSITION_TICKS;
            task.crater=new FugaCrater(BlockPos.containing(end),GodWandConfig.SERVER.fugaTerrainRadius);
            // The shot lands far from the caster, often past their loaded area: keep the whole crater and blast ring
            // loaded while it is carved, or it is left full of missing chunks.
            if(GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.fugaTerrainDamage))task.toForce.addAll(forceOrder(BlockPos.containing(end),FugaCrater.reach(GodWandConfig.SERVER.fugaTerrainRadius)));
            broadcast(task,FugaFxPayload.IMPACT);
        }
    }
    /** Clip to the first unloaded chunk without asking a chunk manager to load it. */
    static Vec3 loadedEndpoint(ServerLevel world,Vec3 from,Vec3 to) {
        if(!loaded(world,from))return from;
        var crossings=new TreeSet<Double>();crossings.add(0d);crossings.add(1d);
        double[] starts={from.x,from.y,from.z},ends={to.x,to.y,to.z};
        for(int axis=0;axis<3;axis++) {
            double delta=ends[axis]-starts[axis];if(Math.abs(delta)<1e-12)continue;
            int first=(int)Math.floor(Math.min(starts[axis],ends[axis])/16)+1;
            int last=(int)Math.floor(Math.max(starts[axis],ends[axis])/16);
            for(int plane=first;plane<=last;plane++) {
                double t=(plane*16d-starts[axis])/delta;
                if(t>0 && t<1)crossings.add(t);
            }
        }
        double previous=0;
        for(double next:crossings) {
            if(next<=previous)continue;
            if(!loaded(world,from.lerp(to,(previous+next)*.5)))
                return from.lerp(to,Math.max(0,previous-1e-8));
            previous=next;
        }
        return loaded(world,to)?to:from.lerp(to,1-1e-8);
    }
    private static boolean loaded(ServerLevel world,Vec3 point) {
        BlockPos pos=BlockPos.containing(point);
        return world.isInWorldBounds(pos) && world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
    }
    private static void damage(Task task,long age) {
        double radius=Math.min(FugaSequence.columnRadius(age),GodWandConfig.SERVER.fugaTerrainRadius);
        if(radius<=0)return;
        var p=task.position;
        var area=new AABB(p.x-radius,task.world.getMinBuildHeight(),p.z-radius,p.x+radius,p.y+FugaSequence.COLUMN_HEIGHT,p.z+radius);
        for(var entity:SpellDamage.collectLivingTargets(task.world,area,e->e!=task.caster && e.isAlive()
                && !(e instanceof Player player && (player.isCreative() || player.isSpectator()))))hit(task,entity,radius);
        for(var entity:SpellDamage.extraTargets(task.world,area))hit(task,entity,radius);
    }
    /** The damage only lands with the blast: from the hit until then, whatever stands under the sphere is slowed so it
     *  is still there when it detonates. Refreshed every half second, so anything walking in is caught too. */
    private static void slow(Task task) {
        if(!GodWandConfig.SERVER.fugaSlowness)return;
        double r=Math.min(FugaSequence.RADIUS*1.2,GodWandConfig.SERVER.fugaTerrainRadius);var p=task.position;
        if(r<=0)return;
        for(var entity:SpellDamage.collectLivingTargets(task.world,new AABB(p.x-r,p.y-16,p.z-r,p.x+r,p.y+48,p.z+r),e->e!=task.caster && e.isAlive()
                && SpellDamage.horizontalDistanceToBox(e,p.x,p.z)<=r
                && !(e instanceof Player player && (player.isCreative() || player.isSpectator()))))
            if(!KiServer.unmoved(entity,task.caster))
            entity.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,30,3,false,false));
    }
    private static void hit(Task task,net.minecraft.world.entity.Entity entity,double radius) {
        UUID id=SpellDamage.identity(entity);
        if(SpellDamage.horizontalDistanceToBox(entity,task.position.x,task.position.z)>radius || task.struck.contains(id))return;
        float amount=GodWandConfig.SERVER.fugaDamage*GodWandConfig.SERVER.damageMultiplier;
        if(SpellDamage.hurt(entity,task.world.damageSources().indirectMagic(task.caster,task.caster),amount))task.struck.add(id);
    }
    private static FugaFxPayload payload(Task task, int phase, long phaseAt) {
        Vec3 point = task.origin;
        return new FugaFxPayload(task.caster.getId(), task.started, point.x, point.y, point.z,
                task.target.x, task.target.y, task.target.z, phase, phaseAt);
    }

    private static void broadcast(Task task,int phase) {
        if (phase == FugaFxPayload.CANCEL || phase == FugaFxPayload.END) {
            Services.NETWORK.sendToNearby(task.world, task.origin, VIEW_RADIUS, payload(task, phase, task.world.getGameTime()));
            return;
        }
        task.viewers.clear();
        syncViewers(task);
    }

    private static void syncViewers(Task task) {
        Vec3 point = task.origin;
        double limit = VIEW_RADIUS * VIEW_RADIUS;
        task.viewers.removeIf(player -> player.hasDisconnected() || player.level() != task.world || player.distanceToSqr(point) >= limit);
        FugaFxPayload snapshot = null;
        for (ServerPlayer player : task.world.players()) {
            if (player.hasDisconnected() || player.distanceToSqr(point) >= limit || !task.viewers.add(player)) continue;
            if (snapshot == null) snapshot = payload(task, task.phase, task.phaseAt);
            Services.NETWORK.sendToPlayer(player, snapshot);
        }
    }
    public static void clearAllTasks() {
        for(var task:TASKS.values())release(task.world,task.forced);
        for(var s:SETTLING)release(s.world(),s.forced());
        TASKS.clear();SETTLING.clear();
        CHUNK_OWNERS.clear();
        EntitySkillRunner.clearAllTasks();
    }
    static final int FORCE_PER_TICK=2;
    /** Chunk keys within {@code radius} blocks of {@code center}, nearest first (the sphere lands on the first ones). */
    static List<Long> forceOrder(BlockPos center,int radius) {
        var keys=new ArrayList<long[]>();
        int r=(radius>>4)+1,cx=center.getX()>>4,cz=center.getZ()>>4;
        for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)
            if(x*x+z*z<=r*r+1)keys.add(new long[]{x*x+z*z,((long)(cx+x)<<32)|((cz+z)&0xFFFFFFFFL)});
        keys.sort(java.util.Comparator.comparingLong(k->k[0]));
        var order=new ArrayList<Long>();for(var k:keys)order.add(k[1]);
        return order;
    }
    /** Each crater keeps its own claim, including chunks already held by another cast. */
    private static void forceSome(ServerLevel world, java.util.ArrayDeque<Long> queue, List<Long> forced, int count) {
        if (queue.isEmpty()) return;
        var owners = CHUNK_OWNERS.computeIfAbsent(world, ignored -> new java.util.HashMap<>());
        for (int i = 0; i < count && !queue.isEmpty(); i++) {
            long key = queue.poll();
            Integer existing = owners.get(key);
            if (existing == null && !world.setChunkForced((int) (key >> 32), (int) key, true)) continue;
            owners.put(key, existing == null ? 1 : existing + 1);
            forced.add(key);
        }
        if (owners.isEmpty()) CHUNK_OWNERS.remove(world);
    }

    private static void release(ServerLevel world, List<Long> forced) {
        if (forced.isEmpty()) return;
        var owners = CHUNK_OWNERS.get(world);
        if (owners == null) {
            forced.clear();
            return;
        }
        for (long key : forced) {
            Integer count = owners.get(key);
            if (count == null) continue;
            int remaining = count - 1;
            if (remaining > 0) {
                owners.put(key, remaining);
            } else {
                owners.remove(key);
                world.setChunkForced((int) (key >> 32), (int) key, false);
            }
        }
        forced.clear();
        if (owners.isEmpty()) CHUNK_OWNERS.remove(world);
    }
    /** Gameplay follows the configured radius; the client's expanding heat aura is visual only. */
    private static void outflow(Task task,long age) {
        double visual=FugaSequence.visualAge(age);
        if(visual<40 || visual>=150)return;
        var p=task.position;
        double inner=Math.min(FugaSequence.RADIUS,GodWandConfig.SERVER.fugaTerrainRadius)*.6;
        double reach=Math.min(GodWandConfig.SERVER.fugaTerrainRadius,Math.min(230,FugaSequence.RADIUS*.75+10+(visual-40)*7));
        if(reach<=0)return;
        if(age%10==0) {
            var area=new AABB(p.x-reach,p.y-6,p.z-reach,p.x+reach,p.y+40,p.z+reach);
            float amount=GodWandConfig.SERVER.fugaDamage*GodWandConfig.SERVER.damageMultiplier*GodWandConfig.SERVER.fugaShockwaveDamageMultiplier;
            for(var entity:SpellDamage.collectLivingTargets(task.world,area,e->e!=task.caster && e.isAlive()
                    && !(e instanceof Player player && (player.isCreative() || player.isSpectator())))) {
                double dx=entity.getX()-p.x,dz=entity.getZ()-p.z,d=SpellDamage.horizontalDistanceToBox(entity,p.x,p.z);
                if(d<inner || d>reach || !SpellDamage.affects(entity,task.caster))continue;
                if(amount>0)SpellDamage.hurt(entity,task.world.damageSources().indirectMagic(task.caster,task.caster),amount);
                if(GodWandConfig.SERVER.fugaIgniteEntities)entity.setRemainingFireTicks(Math.max(entity.getRemainingFireTicks(),100));
                if(KiServer.unmoved(entity,task.caster))continue;
                if(GodWandConfig.SERVER.fugaShockwaveKnockback) {
                    entity.setDeltaMovement(entity.getDeltaMovement().add(dx/Math.max(1,d)*.6,.15,dz/Math.max(1,d)*.6));
                    entity.hurtMarked=true;
                }
            }
        }
    }
}
