package net.godwand.skill;

import net.godwand.api.SpellMove;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.CinematicFxPayload;
import net.godwand.network.IceDomainPayload;
import net.godwand.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Server owns the Ice Domain lifecycle: cutscene, a frost domain fixed at the cast site, the caster's personal frost aura, frozen-entity registry, drain, shatter, and thaw. */
public final class IceDomainManager {
    private IceDomainManager() {}

    interface Sender { void send(ServerLevel level, Vec3 pos, CustomPacketPayload payload); }
    interface SelfSender { void send(ServerPlayer player, CustomPacketPayload payload); }
    static SelfSender selfSender = (player, payload) -> Services.NETWORK.sendToPlayer(player, payload);
    static Sender sender = (level, pos, payload) -> Services.NETWORK.sendToNearby(level, pos, 256, payload);

    /** Seam to IceFrost; tests can stub this without a world. */
    interface Frost {
        void reach(ServerLevel level, BlockPos centre, int radiusBlocks, double age, UUID casterId);
        void thawAll(ServerLevel level, UUID caster, BlockPos centre, int radiusBlocks);
        void permanentClusters(ServerLevel level, BlockPos castSite, int count);
        void tickThaw(ServerLevel level);
    }

    static final Frost LIVE_FROST = new Frost() {
        @Override public void reach(ServerLevel level, BlockPos centre, int radiusBlocks, double age, UUID casterId) { IceFrost.reach(level, centre, radiusBlocks, age, casterId); }
        @Override public void thawAll(ServerLevel level, UUID caster, BlockPos centre, int radiusBlocks) { IceFrost.thawAll(level, caster, centre, radiusBlocks); }
        @Override public void permanentClusters(ServerLevel level, BlockPos castSite, int count) { IceFrost.permanentClusters(level, castSite, count); }
        @Override public void tickThaw(ServerLevel level) { IceFrost.tickThaw(level); }
    };
    static Frost frost = LIVE_FROST;

    /** Pure bookkeeping for frozen entities so unit tests can verify overlap, compression, and release without a world. */
    static final class FreezeBook {
        record Released(UUID entityId, boolean isPlayer, boolean prevNoAi, boolean applyWeakness) {}

        static final class Entry {
            final UUID entityId;
            final boolean isPlayer;
            final boolean prevNoAi;
            final Set<UUID> casters = new LinkedHashSet<>();
            int ticksLeft;
            int initialTicks;
            double drainAccum;
            /** Far enough back that the first hit counts, without overflowing the subtraction. */
            long lastHitTick = -100;
            int networkId = -1;
            ServerLevel world;
            Vec3 anchorPos = Vec3.ZERO;
            int weakTicks = 200;

            Entry(UUID entityId, boolean isPlayer, boolean prevNoAi, int ticks) {
                this.entityId = entityId;
                this.isPlayer = isPlayer;
                this.prevNoAi = prevNoAi;
                this.ticksLeft = ticks;
                this.initialTicks = ticks;
            }
        }

        private final Map<UUID, Entry> entries = new LinkedHashMap<>();

        Entry freeze(UUID entityId, UUID casterId, boolean isPlayer, boolean prevNoAi, int freezeTicks) {
            int ticks = Math.max(1, freezeTicks);
            Entry existing = entries.get(entityId);
            if (existing != null) {
                existing.casters.add(casterId);
                if (ticks > existing.ticksLeft) {
                    existing.ticksLeft = ticks;
                    existing.initialTicks = Math.max(existing.initialTicks, ticks);
                }
                return existing;
            }
            Entry created = new Entry(entityId, isPlayer, prevNoAi, ticks);
            created.casters.add(casterId);
            entries.put(entityId, created);
            return created;
        }

        boolean contains(UUID entityId) { return entries.containsKey(entityId); }
        Entry get(UUID entityId) { return entries.get(entityId); }
        int ticksLeft(UUID entityId) { Entry e = entries.get(entityId); return e == null ? 0 : e.ticksLeft; }
        boolean prevNoAi(UUID entityId) { Entry e = entries.get(entityId); return e != null && e.prevNoAi; }
        Collection<Entry> all() { return entries.values(); }
        Set<UUID> ids() { return new ArrayList<>(entries.keySet()).isEmpty() ? Set.of() : new LinkedHashSet<>(entries.keySet()); }

        /** When one caster's domain ends, compress remaining freeze for victims no longer held by any active domain. */
        void onDomainEnd(UUID casterId, int thawTicks) {
            for (Entry e : entries.values()) {
                if (e.casters.remove(casterId) && e.casters.isEmpty()) {
                    e.ticksLeft = IceDomainSequence.thawRemaining(e.ticksLeft, thawTicks);
                }
            }
        }

        /** Advances one tick; returns Released when the freeze expires, otherwise null. */
        Released tickDown(UUID entityId) {
            Entry e = entries.get(entityId);
            if (e == null) return null;
            e.ticksLeft--;
            if (e.ticksLeft <= 0) {
                entries.remove(entityId);
                return new Released(e.entityId, e.isPlayer, e.prevNoAi, true);
            }
            return null;
        }

        Entry remove(UUID entityId) { return entries.remove(entityId); }
        void clear() { entries.clear(); }
    }

    private static final class Task {
        final ServerPlayer caster;
        final ServerLevel world;
        final long started;
        final Vec3 castSite;
        final int radiusBlocks;
        final int domainTicks;
        final int freezeTicks;
        final int nearFreezeBlocks;
        final int thawTicks;
        final int weakTicks;
        final int permanentClusters;
        boolean clustersPlaced;
        final List<IceDomainSequence.Spike> spikes;
        int spikesPlaced;
        /** The frost aura: held since auraSince (-1 when not), ready again at auraReadyAt; how many pulses each entity in it has taken. */
        long auraSince = -1L;
        final Map<Integer, Integer> auraHits = new HashMap<>();
        final List<Dive> dives = new ArrayList<>();
        /** The world slash: ready again at slashReadyAt; the cuts still running. */
        final List<Slash> slashes = new ArrayList<>();
        boolean cutsceneDoneNotified;
        boolean advancementAwarded;
        /** A bare task for the moves without a domain (iceMovesWithoutDomain): no cutscene, no ground, no bounds; it lasts while a move
         *  runs or a cooldown is counting down. */
        final boolean free;
        /** {dive, slash, aura} ready-again ticks, the player's own across their domain and the bare task (owner, 2026-12-09: the
         *  domain's end reset them on the server while the HUD still counted). */
        

        Task(ServerPlayer player) { this(player, false); }

        Task(ServerPlayer player, boolean free) {
            this.free = free;
            
            var cfg = GodWandConfig.SERVER;
            this.caster = player;
            this.world = player.serverLevel();
            this.started = world.getGameTime() - (free ? IceDomainSequence.CUTSCENE_TICKS : 0);
            this.castSite = player.position();
            this.radiusBlocks = cfg.iceDomainRadiusBlocks;
            this.spikes = IceDomainSequence.spikes(Mth.floor(castSite.x), Mth.floor(castSite.z), radiusBlocks);
            this.domainTicks = cfg.iceDomainTicks;
            this.freezeTicks = cfg.iceFreezeTicks;
            this.nearFreezeBlocks = cfg.iceNearFreezeBlocks;
            this.thawTicks = cfg.iceThawTicks;
            this.weakTicks = cfg.iceWeakTicks;
            this.permanentClusters = cfg.terrain(cfg.iceTerrainDamage) ? cfg.icePermanentClusters : 0;
        }

        long age(long now) { return Math.max(0L, now - started); }
        boolean inCutscene(long now) { return age(now) < IceDomainSequence.CUTSCENE_TICKS; }
        /** The caster left the cutscene (Esc on their client) and walked off: no longer pinned, held or spared. */
        boolean released;
        /** The caster has let go of sneak since the cast (the cast itself is sneak + right click): a new sneak in the cutscene ends it. */
        boolean shiftArmed;
        long totalDuration() { return IceDomainSequence.CUTSCENE_TICKS + (long) domainTicks; }
    }

    /** A dragon dive on its way: where it strikes and when. */
    private record Dive(Vec3 target, long hitAt) {}

    /** A world slash running: where it starts, its heading, when it began and how far it has got. */
    private static final class Slash {
        final Vec3 origin; final double fx, fz; final long start;
        double reached, cutTo;   // cutTo: how far out the ground has been cut, behind reached when a tick ran out of budget
        final java.util.Set<Integer> struck = new java.util.HashSet<>();
        Slash(Vec3 origin, double fx, double fz, long start) {
            this.origin = origin; this.fx = fx; this.fz = fz; this.start = start;
        }
    }

    private static final Map<UUID, Task> TASKS = new LinkedHashMap<>();
    private static final Map<UUID, Task> FREE = new LinkedHashMap<>();
    /** Starts a move's cooldown and returns the value for its payload: the configured one, or what an addon made of it. */
    private static int moveTimer(ServerPlayer p,int slot,SpellMove move,int ticks){
        int scaled=ticks==0?0:GodWandConfig.cooldownTicks(ticks), used=SpellCasts.cooldown(p,move,scaled);
        SkillCooldowns.start(p,slot,used);
        return used==scaled?ticks:used;
    }

    /**
     * The task a move is made in: the caster's own domain when it is up, past its cutscene and they stand in it; otherwise, with
     * iceMovesWithoutDomain, a bare one (owner, 2026-12-06: all three moves usable without the domain). Null when no move can be made.
     */
    private static Task moveTask(ServerPlayer player) {
        if (player == null || !holding(player)) return null;
        Task task = TASKS.get(player.getUUID());
        long now = player.serverLevel().getGameTime();
        if (task != null && !invalid(task)) {
            if (task.inCutscene(now)) return null;
            if (inside(task, player.position()) || !GodWandConfig.SERVER.iceMovesWithoutDomain) return task;
        }
        if (!GodWandConfig.SERVER.iceMovesWithoutDomain || player.isSpectator() || !SkillAccess.allows(player, GodWandItem.MODE_ICE_DOMAIN)
                || !GodWandConfig.SERVER.isDimensionAllowed(player.serverLevel().dimension().location().toString())) return null;
        Task free = FREE.get(player.getUUID());
        if (free == null || free.world != player.serverLevel()) FREE.put(player.getUUID(), free = new Task(player, true));
        return free;
    }

    /** True while a bare task still has something going: a move running, or a cooldown counting down. */
    private static boolean busy(Task t, long now) {
        return t.auraSince >= 0 || !t.slashes.isEmpty() || !t.dives.isEmpty()
                || SkillCooldowns.remaining(t.caster,SkillCooldownState.ICE_DIVE)>0 || SkillCooldowns.remaining(t.caster,SkillCooldownState.ICE_SLASH)>0 || SkillCooldowns.remaining(t.caster,SkillCooldownState.ICE_AURA)>0;
    }
    private static final FreezeBook BOOK = new FreezeBook();
    /** Entities whose freeze expired while their chunk was unloaded: restore NoAI if they load again. */
    private static final Map<UUID, Boolean> PENDING_UNFREEZE = new LinkedHashMap<>();
    private static final ThreadLocal<Boolean> IN_HURT = ThreadLocal.withInitial(() -> false);

    /** Target filter: freezes all living entities (including bosses and modded mobs) except the caster, creative/spectator players, and server-spared targets. */
    public static boolean eligible(LivingEntity target, ServerPlayer caster) {
        if (target == null || !target.isAlive() || target.isRemoved()) return false;
        if (SpellDamage.isCaster(target, caster)) return false;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return SpellDamage.affects(target, caster);
    }

    public static boolean click(ServerPlayer player, InteractionHand hand) {
        if (!SkillAccess.request(player, GodWandItem.MODE_ICE_DOMAIN)) return false;
        if (player == null) return false;
        Task active = TASKS.get(player.getUUID());
        if (active != null) {
            return player.isShiftKeyDown() && endDomain(player);
        }
        var world = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || player.isPassenger()
                || !SkillAccess.allows(player, GodWandItem.MODE_ICE_DOMAIN)
                || !GodWandConfig.SERVER.isDimensionAllowed(world.dimension().location().toString())
                || !SkillCooldowns.ready(player, GodWandItem.MODE_ICE_DOMAIN)
                || TASKS.values().stream().filter(t -> t.world == world).count() >= IceDomainSequence.MAX_TASKS_PER_WORLD
                || !holding(player)) {
            return false;
        }
        if (!SpellCasts.allow(player, SpellMove.TIME_DOME)) return false;
        Task task = new Task(player);
        TASKS.put(player.getUUID(), task);
        SkillAccess.cast(player, GodWandItem.MODE_ICE_DOMAIN);
        broadcast(task, IceDomainPayload.START, task.castSite,
                new int[]{task.radiusBlocks, task.domainTicks, task.freezeTicks});
        return true;
    }

    /** Whether the player's own dome is up, cutscene included. */
    static boolean domeActive(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID());
        return task != null && !invalid(task);
    }

    /** Ends the player's own domain at once. */
    static boolean endDomain(ServerPlayer player) {
        Task active = TASKS.get(player.getUUID());
        if (active == null) return false;
        endTask(active, true);
        TASKS.remove(player.getUUID());
        return true;
    }

    /**
     * Left click with the wand on Ice Domain (routed here from the Blue/Red input message): inside your own domain, after its cutscene,
     * a dragon of ice forms in the sky behind you and dives onto where you aim. It breaks no block; it hurts and freezes what it lands on.
     */
    public static boolean onLeftClick(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_ICE_DOMAIN)) return false;
        Task task = moveTask(player);
        if (task == null) return false;
        long now = task.world.getGameTime();
        // The world slash: sneak + left click (owner, 2026-12-06: it should not need the aura), or left click while the aura is held.
        if (task.auraSince >= 0 || player.isShiftKeyDown() || player.isUsingItem()) return inside(task, player.position()) && slash(task, player, now);
        if (!SkillCooldowns.ready(player,SkillCooldownState.ICE_DIVE)) return false;
        if (!inside(task, player.position())) return false;
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        var hit = task.world.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(IceDomainSequence.DIVE_REACH)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, player));
        Vec3 aim = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? eye.add(look.scale(IceDomainSequence.DIVE_REACH)) : hit.getLocation();
        // (checklist 4) the ground under the aim, not the top of the world: under the Nether's roof or in a cave the heightmap is the roof
        boolean missed = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        double gy = SwordRainSequence.localSurfaceY(task.world, (int) Math.floor(aim.x), (int) Math.floor(aim.z), missed ? Math.min(aim.y, player.getY()) : aim.y);
        Vec3 target = new Vec3(aim.x, Math.min(aim.y, gy), aim.z);
        Vec3 away = new Vec3(target.x - player.getX(), 0, target.z - player.getZ());
        away = away.lengthSqr() < 1e-4 ? new Vec3(look.x, 0, look.z) : away;
        away = away.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : away.normalize();
        // (owner, 2026-12-07: "từ trên rơi xuống như con rồng", not on a slant) it falls straight down out of the storm onto the target
        Vec3 from = target.subtract(away.scale(14)).add(0, IceDomainSequence.DECK_HEIGHT + 34, 0);
        if (!SpellCasts.allow(player, SpellMove.FROST_LANCE)) return false;
        int cooldown = moveTimer(player,SkillCooldownState.ICE_DIVE,SpellMove.FROST_LANCE,GodWandConfig.SERVER.iceDiveCooldownTicks);
        task.dives.add(new Dive(target, now + IceDomainSequence.DIVE_HIT));
        SkillAccess.cast(player, GodWandItem.MODE_ICE_DOMAIN);
        sender.send(task.world, target, new IceDomainPayload(IceDomainPayload.DIVE, player.getId(), now, target.x, target.y, target.z,
                new int[]{(int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.floor(from.z), cooldown}));
        return true;
    }

    /**
     * The world slash (owner, 2026-12-05: a flat cut, refs hslash-*): the aura gives way to a sword drawn up out of the ground; it is swung
     * flat at SLASH_CUT and the cut runs out across a wide arc ahead, striking what stands in it, jagged ice bursting up behind it.
     */
    private static boolean slash(Task task, ServerPlayer player, long now) {
        if (!SkillCooldowns.ready(player,SkillCooldownState.ICE_SLASH)) return false;
        Vec3 look = player.getViewVector(1f);
        double fx = look.x, fz = look.z, n = Math.hypot(fx, fz);
        if (n < 1e-3) { double yaw = Math.toRadians(player.getYRot()); fx = -Math.sin(yaw); fz = Math.cos(yaw); n = 1.0; }
        fx /= n; fz /= n;
        if (!SpellCasts.allow(player, SpellMove.ICE_SLASH)) return false;
        stopAura(task);
        int cooldown = moveTimer(player,SkillCooldownState.ICE_SLASH,SpellMove.ICE_SLASH,GodWandConfig.SERVER.iceSlashCooldownTicks);
        SkillAccess.cast(player, GodWandItem.MODE_ICE_DOMAIN);
        int windup=IceDomainSequence.SLASH_CUT + IceDomainSequence.SLASH_RUN;
        if(SkillCooldowns.remaining(player,SkillCooldownState.ICE_DIVE)<windup)
            SkillCooldowns.start(player,SkillCooldownState.ICE_DIVE,windup);
        Vec3 origin = player.position();
        task.slashes.add(new Slash(origin, fx, fz, now));
        sender.send(task.world, origin, new IceDomainPayload(IceDomainPayload.SLASH, player.getId(), now, origin.x, origin.y, origin.z,
                new int[]{(int) Math.round(fx * 10000), (int) Math.round(fz * 10000), cooldown}));
        return true;
    }

    /** One tick of a running slash: what the cut has swept over since last tick is struck, and its ice thrust up. */
    private static boolean tickSlash(Task task, Slash sl, long now, long age) {
        double t = now - sl.start, front = IceDomainSequence.slashFront(t);
        if (front > sl.reached) {
            if (sl.reached == 0.0) GodWandAdvancements.award(task.caster, "ice_slash");
            double from = sl.reached, to = front;
            sl.reached = front;
            var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
            float damage = GodWandConfig.SERVER.iceSlashDamage * GodWandConfig.SERVER.damageMultiplier;
            List<Integer> newlyFrozen = new ArrayList<>();
            AABB box = new AABB(sl.origin, sl.origin).inflate(to + 2, 0, to + 2)
                    .expandTowards(0, IceDomainSequence.SLASH_ABOVE, 0).expandTowards(0, -IceDomainSequence.SLASH_BELOW, 0);
            for (LivingEntity e : SpellDamage.collectLivingTargets(task.world, box,
                    e -> eligible(e, task.caster) && !sl.struck.contains(e.getId()))) {
                double rx = e.getX() - sl.origin.x, rz = e.getZ() - sl.origin.z, r = Math.hypot(rx, rz), pad = e.getBbWidth() * 0.5;
                if (r < from - 1 - pad || r > to + 1 + pad) continue;
                double th = Math.atan2(rx * -sl.fz + rz * sl.fx, rx * sl.fx + rz * sl.fz);
                if (Math.abs(th) > IceDomainSequence.SLASH_ARC + (r < 1e-3 ? Math.PI : Math.atan(pad / r))) continue;
                sl.struck.add(e.getId());
                // A creature already frozen shatters at the blow (onHurt); the rest are cut, then frozen where they stand.
                SpellDamage.hurt(e, source, damage);
                if (e.isAlive() && !e.isRemoved() && freezeEntity(e, task)) newlyFrozen.add(e.getId());
            }
            broadcastFrozen(task, newlyFrozen);
            hitOthers(task, box, source, damage, e -> {
                double rx = e.getX() - sl.origin.x, rz = e.getZ() - sl.origin.z, r = Math.hypot(rx, rz);
                return r >= from - 1 && r <= to + 1 && Math.abs(Math.atan2(rx * -sl.fz + rz * sl.fx, rx * sl.fx + rz * sl.fz)) <= IceDomainSequence.SLASH_ARC + 0.1;
            });
        }
        if (sl.cutTo < sl.reached) sl.cutTo = IceFrost.slit(task.world, sl.origin, sl.fx, sl.fz, sl.cutTo, sl.reached,
                bp -> sender.send(task.world, bp.getCenter(), new IceDomainPayload(IceDomainPayload.SHATTER, 0, task.world.getGameTime(),
                        bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5, new int[0])));
        double end = IceDomainSequence.SLASH_CUT + IceDomainSequence.SLASH_RUN + 2;
        return t > end && (sl.cutTo >= sl.reached || t > end + 200);
    }

    private static void strike(Task task, Dive dive) {
        GodWandAdvancements.award(task.caster, "ice_lance");
        var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
        float damage = GodWandConfig.SERVER.iceDiveDamage * GodWandConfig.SERVER.damageMultiplier;
        double r = IceDomainSequence.DIVE_RADIUS;
        List<Integer> newlyFrozen = new ArrayList<>();
        for (LivingEntity e : SpellDamage.collectLivingTargets(task.world, new AABB(dive.target(), dive.target()).inflate(r, r * 0.8, r),
                e -> eligible(e, task.caster))) {
            if (SpellDamage.distanceToBox(e, dive.target()) > r) continue;   // (1.8.5) from the edge of its box: wide bosses
            // A creature already frozen shatters at the blow (onHurt); the rest are struck, then frozen where they stand.
            SpellDamage.hurt(e, source, damage);
            if (e.isAlive() && !e.isRemoved() && freezeEntity(e, task)) newlyFrozen.add(e.getId());
        }
        broadcastFrozen(task, newlyFrozen);
        hitOthers(task, new AABB(dive.target(), dive.target()).inflate(r, r * 0.8, r), source, damage, e -> e.position().distanceTo(dive.target()) <= r + e.getBbWidth());
        // (owner, 2026-12-04) A real crater, about ten blocks deep, ice at its floor; only with terrain damage on.
        IceFrost.crater(task.world, dive.target(), r * 1.5, 14);   // (owner, 2026-12-06: more destruction)
        sender.send(task.world, dive.target(), new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE,
                dive.target().x, dive.target().y, dive.target().z, 0.85f, 18));
    }

    /** True when right click holds the frost aura instead of casting: the player has a domain up, or the moves work without one. */
    public static boolean hasDomain(ServerPlayer player) {
        Task task = player == null ? null : TASKS.get(player.getUUID());
        return task != null && !invalid(task) || GodWandConfig.SERVER.iceMovesWithoutDomain;
    }

    /**
     * Right click held with the wand on Ice Domain inside your own domain, after its cutscene (owner's design, 2026-12-02): a frost aura
     * for as long as it is held - within iceAuraRadius everything is struck, pushed back and, after three pulses, frozen.
     */
    public static boolean beginAura(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_ICE_DOMAIN)) return false;
        Task task = moveTask(player);
        if (task == null || task.auraSince >= 0) return false;
        long now = task.world.getGameTime();
        if (!SkillCooldowns.ready(player,SkillCooldownState.ICE_AURA) || !inside(task, player.position())) return false;
        if (!SpellCasts.allow(player, SpellMove.FROST_AURA)) return false;
        task.auraSince = now;
        SkillAccess.cast(player, GodWandItem.MODE_ICE_DOMAIN);
        GodWandAdvancements.award(player, "ice_aura");
        broadcast(task, IceDomainPayload.AURA, player.position(), new int[]{1});
        return true;
    }

    static boolean auraActive(ServerPlayer player) {
        Task task = TASKS.get(player.getUUID()), free = FREE.get(player.getUUID());
        return task != null && task.auraSince >= 0 || free != null && free.auraSince >= 0;
    }

    /** Right click let go: the aura stops and its cooldown starts. */
    public static void releaseAura(ServerPlayer player) {
        Task task = player == null ? null : TASKS.get(player.getUUID());
        if (task != null) stopAura(task);
        Task free = player == null ? null : FREE.get(player.getUUID());
        if (free != null) stopAura(free);
    }

    private static void stopAura(Task task) {
        if (task.auraSince < 0) return;
        task.auraSince = -1L;
        task.auraHits.clear();
        int cooldown = moveTimer(task.caster,SkillCooldownState.ICE_AURA,SpellMove.FROST_AURA,GodWandConfig.SERVER.iceAuraCooldownTicks);
        broadcast(task, IceDomainPayload.AURA, task.caster.position(), new int[]{0, cooldown});
    }

    private static boolean inside(Task task, Vec3 p) {
        return task.free || Math.hypot(p.x - task.castSite.x, p.z - task.castSite.z) <= task.radiusBlocks;
    }

    /** One pulse of the frost aura, five a second: strike and push back what stands in it; what has taken three pulses freezes. */
    private static void tickAura(Task task, long now) {
        if (task.auraSince < 0) return;
        ServerPlayer p = task.caster;
        if (!p.isUsingItem() || !holding(p) || !inside(task, p.position())) { stopAura(task); return; }
        if ((now - task.auraSince) % 4 != 0) return;
        var cfg = GodWandConfig.SERVER;
        // each surge of the power-up (client: a thump over the ground, the camera shaken) throws everything near well back and up
        boolean surge = now > task.auraSince && (now - task.auraSince) % IceDomainSequence.AURA_PULSE == 0;
        double r = cfg.iceAuraRadius * (surge ? 1.3 : 1.0);
        var source = task.world.damageSources().indirectMagic(p, p);
        float damage = cfg.iceAuraDamage * cfg.damageMultiplier;
        List<Integer> newlyFrozen = new ArrayList<>();
        for (LivingEntity e : SpellDamage.collectLivingTargets(task.world, p.getBoundingBox().inflate(r, r * 0.6, r),
                e -> !frozen(e) && eligible(e, p))) {
            Vec3 out = new Vec3(e.getX() - p.getX(), 0, e.getZ() - p.getZ());
            double d = out.length();
            if (d > r) continue;
            SpellDamage.hurt(e, source, damage);
            if (!e.isAlive() || e.isRemoved()) continue;
            Vec3 push = d < 1e-3 ? p.getViewVector(1f).multiply(1, 0, 1) : out.scale(1.0 / d);
            double fall = 1.0 - 0.5 * d / r;
            if (!KiServer.unmoved(e, p)) {
            e.setDeltaMovement(e.getDeltaMovement().add(push.scale((surge ? 1.5 : 0.7) * fall)).add(0, surge ? 0.4 : 0.12, 0));
            e.hurtMarked = true;
            }
            if (task.auraHits.merge(e.getId(), 1, Integer::sum) >= 3 && freezeEntity(e, task)) newlyFrozen.add(e.getId());
        }
        broadcastFrozen(task, newlyFrozen);
        hitOthers(task, p.getBoundingBox().inflate(r, r * 0.6, r), source, damage, e -> Math.hypot(e.getX() - p.getX(), e.getZ() - p.getZ()) <= r);
    }

    /** (checklist 2) what is not a living creature but should still take the blow: end crystals, and the parts of bosses from other mods. */
    private static void hitOthers(Task task, AABB box, net.minecraft.world.damagesource.DamageSource source, float damage,
                                  java.util.function.Predicate<net.minecraft.world.entity.Entity> where) {
        for (var crystal : task.world.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, box, where::test))
            SpellDamage.hurt(crystal, source, damage);
        SpellDamage.hurtExtras(task.world, box, source, e -> where.test(e) ? damage : 0.0);
    }

    /**
     * A move from the caster's client while the cutscene holds them (checklist 4, escape hatch; owner, 2026-12-06: "esc để thoát cutscene
     * và di chuyển bình thường"): a step away from the cast site means they left it with Esc - let them go. The server's own copy of their
     * position never moved while it was pinned, so this is the only place the step can be seen.
     */
    public static void noteStep(ServerPlayer player, double x, double z) {
        Task task = player == null ? null : TASKS.get(player.getUUID());
        if (task == null || task.released || task.world != player.serverLevel()) return;
        long age = task.age(task.world.getGameTime());
        if (age > 10 && task.inCutscene(task.world.getGameTime()) && Math.hypot(x - task.castSite.x, z - task.castSite.z) > 0.2) task.released = true;
    }

    public static boolean movementLocked(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        if (frozen(player)) return true;
        Task task = TASKS.get(player.getUUID());
        return task != null && task.world == player.serverLevel() && task.inCutscene(task.world.getGameTime()) && !task.released;
    }

    public static boolean invulnerable(ServerPlayer player) {
        if (player == null) return false;
        Task task = TASKS.get(player.getUUID());
        return task != null && task.caster == player && !invalid(task) && !task.released && task.inCutscene(task.world.getGameTime());
    }

    /** Whether {@code e} sits out this tick under a closed dome's slowed time ({@link IceTimeDome}). */
    /** Whether {@code id} has a domain up (its caster keeps their own time in it). */
    public static boolean casting(UUID id) {
        for (Task task : TASKS.values()) if (task.caster.getUUID().equals(id)) return true;
        return EntitySkillRunner.hasActiveIceDomain(id);
    }

    public static boolean timeHeld(net.minecraft.world.entity.Entity e) {
        if (IceTimeDome.exempt(e)) return false;
        double s = IceTimeDome.scale();
        if (s >= 1.0) return false;
        long now = e.level().getGameTime();
        for (Task task : TASKS.values()) {
            if (task.world != e.level() || task.free) continue;
            long closed = IceTimeDome.closedAt(task.started);
            if (now < closed || !IceTimeDome.inside(task.castSite, task.radiusBlocks, e.position())) continue;
            return !IceTimeDome.due(closed, now, s);
        }
        return EntitySkillRunner.iceTimeHeld(e);
    }

    /** Under a live domain's night (shown to clients out to 256 blocks; the server's clock is not turned): the sun does not burn. */
    public static boolean underNight(net.minecraft.world.entity.Entity e) {
        for (Task task : TASKS.values()) {
            if (task.world == e.level() && !task.free && task.castSite.distanceToSqr(e.position()) < 256.0 * 256.0) return true;
        }
        return EntitySkillRunner.hasIceDomainNear(e);
    }

    /** The speed of time where {@code e} is on the server: the dome's once it has shut over it, else 1. */
    public static double timeFactor(net.minecraft.world.entity.Entity e) {
        double s = IceTimeDome.scale();
        if (s >= 1.0) return 1.0;
        long now = e.level().getGameTime();
        for (Task task : TASKS.values()) {
            if (task.world != e.level() || task.free || now < IceTimeDome.closedAt(task.started)) continue;
            if (IceTimeDome.inside(task.castSite, task.radiusBlocks, e.position())) return s;
        }
        return EntitySkillRunner.iceTimeFactor(e);
    }

    public static boolean frozen(LivingEntity entity) {
        return entity != null && BOOK.contains(entity.getUUID());
    }

    /**
     * Intercepts damage on frozen entities.
     * Frozen non-player mobs shatter immediately (instant kill, loot/XP to attacker).
     * Frozen players hit by another player take double damage without shattering.
     */
    public static boolean onHurt(LivingEntity victim, DamageSource src, float amount) {
        if (IN_HURT.get() || victim == null || src == null || victim.level().isClientSide()) return false;
        if (amount <= 0f || !Float.isFinite(amount)) return false;
        FreezeBook.Entry entry = BOOK.get(victim.getUUID());
        if (entry == null) return false;

        if (!(victim instanceof Player)) {
            GodWandAdvancements.award(src.getEntity(), "ice_shatter");
            BOOK.remove(victim.getUUID());
            if (victim instanceof Mob mob) {
                mob.setNoAi(entry.prevNoAi);
            }
            Vec3 c = victim.getBoundingBox().getCenter();
            if (victim.level() instanceof ServerLevel sl) {
                sender.send(sl, c, new IceDomainPayload(IceDomainPayload.SHATTER, 0, sl.getGameTime(), c.x, c.y, c.z, new int[]{victim.getId()}));
            }
            IN_HURT.set(true);
            try {
                float lethal = Math.max(victim.getMaxHealth() * 4.0f, 10000.0f);
                SpellDamage.hurt(victim, src, lethal);
                if (victim.isAlive()) {
                    victim.setHealth(0.0f);
                    victim.die(src);
                }
            } finally {
                IN_HURT.set(false);
            }
            return true;
        }

        // Frozen player: double damage only from another player's hits.
        if (src.getEntity() instanceof Player attacker && !attacker.getUUID().equals(victim.getUUID())) {
            IN_HURT.set(true);
            try {
                victim.hurt(src, amount * 2.0f);
            } finally {
                IN_HURT.set(false);
            }
            return true;
        }
        return false;
    }

    /** Trapped player pressing the attack key speeds up thawing at the cost of the skipped ticks' drain. */
    public static void onAttackKey(ServerPlayer player) {
        if (player == null || !player.isAlive()) return;
        FreezeBook.Entry entry = BOOK.get(player.getUUID());
        if (entry == null) return;
        long now = player.serverLevel().getGameTime();
        if (now - entry.lastHitTick < 3) return;
        entry.lastHitTick = now;

        double cost = IceDomainSequence.hitThawDrain(player.getMaxHealth(), player.getHealth(), true, entry.ticksLeft);
        if (cost > 0.0) {
            float nextHp = (float) Math.max(IceDomainSequence.PLAYER_FLOOR_HP, player.getHealth() - cost);
            player.setHealth(nextHp);
        }
        entry.ticksLeft = IceDomainSequence.thawTicksAfterHit(entry.ticksLeft);
        if (entry.ticksLeft <= 0) {
            BOOK.remove(player.getUUID());
            applyReleaseEffects(player, entry.prevNoAi, entry.weakTicks);
            sendThaw(player.serverLevel(), player.position(), new int[]{player.getId()});
        }
    }

    /** Called on caster disconnect, death, or dimension change. */
    public static void onLeave(ServerPlayer player) {
        if (player == null) return;
        Task task = TASKS.remove(player.getUUID());
        if (task != null) {
            endTask(task, true);
        }
        FREE.remove(player.getUUID());
        FreezeBook.Entry frozenSelf = BOOK.remove(player.getUUID());
        if (frozenSelf != null && player.level() instanceof ServerLevel sl) {
            sendThaw(sl, player.position(), new int[]{player.getId()});
        }
    }

    /** Server time spent (nanoseconds, summed; read by the QA probe). */
    public static long profTick, profTicks;

    public static void tick(ServerLevel world) {
        long t0 = System.nanoTime();
        try { tick0(world); } finally { profTick += System.nanoTime() - t0; profTicks++; }
    }

    /** Visits a snapshot: a kill inside {@code body} makes {@link #onLeave} remove the victim's own task from {@code live}. */
    static <T> void eachLive(Map<UUID, T> live, java.util.function.BiConsumer<UUID, T> body) {
        for (var entry : new ArrayList<>(live.entrySet())) {
            UUID id = entry.getKey();
            T task = entry.getValue();
            if (live.get(id) == task) body.accept(id, task);
        }
    }

    /** Saved on a mob whose AI a freeze switched off, so one that outlives the freeze's record gets it back. */
    static final String FROZEN_TAG = "godwand_frozen";

    private static boolean noAiBeforeFreeze(LivingEntity entity) {
        return entity instanceof Mob mob && mob.isNoAi() && !mob.removeTag(FROZEN_TAG);
    }

    private static void stopAi(Mob mob, boolean prevNoAi) {
        if (!prevNoAi) mob.addTag(FROZEN_TAG);
        mob.setNoAi(true);
    }

    /** Every server tick of a mob: wakes one whose freeze ended while it was unloaded, or with the server. */
    public static void recoverAi(Mob mob) {
        UUID id = mob.getUUID();
        if (BOOK.contains(id) || PENDING_UNFREEZE.containsKey(id)) return;
        if (mob.removeTag(FROZEN_TAG)) mob.setNoAi(false);
    }

    private static void tick0(ServerLevel world) {
        long now = world.getGameTime();

        // 1. Tick active domains in this world
        eachLive(TASKS, (id, task) -> {
            if (task.world != world) return;
            if (invalid(task)) {
                if (TASKS.remove(id, task)) endTask(task, true);
                return;
            }
            long age = task.age(now);
            if (age < IceDomainSequence.CUTSCENE_TICKS) {
                // (owner, 2026-12-07: Shift only left the cutscene, the domain kept going) a fresh Shift in the cutscene ends the domain. The
                // cutscene locks the client's input, so the server sees the sneak once the client has dropped the cutscene on that press.
                if (!task.caster.isShiftKeyDown()) task.shiftArmed = true;
                else if (task.shiftArmed && age > 10) {
                    if (TASKS.remove(id, task)) endTask(task, true);
                    return;
                }
                // Esc leaves the cutscene on the client and the caster walks off: noteStep lets go on their first step (or anything else that
                // moved them, a push or a fall).
                if (!task.released && age > 10 && task.caster.position().distanceToSqr(task.castSite) > 0.04) task.released = true;
                if (!task.released) pinCaster(task);
                if (age >= IceDomainSequence.WAVE_START) {
                    // Ice spikes thrust out where the frost arrives, through whatever stands there, carrying what stood on them up their
                    // length (before the wave freezes it where it stands).
                    while (task.spikesPlaced < task.spikes.size()) {
                        var p = task.spikes.get(task.spikesPlaced);
                        if (age < IceDomainSequence.waveArrival(p.dist(), task.radiusBlocks)) break;
                        Vec3 foot = IceFrost.spikeFoot(world, task.castSite, p);
                        // (owner, 2026-12-08: the translucent cubes "nhìn kì cục") no block spikes: the drawn ones are the spikes
                        if (foot != null) impale(task, foot, p);
                        task.spikesPlaced++;
                    }
                }
                if (age >= IceDomainSequence.WAVE_START && age <= IceDomainSequence.WAVE_END + 2) {
                    freezeByWave(task, age);
                }
                if (age >= IceDomainSequence.WAVE_START) {
                    frost.reach(world, BlockPos.containing(task.castSite), task.radiusBlocks, age, task.caster.getUUID());
                }
                if (!task.clustersPlaced && age >= IceDomainSequence.CROWN_BURST) {
                    task.clustersPlaced = true;
                    sender.send(world, task.castSite, new CinematicFxPayload(CinematicFxPayload.EVENT_TRAUMA_SHAKE,
                            task.castSite.x, task.castSite.y, task.castSite.z, 0.25f, 24));
                }
            } else {
                if (!task.cutsceneDoneNotified) {
                    task.cutsceneDoneNotified = true;
                    task.caster.displayClientMessage(Component.translatable("message.godwand.ice_cancel"), true);
                }
                // The domain stays where it was cast; this only picks up columns whose chunks loaded late.
                if (age % 10 == 0) {
                    frost.reach(world, BlockPos.containing(task.castSite), task.radiusBlocks, age, task.caster.getUUID());
                }
                if (!task.advancementAwarded) {
                    task.advancementAwarded = true;
                    GodWandAdvancements.award(task.caster, "use_11");
                }
                tickDomainAura(task, age);
                tickAura(task, now);
                task.slashes.removeIf(sl -> tickSlash(task, sl, now, age));
                for (var di = task.dives.iterator(); di.hasNext();) {
                    Dive dive = di.next();
                    if (now >= dive.hitAt()) {
                        di.remove();
                        strike(task, dive);
                    }
                }
            }

            if (age >= task.totalDuration()) {
                if (TASKS.remove(id, task)) endTask(task, false);
            }
        });

        // 1b. The moves made without a domain
        eachLive(FREE, (id, task) -> {
            if (task.world != world) return;
            if (invalid(task)) { FREE.remove(id, task); return; }
            long age = task.age(now);
            tickAura(task, now);
            task.slashes.removeIf(sl -> tickSlash(task, sl, now, age));
            for (var di = task.dives.iterator(); di.hasNext();) {
                Dive dive = di.next();
                if (now >= dive.hitAt()) { di.remove(); strike(task, dive); }
            }
            if (!busy(task, now)) FREE.remove(id, task);
        });

        // 2. Restore any previously unloaded mobs that just reloaded after thawing
        if (!PENDING_UNFREEZE.isEmpty()) {
            for (var it = PENDING_UNFREEZE.entrySet().iterator(); it.hasNext();) {
                var e = it.next();
                if (world.getEntity(e.getKey()) instanceof LivingEntity living) {
                    applyReleaseEffects(living, e.getValue(), GodWandConfig.SERVER.iceWeakTicks);
                    it.remove();
                }
            }
        }

        // 3. Tick every frozen entity in this world (even after domain ends or chunk unloads)
        tickFrozenEntities(world, now);

        // 4. Drain gradual frost thaw queue
        frost.tickThaw(world);
    }

    public static void clearAllTasks() {
        for (FreezeBook.Entry entry : BOOK.all()) {
            if (entry.world != null && entry.world.getEntity(entry.entityId) instanceof Mob mob) {
                mob.setNoAi(entry.prevNoAi);
            }
        }
        TASKS.clear();
        FREE.clear();
        BOOK.clear();
        PENDING_UNFREEZE.clear();
    }

    private static void pinCaster(Task task) {
        task.caster.setDeltaMovement(Vec3.ZERO);
        task.caster.fallDistance = 0;
        if (task.caster.position().distanceToSqr(task.castSite) > 0.0025) {
            task.caster.connection.teleport(task.castSite.x, task.castSite.y, task.castSite.z,
                    task.caster.getYRot(), task.caster.getXRot());
        }
    }

    /** What stands at a spike's foot is struck and carried up onto it, held frozen high on its length. */
    private static void impale(Task task, Vec3 foot, IceDomainSequence.Spike p) {
        var source = task.world.damageSources().indirectMagic(task.caster, task.caster);
        float damage = GodWandConfig.SERVER.iceDiveDamage * GodWandConfig.SERVER.damageMultiplier;
        Vec3 dir = new Vec3(p.dirX(), p.dirY(), p.dirZ());
        List<Integer> newlyFrozen = new ArrayList<>();
        int n = 0;
        for (LivingEntity e : SpellDamage.collectLivingTargets(task.world, new AABB(foot, foot).inflate(3.5, 4.0, 3.5),
                e -> eligible(e, task.caster) && !frozen(e))) {
            if (SpellDamage.horizontalDistanceToBox(e, foot.x, foot.z) > 3.0) continue;
            SpellDamage.hurt(e, source, damage);
            if (!e.isAlive() || e.isRemoved()) continue;
            if (KiServer.unmoved(e, task.caster)) continue;
            Vec3 at = foot.add(dir.scale(p.length() * (0.6 + 0.08 * n++))).subtract(0, e.getBbHeight() * 0.5, 0);
            if (e instanceof ServerPlayer sp) sp.connection.teleport(at.x, at.y, at.z, sp.getYRot(), sp.getXRot());
            else e.teleportTo(at.x, at.y, at.z);
            if (freezeEntity(e, task)) newlyFrozen.add(e.getId());
        }
        broadcastFrozen(task, newlyFrozen);
    }

    private static void freezeByWave(Task task, long age) {
        var box = new AABB(task.castSite, task.castSite).inflate(task.radiusBlocks, 64, task.radiusBlocks);
        List<LivingEntity> candidates = task.world.getEntitiesOfClass(LivingEntity.class, box,
                e -> eligible(e, task.caster));
        List<Integer> newlyFrozen = new ArrayList<>();
        for (LivingEntity e : candidates) {
            double dist = Math.hypot(e.getX() - task.castSite.x, e.getZ() - task.castSite.z);
            if (dist > task.radiusBlocks) continue;
            if (age >= IceDomainSequence.waveArrival(dist, task.radiusBlocks)) {
                if (freezeEntity(e, task)) {
                    newlyFrozen.add(e.getId());
                }
            }
        }
        broadcastFrozen(task, newlyFrozen);
    }

    /** Mobs inside the domain are slowed; mobs within {@code nearFreezeBlocks} of the caster freeze, inside or outside the domain. Players are left to the wave. */
    private static void tickDomainAura(Task task, long age) {
        // (owner, 2026-12-09: the dome's held time instead of freezing what comes near) only with time left running normally
        if (age % 4 != 0 || IceTimeDome.scale() < 1.0) return;
        Vec3 site = task.castSite;
        var domainBox = new AABB(site, site).inflate(task.radiusBlocks, 48, task.radiusBlocks);
        for (LivingEntity e : task.world.getEntitiesOfClass(LivingEntity.class, domainBox,
                e -> !(e instanceof Player) && !frozen(e) && eligible(e, task.caster))) {
            if (Math.hypot(e.getX() - site.x, e.getZ() - site.z) <= task.radiusBlocks) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, false, true));
            }
        }
        if (task.nearFreezeBlocks <= 0) return;
        double nearSq = (double) task.nearFreezeBlocks * task.nearFreezeBlocks;
        List<Integer> newlyFrozen = new ArrayList<>();
        for (LivingEntity e : task.world.getEntitiesOfClass(LivingEntity.class, task.caster.getBoundingBox().inflate(task.nearFreezeBlocks),
                e -> !(e instanceof Player) && !frozen(e) && eligible(e, task.caster))) {
            if (e.distanceToSqr(task.caster) <= nearSq && freezeEntity(e, task)) newlyFrozen.add(e.getId());
        }
        broadcastFrozen(task, newlyFrozen);
    }

    private static boolean freezeEntity(LivingEntity entity, Task task) {
        if (KiServer.unmoved(entity, task.caster)) return false;
        boolean already = BOOK.contains(entity.getUUID());
        boolean prevNoAi = !already && noAiBeforeFreeze(entity);
        FreezeBook.Entry entry = BOOK.freeze(entity.getUUID(), task.caster.getUUID(), entity instanceof Player, prevNoAi, task.freezeTicks);
        entry.world = task.world;
        entry.networkId = entity.getId();
        entry.weakTicks = task.weakTicks;
        if (!already) {
            entry.anchorPos = entity.position();
            entity.setDeltaMovement(Vec3.ZERO);
            entity.fallDistance = 0;
            if (entity instanceof Mob mob) {
                stopAi(mob, prevNoAi);
            }
        }
        return !already;
    }

    static boolean freezeAsEntity(ServerLevel world, LivingEntity target, LivingEntity caster, int freezeTicks, int weakTicks) {
        if (target == null || !target.isAlive() || target.isRemoved()) return false;
        if (SpellDamage.isCaster(target, caster)) return false;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        if (!SpellDamage.affects(target, caster)) return false;
        if (KiServer.unmoved(target, caster)) return false;
        boolean already = BOOK.contains(target.getUUID());
        boolean prevNoAi = !already && noAiBeforeFreeze(target);
        FreezeBook.Entry entry = BOOK.freeze(target.getUUID(), caster.getUUID(), target instanceof Player, prevNoAi, freezeTicks);
        entry.world = world;
        entry.networkId = target.getId();
        entry.weakTicks = weakTicks;
        if (!already) {
            entry.anchorPos = target.position();
            target.setDeltaMovement(Vec3.ZERO);
            target.fallDistance = 0;
            if (target instanceof Mob mob) stopAi(mob, prevNoAi);
        }
        return !already;
    }

    static void releaseEntityDomain(UUID casterId, int thawTicks) {
        BOOK.onDomainEnd(casterId, thawTicks);
    }

    static void sendFrozenBatch(ServerLevel world, int casterId, long started, Vec3 pos, List<Integer> ids) {
        if (ids.isEmpty()) return;
        int max = IceDomainPayload.MAX_IDS;
        for (int from = 0; from < ids.size(); from += max) {
            int to = Math.min(ids.size(), from + max);
            sender.send(world, pos, new IceDomainPayload(IceDomainPayload.FREEZE, casterId, started,
                    pos.x, pos.y, pos.z, ids.subList(from, to).stream().mapToInt(Integer::intValue).toArray()));
        }
    }

    private static void tickFrozenEntities(ServerLevel world, long now) {
        List<Integer> thawedIds = new ArrayList<>();
        Vec3 thawPos = null;
        for (UUID id : BOOK.ids()) {
            FreezeBook.Entry entry = BOOK.get(id);
            if (entry == null || entry.world != world) continue;
            var raw = world.getEntity(id);
            if (!(raw instanceof LivingEntity living)) {
                // Chunk unloaded: keep ticking down so nothing stays frozen forever.
                FreezeBook.Released rel = BOOK.tickDown(id);
                if (rel != null) {
                    PENDING_UNFREEZE.put(id, rel.prevNoAi());
                    if (entry.networkId >= 0) {
                        thawedIds.add(entry.networkId);
                        if (thawPos == null) thawPos = entry.anchorPos;
                    }
                }
                continue;
            }
            // (owner, 2026-12-09: "chết thì cho cái lồng mất với con mob chết luôn") a creature that is dying leaves its ice and dies; the
            // dragon is held at 1 health in its dying phase, which only runs with its AI back on
            if (!living.isAlive() || living.isRemoved() || living instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon
                    && dragon.getPhaseManager().getCurrentPhase().getPhase() == net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.DYING) {
                BOOK.remove(id);
                if (living instanceof Mob mob) mob.setNoAi(entry.prevNoAi);
                thawedIds.add(living.getId());
                if (thawPos == null) thawPos = living.position();
                continue;
            }

            // Hold completely motionless
            living.setDeltaMovement(Vec3.ZERO);
            living.fallDistance = 0;
            if (living instanceof Mob mob && !mob.isNoAi()) {
                mob.setNoAi(true);
            }
            if (living.position().distanceToSqr(entry.anchorPos) > 0.0025) {
                if (living instanceof ServerPlayer sp) {
                    sp.connection.teleport(entry.anchorPos.x, entry.anchorPos.y, entry.anchorPos.z, sp.getYRot(), sp.getXRot());
                } else {
                    living.setPos(entry.anchorPos.x, entry.anchorPos.y, entry.anchorPos.z);
                }
            }

            // Apply steady freeze drain
            double d = IceDomainSequence.drainPerTick(living.getMaxHealth(), living.getHealth(), entry.isPlayer, entry.ticksLeft);
            entry.drainAccum += d;
            if (entry.drainAccum >= 0.5 || entry.ticksLeft == 1) {
                float apply = (float) entry.drainAccum;
                entry.drainAccum -= apply;
                if (entry.isPlayer) {
                    float nextHp = Math.max(IceDomainSequence.PLAYER_FLOOR_HP, living.getHealth() - apply);
                    living.setHealth(nextHp);
                } else {
                    float nextHp = living.getHealth() - apply;
                    if (nextHp <= 0.05f || entry.ticksLeft == 1) {
                        BOOK.remove(id);
                        if (living instanceof Mob mob) mob.setNoAi(entry.prevNoAi);
                        IN_HURT.set(true);
                        try {
                            DamageSource src = world.damageSources().freeze();
                            SpellDamage.hurt(living, src, Math.max(living.getMaxHealth() * 2.0f, 1000.0f));
                            if (living.isAlive()) {
                                living.setHealth(0.0f);
                                living.die(src);
                            }
                        } finally {
                            IN_HURT.set(false);
                        }
                        thawedIds.add(living.getId());
                        if (thawPos == null) thawPos = living.position();
                        continue;
                    } else {
                        living.setHealth(nextHp);
                    }
                }
            }

            FreezeBook.Released rel = BOOK.tickDown(id);
            if (rel != null) {
                applyReleaseEffects(living, rel.prevNoAi(), entry.weakTicks);
                thawedIds.add(living.getId());
                if (thawPos == null) thawPos = living.position();
            }
        }
        if (!thawedIds.isEmpty() && thawPos != null) {
            int max = IceDomainPayload.MAX_IDS;
            for (int from = 0; from < thawedIds.size(); from += max) {
                int to = Math.min(thawedIds.size(), from + max);
                sendThaw(world, thawPos, thawedIds.subList(from, to).stream().mapToInt(Integer::intValue).toArray());
            }
        }
    }

    private static void applyReleaseEffects(LivingEntity living, boolean prevNoAi, int weakTicks) {
        if (living instanceof Mob mob) {
            mob.setNoAi(prevNoAi);
        }
        if (living.isAlive() && weakTicks > 0) {
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, weakTicks, 1));
            living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, weakTicks, 1));
        }
    }

    private static void endTask(Task task, boolean cancelled) {
        BOOK.onDomainEnd(task.caster.getUUID(), task.thawTicks);
        frost.thawAll(task.world, task.caster.getUUID(), BlockPos.containing(task.castSite), task.radiusBlocks);
        broadcast(task, cancelled ? IceDomainPayload.CANCEL : IceDomainPayload.END, task.castSite, new int[0]);
        // (checklist 6) and to the caster themself, wherever they are: dead and respawned far off or in another dimension, the broadcast
        // round the site misses them
        // and their client would keep the domain's night and clouds to its end
        // (a second copy near the site is harmless: the client ends a cast once)
        if (!task.caster.hasDisconnected() && task.caster.connection != null)
            selfSender.send(task.caster, new IceDomainPayload(cancelled ? IceDomainPayload.CANCEL : IceDomainPayload.END, task.caster.getId(),
                    task.started, task.castSite.x, task.castSite.y, task.castSite.z, new int[0]));
        if (!task.caster.hasDisconnected()) {
            // A server can set no cooldown at all: the closing still has to play out before the next domain (issue #12).
            SkillCooldowns.start(task.caster, GodWandItem.MODE_ICE_DOMAIN,
                    Math.max(IceDomainSequence.NIGHT_FADE_OUT, SpellCasts.cooldown(task.caster, SpellMove.TIME_DOME,
                            GodWandConfig.skillCooldownTicks(GodWandItem.MODE_ICE_DOMAIN, 1))));
        }
    }

    private static boolean invalid(Task task) {
        return !task.caster.isAlive() || task.caster.hasDisconnected() || task.caster.isSpectator()
                || task.caster.serverLevel() != task.world;
    }

    private static boolean holding(ServerPlayer player) {
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(stack) == GodWandItem.MODE_ICE_DOMAIN) {
                return true;
            }
        }
        return false;
    }

    private static void broadcastFrozen(Task task, List<Integer> ids) {
        if (ids.isEmpty()) return;
        int max = IceDomainPayload.MAX_IDS;
        for (int from = 0; from < ids.size(); from += max) {
            int to = Math.min(ids.size(), from + max);
            broadcast(task, IceDomainPayload.FREEZE, task.free ? task.caster.position() : task.castSite,
                    ids.subList(from, to).stream().mapToInt(Integer::intValue).toArray());
        }
    }

    private static void broadcast(Task task, int phase, Vec3 pos, int[] ids) {
        sender.send(task.world, pos, new IceDomainPayload(phase, task.caster.getId(), task.started, pos.x, pos.y, pos.z, ids));
    }

    private static void sendThaw(ServerLevel world, Vec3 pos, int[] ids) {
        sender.send(world, pos, new IceDomainPayload(IceDomainPayload.THAW, 0, world.getGameTime(), pos.x, pos.y, pos.z, ids));
    }
}
