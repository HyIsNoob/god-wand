package net.godwand.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceMeshTest {
    @Test
    void katanaAndSheathLoad() throws Exception {
        for (String name : new String[]{"katana.glb", "sheath.glb"}) {
            byte[] glb;
            try (var in = IceMesh.class.getResourceAsStream("/assets/godwand/models/ice/" + name)) {
                assertNotNull(in, name);
                glb = in.readAllBytes();
            }
            IceMesh m = IceMesh.parse(glb);
            assertTrue(m.tris > 500 && m.tris < 1600, name + " tris " + m.tris);
            float maxY = -1e9f;
            for (int i = 1; i < m.pos.length; i += 3) maxY = Math.max(maxY, m.pos[i]);
            assertTrue(maxY > 1.2f && maxY < 1.5f, name + " length " + maxY);   // the export brief: 1 unit = 1 block, along +Y
        }
    }
}
