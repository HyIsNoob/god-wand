package net.godwand.skill;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IceFrostTest {

    @Test
    void frostGoesOnlyIntoAirOrReplaceable() {
        // Column: y=63 STONE, y=64 GRASS_BLOCK, y=65 AIR -> 4 snow layers at y=65, y=64 & y=63 untouched
        var cellsAir = List.of(
                new IceFrost.Cell(63, IceFrost.Kind.SOLID, "stone"),
                new IceFrost.Cell(64, IceFrost.Kind.SOLID, "grass_block"),
                new IceFrost.Cell(65, IceFrost.Kind.AIR, "air")
        );
        var editsAir = IceFrost.planColumn(10, 20, cellsAir);
        assertEquals(1, editsAir.size());
        assertEquals(new BlockPos(10, 65, 20), editsAir.get(0).pos());
        assertEquals(IceFrost.Placement.SNOW_4, editsAir.get(0).placement());

        // Column: y=63 STONE, y=64 GRASS_BLOCK, y=65 SHORT_GRASS (replaceable), y=66 AIR -> snow at y=65, grass_block untouched
        var cellsGrass = List.of(
                new IceFrost.Cell(63, IceFrost.Kind.SOLID, "stone"),
                new IceFrost.Cell(64, IceFrost.Kind.SOLID, "grass_block"),
                new IceFrost.Cell(65, IceFrost.Kind.REPLACEABLE, "short_grass"),
                new IceFrost.Cell(66, IceFrost.Kind.AIR, "air")
        );
        var editsGrass = IceFrost.planColumn(10, 20, cellsGrass);
        assertEquals(1, editsGrass.size());
        assertEquals(new BlockPos(10, 65, 20), editsGrass.get(0).pos());
        assertEquals(IceFrost.Placement.SNOW_4, editsGrass.get(0).placement());
    }

    @Test
    void waterTopThreeBecomeIce() {
        var cells = List.of(
                new IceFrost.Cell(60, IceFrost.Kind.SOLID, "dirt"),
                new IceFrost.Cell(61, IceFrost.Kind.WATER, "water"),
                new IceFrost.Cell(62, IceFrost.Kind.WATER, "water"),
                new IceFrost.Cell(63, IceFrost.Kind.WATER, "water"),
                new IceFrost.Cell(64, IceFrost.Kind.WATER, "water"),
                new IceFrost.Cell(65, IceFrost.Kind.AIR, "air")
        );
        var edits = IceFrost.planColumn(4, -8, cells);
        assertEquals(3, edits.size());
        assertEquals(new BlockPos(4, 64, -8), edits.get(0).pos());
        assertEquals(new BlockPos(4, 63, -8), edits.get(1).pos());
        assertEquals(new BlockPos(4, 62, -8), edits.get(2).pos());
        for (var e : edits) {
            assertEquals(IceFrost.Placement.ICE, e.placement());
        }
    }

    @Test
    void blockEntitiesAndLavaSkipped() {
        var lavaCol = List.of(
                new IceFrost.Cell(63, IceFrost.Kind.SOLID, "stone"),
                new IceFrost.Cell(64, IceFrost.Kind.LAVA, "lava"),
                new IceFrost.Cell(65, IceFrost.Kind.AIR, "air")
        );
        assertTrue(IceFrost.planColumn(0, 0, lavaCol).isEmpty());

        var chestCol = List.of(
                new IceFrost.Cell(63, IceFrost.Kind.SOLID, "stone"),
                new IceFrost.Cell(64, IceFrost.Kind.BLOCK_ENTITY, "chest"),
                new IceFrost.Cell(65, IceFrost.Kind.AIR, "air")
        );
        assertTrue(IceFrost.planColumn(0, 0, chestCol).isEmpty());

        var protectedCol = List.of(
                new IceFrost.Cell(63, IceFrost.Kind.SOLID, "stone"),
                new IceFrost.Cell(64, IceFrost.Kind.PROTECTED, "bedrock"),
                new IceFrost.Cell(65, IceFrost.Kind.AIR, "air")
        );
        assertTrue(IceFrost.planColumn(0, 0, protectedCol).isEmpty());
    }

    @Test
    void journalRestoresExactOriginalStates() {
        var journal = new IceFrost.Journal<String>();
        UUID caster = UUID.randomUUID();
        long p1 = new BlockPos(1, 65, 2).asLong();
        long p2 = new BlockPos(3, 64, 4).asLong();

        assertTrue(journal.record(p1, "air", caster));
        assertTrue(journal.record(p2, "short_grass", caster));
        assertEquals("air", journal.original(p1));
        assertEquals("short_grass", journal.original(p2));

        var released = journal.releaseAll(caster);
        assertEquals(2, released.size());
        assertEquals("air", released.get(p1));
        assertEquals("short_grass", released.get(p2));
        assertEquals(0, journal.size());
    }

    @Test
    void positionJournaledOnceForTwoCasters() {
        var journal = new IceFrost.Journal<String>();
        UUID casterA = UUID.randomUUID();
        UUID casterB = UUID.randomUUID();
        long pos = new BlockPos(5, 65, 5).asLong();

        assertTrue(journal.record(pos, "short_grass", casterA));
        // Second caster tries to record the already-frosted block (now snow) -> must keep "short_grass"
        assertFalse(journal.record(pos, "snow_4", casterB));
        assertEquals("short_grass", journal.original(pos));

        // Caster A ending does not restore while Caster B still owns the position
        assertTrue(journal.releaseAll(casterA).isEmpty());
        assertEquals(1, journal.size());

        // Caster B ending restores once with exact original "short_grass"
        var restored = journal.releaseAll(casterB);
        assertEquals(1, restored.size());
        assertEquals("short_grass", restored.get(pos));
        assertEquals(0, journal.size());
    }

    @Test
    void noPermanentClustersWhenTerrainOff() {
        BlockPos site = new BlockPos(100, 64, -50);
        assertTrue(IceFrost.planClusters(site, 5, false, 42L).isEmpty());

        var clusters = IceFrost.planClusters(site, 5, true, 42L);
        assertEquals(5, clusters.size());
        for (var c : clusters) {
            double d = Math.hypot(c.base().getX() - site.getX(), c.base().getZ() - site.getZ());
            assertTrue(d > 3.0 && d <= 24.0, "Cluster distance must be within (3, 24]: " + d);
            assertTrue(c.height() >= 8 && c.height() <= 20, "Cluster height must be 8..20: " + c.height());
        }
    }

    @Test
    void squareRingsCoverEveryColumnOnce() {
        for (int r = 0; r <= 6; r++) {
            var seen = new java.util.HashSet<Long>();
            for (int i = 0, n = Math.max(1, 8 * r); i < n; i++) {
                int x = IceFrost.ringX(r, i), z = IceFrost.ringZ(r, i);
                assertEquals(r, Math.max(Math.abs(x), Math.abs(z)), "ring " + r + " cell " + i);
                assertTrue(seen.add(((long) x << 32) ^ (z & 0xFFFFFFFFL)), "duplicate cell in ring " + r);
            }
            assertEquals(r == 0 ? 1 : 8 * r, seen.size());
        }
    }

    @Test
    void thawRunsFromTheRimInward() {
        var positions = List.of(new BlockPos(1, 64, 0).asLong(), new BlockPos(90, 64, 0).asLong(), new BlockPos(0, 64, 40).asLong());
        var job = new IceFrost.ThawJob(0, 0, 96, 0L, positions);
        assertEquals(90, BlockPos.getX(job.order[0]));
        assertEquals(40, BlockPos.getZ(job.order[1]));
        assertEquals(1, BlockPos.getX(job.order[2]));
    }
}
