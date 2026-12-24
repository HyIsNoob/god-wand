package net.godwand.skill;

import net.godwand.spatial.SpatialDisplacementManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stream sections from the centre out. Even at the config ceiling we retain
 * only section origins, never a cached array of millions of block offsets. */
final class KiCrater {
    private final BlockPos center;
    private final int radiusSq;
    private final List<BlockPos> sections = new ArrayList<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int section, index;

    KiCrater(BlockPos center, int radius) {
        this.center = center;
        radiusSq = radius * radius;
        for (int x = (center.getX()-radius)&~15; x <= center.getX()+radius; x+=16)
            for (int z = (center.getZ()-radius)&~15; z <= center.getZ()+radius; z+=16)
                for (int y = (center.getY()-radius)&~15; y <= center.getY()+radius; y+=16) {
                    var origin = new BlockPos(x,y,z);
                    if (distance(origin) <= radiusSq) sections.add(origin);
                }
        sections.sort(Comparator.comparingInt(this::distance));
    }

    private static int gap(int c, int min) {
        return Math.max(0, Math.max(min-c, c-min-15));
    }

    private int distance(BlockPos origin) {
        int x = gap(center.getX(), origin.getX());
        int y = gap(center.getY(), origin.getY());
        int z = gap(center.getZ(), origin.getZ());
        return x*x+y*y+z*z;
    }

    boolean next() {
        if (section >= sections.size()) return false;
        var base = sections.get(section);
        cursor.set(base.getX()+(index&15), base.getY()+(index>>8), base.getZ()+((index>>4)&15));
        if (++index == 4096) { index = 0; section++; }
        return true;
    }

    BlockPos cell() { return cursor.distSqr(center) <= radiusSq ? cursor : null; }

    boolean advance(ServerLevel level, long deadline) {
        int removed = 0;
        // The dust hides the digging for about eighty ticks, so a full crater has to fit in that.
        for (int i=0; i<65536 && removed<12000; i++) {
            if ((i&31)==0 && System.nanoTime()>=deadline) return false;
            if (index == 0 && section < sections.size() && !level.hasChunkAt(sections.get(section))) {
                section++;
                continue;
            }
            if (!next()) return true;
            if (cell()==null || level.isOutsideBuildHeight(cursor)) continue;
            var chunk = level.getChunkSource().getChunkNow(cursor.getX()>>4, cursor.getZ()>>4);
            if (chunk==null) continue;
            var state = chunk.getBlockState(cursor);
            if (state.isAir() || state.hasBlockEntity() || state.is(Blocks.DRAGON_EGG)
                    || !SpatialDisplacementManager.canDisplace(level,cursor,state)) continue;
            // Clear open water and lava with the crater. Only embedded
            // fluid survives removal of its host (stairs, fences, etc.).
            // Kelp and seagrass are water themselves. Left as sources they would flow back into the hole.
            boolean plant = !(state.getBlock() instanceof LiquidBlock) && !state.hasProperty(BlockStateProperties.WATERLOGGED);
            var replacement = plant || state.is(Blocks.WATER) || state.is(Blocks.LAVA)
                    ? Blocks.AIR.defaultBlockState() : state.getFluidState().createLegacyBlock();
            if (replacement != state && level.setBlock(cursor.immutable(),replacement,
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) removed++;
        }
        return section >= sections.size();
    }
}
