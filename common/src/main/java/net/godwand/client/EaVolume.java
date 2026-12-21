package net.godwand.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.client.enuma.EaBlade;
import net.godwand.client.enuma.EaFrame;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static java.lang.Math.*;
import static net.godwand.client.enuma.Timing.ease;
import static org.lwjgl.opengl.GL33C.*;

/** One shared depth-aware pass and version-isolated GPU primitives for EaPortable. */
final class EaVolume implements AutoCloseable {
    private static final Matrix4f IDENTITY = new Matrix4f();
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
            var mc=Minecraft.getInstance();
            boolean local = f.mine && cfg.enumaCamera && (f.raw<8 || f.raw>=269 || cameraDetached()) && f.cancel<0 && mc.getCameraEntity()==mc.player;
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
                var o = new Vec3(blade.m30(),blade.m31(),blade.m32());
                var axis = new Vec3(blade.m10(),blade.m11(),blade.m12());
                var right=new Vec3(blade.m00(),blade.m01(),blade.m02());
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

    static boolean deferred() { return false; }
    static boolean ready() { return true; }
    static RenderTarget mainTarget() { return Minecraft.getInstance().getMainRenderTarget(); }
    static Vec3 cameraPos(Camera c) { return c.getPosition(); }
    static boolean cameraDetached() { return Minecraft.getInstance().gameRenderer.getMainCamera().isDetached(); }
    static boolean hudHidden() { return Minecraft.getInstance().options.hideGui; }
    static boolean hasScreen() { return Minecraft.getInstance().screen != null; }
    static boolean isSlim(AbstractClientPlayer p) { return p.getSkin().model().toString().equalsIgnoreCase("SLIM"); }
    static void clearDepth() { glClear(GL_DEPTH_BUFFER_BIT); }

    static boolean aiming(EaFrame f) {
        return f.mine && f.windup<0 && f.cancel<0 && f.raw>=280 && !hudHidden() && !cameraDetached();
    }

    static void copySkinLayers(Object modelObj) {
        if (modelObj instanceof PlayerModel<?> m) {
            m.leftPants.copyFrom(m.leftLeg);
            m.rightPants.copyFrom(m.rightLeg);
            m.leftSleeve.copyFrom(m.leftArm);
            m.rightSleeve.copyFrom(m.rightArm);
            m.hat.copyFrom(m.head);
            m.jacket.copyFrom(m.body);
        }
    }

    static void drawReadyHint(Object guiObj, boolean aimPainted, float delay) {
        if (!(guiObj instanceof GuiGraphics gui)) return;
        var mc = Minecraft.getInstance();
        int x = gui.guiWidth() / 2, y = gui.guiHeight() / 2;
        if (!aimPainted) {
            gui.fill(x - 6, y, x - 3, y + 1, 0xffffda81);
            gui.fill(x + 4, y, x + 7, y + 1, 0xffffda81);
        }
        if (GodWandConfig.CLIENT.dominionGuide && delay >= 0) {
            var key = mc.options.keyUse;
            var hint = "key.mouse.right".equals(key.saveString())
                    ? Component.translatable("message.godwand.enuma_ready")
                    : Component.translatable("message.godwand.enuma_use", key.getTranslatedKeyMessage());
            int alpha = Math.min(220, 24 + (int)(delay * 28));
            gui.pose().pushPose();
            gui.pose().translate(x, gui.guiHeight() - 25, 0);
            gui.pose().scale(.8f, .8f, 1f);
            gui.drawCenteredString(mc.font, hint, 0, 0, (alpha << 24) | 0xffdfa3);
            gui.pose().popPose();
        }
    }

    static void drawBlade(EaBlade blade, Matrix4f pose, Matrix4f proj, EaFrame frame) {
        boolean depth = glIsEnabled(GL_DEPTH_TEST), write = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        int func = glGetInteger(GL_DEPTH_FUNC);
        var shader = RenderSystem.getShader();
        float[] savedColor = RenderSystem.getShaderColor().clone();
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            float ax = pose.m10(), ay = pose.m11(), az = pose.m12();
            float inv = 1f / (ax * ax + ay * ay + az * az);
            float[] heat = new float[3];
            for (int i = 0; i < 3; i++) {
                double t = frame.heldAge - 22.25 - i * .84;
                heat[i] = (float)((.58 * EaGeometryPass.bridgeLight(frame.raw, i)
                        + ease(0, 5, t) - .54 * ease(5, 12, t))
                        * (1 - ease(4, 16, frame.release)) * frame.opacity);
            }
            float lit = (float)(1 - EaDirector.dip(frame));
            blade.emit(pose, IDENTITY, frame, (local, x, y, z, color) -> {
                float centre = ((local.m30() - pose.m30()) * ax + (local.m31() - pose.m31()) * ay + (local.m32() - pose.m32()) * az) * inv;
                if (centre > .4f) {
                    int r = color >> 16 & 255, g = color >> 8 & 255, blue = color & 255;
                    if (r > 125 && r > 1.9f * g && r > 2 * blue) {
                        float h = heat[centre < .715f ? 0 : centre < 1.17f ? 1 : 2];
                        float hot = h * h * (r > 234 ? 1 : .25f);
                        color = 0xff000000 | Math.min(255, r + (int)(h * 60)) << 16
                                | Math.min(255, g + (int)(hot * 132)) << 8 | Math.min(255, blue + (int)(hot * 78));
                    }
                }
                if (lit < 1) color = 0xff000000 | (int)((color >> 16 & 255) * lit) << 16 | (int)((color >> 8 & 255) * lit) << 8 | (int)((color & 255) * lit);
                b.addVertex(local, x, y, z).setColor(color);
            });
            var mesh = b.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
            if (frame.mine && frame.raw > 112 && frame.raw < 262 && frame.cancel < 0
                    && GodWandConfig.CLIENT.enumaCamera && !GodWandConfig.CLIENT.liteVfx) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.depthMask(false);
                double strength = ease(112, 190, frame.raw) * (1 - ease(236, 262, frame.raw));
                var blur = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 1; i <= 3; i++) {
                    int alpha = (int)((57 - 12 * i) * strength) << 24;
                    blade.emit(pose, IDENTITY, frame, (local, x, y, z, color) -> {
                        if ((color >> 16 & 255) == 255)
                            blur.addVertex(local, x, y, z).setColor(alpha | (color & 0xffffff));
                    }, i * .055);
                }
                var trails = blur.build();
                if (trails != null) BufferUploader.drawWithShader(trails);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(savedColor[0], savedColor[1], savedColor[2], savedColor[3]);
            RenderSystem.depthMask(write);
            RenderSystem.depthFunc(func);
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }
    }

    static void drawThreads(Matrix4f view, Matrix4f proj, EaFrame frame, double far, boolean lite,
                            Matrix4f blade, boolean fallback, boolean sky, float bodyYaw, boolean first) {
        boolean depth = glIsEnabled(GL_DEPTH_TEST), write = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        int func = glGetInteger(GL_DEPTH_FUNC);
        var shader = RenderSystem.getShader();
        float[] savedColor = RenderSystem.getShaderColor().clone();
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL_LEQUAL);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var pass = new EaGeometryPass(view, frame, far, lite) {
                @Override protected void vertex(Vec3 v, int color) {
                    buf.addVertex(view, (float)v.x, (float)v.y, (float)v.z).setColor(color);
                }
            };
            var worldBlade = blade == null ? null : new Matrix4f(view).invert().mul(blade);
            pass.effects(worldBlade, fallback, sky, bodyYaw, first, 0);
            var mesh = buf.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        } finally {
            RenderSystem.restoreProjectionMatrix();
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(savedColor[0], savedColor[1], savedColor[2], savedColor[3]);
            RenderSystem.depthMask(write);
            RenderSystem.depthFunc(func);
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }
    }
}
