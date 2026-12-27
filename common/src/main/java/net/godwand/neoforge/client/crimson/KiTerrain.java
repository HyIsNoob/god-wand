package net.godwand.neoforge.client.crimson;

import net.minecraft.core.BlockPos;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Sodium and Embeddium draw the terrain themselves, so the sections Minecraft keeps say nothing about the crater.
 * Neither offers this through a public API, hence the reflection. Without an answer the smoke keeps its normal length.
 */
public final class KiTerrain {
    private static final Class<?> RENDERER = find();
    /** Another mod builds the terrain. Minecraft's own section list may be missing or out of place then. */
    public static final boolean REPLACED = RENDERER != null;
    private static Method instance, section, built, pending, build, enter, exit;
    private static Field manager;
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

    private static Object owner() throws ReflectiveOperationException {
        if (instance == null) instance = RENDERER.getMethod("instanceNullable");
        Object renderer = instance.invoke(null);
        if (renderer == null) return null;
        if (manager == null) {
            manager = RENDERER.getDeclaredField("renderSectionManager");
            manager.setAccessible(true);
        }
        return manager.get(renderer);
    }

    /**
     * Builds everything queued at once. The renderer hands out a dozen sections a frame, too few for the crater
     * when a shader pack holds the game at a few frames a second.
     */
    static void hurry() {
        if (broken) return;
        try {
            Object owner = owner();
            if (owner == null) return;
            if (build == null) {
                Method update = owner.getClass().getMethod("updateChunks", boolean.class);
                Class<?> device = Class.forName(RENDERER.getPackageName().replace(".render", ".gl.device") + ".RenderDevice");
                enter = device.getMethod("enterManagedCode");
                exit = device.getMethod("exitManagedCode");
                build = update;
            }
            // The 1.20.1 renderers refuse any work outside this pair.
            enter.invoke(null);
            try {
                build.invoke(owner, true);
            } finally {
                exit.invoke(null);
            }
        } catch (NoSuchMethodException newer) {
            // Sodium 0.9 schedules by itself and keeps up.
        } catch (ReflectiveOperationException | RuntimeException changed) {
            fail(changed);
        }
    }

    private static void fail(Exception changed) {
        broken = true;
        net.godwand.GodWandMod.LOGGER.warn("Cannot read terrain progress, the World Sphere smoke may lift early", changed);
    }

    /** Crater sections whose mesh is not on screen yet. */
    static int waiting() {
        if (broken) return 0;
        try {
            Object owner = owner();
            if (owner == null) return 0;
            if (section == null) {
                section = owner.getClass().getDeclaredMethod("getRenderSection", int.class, int.class, int.class);
                section.setAccessible(true);
                built = section.getReturnType().getMethod("isBuilt");
                pending = section.getReturnType().getMethod("getPendingUpdate");
            }
            var crater = KiClient.opening;
            if (crater == null) return 0;
            int count = 0, span = (int) Math.ceil(crater.reach() / 16) + 1;
            BlockPos hub = BlockPos.containing(crater.hub());
            for (int x = -span; x <= span; x++) for (int y = -span; y <= span; y++) for (int z = -span; z <= span; z++) {
                int cx = (hub.getX() >> 4) + x, cy = (hub.getY() >> 4) + y, cz = (hub.getZ() >> 4) + z;
                if (!KiClient.craterSection(new BlockPos(cx << 4, cy << 4, cz << 4))) continue;
                Object mesh = section.invoke(owner, cx, cy, cz);
                if (mesh == null) continue;
                Object update = pending.invoke(mesh);
                if (!(boolean) built.invoke(mesh) || update != null && !update.equals(0)) count++;
            }
            return count;
        } catch (ReflectiveOperationException | RuntimeException changed) {
            fail(changed);
            return 0;
        }
    }
}
