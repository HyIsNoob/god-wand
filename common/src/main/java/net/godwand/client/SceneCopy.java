package net.godwand.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * Mods that add a stencil buffer to the main framebuffer (gun scopes, portals) change its depth format. A depth blit
 * into a copy without stencil then fails as a whole, leaving the copy blank (grey flash) or a stale frame (stuck image).
 * Forge and NeoForge expose a switch on RenderTarget (Porting Lib adds its own on Fabric); matchDepth also checks the
 * real OpenGL internal format so Fabric and custom stencil hooks work identically.
 */
public final class SceneCopy {
    private static final Method STENCIL = find("isStencilEnabled", "port_lib$isStencilEnabled");
    private static final Method ENABLE = find("enableStencil", "port_lib$enableStencil");

    private SceneCopy() {}

    private static Method find(String... names) {
        for (String name : names) {
            try { return RenderTarget.class.getMethod(name); } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    /** Gives {@code copy} a stencil buffer when {@code main} has one, so their depth formats match. */
    public static void matchStencil(RenderTarget main, RenderTarget copy) {
        if (STENCIL == null || ENABLE == null) return;
        try {
            if ((boolean) STENCIL.invoke(main) && !(boolean) STENCIL.invoke(copy)) ENABLE.invoke(copy);
        } catch (ReflectiveOperationException ignored) {}
    }

    /** Maps a depth/depth-stencil OpenGL internal format to {@code {format, type, attachment}}, or null if unknown. */
    static int[] depthTransferSpec(int internalFormat) {
        return switch (internalFormat) {
            case GL30.GL_DEPTH24_STENCIL8 ->
                    new int[]{GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, GL30.GL_DEPTH_STENCIL_ATTACHMENT};
            case GL30.GL_DEPTH32F_STENCIL8 ->
                    new int[]{GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, GL30.GL_DEPTH_STENCIL_ATTACHMENT};
            case GL30.GL_DEPTH_COMPONENT32F ->
                    new int[]{GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT};
            case GL11.GL_DEPTH_COMPONENT, GL14.GL_DEPTH_COMPONENT16, GL14.GL_DEPTH_COMPONENT24, GL14.GL_DEPTH_COMPONENT32 ->
                    new int[]{GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT};
            default -> null;
        };
    }

    /** Ensures {@code copy}'s depth attachment matches {@code main}'s real OpenGL internal format across all loaders. */
    public static void matchDepth(RenderTarget main, RenderTarget copy,
                                  int mainDepthTex, int copyFbo, int copyDepthTex, int width, int height) {
        matchStencil(main, copy);
        if (mainDepthTex <= 0 || copyFbo <= 0 || copyDepthTex <= 0 || width <= 0 || height <= 0) return;
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
            int mainFmt = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, copyDepthTex);
            int copyFmt = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            if (mainFmt == 0 || copyFmt == 0 || mainFmt == copyFmt) return;
            int[] spec = depthTransferSpec(mainFmt);
            if (spec == null) return;
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, mainFmt, width, height, 0, spec[0], spec[1], (ByteBuffer) null);
            int prevFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copyFbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, spec[2], GL11.GL_TEXTURE_2D, copyDepthTex, 0);
            } finally {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevFbo);
            }
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
        }
    }
}
