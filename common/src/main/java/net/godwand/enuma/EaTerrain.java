package net.godwand.enuma;

import net.godwand.config.GodWandConfig;
import net.godwand.spatial.SpatialDisplacementManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/** Server-thread only. There is no worker, scheduled explosion or saved excavation. */
public final class EaTerrain {
    @FunctionalInterface public interface BreakHook {
        boolean allows(ServerLevel level, ServerPlayer owner, BlockPos pos, BlockState state);
    }

    private static BreakHook protection;
    public static void setBreakHook(BreakHook hook) { protection = hook; }

    private static final TagKey<Block> PROTECTED = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("godwand","enuma_protected"));
    private static final TagKey<Block> CRIMSON = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("godwand","crimson_protected"));

    private static final int PROBES = 131_072;
    private static final long NANOS = 11_000_000L;
    private static final Map<ServerLevel, Pool> POOLS = new WeakHashMap<>();

    private static final class Pool {
        long tick = Long.MIN_VALUE, spent, lastStart;
        int capacity = 4096;
        int probes, writes;
        void begin(long now) {
            if (now == tick) return;
            // Smooth write bursts that fan out into lighting and chunk rebuilds.
            // Recover gradually after a slow tick, never exceeding the configured limit.
            long start = System.nanoTime();
            if (now != tick + 1) capacity = 4096;
            else if (start-lastStart > 65_000_000L) capacity = Math.max(1536,capacity*3/4);
            else capacity = Math.min(5120,capacity+128);
            lastStart = start;
            tick = now;
            spent = probes = writes = 0;
        }
    }

    private EaTerrainPlan plan;
    private boolean stopped;
    private long unloaded, denied;

    public record Stats(long probes, long written, long unloaded, long denied, int pendingSlices) {}
    public Stats stats() {
        return plan == null ? new Stats(0,0,0,0,0)
                : new Stats(plan.probes(),plan.written(),unloaded,denied,plan.pending());
    }

    private static boolean enabled(ServerLevel level, ServerPlayer owner) {
        var cfg = GodWandConfig.SERVER;
        return cfg.terrain(cfg.enumaTerrain) && cfg.enumaTerrainBudget > 0
                && owner.isAlive() && owner.level() == level && owner.mayBuild() && !owner.isSpectator();
    }

    public void tick(ServerLevel level, ServerPlayer owner, EaGeometry geo, int age, boolean allowed) {
        tick(level, owner, geo, age, allowed, 1);
    }

    public void tick(ServerLevel level, ServerPlayer owner, EaGeometry geo, int age, boolean allowed, int concurrent) {
        if (stopped) return;
        if (!allowed || protection == null || age >= EaClock.COLLAPSE || !enabled(level,owner)) {
            stopped = true;
            if (plan != null) plan.tick(age,false,0,0,0,null);
            return;
        }
        if (age < 4) return;
        long start = System.nanoTime();
        var pool = POOLS.computeIfAbsent(level, key -> new Pool());
        pool.begin(level.getGameTime());
        int casts = Math.max(1,concurrent);
        int budget = Math.min(pool.capacity, GodWandConfig.SERVER.enumaTerrainBudget);
        int writes = Math.min(budget - pool.writes, Math.max(1,budget/casts));
        int checks = Math.min(PROBES - pool.probes, PROBES/casts);
        long deadline = start + Math.min(NANOS - pool.spent, NANOS/casts);
        if (plan == null) plan = new EaTerrainPlan(geo.terrainEnvelope(),true);
        var brush = new Brush(level,owner,geo.origin(),protection);
        long p = plan.probes(), w = plan.written();
        plan.tick(age,true,checks,writes,deadline,brush);
        if (brush.cancelled) {
            stopped = true;
            plan.tick(age,false,0,0,0,null);
        }
        pool.probes += (int)(plan.probes()-p);
        pool.writes += (int)(plan.written()-w);
        unloaded += brush.unloaded;
        denied += brush.denied;
        pool.spent += System.nanoTime() - start;
    }

    /** Only live for the current tick. Never retain chunks across yields or claim callbacks. */
    static final class Brush implements EaTerrainPlan.Visitor {
        private final ServerLevel level;
        private final ServerPlayer owner;
        private final Vec3 origin;
        private final BreakHook hook;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private boolean cancelled;
        private int dust, successes, unloaded, denied;

        Brush(ServerLevel level, ServerPlayer owner, Vec3 origin, BreakHook hook) {
            this.level = level;
            this.owner = owner;
            this.origin = origin;
            this.hook = hook;
        }

        @Override public boolean carve(int x, int y, int z) {
            if (cancelled) return false;
            cursor.set(x,y,z);
            if (level.isOutsideBuildHeight(cursor) || landing(x,y,z,origin) || landing(x,y,z,owner.position())) return false;
            var source = level.getChunkSource();
            var chunk = source.getChunkNow(x >> 4, z >> 4);
            if (chunk == null) {
                unloaded++;
                return false;
            }
            var state = chunk.getBlockState(cursor);
            if (state.isAir()) return false;
            BlockPos pos = cursor.immutable();
            if (!material(state) || !permitted(pos,state)
                    || !approved(pos,state)
                    || source.getChunkNow(x >> 4,z >> 4) != chunk || chunk.getBlockState(pos) != state
                    || !permitted(pos,state)) {
                denied++;
                return false;
            }
            // As with Atomic, publish lighting + chunk changes without a recursive neighbour
            // cascade into adjacent unloaded chunks or unsupported protected attachments.
            int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
            if (!level.setBlock(pos,Blocks.AIR.defaultBlockState(),flags)) return false;
            if (state.getFluidState().isEmpty() && dust < 3 && successes++ % 127 == 0) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,state),
                        x+.5,y+.5,z+.5,6,.34,.3,.34,.12);
                dust++;
            }
            return true;
        }

        private boolean approved(BlockPos pos, BlockState state) {
            boolean result = (!net.godwand.neoforge.voidsky.VoidDomain.present()
                    || !net.godwand.neoforge.voidsky.VoidDomain.blocked(owner,Vec3.atCenterOf(pos)))
                    && hook.allows(level,owner,pos,state);
            // A break callback may reload the server configuration or disconnect the caster.
            cancelled = !enabled(level,owner);
            return result && !cancelled;
        }

        private boolean permitted(BlockPos pos, BlockState state) {
            return enabled(level,owner) && level.getWorldBorder().isWithinBounds(pos)
                    && level.mayInteract(owner,pos) && SpatialDisplacementManager.canDisplace(level,pos,state);
        }

        private static boolean landing(int x, int y, int z, Vec3 at) {
            return Math.abs(x+.5-at.x) <= 1.75 && Math.abs(z+.5-at.z) <= 1.75
                    && y >= at.y-10 && y <= at.y+2;
        }

        private static boolean material(BlockState s) {
            // Only standalone vanilla fluid blocks. Never erase waterlogged
            // structures or mod fluids just because they contain water.
            if (!s.getFluidState().isEmpty() && !s.is(Blocks.WATER) && !s.is(Blocks.LAVA)) return false;
            return !s.hasBlockEntity() && !s.is(PROTECTED) && !s.is(CRIMSON)
                    && !s.is(BlockTags.PORTALS) && !s.is(Blocks.NETHER_PORTAL) && !s.is(Blocks.END_PORTAL)
                    && !s.is(Blocks.END_PORTAL_FRAME) && !s.is(Blocks.OBSIDIAN) && !s.is(Blocks.DRAGON_EGG)
                    && !s.is(Blocks.BEDROCK) && !s.is(Blocks.BARRIER) && !s.is(Blocks.STRUCTURE_VOID)
                    && !s.is(Blocks.PISTON) && !s.is(Blocks.PISTON_HEAD) && !s.is(Blocks.STICKY_PISTON)
                    && !s.is(Blocks.MOVING_PISTON) && !s.is(Blocks.TNT);
        }
    }
}
