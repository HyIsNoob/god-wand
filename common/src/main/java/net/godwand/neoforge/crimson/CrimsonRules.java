package net.godwand.neoforge.crimson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.function.Function;
import java.util.function.Supplier;

public final class CrimsonRules {
    private CrimsonRules() {}
    public enum Terrain { COSMETIC, LIGHT, NORMAL, DESTRUCTIVE, CATASTROPHIC }

    // Defaults remain available to the client config screen before a server starts.
    public static Supplier<Integer> RADIUS = () -> 100;
    public static Supplier<Integer> DOMAIN_CD = () -> 3600;
    public static Supplier<Integer> WORLD_CD = () -> 1500;
    public static Supplier<Terrain> PRESET = () -> Terrain.NORMAL;
    public static Supplier<Boolean> REND = () -> true;
    public static Supplier<Boolean> CLEAVE = () -> true;
    public static Supplier<Boolean> WORLD = () -> true;
    public static Supplier<Boolean> DOMAIN = () -> true;
    public static Supplier<Boolean> DROPS = () -> false;
    public static Supplier<Integer> BUDGET = () -> 192;
    public static Supplier<Integer> WORLD_BURST = () -> 960;
    public static Supplier<Integer> SHRINE_BURST = () -> 720;
    public static Supplier<Integer> DEPTH = () -> 4;
    public static Supplier<Double> PVP = () -> .45;

    /** Fabric has no loader-managed server spec. Parse once at server startup. */
    public static void loadProperties(Path path) {
        Properties props = new Properties();
        if (Files.exists(path)) {
            try (var reader = Files.newBufferedReader(path)) {
                props.load(reader);
            } catch (IOException | IllegalArgumentException ex) {
                log("Unable to read " + path + " (" + ex.getMessage() + ")");
                props.clear();
            }
        }
        RADIUS = integer(props, "radius", 100, 8, 200);
        DOMAIN_CD = integer(props, "shrineCooldownTicks", 3600, 0, 72000);
        WORLD_CD = integer(props, "worldSlashCooldownTicks", 1500, 0, 72000);
        PRESET = value(props, "terrainPreset", Terrain.NORMAL, Terrain::valueOf);
        REND = value(props, "rendTerrain", true, CrimsonRules::bool);
        CLEAVE = value(props, "cleaveTerrain", true, CrimsonRules::bool);
        WORLD = value(props, "worldSlashTerrain", true, CrimsonRules::bool);
        DOMAIN = value(props, "domainTerrain", true, CrimsonRules::bool);
        DROPS = value(props, "terrainDrops", false, CrimsonRules::bool);
        BUDGET = integer(props, "blocksPerTick", 192, 0, 512);
        WORLD_BURST = integer(props, "worldSlashBurst", 960, 0, 1024);
        SHRINE_BURST = integer(props, "shrineBurst", 720, 0, 1024);
        DEPTH = integer(props, "domainDepth", 4, 0, 24);
        PVP = value(props, "playerDamageScale", .45, text -> {
            double x = Double.parseDouble(text);
            if (!Double.isFinite(x)) throw new IllegalArgumentException();
            return Math.max(0, Math.min(5, x));
        });

        if (Files.notExists(path)) {
            try (var writer = Files.newBufferedWriter(path)) {
                props.store(writer, "God Wand Crimson Shrine server settings");
            } catch (IOException ex) {
                log("Unable to create " + path + " (" + ex.getMessage() + ")");
            }
        }
    }

    private static boolean bool(String text) {
        if ("true".equalsIgnoreCase(text)) return true;
        if ("false".equalsIgnoreCase(text)) return false;
        throw new IllegalArgumentException();
    }

    private static Supplier<Integer> integer(Properties props, String key, int fallback, int min, int max) {
        return value(props, key, fallback, text -> Math.max(min, Math.min(max, Integer.parseInt(text))));
    }

    private static <T> Supplier<T> value(Properties props, String key, T fallback, Function<String, T> convert) {
        props.putIfAbsent(key, fallback.toString());
        try {
            T parsed = convert.apply(props.getProperty(key).trim());
            return () -> parsed;
        } catch (IllegalArgumentException ex) {
            log("Invalid Crimson Shrine setting " + key + ", using " + fallback);
            return () -> fallback;
        }
    }

    private static void log(String message) {
        System.getLogger("godwand").log(System.Logger.Level.WARNING, message);
    }
}
