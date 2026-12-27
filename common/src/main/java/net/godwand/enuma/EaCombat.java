package net.godwand.enuma;

import net.godwand.config.GodWandConfig;
import net.godwand.skill.IceDomainManager;
import net.godwand.skill.SpellDamage;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/** One server cast. There are no delayed hits or persistent entity references. */
public final class EaCombat {
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("c","bosses"));
    private static BiPredicate<ServerPlayer,Entity> targetHook = (owner,target) -> true;
    public static void setTargetHook(BiPredicate<ServerPlayer,Entity> hook) { targetHook = hook; }

    private record Pulse(int age, boolean accepted) {}
    private final Map<UUID,Pulse> lastHit = new HashMap<>();
    private final float damage, finisher;
    private int lastAge = -1;

    public EaCombat() {
        var cfg = GodWandConfig.SERVER;
        damage = cfg.enumaDamage * cfg.damageMultiplier;
        finisher = cfg.enumaFinalDamage * cfg.damageMultiplier;
    }

    private static boolean eligible(ServerLevel level, LivingEntity owner, Entity target) {
        ServerPlayer player = EaServer.player(owner);
        if (target == owner || !target.isAlive() || target.level() != level || target.isSpectator()
                || target.isInvulnerable() || target instanceof ArmorStand || net.godwand.neoforge.voidsky.VoidDomain.locked(target)
                || net.godwand.neoforge.voidsky.VoidDomain.blocked(owner,target.position())
                || player != null && !targetHook.test(player,target))
            return false;
        // A companion follows its owner's PvP rules even while that owner is away. A wild mob has none.
        if (target instanceof Player victim && (victim.isCreative() || player != null && !player.canHarmPlayer(victim)
                || (player != null || owner instanceof OwnableEntity) && !level.getServer().isPvpAllowed())) return false;
        if (target.isAlliedTo(owner) && (owner.getTeam() == null || !owner.getTeam().isAllowFriendlyFire())) return false;
        return SpellDamage.affects(target,owner);
    }

    private static boolean movable(LivingEntity target) {
        if (!target.isPushable() || target.isPassenger() || target.isVehicle() || target.isBlocking()
                || target instanceof EnderDragon || target instanceof WitherBoss || IceDomainManager.frozen(target))
            return false;
        return !(target instanceof Mob mob) || !(mob.isNoAi() || mob.isNoGravity() || mob.getType().is(BOSSES));
    }

    private static void velocity(LivingEntity target, Vec3 next) {
        target.setDeltaMovement(next);
        target.hurtMarked = true;
    }

    public static void charge(ServerLevel level, LivingEntity owner, int age) {
        if (age < EaClock.PULL_START || age >= EaClock.PULL_END) return;
        Vec3 eye = owner.getEyePosition();
        var box = new AABB(eye,eye).inflate(21);
        for (var living : SpellDamage.collectLivingTargets(level,box,e -> eligible(level,owner,e))) {
            if (!movable(living) || SpellDamage.distanceToBox(living,eye) > 21) continue;
            Vec3 toward = eye.subtract(living.getBoundingBox().getCenter());
            if (toward.lengthSqr() < 4) continue;
            double force = .025 + .056 * (age - EaClock.PULL_START) / (EaClock.PULL_END-EaClock.PULL_START);
            velocity(living,living.getDeltaMovement().scale(.91).add(toward.normalize().scale(force)));
        }
    }

    public void tick(ServerLevel level, LivingEntity owner, EaGeometry geo, int age) {
        boolean burst = age == EaClock.BURST;
        if (age <= lastAge || age < 4 || (age >= EaClock.COLLAPSE && !burst)) return;
        lastAge = age;
        var contacts = new LinkedHashMap<UUID,Entity>();
        double reach = geo.front(age);
        for (double start = 0; start < reach; start += 48) {
            double end = Math.min(start+48,reach);
            var box = new AABB(geo.point(start),geo.point(end)).inflate(geo.radius(end)+.001);
            // Narrow-test each physical part before resolving its parent. A large boss can
            // intersect with only its wing. TNT must not cause secondary blasts.
            for (Entity part : level.getEntities((Entity)null,box,e -> e != owner && e.isAlive())) {
                Entity root = part instanceof EndCrystal ? part : SpellDamage.resolveLivingTarget(part);
                if (root == null || contacts.containsKey(root.getUUID())) continue;
                if (geo.intersects(part.getBoundingBox(),reach)) contacts.put(root.getUUID(),root);
            }
            for (Entity extra : SpellDamage.extraTargets(level,box)) {
                if (geo.intersects(extra.getBoundingBox(),reach)) contacts.putIfAbsent(SpellDamage.identity(extra),extra);
            }
        }
        var source = level.damageSources().indirectMagic(owner,owner);
        // Vanilla crystals do not blow up when an explosion breaks them. The dragon still loses the crystal.
        var crystalSource = level.damageSources().explosion(null,owner);
        for (var contact : contacts.entrySet()) {
            if (!owner.isAlive() || owner.level() != level) break;
            Entity target = contact.getValue();
            if (!eligible(level,owner,target)) continue;
            UUID id = contact.getKey();
            Pulse pulse = lastHit.get(id);
            if (burst || pulse == null || age - pulse.age() >= 10) {
                boolean hit = SpellDamage.hurt(target,target instanceof EndCrystal ? crystalSource : source,burst ? finisher : damage);
                pulse = new Pulse(age,hit);
                lastHit.put(id,pulse);
            }
            // Preserve shield, totem, anti-PvP and protection-mod decisions. Never retry
            // a rejected hit to earn an impulse, and never move a detached boss part.
            if (pulse.accepted() && target instanceof LivingEntity living && living.isAlive()
                    && living.level() == level && movable(living) && eligible(level,owner,living)) {
                velocity(living,force(geo,living.getBoundingBox().getCenter(),living.getDeltaMovement(),burst));
            }
        }
        if (burst) lastHit.clear();
    }

    private static Vec3 force(EaGeometry geo, Vec3 centre, Vec3 old, boolean burst) {
        Vec3 d = geo.direction();
        Vec3 offset = centre.subtract(geo.origin());
        Vec3 radial = offset.subtract(d.scale(offset.dot(d)));
        double distance = radial.length();
        Vec3 out = distance < .01 ? geo.right() : radial.scale(1/distance);
        if (burst) return old.scale(.25).add(out.scale(2.15)).add(d.scale(.78)).add(0,.85,0);
        double strength = Math.min(1,distance/2);
        return old.scale(.67).add(d.scale(.125)).add(d.cross(out).scale(.27 * strength))
                .add(out.scale(-.24 * strength)).add(0,.08,0);
    }
}
