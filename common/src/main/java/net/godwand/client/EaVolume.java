package net.godwand.client;

import net.godwand.client.enuma.EaFrame;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.godwand.config.GodWandConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;
import static org.lwjgl.opengl.GL33C.*;

/** One shared depth-aware pass for the local or closest cast. Never bind the draw target. */
final class EaVolume implements AutoCloseable {
    private static final String VERTEX = """
            #version 150
            out vec2 uv;
            void main() {
                uv=vec2(gl_VertexID==1?2.:0.,gl_VertexID==2?2.:0.);
                gl_Position=vec4(uv*2.-1.,0.,1.);
            }
            """;
    private final Map<String, Integer> locations = new HashMap<>();
    private int program, vao, color, depth, width, height;

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String reason = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(reason);
        }
        return shader;
    }

    EaVolume(ResourceManager resources) throws IOException {
        String fragment;
        try (var stream = resources.open(ResourceLocation.fromNamespaceAndPath("minecraft", "shaders/core/godwand_enuma.fsh"))) {
            fragment = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        int vs = 0, fs = 0;
        try {
            vs = compile(GL_VERTEX_SHADER, VERTEX);
            fs = compile(GL_FRAGMENT_SHADER, fragment);
            program = glCreateProgram();
            glAttachShader(program, vs);
            glAttachShader(program, fs);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
            vao = glGenVertexArrays();
            color = glGenTextures();
            depth = glGenTextures();
        } catch (RuntimeException ex) {
            close();
            throw ex;
        } finally {
            if (vs != 0) glDeleteShader(vs);
            if (fs != 0) glDeleteShader(fs);
        }
    }

    private int loc(String id) {
        return locations.computeIfAbsent(id, key -> glGetUniformLocation(program, key));
    }

    private void uniform(String name, double value) {
        glUniform1f(loc(name), (float)value);
    }

    private void copy(int id, boolean z, boolean resize) {
        glBindTexture(GL_TEXTURE_2D, id);
        if (resize) {
            glTexImage2D(GL_TEXTURE_2D, 0, z ? GL_DEPTH_COMPONENT24 : GL_RGBA8, width, height, 0,
                    z ? GL_DEPTH_COMPONENT : GL_RGBA, z ? GL_UNSIGNED_INT : GL_UNSIGNED_BYTE, 0L);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, z ? GL_NEAREST : GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, z ? GL_NEAREST : GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        }
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
    }

    boolean draw(RenderTarget main, Matrix4f vp, EaFrame f, Matrix4f blade, double far) {
        if (main.width < 1 || main.height < 1 || main.frameBufferId <= 0 || main.getDepthTextureId() <= 0
                || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != main.frameBufferId
                || glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                        GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL_NONE
                || glGetInteger(GL_SAMPLES) > 1 || !vp.isFinite() || abs(vp.determinant()) < 1e-10) return false;
        int old = glGetInteger(GL_CURRENT_PROGRAM), active = glGetInteger(GL_ACTIVE_TEXTURE);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        boolean d = glIsEnabled(GL_DEPTH_TEST), b = glIsEnabled(GL_BLEND), c = glIsEnabled(GL_CULL_FACE);
        boolean write = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean resize = width != main.width || height != main.height;
        width = main.width;
        height = main.height;
        glActiveTexture(GL_TEXTURE0);
        int t0 = glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE1);
        int t1 = glGetInteger(GL_TEXTURE_BINDING_2D);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            copy(depth, true, resize);
            glActiveTexture(GL_TEXTURE0);
            copy(color, false, resize);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glUseProgram(program);
            glBindVertexArray(vao);
            var cfg = GodWandConfig.CLIENT;
            glUniform1i(loc("Scene"), 0);
            glUniform1i(loc("Depth"), 1);
            // Run the six impact ticks in real time. Stretch only the sustain,
            // landing on the original collapse key at the end of the storm.
            double storm = 80 + net.godwand.enuma.EaView.HOLD_TICKS;
            double shaderT = f.release <= 6 ? f.release : f.release < storm
                    ? 6 + (f.release-6)*74/(storm-6) : f.release - net.godwand.enuma.EaView.HOLD_TICKS;
            uniform("Transit", net.godwand.enuma.EaGeometry.TRAVEL / 20.);
            uniform("T", f.release < 0 ? -.01 : shaderT / 20);
            uniform("Clock", f.age / 20);
            uniform("Age", f.raw);
            uniform("Aim", aiming(f) ? 1 : 0);
            uniform("CutFlash", EaDirector.cutFlash);
            uniform("Wind", f.windup);
            var mc=net.minecraft.client.Minecraft.getInstance();
            boolean local = f.mine && cfg.enumaCamera && (f.raw<8 || f.raw>=269 || mc.gameRenderer.getMainCamera().isDetached()) && f.cancel<0 && mc.getCameraEntity()==mc.player;
            uniform("Local", local ? 1 : 0);
            glUniform3f(loc("Gate"),(float)f.gate.x,(float)f.gate.y,(float)f.gate.z);
            uniform("WaveFront",f.front);
            uniform("Lite", cfg.liteVfx ? 1 : 0);
            // Restore the live world lighting as the caster lands. No saved frame.
            double recovery=local ? 1-ease(177,193,f.release) : 1-ease(260,276,f.release);
            uniform("Fade", recovery*f.opacity*(local ? 1 : 1-ease(far*.76,far,f.distance)));
            uniform("Charge", ease(26, 84, f.heldAge));
            uniform("Draw", blade == null ? 0 : f.reveal);
            uniform("Inspect", f.mine && f.cancel < 0 && f.release < 0 && blade != null
                    && GodWandConfig.CLIENT.enumaCamera ? ease(24,32,f.heldAge)*(1-ease(44,52,f.heldAge)) : 0);
            if (blade != null) {
                var o = new net.minecraft.world.phys.Vec3(blade.m30(),blade.m31(),blade.m32());
                var axis = new net.minecraft.world.phys.Vec3(blade.m10(),blade.m11(),blade.m12());
                var right=new net.minecraft.world.phys.Vec3(blade.m00(),blade.m01(),blade.m02());
                glUniform3f(loc("SpindleSide"),(float)right.dot(f.x),(float)right.dot(f.y),(float)right.dot(f.z));
                glUniform3f(loc("Hilt"), (float)o.dot(f.x), (float)o.dot(f.y), (float)o.dot(f.z));
                glUniform3f(loc("Blade"), (float)axis.dot(f.x), (float)axis.dot(f.y), (float)axis.dot(f.z));
            }
            // The caster's own cinema films the trench from 140 blocks out: keep its sky and flashes.
            uniform("Sky", cfg.skyBlackout ? (local ? 1 : 1 - ease(44, 150, f.o.length())) : 0);
            uniform("Flashes", cfg.impactFrames ? (local ? 1 : 1 - ease(8, 58, f.distance)) : 0);
            uniform("Bloom", .6 + .4 * net.minecraft.util.Mth.clamp(cfg.bloomStrength, 0f, 2f));
            uniform("Reach", f.cast.length());
            uniform("Slope", (.5 * f.cast.width() - 3) / f.cast.length());
            uniform("Axial", f.mine && f.o.length() < 10 ? 1 : 0);
            uniform("Far", far);
            uniform("Seed", (f.cast.seed() & 1023) * (2 * PI / 1024));
            glUniform3f(loc("Origin"), (float)f.o.dot(f.x), (float)f.o.dot(f.y), (float)f.o.dot(f.z));
            glUniform2f(loc("Size"), width, height);
            var basis = f.basis();
            var clip = new Matrix4f(vp).mul(basis);
            glUniformMatrix3fv(loc("ToWorld"), false, new Matrix3f(basis).get(stack.mallocFloat(9)));
            glUniformMatrix4fv(loc("VP"), false, clip.get(stack.mallocFloat(16)));
            glUniformMatrix4fv(loc("InvVP"), false, clip.invert().get(stack.mallocFloat(16)));
            glDrawArrays(GL_TRIANGLES, 0, 3);
            return true;
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glUseProgram(old);
            glBindVertexArray(oldVao);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, t1);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, t0);
            glActiveTexture(active);
            if (d) glEnable(GL_DEPTH_TEST);
            if (b) glEnable(GL_BLEND);
            if (c) glEnable(GL_CULL_FACE);
            glDepthMask(write);
        }
    }

    @Override public void close() {
        glDeleteTextures(color);
        glDeleteTextures(depth);
        glDeleteVertexArrays(vao);
        glDeleteProgram(program);
        color = depth = vao = program = width = height = 0;
    }
    static void prepare(com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.Camera camera,float partial) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        var vp=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix()).mul(pose.last().pose());
        EaPortable.scene(mc.getMainRenderTarget(),camera.getPosition(),vp,partial);
    }
    static boolean aiming(net.godwand.client.enuma.EaFrame f) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        return f.mine && f.windup<0 && f.cancel<0 && f.raw>=280 && !mc.options.hideGui
                && !mc.gameRenderer.getMainCamera().isDetached();
    }
}
