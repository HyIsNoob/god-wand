package net.godwand.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** The view a film chose this frame, put back if a third-person camera mod moves it before the frame is drawn. */
public record FilmCamera(Vec3 pos, float yaw, float pitch, Quaternionf turn, boolean detached) {
    public static FilmCamera held;

    public static void hold(Camera camera, boolean detached) {
        held = new FilmCamera(camera.position(), camera.yRot(), camera.xRot(), new Quaternionf(camera.rotation()), detached);
    }
}
