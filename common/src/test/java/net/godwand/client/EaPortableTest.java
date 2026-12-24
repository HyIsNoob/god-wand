package net.godwand.client;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EaPortableTest {
    @Test
    void bladeStaysInTheHandAtAnyFov() {
        for (int fov = 20; fov <= 140; fov += 10) {
            var proj = new Matrix4f().perspective((float) Math.toRadians(fov), 16f / 9f, .05f, 512f);
            assertEquals(1.428f, EaPortable.eyeScale(proj) * proj.m11(), .001f, "fov " + fov);
        }
    }
}
