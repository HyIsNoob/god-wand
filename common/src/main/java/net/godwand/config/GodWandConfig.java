package net.godwand.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.godwand.GodWandMod;
import net.godwand.item.SkillModes;
import net.godwand.platform.Services;
import net.minecraft.util.Mth;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class GodWandConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Gson COMPACT_JSON = new Gson();
    public static Client CLIENT = new Client();
    public static Server SERVER = new Server();

    public static final class Client {
        public WandSkin wandSkin = WandSkin.AUTO;
        /** VFX quality preset: false = Full (default), true = Lite (simpler floor/snowflake shaders, fewer mist/snow/debris layers, lightweight post-FX). */
        public boolean liteVfx = false;
        public boolean postEffects = true;
        public boolean impactFrames = true;
        public boolean cameraFov = true;
        public boolean skyBlackout = true;
        public boolean targetMarker = true;
        public boolean atomicCutscene = true;
        public boolean fugaCutscene = true;
        public boolean gateCutscene = true;
        public boolean swordCutscene = true;
        /** 0: third person while the dodge state is on; 1: first person, the camera tilts toward each dodge. */
        public int instinctCamera = 0;
        public boolean instinctStepUp = true;
        public boolean kiCutscene = true;
        public boolean enumaCamera = true;
        public boolean crimsonCutscene = true, crimsonShoulder = true, cleaveShoulder = true; public boolean iceCutscene = true;
        /** Ice Domain's moves get short camera shots (the frost aura framed from outside when its hold starts standing still). */
        public boolean iceMoveCameras = true;
        /** Switch to third person while casting Blue/Red, and back after (owner, 2026-11-20). */
        public boolean blueRedThirdPerson = false;
        /** Purple's own cutscene switch (the screen's Cutscenes switch sets this and the others). */
        public boolean purpleCutscene = true;
        /** The mod's own sounds (godwand:*), 0..1, on top of the game's own volume sliders. */
        public float soundVolume = 1; public float domainBgmVolume = 1;
        /** The Blue/Red rings round the crosshair and Block Dominion reserve gauge. */
        public boolean skillHud = true;
        /** Compact Block Dominion controls cheat-sheet in the corner (independent from skillHud). */
        public boolean dominionGuide = true;
        /** Idle midair flight stance: ON = Hover Perch (platform + furled wings), OFF = full-size active wingbeats. */
        public boolean dominionWingPerch = true;
        /** Wings Auto-Defense: when OFF, Block Wings stay intact while flying instead of breaking off to parry/intercept (ground orbiting blocks still auto-defend). */
        public boolean dominionAutoDefense = true;
        /** Cutscene Wings: when ON, active Block Wings stay spread behind you during skill cutscenes (Atomic, Fuga, Silent Gate, Sword Rain, Hollow Nuke). */
        public boolean dominionCutsceneWings = false;
        /** The bare hand in first person for Purple and Fuga (off: the wand, as for the other skills). */
        public boolean bareHand = true;
        /** A fully charged Red throws its shooter back. */
        public boolean redRecoil = true;
        public boolean cutscenes() { return atomicCutscene && fugaCutscene && gateCutscene && purpleCutscene && swordCutscene && iceCutscene && enumaCamera && crimsonCutscene && crimsonShoulder && cleaveShoulder; }
        public void cutscenes(boolean on) { atomicCutscene = fugaCutscene = gateCutscene = purpleCutscene = swordCutscene = iceCutscene = crimsonShoulder = cleaveShoulder = enumaCamera = crimsonCutscene = on; }
        public float cameraShake = 1;
        public float bloomStrength = .85f;
        public int bloomDownsample = 4;

        public WandSkin getActiveSkin(int skillMode) {
            if (wandSkin != null && wandSkin != WandSkin.AUTO) return wandSkin;
            return switch (skillMode) {
                case 2, 4 -> WandSkin.AQUA_HEARTIA;
                case 5 -> WandSkin.SHADOW_BLADE;
                case 7 -> WandSkin.SILENT_WITCH;
                case 9 -> WandSkin.COMMAND_STAFF;
                case net.godwand.item.GodWandItem.MODE_ENUMA_ELISH -> WandSkin.FIST;
                default -> WandSkin.DEFAULT;
            };
        }

        public void validate() {
            if (wandSkin == null) wandSkin = WandSkin.AUTO;
            cameraShake = finiteClamp(cameraShake, 0, 1, 1);
            bloomStrength = finiteClamp(bloomStrength, 0, 1.5f, .85f);
            bloomDownsample = Mth.clamp(bloomDownsample, 2, 8);
            soundVolume = finiteClamp(soundVolume, 0, 1, 1); domainBgmVolume = finiteClamp(domainBgmVolume, 0, 1, 1);
        }
    }

    /** Each skill's name in commands and settings, by its mode number. */
    public static final String[] SKILL_IDS = {"spatial_path", "singularity", "earth_drill", "supernova", "stone_cannon", "atomic", "fuga", "silent_gate", "purple", "block_dominion", "sword_rain", "ice_domain", "crimson_shrine", "enuma_elish", "ki", "disintegration"};

    /** Resolves a skill name from config or commands (accepts canonical IDs, display names, spaces, hyphens, or godwand: prefix). */
    public static int resolveSkillMode(String raw) {
        if (raw == null) return -1;
        String cleaned = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (cleaned.startsWith("godwand:")) cleaned = cleaned.substring("godwand:".length()).trim();
        if (cleaned.isEmpty()) return -1;
        String snake = cleaned.replaceAll("[\\s\\-]+", "_").replaceAll("_+", "_");
        String compact = snake.replace("_", "");
        for (int m = 0; m < SKILL_IDS.length; m++) {
            if (SKILL_IDS[m].equals(snake) || SKILL_IDS[m].replace("_", "").equals(compact)) return m;
        }
        return switch (compact) {
            case "spatial" -> 0;
            case "drill" -> 2;
            case "cannon" -> 4;
            case "iamatomic" -> 5;
            case "gate" -> 7;
            case "bluered", "blue", "red", "hollowpurple" -> 8;
            case "dominion", "blocks" -> 9;
            case "sword" -> 10;
            case "ea" -> net.godwand.item.GodWandItem.MODE_ENUMA_ELISH;
            default -> -1;
        };
    }

    public static final class Server {
        // Grouped by skill: the file is written in this order, a blank line between skills (see format).
        public int cooldownDefaultsVersion = 4;
        public float cooldownMultiplier = 1;
        public float damageMultiplier = 1;
        /** Master switch over every skill's own terrain damage (owner, 2026-11-20: one switch for servers). */
        public boolean terrainDamage = true;
        public boolean terrain(boolean skill) { return terrainDamage && skill; }
        /** Spells hurting other players. */
        public boolean pvp = true;
        /** Also respect vanilla friendly-fire restrictions when this extra protection is off. */
        public boolean protectTeammates = true;
        /** Who spells hurt and push: "all"; "no_pets" (spares tamed and leashed mobs); "hostile" (monsters only). Other
         *  players follow pvp. */
        public String spellTargets = "no_pets";
        /** Skills taken out of every wand on this server (owner, 2026-11-21), by skill ID or display name: they cannot be chosen or cast. */
        public List<String> disabledSkills = new ArrayList<>();
        /** Bit n set: skill n is disabled. Never every skill (a wand with nothing left would be useless). */
        public int disabledMask() {
            int mask = 0;
            if (disabledSkills != null) {
                for (String name : disabledSkills) {
                    int m = resolveSkillMode(name);
                    if (SkillModes.available(m)) mask |= 1 << m;
                }
            }
            return mask == SkillModes.MASK ? 0 : mask;
        }
        public boolean skillDisabled(int mode) { return !SkillModes.available(mode) || (disabledMask() >> mode & 1) != 0; }

        public int spatialPathCooldownTicks = 20;

        public int[] singularityCooldownTicks = {60,120,200};
        public float[] singularityDamageMultipliers = {1,1,1};

        public int[] earthDrillCooldownTicks = {80,140,220,320};
        public float[] earthDrillDamageMultipliers = {1,1,1,1};
        public boolean earthDrillTerrainDamage = true;
        public boolean earthDrillBlockLift = true;

        public int[] stoneCannonCooldownTicks = {40,80,140,220};
        public float[] stoneCannonDamageMultipliers = {1,1,1,1};
        public boolean stoneCannonTerrainDamage = true;

        public int supernovaCooldownTicks = 900;
        public float supernovaDamageMultiplier = 1;
        public float supernovaInstantKillHealthThreshold = 50;
        public boolean supernovaTerrainDamage = true;
        public boolean supernovaBlockLift = true;
        public int supernovaTerrainRadius = 120;
        public int supernovaMaxDisplays = 1800;

        public int atomicCooldownTicks = 1200;
        public float atomicDamage = 9999;
        public float atomicShockwaveDamage = 15;
        public boolean atomicTerrainDamage = true;
        public int atomicTerrainRadius = 98;

        public float rendDamage = 12, rendFinalDamage = 24, rendDomainDamage = 16;
        public float cleaveDamage = 22, pursuitDamage = 7, chainDamage = 9;
        public float worldSlashDamage = 1500, shrineDamage = 6;
        public float horizonDamage = 0;
        public int shrineCooldownTicks = -1;
        public int horizonCooldownTicks = 1800;
        public int horizonDomainTicks = 400;
        public int shrineDomainTicks = 600;
        public int worldCooldownTicks = -1;
        public int rendCooldownTicks = 80, cleaveCooldownTicks = 120;
        public boolean rendTerrain = true;
        public boolean cleaveTerrain = true;
        public boolean worldSlashTerrain = true;
        public boolean worldSlashUnbreakable = false;
        public boolean shrineTerrain = true;
        public int fugaCooldownTicks = 1200;
        public float fugaDamage = 9999;
        public float fugaShockwaveDamageMultiplier = .08f;
        public boolean fugaIgniteEntities = true;
        public boolean fugaShockwaveKnockback = true;
        public boolean fugaSlowness = true;
        public boolean fugaTerrainDamage = true;
        public int fugaTerrainRadius = (int)net.godwand.skill.FugaSequence.RADIUS;

        public float kiBeamDamage = 60;
        public boolean kiBeamTerrain = true;
        public int kiTeleportRange = 192;
        public int kiTeleportCooldownTicks = 0;
        public int kiBeamCooldownTicks = 0;
        /** 0: stays on until the caster turns it off. */
        public int instinctTicks = 1200;
        public int instinctCooldownTicks = 1200;
        public boolean instinctDodgePlayers = true;
        public boolean instinctDodgeKill = true;
        public float kiBombDamage = 1200;
        public int kiBombRadius = 20;
        public boolean kiBombTerrain = true;
        public int kiBombCooldownTicks = 1800;

        public int disintegrationCooldownTicks = 600;
        public int disintegrationRange = 192;
        public int disintegrationRadius = 18;
        public float disintegrationDamage = 9999;
        public boolean disintegrationTerrain = true;

        public int gateCooldownTicks = 1200;
        public float gateBeamDamage = 80;
        public String gateTargetMode = "hostile";
        public int gateTargetRadius = 160;
        public int gateBarrageTicks = 400;
        public int gateWaitTicks = 139;
        public int gateSkyCircles = 220;
        public boolean gateTerrainDamage = true;
        public int gateCraterRadius = 3;

        public int swordCooldownTicks = 1200;
        public float swordDamage = 40;
        public float swordFinisherDamage = 9999;
        public int swordFinisherRadius = 24;
        public String swordTargetMode = "hostile";
        public int swordTargetRadius = 224;
        public int swordWaitTicks = 139;
        public int swordSkySwords = 1200;  // owner, 2026-11-24: the wall was too crowded
        public boolean swordTerrainDamage = true;
        public int swordFissureLength = 160;

        public int enumaCooldownTicks = 1800;
        public int enumaLength = 240;
        public int enumaWidth = 112;
        public boolean enumaTerrain = true;
        public int enumaTerrainBudget = 8192;
        public float enumaDamage = 84;
        public float enumaFinalDamage = 360;

        public int iceCooldownTicks = 2400;
        public int iceDomainRadiusBlocks = 160;   // (owner, 2026-12-06: much wider)
        public int iceDomainTicks = 1200;
        public int iceFreezeTicks = 300;
        public int iceNearFreezeBlocks = 4;
        /** Ice Domain: how fast time runs under its dome, 0 stopped .. 1 normal (owner, 2026-12-09). */
        public float iceTimeScale = 0f;
        public int iceThawTicks = 60;
        public int iceWeakTicks = 200;
        public boolean iceTerrainDamage = true;
        public int icePermanentClusters = 5;
        /** (owner, 2026-12-06) The dive, the slash and the aura without a domain up: left click, sneak + left click, held right click (sneak +
         *  right click then casts the domain). */
        public boolean iceMovesWithoutDomain = true;   // (owner, 2026-12-07: on by default, on the config screen)
        /** The dragon dive inside your own domain (left click): its cooldown and damage. */
        public int iceDiveCooldownTicks = 80;
        public float iceDiveDamage = 24;
        /** Frost aura (hold right click in your domain): reach in blocks, damage per pulse (5 a second), cooldown after letting go. */
        public int iceAuraRadius = 16;
        public float iceAuraDamage = 2;
        public int iceAuraCooldownTicks = 120;
        public int iceSlashCooldownTicks = 400;
        public float iceSlashDamage = 40;

        public int blueCooldownTicks = 60;
        public int redCooldownTicks = 80;
        public int purpleCooldownTicks = 1200;
        public float blueReadyDamage = 50;
        public int blueReadyKills = 3;
        public float blueCoreDamage = 20;
        public int bluePullRadius = 8;
        public int blueEatRadius = 5;
        public int blueChargeTicks = 160;
        /** How long a ready Blue hangs after it is let go (owner, 2026-11-20: 15 s was far too long; 8 s). */
        public int blueAnchorTicks = 160;
        public int redChargeTicks = 50;
        public float redDamage = 500;
        public int redRange = 100;
        public int redTunnelRadius = 2;
        public int redCraterRadius = 5;
        public int purpleRadius = 48;
        public float purpleDamage = 9999;
        public boolean blueTerrainDamage = true;
        public boolean redTerrainDamage = true;
        public boolean purpleTerrainDamage = true;
        /** Red into an unready Blue (or an early Red) makes the small Purple; off, Red passes the Blue by. */
        public boolean smallPurple = true;
        public float smallPurpleStrength = 1;
        /** How far a ready Blue reaches out to catch a passing Red, in blocks. */
        public float purpleAssist = 2;
        /** The cutscene Purple needs a fully charged Red (otherwise any Red into a ready Blue). */
        public boolean purpleNeedsFullRed = true;

        public int blockDominionCooldownTicks = 80;
        public int blockDominionCapacity = 48;
        public float blockDominionDamage = 45;
        public float blockDominionBlastRadius = 2.5f;
        public float blockDominionCraterRadius = 1.8f;
        public float blockDominionProjectileSpeed = 3.2f;
        public boolean blockDominionTerrainDamage = true;
        /** Maximum continuous Block Wings flight duration in ticks (0 = unlimited; e.g. 200 = 10 s for PvP balance). */
        public int blockDominionWingMaxTicks = 0;
        /** Maximum Block Wings flight speed in blocks per second; 62 preserves the original 3.1 blocks/tick dive cap. */
        public float blockDominionWingMaxSpeedBps = 62.0f;
        /** Trigger Block Dominion cooldown immediately when slamming down from Block Wings (Hero Landing / Meteor Dive). */
        public boolean blockDominionLandingCooldown = true;
        /** Allow Block Dominion to lift and throw unbreakable full blocks such as Bedrock and Barrier (false by default for Survival safety). */
        public boolean blockDominionAllowUnbreakable = false;

        public List<String> dimensionBlacklist = new ArrayList<>();

        public boolean isDimensionBlacklisted(String dimensionId) { return !isDimensionAllowed(dimensionId); }
        public boolean isDimensionAllowed(String dimensionId) { return dimensionBlacklist==null||!dimensionBlacklist.contains(dimensionId); }

        public void validate() {
            spatialPathCooldownTicks=Mth.clamp(spatialPathCooldownTicks,0,72000);
            supernovaCooldownTicks=Mth.clamp(supernovaCooldownTicks,0,72000);
            atomicCooldownTicks=Mth.clamp(atomicCooldownTicks,0,72000);
            rendDamage=finiteClamp(rendDamage,0,5000,12);
        rendFinalDamage=finiteClamp(rendFinalDamage,0,5000,24);
        rendDomainDamage=finiteClamp(rendDomainDamage,0,5000,16);
        cleaveDamage=finiteClamp(cleaveDamage,0,5000,22);
        pursuitDamage=finiteClamp(pursuitDamage,0,5000,7);
        chainDamage=finiteClamp(chainDamage,0,5000,9);
        worldSlashDamage=finiteClamp(worldSlashDamage,0,50000,1500);
        shrineDamage=finiteClamp(shrineDamage,0,5000,6);
        horizonDamage=finiteClamp(horizonDamage,0,5000,0);
        shrineCooldownTicks=Mth.clamp(shrineCooldownTicks,-1,72000);
        horizonCooldownTicks=Mth.clamp(horizonCooldownTicks,0,72000);
        horizonDomainTicks=Mth.clamp(horizonDomainTicks,100,7200);
        shrineDomainTicks=Mth.clamp(shrineDomainTicks,100,7200);
        kiBeamDamage=finiteClamp(kiBeamDamage,0,50000,60);
        kiTeleportRange=Mth.clamp(kiTeleportRange,8,256);
        instinctTicks=instinctTicks<=0?0:Mth.clamp(instinctTicks,100,72000);
        instinctCooldownTicks=Mth.clamp(instinctCooldownTicks,0,72000);
        kiTeleportCooldownTicks=Mth.clamp(kiTeleportCooldownTicks,0,72000);
        kiBeamCooldownTicks=Mth.clamp(kiBeamCooldownTicks,0,72000);
        kiBombDamage=finiteClamp(kiBombDamage,0,50000,1200);
        kiBombRadius=Mth.clamp(kiBombRadius,4,48);
        kiBombCooldownTicks=Mth.clamp(kiBombCooldownTicks,0,72000);
        disintegrationCooldownTicks=Mth.clamp(disintegrationCooldownTicks,0,72000);
        disintegrationRange=Mth.clamp(disintegrationRange,16,256);
        disintegrationRadius=Mth.clamp(disintegrationRadius,4,48);
        disintegrationDamage=finiteClamp(disintegrationDamage,0,1_000_000,9999);
        worldCooldownTicks=Mth.clamp(worldCooldownTicks,-1,72000);
        rendCooldownTicks=Mth.clamp(rendCooldownTicks,0,1200);
        cleaveCooldownTicks=Mth.clamp(cleaveCooldownTicks,0,1200);
        fugaCooldownTicks=Mth.clamp(fugaCooldownTicks,0,72000);
            fugaTerrainRadius=Mth.clamp(fugaTerrainRadius,0,64);
            fugaDamage=finiteClamp(fugaDamage,0,1_000_000,9999);
            gateCooldownTicks=Mth.clamp(gateCooldownTicks,0,72000);
            gateBeamDamage=finiteClamp(gateBeamDamage,0,1_000_000,80);
            gateTargetRadius=Mth.clamp(gateTargetRadius,8,256);
            if(!"hostile".equals(gateTargetMode)&&!"all".equals(gateTargetMode))gateTargetMode="hostile";
            gateBarrageTicks=Mth.clamp(gateBarrageTicks,60,600);
            gateWaitTicks=Mth.clamp(gateWaitTicks,40,1200);
            gateSkyCircles=Mth.clamp(gateSkyCircles,8,256);
            gateCraterRadius=Mth.clamp(gateCraterRadius,0,6);
            swordCooldownTicks=Mth.clamp(swordCooldownTicks,0,72000);
            swordDamage=finiteClamp(swordDamage,0,1_000_000,40);
            swordFinisherDamage=finiteClamp(swordFinisherDamage,0,1_000_000,9999);
            swordFinisherRadius=Mth.clamp(swordFinisherRadius,0,48);
            if(!"hostile".equals(swordTargetMode)&&!"all".equals(swordTargetMode))swordTargetMode="hostile";
            swordTargetRadius=Mth.clamp(swordTargetRadius,8,256);
            swordWaitTicks=Mth.clamp(swordWaitTicks,40,1200);
            swordSkySwords=Mth.clamp(swordSkySwords,500,1300);  // owner, 2026-11-24: fewer portals, further apart (a saved 1800 comes down too)
            swordFissureLength=Mth.clamp(swordFissureLength,8,160);
            iceCooldownTicks=Mth.clamp(iceCooldownTicks,0,72000);
            enumaCooldownTicks=Mth.clamp(enumaCooldownTicks,0,72000);
            enumaLength=Mth.clamp(enumaLength,16,400);
            enumaWidth=Mth.clamp(enumaWidth,8,160);
            enumaTerrainBudget=Mth.clamp(enumaTerrainBudget,0,65536);
            enumaDamage=finiteClamp(enumaDamage,0,5000,84);
            enumaFinalDamage=finiteClamp(enumaFinalDamage,0,50000,360);
            iceDomainRadiusBlocks=Mth.clamp(iceDomainRadiusBlocks,32,256);
            iceDomainTicks=Mth.clamp(iceDomainTicks,100,7200);
            iceFreezeTicks=Mth.clamp(iceFreezeTicks,40,2400);
            iceNearFreezeBlocks=Mth.clamp(iceNearFreezeBlocks,0,16);
            iceTimeScale=finiteClamp(iceTimeScale,0,1,0);
            iceThawTicks=Mth.clamp(iceThawTicks,10,600);
            iceWeakTicks=Mth.clamp(iceWeakTicks,0,2400);
            icePermanentClusters=Mth.clamp(icePermanentClusters,0,12);
            iceDiveCooldownTicks=Mth.clamp(iceDiveCooldownTicks,0,1200);
            iceDiveDamage=finiteClamp(iceDiveDamage,0,1_000_000,24);
            iceAuraRadius=Mth.clamp(iceAuraRadius,4,48);
            iceAuraDamage=finiteClamp(iceAuraDamage,0,1_000_000,2);
            iceAuraCooldownTicks=Mth.clamp(iceAuraCooldownTicks,0,1200);
            iceSlashCooldownTicks=Mth.clamp(iceSlashCooldownTicks,0,2400);
            iceSlashDamage=finiteClamp(iceSlashDamage,0,1_000_000,40);
            fugaShockwaveDamageMultiplier=finiteClamp(fugaShockwaveDamageMultiplier,0,1000,.08f);
            blueCooldownTicks=Mth.clamp(blueCooldownTicks,0,72000);
            redCooldownTicks=Mth.clamp(redCooldownTicks,0,72000);
            purpleCooldownTicks=Mth.clamp(purpleCooldownTicks,0,72000);
            blueReadyDamage=finiteClamp(blueReadyDamage,1,1_000_000,50);
            blueReadyKills=Mth.clamp(blueReadyKills,1,1000);
            blueCoreDamage=finiteClamp(blueCoreDamage,0,1_000_000,20);
            bluePullRadius=Mth.clamp(bluePullRadius,2,16);
            blueEatRadius=Mth.clamp(blueEatRadius,0,8);
            blueChargeTicks=Mth.clamp(blueChargeTicks,20,600);
            blueAnchorTicks=Mth.clamp(blueAnchorTicks,20,1200);
            redChargeTicks=Mth.clamp(redChargeTicks,10,200);
            redDamage=finiteClamp(redDamage,0,1_000_000,500);
            redRange=Mth.clamp(redRange,8,160);
            redTunnelRadius=Mth.clamp(redTunnelRadius,0,4);
            redCraterRadius=Mth.clamp(redCraterRadius,0,8);
            purpleRadius=Mth.clamp(purpleRadius,0,64);
            purpleDamage=finiteClamp(purpleDamage,0,1_000_000,9999);
            blockDominionCooldownTicks=Mth.clamp(blockDominionCooldownTicks,0,72000);
            blockDominionCapacity=Mth.clamp(blockDominionCapacity,4,96);
            blockDominionDamage=finiteClamp(blockDominionDamage,0,1_000_000,45);
            blockDominionBlastRadius=finiteClamp(blockDominionBlastRadius,0,16,2.5f);
            blockDominionCraterRadius=finiteClamp(blockDominionCraterRadius,0,8,1.8f);
            blockDominionProjectileSpeed=finiteClamp(blockDominionProjectileSpeed,0.5f,10,3.2f);
            blockDominionWingMaxTicks=Mth.clamp(blockDominionWingMaxTicks,0,72000);
            blockDominionWingMaxSpeedBps=finiteClamp(blockDominionWingMaxSpeedBps,20,100,62);
            singularityCooldownTicks=validatedCooldowns(singularityCooldownTicks,new int[]{60,120,200});
            earthDrillCooldownTicks=validatedCooldowns(earthDrillCooldownTicks,new int[]{80,140,220,320});
            stoneCannonCooldownTicks=validatedCooldowns(stoneCannonCooldownTicks,new int[]{40,80,140,220});
            singularityDamageMultipliers=validatedDamage(singularityDamageMultipliers,3);
            earthDrillDamageMultipliers=validatedDamage(earthDrillDamageMultipliers,4);
            stoneCannonDamageMultipliers=validatedDamage(stoneCannonDamageMultipliers,4);
            supernovaDamageMultiplier=finiteClamp(supernovaDamageMultiplier,0,1000,1);
            supernovaInstantKillHealthThreshold=finiteClamp(supernovaInstantKillHealthThreshold,0,1_000_000,50);
            cooldownMultiplier=finiteClamp(cooldownMultiplier,.1f,10,1);
            damageMultiplier=finiteClamp(damageMultiplier,0,100,1);
            supernovaTerrainRadius=Mth.clamp(supernovaTerrainRadius,16,180);
            supernovaMaxDisplays=Mth.clamp(supernovaMaxDisplays,0,1800);
            atomicTerrainRadius=Mth.clamp(atomicTerrainRadius,0,98);
            atomicDamage=finiteClamp(atomicDamage,0,1_000_000,9999);
            atomicShockwaveDamage=finiteClamp(atomicShockwaveDamage,0,1_000_000,15);
            if(dimensionBlacklist==null)dimensionBlacklist=new ArrayList<>();
            if(disabledSkills==null)disabledSkills=new ArrayList<>();
            for(String entry:disabledSkills) {
                if(resolveSkillMode(entry)<0) {
                    GodWandMod.LOGGER.warn("Unknown skill '{}' in disabledSkills; valid IDs: {}",entry,String.join(", ",SKILL_IDS));
                }
            }
        }
    }

    private static Path serverDirectory;

    public static void loadClient(Path directory) {
        CLIENT = read(directory.resolve("godwand-client.json"), Client.class, new Client());
        CLIENT.validate();
    }

    public static void loadServer(Path directory) {
        serverDirectory = directory;
        SERVER = read(directory.resolve("godwand-server.json"), Server.class, new Server());
        SERVER.validate();
    }

    public static void reloadServer() {
        if (serverDirectory != null) {
            loadServer(serverDirectory);
            return;
        }
        if (java.util.ServiceLoader.load(net.godwand.platform.IPlatformHelper.class).findFirst().isEmpty()) return;
        loadServer(Services.PLATFORM.getConfigDirectory());
    }

    public static void saveClient() {
        saveClient(Services.PLATFORM.getConfigDirectory());
    }

    public static void saveClient(Path directory) {
        write(directory.resolve("godwand-client.json"), CLIENT);
    }

    public static void saveServer() {
        if (serverDirectory != null) {
            saveServer(serverDirectory);
            return;
        }
        if (java.util.ServiceLoader.load(net.godwand.platform.IPlatformHelper.class).findFirst().isEmpty()) return;
        saveServer(Services.PLATFORM.getConfigDirectory());
    }

    public static void saveServer(Path directory) {
        write(directory.resolve("godwand-server.json"), SERVER);
    }

    /** Serializes the active server config into compact JSON for live client-server synchronization. */
    public static String serializeServerForSync() {
        return serializeServerForSync(SERVER);
    }

    /** Serializes {@code source} into compact JSON for live client-server synchronization. */
    public static String serializeServerForSync(Server source) {
        Server target = source != null ? source : new Server();
        target.validate();
        return COMPACT_JSON.toJson(target);
    }

    /** Parses a server config JSON payload into a validated {@link Server} instance, or returns {@code null} if invalid. */
    public static Server parseServerFromSync(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            var object = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            migrateCrimson(object); Server parsed = COMPACT_JSON.fromJson(object, Server.class);
            if (parsed == null) return null;
            parsed.cooldownDefaultsVersion = 3;
            parsed.validate();
            return parsed;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Returns an independent deep copy of {@code source} suitable for editing in the config GUI. */
    public static Server copyServer(Server source) {
        if (source == null) return new Server();
        Server copy = parseServerFromSync(COMPACT_JSON.toJson(source));
        return copy != null ? copy : new Server();
    }

    private static boolean migrateCrimson(com.google.gson.JsonObject json) {
        boolean changed=false;
        for(String key:new String[]{"rendPower","cleavePower","worldPower","shrinePower"}){
            var old=json.remove(key);
            if(old==null)continue;
            changed=true;
            float scale=finiteClamp(old.getAsFloat(),0,10,1);
            switch(key){
                case "rendPower" -> {
                    if(!json.has("rendDamage"))json.addProperty("rendDamage",12*scale);
                    if(!json.has("rendFinalDamage"))json.addProperty("rendFinalDamage",24*scale);
                    if(!json.has("rendDomainDamage"))json.addProperty("rendDomainDamage",16*scale);
                }
                case "cleavePower" -> {
                    if(!json.has("cleaveDamage"))json.addProperty("cleaveDamage",22*scale);
                    if(!json.has("pursuitDamage"))json.addProperty("pursuitDamage",7*scale);
                    if(!json.has("chainDamage"))json.addProperty("chainDamage",9*scale);
                }
                case "worldPower" -> {if(!json.has("worldSlashDamage"))json.addProperty("worldSlashDamage",70*scale);}
                case "shrinePower" -> {if(!json.has("shrineDamage"))json.addProperty("shrineDamage",6*scale);}
            }
        }
        // Old delays were inter-hit cadence, not cooldowns.
        return changed | (json.remove("rendDelayTicks")!=null) | (json.remove("cleaveDelayTicks")!=null);
    }
    static boolean upgradeCooldownDefaults(com.google.gson.JsonObject object) {
        int version=object.has("cooldownDefaultsVersion")?object.get("cooldownDefaultsVersion").getAsInt():0;
        if(version>=4)return false;
        // 1.9.0 (owner, 2026-12-06): the Ice Domain much wider; a radius someone chose is kept.
        if(object.has("iceDomainRadiusBlocks")&&object.get("iceDomainRadiusBlocks").getAsInt()==96)object.addProperty("iceDomainRadiusBlocks",160);
        if(version==3){object.addProperty("cooldownDefaultsVersion",4);return true;}
        // 1.6.0 test builds wrote a ready Blue's earlier hangs (15 s, then 5 s); a value someone chose is kept.
        if(object.has("blueAnchorTicks")){int t=object.get("blueAnchorTicks").getAsInt();if(t==300||t==100)object.addProperty("blueAnchorTicks",160);}
        object.addProperty("cooldownDefaultsVersion",4);
        if(version>=1)return true;
        var defaults=new Server();
        String[] names={"singularityCooldownTicks","earthDrillCooldownTicks","stoneCannonCooldownTicks","supernovaCooldownTicks","atomicCooldownTicks"};
        Object[] old={new int[]{20,20,20},new int[]{35,35,35,35},new int[]{30,30,30,30},520,600};
        var next=JSON.toJsonTree(defaults).getAsJsonObject();
        for(int i=0;i<names.length;i++)if(object.has(names[i])&&object.get(names[i]).equals(JSON.toJsonTree(old[i])))
            object.add(names[i],next.get(names[i]));
        return true;
    }

    static <T> T read(Path file, Class<T> type, T defaults) {
        try {
            if (Files.exists(file)) {
                var object = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                boolean upgraded = type==Server.class && (migrateCrimson(object) | upgradeCooldownDefaults(object));
                T value = JSON.fromJson(object, type);
                if (value == null) throw new IllegalArgumentException("Expected a JSON object");
                // New options are added with their defaults and the file is laid out like a new one (grouped, short lists); every value the player
                // set and every unknown key a modpack added is kept as it was.
                String text = format(canonical(object, defaults), type == Server.class) + System.lineSeparator();
                if (upgraded || !text.equals(Files.readString(file))) {
                    // Replace only after a complete write so an interrupted upgrade preserves the old config.
                    Path temporary = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName().toString(), ".tmp");
                    try {
                        Files.writeString(temporary, text);
                        try {
                            Files.move(temporary, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                            Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        }
                    } finally { Files.deleteIfExists(temporary); }
                }
                return value;
            }
            Files.createDirectories(file.getParent());
            Files.writeString(file, format(JSON.toJsonTree(defaults).getAsJsonObject(), type == Server.class) + System.lineSeparator());
        } catch (IOException | RuntimeException exception) {
            if(type==Server.class)throw new IllegalStateException("Cannot load server config "+file+"; refusing to enable default terrain destruction. Fix the file before restarting.",exception);
            GodWandMod.LOGGER.warn("Cannot load {}; using defaults. Existing file is preserved.", file, exception);
        }
        return defaults;
    }

    static <T> void write(Path file, T value) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, format(JSON.toJsonTree(value).getAsJsonObject(), value instanceof Server) + System.lineSeparator());
        } catch (IOException exception) {
            GodWandMod.LOGGER.error("Cannot save {}", file, exception);
        }
    }

    /** The keys of {@code defaults} in their order, with the file's value where it has one, then any key only the file has. */
    static com.google.gson.JsonObject canonical(com.google.gson.JsonObject file, Object defaults) {
        var out = new com.google.gson.JsonObject();
        for (var entry : JSON.toJsonTree(defaults).getAsJsonObject().entrySet())
            out.add(entry.getKey(), file.has(entry.getKey()) ? file.get(entry.getKey()) : entry.getValue());
        for (var entry : file.entrySet()) if (!out.has(entry.getKey())) out.add(entry.getKey(), entry.getValue());
        return out;
    }

    /** Skill prefixes of the server file, in order; a blank line separates one skill's keys from the next. */
    private static final String[] GROUPS = {"spatialPath", "singularity", "earthDrill", "stoneCannon", "supernova", "atomic", "fuga", "gate", "sword", "enuma", "ice", "blue", "red", "purple", "smallPurple", "blockDominion", "dimension"};
    private static final java.util.regex.Pattern LIST = java.util.regex.Pattern.compile("\\[([^\\[\\]{}]*)\\]");
    private static final java.util.regex.Pattern KEY = java.util.regex.Pattern.compile("^  \"(\\w+)\":");

    /** Pretty JSON with every list of plain values on one line (the per-level cooldowns ran one number per line), and for the server file a blank
     *  line between skills (owner, 2026-11-16: shorter, and each skill's settings together). */
    static String format(com.google.gson.JsonObject object, boolean grouped) {
        String text = LIST.matcher(JSON.toJson(object)).replaceAll(m -> java.util.regex.Matcher.quoteReplacement("[" + m.group(1).trim().replaceAll("\\s*\\n\\s*", " ") + "]"));
        if (!grouped) return text;
        var out = new StringBuilder();
        String last = null;
        for (String line : text.split("\n", -1)) {
            var key = KEY.matcher(line);
            if (key.find()) {
                String group = "general";
                // Blue, Red and Purple are one skill.
                for (String g : GROUPS) if (key.group(1).startsWith(g)) { group = g.equals("blue") || g.equals("red") || g.equals("smallPurple") ? "purple" : g; break; }
                if (last != null && !group.equals(last)) out.append('\n');
                last = group;
            }
            out.append(line).append('\n');
        }
        return out.substring(0, out.length() - 1);
    }

    private static int[] validatedCooldowns(int[] values,int[] defaults) {
        int[] result=defaults.clone();
        if(values!=null)for(int i=0;i<Math.min(values.length,result.length);i++)result[i]=Mth.clamp(values[i],0,72000);
        return result;
    }
    private static float[] validatedDamage(float[] values,int count) {
        float[] result=new float[count];java.util.Arrays.fill(result,1);
        if(values!=null)for(int i=0;i<Math.min(values.length,count);i++)result[i]=finiteClamp(values[i],0,1000,1);
        return result;
    }
    private static int tierIndex(int level,int length) { return Mth.clamp(level-1,0,length-1); }
    public static int skillCooldownTicks(int skill,int level) {
        if (skill == net.godwand.skill.SkillCooldownState.RED_SLOT) return SERVER.redCooldownTicks == 0 ? 0 : cooldownTicks(SERVER.redCooldownTicks);
        int ticks=switch(skill) {
            case 0 -> SERVER.spatialPathCooldownTicks;
            case 1 -> SERVER.singularityCooldownTicks[tierIndex(level,3)];
            case 2 -> SERVER.earthDrillCooldownTicks[tierIndex(level,4)];
            case 3 -> SERVER.supernovaCooldownTicks;
            case 4 -> SERVER.stoneCannonCooldownTicks[tierIndex(level,4)];
            case 5 -> SERVER.atomicCooldownTicks;
            case 6 -> SERVER.fugaCooldownTicks;
            case 7 -> SERVER.gateCooldownTicks;
            case 8 -> SERVER.blueCooldownTicks;
            case 9 -> SERVER.blockDominionCooldownTicks;
            case 10 -> SERVER.swordCooldownTicks;
            case 11 -> SERVER.iceCooldownTicks;
            case net.godwand.item.GodWandItem.MODE_ENUMA_ELISH -> SERVER.enumaCooldownTicks;
            case net.godwand.item.GodWandItem.MODE_DISINTEGRATION -> SERVER.disintegrationCooldownTicks;
            default -> 0;
        };
        return ticks==0?0:cooldownTicks(ticks);
    }
    public static float skillDamageMultiplier(int skill,int level) {
        float multiplier=switch(skill) {
            case 1 -> SERVER.singularityDamageMultipliers[tierIndex(level,3)];
            case 2 -> SERVER.earthDrillDamageMultipliers[tierIndex(level,4)];
            case 3 -> SERVER.supernovaDamageMultiplier;
            case 4 -> SERVER.stoneCannonDamageMultipliers[tierIndex(level,4)];
            default -> 1;
        };
        return multiplier*SERVER.damageMultiplier;
    }

    public static int cooldownTicks(int ticks) {
        return Math.max(1, Math.round(ticks * SERVER.cooldownMultiplier));
    }

    private static float finiteClamp(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Mth.clamp(value, min, max) : fallback;
    }
}
