package net.godwand.mixin;

import net.godwand.client.FilmCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Punchy Moves sets its shoulder camera after ours. Restored before culling, and once more at the end. */
@Mixin(value = Camera.class, priority = 2000)
abstract class FilmCameraMixin {
    @Shadow private boolean detached;
    @Shadow @Final private Quaternionf rotation;
    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("HEAD"))
    private void godwand$newFrame(DeltaTracker timer, CallbackInfo ci) { FilmCamera.held = null; }

    @Inject(method = "update", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getViewRotationMatrix(Lorg/joml/Matrix4f;)Lorg/joml/Matrix4f;"),
            @At("TAIL")})
    private void godwand$keepFilm(DeltaTracker timer, CallbackInfo ci) {
        var film = FilmCamera.held;
        if (film == null) return;
        detached = film.detached();
        setPosition(film.pos());
        setRotation(film.yaw(), film.pitch());
        rotation.set(film.turn());
    }
}
