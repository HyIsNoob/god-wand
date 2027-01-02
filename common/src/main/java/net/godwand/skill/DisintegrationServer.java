package net.godwand.skill;

import com.mojang.math.Transformation;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.DomainSkills;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.platform.Services;
import net.godwand.spatial.SpatialDisplacementManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display.BlockDisplay;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/**
 * Disintegration (Sacred Annihilation Magic):
 * First RMB enters ground aiming mode (modeled on {@link KiServer#landing}).
 * Second RMB locks the targeted ground spot, unfolds 7 stacked golden magic circles
 * above the target, and unleashes a vertical annihilation ray.
 */
public final class DisintegrationServer {
    public static final int MODE = GodWandItem.MODE_DISINTEGRATION;

    // Shared timeline locked to the actual RMS waveform peaks of disintegration.ogg (30.04s = 600t @ 20 TPS).
    public static final int INCANT_START = 0;
    public static final int INCANT_END = 30;       // 0.00-1.50s: "DISINTEGRATION!" voice call
    public static final int SEAL_START = 28;       // 1.40s: swells right into 1.50-2.50s impact burst (rms 0.49)
    public static final int SEAL_FULL = 50;
    public static final int CIRCLES_START = 50;    // 2.50-7.00s: sweeping circle build (swells at 5.5s & 6.5s)
    public static final int CIRCLES_FULL = 140;
    public static final int CHAINS_START = 140;    // 7.00-10.00s: quiet shimmer / chain bind lull
    public static final int CHAINS_FULL = 200;
    public static final int CONVERGE_START = 200;  // 10.00-11.50s: rising swell, blocks peel loose & lift
    public static final int BEAM_START = 230;      // 11.50s: PEAK RMS 0.547! MASSIVE BEAM IGNITION!
    public static final int BEAM_END = 410;        // 20.50s: roaring beam ends cleanly at audio drop
    public static final int AFTERSHOCK_TICK = 470; // 23.50s: secondary rumble peak (rms 0.376)
    public static final int FADE_START = 415;      // 20.75-30.00s: calm -> aftershock -> dissolving chime
    public static final int CAST_TICKS = 600;

    // 7 giant stacked rune-inscribed magic circles matching the Last Cloudia / Tensura references.
    public static final int LAYER_COUNT = 7;
    public static final double[] LAYER_HEIGHTS = {8, 22, 38, 56, 76, 98, 122};
    public static final double[] LAYER_SCALES  = {1.02, 1.18, 0.92, 1.30, 1.04, 1.42, 1.28};
    public static final double BEAM_TOP = 140.0;

    // Input bit constants (mirrors CrimsonNet.Input).
    private static final int KEY_USE = 1;
    private static final int KEY_SHIFT = 4;
    private static final int KEY_ABORT = 8;

    private static final double BROADCAST_RANGE_SQR = 256.0 * 256.0;
    private static final int CRATER_BLOCKS_PER_TICK = 1800;
    private static final int CLEAR_ABOVE_HEIGHT = 64;

    private static final Map<UUID, State> states = new HashMap<>();

    private enum Phase { AIM, CAST }

    // Larger, high-contrast ash/dust palette directly inspired by the dispersion reference image.
    private static final DustParticleOptions ASH_DARK = new DustParticleOptions(new Vector3f(0.14f, 0.11f, 0.09f), 1.85f);
    private static final DustParticleOptions ASH_MID  = new DustParticleOptions(new Vector3f(0.32f, 0.25f, 0.20f), 1.45f);
    private static final DustParticleOptions ASH_GOLD = new DustParticleOptions(new Vector3f(1.00f, 0.86f, 0.42f), 1.35f);
    // Kill trapped mobs AFTER the close-up dust-dispersion beat (315t = 4.25s into the beam).
    public static final int KILL_TICK = BEAM_START + 85;

    private static final class FloatingBlock {
        final BlockDisplay entity;
        final BlockState state;
        final Vec3 origin;
        final int delay;
        final int life;
        final double riseSpeed;
        final double spiralDir;
        final float spinSpeed;
        final double wobble;
        boolean done;

        FloatingBlock(BlockDisplay entity, BlockState state, Vec3 origin, Random rng) {
            this.entity = entity;
            this.state = state;
            this.origin = origin;
            this.delay = rng.nextInt(70);
            this.life = 85 + rng.nextInt(50);
            this.riseSpeed = 0.06 + rng.nextDouble() * 0.10;
            this.spiralDir = rng.nextBoolean() ? 1.0 : -1.0;
            this.spinSpeed = 0.025f + rng.nextFloat() * 0.045f;
            this.wobble = rng.nextDouble() * Math.PI * 2.0;
        }
    }

    private static final class State {
        final ServerPlayer p;
        final ServerLevel level;
        Phase phase;
        int startTick;
        int lastBits;
        boolean rmbReleased = true;
        Vec3 target = Vec3.ZERO;
        Vec3 casterStart = Vec3.ZERO;
        int radius = 18;
        int lastPacketTick = -1;
        int rate;
        final ArrayDeque<BlockPos> craterQueue = new ArrayDeque<>();
        final List<FloatingBlock> floating = new ArrayList<>();
        final Map<UUID, LivingEntity> heldMobs = new HashMap<>();
        boolean floatingSpawned;
        boolean craterBuilt;

        State(ServerPlayer p, Phase phase, int startTick) {
            this.p = p;
            this.level = (ServerLevel) p.level();
            this.phase = phase;
            this.startTick = startTick;
        }

        int now() { return (int) level.getGameTime(); }
        int age() { return now() - startTick; }

        void releaseHeldMobs() {
            for (LivingEntity mob : heldMobs.values()) {
                if (mob != null && mob.isAlive()) {
                    mob.setNoGravity(false);
                }
            }
            heldMobs.clear();
        }

        void discardAllFloating() {
            releaseHeldMobs();
            for (FloatingBlock fb : floating) {
                SpatialDisplacementManager.discardVisualDisplay(fb.entity);
            }
            floating.clear();
        }
    }

    private DisintegrationServer() {}

    public static boolean equipped(Player p) {
        if (p == null) return false;
        var item = p.getMainHandItem();
        return item.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(item) == MODE;
    }

    public static boolean invulnerable(ServerPlayer p) {
        var s = states.get(p.getUUID());
        return s != null && s.p == p && s.level == p.level()
                && s.phase == Phase.CAST && s.age() < BEAM_END;
    }

    public static boolean aiming(ServerPlayer p) {
        var s = states.get(p.getUUID());
        return s != null && s.p == p && s.level == p.level() && s.phase == Phase.AIM;
    }

    public static boolean input(ServerPlayer p, int bits) {
        var existing = states.get(p.getUUID());
        boolean mine = equipped(p) || (existing != null && existing.p == p);
        if (!mine) return false;
        if (!equipped(p)) {
            if (existing != null && existing.phase == Phase.AIM) cancel(existing);
            return false;
        }

        if (bits == KEY_ABORT) {
            if (existing != null && existing.phase == Phase.AIM) cancel(existing);
            return true;
        }
        if (bits < 0 || bits > 7) return true;
        if (!SkillAccess.request(p, MODE)) return true;

        String dimId = p.level().dimension().location().toString();
        if (GodWandConfig.SERVER.isDimensionBlacklisted(dimId)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.godwand.dimension_blocked"), true);
            return true;
        }

        int now = (int) p.level().getGameTime();
        var s = existing;
        if (s != null && s.phase == Phase.CAST) return true; // ignore input while casting

        if (s != null) {
            if (now != s.lastPacketTick) { s.lastPacketTick = now; s.rate = 0; }
            if (++s.rate > 8) return true;
        }

        boolean useDown = (bits & KEY_USE) != 0;
        boolean shiftDown = (bits & KEY_SHIFT) != 0;
        boolean useEdge = useDown && (s == null ? true : s.rmbReleased);

        if (s == null) {
            if (useEdge) {
                if (!SkillCooldowns.ready(p, MODE)) return true;
                s = new State(p, Phase.AIM, now);
                s.lastBits = bits;
                s.rmbReleased = false;
                s.radius = GodWandConfig.SERVER.disintegrationRadius;
                s.target = targetGround(p, p.getEyePosition(), p.getLookAngle());
                s.casterStart = p.position();
                states.put(p.getUUID(), s);
                broadcast(s, new Fx(Kind.DISINTEGRATION_AIM, p.getId(), s.target, p.getLookAngle(),
                        p.getYRot(), s.radius, GodWandConfig.SERVER.disintegrationRange, 0, 0));
            }
            return true;
        }

        // In AIM phase:
        if (!useDown) s.rmbReleased = true;
        if (shiftDown) {
            cancel(s);
            return true;
        }
        if (useEdge) {
            if (!SkillCooldowns.ready(p, MODE)) {
                cancel(s);
                return true;
            }
            Vec3 locked = targetGround(p, p.getEyePosition(), p.getLookAngle());
            s.phase = Phase.CAST;
            s.startTick = now;
            s.target = locked;
            s.casterStart = p.position();
            s.radius = GodWandConfig.SERVER.disintegrationRadius;
            s.rmbReleased = false;
            SkillAccess.cast(p, MODE);
            SkillCooldowns.start(p, MODE, GodWandConfig.cooldownTicks(GodWandConfig.SERVER.disintegrationCooldownTicks));
            broadcast(s, new Fx(Kind.DISINTEGRATION_CAST, p.getId(), s.target, s.casterStart,
                    p.getYRot(), s.radius, CAST_TICKS, 0, CAST_TICKS));
            playSound(s.level, s.target, SoundEvents.BEACON_ACTIVATE, 2.0f, 0.7f);
            playSound(s.level, s.casterStart, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.65f);
        }
        s.lastBits = bits;
        return true;
    }

    private static void cancel(State s) {
        s.discardAllFloating();
        states.remove(s.p.getUUID());
        broadcast(s, new Fx(Kind.DISINTEGRATION_CANCEL, s.p.getId(), s.target, Vec3.ZERO, 0f, 0f, 0, 0, 0));
    }

    public static void logout(ServerPlayer p) {
        var s = states.remove(p.getUUID());
        if (s != null) {
            s.discardAllFloating();
            broadcast(s, new Fx(Kind.DISINTEGRATION_CANCEL, p.getId(), s.target, Vec3.ZERO, 0f, 0f, 0, 0, 0));
        }
    }

    public static void stopped() {
        for (State s : states.values()) s.discardAllFloating();
        states.clear();
    }

    public static void tick(MinecraftServer server) {
        if (states.isEmpty()) return;
        var it = states.entrySet().iterator();
        while (it.hasNext()) {
            var s = it.next().getValue();
            if (s.p.hasDisconnected() || !s.p.isAlive() || s.p.level() != s.level) {
                s.discardAllFloating();
                broadcast(s, new Fx(Kind.DISINTEGRATION_CANCEL, s.p.getId(), s.target, Vec3.ZERO, 0f, 0f, 0, 0, 0));
                it.remove();
                continue;
            }
            if (s.phase == Phase.AIM) {
                if (!equipped(s.p) || !SkillAccess.allows(s.p, MODE)) {
                    broadcast(s, new Fx(Kind.DISINTEGRATION_CANCEL, s.p.getId(), s.target, Vec3.ZERO, 0f, 0f, 0, 0, 0));
                    it.remove();
                }
                continue;
            }
            int age = s.age();
            if (age == BEAM_START) {
                playSound(s.level, s.target, SoundEvents.LIGHTNING_BOLT_THUNDER, 3.0f, 0.55f);
                playSound(s.level, s.target, SoundEvents.GENERIC_EXPLODE.value(), 3.2f, 0.5f);
            }

            // From the instant the circle is selected (age >= 0), NO mob can walk outside it.
            // At CHAINS_START they lift/freeze suspended so they never fall down the crater while shattering.
            if (age < KILL_TICK) {
                double r = s.radius;
                double maxR = Math.max(1.0, r - 0.6);
                double rSqr = r * r;
                AABB trap = new AABB(s.target.x - r, s.target.y - 12, s.target.z - r,
                        s.target.x + r, s.target.y + BEAM_TOP, s.target.z + r);
                boolean chaining = age >= CHAINS_START;
                boolean dissolving = age >= BEAM_START;
                for (LivingEntity mob : s.level.getEntitiesOfClass(LivingEntity.class, trap,
                        e -> e.isAlive() && !e.isSpectator() && e != s.p && SpellDamage.affects(e, s.p))) {
                    double dx = mob.getX() - s.target.x, dz = mob.getZ() - s.target.z;
                    if (dx * dx + dz * dz > rSqr) continue;
                    s.heldMobs.putIfAbsent(mob.getUUID(), mob);
                }
                for (LivingEntity mob : s.heldMobs.values()) {
                    if (mob == null || !mob.isAlive() || mob.level() != s.level) continue;
                    double dx = mob.getX() - s.target.x, dz = mob.getZ() - s.target.z;
                    double horiz = Math.sqrt(dx * dx + dz * dz);
                    if (horiz > maxR) {
                        double scale = maxR / horiz;
                        mob.setPos(s.target.x + dx * scale, mob.getY(), s.target.z + dz * scale);
                        Vec3 v = mob.getDeltaMovement();
                        mob.setDeltaMovement(0, v.y, 0);
                        mob.hurtMarked = true;
                    }
                    if (chaining) {
                        mob.setNoGravity(true);
                        mob.setDeltaMovement(0, dissolving ? 0.015 : 0.0, 0);
                        mob.hurtMarked = true;
                        mob.fallDistance = 0;
                    }
                    if (age % 10 == 0) {
                        mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                                net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 16, 9, false, false, false));
                    }
                    if (dissolving && age % 2 == 0) {
                        double dk = Math.min(1.0, (age - BEAM_START) / (double) (KILL_TICK - BEAM_START));
                        double my = mob.getY() + mob.getBbHeight() * (0.15 + 0.80 * dk);
                        double spread = mob.getBbWidth() * (0.30 + dk * 0.55);
                        s.level.sendParticles(ParticleTypes.END_ROD, mob.getX() + dk * 0.25, my, mob.getZ(), 2, spread, 0.28, spread, 0.06);
                        s.level.sendParticles(ASH_GOLD, mob.getX() + dk * 0.40, my + 0.1, mob.getZ(), 3, spread, 0.30, spread, 0.05);
                    }
                }
            }
            if (age == KILL_TICK) {
                s.releaseHeldMobs();
            }

            // Spawn REAL textured BlockDisplay clones (Earth Drill style) that lift slowly & dissolve!
            if (age >= CONVERGE_START && !s.floatingSpawned) {
                s.floatingSpawned = true;
                spawnFloatingBlocks(s);
            }
            if (!s.floating.isEmpty()) {
                tickFloatingBlocks(s, age);
            }

            // Lethal damage fires ONLY at KILL_TICK (after close-up dust dispersion) and pulses through BEAM_END.
            if (age >= KILL_TICK && age <= BEAM_END) {
                if ((age - KILL_TICK) % 4 == 0) {
                    applyDamage(s, age == KILL_TICK);
                }
            }
            if (age >= BEAM_START && age <= BEAM_END && !s.craterBuilt && canBreakTerrain()) {
                s.craterBuilt = true;
                buildCraterQueue(s);
            }
            if (s.craterBuilt && !s.craterQueue.isEmpty()) {
                carveCraterStep(s);
            }

            if (age >= CAST_TICKS && s.craterQueue.isEmpty() && s.floating.isEmpty()) {
                it.remove();
            }
        }
    }

    /** Spawns up to 110 real Minecraft BlockDisplay entities of the actual surface blocks (Earth Drill pattern). */
    private static void spawnFloatingBlocks(State s) {
        Random rng = new Random(s.level.getRandom().nextLong());
        BlockPos center = BlockPos.containing(s.target);
        int maxBlocks = 110;
        double r = s.radius;
        boolean breakReal = canBreakTerrain();
        Set<Long> used = new HashSet<>();

        for (int tries = 0; tries < 520 && s.floating.size() < maxBlocks; tries++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(rng.nextDouble()) * r;
            int x = Mth.floor(s.target.x + Math.cos(ang) * dist);
            int z = Mth.floor(s.target.z + Math.sin(ang) * dist);
            int startY = Mth.floor(s.target.y) + 8;
            for (int y = startY; y >= Math.max(s.level.getMinBuildHeight() + 1, Mth.floor(s.target.y) - 10); y--) {
                BlockPos bp = new BlockPos(x, y, z);
                if (!used.add(bp.asLong())) break;
                if (!s.level.hasChunkAt(bp)) break;
                BlockState state = s.level.getBlockState(bp);
                if (state.isAir() || !state.getFluidState().isEmpty()) continue;
                if (state.is(Blocks.BEDROCK) && !GodWandConfig.SERVER.blockDominionAllowUnbreakable) break;
                if (state.getDestroySpeed(s.level, bp) < 0 && !GodWandConfig.SERVER.blockDominionAllowUnbreakable) break;
                if (DomainSkills.breakCheck != null && !DomainSkills.breakCheck.allow(s.level, bp, state, s.p)) break;

                BlockDisplay display = SpatialDisplacementManager.spawnVisualDisplay(s.level, bp, state, center);
                s.floating.add(new FloatingBlock(display, state, new Vec3(bp.getX(), bp.getY(), bp.getZ()), rng));
                if (breakReal) {
                    s.level.setBlock(bp, Blocks.AIR.defaultBlockState(), 18);
                }
                break;
            }
        }
    }

    /** Slowly lifts, spirals, tumbles, shrinks & dissolves each real BlockDisplay into glowing dust particles. */
    private static void tickFloatingBlocks(State s, int age) {
        var it = s.floating.iterator();
        while (it.hasNext()) {
            FloatingBlock fb = it.next();
            int bt = age - (CONVERGE_START + fb.delay);
            if (bt < 0) continue;
            if (bt >= fb.life || fb.entity.isRemoved()) {
                SpatialDisplacementManager.discardVisualDisplay(fb.entity);
                it.remove();
                continue;
            }
            double k = bt / (double) fb.life;
            // Smooth slow lift & gentle inward spiral toward the beam axis
            double lift = bt * fb.riseSpeed + Math.sin(bt * 0.08 + fb.wobble) * 0.35;
            double relX = (fb.origin.x + 0.5) - s.target.x;
            double relZ = (fb.origin.z + 0.5) - s.target.z;
            double ang = bt * 0.014 * fb.spiralDir;
            double pull = 1.0 - k * 0.38;
            double dx = (relX * Math.cos(ang) - relZ * Math.sin(ang)) * pull - relX;
            double dz = (relX * Math.sin(ang) + relZ * Math.cos(ang)) * pull - relZ;

            // Keep lifted blocks full size while ShatterConsumer breaks them tile-by-tile on the client!
            float scale = 1.0f;
            Quaternionf rot = new Quaternionf()
                    .rotateY(bt * fb.spinSpeed)
                    .rotateX(bt * fb.spinSpeed * 0.65f)
                    .rotateZ(bt * fb.spinSpeed * 0.35f);
            Vector3f shift = new Vector3f((float) dx, (float) lift, (float) dz);

            fb.entity.setTransformationInterpolationDelay(0);
            fb.entity.setTransformationInterpolationDuration(3);
            fb.entity.setTransformation(new Transformation(shift, rot, new Vector3f(scale, scale, scale), null));

            // Light golden/white spark accents — real block breakup runs via UV-mapped ShatterConsumer on client.
            if (k > 0.20 && bt % 4 == 0) {
                double px = fb.origin.x + 0.5 + dx;
                double py = fb.origin.y + 0.5 + lift;
                double pz = fb.origin.z + 0.5 + dz;
                double sp = 0.20 + k * 0.45;
                s.level.sendParticles(ASH_GOLD, px + k * 0.35, py + 0.10, pz, 1, sp * 0.55, 0.22, sp * 0.55, 0.04);
                if (k > 0.45) {
                    s.level.sendParticles(ParticleTypes.END_ROD, px + k * 0.28, py + 0.14, pz, 1, sp * 0.45, 0.22, sp * 0.45, 0.05);
                }
            }
        }
    }

    private static double smooth(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3.0 - 2.0 * x);
    }

    private static boolean canBreakTerrain() {
        var cfg = GodWandConfig.SERVER;
        return cfg.terrain(cfg.disintegrationTerrain);
    }

    private static void applyDamage(State s, boolean initialBurst) {
        double r = s.radius;
        AABB box = new AABB(
                s.target.x - r, s.level.getMinBuildHeight(), s.target.z - r,
                s.target.x + r, s.target.y + BEAM_TOP, s.target.z + r);
        float base = GodWandConfig.SERVER.disintegrationDamage * GodWandConfig.SERVER.damageMultiplier;
        float dmg = initialBurst ? base : base * 0.5f;
        var source = s.level.damageSources().playerAttack(s.p);
        double rSqr = r * r;
        for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, box,
                ent -> ent.isAlive() && !ent.isSpectator() && SpellDamage.affects(ent, s.p))) {
            double dx = e.getX() - s.target.x;
            double dz = e.getZ() - s.target.z;
            if (dx * dx + dz * dz > rSqr) continue;
            SpellDamage.hurt(e, source, dmg);
            // Disintegrated mobs vanish cleanly into particles instead of turning red & tipping over sideways!
            if (!(e instanceof Player) && e.isDeadOrDying()) {
                e.discard();
                continue;
            }
            e.setDeltaMovement(0, Math.min(e.getDeltaMovement().y, -0.5), 0);
            e.hurtMarked = true;
        }
    }

    /** Clean vertical cylinder cut straight down to bedrock, evaporating all blocks, water, and lava. */
    private static void buildCraterQueue(State s) {
        int r = s.radius;
        int rSqr = r * r;
        int cx = Mth.floor(s.target.x);
        int cy = Mth.floor(s.target.y);
        int cz = Mth.floor(s.target.z);
        int topY = Math.min(s.level.getMaxBuildHeight() - 1, cy + CLEAR_ABOVE_HEIGHT);
        int bottomY = s.level.getMinBuildHeight() + 1;
        // Order top-down in rings so the beam visibly vaporizes the cylinder cleanly down to bedrock.
        List<int[]> cols = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 <= rSqr) cols.add(new int[]{dx, dz, d2});
            }
        }
        cols.sort(Comparator.comparingInt(a -> a[2]));
        for (int y = topY; y >= bottomY; y--) {
            for (int[] c : cols) {
                s.craterQueue.add(new BlockPos(cx + c[0], y, cz + c[1]));
            }
        }
    }

    private static void carveCraterStep(State s) {
        int processed = 0;
        while (!s.craterQueue.isEmpty() && processed < CRATER_BLOCKS_PER_TICK) {
            BlockPos pos = s.craterQueue.poll();
            if (!s.level.hasChunkAt(pos)) continue;
            BlockState state = s.level.getBlockState(pos);
            if (state.isAir() && state.getFluidState().isEmpty()) continue;
            if (state.is(Blocks.BEDROCK) && !GodWandConfig.SERVER.blockDominionAllowUnbreakable) continue;
            if (state.getDestroySpeed(s.level, pos) < 0 && !GodWandConfig.SERVER.blockDominionAllowUnbreakable) continue;
            if (DomainSkills.breakCheck != null && !DomainSkills.breakCheck.allow(s.level, pos, state, s.p)) continue;
            // Flag 2|16 skips neighbor shape drops/updates during massive vaporization; fluids are erased cleanly.
            s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
            processed++;
        }
    }

    /**
     * Same ground-targeting search on both client and server (modeled on {@link KiServer#landing}).
     * Raycasts up to {@code disintegrationRange} blocks within loaded chunks.
     * Snaps to solid block hits, directly underneath aimed entities, or drops vertically to ground.
     */
    public static Vec3 targetGround(Player p, Vec3 eye, Vec3 look) {
        Level level = p.level();
        double range = loaded(level, eye, look, GodWandConfig.SERVER.disintegrationRange);
        Vec3 far = eye.add(look.scale(range));
        var block = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        boolean solid = block.getType() == HitResult.Type.BLOCK;
        Vec3 reach = solid ? block.getLocation() : far;

        var entityHit = ProjectileUtil.getEntityHitResult(p, eye, reach, new AABB(eye, reach).inflate(2.5),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != p, range * range);
        if (entityHit != null) {
            Vec3 under = dropToGround(level, p, entityHit.getEntity().position(), 96.0);
            if (under != null) return under;
        }

        if (solid) {
            // If hitting the side of a wall, check slightly above or directly below to sit neatly on the surface.
            Vec3 spot = reach.add(look.scale(0.05));
            Vec3 down = dropToGround(level, p, spot.add(0, 1.5, 0), 12.0);
            return down != null ? down : block.getLocation();
        }

        Vec3 down = dropToGround(level, p, reach, 96.0);
        return down != null ? down : reach;
    }

    private static Vec3 dropToGround(Level level, Player p, Vec3 from, double maxDrop) {
        if (!level.hasChunkAt(BlockPos.containing(from))) return null;
        Vec3 bottom = new Vec3(from.x, Math.max(level.getMinBuildHeight(), from.y - maxDrop), from.z);
        var hit = level.clip(new ClipContext(from, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
    }

    /** Furthest point along eye -> look that stays inside loaded chunks. */
    private static double loaded(Level level, Vec3 eye, Vec3 look, double maxRange) {
        double step = 8.0;
        for (double d = step; d <= maxRange; d += step) {
            if (!level.hasChunkAt(BlockPos.containing(eye.add(look.scale(d))))) {
                return Math.max(step, d - step);
            }
        }
        return maxRange;
    }

    private static void broadcast(State s, Fx fx) {
        for (ServerPlayer viewer : s.level.players()) {
            if (viewer == s.p
                    || viewer.distanceToSqr(s.target) <= BROADCAST_RANGE_SQR
                    || viewer.distanceToSqr(s.casterStart) <= BROADCAST_RANGE_SQR) {
                Services.NETWORK.sendToPlayer(viewer, fx);
            }
        }
    }

    private static void playSound(ServerLevel level, Vec3 pos, net.minecraft.sounds.SoundEvent sound, float vol, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, vol, pitch);
    }
}
