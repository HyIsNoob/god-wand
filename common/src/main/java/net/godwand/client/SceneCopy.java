package net.godwand.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.lang.reflect.Method;

/**
 * Mods that add a stencil buffer to the main framebuffer (gun scopes, portals) change its depth format. A depth blit
 * into a copy without stencil then fails as a whole, leaving the copy blank (grey flash) or a stale frame (stuck image).
 * Forge and NeoForge expose the switch on RenderTarget; vanilla/Fabric have no such switch, so this does nothing there.
 */
public final class SceneCopy {
    private static final Method STENCIL = find("isStencilEnabled"), ENABLE = find("enableStencil");

    private SceneCopy() {}

    private static Method find(String name) {
        try { return RenderTarget.class.getMethod(name); } catch (NoSuchMethodException e) { return null; }
    }

    /** Gives {@code copy} a stencil buffer when {@code main} has one, so their depth formats match. */
    public static void matchStencil(RenderTarget main, RenderTarget copy) {
        if (STENCIL == null || ENABLE == null) return;
        try {
            if ((boolean) STENCIL.invoke(main) && !(boolean) STENCIL.invoke(copy)) ENABLE.invoke(copy);
        } catch (ReflectiveOperationException ignored) {}
    }
}
