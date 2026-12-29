package net.godwand.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class GodWandConfigTest {
    @TempDir Path directory;

    @Test void blockDominionKeepsNineSwordRainTakesTenAndRedMovesToFifteen() {
        var previous=GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER=new GodWandConfig.Server();
            assertEquals("block_dominion",GodWandConfig.SKILL_IDS[9]);
            assertEquals("sword_rain",GodWandConfig.SKILL_IDS[10]);
            assertEquals("ice_domain",GodWandConfig.SKILL_IDS[11]);
            assertEquals(16,GodWandConfig.SKILL_IDS.length);
            assertEquals("crimson_shrine",GodWandConfig.SKILL_IDS[12]);
            assertEquals("disintegration",GodWandConfig.SKILL_IDS[15]);
            assertEquals(1200,GodWandConfig.skillCooldownTicks(10,1));
            assertEquals(GodWandConfig.SERVER.redCooldownTicks,GodWandConfig.skillCooldownTicks(16,1));
            assertEquals(16,net.godwand.skill.SkillCooldownState.RED_SLOT);
        } finally { GodWandConfig.SERVER=previous; }
    }

    @Test void iceDomainOwnsSlotEleven() {
        var previous=GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER=new GodWandConfig.Server();
            GodWandConfig.SERVER.cooldownMultiplier=1;
            assertEquals("ice_domain",GodWandConfig.SKILL_IDS[11]);
            assertEquals(16,GodWandConfig.SKILL_IDS.length);
            assertEquals("crimson_shrine",GodWandConfig.SKILL_IDS[12]);
            assertEquals(16,net.godwand.skill.SkillCooldownState.RED_SLOT);
            assertEquals(2400,GodWandConfig.skillCooldownTicks(11,1));
        } finally { GodWandConfig.SERVER=previous; }
    }

    @Test void iceConfigClamps() {
        var s=new GodWandConfig.Server();
        s.iceDomainRadiusBlocks=500;
        s.icePermanentClusters=99;
        s.iceCooldownTicks=-5;
        s.iceDomainTicks=1;
        s.iceFreezeTicks=99999;
        s.iceNearFreezeBlocks=-2;
        s.iceThawTicks=0;
        s.iceWeakTicks=99999;
        s.validate();
        assertEquals(256,s.iceDomainRadiusBlocks);
        assertEquals(12,s.icePermanentClusters);
        assertEquals(0,s.iceCooldownTicks);
        assertTrue(s.iceDomainTicks>=100);
        assertTrue(s.iceFreezeTicks<=2400);
        assertEquals(0,s.iceNearFreezeBlocks);
        assertTrue(s.iceThawTicks>=10);
        assertTrue(s.iceWeakTicks<=2400);

        s.iceDomainRadiusBlocks=0;
        s.icePermanentClusters=-1;
        s.validate();
        assertEquals(32,s.iceDomainRadiusBlocks);
        assertEquals(0,s.icePermanentClusters);
    }

    @Test void swordConfigClamps() {
        var s=new GodWandConfig.Server();
        s.swordSkySwords=20000;s.swordFissureLength=1;s.swordTargetMode="nope";s.swordDamage=Float.NaN;
        s.validate();
        assertEquals(1300,s.swordSkySwords);
        assertEquals(8,s.swordFissureLength);
        assertEquals("hostile",s.swordTargetMode);
        assertEquals(40,s.swordDamage);
    }

    @Test void skillSettingsKeepTierBoundariesZeroDamageAndGlobalScaling() {
        var previous=GodWandConfig.SERVER;
        try {
            var server=new GodWandConfig.Server();GodWandConfig.SERVER=server;
            server.damageMultiplier=.5f;server.cooldownMultiplier=2;
            server.singularityDamageMultipliers=new float[]{0,2,Float.NaN,999};
            server.singularityCooldownTicks=new int[]{0,40,-5,999};
            server.earthDrillDamageMultipliers=null;
            server.earthDrillCooldownTicks=new int[]{10};
            server.stoneCannonDamageMultipliers=new float[]{-1,Float.POSITIVE_INFINITY,3,4};
            server.supernovaDamageMultiplier=2;server.supernovaInstantKillHealthThreshold=0;
            server.validate();
            assertEquals(0,GodWandConfig.skillDamageMultiplier(1,1));
            assertEquals(1,GodWandConfig.skillDamageMultiplier(1,2));
            assertEquals(.5f,GodWandConfig.skillDamageMultiplier(1,3));
            assertEquals(.5f,GodWandConfig.skillDamageMultiplier(1,999));
            assertEquals(0,GodWandConfig.skillCooldownTicks(1,1));
            assertEquals(80,GodWandConfig.skillCooldownTicks(1,2));
            assertEquals(0,GodWandConfig.skillCooldownTicks(1,3));
            assertEquals(20,GodWandConfig.skillCooldownTicks(2,1));
            assertEquals(640,GodWandConfig.skillCooldownTicks(2,4));
            assertEquals(0,GodWandConfig.skillDamageMultiplier(4,1));
            assertEquals(.5f,GodWandConfig.skillDamageMultiplier(4,2));
            assertEquals(1,GodWandConfig.skillDamageMultiplier(3,1));
            assertEquals(0,server.supernovaInstantKillHealthThreshold);
            server.cooldownMultiplier=.1f;server.singularityCooldownTicks[0]=1;
            assertEquals(1,GodWandConfig.skillCooldownTicks(1,1));
            server.damageMultiplier=0;
            for(int skill=1;skill<=5;skill++)for(int tier=1;tier<=4;tier++)assertEquals(0,GodWandConfig.skillDamageMultiplier(skill,tier));
        } finally { GodWandConfig.SERVER=previous; }
    }

    @Test void silentGateSettingsAreBoundedAndCooldownIsRegistered() {
        var previous=GodWandConfig.SERVER;
        try {
            var s=new GodWandConfig.Server();GodWandConfig.SERVER=s;s.cooldownMultiplier=1;
            assertEquals(1200,GodWandConfig.skillCooldownTicks(7,1));
            s.gateCooldownTicks=-1;s.gateBeamDamage=Float.NaN;s.gateTargetRadius=0;s.gateTargetMode="bogus";
            s.gateBarrageTicks=0;s.gateWaitTicks=0;s.gateSkyCircles=0;s.gateCraterRadius=-3;s.validate();
            assertEquals(0,s.gateCooldownTicks);assertEquals(80,s.gateBeamDamage);assertEquals(8,s.gateTargetRadius);
            assertEquals("hostile",s.gateTargetMode);assertEquals(60,s.gateBarrageTicks);assertEquals(40,s.gateWaitTicks);
            assertEquals(8,s.gateSkyCircles);assertEquals(0,s.gateCraterRadius);
            s.gateCooldownTicks=999999;s.gateBeamDamage=2_000_000;s.gateTargetRadius=999;s.gateTargetMode="all";
            s.gateBarrageTicks=9999;s.gateWaitTicks=9999;s.gateSkyCircles=999;s.gateCraterRadius=99;s.validate();
            assertEquals(72000,s.gateCooldownTicks);assertEquals(1_000_000,s.gateBeamDamage);assertEquals(256,s.gateTargetRadius);
            assertEquals("all",s.gateTargetMode);assertEquals(600,s.gateBarrageTicks);assertEquals(1200,s.gateWaitTicks);
            assertEquals(256,s.gateSkyCircles);assertEquals(6,s.gateCraterRadius);
            s.gateTargetMode=null;s.gateBeamDamage=-5;s.validate();
            assertEquals("hostile",s.gateTargetMode);assertEquals(0,s.gateBeamDamage);
        } finally { GodWandConfig.SERVER=previous; }
    }

    @Test void blueRedClamps() {
        var previous=GodWandConfig.SERVER;
        try {
            var s=new GodWandConfig.Server();GodWandConfig.SERVER=s;s.cooldownMultiplier=1;
            assertEquals(60,GodWandConfig.skillCooldownTicks(8,1));assertEquals(80,GodWandConfig.skillCooldownTicks(net.godwand.skill.SkillCooldownState.RED_SLOT,1));
            assertEquals(80,GodWandConfig.skillCooldownTicks(9,1));
            assertEquals(1200,s.purpleCooldownTicks);assertEquals(50,s.blueReadyDamage);assertEquals(3,s.blueReadyKills);assertEquals(48,s.purpleRadius);
            s.blueReadyDamage=-1;s.purpleRadius=999;s.redRange=0;s.blueCoreDamage=Float.NaN;s.bluePullRadius=99;s.redChargeTicks=1;s.validate();
            assertTrue(s.blueReadyDamage>0);assertTrue(s.purpleRadius<=64);assertTrue(s.redRange>=8);
            assertEquals(20,s.blueCoreDamage);assertEquals(500,s.redDamage);assertEquals(9999,s.purpleDamage);assertEquals(16,s.bluePullRadius);assertEquals(10,s.redChargeTicks);
            assertTrue(s.blueTerrainDamage&&s.redTerrainDamage&&s.purpleTerrainDamage);
        } finally { GodWandConfig.SERVER=previous; }
    }

    @Test void olderPacksGainPerSkillAndChargeTierSettingsWithoutLosingExistingValues() throws Exception {
        Path file=directory.resolve("server.json");
        Files.writeString(file,"{\"damageMultiplier\":0.5,\"atomicDamage\":123,\"earthDrillTerrainDamage\":false}");
        GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
        var saved=com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(3,saved.getAsJsonArray("singularityDamageMultipliers").size());
        assertEquals(4,saved.getAsJsonArray("earthDrillCooldownTicks").size());
        assertEquals(4,saved.getAsJsonArray("stoneCannonDamageMultipliers").size());
        assertEquals(900,saved.get("supernovaCooldownTicks").getAsInt());
        assertEquals(1200,saved.get("atomicCooldownTicks").getAsInt());
        assertEquals(0.5,saved.get("damageMultiplier").getAsDouble());
        assertEquals(123,saved.get("atomicDamage").getAsInt());
        assertFalse(saved.get("earthDrillTerrainDamage").getAsBoolean());
    }

    @Test void upgradesOldConfigOnDiskWithoutReplacingUserValuesOrUnknownKeys() throws Exception {
        Path file=directory.resolve("godwand-server.json");
        Files.writeString(file,"{\"damageMultiplier\":2.5,\"supernovaTerrainDamage\":false,\"packNote\":\"keep\"}");
        GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
        var saved=com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertTrue(saved.has("atomicTerrainDamage"));
        assertTrue(saved.has("earthDrillBlockLift"));
        assertEquals(2.5,saved.get("damageMultiplier").getAsDouble());
        assertFalse(saved.get("supernovaTerrainDamage").getAsBoolean());
        assertEquals("keep",saved.get("packNote").getAsString());
        String upgraded=Files.readString(file);
        GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
        assertEquals(upgraded,Files.readString(file));
    }

    @Test void oldFilesAreLaidOutShortAndGroupedKeepingEveryValue() throws Exception {
        Path file = directory.resolve("godwand-server.json");
        Files.writeString(file, "{\n  \"gateBeamDamage\": 12,\n  \"earthDrillCooldownTicks\": [\n    1,\n    2,\n    3,\n    4\n  ],\n  \"packOption\": \"keep\"\n}\n");
        var server = GodWandConfig.read(file, GodWandConfig.Server.class, new GodWandConfig.Server());
        assertEquals(12, server.gateBeamDamage);
        assertArrayEquals(new int[]{1, 2, 3, 4}, server.earthDrillCooldownTicks);
        String text = Files.readString(file);
        assertTrue(text.contains("\"earthDrillCooldownTicks\": [1, 2, 3, 4],"), "a list on one line");
        assertTrue(text.contains("\"gateBeamDamage\": 12"), "the player's value kept");
        assertTrue(text.contains("\"packOption\": \"keep\""), "a modpack's key kept");
        assertTrue(text.indexOf("earthDrillCooldownTicks") < text.indexOf("earthDrillTerrainDamage") && text.indexOf("earthDrillBlockLift") < text.indexOf("stoneCannonCooldownTicks"), "one skill's settings together");
        assertTrue(text.contains("\n\n  \"gateCooldownTicks\""), "a blank line before each skill");
        long lines = text.lines().count();
        // 1.6.0 adds Purple and the safety switches; 1.7.0 adds Block Dominion; 1.9.0 the Ice Domain, 1.10 adds Shrine and Horizon settings, 1.11 Ea, 1.12 the ki kit.
        assertTrue(lines < 185, "short: " + lines + " lines");
        // A second load finds nothing to change.
        GodWandConfig.read(file, GodWandConfig.Server.class, new GodWandConfig.Server());
        assertEquals(text, Files.readString(file));
    }

    @Test void terrainPresetsDisableFugaBlockDamageWhenLoaded() throws Exception {
        var previous = GodWandConfig.SERVER;
        try {
            Path file = directory.resolve("godwand-server.json");
            for (String preset : new String[]{"preserve-terrain.json", "reversible-block-effects.json"}) {
                Path source = Path.of("..", "docs", "config-presets", preset);
                Files.writeString(file, Files.readString(source));
                GodWandConfig.loadServer(directory);
                assertFalse(GodWandConfig.SERVER.fugaTerrainDamage, preset);
                // Every skill's block damage, so a new skill cannot be left out of the presets again (Fuga 1.4.3, Silent Gate 1.5.0).
                for (var field : GodWandConfig.Server.class.getFields())
                    if (field.getName().matches(".+Terrain(Damage)?")) assertFalse(field.getBoolean(GodWandConfig.SERVER), preset + " " + field.getName());
            }
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }

    @Test void atomicDamageDefaultsMigrateFromPartialConfigsAndRejectInvalidValues() throws Exception {
        Path file=directory.resolve("server.json"); Files.writeString(file,"{\"atomicTerrainRadius\":32}");
        var server=GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
        assertEquals(9999,server.atomicDamage); assertEquals(15,server.atomicShockwaveDamage);
        server.atomicDamage=Float.NaN; server.atomicShockwaveDamage=Float.POSITIVE_INFINITY; server.validate();
        assertEquals(9999,server.atomicDamage); assertEquals(15,server.atomicShockwaveDamage);
        server.atomicDamage=-1; server.atomicShockwaveDamage=2_000_000; server.validate();
        assertEquals(0,server.atomicDamage); assertEquals(1_000_000,server.atomicShockwaveDamage);
    }

    @Test
    void partialFilesKeepDefaultsAndInvalidNumbersAreBounded() throws Exception {
        Path file = directory.resolve("client.json");
        Files.writeString(file, "{\"cameraShake\":0,\"bloomDownsample\":999,\"bloomStrength\":-5}");
        var client = GodWandConfig.read(file, GodWandConfig.Client.class, new GodWandConfig.Client());
        client.validate();
        assertTrue(client.postEffects && client.impactFrames && client.targetMarker);
        assertTrue(client.skillHud && client.dominionGuide);
        client.skillHud = false;
        assertTrue(client.dominionGuide, "Controls Guide toggle must stay independent from Skill HUD");
        assertEquals(0, client.cameraShake);
        assertEquals(8, client.bloomDownsample);
        assertEquals(0, client.bloomStrength);
        client.cameraShake = Float.NaN;
        client.validate();
        assertEquals(1, client.cameraShake);
        var server = new GodWandConfig.Server();
        server.supernovaTerrainRadius = Integer.MAX_VALUE;
        server.supernovaMaxDisplays = -1;
        server.cooldownMultiplier = Float.POSITIVE_INFINITY;
        server.validate();
        assertEquals(180, server.supernovaTerrainRadius);
        assertEquals(0, server.supernovaMaxDisplays);
        assertEquals(1, server.cooldownMultiplier);
    }

    @Test
    void permanentInstinctSurvivesClamping() {
        assertTrue(new GodWandConfig.Client().instinctStepUp);
        var server = new GodWandConfig.Server();
        assertTrue(server.instinctDodgeKill);
        server.instinctTicks = 0;
        server.validate();
        assertEquals(0, server.instinctTicks);
        server.instinctTicks = 50;
        server.validate();
        assertEquals(100, server.instinctTicks);
    }

    @Test
    void brokenServerConfigMustNotEnableDefaultTerrainDestruction() throws Exception {
        Path file=directory.resolve("server.json");
        Files.writeString(file,"{\"atomicTerrainDamage\":false,broken}");
        assertThrows(IllegalStateException.class,() -> GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server()));
        assertTrue(Files.readString(file).contains("false"));
    }

    @Test
    void defaultsAreWrittenAndBrokenUserFilesArePreserved() throws Exception {
        Path file = directory.resolve("client.json");
        var defaults = new GodWandConfig.Client();
        GodWandConfig.read(file, GodWandConfig.Client.class, defaults);
        assertTrue(Files.readString(file).contains("impactFrames"));
        Files.writeString(file, "{broken");
        assertSame(defaults, GodWandConfig.read(file, GodWandConfig.Client.class, defaults));
        assertEquals("{broken", Files.readString(file));
    }

    @Test
    void serverSettingsScaleCooldownAndTerrainWithoutChangingDamageRange() {
        var previous = GodWandConfig.SERVER;
        try {
            GodWandConfig.SERVER = new GodWandConfig.Server();
            GodWandConfig.SERVER.cooldownMultiplier = 2;
            GodWandConfig.SERVER.supernovaTerrainRadius = 32;
            GodWandConfig.SERVER.supernovaMaxDisplays = 256;
            var task = new net.godwand.skill.SupernovaManager.SupernovaTask(null, null,
                    net.minecraft.core.BlockPos.ZERO, net.minecraft.world.phys.Vec3.ZERO);
            assertEquals(40, GodWandConfig.cooldownTicks(20));
            assertEquals(32, task.terrainRadius);
            assertEquals(32, task.maxRadius);
            assertEquals(256, task.displayLimit);
            assertEquals(96, task.blastRadius);
        } finally {
            GodWandConfig.SERVER = previous;
        }
    }

    @Test
    void wandSkinAutoSelectsThematicModelOrRespectsManualOverride() {
        var client = new GodWandConfig.Client();
        client.wandSkin = WandSkin.AUTO;
        assertEquals(WandSkin.DEFAULT, client.getActiveSkin(0));
        assertEquals(WandSkin.DEFAULT, client.getActiveSkin(1));
        assertEquals(WandSkin.AQUA_HEARTIA, client.getActiveSkin(2));
        assertEquals(WandSkin.DEFAULT, client.getActiveSkin(3));
        assertEquals(WandSkin.AQUA_HEARTIA, client.getActiveSkin(4));
        assertEquals(WandSkin.SHADOW_BLADE, client.getActiveSkin(5));
        assertEquals(WandSkin.SILENT_WITCH, client.getActiveSkin(7));

        client.wandSkin = WandSkin.AQUA_HEARTIA;
        assertEquals(WandSkin.AQUA_HEARTIA, client.getActiveSkin(0));
        assertEquals(WandSkin.AQUA_HEARTIA, client.getActiveSkin(3));

        client.wandSkin = WandSkin.SHADOW_BLADE;
        assertEquals(WandSkin.SHADOW_BLADE, client.getActiveSkin(1));

        client.wandSkin = WandSkin.FIST;
        assertEquals(WandSkin.FIST, client.getActiveSkin(0));
        assertEquals(WandSkin.FIST, client.getActiveSkin(7));
        assertEquals(WandSkin.FIST, WandSkin.fromId("fist"));
    }

    @Test
    void dimensionBlacklistChecksCorrectly() {
        var server = new GodWandConfig.Server();
        assertTrue(server.isDimensionAllowed("minecraft:overworld"));
        server.dimensionBlacklist.add("minecraft:the_end");
        assertTrue(server.isDimensionAllowed("minecraft:overworld"));
        assertFalse(server.isDimensionAllowed("minecraft:the_end"));
    }

    @Test
    void disabledSkillsAcceptsIdsDisplayNamesAndCaseVariants() {
        var server = new GodWandConfig.Server();
        server.disabledSkills.add("I am Atomic");
        server.disabledSkills.add("Block Dominion");
        server.disabledSkills.add("FUGA");
        server.disabledSkills.add("godwand:silent-gate");
        server.disabledSkills.add("  spatial path ");
        server.disabledSkills.add("Blue");
        server.disabledSkills.add("Sword Rain");
        server.disabledSkills.add("not_a_real_skill");
        server.validate();
        assertTrue(server.skillDisabled(0)); // spatial_path
        assertFalse(server.skillDisabled(1)); // singularity
        assertTrue(server.skillDisabled(5)); // atomic
        assertTrue(server.skillDisabled(6)); // fuga
        assertTrue(server.skillDisabled(7)); // silent_gate
        assertTrue(server.skillDisabled(8)); // purple
        assertTrue(server.skillDisabled(9)); // block_dominion
        assertTrue(server.skillDisabled(10)); // sword_rain
        // Disabling every skill falls back to 0 so the wand stays usable.
        server.disabledSkills.clear();
        for (String id : GodWandConfig.SKILL_IDS) server.disabledSkills.add(id);
        assertEquals(0, server.disabledMask());
    }

    @Test
    void blockDominionWingBalanceConfigsDefaultAndClampCleanly() {
        var server = new GodWandConfig.Server();
        assertEquals(0, server.blockDominionWingMaxTicks);
        assertEquals(62.0f, server.blockDominionWingMaxSpeedBps, 1e-6f);
        assertTrue(server.blockDominionLandingCooldown);
        assertFalse(server.blockDominionAllowUnbreakable);
        server.blockDominionWingMaxTicks = -50;
        server.blockDominionWingMaxSpeedBps = 5.0f;
        server.validate();
        assertEquals(0, server.blockDominionWingMaxTicks);
        assertEquals(20.0f, server.blockDominionWingMaxSpeedBps, 1e-6f);
        server.blockDominionWingMaxTicks = 999_999;
        server.blockDominionWingMaxSpeedBps = 500.0f;
        server.validate();
        assertEquals(72000, server.blockDominionWingMaxTicks);
        assertEquals(100.0f, server.blockDominionWingMaxSpeedBps, 1e-6f);
        server.blockDominionWingMaxSpeedBps = Float.NaN;
        server.validate();
        assertEquals(62.0f, server.blockDominionWingMaxSpeedBps, 1e-6f);
    }

    @Test
    void cutsceneWingsClientConfigDefaultsMigratesAndPersists() throws Exception {
        var def = new GodWandConfig.Client();
        assertFalse(def.dominionCutsceneWings);

        Path file = directory.resolve("client.json");
        Files.writeString(file, "{\"dominionWingPerch\":false}");
        var migrated = GodWandConfig.read(file, GodWandConfig.Client.class, new GodWandConfig.Client());
        assertFalse(migrated.dominionCutsceneWings);
        assertFalse(migrated.dominionWingPerch);
        var saved = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertTrue(saved.has("dominionCutsceneWings"));
        assertFalse(saved.get("dominionCutsceneWings").getAsBoolean());

        Files.writeString(file, "{\"dominionCutsceneWings\":true}");
        var enabled = GodWandConfig.read(file, GodWandConfig.Client.class, new GodWandConfig.Client());
        assertTrue(enabled.dominionCutsceneWings);
    }
}
