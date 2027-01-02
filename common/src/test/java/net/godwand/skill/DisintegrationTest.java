package net.godwand.skill;

import net.godwand.api.GodWandSkill;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.item.SkillModes;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DisintegrationTest {

    @Test
    void skillModeApiAndConfigIdAreRegistered() {
        assertEquals(15, GodWandItem.MODE_DISINTEGRATION);
        assertEquals(16, GodWandItem.TOTAL_MODES);
        assertEquals(15, DisintegrationServer.MODE);
        assertEquals(GodWandSkill.DISINTEGRATION, GodWandSkill.fromMode(15));
        assertTrue(SkillModes.available(15));
        assertEquals("disintegration", GodWandConfig.SKILL_IDS[15]);
        assertEquals(15, GodWandConfig.resolveSkillMode("disintegration"));
        assertEquals(15, GodWandConfig.resolveSkillMode("godwand:disintegration"));
    }

    @Test
    void timelineMatchesThirtySecondWaveformAndKeepsMobsAliveForCloseUp() {
        assertEquals(0, DisintegrationServer.INCANT_START);
        assertEquals(230, DisintegrationServer.BEAM_START, "main drop at 11.50s (RMS 0.547)");
        assertEquals(600, DisintegrationServer.CAST_TICKS, "matches 30.0s disintegration.ogg");
        assertTrue(DisintegrationServer.INCANT_START < DisintegrationServer.INCANT_END);
        assertTrue(DisintegrationServer.INCANT_END <= DisintegrationServer.SEAL_FULL);
        assertTrue(DisintegrationServer.SEAL_START < DisintegrationServer.CIRCLES_START);
        assertTrue(DisintegrationServer.CIRCLES_START < DisintegrationServer.CIRCLES_FULL);
        assertTrue(DisintegrationServer.CIRCLES_FULL <= DisintegrationServer.CHAINS_START);
        assertTrue(DisintegrationServer.CHAINS_START < DisintegrationServer.CHAINS_FULL);
        assertTrue(DisintegrationServer.CHAINS_FULL <= DisintegrationServer.CONVERGE_START);
        assertTrue(DisintegrationServer.CONVERGE_START < DisintegrationServer.BEAM_START);
        assertTrue(DisintegrationServer.BEAM_START < DisintegrationServer.KILL_TICK,
                "mobs must stay alive during close-up dust dispersion before lethal blow");
        assertTrue(DisintegrationServer.KILL_TICK < DisintegrationServer.BEAM_END);
        assertTrue(DisintegrationServer.BEAM_END < DisintegrationServer.AFTERSHOCK_TICK);
        assertTrue(DisintegrationServer.AFTERSHOCK_TICK < DisintegrationServer.CAST_TICKS);
    }

    @Test
    void stackedMagicCircleLayersAscendCleanlyBelowBeamTop() {
        assertEquals(7, DisintegrationServer.LAYER_COUNT);
        assertEquals(DisintegrationServer.LAYER_COUNT, DisintegrationServer.LAYER_HEIGHTS.length);
        assertEquals(DisintegrationServer.LAYER_COUNT, DisintegrationServer.LAYER_SCALES.length);
        double prev = 0;
        for (int i = 0; i < DisintegrationServer.LAYER_COUNT; i++) {
            double h = DisintegrationServer.LAYER_HEIGHTS[i];
            assertTrue(h > prev, "layer " + i + " height must exceed previous");
            assertTrue(h < DisintegrationServer.BEAM_TOP, "layer " + i + " must sit below BEAM_TOP");
            assertTrue(DisintegrationServer.LAYER_SCALES[i] > 0.5);
            prev = h;
        }
    }

    @Test
    void configDefaultsAndClamping() {
        var cfg = new GodWandConfig.Server();
        assertEquals(600, cfg.disintegrationCooldownTicks);
        assertEquals(192, cfg.disintegrationRange);
        assertEquals(18, cfg.disintegrationRadius);
        assertEquals(9999f, cfg.disintegrationDamage);
        assertTrue(cfg.disintegrationTerrain);

        cfg.disintegrationCooldownTicks = -5;
        cfg.disintegrationRange = 999;
        cfg.disintegrationRadius = 2;
        cfg.disintegrationDamage = Float.NaN;
        cfg.validate();
        assertEquals(0, cfg.disintegrationCooldownTicks);
        assertEquals(256, cfg.disintegrationRange);
        assertEquals(4, cfg.disintegrationRadius);
        assertEquals(9999f, cfg.disintegrationDamage);
    }

    @Test
    void bundledTexturesAndAudioExistAndAreNonEmpty() throws Exception {
        Path res = Path.of("src", "main", "resources", "assets", "godwand");
        String[] required = {
                "textures/gui/disintegration_wheel.png",
                "textures/fx/disintegration_circle_crown.png",
                "textures/fx/disintegration_circle_rune.png",
                "textures/fx/disintegration_circle_seal.png",
                "textures/fx/disintegration_circle_wave.png",
                "sounds/disintegration.ogg",
                "sounds.json"
        };
        for (String rel : required) {
            Path p = res.resolve(rel);
            assertTrue(Files.exists(p), "Missing asset: " + p);
            assertTrue(Files.size(p) > 0, "Empty asset: " + p);
        }
        String soundsJson = Files.readString(res.resolve("sounds.json"));
        assertTrue(soundsJson.contains("\"disintegration\""), "sounds.json must register disintegration");
    }
}
