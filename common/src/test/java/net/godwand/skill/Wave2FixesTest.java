package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.spatial.SpatialMath;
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

    @Test
    void spatialPathEffectiveFloorPreventsSinkingWhenFallingOrFlying() {
        // Falling after a cutscene toward higher terrain (stale ground was y=63, currently falling at y=64.5)
        double floorFalling = SpatialMath.effectivePathFloorY(64.5, 63.0, false, false, -0.5, 2.0f);
        assertEquals(64.5, floorFalling, 1e-6);
        assertFalse(SpatialMath.canOpenPathBlock(63, floorFalling, false),
                "Landing surface block y=63 (top 64.0) must not be opened before feet touch down");

        // Flying horizontally with Block Wings at high elevation
        double floorFlying = SpatialMath.effectivePathFloorY(112.0, 64.0, false, true, 0.0, 0.0f);
        assertEquals(112.0, floorFlying, 1e-6);

        // Normal walking step/hop up over terrain still uses recent ground floor
        double floorHop = SpatialMath.effectivePathFloorY(65.1, 64.0, false, false, 0.2, 0.0f);
        assertEquals(64.0, floorHop, 1e-6);
    }

    @Test
    void blockDominionClientPillarAndElytraSuppressionFlagsResetCleanly() {
        BlockDominionManager.clearAll();
        assertFalse(BlockDominionManager.isClientPerchedOnPillar(42));
        assertFalse(BlockDominionManager.isClientElytraSuppressed(42));

        BlockDominionManager.setClientPerchedOnPillar(42);
        BlockDominionManager.setClientElytraSuppressed(42);
        assertTrue(BlockDominionManager.isClientPerchedOnPillar(42));
        assertTrue(BlockDominionManager.isClientElytraSuppressed(42));
        assertFalse(BlockDominionManager.isClientPerchedOnPillar(-1));

        BlockDominionManager.clearAll();
        assertFalse(BlockDominionManager.isClientPerchedOnPillar(42));
        assertFalse(BlockDominionManager.isClientElytraSuppressed(42));
    }

    @Test
    void activeBeatBodyBobSynchronizesWithWingbeatCycle() {
        double minBob = Double.POSITIVE_INFINITY;
        double maxBob = Double.NEGATIVE_INFINITY;
        double period = (2.0 * Math.PI) / BlockDominionBrain.ACTIVE_BEAT_OMEGA;
        for (int step = 0; step < 64; step++) {
            double bob = BlockDominionBrain.activeBeatBodyBob(step * (period / 64.0));
            minBob = Math.min(minBob, bob);
            maxBob = Math.max(maxBob, bob);
        }
        assertTrue(maxBob - minBob >= 0.30, "Active wingbeat body bob should clearly convey imaginary weight");
    }

    @Test
    void spatialPathInfinityBlocksGuardianElderGuardianCreeperAndWarden() {
        assertTrue(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.GUARDIAN));
        assertTrue(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.ELDER_GUARDIAN));
        assertTrue(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.CREEPER));
        assertTrue(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.WARDEN));
        assertFalse(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.ZOMBIE));
        assertFalse(SpatialPathWalker.isInfinityBlockedEntityType(net.minecraft.world.entity.EntityType.SKELETON));
    }
}
