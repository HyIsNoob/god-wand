package net.godwand.neoforge.client.crimson;

import net.minecraft.core.BlockPos;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Sodium and Embeddium draw the terrain themselves, so the sections Minecraft keeps say nothing about the crater.
 * Neither offers this through a public API, hence the reflection. Without an answer the smoke keeps its normal length.
 */
public final class KiTerrain {
    private static final Class<?> RENDERER = find();
    /** Another mod builds the terrain. Minecraft's own section list may be missing or out of place then. */
    public static final boolean REPLACED = RENDERER != null;
    private static Method instance, built, pending, x, y, z;
    private static Field manager, sections;
    private static boolean broken;

    private KiTerrain() {}

    private static Class<?> find() {
        for (String name : new String[]{"net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer",
                "me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer",
                "org.embeddedt.embeddium.impl.render.EmbeddiumWorldRenderer"}) {
            try {
                return Class.forName(name, false, KiTerrain.class.getClassLoader());
            } catch (ClassNotFoundException | LinkageError absent) { }
        }
        return null;
    }

    /** Crater sections whose mesh is not on screen yet. */
    static int waiting() {
        if (broken) return 0;
        try {
            if (instance == null) instance = RENDERER.getMethod("instanceNullable");
            Object renderer = instance.invoke(null);
            if (renderer == null) return 0;
            if (manager == null) {
                manager = RENDERER.getDeclaredField("renderSectionManager");
                manager.setAccessible(true);
            }
            Object owner = manager.get(renderer);
            if (owner == null) return 0;
            if (sections == null) {
                sections = owner.getClass().getDeclaredField("sectionByPosition");
                sections.setAccessible(true);
            }
            int count = 0;
            for (Object section : ((Map<?, ?>) sections.get(owner)).values()) {
                if (pending == null) {
                    var type = section.getClass();
                    x = type.getMethod("getChunkX");
                    y = type.getMethod("getChunkY");
                    z = type.getMethod("getChunkZ");
                    built = type.getMethod("isBuilt");
                    pending = type.getMethod("getPendingUpdate");
                }
                if (!KiClient.craterSection(new BlockPos((int) x.invoke(section) << 4, (int) y.invoke(section) << 4,
                        (int) z.invoke(section) << 4))) continue;
                Object update = pending.invoke(section);
                if (!(boolean) built.invoke(section) || update != null && !update.equals(0)) count++;
            }
            return count;
        } catch (ReflectiveOperationException | RuntimeException changed) {
            broken = true;
            net.godwand.GodWandMod.LOGGER.warn("Cannot read terrain progress, the World Sphere smoke may lift early", changed);
            return 0;
        }
    }
}
