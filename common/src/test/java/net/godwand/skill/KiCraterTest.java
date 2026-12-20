package net.godwand.skill;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class KiCraterTest {
    @Test void preservesEveryCellAndGroupsSectionsAcrossNegativeCoordinates() {
        for (int radius : new int[]{7, 8, 16, 34}) {
            int[][] cells = BlueEater.sphere(radius);
            var snapshot = cells.clone();
            for (int x : new int[]{-65, -17, -1, 0, 1, 15, 32}) {
                BlockPos center = new BlockPos(x, 80, -59);
                var ordered = KiServer.craterOrder(cells, center, radius);
                var remaining = new HashSet<>(Arrays.asList(snapshot));
                var sections = new HashSet<BlockPos>();
                BlockPos last = null;
                for (int[] cell : ordered) {
                    assertTrue(remaining.remove(cell));
                    BlockPos section = new BlockPos((x + cell[0]) >> 4, (80 + cell[1]) >> 4, (-59 + cell[2]) >> 4);
                    if (!section.equals(last)) assertTrue(sections.add(section));
                    last = section;
                }
                assertTrue(remaining.isEmpty());
                assertArrayEquals(snapshot, cells);
            }
        }
    }
}
