package net.godwand.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.config.GodWandConfig;
import net.godwand.skill.IceDomainSequence;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * World renderer for Ice Domain: single-pass GateDraw.Record replay across translucent crystal body
 * and additive glow layers, shaderpack defer (FugaRenderer.shaderPackDefers), and GatePostFx bloom/warp.
 */
public final class IceDomainRenderer {
    private IceDomainRenderer() {}

    static final int QUAD_BUDGET = SilentGateRenderer.QUAD_BUDGET;
    private static final List<GateDraw.Record> RECORDS = new ArrayList<>();
    /** The ice material quads of this frame (drawn with the VFX shader's ice effects). */
    private static final IceFx ICE_FX = new IceFx();

    /** One cast's ice sheet: built from {@code eye} (high above, so nothing in it is faded or pulled), replayed shifted to the camera. */
    private static final class Sheet {
        GateDraw.Record rec = new GateDraw.Record(), prev = new GateDraw.Record();
        Vec3 eye = Vec3.ZERO, cam = Vec3.ZERO, prevEye = Vec3.ZERO;
        double builtAge = -1e9, fade = 1.0;
        boolean hasPrev, settled;
        long key = Long.MIN_VALUE;
    }
    /** (owner, 2026-12-09: the floor "thay đổi object đột ngột") a rebuilt sheet comes in over this many ticks, drawn over the one before. */
    private static final double SHEET_FADE = 10.0;
    private static final java.util.Map<Integer, Sheet> SHEETS = new java.util.HashMap<>();
    private static final List<Sheet> LIVE_SHEETS = new ArrayList<>();
    private static int lastQuadCount;

    private record Deferred(Matrix4f pose, Matrix4f modelView, Matrix4f projection, Camera camera, float partial) {}
    private static Deferred deferred;
    private static float[] bloom;

    public static int lastQuads() { return lastQuadCount; }

    public static boolean active() {
        return !IceDomainCinematic.casts().isEmpty()
                || !IceDomainCinematic.dives().isEmpty()
                || !IceDomainCinematic.slashes().isEmpty()
                || !IceDomainCinematic.bareAuras(0).isEmpty()
                || !IceDomainCinematic.frozenVisuals().isEmpty()
                || !IceDomainCinematic.shatters().isEmpty();
    }

    public static boolean deferForShaderPack(PoseStack pose, Camera camera, float partial) {
        if (!active() || !FugaRenderer.shaderPackDefers()) return false;
        deferred = new Deferred(new Matrix4f(pose.last().pose()), new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), camera, partial);
        return true;
    }

    public static void flushDeferred() {
        Deferred d = deferred;
        deferred = null;
        if (d != null) {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            var stack = RenderSystem.getModelViewStack();
            stack.pushMatrix();
            stack.set(d.modelView());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(d.projection(), VertexSorting.DISTANCE_TO_ORIGIN);
            PoseStack pose = new PoseStack();
            pose.last().pose().set(d.pose());
            try {
                render(pose, d.camera(), d.partial());
            } finally {
                RenderSystem.restoreProjectionMatrix();
                stack.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        }
        float[] b = bloom;
        bloom = null;
        if (b != null) {
            GatePostFx.process(b[0], b[1], b[2], b[3], b[4], b[8], 0f, b[5], b[6], b[7]);
        }
    }

    /** Where a frame's time goes (nanoseconds, summed; read by the QA probe): ground sheet rebuilds, the scene, the GL draws, the rest. */
    public static long profSheet, profScene, profDraw, profAll, profFrames;
    private static boolean lastLiteVfx;

    /**
     * (owner, 2026-12-10: "lưu sẵn hình khối") the frost fields once the wave has set them: built once and replayed, shifted to the moving
     * eye, and built again only when the camera has gone a couple of blocks (their fade near the camera and at range follows it) or every
     * two seconds. Thousands of crystal faces were built anew every frame.
     */
    private static final class FieldCache {
        final GateDraw.Record rec = new GateDraw.Record();
        Vec3 eye;
        long key = Long.MIN_VALUE;
        double builtAge;
    }
    private static final java.util.Map<Integer, FieldCache> FIELDS = new java.util.HashMap<>();
    private static final List<FieldCache> LIVE_FIELDS = new ArrayList<>();

    /** Cached static crystal faces (spikes, lily stem/petals, dome panes) rebuilt only on cast change, 6-block camera move, or 120 ticks. */
    private static final class CrystalCache {
        final IceFx fx = new IceFx();
        Vec3 eye;
        long key = Long.MIN_VALUE;
        double builtAge;
    }
    private static final java.util.Map<Integer, CrystalCache> CRYSTALS = new java.util.HashMap<>();
    private static final List<CrystalCache> LIVE_CRYSTALS = new ArrayList<>();

    /**
     * (owner, 2026-12-10: "tối ưu") a kept build's layers on the card: uploaded once after each rebuild and drawn from there, instead
     * of the tens of thousands of quads of the sheet and the fields being pushed vertex by vertex into a fresh buffer every frame.
     */
    private static final class Gpu {
        final VertexBuffer[] vb = new VertexBuffer[3];
        final boolean[] stale = {true, true, true}, empty = new boolean[3];
    }
    private static final java.util.Map<GateDraw.Record, Gpu> GPU = new java.util.IdentityHashMap<>();

    /** The build in {@code rec} has changed: upload it again before it is next drawn. */
    private static void gpuStale(GateDraw.Record rec) {
        Gpu g = GPU.get(rec);
        if (g != null) java.util.Arrays.fill(g.stale, true);
    }

    /** One layer of a kept build, from its copy on the card, drawn with the bound shader as if replayed through {@code m}. */
    private static void gpuDraw(GateDraw.Record rec, int layer, Matrix4f m) {
        Gpu g = GPU.computeIfAbsent(rec, k -> new Gpu());
        if (g.stale[layer]) {
            g.stale[layer] = false;
            BufferBuilder b = begin();
            rec.replay(layer, b, new Matrix4f());
            MeshData mesh = b.build();
            g.empty[layer] = mesh == null;
            if (mesh != null) {
                if (g.vb[layer] == null) g.vb[layer] = new VertexBuffer(VertexBuffer.Usage.STATIC);
                g.vb[layer].bind();
                g.vb[layer].upload(mesh);
                VertexBuffer.unbind();
            }
        }
        if (g.empty[layer] || g.vb[layer] == null || RenderSystem.getShader() == null) return;
        RenderSystem.polygonOffset(-2.0f, -6.0f);
        RenderSystem.enablePolygonOffset();
        try {
            g.vb[layer].bind();
            g.vb[layer].drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(m), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
            VertexBuffer.unbind();
        } finally {
            RenderSystem.disablePolygonOffset();
            RenderSystem.polygonOffset(0.0f, 0.0f);
        }
    }

    private static void gpuFree() {
        for (Gpu g : GPU.values()) for (VertexBuffer v : g.vb) if (v != null) v.close();
        GPU.clear();
    }

    public static void render(PoseStack pose, Camera camera, float partial) {
        long t0 = System.nanoTime();
        try { render0(pose, camera, partial); } finally { profAll += System.nanoTime() - t0; profFrames++; }
    }

    private static void render0(PoseStack pose, Camera camera, float partial) {
        Minecraft client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || !active()) {
            lastQuadCount = 0;
            return;
        }
        GateAtlas.prepare();
        double now = level.getGameTime() + partial;
        Vec3 eye = camera.getPosition();
        GateDraw.farPlane = client.gameRenderer.getDepthFar();

        List<IceDomainCinematic.CastState> casts = IceDomainCinematic.casts();
        List<IceDomainDraw.ShellBox> shells = collectShells(level, partial, now);
        List<IceDomainDraw.ShatterState> shatters = collectShatters(now);
        var cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        // Ground heights are read tens of thousands of times a frame: kept for half a minute to avoid periodic cache-wipe stutters.
        long groundStamp = level.getGameTime() / 600;
        if (groundStamp != groundTick || GROUND.size() > 250_000) {
            GROUND.clear();
            groundTick = groundStamp;
        }
        IceDomainDraw.Ground ground = (x, z) -> {
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            long key = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
            double cached = GROUND.get(key);
            if (cached != Double.NEGATIVE_INFINITY) return cached;
            double y = groundAt(level, cursor, bx, bz);
            GROUND.put(key, y);
            return y;
        };

        int sceneCount = Math.max(1, casts.size());
        while (RECORDS.size() < sceneCount) RECORDS.add(new GateDraw.Record());

        int totalQuads = 0;
        LIVE_SHEETS.clear();
        LIVE_FIELDS.clear();
        LIVE_CRYSTALS.clear();
        boolean liteNow = GodWandConfig.CLIENT.liteVfx;
        if (liteNow != lastLiteVfx) {
            lastLiteVfx = liteNow;
            SHEETS.clear();
            FIELDS.clear();
            CRYSTALS.clear();
            gpuFree();
        }
        // the view's corner half-angle, with room for the cutscene's lenses and the FOV effects
        double vf = Math.toRadians(client.options.fov().get() * 1.25) * 0.5, aspect = client.getWindow().getWidth() / (double) Math.max(1, client.getWindow().getHeight());
        IceDomainDraw.LOOK = new Vec3(camera.getLookVector());
        IceDomainDraw.VIEW_COS = Math.cos(Math.min(Math.PI * 0.5, Math.atan(Math.tan(vf) * Math.sqrt(1.0 + aspect * aspect))));
        IceDomainDraw.VIEW_SIN = Math.sqrt(Math.max(0.0, 1.0 - IceDomainDraw.VIEW_COS * IceDomainDraw.VIEW_COS));
        ICE_FX.begin(eye);
        IceDomainDraw.FX = ICE_FX;
        if (casts.isEmpty()) {
            // Standalone frozen shells / shatter bursts remaining after domain ended
            planMoveBloom(now, partial);
            GateDraw.Record rec = RECORDS.get(0);
            rec.clear();
            GateDraw.Ctx ctx = new GateDraw.Ctx();
            ctx.eye = eye;
            ctx.rec = rec;
            ctx.nearMin = 0.8;
            ctx.nearMax = 3.5;
            for (var s : shells) IceDomainDraw.emitShell(ctx, s, now);
            for (var sh : shatters) IceDomainDraw.emitShatter(ctx, sh);
            // the moves made without a domain (iceMovesWithoutDomain)
            for (var dive : IceDomainCinematic.dives()) IceDomainDraw.emitDive(ctx, dive, IceDomainCinematic.steadyAge(dive.startedAt(), (float) (now - Math.floor(now))), ground);
            for (var sl : IceDomainCinematic.slashes()) IceDomainDraw.emitSlash(ctx, sl, IceDomainCinematic.steadyAge(sl.startedAt(), (float) (now - Math.floor(now))), ground);
            bareAuras(ctx, level, partial, now);
            rec.quads[rec.cur] = ctx.quads;
            totalQuads = rec.quads[0] + rec.quads[1];
        } else {
            planBloom(pose, camera, casts, now, partial);
            for (int i = 0; i < casts.size(); i++) {
                IceDomainCinematic.CastState c = casts.get(i);
                double age = IceDomainCinematic.steadyAge(c.startedAt(), (float) (now - Math.floor(now)));
                double endAge = c.endedAt() < 0 ? -1.0 : now - c.endedAt();
                Sheet sheet = SHEETS.computeIfAbsent(c.casterId(), k -> new Sheet());
                boolean changing = (age >= IceDomainSequence.WAVE_START && age <= IceDomainSequence.WAVE_END + 8) || endAge >= 0;
                for (var d : IceDomainCinematic.dives()) {
                    double da = IceDomainCinematic.steadyAge(d.startedAt(), (float) (now - Math.floor(now))) - IceDomainSequence.DIVE_HIT;
                    if (da >= 0 && da < 30) changing = true;
                }
                double front = endAge < 0 ? c.radiusBlocks() : IceDomainSequence.thawFront(endAge, c.radiusBlocks());
                boolean rebuiltHeavy = false;
                boolean needSheet = sheet.key != c.startedAt();
                if (endAge >= 0) {
                    sheet.settled = false;
                    if (!needSheet && age - sheet.builtAge >= 8) needSheet = true;
                } else if (changing) {
                    sheet.settled = false;
                    if (!needSheet && age - sheet.builtAge >= 10) needSheet = true;
                } else if (!sheet.settled) {
                    needSheet = true;
                }
                // (owner, 2026-12-09: the world changed back before the domain drew in, popping) as it thaws/spreads the sheet updates cleanly
                if (needSheet) {
                    // the old one kept, to be drawn under the new as it comes in (ground cut away or frosted shows over ten ticks, not in one frame)
                    sheet.hasPrev = sheet.key == c.startedAt() && (endAge >= 0 || !changing);
                    GateDraw.Record old = sheet.prev;
                    sheet.prev = sheet.rec;
                    sheet.rec = old;
                    sheet.prevEye = sheet.eye;
                    sheet.key = c.startedAt();
                    sheet.builtAge = age;
                    sheet.cam = eye;
                    sheet.eye = eye.add(0, 600, 0);
                    sheet.rec.clear();
                    gpuStale(sheet.rec);
                    GateDraw.Ctx sc = new GateDraw.Ctx();
                    sc.eye = sheet.eye;
                    sc.rec = sheet.rec;
                    double far = GateDraw.farPlane;
                    GateDraw.farPlane = Double.MAX_VALUE;
                    long ts = System.nanoTime();
                    try {
                        IceDomainDraw.emitIceSheet(sc, c, age, front, ground, eye);
                        sheet.settled = !changing && endAge < 0;
                        rebuiltHeavy = true;
                    } finally {
                        GateDraw.farPlane = far;
                        profSheet += System.nanoTime() - ts;
                    }
                }
                sheet.fade = sheet.hasPrev ? Math.min(1.0, Math.max(0.0, (age - sheet.builtAge) / SHEET_FADE)) : 1.0;
                if (sheet.fade >= 1.0) sheet.hasPrev = false;
                LIVE_SHEETS.add(sheet);
                totalQuads += sheet.rec.quads[0] + sheet.rec.quads[1];
                GateDraw.Record rec = RECORDS.get(i);
                rec.clear();
                GateDraw.Ctx ctx = new GateDraw.Ctx();
                ctx.eye = eye;
                ctx.rec = rec;
                // Attach shared entity shells & shatters once on the first cast pass
                long tc = System.nanoTime();
                IceDomainDraw.skipFields = false;
                IceDomainDraw.skipStaticFx = false;
                if (age >= IceDomainSequence.WAVE_END + 24) {
                    FieldCache fc = FIELDS.computeIfAbsent(c.casterId(), k -> new FieldCache());
                    boolean needField = fc.key != c.startedAt() || fc.eye == null
                            || (!rebuiltHeavy && (endAge >= 0 ? age - fc.builtAge >= 6
                                    : (fc.eye.distanceToSqr(eye) > 16.0 * 16.0 || age - fc.builtAge > 400)));
                    if (needField) {
                        fc.rec.clear();
                        gpuStale(fc.rec);
                        GateDraw.Ctx fctx = new GateDraw.Ctx();
                        fctx.eye = eye;
                        fctx.rec = fc.rec;
                        fctx.nearMin = 0.6;
                        fctx.nearMax = 2.5;
                        Vec3 look = IceDomainDraw.LOOK;
                        IceDomainDraw.LOOK = null;   // kept while the camera turns: all round
                        IceDomainDraw.emitFieldsAlone(fctx, c, age, front, ground);
                        IceDomainDraw.LOOK = look;
                        fc.eye = eye;
                        fc.key = c.startedAt();
                        fc.builtAge = age;
                        rebuiltHeavy = true;
                    }
                    LIVE_FIELDS.add(fc);
                    totalQuads += fc.rec.quads[0] + fc.rec.quads[1];
                    IceDomainDraw.skipFields = true;
                }
                if (age >= IceDomainSequence.CUTSCENE_TICKS) {
                    CrystalCache cc = CRYSTALS.computeIfAbsent(c.casterId(), k -> new CrystalCache());
                    boolean needCrystal = cc.key != c.startedAt() || cc.eye == null
                            || (!rebuiltHeavy && (endAge >= 0 ? age - cc.builtAge >= 6
                                    : (cc.eye.distanceToSqr(eye) > 16.0 * 16.0 || age - cc.builtAge > 400)));
                    if (needCrystal) {
                        cc.fx.begin(eye);
                        gpuStale(cc.fx.rec);
                        GateDraw.Ctx cctx = new GateDraw.Ctx();
                        cctx.eye = eye;
                        cctx.layer = 0;
                        cctx.nearMin = 0.6;
                        cctx.nearMax = 2.5;
                        Vec3 look = IceDomainDraw.LOOK;
                        IceDomainDraw.LOOK = null;
                        IceDomainDraw.FX = cc.fx;
                        IceDomainDraw.emitStaticCrystals(cctx, c, age, endAge, front, ground);
                        IceDomainDraw.FX = ICE_FX;
                        IceDomainDraw.LOOK = look;
                        cc.eye = eye;
                        cc.key = c.startedAt();
                        cc.builtAge = age;
                    }
                    LIVE_CRYSTALS.add(cc);
                    totalQuads += cc.fx.quads();
                    IceDomainDraw.skipStaticFx = true;
                }
                Entity casterEntity = level.getEntity(c.casterId());
                Vec3 casterPos = casterEntity == null ? null : casterEntity.getPosition(partial);
                IceDomainDraw.emitScene(ctx, c, age, endAge, i == 0 ? shells : List.of(), i == 0 ? shatters : List.of(), ground,
                        casterPos, IceDomainCinematic.steps(c.casterId(), now));
                IceDomainDraw.skipFields = false;
                IceDomainDraw.skipStaticFx = false;
                if (i == 0) for (var dive : IceDomainCinematic.dives()) IceDomainDraw.emitDive(ctx, dive, IceDomainCinematic.steadyAge(dive.startedAt(), (float) (now - Math.floor(now))), ground);
                if (i == 0) for (var sl : IceDomainCinematic.slashes()) IceDomainDraw.emitSlash(ctx, sl, IceDomainCinematic.steadyAge(sl.startedAt(), (float) (now - Math.floor(now))), ground);
                double[] aura = IceDomainCinematic.aura(c.casterId(), now);
                if (aura != null && casterPos != null) emitAura(ctx, level, casterPos, aura);
                if (i == 0) bareAuras(ctx, level, partial, now);
                profScene += System.nanoTime() - tc;
                totalQuads += rec.quads[0] + rec.quads[1];
            }
        }
        IceDomainDraw.FX = null;
        lastQuadCount = totalQuads + ICE_FX.quads();

        long td = System.nanoTime();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        try {
            // Layer 0: translucent faceted ice crystal body
            GateDraw.premultiplied = false;
            GateAtlas.bind();
            RenderSystem.defaultBlendFunc();
            float sheetSeconds = (float) (now / 20.0 % 3600.0);
            if (!LIVE_SHEETS.isEmpty()) BlueRedShader.bindIce(sheetSeconds);
            for (Sheet s : LIVE_SHEETS) {
                if (s.hasPrev) {
                    gpuDraw(s.prev, 0, shifted(pose, s.prevEye, eye));
                    RenderSystem.setShaderColor(1f, 1f, 1f, (float) s.fade);
                }
                gpuDraw(s.rec, 0, shifted(pose, s.eye, eye));
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            }
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            for (int i = 0; i < sceneCount; i++) {
                BufferBuilder b = begin();
                RECORDS.get(i).replay(0, b, pose.last().pose());
                draw(b);
            }
            for (FieldCache f : LIVE_FIELDS) gpuDraw(f.rec, 0, shifted(pose, f.eye, eye));
            // The ice material (glass petals, crystal stem): the VFX shader builds its look per pixel.
            float seconds = (float) (now / 20.0 % 3600.0);
            if (ICE_FX.rec.quads[0] > 0 || !LIVE_CRYSTALS.isEmpty()) {
                BlueRedShader.bindIce(seconds);
                for (CrystalCache cc : LIVE_CRYSTALS) gpuDraw(cc.fx.rec, 0, shifted(pose, cc.eye, eye));
                if (ICE_FX.rec.quads[0] > 0) {
                    BufferBuilder b = begin();
                    ICE_FX.rec.replay(0, b, pose.last().pose());
                    draw(b);
                }
                // Then once more into depth only: the vanilla clouds, drawn after, would otherwise cut dark blocks through the glass. Depth
                // written while drawing colour made the petal's rows hide each other (it read as scales).
                RenderSystem.colorMask(false, false, false, false);
                RenderSystem.depthMask(true);
                RenderSystem.setShaderColor(0f, 0f, 0f, 1f);
                for (CrystalCache cc : LIVE_CRYSTALS) gpuDraw(cc.fx.rec, 0, shifted(pose, cc.eye, eye));
                if (ICE_FX.rec.quads[0] > 0) {
                    BufferBuilder b = begin();
                    ICE_FX.rec.replay(0, b, pose.last().pose());
                    draw(b);
                }
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                RenderSystem.depthMask(false);
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            }
            // Layer 2: the shade: the storm deck takes light out of the sky behind it (no cut-off, no hard edge).
            GateDraw.premultiplied = true;
            GateAtlas.bindGlow();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
            for (int i = 0; i < sceneCount; i++) {
                BufferBuilder b = begin();
                RECORDS.get(i).replay(2, b, pose.last().pose());
                draw(b);
            }
            for (FieldCache f : LIVE_FIELDS) gpuDraw(f.rec, 2, shifted(pose, f.eye, eye));
            // Layer 1: additive cyan-white glow, snowflake core, light shafts, and starlight sparkles
            GateDraw.premultiplied = true;
            GateAtlas.bindGlow();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
            for (Sheet s : LIVE_SHEETS) {
                // added light: the old fades out as the new fades in
                float k = (float) s.fade;
                if (s.hasPrev) {
                    RenderSystem.setShaderColor(1f - k, 1f - k, 1f - k, 1f - k);
                    gpuDraw(s.prev, 1, shifted(pose, s.prevEye, eye));
                }
                RenderSystem.setShaderColor(k, k, k, k);
                gpuDraw(s.rec, 1, shifted(pose, s.eye, eye));
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            }
            for (int i = 0; i < sceneCount; i++) {
                BufferBuilder b = begin();
                RECORDS.get(i).replay(1, b, pose.last().pose());
                draw(b);
            }
            for (FieldCache f : LIVE_FIELDS) gpuDraw(f.rec, 1, shifted(pose, f.eye, eye));
            if (ICE_FX.rec.quads[1] > 0 || !LIVE_CRYSTALS.isEmpty()) {
                // Its light, added (the shader gives straight alpha: source alpha, one).
                BlueRedShader.bindIce(seconds);
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                for (CrystalCache cc : LIVE_CRYSTALS) gpuDraw(cc.fx.rec, 1, shifted(pose, cc.eye, eye));
                if (ICE_FX.rec.quads[1] > 0) {
                    BufferBuilder b = begin();
                    ICE_FX.rec.replay(1, b, pose.last().pose());
                    draw(b);
                }
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            }
        } finally {
            GateDraw.premultiplied = false;
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            profDraw += System.nanoTime() - td;
        }
        renderAuraRubble(pose, eye, level, now, partial);
        renderSlashDebris(pose, eye, level, now);
    }

    /**
     * The slash tears the ground (owner, 2026-12-06: "destruction lớn"): chunks of the real ground under the band (or of the hill it cuts
     * through) are thrown up and out as it passes, tumbling, and fall back. Drawn only - the server's cut is the slit.
     */
    private static void renderSlashDebris(PoseStack pose, Vec3 eye, net.minecraft.client.multiplayer.ClientLevel level, double now) {
        var slashes = IceDomainCinematic.slashes();
        if (slashes.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        var buffers = client.renderBuffers().bufferSource();
        var blocks = client.getBlockRenderer();
        var cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        boolean any = false;
        for (IceDomainCinematic.Slash sl : slashes) {
            double since = IceDomainCinematic.steadyAge(sl.startedAt(), (float) (now - Math.floor(now))) - IceDomainSequence.SLASH_CUT;
            if (since < 0 || since > IceDomainSequence.SLASH_RUN + 44) continue;
            Vec3 o = sl.origin(), fw = new Vec3(sl.fx(), 0, sl.fz()), right = new Vec3(-sl.fz(), 0, sl.fx());
            int step = GodWandConfig.CLIENT.liteVfx ? 2 : 1;
            for (int i = 0; i < 340; i += step) {   // (owner, r110: more destruction) twice the chunks thrown up, further out
                double r = 5.0 + 110.0 * Math.sqrt(IceDomainDraw.hash01(i, 901));
                double p = since - IceDomainSequence.SLASH_RUN * IceDomainDraw.slashAt(r);
                if (p < 0 || p > 40) continue;
                double th = (IceDomainDraw.hash01(i, 902) * 2.0 - 1.0) * IceDomainSequence.SLASH_ARC, c = Math.cos(th), s = Math.sin(th);
                Vec3 out = fw.scale(c).add(right.scale(s)), along = right.scale(c).subtract(fw.scale(s));
                double x = o.x + out.x * r, z = o.z + out.z * r;
                if ((x - eye.x) * (x - eye.x) + (z - eye.z) * (z - eye.z) > 100 * 100) continue;
                double cutY = o.y + IceDomainSequence.slashHeight(r);
                if (!IceDomainDraw.seenFrom(eye, new Vec3(x, cutY, z), 14.0)) continue;
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - 1;
                // from the hill's face where the cut goes through it, else from the ground under the band
                int from = top + 1 > cutY ? (int) Math.floor(cutY) - 1 : top;
                var state = level.getBlockState(cursor.set(bx, from, bz));
                if (state.isAir() || state.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
                    state = level.getBlockState(cursor.set(bx, top, bz));
                if (state.isAir() || state.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
                    state = net.minecraft.world.level.block.Blocks.PACKED_ICE.defaultBlockState();
                double h = IceDomainDraw.hash01(i, 903), y0 = Math.min(top + 1.0, cutY);
                double vo = 0.12 + 0.3 * h, vt = 0.25 * (IceDomainDraw.hash01(i, 904) + 0.2), vy = 0.35 + 0.45 * IceDomainDraw.hash01(i, 905);
                double y = y0 + vy * p - 0.035 * p * p;
                if (y < top - 0.5) continue;
                Vec3 at = new Vec3(x, y, z).add(out.scale(vo * p)).add(along.scale(vt * p));
                double size = (0.3 + 0.55 * h) * (step > 1 ? 1.15 : 1.0) * IceDomainDraw.smooth(p / 2.0) * (1.0 - IceDomainDraw.smooth((p - 28.0) / 12.0));
                if (size < 0.03) continue;
                Vec3 axis = new Vec3(IceDomainDraw.hash01(i, 906) - 0.5, 0.5, IceDomainDraw.hash01(i, 907) - 0.5).normalize();
                pose.pushPose();
                pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
                pose.mulPose(new org.joml.Quaternionf().rotateAxis((float) (p * (0.15 + 0.25 * h) + i), (float) axis.x, (float) axis.y, (float) axis.z));
                pose.scale((float) size, (float) size, (float) size);
                pose.translate(-0.5, -0.5, -0.5);
                int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, net.minecraft.core.BlockPos.containing(at));
                blocks.renderSingleBlock(state, pose, buffers, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                pose.popPose();
                any = true;
            }
        }
        if (any) buffers.endBatch();
    }

    /**
     * The aura lifts the ground (owner, 2026-12-05: the power-up pushes and lifts blocks): chunks of the real ground round the caster rise
     * one by one and hover, turning, while it is held; let go, they are flung outward and drop away. Drawn only - no block moves.
     */
    private static void renderAuraRubble(PoseStack pose, Vec3 eye, net.minecraft.client.multiplayer.ClientLevel level, double now, float partial) {
        Minecraft client = Minecraft.getInstance();
        var buffers = client.renderBuffers().bufferSource();
        var blocks = client.getBlockRenderer();
        var cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        boolean any = false;
        for (IceDomainCinematic.CastState c : IceDomainCinematic.casts()) {
            double[] aura = IceDomainCinematic.aura(c.casterId(), now);
            Entity e = level.getEntity(c.casterId());
            if (aura == null || e == null) continue;
            Vec3 at = e.getPosition(partial);
            double held = aura[0], off = aura[1];
            for (int i = 0; i < 8; i++) {
                double rise = IceDomainDraw.smooth((held - 12.0 * IceDomainDraw.hash01(i, 481)) / 18.0);
                if (rise <= 0.0) continue;
                double a0 = IceDomainDraw.hash01(i, 482) * Math.PI * 2.0, r0 = 3.8 + 3.0 * IceDomainDraw.hash01(i, 483);
                int bx = (int) Math.floor(at.x + Math.cos(a0) * r0), bz = (int) Math.floor(at.z + Math.sin(a0) * r0);
                double surface = auraFloor(level, cursor, bx, bz, at.y);
                if (Double.isNaN(surface)) continue;
                int top = (int) Math.ceil(surface) - 1;
                var state = level.getBlockState(cursor.set(bx, top, bz));
                if (state.isAir() || state.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
                    state = net.minecraft.world.level.block.Blocks.PACKED_ICE.defaultBlockState();
                double size = (0.18 + 0.10 * IceDomainDraw.hash01(i, 484)) * (0.4 + 0.6 * rise);
                double a = a0 + held * 0.008 * (0.5 + IceDomainDraw.hash01(i, 485));
                double y = surface + rise * (0.8 + 3.2 * IceDomainDraw.hash01(i, 486)) + 0.18 * rise * Math.sin(held * 0.08 + i * 1.7);
                Vec3 p = new Vec3(at.x + Math.cos(a) * r0, y, at.z + Math.sin(a) * r0);
                if (off >= 0) {
                    Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
                    p = p.add(out.scale(off * 0.55)).add(0, off * 0.32 - 0.04 * off * off, 0);
                    size *= 1.0 - IceDomainDraw.smooth(off / 16.0);
                }
                if (size < 0.03) continue;
                double spin = held * (0.03 + 0.05 * IceDomainDraw.hash01(i, 487)) + i;
                Vec3 axis = new Vec3(IceDomainDraw.hash01(i, 488) - 0.5, 0.6, IceDomainDraw.hash01(i, 489) - 0.5).normalize();
                pose.pushPose();
                pose.translate(p.x - eye.x, p.y - eye.y, p.z - eye.z);
                pose.mulPose(new org.joml.Quaternionf().rotateAxis((float) spin, (float) axis.x, (float) axis.y, (float) axis.z));
                pose.scale((float) size, (float) size, (float) size);
                pose.translate(-0.5, -0.5, -0.5);
                int light = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
                blocks.renderSingleBlock(state, pose, buffers, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                pose.popPose();
                any = true;
            }
        }
        if (any) buffers.endBatch();
    }

    private static final java.util.Map<Integer, Vec3> SHELL_LAST = new java.util.HashMap<>();

    private static List<IceDomainDraw.ShellBox> collectShells(net.minecraft.client.multiplayer.ClientLevel level, float partial, double now) {
        var visuals = IceDomainCinematic.frozenVisuals();
        if (visuals.isEmpty()) return List.of();
        List<IceDomainDraw.ShellBox> out = new ArrayList<>(visuals.size());
        List<Integer> gone = null;
        for (var fv : visuals) {
            Entity e = level.getEntity(fv.entityId());
            if (e instanceof LivingEntity living && living.isAlive()) {
                double progress = (now - fv.frozenAt()) / Math.max(1.0, fv.durationTicks());
                Vec3 feet = living.getPosition(partial);
                SHELL_LAST.put(fv.entityId(), feet.add(0, living.getBbHeight() * 0.5, 0));
                out.add(new IceDomainDraw.ShellBox(feet, living.getBbWidth(), living.getBbHeight(), progress, now - fv.frozenAt()));
            } else {
                // (owner, 2026-12-08: "lỗi không liên tục ở slash") a frozen creature killed under the slash took its block of ice with it in
                // one frame; the ice breaks where it stood instead.
                Vec3 last = SHELL_LAST.remove(fv.entityId());
                if (last == null) continue;   // never seen yet (not loaded here): leave it be
                IceDomainCinematic.shatterAt(last, now);
                if (gone == null) gone = new ArrayList<>();
                gone.add(fv.entityId());
            }
        }
        if (gone != null) for (int id : gone) IceDomainCinematic.forgetFrozen(id);
        return out;
    }

    private static List<IceDomainDraw.ShatterState> collectShatters(double now) {
        var bursts = IceDomainCinematic.shatters();
        if (bursts.isEmpty()) return List.of();
        List<IceDomainDraw.ShatterState> out = new ArrayList<>(bursts.size());
        for (var s : bursts) {
            out.add(new IceDomainDraw.ShatterState(s.pos(), now - s.tick()));
        }
        return out;
    }

    /** 0..1: how far the world is sunk under a falling spear or a running slash (in fast, out slow). */
    static double moveDim(double now) {
        double d = 0.0;
        for (var v : IceDomainCinematic.dives()) {
            double t = IceDomainCinematic.steadyAge(v.startedAt(), (float) (now - Math.floor(now)));
            d = Math.max(d, IceDomainDraw.smooth(t / 10.0) * (1.0 - IceDomainDraw.smooth((t - IceDomainSequence.DIVE_HIT - 20.0) / 30.0)));
        }
        for (var s : IceDomainCinematic.slashes()) {
            double t = IceDomainCinematic.steadyAge(s.startedAt(), (float) (now - Math.floor(now)));
            d = Math.max(d, IceDomainDraw.smooth(t / 8.0) * (1.0 - IceDomainDraw.smooth((t - IceDomainSequence.SLASH_CLICK - 14.0) / 40.0)));
        }
        return d;
    }

    private static void planBloom(PoseStack pose, Camera camera, List<IceDomainCinematic.CastState> casts, double now, float partial) {
        IceDomainCinematic.CastState nearest = null;
        double bestDist = Double.MAX_VALUE;
        for (var c : casts) {
            double d = c.centre().distanceToSqr(camera.getPosition());
            if (d < bestDist) {
                bestDist = d;
                nearest = c;
            }
        }
        if (nearest == null || bestDist > 256.0 * 256.0) return;

        double age = IceDomainCinematic.steadyAge(nearest.startedAt(), (float) (now - Math.floor(now)));
        double endAge = nearest.endedAt() < 0 ? -1.0 : now - nearest.endedAt();
        double night = IceDomainSequence.nightDepth(age, endAge);
        if (night <= 0.01) return;

        double burst = 0.0, warp = 0.0, warpRadius = 0.0;
        Vec3 lightPos = nearest.castSite().add(0, 1.0, 0);

        // The snowflake's white core flares as it carves itself (shot 2).
        if (age >= IceDomainSequence.FLAKE_START && age < IceDomainSequence.SHOT_STARTS[2]) {
            burst = 0.18 * (1.0 - 0.4 * Math.min(1.0, (age - IceDomainSequence.FLAKE_START) / 40.0));
            lightPos = nearest.castSite().add(0, 0.5, 0);
        }
        // The power gathered in the flower bursts and drops.
        double et = age - IceDomainSequence.ENERGY_DOWN;
        if (et >= 0.0 && et < 14.0) {
            burst = Math.max(burst, 0.7 * (1.0 - et / 14.0));
            lightPos = nearest.castSite().add(0, IceDomainDraw.COLUMN_HEIGHT, 0);
        }
        // The light from the flower lands at the root and the frost goes out.
        double lt = age - IceDomainSequence.WAVE_START;
        if (lt >= 0.0 && lt < 20.0) {
            burst = Math.max(burst, 0.6 * (1.0 - lt / 20.0));
            lightPos = nearest.castSite().add(0, 1.0, 0);
        }
        // Ice column crown burst flare + shockwave ripple
        double bt = age - IceDomainSequence.CROWN_BURST;
        if (bt >= 0.0 && bt < 28.0) {
            burst = Math.max(burst, 0.95 * (1.0 - bt / 28.0));
            lightPos = nearest.castSite().add(0, IceDomainDraw.COLUMN_HEIGHT, 0);
            if (bt < 16.0) {
                warp = 0.3 * Math.pow(1.0 - bt / 16.0, 1.4);
                warpRadius = 0.06 + bt * 0.07;
            }
        }

        // The beat before the bloom (owner, 2026-12-04): the frame goes black, a point of light drawn where the bud is.
        double hush = age < IceDomainSequence.CROWN_BURST ? IceDomainDraw.smooth((age - IceDomainSequence.DRAIN_END + 8.0) / 12.0) : 0.0;
        if (hush > 0.0) {
            double H = IceDomainDraw.COLUMN_HEIGHT;
            double fl = IceDomainDraw.dotFlight(age);
            Vec3 nod = IceDomainDraw.nodDir(nearest.yaw());
            lightPos = IceDomainDraw.budHeart(IceDomainDraw.stemAt(nearest.castSite(), nod, H, H), IceDomainDraw.flowerFrame(nod), age, 1.0, 1.0);
            hush = 0.5 * hush + 0.5 * fl;   // 0..0.5 the dark coming in, 0.5..1 the point's stroke and burst (see the ink pass)
        }
        double[] moveFx = applyMovePostFx(now);
        if (moveFx[0] > 0.0) {
            warp = Math.max(warp, moveFx[0]);
            warpRadius = Math.max(warpRadius, moveFx[1]);
        }
        // Grade > 1 selects the ice grade in the ink pass (deep navy shadows, saturated azure, cyan-white light, more contrast).
        // (r118 review: every value the same light cyan) while a spear falls or a slash runs the world sinks so only the move's core is white:
        // a grade of 1 + dim rides in the grade's 0..2 slot (the ink pass reads above 1 as the full grade plus that much dim).
        double dim = night > 0.5 ? moveDim(now) : 0.0;
        double g = dim > 0.02 ? 1.0 + 0.99 * dim : 0.85 * night;
        GatePostFx.grade = night > 0.01 ? (float) (1.0 + g + 2.0 * Math.round(hush * 64.0)) : 0f;   // + the closing-in, see the ink pass
        Vec3 rel = lightPos.subtract(camera.getPosition());
        Vector4f clip = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1f)
                .mul(pose.last().pose()).mul(RenderSystem.getModelViewMatrix()).mul(RenderSystem.getProjectionMatrix());
        boolean seen = clip.w > 0.001f;
        float cx = seen ? clip.x / clip.w * 0.5f + 0.5f : 0.5f;
        float cy = seen ? clip.y / clip.w * 0.5f + 0.5f : 0.5f;
        if (moveFx[0] > 0.0) {
            seen = true;
            cx = 0.5f;
            cy = 0.52f;
        }
        // Softer once play resumes: ramp bloom to 0 over 30 ticks so play mode takes the lightweight screen-grade path unless bursting.
        double play = age < IceDomainSequence.CUTSCENE_TICKS ? 0.7
                : 0.7 * (1.0 - IceDomainDraw.smooth((age - IceDomainSequence.CUTSCENE_TICKS) / 30.0));
        float strength = GodWandConfig.CLIENT.liteVfx ? 0f : (float) (GodWandConfig.CLIENT.bloomStrength * (0.95 + 0.45 * burst) * night * play);
        double[] hit = IceDomainCinematic.impactNow(partial);
        float ink = hit == null ? 0f : (float) hit[0];
        if (hit != null) burst = Math.max(burst, hit[1] * 2.5);
        bloom = new float[]{strength, seen ? (float) burst : 0f, cx, cy, partial, seen ? (float) warp : 0f, (float) warpRadius, (float) (age / 20.0), ink};
    }

    /** Standalone post-FX driver when moves (Slash/Dive) run outside an active domain. */
    private static void planMoveBloom(double now, float partial) {
        double[] moveFx = applyMovePostFx(now);
        double[] hit = IceDomainCinematic.impactNow(partial);
        if (moveFx[0] <= 0.0 && hit == null && GatePostFx.aberration <= 0f && GatePostFx.blur <= 0f) return;
        float ink = hit == null ? 0f : (float) hit[0];
        float burst = hit == null ? 0f : (float) (hit[1] * 2.5);
        bloom = new float[]{0f, burst, 0.5f, 0.52f, partial, (float) moveFx[0], (float) moveFx[1], (float) (now / 20.0), ink};
    }

    /** Drives chromatic aberration, motion smear, and click implosion warp for local Slash and Dive beats. Returns {warp, warpRadius}. */
    private static double[] applyMovePostFx(double now) {
        double warp = 0.0, warpRadius = 0.0;
        var sl = IceDomainCinematic.localSlash();
        if (sl != null) {
            double t = IceDomainCinematic.steadyAge(sl.startedAt(), (float) (now - Math.floor(now)));
            double sinceCut = t - IceDomainSequence.SLASH_CUT;
            if (sinceCut >= 0.0 && sinceCut < 4.0) {
                float decay = (float) (1.0 - sinceCut / 4.0);
                GatePostFx.aberration = Math.max(GatePostFx.aberration, 0.014f * decay);
                GatePostFx.blur = Math.max(GatePostFx.blur, 0.022f * decay);
                GatePostFx.blurX = 1.0f;
                GatePostFx.blurY = 0.1f;
            }
            double sinceTear = t - IceDomainSequence.SLASH_CUT - IceDomainDraw.RIFT_TEAR;
            if (sinceTear >= 0.0 && sinceTear < 5.5) {
                float decay = (float) (1.0 - sinceTear / 5.5);
                GatePostFx.aberration = Math.max(GatePostFx.aberration, 0.026f * decay * decay);
                if (sinceTear < 3.2) {
                    float bDecay = (float) (1.0 - sinceTear / 3.2);
                    GatePostFx.blur = Math.max(GatePostFx.blur, 0.030f * bDecay);
                    GatePostFx.blurX = 1.0f;
                    GatePostFx.blurY = 0.08f;
                }
            }
            double sinceClick = t - IceDomainSequence.SLASH_CLICK;
            if (sinceClick >= 0.0 && sinceClick < 7.0) {
                float decay = (float) (1.0 - sinceClick / 7.0);
                GatePostFx.aberration = Math.max(GatePostFx.aberration, 0.026f * decay);
                GatePostFx.blur = Math.max(GatePostFx.blur, 0.024f * decay);
                GatePostFx.blurX = 1.0f;
                GatePostFx.blurY = 0.05f;
            }
        }
        var d = IceDomainCinematic.localDive();
        if (d != null) {
            double sinceHit = IceDomainCinematic.steadyAge(d.startedAt(), (float) (now - Math.floor(now))) - IceDomainSequence.DIVE_HIT;
            if (sinceHit >= 0.0 && sinceHit < 6.0) {
                float decay = (float) (1.0 - sinceHit / 6.0);
                GatePostFx.aberration = Math.max(GatePostFx.aberration, 0.016f * decay);
            }
        }
        return new double[]{warp, warpRadius};
    }

    /** The pose for a record built relative to {@code builtEye}, seen from {@code eye}. */
    private static Matrix4f shifted(PoseStack pose, Vec3 builtEye, Vec3 eye) {
        return new Matrix4f(pose.last().pose()).translate((float) (builtEye.x - eye.x), (float) (builtEye.y - eye.y), (float) (builtEye.z - eye.z));
    }

    private static final it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap GROUND = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
    static { GROUND.defaultReturnValue(Double.NEGATIVE_INFINITY); }
    private static long groundTick = Long.MIN_VALUE;

    /** The top of the ground at a column: the solid surface, or the top of the frost's snow layers lying on it; NaN where unknown. */
    private static double groundAt(net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.core.BlockPos.MutableBlockPos cursor, int bx, int bz) {
        // MOTION_BLOCKING: the client keeps only the heightmaps the server sends (this one and WORLD_SURFACE).
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (gy <= level.getMinBuildHeight()) return Double.NaN;
        // (owner, 2026-12-06: trees were boxed in ice - the floor lay on the canopy and walled it down) under a tree, the ground is below
        // its leaves and trunk: step down through them (and the snow on them, and the air between) to what they stand on.
        if (treeTop(level.getBlockState(cursor.set(bx, gy - 1, bz))) || treeTop(level.getBlockState(cursor.set(bx, gy - 2, bz)))) {
            int y = gy;
            for (int i = 0; i < 48 && y > level.getMinBuildHeight() + 1; i++, y--) {
                var s = level.getBlockState(cursor.set(bx, y - 1, bz));
                if (!(s.isAir() || treeTop(s) || s.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock || s.canBeReplaced())) break;
            }
            gy = y;
        }
        // (owner, 2026-12-09: lines drawn up to a block floating in the sky) a thin slab hanging over open air - a crater's rim, a canopy
        // cut from its trunk - is not the ground: look under it
        for (int pass = 0; pass < 3; pass++) {
            int y = gy - 1, thick = 0, air = 0;
            while (thick < 4 && !level.getBlockState(cursor.set(bx, y, bz)).isAir()) { y--; thick++; }
            if (thick >= 4) break;
            while (air < 64 && y > level.getMinBuildHeight() && level.getBlockState(cursor.set(bx, y, bz)).isAir()) { y--; air++; }
            if (air < 4 || air >= 64 || y <= level.getMinBuildHeight()) break;
            gy = y + 1;
        }
        // The frost's snow layers sit on top (or are counted by the heightmap): stand on the snow, not under or over it.
        for (int y = gy - 1; y <= gy; y++) {
            var s = level.getBlockState(cursor.set(bx, y, bz));
            if (s.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock) {
                return y + s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) / 8.0;
            }
        }
        return gy;
    }

    private static void bareAuras(GateDraw.Ctx ctx, net.minecraft.client.multiplayer.ClientLevel level, float partial, double now) {
        for (int id : IceDomainCinematic.bareAuras(now)) {
            Entity e = level.getEntity(id);
            double[] aura = IceDomainCinematic.aura(id, now);
            if (e != null && aura != null) emitAura(ctx, level, e.getPosition(partial), aura);
        }
    }

    private static void emitAura(GateDraw.Ctx ctx, net.minecraft.client.multiplayer.ClientLevel level, Vec3 caster, double[] aura) {
        var cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
        var floors = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        floors.defaultReturnValue(Double.NEGATIVE_INFINITY);
        IceDomainDraw.emitFrostAura(ctx, caster, aura[0], aura[1], (x, z) -> {
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            long key = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
            double surface = floors.get(key);
            if (surface != Double.NEGATIVE_INFINITY) return surface;
            surface = auraFloor(level, cursor, bx, bz, caster.y);
            floors.put(key, surface);
            return surface;
        });
    }

    /** Find support near the caster's feet so a roof or a higher cave layer cannot grab the Aura. */
    private static double auraFloor(net.minecraft.client.multiplayer.ClientLevel level,
                                    net.minecraft.core.BlockPos.MutableBlockPos cursor, int x, int z, double casterY) {
        if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return Double.NaN;
        int bottom = (int) Math.floor(casterY - 4.0);
        for (int y = (int) Math.floor(casterY + 0.01); y >= bottom; y--) {
            cursor.set(x, y, z);
            if (!level.isInWorldBounds(cursor)) continue;
            var state = level.getBlockState(cursor);
            if (state.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock) {
                return y + state.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) / 8.0;
            }
            var shape = state.getCollisionShape(level, cursor);
            if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    private static boolean treeTop(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS);
    }

    private static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    private static void draw(BufferBuilder buffer) {
        var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    public static void reset() {
        SHELL_LAST.clear();
        deferred = null;
        bloom = null;
        lastQuadCount = 0;
        SHEETS.clear();
        LIVE_SHEETS.clear();
        LIVE_FIELDS.clear();
        FIELDS.clear();
        LIVE_CRYSTALS.clear();
        CRYSTALS.clear();
        gpuFree();
        GROUND.clear();
    }
}
