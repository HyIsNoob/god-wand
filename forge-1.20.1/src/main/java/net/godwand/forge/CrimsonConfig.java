package net.godwand.forge;

import net.godwand.neoforge.crimson.CrimsonRules;
import net.godwand.neoforge.crimson.CrimsonRules.Terrain;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CrimsonConfig {
    private static final ForgeConfigSpec.Builder B=new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.IntValue RADIUS=B.defineInRange("radius",100,8,200);
    public static final ForgeConfigSpec.IntValue DOMAIN_CD=B.defineInRange("shrineCooldownTicks",3600,0,72000);
    public static final ForgeConfigSpec.IntValue WORLD_CD=B.defineInRange("worldSlashCooldownTicks",1500,0,72000);
    public static final ForgeConfigSpec.EnumValue<Terrain> PRESET=B.defineEnum("terrainPreset",Terrain.NORMAL);
    public static final ForgeConfigSpec.BooleanValue REND=B.define("rendTerrain",true);
    public static final ForgeConfigSpec.BooleanValue CLEAVE=B.define("cleaveTerrain",true);
    public static final ForgeConfigSpec.BooleanValue WORLD=B.define("worldSlashTerrain",true);
    public static final ForgeConfigSpec.BooleanValue DOMAIN=B.define("domainTerrain",true);
    public static final ForgeConfigSpec.BooleanValue DROPS=B.define("terrainDrops",false);
    public static final ForgeConfigSpec.IntValue BUDGET=B.defineInRange("blocksPerTick",192,0,512);
    public static final ForgeConfigSpec.IntValue WORLD_BURST=B.comment(
        "World Slash only, maximum edits per tick instead of blocksPerTick. Zero inherits the shared limit. A zero shared limit disables all edits.")
        .defineInRange("worldSlashBurst",960,0,1024);
    public static final ForgeConfigSpec.IntValue SHRINE_BURST=B.comment(
        "Shrine edits per tick. Zero inherits blocksPerTick. A zero shared limit disables all edits.")
        .defineInRange("shrineBurst",720,0,1024);
    public static final ForgeConfigSpec.IntValue DEPTH=B.defineInRange("domainDepth",4,0,24);
    public static final ForgeConfigSpec.DoubleValue PVP=B.defineInRange("playerDamageScale",.45,0,5);
    public static final ForgeConfigSpec SPEC=B.build();
    static void install(){
        CrimsonRules.RADIUS=RADIUS::get;
        CrimsonRules.DOMAIN_CD=DOMAIN_CD::get;
        CrimsonRules.WORLD_CD=WORLD_CD::get;
        CrimsonRules.PRESET=PRESET::get;
        CrimsonRules.REND=REND::get;
        CrimsonRules.CLEAVE=CLEAVE::get;
        CrimsonRules.WORLD=WORLD::get;
        CrimsonRules.DOMAIN=DOMAIN::get;
        CrimsonRules.DROPS=DROPS::get;
        CrimsonRules.BUDGET=BUDGET::get;
        CrimsonRules.WORLD_BURST=WORLD_BURST::get;
        CrimsonRules.SHRINE_BURST=SHRINE_BURST::get;
        CrimsonRules.DEPTH=DEPTH::get;
        CrimsonRules.PVP=PVP::get;
    }
}
