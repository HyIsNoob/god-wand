package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.AtomicFxPayload;
import net.godwand.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class AtomicManager {
    private static final Map<UUID, Task> TASKS = new LinkedHashMap<>();
    private static final Map<UUID, Long> SAFE_LAND_UNTIL = new HashMap<>();
    private static final class Task {
        final ServerLevel world;
        final ServerPlayer caster;
        long started, releasedAt=-1;
        final InteractionHand hand;
        final ItemStack wand;
        Vec3 center;
        boolean armed, exploded, movementReleased;
        final Set<UUID> struck=new HashSet<>();
        final Map<UUID,Long> pressureHits=new HashMap<>();
        AtomicCrater crater;
        Task(ServerPlayer player,InteractionHand hand) {
            this.hand=hand; wand=player.getItemInHand(hand);
            world = player.serverLevel(); caster = player;
            started = world.getGameTime(); center = player.position();
        }
    }
    public static boolean invulnerable(ServerPlayer player) {
        Task task=TASKS.get(player.getUUID());
        return task!=null && player.isAlive() && task.world==player.serverLevel()
                && AtomicSequence.protectedDuringCast(AtomicSequence.castAge(task.world.getGameTime(),task.started,task.releasedAt));
    }
    public static boolean movementLocked(ServerPlayer player) {
        Task task=TASKS.get(player.getUUID());
        return task!=null && player.isAlive() && !player.isSpectator() && task.world==player.serverLevel()
                && !task.movementReleased && AtomicSequence.movementLocked(AtomicSequence.castAge(task.world.getGameTime(),task.started,task.releasedAt));
    }
    public static boolean releaseMovement(ServerPlayer player,long startedAt) {
        Task task=TASKS.get(player.getUUID());
        if(task==null||task.started!=startedAt||task.world!=player.serverLevel()||!player.isAlive()||player.isSpectator()||task.releasedAt<0)return false;
        double age=AtomicSequence.castAge(task.world.getGameTime(),task.started,task.releasedAt);
        if(age<AtomicSequence.DETONATION||age>=AtomicSequence.END)return false;
        task.movementReleased=true;
        SAFE_LAND_UNTIL.put(player.getUUID(), task.world.getGameTime() + 80);
        player.fallDistance = 0;
        return true;
    }
    public static boolean beginCharge(ServerPlayer player,InteractionHand hand) {
        if (!SkillAccess.request(player, GodWandItem.MODE_ATOMIC)) return false;
        if(player.isPassenger() || !GodWandConfig.SERVER.isDimensionAllowed(player.level().dimension().location().toString()))return false;
        if (TASKS.containsKey(player.getUUID()) || TASKS.values().stream().filter(t -> t.world == player.serverLevel()).count() >= 4) return false;
        Task task = new Task(player,hand);
        TASKS.put(player.getUUID(), task);
        broadcast(task, AtomicFxPayload.CHARGE);
        return true;
    }
    /** First click opens the scene, a second one detonates once it is armed. An early second click does nothing. */
    public static boolean click(ServerPlayer player,InteractionHand hand) {
        Task task=TASKS.get(player.getUUID());
        if(task==null)return beginCharge(player,hand);
        if(!task.armed||task.releasedAt>=0||task.world!=player.serverLevel())return false;
        if(!releaseCharge(player))return false;
        SkillCooldowns.start(player,GodWandItem.MODE_ATOMIC,cooldown(player));
        return true;
    }
    public static boolean arm(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        if (task == null || task.armed || task.world != player.serverLevel()) return false;
        task.center = player.position(); task.armed = true;
        task.started = task.world.getGameTime() - AtomicSequence.CHARGE_TICKS;
        task.crater = new AtomicCrater(BlockPos.containing(task.center).below(), GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.atomicTerrainDamage) ? AtomicCrater.terrainRadius(GodWandConfig.SERVER.atomicTerrainRadius) : 0);
        broadcast(task, AtomicFxPayload.ARMED);
        return true;
    }
    public static void cancelCharge(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        if (task != null && !task.exploded) { broadcast(task, AtomicFxPayload.CANCEL); TASKS.remove(player.getUUID()); }
    }
    private static int cooldown(ServerPlayer player) {
        return SpellCasts.cooldown(player,net.godwand.api.SpellMove.ATOMIC,GodWandConfig.skillCooldownTicks(GodWandItem.MODE_ATOMIC,1));
    }
    /** False only if an addon denied the cast: it is cancelled and costs no cooldown. */
    public static boolean releaseCharge(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_ATOMIC)) return true;
        Task task=TASKS.get(player.getUUID());
        if(task==null||task.world!=player.serverLevel()||task.releasedAt>=0)return true;
        if(!task.armed) { cancelCharge(player); return true; }
        if(!SpellCasts.allow(player,net.godwand.api.SpellMove.ATOMIC)) { cancelCharge(player); return false; }
        task.releasedAt=AtomicSequence.releaseTime(task.world.getGameTime(),task.started);
        broadcast(task,AtomicFxPayload.RELEASE);
        SkillAccess.cast(player, GodWandItem.MODE_ATOMIC);
        return true;
    }
    public static void tick(ServerLevel world) {
        if (!SAFE_LAND_UNTIL.isEmpty()) {
            var server = world.getServer();
            long now = world.getGameTime();
            SAFE_LAND_UNTIL.entrySet().removeIf(e -> {
                if (now > e.getValue() || server == null) return true;
                var sp = server.getPlayerList().getPlayer(e.getKey());
                if (sp != null && sp.serverLevel() == world) {
                    sp.fallDistance = 0;
                    if (sp.onGround()) return true;
                }
                return false;
            });
        }
        int terrainBudget = 32768;
        long terrainTime = 8_000_000L;
        for (var iterator = TASKS.values().iterator(); iterator.hasNext();) {
            Task task = iterator.next();
            if (task.world != world) continue;
            long age = (long)AtomicSequence.castAge(world.getGameTime(),task.started,task.releasedAt);
            boolean invalidCaster = !task.caster.isAlive() || task.caster.hasDisconnected() || task.caster.serverLevel() != world || task.caster.isSpectator()
                    || task.caster.getItemInHand(task.hand)!=task.wand || GodWandItem.getSkillMode(task.wand)!=GodWandItem.MODE_ATOMIC;
            if ((!task.exploded && invalidCaster) || age >= AtomicSequence.END) {
                if (task.armed && !task.exploded && invalidCaster && task.caster.isAlive() && !task.caster.hasDisconnected() && !task.caster.isSpectator()
                        && (task.caster.getItemInHand(task.hand) != task.wand || GodWandItem.getSkillMode(task.wand) != GodWandItem.MODE_ATOMIC)) {
                    SkillCooldowns.start(task.caster, GodWandItem.MODE_ATOMIC, cooldown(task.caster));
                }
                if (task.exploded && task.caster.isAlive() && !task.caster.hasDisconnected()) {
                    SAFE_LAND_UNTIL.put(task.caster.getUUID(), world.getGameTime() + 80);
                    task.caster.fallDistance = 0;
                }
                broadcast(task, AtomicFxPayload.CANCEL); iterator.remove(); continue;
            }
            if(movementLocked(task.caster)) {
                if(task.caster.isFallFlying()) task.caster.stopFallFlying();
                task.caster.setDeltaMovement(Vec3.ZERO);
                task.caster.fallDistance=0;
                if(task.caster.position().distanceToSqr(task.center)>.0001)
                    task.caster.connection.teleport(task.center.x,task.center.y,task.center.z,task.caster.getYRot(),task.caster.getXRot());
            }
            if (!task.armed) {
                if (world.getGameTime() - task.started >= AtomicSequence.CHARGE_TICKS) arm(task.caster);
                else task.center = task.caster.position();
                continue;
            }
            if (!task.exploded && age >= AtomicSequence.DETONATION) {
                task.exploded = true;
                broadcast(task, AtomicFxPayload.BURST);
            }
            if(task.exploded) {
                float radius=AtomicSequence.shockRadius(age);
                var area=new AABB(task.center.x-radius,task.center.y-14,task.center.z-radius,
                        task.center.x+radius,task.center.y+AtomicSequence.BEAM_HEIGHT,task.center.z+radius);
                for(LivingEntity entity:SpellDamage.collectLivingTargets(world,area,
                        e -> AtomicSequence.beamRadius(age)>0 && !SpellDamage.isCaster(e,task.caster) && !SpellTeams.protectedPlayer(e, task.caster) && e.isAlive() && !(e instanceof Player p && (p.isCreative()||p.isSpectator())))) {
                    double distance=SpellDamage.horizontalDistanceToBox(entity,task.center.x,task.center.z);
                    float hit=damage(distance);
                    if(distance>AtomicSequence.beamRadius(age) || hit<=0 || task.struck.contains(entity.getUUID()))continue;
                    if(!SpellDamage.hurt(entity,world.damageSources().indirectMagic(task.caster,task.caster),hit))continue;
                    task.struck.add(entity.getUUID());
                    if(KiServer.unmoved(entity,task.caster))continue;
                    Vec3 push=entity.position().subtract(task.center).normalize().scale(1.8*(1-distance/AtomicSequence.MAX_RADIUS));
                    entity.push(push.x,Math.min(.8,push.length()*.4),push.z); entity.hurtMarked=true;
                }
                for(var part:SpellDamage.extraTargets(world,area)) {
                    double distance=Math.hypot(part.getX()-task.center.x,part.getZ()-task.center.z);
                    var id=SpellDamage.identity(part);
                    if(distance>AtomicSequence.beamRadius(age)||task.struck.contains(id))continue;
                    if(SpellDamage.hurt(part,world.damageSources().indirectMagic(task.caster,task.caster),damage(distance)))task.struck.add(id);
                }
                if(AtomicSequence.pressure(age)>.15f&&GodWandConfig.SERVER.atomicShockwaveDamage>0&&GodWandConfig.SERVER.damageMultiplier>0) {
                    double reach=AtomicSequence.MAX_RADIUS+32;
                    var groundFront=new AABB(task.center.x-reach,task.center.y-2,task.center.z-reach,
                            task.center.x+reach,task.center.y+3,task.center.z+reach);
                    for(var part:SpellDamage.extraTargets(world,groundFront)) {
                        var id=SpellDamage.identity(part);
                        if(age-task.pressureHits.getOrDefault(id,-100L)<10)continue;
                        double distance=Math.hypot(part.getX()-task.center.x,part.getZ()-task.center.z);
                        for(int wave=0;wave<4;wave++)if(AtomicSequence.pressureCrosses(age,wave,distance)) {
                            if(SpellDamage.hurt(part,world.damageSources().indirectMagic(task.caster,task.caster),GodWandConfig.SERVER.atomicShockwaveDamage*GodWandConfig.SERVER.damageMultiplier))task.pressureHits.put(id,age);
                            break;
                        }
                    }
                    for(LivingEntity entity:SpellDamage.collectLivingTargets(world,groundFront,
                            e -> !SpellDamage.isCaster(e,task.caster) && !SpellTeams.protectedPlayer(e, task.caster) && e.isAlive() && !(e instanceof Player p && (p.isCreative()||p.isSpectator())))) {
                        if(age-task.pressureHits.getOrDefault(entity.getUUID(),-100L)<10)continue;
                        double distance=SpellDamage.horizontalDistanceToBox(entity,task.center.x,task.center.z);
                        for(int wave=0;wave<4;wave++)if(AtomicSequence.pressureCrosses(age,wave,distance)) {
                            task.pressureHits.put(entity.getUUID(),age);
                            if(SpellDamage.hurt(entity,world.damageSources().indirectMagic(task.caster,task.caster),GodWandConfig.SERVER.atomicShockwaveDamage * GodWandConfig.SERVER.damageMultiplier)) {
                                if(!KiServer.unmoved(entity,task.caster)) {
                                Vec3 outward=new Vec3(entity.getX()-task.center.x,0,entity.getZ()-task.center.z).normalize().scale(.45);
                                entity.push(outward.x,.12,outward.z); entity.hurtMarked=true;
                                }
                            }
                            break;
                        }
                    }
                }
                // Leave unfinished terrain alone before the column starts retracting.
                if(age<AtomicSequence.BEAM_RETRACTION && AtomicSequence.beamRadius(age)>0 && terrainBudget>0 && terrainTime>0) {
                    long began=System.nanoTime();
                    terrainBudget-=task.crater.carve(world,terrainBudget,AtomicSequence.beamRadius(age),began+terrainTime);
                    terrainTime-=System.nanoTime()-began;
                }
            }
        }
    }
    static float damage(double distance) { return (float) Math.max(0, GodWandConfig.SERVER.atomicDamage * GodWandConfig.SERVER.damageMultiplier * (1 - Math.clamp(distance, 0, AtomicSequence.MAX_RADIUS) / AtomicSequence.MAX_RADIUS)); }
    private static void broadcast(Task task, int phase) {
        Services.NETWORK.sendToNearby(task.world, task.center, 256,
                new AtomicFxPayload(task.caster.getId(), task.started, task.center.x, task.center.y, task.center.z, phase,task.releasedAt));
    }
    public static void clearAllTasks() { TASKS.clear(); SAFE_LAND_UNTIL.clear(); }
}
