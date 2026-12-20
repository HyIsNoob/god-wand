package net.godwand.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.godwand.client.enuma.EaBlade;
import net.godwand.client.enuma.EaFrame;
import net.godwand.client.enuma.EaPaths;
import net.godwand.config.GodWandConfig;
import net.godwand.enuma.EaClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

import static java.lang.Math.*;
import net.minecraft.util.Mth;
import static net.godwand.client.enuma.EaMotion.LIFT;
import static net.godwand.client.enuma.Timing.ease;

/** Depth-tested world quads on loaders without EaCinema. Reuses the GLB, rotor phases
 * and pressure paths. Each layer has a separate budget from the Blue/Red spells. */
public final class EaPortable extends EaGeometryPass {
    private static EaVolume volume;
    private static boolean volumeFailed;
    private static long shadedSeed;
    private static boolean shaded;
    public static void release() {
        if(volume!=null)volume.close();
        volume=null; volumeFailed=shaded=false;
        model=null; failed=false;
    }
    static void scene(com.mojang.blaze3d.pipeline.RenderTarget target,Vec3 eye,Matrix4f vp,float partial) {
        shaded=false;
        var mc=Minecraft.getInstance();
        if(volumeFailed || mc.level==null || mc.player==null)return;
        double far=max(32,mc.options.getEffectiveRenderDistance()*16);
        EaFrame nearest=null;
        for(var cast:EaClient.casts()) {
            var f=new EaFrame(cast,partial,eye,cast.ownerId()==mc.player.getId());
            if(f.distance<far && (nearest==null || f.mine || !nearest.mine && f.distance<nearest.distance))nearest=f;
        }
        if(nearest==null)return;
        try {
            if(volume==null)volume=new EaVolume(mc.getResourceManager());
            Matrix4f sword=null;
            if(mc.level.getEntity(nearest.cast.ownerId()) instanceof LivingEntity actor)
                sword=blade(actor,nearest.mine && !directed && mc.options.getCameraType().isFirstPerson(),nearest,partial,eye,actor.getViewVector(partial));
            shaded=volume.draw(target,vp,nearest,sword,far);
            shadedSeed=nearest.cast.seed();
        } catch(Exception ex) {
            volumeFailed=true;
            net.godwand.GodWandMod.LOGGER.warn("Ea screen pass unavailable. Using world geometry.",ex);
        }
    }
    private static boolean nativeRenderer;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private final GateDraw.Ctx ctx;
    private static ModelBuffer model;
    private static boolean failed;

    public static void useNativeRenderer() {
        nativeRenderer = true;
    }

    static boolean active() {
        return !nativeRenderer && !EaClient.casts().isEmpty();
    }

    static net.godwand.enuma.EaView cast(int id) {
        for (var cast : EaClient.casts()) if (cast.ownerId() == id) return cast;
        return null;
    }

    static boolean animate(LivingEntity actor, float partial, net.minecraft.client.model.geom.ModelPart right,
                           net.minecraft.client.model.geom.ModelPart left) {
        var v = cast(actor.getId());
        if (v == null || net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(actor)) return false;
        var frame = new EaFrame(v,partial,v.origin(),false);
        boolean main = actor.getMainArm() == HumanoidArm.RIGHT;
        var arm = main ? right : left;
        var brace = main ? left : right;
        double t = frame.heldAge;
        double draw = ease(8,35,t), lift = frame.rise * (1-frame.swing);
        double weight = ease(0,6,t)*frame.opacity;
        double x = -.25 - 1.14 * draw - 1.43 * lift;
        x += (-Math.PI*.5 - Math.asin(Math.max(-1,Math.min(1,frame.z.y))) - x)*frame.swing;
        x += .83*frame.lower;
        arm.xRot += (float)((x-arm.xRot)*weight);
        arm.zRot += (float)(((main ? 1 : -1)*(.18-.32*lift)*(1-frame.swing)-arm.zRot)*weight);
        brace.xRot += (float)((-.54+.84*frame.swing-brace.xRot)*weight);
        return true;
    }

    private EaPortable(GateDraw.Ctx ctx, EaFrame frame, double far, boolean lite) {
        super(new Matrix4f(), frame, far, lite);
        this.ctx = ctx;
    }

    static int emit(VertexConsumer v, Matrix4f matrix, Vec3 eye, Vec3 look, int layer, float partial) {
        if (!active() || layer > 1) return 0;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        double far = max(32, mc.options.getEffectiveRenderDistance() * 16);
        var frames = new ArrayList<EaFrame>();
        for (var cast : EaClient.casts()) {
            var f = new EaFrame(cast, partial, eye, cast.ownerId() == mc.player.getId());
            if (f.distance < far) frames.add(f);
        }
        frames.sort(Comparator.comparingDouble(f -> f.mine ? -1 : f.distance));
        var ctx = new GateDraw.Ctx();
        ctx.v = v;
        ctx.m = matrix;
        ctx.eye = Vec3.ZERO; // EaPaths already emits camera-relative geometry.
        ctx.layer = layer;
        ctx.nearMin = .045;
        ctx.nearMax = .28;
        ctx.maxQuads = GodWandConfig.CLIENT.liteVfx ? 24576 : 46080;
        int models = 0;
        for (int i = 0; i < min(8, frames.size()) && GateDraw.room(ctx); i++) {
            var f = frames.get(i);
            boolean lite = i > 0 || GodWandConfig.CLIENT.liteVfx;
            Matrix4f blade = null;
            float bodyYaw = 0;
            boolean first = false;
            if (f.o.lengthSqr() < 48 * 48 && mc.level.getEntity(f.cast.ownerId()) instanceof LivingEntity actor) {
                bodyYaw = actor.yBodyRot;
                first = f.mine && !directed && mc.options.getCameraType().isFirstPerson();
                blade = blade(actor, first, f, partial, eye, look);
            }
            var paths = new EaPortable(ctx, f, far, lite);
            if (f.mine && blade != null && !first) {
                bladeRaw=f.raw;
                bladeHilt=eye.add(blade.m30(),blade.m31(),blade.m32());
                bladeAxis=new Vec3(blade.m10(),blade.m11(),blade.m12()).normalize();
            }
            int budget = ctx.maxQuads;
            if (layer <= 0 && blade != null && f.reveal > .001 && models == 0) ctx.maxQuads -= ModelBuffer.TRIANGLES;
            boolean fallback=!shaded || shadedSeed!=f.cast.seed();
            if (layer == 0) paths.effects(blade,fallback,i == 0,bodyYaw,first,0);
            else paths.paths(blade,fallback,i == 0 && fallback);
            ctx.maxQuads = budget;
            if (blade != null && layer <= 0 && f.reveal > .001 && models < (lite && i == 0 ? 1 : 2)
                    && ctx.maxQuads - ctx.quads >= ModelBuffer.TRIANGLES) {
                if (model == null && !failed) {
                    try {
                        model = new ModelBuffer(new EaBlade(mc.getResourceManager()));
                    } catch (Exception ex) {
                        failed = true;
                        net.godwand.GodWandMod.LOGGER.warn("Cannot read Ea mesh. Keeping storm paths.", ex);
                    }
                }
                if (model != null) {
                    ctx.quads += model.draw(ctx, f, blade, look);
                    models++;
                }
            }
        }
        return ctx.quads;
    }

    private static Matrix4f blade(LivingEntity entity, boolean first, EaFrame f, float partial, Vec3 eye, Vec3 look) {
        int sign = entity.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 view = first ? look : entity.getViewVector(partial);
        Vec3 dir = f.release >= 0 ? f.z : view;
        Vec3 right = dir.cross(abs(dir.y) > .999 ? new Vec3(0, 0, 1) : UP).normalize();
        Vec3 up = first ? right.cross(dir) : UP;
        double draw = ease(7, 37, f.heldAge);
        double lifting = f.rise * (1 - f.swing);
        double vertical = -.78 + .44 * draw + (first ? .04 : .62) * lifting - .32 * f.lower;
        Vec3 grip = first ? Vec3.ZERO : entity.getEyePosition(partial).subtract(eye);
        grip = grip.add(right.scale(sign * (first ? .49 : .38))).add(up.scale(vertical))
                .add(view.scale(first ? 1.04 - .27 * f.swing : .43 - .27 * lifting));
        if (!first) return world(f,entity,partial,grip,new Matrix4f());
        double tilt = 2.91 - 2.36 * draw - .48 * f.rise;
        tilt += ((first ? PI * .5 : acos(max(-1, min(1, dir.y)))) - tilt) * f.swing + .85 * f.lower;
        Vec3 forward = first ? dir : new Vec3(dir.x, 0, dir.z).normalize();
        if (forward.lengthSqr() < .01) forward = UP.cross(right);
        Vec3 axis = up.scale(cos(tilt)).add(forward.scale(sin(tilt)))
                .add(right.scale(sign * (first ? -.15 : .09) * (1 - f.swing))).normalize();
        Vec3 z = right.cross(axis).normalize();
        Vec3 x = axis.cross(z).normalize();
        return new Matrix4f().set((float)x.x, (float)x.y, (float)x.z, 0,
                (float)axis.x, (float)axis.y, (float)axis.z, 0,
                (float)z.x, (float)z.y, (float)z.z, 0,
                (float)grip.x, (float)grip.y, (float)grip.z, 1).scale(first ? .79f : .94f);
    }

    static Vec3 bladeHilt, bladeAxis;
    static double bladeRaw=-1;
    private static boolean directed;
    public static boolean hideHud() {
        return active() && GodWandConfig.CLIENT.enumaCamera && EaClient.rotationLocked();
    }
    public static net.godwand.neoforge.client.crimson.CrimsonClient.View camera(net.minecraft.world.entity.Entity entity,float partial,Vec3 vanilla,float yaw,float pitch,float roll) {
        directed=false;
        var mc=Minecraft.getInstance();
        if (!active() || mc.player==null || entity!=mc.player || mc.screen!=null || !GodWandConfig.CLIENT.enumaCamera) return null;
        var cast=cast(entity.getId());
        if(cast==null)return null;
        EaDirector.lens=1;
        var result=EaDirector.frame(mc.player,new EaFrame(cast,partial,vanilla,true),partial,vanilla,yaw,pitch,roll);
        directed=result!=null && result.detached();
        return result;
    }
    public static double lens(double fov) {
        if (!active() || !directed) return fov;
        double authored=net.minecraft.util.Mth.clamp(70.*EaDirector.lens,24.,122.);
        return authored+(fov-authored)*EaDirector.playerLens;
    }
    private int corner;
    @Override protected void vertex(Vec3 v,int color) {
        if (!GateDraw.room(ctx)) return;
        GateDraw.vertex(ctx,v,color & 0xffffff,(color >>> 24)/255.,GateAtlas.SOLID_U,GateAtlas.SOLID_V);
        if (++corner==4) { corner=0;ctx.quads++; }
    }
    static double lift(EaFrame f) { return LIFT.at(f.raw-64); }
    // Solemn guard after the draw: the blade upright before the face.
    static double guard(EaFrame f) { return ease(92,103,f.raw)*(1-ease(208,228,f.raw)); }
    static double strike(EaFrame f) { return f.swing; }

    static int side(LivingEntity player) {
        return player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
    }

    static double lock(double a) {
        return ease(104,105.25,a)-1.24*ease(105.25,107.6,a)+.24*ease(107.6,110.2,a);
    }

    static double hilt(double a) {
        return -.37+1.45*ease(23,49,a)-.066*ease(74,84,a)+.80*ease(84,97,a);
    }

    static Matrix4f world(EaFrame f, LivingEntity player, float partial, Vec3 grip, Matrix4f view) {
        double yaw = toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        double aimYaw = abs(f.z.y) > .9999 ? yaw : atan2(-f.z.x, f.z.z);
        double twist = atan2(sin(aimYaw - yaw), cos(aimYaw - yaw));
        double draw = ease(10, 29, f.heldAge);
        double swing = strike(f);
        double tilt = 2.97 - draw * 2.37 - .60 * lift(f);
        double lean = .10 + .47 * sin(PI * draw) - .1 * lift(f);
        // Pivot about the grip only once the tip is free of the floor.
        // The wrist and the guard finish their arcs at the same instant.
        if (f.raw < 103) {
            Vec3 fixed=f.gate.add(0,hilt(f.raw),0);
            grip=fixed.lerp(grip,ease(94,103,f.raw));
        }
        double guard=guard(f);
        if(f.raw<104) {
            tilt=PI*(1-ease(89,104,f.raw));
            lean=0;
        } else {
            tilt*=1-guard;
        }
        // Short detent on the spindle, then settle without rotating the grip off its pivot.
        tilt+=.065*lock(f.raw);
        lean *= 1-guard;
        tilt += (acos(Mth.clamp(f.z.y, -1., 1.)) - tilt) * swing;
        tilt = tilt * (1 - f.lower) + 2.45 * f.lower;
        return new Matrix4f(view).translate((float)grip.x, (float)grip.y, (float)grip.z)
                .rotateY((float)(-yaw - twist * swing))
                .rotateX((float)tilt).rotateZ((float)(side(player) * lean * (1 - swing)))
                .rotateY((float)(-side(player) * (.67-.36*swing))).scale(.94f);
    }

    /** The shared atlas pass tests depth but does not write it. Sort the mesh from
     * far to near and repeat the final vertex to fit its four-vertex primitive. */
    private static final class ModelBuffer implements EaBlade.Sink {
        static final int TRIANGLES = EaBlade.TRIANGLES;
        private final EaBlade blade;
        private final GateDraw.Record data = new GateDraw.Record();
        private final float[] xyz = new float[9 * TRIANGLES];
        private final int[] colors = new int[3 * TRIANGLES];
        private final long[] order = new long[TRIANGLES];
        private final Vector3f tmp = new Vector3f();
        private int count;

        ModelBuffer(EaBlade blade) { this.blade = blade; }

        @Override public void vertex(Matrix4f local, float x, float y, float z, int color) {
            local.transformPosition(tmp.set(x, y, z));
            xyz[count * 3] = tmp.x;
            xyz[count * 3 + 1] = tmp.y;
            xyz[count * 3 + 2] = tmp.z;
            colors[count++] = color;
        }

        int draw(GateDraw.Ctx ctx, EaFrame f, Matrix4f pose, Vec3 look) {
            count = 0;
            var camera = new Matrix4f().lookAlong((float)look.x, (float)look.y, (float)look.z,
                    0, abs(look.y) > .999 ? 0 : 1, abs(look.y) > .999 ? 1 : 0);
            blade.emit(pose, camera, f, this);
            int triangles = count / 3;
            for (int t = 0; t < triangles; t++) {
                int k = t * 9;
                double depth = (xyz[k] + xyz[k+3] + xyz[k+6]) * look.x
                        + (xyz[k+1] + xyz[k+4] + xyz[k+7]) * look.y
                        + (xyz[k+2] + xyz[k+5] + xyz[k+8]) * look.z;
                order[t] = ((long)(depth * 100000) << 32) | t;
            }
            Arrays.sort(order, 0, triangles);
            data.clear();
            for (int i = triangles - 1; i >= 0; i--) {
                int start = 3 * (int)order[i];
                for (int j = 0; j < 4; j++) {
                    int k = start + min(j, 2);
                    data.add(0, xyz[k*3], xyz[k*3+1], xyz[k*3+2], colors[k], GateAtlas.SOLID_U, GateAtlas.SOLID_V);
                }
            }
            data.replay(0, ctx.v, ctx.m);
            return triangles;
        }
    }
}
