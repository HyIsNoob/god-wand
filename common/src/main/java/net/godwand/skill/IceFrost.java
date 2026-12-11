package net.godwand.skill;

import net.godwand.GodWandMod;
import net.godwand.config.GodWandConfig;
import net.godwand.spatial.SpatialDisplacementManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/**
 * Server terrain engine for Ice Domain: thick temporary snow layers into air/replaceable plants,
 * 3-deep frozen water, persistent crash-safe restoration journal, gradual glittering thaw,
 * and optional permanent crystal clusters at the cast site.
 */
public final class IceFrost {
    private IceFrost() {}

    public static final int BUDGET_PER_TICK = 1500;
    private static final int EFFECTIVE_BUDGET = 500;
    private static final long TICK_DEADLINE_NS = 6_000_000L;
    public static final int WATER_FREEZE_DEPTH = 3;
    public static final int SNOW_LAYERS = 4;
    static final int THAW_LAG = 8;
    private static final UUID DEFAULT_CASTER = new UUID(0L, 0L);
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    // ---- Pure testable data types & planners ----

    enum Kind { AIR, REPLACEABLE, SOLID, WATER, LAVA, BLOCK_ENTITY, PROTECTED }
    enum Placement { SNOW_4, ICE }
    record Cell(int y, Kind kind, Object state) {}
    record BlockEdit(BlockPos pos, Placement placement) {}
    record ClusterSpec(BlockPos base, int height, double leanX, double leanZ) {}

    /**
     * Plans temporary frost placements for one vertical column (cells ordered bottom-to-top).
     * Never replaces a solid block, block entity, lava, or protected block.
     */
    static List<BlockEdit> planColumn(int x, int z, List<Cell> ascendingCells) {
        if (ascendingCells == null || ascendingCells.isEmpty()) return List.of();
        int top = ascendingCells.size() - 1;
        // Scan down from top through air and replaceable plants to find the supporting block.
        int supportIdx = top;
        while (supportIdx >= 0 && (ascendingCells.get(supportIdx).kind() == Kind.AIR
                || ascendingCells.get(supportIdx).kind() == Kind.REPLACEABLE)) {
            supportIdx--;
        }
        if (supportIdx < 0) return List.of();
        Cell support = ascendingCells.get(supportIdx);
        return switch (support.kind()) {
            case LAVA, BLOCK_ENTITY, PROTECTED -> List.of();
            case WATER -> {
                List<BlockEdit> out = new ArrayList<>(WATER_FREEZE_DEPTH);
                for (int d = 0; d < WATER_FREEZE_DEPTH && supportIdx - d >= 0; d++) {
                    Cell c = ascendingCells.get(supportIdx - d);
                    if (c.kind() != Kind.WATER) break;
                    out.add(new BlockEdit(new BlockPos(x, c.y(), z), Placement.ICE));
                }
                yield out;
            }
            case SOLID -> {
                int aboveIdx = supportIdx + 1;
                if (aboveIdx >= ascendingCells.size()) yield List.of();
                Cell above = ascendingCells.get(aboveIdx);
                if (above.kind() == Kind.AIR || above.kind() == Kind.REPLACEABLE) {
                    yield List.of(new BlockEdit(new BlockPos(x, above.y(), z), Placement.SNOW_4));
                }
                yield List.of();
            }
            default -> List.of();
        };
    }

    /** Shared multi-caster journal: records a position's original state once and releases it only when no caster still owns it. */
    static final class Journal<S> {
        private final Map<Long, S> originals = new LinkedHashMap<>();
        private final Map<Long, Set<UUID>> owners = new LinkedHashMap<>();

        boolean record(long posLong, S original, UUID casterId) {
            owners.computeIfAbsent(posLong, k -> new LinkedHashSet<>()).add(casterId);
            if (originals.containsKey(posLong)) return false;
            originals.put(posLong, original);
            return true;
        }

        S original(long posLong) { return originals.get(posLong); }
        boolean contains(long posLong) { return originals.containsKey(posLong); }
        int size() { return originals.size(); }

        Map<Long, S> releaseAll(UUID casterId) {
            Map<Long, S> released = new LinkedHashMap<>();
            for (var it = owners.entrySet().iterator(); it.hasNext();) {
                var e = it.next();
                if (!e.getValue().remove(casterId)) continue;
                if (e.getValue().isEmpty()) {
                    it.remove();
                    S orig = originals.remove(e.getKey());
                    if (orig != null) released.put(e.getKey(), orig);
                }
            }
            return released;
        }

        Map<Long, S> drainAll() {
            Map<Long, S> out = new LinkedHashMap<>(originals);
            originals.clear();
            owners.clear();
            return out;
        }
    }

    /** Plans permanent ice spire clusters at the cast site: 8..20 blocks tall, distance (3, 24], none when terrain damage is off. */
    static List<ClusterSpec> planClusters(BlockPos castSite, int count, boolean terrainAllowed, long seed) {
        if (!terrainAllowed || count <= 0 || castSite == null) return List.of();
        Random rng = new Random(seed * 0x9E3779B97F4A7C15L ^ castSite.asLong());
        List<ClusterSpec> out = new ArrayList<>(count);
        double baseAngle = rng.nextDouble() * Math.PI * 2.0;
        for (int i = 0; i < count; i++) {
            double angle = baseAngle + i * (Math.PI * 2.0 / count) + (rng.nextDouble() - 0.5) * 0.45;
            double dist = 6.5 + rng.nextDouble() * 16.5; // strictly within (3, 24]
            int bx = castSite.getX() + (int) Math.round(Math.cos(angle) * dist);
            int bz = castSite.getZ() + (int) Math.round(Math.sin(angle) * dist);
            int height = 8 + rng.nextInt(13); // 8..20 inclusive
            double leanMag = 0.12 + rng.nextDouble() * 0.22;
            double leanX = Math.cos(angle) * leanMag;
            double leanZ = Math.sin(angle) * leanMag;
            out.add(new ClusterSpec(new BlockPos(bx, castSite.getY(), bz), height, leanX, leanZ));
        }
        return out;
    }

    // ---- World-side runtime state ----

    private static final class WorldFrost {
        final Journal<BlockState> journal = new Journal<>();
        /** Positions queued for gradual glittering thaw (posLong -> original BlockState). */
        final LinkedHashMap<Long, BlockState> thawQueue = new LinkedHashMap<>();
        /** Per-caster columns already frosted (packed (x << 32) | (z & 0xFFFFFFFFL)) to avoid re-scanning unchanged columns every tick. */
        final Map<UUID, Set<Long>> frostedColumns = new HashMap<>();
        /** Per caster: every square ring below this one is fully frosted, so the scan starts here. */
        final Map<UUID, Integer> ringFloor = new HashMap<>();
        /** Domains thawing from the rim inward. */
        final List<ThawJob> jobs = new ArrayList<>();
    }

    /** One ended domain thawing: positions sorted far to near, restored once the shrinking thaw front passes them. */
    static final class ThawJob {
        final int cx, cz;
        final double radius;
        final long start;
        long[] order;
        int next;
        /** Positions whose chunk was not loaded as the front passed: tried again every {@link #RETRY} ticks. */
        final java.util.ArrayList<Long> later = new java.util.ArrayList<>();
        long retryAt;
        static final int RETRY = 100;

        ThawJob(int cx, int cz, double radius, long start, Collection<Long> positions) {
            this.cx = cx; this.cz = cz; this.radius = radius; this.start = start;
            this.order = positions.stream().sorted(Comparator.comparingDouble((Long p) -> -dist(p, cx, cz)))
                    .mapToLong(Long::longValue).toArray();
        }

        static double dist(long posLong, int cx, int cz) {
            return Math.hypot(BlockPos.getX(posLong) - cx, BlockPos.getZ(posLong) - cz);
        }
    }

    private static final Map<ServerLevel, WorldFrost> WORLDS = new IdentityHashMap<>();
    private static long budgetTick = Long.MIN_VALUE;
    private static int budgetLeft;

    private static WorldFrost worldFrost(ServerLevel level) {
        return WORLDS.computeIfAbsent(level, w -> new WorldFrost());
    }

    private static int budget(ServerLevel level) {
        long now = level.getGameTime();
        if (now != budgetTick) {
            budgetTick = now;
            budgetLeft = EFFECTIVE_BUDGET;
        }
        return budgetLeft;
    }

    private static long colKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    // ---- Public world API ----

    public static void reach(ServerLevel level, BlockPos centre, int radiusBlocks, double age) {
        reach(level, centre, radiusBlocks, age, DEFAULT_CASTER);
    }

    public static void reach(ServerLevel level, BlockPos centre, int radiusBlocks, double age, UUID casterId) {
        if (level == null || centre == null || radiusBlocks <= 0) return;
        int avail = budget(level);
        if (avail <= 0) return;

        double waveR = age < IceDomainSequence.WAVE_END
                ? Math.floor(IceDomainSequence.waveRadius(age, radiusBlocks) / 4.0) * 4.0
                : radiusBlocks;
        if (waveR < 0.5) return;

        WorldFrost wf = worldFrost(level);
        Set<Long> done = wf.frostedColumns.computeIfAbsent(casterId, k -> new HashSet<>());
        IceFrostState persistent = IceFrostState.get(level);
        BlockState snow4 = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, SNOW_LAYERS);
        BlockState ice = Blocks.ICE.defaultBlockState();

        int maxR = (int) Math.ceil(waveR);
        double waveRSq = waveR * waveR, domainRSq = (double) radiusBlocks * radiusBlocks;
        int cx = centre.getX(), cz = centre.getZ();
        int floor = wf.ringFloor.getOrDefault(casterId, 0);
        long deadline = System.nanoTime() + TICK_DEADLINE_NS;
        // Square rings outward from the cast site; a ring whose columns are all frosted (or outside the domain) raises the floor.
        for (int r = floor; r <= maxR && avail > 0 && System.nanoTime() < deadline; r++) {
            boolean complete = true;
            for (int i = 0, n = Math.max(1, 8 * r); i < n; i++) {
                if (avail <= 0 || System.nanoTime() >= deadline) { complete = false; break; }
                int dx = ringX(r, i), dz = ringZ(r, i);
                double d2 = (double) dx * dx + (double) dz * dz;
                if (d2 > domainRSq) continue;
                if (d2 > waveRSq) { complete = false; continue; }
                avail = frostColumn(level, wf, persistent, done, casterId, cx + dx, cz + dz, snow4, ice, avail);
                if (!done.contains(colKey(cx + dx, cz + dz))) complete = false;
            }
            if (complete && r == floor) wf.ringFloor.put(casterId, ++floor);
        }
        budgetLeft = avail;
    }

    /** The i-th column of the square ring at Chebyshev distance r (8r columns; r = 0 is the centre). */
    static int ringX(int r, int i) {
        if (r == 0) return 0;
        if (i < 2 * r) return -r + i;
        if (i < 4 * r) return r;
        if (i < 6 * r) return r - (i - 4 * r);
        return -r;
    }

    static int ringZ(int r, int i) {
        if (r == 0) return 0;
        if (i < 2 * r) return -r;
        if (i < 4 * r) return -r + (i - 2 * r);
        if (i < 6 * r) return r;
        return r - (i - 6 * r);
    }

    private static int frostColumn(ServerLevel level, WorldFrost wf, IceFrostState persistent, Set<Long> done,
                                   UUID casterId, int x, int z, BlockState snow4, BlockState ice, int avail) {
        if (avail <= 0) return avail;
        long ck = colKey(x, z);
        if (done.contains(ck)) return avail;
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return avail;
        done.add(ck);

        int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        int minY = Math.max(level.getMinBuildHeight(), surfaceY - 8);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, surfaceY + 1);
        List<Cell> cells = new ArrayList<>(maxY - minY + 1);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            cursor.set(x, y, z);
            BlockState s = level.getBlockState(cursor);
            cells.add(new Cell(y, classify(level, cursor, s), s));
        }
        List<BlockEdit> edits = planColumn(x, z, cells);
        for (BlockEdit edit : edits) {
            if (avail <= 0) break;
            BlockPos pos = edit.pos();
            if (!level.isInWorldBounds(pos)) continue;
            if (SpatialDisplacementManager.isPositionDisplaced(level.dimension(), pos)) continue;
            BlockState current = level.getBlockState(pos);
            // If this position was queued to thaw, cancel its pending thaw and reclaim it.
            BlockState queuedOrig = wf.thawQueue.remove(pos.asLong());
            BlockState original = queuedOrig != null ? queuedOrig : current;
            wf.journal.record(pos.asLong(), original, casterId);
            persistent.putIfAbsent(pos.asLong(), original);

            BlockState target = edit.placement() == Placement.ICE ? ice : snow4;
            if (!current.equals(target)) {
                level.setBlock(pos, target, FLAGS);
                avail--;
            }
        }
        return avail;
    }

    private static Kind classify(ServerLevel level, BlockPos pos, BlockState state) {
        if (SpatialDisplacementManager.isPositionDisplaced(level.dimension(), pos)) return Kind.PROTECTED;
        if (state.isAir()) return Kind.AIR;
        if (state.hasBlockEntity()) return Kind.BLOCK_ENTITY;
        var fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            if (fluid.is(FluidTags.LAVA)) return Kind.LAVA;
            if (fluid.is(FluidTags.WATER) && state.is(Blocks.WATER)) return Kind.WATER;
            return Kind.PROTECTED;
        }
        if (state.is(Blocks.BEDROCK) || state.is(Blocks.BARRIER) || state.is(Blocks.END_PORTAL)
                || state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.COMMAND_BLOCK)) {
            return Kind.PROTECTED;
        }
        if (state.getBlock() instanceof DoublePlantBlock) return Kind.PROTECTED;
        if (state.canBeReplaced() || state.is(BlockTags.SMALL_FLOWERS)) {
            return Kind.REPLACEABLE;
        }
        return Kind.SOLID;
    }

    /** The caster's domain ended: its frost thaws from the rim at {@code radiusBlocks} inward over {@link IceDomainSequence#THAW_FRONT_TICKS}. */
    public static void thawAll(ServerLevel level, UUID caster, BlockPos centre, int radiusBlocks) {
        if (level == null) return;
        WorldFrost wf = WORLDS.get(level);
        if (wf == null) return;
        UUID key = caster == null ? DEFAULT_CASTER : caster;
        wf.frostedColumns.remove(key);
        wf.ringFloor.remove(key);
        Map<Long, BlockState> released = wf.journal.releaseAll(key);
        if (released.isEmpty()) return;
        wf.thawQueue.putAll(released);
        BlockPos c = centre == null ? BlockPos.ZERO : centre;
        wf.jobs.add(new ThawJob(c.getX(), c.getZ(), radiusBlocks, level.getGameTime(), released.keySet()));
    }

    /** Called once per world tick so queued gradual thaws keep draining smoothly after a domain ends. */
    public static void tickThaw(ServerLevel level) {
        if (level == null) return;
        WorldFrost wf = WORLDS.get(level);
        if (wf == null || wf.jobs.isEmpty()) return;
        drainThaw(level, wf);
    }

    private static void drainThaw(ServerLevel level, WorldFrost wf) {
        int avail = budget(level);
        if (avail <= 0) return;
        IceFrostState persistent = IceFrostState.get(level);
        var iceParticle = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState());
        long now = level.getGameTime();
        long deadline = System.nanoTime() + TICK_DEADLINE_NS;
        for (var jt = wf.jobs.iterator(); jt.hasNext() && avail > 0 && System.nanoTime() < deadline;) {
            ThawJob job = jt.next();
            // a few ticks behind the clients' ice sheet, so the ice draws back off a block before the block itself changes back
            double front = IceDomainSequence.thawFront(Math.max(0, now - job.start - THAW_LAG), job.radius);
            // (owner, 2026-12-09: the domain lagged most as it drew in) in steps of four blocks: a chunk section is remeshed by the
            // client a few times as the front crosses it, not on every tick
            front = Math.ceil(front / 4.0) * 4.0;
            while (job.next < job.order.length && avail > 0 && System.nanoTime() < deadline) {
                long posLong = job.order[job.next];
                if (ThawJob.dist(posLong, job.cx, job.cz) < front) break;
                BlockPos pos = BlockPos.of(posLong);
                job.next++;
                if (!wf.thawQueue.containsKey(posLong)) continue; // re-frosted by another domain since
                if (!level.isInWorldBounds(pos)) { wf.thawQueue.remove(posLong); persistent.remove(posLong); continue; }
                // (owner, 2026-12-10: ice left after the domain went) a chunk not loaded as the front passed: tried again later
                if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) { job.later.add(posLong); continue; }
                BlockState orig = wf.thawQueue.remove(posLong);
                persistent.remove(posLong);
                BlockState cur = level.getBlockState(pos);
                if (thawable(cur, orig)) {
                    level.setBlock(pos, orig, FLAGS);
                    if ((posLong & 127L) == 0L) {
                        level.sendParticles(iceParticle, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5,
                                3, 0.25, 0.15, 0.25, 0.06);
                    }
                    avail--;
                }
            }
            if (job.next >= job.order.length) {
                if (job.later.isEmpty()) jt.remove();
                else if (now >= job.retryAt) {
                    job.order = job.later.stream().mapToLong(Long::longValue).toArray();
                    job.later.clear();
                    job.next = 0;
                    job.retryAt = now + ThawJob.RETRY;
                }
            }
        }
        budgetLeft = avail;
    }

    /**
     * Whether a frosted block still holds the frost and goes back: snow or ice, or (owner, 2026-12-10: a wedge of the sea "vẫn là băng"
     * after the domain) frozen water the slash cut open, which the sea then ran into as flowing water or left as air.
     */
    static boolean thawable(BlockState cur, BlockState orig) {
        if (cur.is(Blocks.SNOW) || cur.is(Blocks.ICE)) return true;
        return orig.is(Blocks.WATER) && (cur.isAir() || cur.is(Blocks.WATER) && !cur.getFluidState().isSource());
    }

    /** Restores every journaled frost block immediately (world load crash-recovery and server shutdown). */
    public static void restoreJournal(ServerLevel level) {
        if (level == null) return;
        Map<Long, BlockState> all = new LinkedHashMap<>();
        WorldFrost wf = WORLDS.remove(level);
        if (wf != null) {
            all.putAll(wf.thawQueue);
            all.putAll(wf.journal.drainAll());
        }
        IceFrostState persistent = IceFrostState.get(level);
        all.putAll(persistent.snapshotAndClear());
        if (all.isEmpty()) return;

        int restored = 0;
        for (var e : all.entrySet()) {
            BlockPos pos = BlockPos.of(e.getKey());
            if (!level.isInWorldBounds(pos)) continue;
            BlockState cur = level.getBlockState(pos);
            if (thawable(cur, e.getValue())) {
                level.setBlock(pos, e.getValue(), FLAGS);
                restored++;
            }
        }
        if (restored > 0) {
            GodWandMod.LOGGER.info("IceFrost: restored {} temporary frost blocks in {}", restored, level.dimension().location());
        }
    }

    public static void clearRuntime() {
        WORLDS.clear();
        budgetTick = Long.MIN_VALUE;
    }

    /** Builds permanent jagged crystal spires at the cast site when terrain damage is enabled (never journaled). */
    public static void permanentClusters(ServerLevel level, BlockPos castSite, int count) {
        if (level == null || castSite == null) return;
        boolean allowed = GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.iceTerrainDamage);
        List<ClusterSpec> specs = planClusters(castSite, count, allowed, level.getGameTime());
        if (specs.isEmpty()) return;

        BlockState blueIce = Blocks.BLUE_ICE.defaultBlockState();
        BlockState packedIce = Blocks.PACKED_ICE.defaultBlockState();
        BlockState ice = Blocks.ICE.defaultBlockState();

        for (ClusterSpec spec : specs) {
            int bx = spec.base().getX(), bz = spec.base().getZ();
            if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) continue;
            int by = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            int h = spec.height();
            placeSpire(level, bx, by, bz, h, 1.6 + (h - 8) * 0.14, 0.88, spec.leanX(), spec.leanZ());
        }
    }

    /** Where a spike's foot is (centre of the block): the ground there, or the ground beside a house under a roof. Null while unloaded. */
    public static net.minecraft.world.phys.Vec3 spikeFoot(ServerLevel level, net.minecraft.world.phys.Vec3 castSite, IceDomainSequence.Spike p) {
        if (level == null) return null;
        int bx = (int) Math.floor(castSite.x + p.dx()), bz = (int) Math.floor(castSite.z + p.dz());
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return null;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        return new net.minecraft.world.phys.Vec3(bx + 0.5, IceDomainSequence.pillarBase(top, (int) Math.floor(castSite.y)), bz + 0.5);
    }

    /**
     * An ice spike of the spread (owner, 2026-12-04): a slanted cone of ice from its foot out along its direction, through whatever is in the
     * way. Permanent, like the clusters, and like them only when terrain damage is on.
     */
    public static void spike(ServerLevel level, net.minecraft.world.phys.Vec3 foot, IceDomainSequence.Spike s) {
        spike(level, foot, s, 1.0, 1.0, 1.0);
    }

    /**
     * The spike grown to {@code upTo} (0..1) of its length, and its two smaller side spikes to {@code side0} and {@code side1}: called
     * each tick while it thrusts out, so the blocks themselves grow (owner, 2026-12-04: the spikes are in-game blocks, nothing drawn on them).
     */
    public static void spike(ServerLevel level, net.minecraft.world.phys.Vec3 foot, IceDomainSequence.Spike s, double upTo, double side0, double side1) {
        if (level == null || !GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.iceTerrainDamage)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(foot.x), (int) Math.floor(foot.z));
        double len = IceDomainSequence.spikeLength(s, top, (int) Math.floor(foot.y));
        var dir = new net.minecraft.world.phys.Vec3(s.dirX(), s.dirY(), s.dirZ());
        cone(level, foot, dir, s.radius(), len * upTo, len);
        // The two smaller ones fanning out beside it, as IceDomainDraw.emitSpikes lays them out.
        var side = new net.minecraft.world.phys.Vec3(-dir.z, 0, dir.x).normalize();
        for (int k = 0; k < 2; k++) {
            double up = k == 0 ? side0 : side1;
            if (up <= 0.0) continue;
            var d2 = dir.add(side.scale(k == 0 ? 0.42 : -0.38)).add(0, -0.12, 0).normalize();
            var f2 = new net.minecraft.world.phys.Vec3(foot.x, top, foot.z).add(side.scale((k == 0 ? 1 : -1) * s.radius() * 0.9));
            double len2 = s.length() * (0.45 + 0.12 * k) + 1.0;
            cone(level, f2.subtract(d2), d2, s.radius() * (0.5 + 0.12 * k), len2 * up, len2);
        }
    }

    /** A cone of ice from {@code foot} along {@code dir}, {@code full} long when grown, laid as far as {@code upTo}: blue at its heart low down, ice at its skin and point. */
    private static void cone(ServerLevel level, net.minecraft.world.phys.Vec3 foot, net.minecraft.world.phys.Vec3 dir, double radius, double upTo, double full) {
        BlockState blueIce = Blocks.BLUE_ICE.defaultBlockState(), packedIce = Blocks.PACKED_ICE.defaultBlockState(), ice = Blocks.ICE.defaultBlockState();
        java.util.Set<BlockPos> done = new java.util.HashSet<>();
        for (double t = -1.0; t <= upTo; t += 1.0) {
            double f = Math.max(0.0, t) / full, rad = Math.max(0.45, radius * (1.0 - f));
            double cx = foot.x + dir.x * t, cy = foot.y + dir.y * t, cz = foot.z + dir.z * t;
            int ir = (int) Math.ceil(rad);
            for (int dx = -ir; dx <= ir; dx++) for (int dy = -ir; dy <= ir; dy++) for (int dz = -ir; dz <= ir; dz++) {
                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > rad) continue;
                BlockPos p = BlockPos.containing(cx + dx, cy + dy, cz + dz);
                if (!done.add(p)) continue;
                if (!level.isInWorldBounds(p) || level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
                if (SpatialDisplacementManager.isPositionDisplaced(level.dimension(), p)) continue;
                BlockState cur = level.getBlockState(p);
                BlockState want = (f < 0.3 && d < rad * 0.55) ? blueIce : (f > 0.7 || d > rad * 0.72) ? ice : packedIce;
                if (cur == want || keep(level, p, cur)) continue;
                level.setBlock(p, want, FLAGS);
            }
        }
    }

    /**
     * The dragon's crater: a bowl {@code depth} deep at the middle and {@code radius} wide punched where it struck, everything above its
     * floor cleared, the floor glazed in ice (blue at the heart, packed further out). Permanent; only with terrain damage on.
     */
    public static void crater(ServerLevel level, net.minecraft.world.phys.Vec3 at, double radius, int depth) {
        if (level == null || !GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.iceTerrainDamage)) return;
        int cx = (int) Math.floor(at.x), cz = (int) Math.floor(at.z), base = (int) Math.floor(at.y - 0.01);
        int ir = (int) Math.ceil(radius);
        BlockState air = Blocks.AIR.defaultBlockState(), blueIce = Blocks.BLUE_ICE.defaultBlockState(), packedIce = Blocks.PACKED_ICE.defaultBlockState();
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz) / radius;
                if (d > 1.0) continue;
                int dep = (int) Math.round(depth * (1.0 - d * d));
                if (dep < 1) continue;
                int x = cx + dx, z = cz + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                // (checklist 4) never past a dozen above the strike: under the Nether's roof the heightmap is the roof, and the bowl was
                // cleared all the way up to it
                int top = Math.min(base + 12, Math.max(base + 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1));
                int floor = base - dep;
                for (int y = floor; y <= top; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!level.isInWorldBounds(p) || SpatialDisplacementManager.isPositionDisplaced(level.dimension(), p)) continue;
                    BlockState cur = level.getBlockState(p);
                    // (checklist 1) water and lava kept where they lie: no dry hole punched in a lake
                    if (keep(level, p, cur) || !cur.getFluidState().isEmpty()) continue;
                    BlockState want = y == floor ? (d < 0.5 ? blueIce : packedIce) : air;
                    if (cur != want) { level.setBlock(p, want, FLAGS); if (want.isAir()) wakeFluids(level, p); }
                }
            }
        }
    }

    /**
     * The world slash cutting through the ground (owner, 2026-12-06: "phá hủy lên địa hình"; 2026-12-07: "phá cái hình nón dày dần"): a cone
     * is carved, {@link IceDomainSequence#slashThickness} high round {@link IceDomainSequence#slashCentre} - thin at the caster, thicker
     * as it runs out - through whatever stands in the ring from {@code from} to {@code to} blocks out across
     * the arc, so hills, trees and walls it passes through are sliced clean, the top left hanging over the gap. Some of the cut blocks
     * break with their dust (capped per call). Terrain damage only.
     * (checklist 5; owner, 2026-12-09: the slash lags) at most SLIT_BLOCKS blocks or SLIT_NANOS a call, nearest columns first: returns how
     * far out it got ({@code to} when the band is done), for the next tick to go on from there.
     */
    public static double slit(ServerLevel level, net.minecraft.world.phys.Vec3 o, double fx, double fz, double from, double to) {
        return slit(level, o, fx, fz, from, to, null);
    }

    /**
     * As above, telling {@code broke} where a block standing in the open was cut (a few a call, spread out), so the client can show it
     * shattering there (owner, 2026-12-09: things cut by the slash "biến mất" between two frames).
     */
    public static double slit(ServerLevel level, net.minecraft.world.phys.Vec3 o, double fx, double fz, double from, double to,
                              java.util.function.Consumer<BlockPos> broke) {
        if (level == null || !GodWandConfig.SERVER.terrain(GodWandConfig.SERVER.iceTerrainDamage)) return to;
        double r0 = Math.max(3.0, from), arc = IceDomainSequence.SLASH_ARC;
        if (to <= r0) return to;
        long deadline = System.nanoTime() + SLIT_NANOS;
        int ir = (int) Math.ceil(to) + 1, cx = (int) Math.floor(o.x), cz = (int) Math.floor(o.z), cut = 0, dust = 0, bursts = 0;
        BlockPos lastBurst = null;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // the band's columns, nearest first, so a call cut short leaves a clean edge to go on from
        java.util.List<double[]> cols = new java.util.ArrayList<>();
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                double rx = cx + dx + 0.5 - o.x, rz = cz + dz + 0.5 - o.z, r = Math.hypot(rx, rz);
                if (r < r0 || r >= to) continue;
                double th = Math.atan2(rx * -fz + rz * fx, rx * fx + rz * fz);
                if (Math.abs(th) > arc) continue;
                cols.add(new double[]{r, th, dx, dz});
            }
        }
        cols.sort((a, b) -> Double.compare(a[0], b[0]));
        for (double[] col : cols) {
                double r = col[0], th = col[1];
                // shortcut: columns at exactly this radius already done this call are cut again next call (rare, a block or two deeper)
                // (owner, 2026-12-09: the cut came too slowly, the rift standing behind uncut ground) out to the rift, three times the budget
                boolean near = r < IceDomainSequence.SLASH_RIFT_R + 4;
                if (cut >= (near ? 3 * SLIT_BLOCKS : SLIT_BLOCKS) || System.nanoTime() > deadline + (near ? 2 * SLIT_NANOS : 0)) return r;
                int dx = (int) col[2], dz = (int) col[3];
                int x = cx + dx, z = cz + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                double mid = o.y + IceDomainSequence.slashCentre(r), half = 0.5 * IceDomainSequence.slashThickness(r);
                // (owner, 2026-12-07: "destruction của chiêu này phải nhiều nhiều") the ground under the arc torn up too: gouges in blobs
                // (2x2 cells), deepest across the middle of the arc, up to six blocks (QA r111: 58% of the columns dug, 4 deep - not enough to read)
                double n = IceDomainSequence.mixHash(x >> 1, z >> 1, 0, 97);
                if (n < 0.75) {
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                    int dep = (int) Math.round((2.0 + 4.0 * n / 0.75) * (0.45 + 0.55 * Math.cos(th / arc * Math.PI * 0.5)));
                    for (int y = top; y > top - dep && y < mid - half; y--) {
                        p.set(x, y, z);
                        if (!level.isInWorldBounds(p) || SpatialDisplacementManager.isPositionDisplaced(level.dimension(), p)) continue;
                        BlockState cur = level.getBlockState(p);
                        if (cur.isAir() || keep(level, p, cur) || !cur.getFluidState().isEmpty()) continue;
                        if (cut % 5 == 0 && dust < 12) { level.levelEvent(2001, p, Block.getId(cur)); dust++; }
                        level.setBlock(p, air, FLAGS);
                        wakeFluids(level, p);
                        cut++;
                    }
                }
                int yLo = (int) Math.floor(mid - half), y1 = (int) Math.floor(mid + half);
                // (owner, 2026-12-10: "gần player thì phải nát hết cao hơn player đứng tầm 8 block") out to the rift the half-moon shatters
                // everything from the feet to 8 above, so the rift stands in the open even cut against a wall; the line runs on beyond
                if (near) { yLo = Math.min(yLo, (int) Math.floor(o.y)); y1 = Math.max(y1, (int) Math.floor(o.y + SLASH_CLEAR_UP)); }
                for (int y = yLo; y <= y1; y++) {
                    p.set(x, y, z);
                    if (!level.isInWorldBounds(p) || SpatialDisplacementManager.isPositionDisplaced(level.dimension(), p)) continue;
                    BlockState cur = level.getBlockState(p);
                    if (cur.isAir() || keep(level, p, cur)) continue;
                    if (!cur.getFluidState().isEmpty()) continue;
                    // every third cut block breaks with its dust and sound, up to a few dozen a tick; the rest simply go
                    if (cut % 5 == 0 && dust < 12) { level.levelEvent(2001, p, Block.getId(cur)); dust++; }
                    // a block that can be seen (open to the air on a side or above) shatters in ice where it stood, a few a call, apart
                    if (broke != null && bursts < 8 && (lastBurst == null || lastBurst.distSqr(p) > 9.0) && exposed(level, p)) {
                        lastBurst = p.immutable();
                        broke.accept(lastBurst);
                        bursts++;
                    }
                    level.setBlock(p, air, FLAGS);
                    wakeFluids(level, p);
                    cut++;
                }
        }
        return to;
    }

    private static boolean exposed(ServerLevel level, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values())
            if (d != net.minecraft.core.Direction.DOWN && level.getBlockState(p.relative(d)).isAir()) return true;
        return false;
    }

    /** (checklist 1) a block the ice never takes: unbreakable ones, anything holding a block entity, and the dragon egg. */
    private static boolean keep(ServerLevel level, BlockPos p, BlockState cur) {
        return cur.hasBlockEntity() || cur.getDestroySpeed(level, p) < 0 || cur.is(Blocks.DRAGON_EGG);
    }

    /** (checklist 1) a cut opened beside water or lava: the fluid told to flow in (the silent flags send no neighbour updates). */
    private static void wakeFluids(ServerLevel level, BlockPos p) {
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            if (dir == net.minecraft.core.Direction.DOWN) continue;
            BlockPos n = p.relative(dir);
            var fluid = level.getFluidState(n);
            if (!fluid.isEmpty()) level.scheduleTick(n, fluid.getType(), fluid.getType().getTickDelay(level));
        }
    }

    private static final int SLIT_BLOCKS = 5000;
    private static final double SLASH_CLEAR_UP = 12.0;   // (owner, 2026-12-10: 12 high, not 8)
    private static final long SLIT_NANOS = 10_000_000L;

    private static void placeSpire(ServerLevel level, int bx, int by, int bz, int h, double baseRad, double taper, double leanX, double leanZ) {
        BlockState blueIce = Blocks.BLUE_ICE.defaultBlockState();
        BlockState packedIce = Blocks.PACKED_ICE.defaultBlockState();
        BlockState ice = Blocks.ICE.defaultBlockState();
        {
            for (int yOff = -1; yOff < h; yOff++) {
                double frac = Math.max(0.0, yOff / (double) h);
                double rad = Math.max(0.45, baseRad * (1.0 - frac * taper));
                double cx = bx + leanX * yOff;
                double cz = bz + leanZ * yOff;
                int ir = (int) Math.ceil(rad);
                for (int dx = -ir; dx <= ir; dx++) {
                    for (int dz = -ir; dz <= ir; dz++) {
                        double d = Math.hypot(dx, dz);
                        if (d > rad) continue;
                        BlockPos p = new BlockPos((int) Math.round(cx) + dx, by + yOff, (int) Math.round(cz) + dz);
                        if (!level.isInWorldBounds(p) || level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
                        if (SpatialDisplacementManager.isPositionDisplaced(level.dimension(), p)) continue;
                        BlockState cur = level.getBlockState(p);
                        if (keep(level, p, cur)) continue;
                        BlockState pick = (frac < 0.35 && d < rad * 0.55) ? blueIce
                                : (frac > 0.72 || d > rad * 0.72) ? ice : packedIce;
                        level.setBlock(p, pick, FLAGS);
                    }
                }
            }
        }
    }
}
