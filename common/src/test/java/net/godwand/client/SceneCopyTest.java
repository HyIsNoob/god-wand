package net.godwand.client;

import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import static org.junit.jupiter.api.Assertions.*;

class SceneCopyTest {
    @Test
    void mapsKnownDepthAndStencilFormats() {
        assertArrayEquals(
                new int[]{GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, GL30.GL_DEPTH_STENCIL_ATTACHMENT},
                SceneCopy.depthTransferSpec(GL30.GL_DEPTH24_STENCIL8));
        assertArrayEquals(
                new int[]{GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, GL30.GL_DEPTH_STENCIL_ATTACHMENT},
                SceneCopy.depthTransferSpec(GL30.GL_DEPTH32F_STENCIL8));
        assertArrayEquals(
                new int[]{GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT},
                SceneCopy.depthTransferSpec(GL14.GL_DEPTH_COMPONENT24));
        assertArrayEquals(
                new int[]{GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, GL30.GL_DEPTH_ATTACHMENT},
                SceneCopy.depthTransferSpec(GL30.GL_DEPTH_COMPONENT32F));
        assertNull(SceneCopy.depthTransferSpec(0));
    }
}
