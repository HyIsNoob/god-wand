package net.godwand.neoforge.client.enuma;

import net.godwand.client.enuma.EaFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.godwand.api.client.GodWandClientApi;
import net.godwand.config.GodWandConfig;
import net.godwand.enuma.EaClient;
import net.godwand.enuma.EaView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import static java.lang.Math.*;
import static org.lwjgl.opengl.GL33C.*;

@EventBusSubscriber(modid="godwand", value=Dist.CLIENT)
public final class EaCinema {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Map<Integer, Vec3> hands = new HashMap<>();
    private static EaModel model;
    private static EaStorm storm;
    private static boolean shaderFailed, meshFailed;
    private static Long skip, leading;

    @EventBusSubscriber(modid="godwand", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent e) {
            net.godwand.client.EaPortable.useNativeRenderer(EaCinema::hideHud, EaCinema::skipCamera, () -> shown);
            e.registerReloadListener((ResourceManagerReloadListener) resources -> {
                releaseGraphics();
                shaderFailed = meshFailed = false;
                try {
                    model = new EaModel(resources);
                } catch (Exception ex) {
                    LOG.warn("Ea model unavailable. Leaving the vanilla camera and hand in place.", ex);
                }
                // Compile on the render thread during reload, before the first cast heartbeat.
                if (GodWandConfig.CLIENT.postEffects && RenderSystem.isOnRenderThread()) {
                    try {
                        storm = new EaStorm(resources);
                    } catch (Exception failure) {
                        shaderFailed = true;
                        LOG.warn("Ea shader unavailable. Using world ribbons.", failure);
                    }
                }
            });
        }
    }

    private static EaView embers;
    private static int emberTick;

    private static void releaseGraphics() {
        embers = null;
        if (storm != null) storm.close();
        storm = null;
        model = null;
        directed=aimPainted=false;
        EaDirector.lens=1;
        hands.clear();
        EaActor.reload();
    }

    @SubscribeEvent public static void close(GameShuttingDownEvent event) {
        releaseGraphics();
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        shown=null;
        directed=aimPainted=false;
        EaDirector.lens=1;
        hands.clear();
        leading = skip = null;
    }

    private static EaView cast(Entity e) {
        if (e == null || e.level() != MC.level || !e.isAlive()) return null;
        for (EaView v : EaClient.casts()) if (v.ownerId() == e.getId()) return v;
        return null;
    }

    private static boolean draws() { return !meshFailed && model != null; }
    /** Ea poses the vanilla player model only. Its blade is drawn for every caster. */
    private static boolean animate(LivingEntity e) {
        return draws() && e instanceof AbstractClientPlayer && !GodWandClientApi.shouldSuppressVanillaPose(e);
    }
    // A vanilla player's hand comes from the model it was drawn with. A mob, or a player
    // drawn by another mod, has no hand to read.
    private static Vec3 handOf(LivingEntity e, EaFrame f, float partial, Vec3 camera) {
        Vec3 hand = hands.get(e.getId());
        return hand != null || animate(e) ? hand : EaActor.insertGrip(e, f, partial, camera);
    }

    public static float cape(LivingEntity player,float partial) {
        var v=cast(player);
        if (v==null) return 0;
        double t=v.age()+partial, r=v.releaseAge()+partial-EaView.THRUST_TICKS;
        double gust=v.releaseAge()<0 ? 0 : exp(-max(0,r)/15)*clamp(r/3,0.,1.);
        double fade=v.cancelAge()>=0 ? 1-clamp((v.cancelAge()+partial)/12,0.,1.) :
                1-clamp((r-EaView.HOLD_TICKS-78)/34,0.,1.);
        return (float)(fade*(clamp(t/36,0.,1.)*(.11+.035*sin(t*.24))
                +clamp((t-90)/170,0.,1.)*(.32+.07*sin(t*.42))+.78*gust));
    }

    public static boolean pose(PlayerModel<?> m, LivingEntity player, float partial) {
        var v = cast(player);
        if (v == null || !animate(player)) return false;
        partial = clamp(partial, 0f, 1f);
        var frame=new EaFrame(v,partial,Vec3.ZERO,player==MC.player);
        EaActor.pose(m,player,frame,partial);
        return true;
    }

    public static boolean grip(PlayerModel<?> m, LivingEntity player, PoseStack poses) {
        if (cast(player) == null || !draws()) return false;
        poses.pushPose();
        try {
            hands.put(player.getId(), handPosition(m, player, poses));
        } finally {
            poses.popPose();
        }
        return true;
    }

    static Vec3 handPosition(PlayerModel<?> model, LivingEntity player, PoseStack poses) {
        model.translateToHand(player.getMainArm(), poses);
        poses.translate(-EaActor.side(player) / 16., .50, 0);
        var hand = poses.last().pose();
        return new Vec3(hand.m30(), hand.m31(), hand.m32());
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hand(RenderHandEvent e) {
        if (cast(MC.player) != null && draws()) e.setCanceled(true);
    }

    @SubscribeEvent public static void key(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        if (MC.screen == null && MC.options.keyShift.matches(event.getKey(),event.getScanCode()))
            net.godwand.enuma.EaClient.cancelTap();
    }

    private static boolean skipCamera() {
        var v = cast(MC.player);
        if (v == null || !directed) return false;
        skip = v.seed();
        return true;
    }

    public record View(Vec3 pos, float yaw, float pitch, float roll, boolean detached) {}

    private static boolean hideHud() {
        var view = cast(MC.player);
        if (view == null || MC.getCameraEntity()!=MC.player || MC.screen!=null || view.cancelAge()>=0) return false;
        boolean aiming = view.releaseAge()<0 && view.age()>=EaView.READY_TICKS;
        return aiming || (GodWandConfig.CLIENT.enumaCamera && (skip == null || skip != view.seed()) && draws());
    }

    // Leave options untouched. Only the local caster owns this layer.
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hud(RenderGuiEvent.Pre event) {
        if (!hideHud()) return;
        var view = cast(MC.player);
        boolean aiming = view.releaseAge()<0 && view.age()>=EaView.READY_TICKS;
        event.setCanceled(true);
        if (aiming && !directed && !MC.options.hideGui) {
            var gui = event.getGuiGraphics();
            int x = gui.guiWidth()/2, y = gui.guiHeight()/2;
            // The active first-person shader already draws its own gold sight.
            if (!aimPainted) {
                gui.fill(x-6,y,x-3,y+1,0xffffda81);
                gui.fill(x+4,y,x+7,y+1,0xffffda81);
            }
            float delay = view.age() - EaView.READY_TICKS - 60;
            if (GodWandConfig.CLIENT.dominionGuide && delay >= 0) {
                var key = MC.options.keyUse;
                var hint = key.matchesMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT)
                        ? net.minecraft.network.chat.Component.translatable("message.godwand.enuma_ready")
                        : net.minecraft.network.chat.Component.translatable("message.godwand.enuma_use",key.getTranslatedKeyMessage());
                int alpha = Math.min(220, 24 + (int)(delay*28));
                gui.pose().pushPose();
                gui.pose().translate(x,gui.guiHeight()-25,0);
                gui.pose().scale(.8f,.8f,1f);
                gui.drawCenteredString(MC.font,hint,0,0,(alpha<<24)|0xffdfa3);
                gui.pose().popPose();
            }
        }
    }

    private static boolean directed, aimPainted;
    private static GodWandClientApi.CameraPose shown;
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void lens(ViewportEvent.ComputeFov event) {
        if (directed && event.usedConfiguredFov() && MC.player!=null &&
                MC.getCameraEntity()==MC.player && cast(MC.player)!=null) {
            double authored = clamp(70.*EaDirector.lens,24.,122.);
            event.setFOV(authored+(event.getFOV()-authored)*EaDirector.playerLens);
        }
    }

    public static View camera(Entity entity, float partial, Vec3 vanilla, float yaw, float pitch, float roll) {
        directed=aimPainted=false;
        shown=null;
        EaDirector.lens=1;
        EaDirector.cutFlash=0;
        if (MC.player == null || entity != MC.player) return null;
        var v = cast(entity);
        if (v == null) return null;
        // The body is drawn at feet(), so the vanilla camera has to ride the same smoothed lift.
        Vec3 moved = v.cancelAge() < 0 ? feet(MC.player, partial).subtract(entity.getPosition(partial)) : Vec3.ZERO;
        vanilla = vanilla.add(moved);
        View plain = moved.lengthSqr() < 1e-12 ? null : new View(vanilla, yaw, pitch, roll, false);
        if (!GodWandConfig.CLIENT.enumaCamera || (skip != null && skip == v.seed())
                || !draws() || MC.screen != null) return plain;
        // The camera runs on the client tick counter the view's age is built from
        // offset to the cast's age: server age can repeat one tick and skip the next,
        // which showed as a freeze then a jump. The offset is set at the start and only
        // re-synced on a real gap.
        double local=net.godwand.enuma.EaClient.ticks()+partial, target=v.age()+partial;
        if (v.seed()!=clockSeed || Math.abs(local+clockOffset-target)>2.5) clockOffset=target-local;
        clockSeed=v.seed();
        partial+=(float)(local+clockOffset-target);
        View result = EaDirector.frame(MC.player, new EaFrame(v, partial, vanilla, true), partial, vanilla, yaw, pitch, roll);
        directed = result != null;
        if (directed) shown = new GodWandClientApi.CameraPose(result.pos(), result.yaw(), result.pitch());
        return directed ? result : plain;
    }
    private static long clockSeed;
    private static double clockOffset;

    // The server lifts the caster with one teleport per tick, which the client
    // does not interpolate: the body and every camera tied to it stepped each tick.
    // Ease between tick positions over one real tick instead.
    private static Vec3 liftFrom, liftTo;
    private static long liftAt;
    static Vec3 feet(LivingEntity e, float partial) {
        if (e != MC.player || cast(e) == null) return e.getPosition(partial);
        Vec3 now = e.position();
        long t = System.nanoTime();
        if (liftTo == null || now.distanceToSqr(liftTo) > 4) { liftFrom = liftTo = now; liftAt = t; }
        else if (!now.equals(liftTo)) { liftFrom = shown(t); liftTo = now; liftAt = t; }
        return shown(t);
    }
    private static Vec3 shown(long t) {
        double tick = MC.level == null ? 5e7 : MC.level.tickRateManager().nanosecondsPerTick();
        return liftFrom.lerp(liftTo, Math.min(1, (t - liftAt) / tick));
    }
    static Vec3 eye(LivingEntity e, float partial) { return feet(e, partial).add(0, e.getEyeHeight(), 0); }
    @SubscribeEvent public static void smoothLift(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre event) {
        var e = event.getEntity();
        if (e != MC.player || cast(e) == null) return;
        float partial = event.getPartialTick();
        Vec3 offset = feet(e, partial).subtract(e.getPosition(partial));
        event.getPoseStack().translate(offset.x, offset.y, offset.z);
    }

    // World-space hilt and blade axis of the local caster, for the solo blade shot.
    static Vec3 bladeHilt, bladeAxis;
    static double bladeRaw=-1;

    @SubscribeEvent public static void begin(RenderFrameEvent.Pre event) {
        directed=aimPainted=false;
        EaDirector.lens=1;
        hands.clear();
    }

    private static Matrix4f lightSource(EaFrame f, Matrix4f view, Matrix4f projection, boolean first, float partial, Vec3 camera) {
        if (f.release >= 11 || f.raw < 1 || !(MC.level.getEntity(f.cast.ownerId()) instanceof LivingEntity player)
                || !draws()) return null;
        if (first) {
            float scale = clamp(1.428f / abs(projection.m11()), .4f, 1.65f);
            return new Matrix4f(view).invert().mul(EaActor.firstPerson(MC.player, f, scale, false));
        }
        var grip = handOf(player, f, partial, camera);
        return grip == null ? null : EaActor.world(f, player, partial, grip, new Matrix4f());
    }

    private static Vec3 tip(EaFrame f, LivingEntity player, boolean first, Matrix4f projection, Matrix4f view, float partial, Vec3 camera) {
        Matrix4f blade;
        if (first) {
            float scale = clamp(1.428f / abs(projection.m11()), .4f, 1.65f);
            blade = new Matrix4f(view).invert().mul(EaActor.firstPerson(MC.player, f, scale, false));
        } else {
            var hand = hands.get(player.getId());
            if (hand == null) hand = EaActor.insertGrip(player, f, partial, camera);
            blade = EaActor.world(f, player, partial, hand, new Matrix4f());
        }
        var end = blade.transformPosition(new org.joml.Vector3f(0, 1.64f, 0));
        return new Vec3(end.x, end.y, end.z);
    }

    private static boolean volume(EaFrame f, Matrix4f vp, Matrix4f blade, double far) {
        if (shaderFailed || !GodWandConfig.CLIENT.postEffects || f.raw < 1 || (f.opacity < .001 && f.release < 112+EaView.HOLD_TICKS)) return false;
        try {
            if (storm == null) storm = new EaStorm(MC.getResourceManager());
            boolean drawn=storm.draw(MC.getMainRenderTarget(), vp, f, blade, far);
            if (drawn && EaStorm.aiming(f)) aimPainted=true;
            return drawn;
        } catch (Exception failure) {
            shaderFailed = true;
            if (storm != null) storm.close();
            storm = null;
            LOG.warn("Ea storm unavailable. Using world ribbons until next resource reload.", failure);
            return false;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || MC.level == null || MC.player == null || meshFailed) return;
        var casts = EaClient.casts();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (casts.isEmpty()) {
            leading = skip = null;
            // Only the depth pass outlives the cast. Never hold the camera or a level reference.
            var v = embers;
            if (v == null) return;
            int dt = MC.player.tickCount - emberTick;
            if (dt < 0 || dt > 52 || v.ownerId() != MC.player.getId()) {
                embers = null;
                return;
            }
            var tail = new EaView(v.ownerId(),v.seed(),v.origin(),v.direction(),v.length(),v.width(),
                    v.age()+dt,v.releaseAge()+dt,-1,v.pedestal());
            volume(new EaFrame(tail,partial,e.getCamera().getPosition(),true),
                    new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()),null,
                    max(32,MC.options.getEffectiveRenderDistance()*16));
            return;
        }
        embers = null;
        for (var v : casts) {
            if (v.ownerId()==MC.player.getId() && v.cancelAge()<0 && v.releaseAge()>=EaView.THRUST_TICKS+112+EaView.HOLD_TICKS) {
                embers = v;
                emberTick = MC.player.tickCount;
            }
        }
        var camera = e.getCamera();
        var view = new Matrix4f(e.getModelViewMatrix());
        double far = max(32, MC.options.getEffectiveRenderDistance() * 16);
        var frames = new ArrayList<EaFrame>();
        for (var v : casts) {
            var f = new EaFrame(v, partial, camera.getPosition(), v.ownerId() == MC.player.getId());
            if (f.distance < far) frames.add(f);
        }
        if (frames.isEmpty()) return;
        frames.sort(Comparator.comparingDouble(f -> f.mine ? -1000 :
                f.distance - (leading != null && f.cast.seed() == leading ? 8 : 0)));
        var main = frames.getFirst();
        leading = main.cast.seed();
        boolean eyeView = main.mine && !camera.isDetached() && camera.getEntity() == MC.player;
        var socket = main.mine ? handOf(MC.player, main, partial, camera.getPosition()) : null;
        if (main.mine && socket != null && !eyeView) {
            EaDirector.observe(MC.player, socket, camera.getPosition(), main, partial);
        }
        // Supply one shared socket for the blade, lighting and returning circuit.
        if (main.mine && socket == null && !eyeView && main.windup >= 0 && main.windup < 12.15
                && animate(MC.player)) {
            hands.put(MC.player.getId(), EaActor.insertGrip(MC.player, main, partial, camera.getPosition()));
        }
        for (int i = 0; i < frames.size(); i++) {
            var f = frames.get(i);
            if (f.swing > 0 && MC.level.getEntity(f.cast.ownerId()) instanceof LivingEntity player && draws())
                frames.set(i, new EaFrame(f.cast,partial,camera.getPosition(),f.mine,
                        tip(f,player,i==0 && eyeView,e.getProjectionMatrix(),view,partial,camera.getPosition())));
        }
        main = frames.getFirst();
        var light = lightSource(main,view,e.getProjectionMatrix(),eyeView,partial,camera.getPosition());
        boolean shaded = volume(main, new Matrix4f(e.getProjectionMatrix()).mul(view), light, far);
        // Save raw state around vanilla vertex uploads. The storm pass restores its own bindings.
        boolean depth = glIsEnabled(GL_DEPTH_TEST), write = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        int func = glGetInteger(GL_DEPTH_FUNC);
        var shader = RenderSystem.getShader();
        float[] color = RenderSystem.getShaderColor().clone();
        try {
            for (int i = min(frames.size(), 8) - 1; i >= 0; i--) {
                var f = frames.get(i);
                boolean first = f.mine && !camera.isDetached() && camera.getEntity() == MC.player;
                Matrix4f blade = null;
                var actor = MC.level.getEntity(f.cast.ownerId());
                if (actor instanceof LivingEntity player && draws()) {
                    Vec3 hand = first ? null : handOf(player, f, partial, camera.getPosition());
                    if (first) {
                        float scale = clamp(1.428f / abs(e.getProjectionMatrix().m11()), .4f, 1.65f);
                        blade = EaActor.firstPerson(MC.player, f, scale, true);
                    } else if (hand != null && hand.lengthSqr() < 56 * 56) {
                        blade = EaActor.world(f, player, partial, hand, view);
                    }
                    if (blade != null) {
                        if (f.mine) {
                            var wb = new Matrix4f(view).invert().mul(blade);
                            var h = wb.transformPosition(new org.joml.Vector3f());
                            var tip = wb.transformPosition(new org.joml.Vector3f(0, 1.64f, 0));
                            Vec3 cam = camera.getPosition();
                            bladeHilt = cam.add(h.x, h.y, h.z);
                            bladeAxis = new Vec3(tip.x-h.x, tip.y-h.y, tip.z-h.z).normalize();
                            bladeRaw = f.raw;
                        }
                        // Solo blade shot: the world is painted out, so let the blade draw over
                        // the (now black) hand and body instead of being cut by their depth.
                        if (f.mine && !first && EaDirector.solo(f) && f.raw<188) glClear(GL_DEPTH_BUFFER_BIT);
                        model.draw(blade,f);
                    }
                }
                boolean lite = GodWandConfig.CLIENT.liteVfx || i > 0;
                float bodyYaw=actor instanceof LivingEntity body
                        ? net.minecraft.util.Mth.rotLerp(partial,body.yBodyRotO,body.yBodyRot) : 0;
                new EaThreads(view, f, far, lite).draw(blade, i > 0 || !shaded, i == 0, bodyYaw, first);
            }
        } catch (RuntimeException failure) {
            meshFailed = true;
            LOG.warn("Ea mesh failed. Restoring vanilla hand and camera until next resource reload.", failure);
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.depthMask(write);
            RenderSystem.depthFunc(func);
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }
    }
}
