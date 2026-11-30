package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class Wave2FixesTest {

    @Test
    void clientConfigDefaultsToHoverPerchEnabled() {
        var client = new GodWandConfig.Client();
        assertTrue(client.dominionWingPerch);
    }

    @Test
    void activeHoverWingPoseKeepsFullSpanWithoutFootPlatformAndFlapsActively() {
        Vec3 look = new Vec3(0, 0, 1);
        int count = 24;
        double maxActiveSpan = 0;
        double maxPerchSpan = 0;
        double minActiveY = Double.POSITIVE_INFINITY;
        double minPerchY = Double.POSITIVE_INFINITY;

        for (int i = 0; i < count; i++) {
            var active = BlockDominionBrain.activeHoverWingPose(i, count, 10.0, look);
            var perch = BlockDominionBrain.sovereignPerchPose(i, count, 10.0, look);
            maxActiveSpan = Math.max(maxActiveSpan, Math.abs(active.offset().x));
            maxPerchSpan = Math.max(maxPerchSpan, Math.abs(perch.offset().x));
            minActiveY = Math.min(minActiveY, active.offset().y);
            minPerchY = Math.min(minPerchY, perch.offset().y);
        }

        // Active wingbeats keep full wingspan (significantly wider than furled perch) and have no foot platform at y=-1.4.
        assertTrue(maxActiveSpan > maxPerchSpan * 1.4, "Active wingspan should stay full-sized vs furled perch");
        assertTrue(minPerchY < -1.1, "Sovereign Perch should place platform blocks under feet");
        assertTrue(minActiveY > -1.0, "Active wingbeats should not form a foot platform");

        // Wingtip vertical motion over one full beat cycle should show strong wingbeat range.
        double tipMinY = Double.POSITIVE_INFINITY;
        double tipMaxY = Double.NEGATIVE_INFINITY;
        for (int t = 0; t < 24; t++) {
            var pose = BlockDominionBrain.activeHoverWingPose(count - 1, count, t, look);
            tipMinY = Math.min(tipMinY, pose.offset().y);
            tipMaxY = Math.max(tipMaxY, pose.offset().y);
        }
        assertTrue(tipMaxY - tipMinY > 0.65, "Active wingbeats should flap visibly through a strong vertical arc");
    }

    @Test
    void playerSkillPersistenceRoundTripsToWorldJson(@TempDir Path tempDir) {
        Path file = tempDir.resolve("data/godwand_player_states.json");
        String id = UUID.randomUUID().toString();
        var entry = new PlayerSkillPersistence.Entry();
        entry.spatialPath = true;
        entry.dominionMode = "MANUAL";
        entry.dominionConjured = false;
        entry.dominionBlocks = List.of("minecraft:stone", "minecraft:deepslate", "minecraft:obsidian");

        Map<String, PlayerSkillPersistence.Entry> out = new LinkedHashMap<>();
        out.put(id, entry);
        PlayerSkillPersistence.writeToPath(file, out);

        Map<String, PlayerSkillPersistence.Entry> loaded = PlayerSkillPersistence.loadFromPath(file);
        assertEquals(1, loaded.size());
        var got = loaded.get(id);
        assertNotNull(got);
        assertTrue(got.spatialPath);
        assertEquals(BlockDominionRules.Mode.MANUAL, PlayerSkillPersistence.parseMode(got.dominionMode));
        assertEquals(List.of("minecraft:stone", "minecraft:deepslate", "minecraft:obsidian"), got.dominionBlocks);
    }

    @Test
    void playerSkillPersistenceExtractsDimensionIdAcrossResourceKeyFormats() {
        assertEquals("minecraft:overworld",
                PlayerSkillPersistence.extractDimensionId("ResourceKey[minecraft:dimension / minecraft:overworld]"));
        assertEquals("minecraft:the_nether",
                PlayerSkillPersistence.extractDimensionId("ResourceKey[minecraft:dimension / minecraft:the_nether]"));
        assertNull(PlayerSkillPersistence.extractDimensionId("invalid"));
    }

    @Test
    void swordRainHoverClampStaysWithinCeiling() {
        assertEquals(0.0, SwordRainSequence.clampHover(-3.0), 1e-6);
        assertEquals(5.5, SwordRainSequence.clampHover(5.5), 1e-6);
        assertEquals(SwordRainSequence.HOVER, SwordRainSequence.clampHover(80.0), 1e-6);
    }

    @Test
    void switchingHotbarSlotStartsCooldownEvenDuringBuild() {
        assertFalse(SilentGateManager.cooldownOnCancel(SilentGateSequence.Phase.BUILD, false));
        assertTrue(SilentGateManager.cooldownOnCancel(SilentGateSequence.Phase.BUILD, true));
        assertTrue(SilentGateManager.cooldownOnCancel(SilentGateSequence.Phase.WAIT, false));

        assertFalse(SwordRainManager.cooldownOnCancel(SwordRainSequence.Phase.BUILD, false));
        assertTrue(SwordRainManager.cooldownOnCancel(SwordRainSequence.Phase.BUILD, true));
        assertTrue(SwordRainManager.cooldownOnCancel(SwordRainSequence.Phase.WAIT, false));
    }
}
