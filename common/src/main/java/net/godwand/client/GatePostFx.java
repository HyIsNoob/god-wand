package net.godwand.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.godwand.GodWandMod;
import net.godwand.config.GodWandConfig;
import net.godwand.mixin.PostEffectProcessorAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Bloom for the Silent Gate: what is bright in the frame (circles, beams, the doorway, the lit porcelain) is blurred and laid back over it, so light spills past its
 * own geometry, with shafts streaming away from the light source on screen. Reuses the Atomic blur and composite programs; the bright pass is vanilla
 * color_convolve (scale and offset: a threshold). Without it (post effects off, a shaderpack, a failed chain) the scene is simply drawn as before.
 */
final class GatePostFx {
    private GatePostFx() {}
    private static PostChain chain, screenChain;
    private static int width, height, downsample, screenW, screenH;
    private static boolean failed;
    private static final String[] SMALL = {"gate_emit", "gate_blur_x", "gate_blur_y"};

    /** Frees the chain; the next cast builds it again (also how a resource reload is picked up). */
    static void close() {
        if (chain != null) chain.close();
        if (screenChain != null) screenChain.close();
        chain = null; screenChain = null; failed = false; width = height = downsample = screenW = screenH = 0;
    }

    /** Runs the chain on the finished world frame. {@code strength} 0 is a pass-through (still run, so shaders are compiled behind the black opening shot);
     *  {@code burst} 0..1 adds the shafts away from ({@code cx}, {@code cy}), screen coordinates 0..1. */
    static void process(float strength, float burst, float cx, float cy, float delta) { process(strength, burst, cx, cy, delta, 0, 0); }

    /** A smear of motion over the frame along (blurX, blurY), blur long (a share of the width); set every frame by Sword Rain's cinematic, 0 otherwise. */
    static float blur, blurX = 1, blurY, aberration, glitch, shatter, grade;

    /** True while the chain will run this frame: what it does for the picture (the inked impact frames and shattered lens) need not be faked another way. */
    static boolean ready() {
        return !failed && GodWandConfig.CLIENT.postEffects && !Boolean.getBoolean("godwand.gate.nobloom");
    }

    /** As above; {@code ink} 1 or 2 turns the frame into an anime impact frame (two tones: white on black, or black on white), leaving the scope bars
     *  ({@code bar}: the share of the height each covers) black. */
    static void process(float strength, float burst, float cx, float cy, float delta, float ink, float bar) { process(strength, burst, cx, cy, delta, ink, bar, 0, 0, 0); }

    /** As above, and the frame bent round (cx, cy) by {@code warp} within about {@code radius} (screen heights): Blue/Red/Purple's distortion. */
    static void process(float strength, float burst, float cx, float cy, float delta, float ink, float bar, float warp, float radius, float time) {
        var client = Minecraft.getInstance();
        if (!ready()) { blur = 0; aberration = 0; glitch = 0; shatter = 0; grade = 0; return; }
        boolean shaders = AtomicPostFx.shaderPackActive();
        boolean screenFx = ink >= 0.5f || warp > 0f || blur > 0f || aberration > 0f || glitch > 0f || shatter > 0f || grade > 0f;
        boolean screenOnly = shaders || (strength <= 0.001f && burst <= 0.001f);
        if (screenOnly) {
            if (!screenFx) { blur = 0; aberration = 0; glitch = 0; shatter = 0; grade = 0; return; }
            strength = 0f;
            burst = 0f;
        }
        int w = client.getWindow().getWidth(), h = client.getWindow().getHeight();
        if (w <= 0 || h <= 0) return;
        try {
            PostChain active;
            if (screenOnly) {
                if (screenChain == null) screenChain = new PostChain(client.getTextureManager(), client.getResourceManager(), client.getMainRenderTarget(),
                        ResourceLocation.withDefaultNamespace("shaders/post/godwand_gate_screen.json"));
                if (w != screenW || h != screenH) {
                    screenChain.resize(w, h);
                    for (var pass : ((PostEffectProcessorAccessor) screenChain).getPasses())
                        pass.setOrthoMatrix(new Matrix4f().setOrtho(0, pass.outTarget.width, 0, pass.outTarget.height, .1f, 1000));
                    screenW = w; screenH = h;
                }
                active = screenChain;
            } else {
                if (chain == null) chain = new PostChain(client.getTextureManager(), client.getResourceManager(), client.getMainRenderTarget(),
                        ResourceLocation.withDefaultNamespace("shaders/post/godwand_gate.json"));
                if (w != width || h != height || downsample != GodWandConfig.CLIENT.bloomDownsample) {
                    chain.resize(w, h);
                    for (String name : SMALL) chain.getTempTarget(name).resize(GodWandPostFxManager.bloomDimension(w), GodWandPostFxManager.bloomDimension(h), false);
                    for (var pass : ((PostEffectProcessorAccessor) chain).getPasses())
                        pass.setOrthoMatrix(new Matrix4f().setOrtho(0, pass.outTarget.width, 0, pass.outTarget.height, .1f, 1000));
                    width = w; height = h; downsample = GodWandConfig.CLIENT.bloomDownsample;
                }
                chain.setUniform("BloomStrength", strength);
                chain.setUniform("BloomBurst", burst);
                active = chain;
            }
            active.setUniform("CenterX", cx);
            active.setUniform("CenterY", cy);
            active.setUniform("Ink", ink);
            active.setUniform("Bar", bar);
            active.setUniform("Warp", warp);
            active.setUniform("WarpRadius", radius);
            active.setUniform("WarpTime", time);
            active.setUniform("Blur", blur);
            active.setUniform("BlurX", blurX);
            active.setUniform("BlurY", blurY);
            active.setUniform("Aberration", aberration);
            active.setUniform("Glitch", glitch);
            active.setUniform("Shatter", shatter);
            active.setUniform("Grade", grade);
            blur = 0; aberration = 0; glitch = 0; shatter = 0; grade = 0;  // used once: the cinematic sets it again each frame it wants it
            RenderSystem.disableBlend(); RenderSystem.disableDepthTest(); RenderSystem.resetTextureMatrix();
            active.process(delta);
        } catch (Exception error) {
            failed = true;
            GodWandMod.LOGGER.error("Silent Gate bloom disabled; the gate is drawn without it", error);
            if (chain != null) { chain.close(); chain = null; }
            if (screenChain != null) { screenChain.close(); screenChain = null; }
        } finally {
            client.getMainRenderTarget().bindWrite(true);
            RenderSystem.enableDepthTest(); RenderSystem.depthMask(true);
        }
    }
}
