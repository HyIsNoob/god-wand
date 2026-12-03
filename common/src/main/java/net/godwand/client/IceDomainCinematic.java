package net.godwand.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.godwand.config.GodWandConfig;
import net.godwand.network.IceDomainPayload;
import net.godwand.skill.IceDomainSequence;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.*;

import static net.godwand.skill.IceDomainSequence.*;

/**
 * Client-side Ice Domain state, 7-shot directed cutscene camera, cold night sky driver,
 * cinematic scope bars, ESC skip, and frozen-player frost vignette HUD.
 */
public final class IceDomainCinematic {
    private IceDomainCinematic() {}

    /** Snapshot of one active or fading Ice Domain cast on the client. */
    public record CastState(int casterId, long startedAt, Vec3 castSite, Vec3 centre, float yaw,
                            int radiusBlocks, int domainTicks, int freezeTicks, long endedAt) {}

    /** Client record of a frozen entity for ice shell rendering and local-player frost vignette. */
    public record FrozenVisual(int entityId, long frozenAt, int durationTicks) {}

    /** Client record of a shattered frozen mob for crystal shard explosion bursts. */
    public record ShatterBurst(Vec3 pos, long tick) {}

    private static final class Cast {
        final int casterId;
        final long startedAt;
        final Vec3 castSite;
        Vec3 centre;
        float yaw;
        int radiusBlocks = 48;
        int domainTicks = 1200;
        int freezeTicks = 300;
        long endedAt = -1L;
        /** The caster's frost footprints: x, y, z, tick. */
        final ArrayDeque<double[]> steps = new ArrayDeque<>();

        Cast(int casterId, long startedAt, Vec3 castSite, float yaw) {
            this.casterId = casterId;
            this.startedAt = startedAt;
            this.castSite = castSite;
            this.centre = castSite;
            this.yaw = yaw;
        }
    }

    private static ClientLevel world;
    private static final Map<Integer, Cast> CASTS = new LinkedHashMap<>();
    private static final Map<Integer, FrozenVisual> FROZEN = new LinkedHashMap<>();
    private static final Deque<ShatterBurst> SHATTERS = new ArrayDeque<>();

    private static long localCast = Long.MIN_VALUE;
    private static long beatCast = Long.MIN_VALUE;
    private static boolean skipped;
    private static double lastAge;

    // ---- Camera shot definitions ----

    record Rig(CastState s, Vec3 a, Vec3 fw, Vec3 r, Vec3 subject, Vec3 eye, Vec3 look) {
        static Rig of(CastState s, Vec3 subject, Vec3 eye, Vec3 look) {
            double y = Math.toRadians(s.yaw());
            Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y));
            Vec3 r = new Vec3(-fw.z, 0, fw.x);
            Vec3 sub = subject != null ? subject : s.castSite().add(fw.scale(12)).add(r.scale(2));
            Vec3 e = eye != null ? eye : s.castSite().add(0, 1.62, 0);
            Vec3 l = look != null && look.lengthSqr() > 1e-6 ? look.normalize() : fw;
            return new Rig(s, s.castSite(), fw, r, sub, e, l);
        }

        Vec3 rel(Vec3 o, double ahead, double right, double up) {
            return o.add(fw.scale(ahead)).add(r.scale(right)).add(0, up, 0);
        }
    }

    interface Path { AtomicCinematic.Pose at(Rig g, double u, double t); }
    record Cut(String name, int t0, int t1, double lens, Path path) {}

    private static double ease(double u) {
        u = Mth.clamp(u, 0.0, 1.0);
        return u * u * (3.0 - 2.0 * u);
    }

    private static AtomicCinematic.Pose lookAt(Vec3 pos, Vec3 target) {
        return FugaCinematic.look(pos, target);
    }

    /** Radius the frost wave has reached at cutscene tick {@code t}. */
    private static double wave(Rig g, double t) {
        return IceDomainSequence.waveRadius(t, g.s().radiusBlocks());
    }

    /** Horizontal unit direction {@code turn} radians from the caster's facing. */
    private static Vec3 heading(Rig g, double turn) {
        return g.fw().scale(Math.cos(turn)).add(g.r().scale(Math.sin(turn)));
    }

    private static AtomicCinematic.Pose s5(Rig g, double u) {
        double R = g.s().radiusBlocks();
        Vec3 d = heading(g, 2.2 + 0.6 * u);
        // High over the rim, the whole domain under the camera: the tree in the middle, the glowing edge all the way round.
        Vec3 pos = g.a().add(d.scale(R * (0.92 + 0.06 * u))).add(0, R * 0.42 + 6.0 * u, 0);
        return lookAt(pos, g.a().add(0, 16.0, 0));
    }

    /**
     * Storyboard A (design doc, revision 2026-12-02). Every shot keeps moving; push-outs keep their speed through the cut.
     * 0 wand planted, close · 1 MUST snowflake from high above · 2 low flight chased by the frost wave · 3 a mob locked in crystal ·
     * 4 MUST the ice column bursting into its crown · 5 MUST the crystal world, wide · 6 glide back into the caster's eyes.
     */
    static final List<Cut> CUTS = List.of(
            new Cut("S0 wand planted", SHOT_STARTS[0], SHOT_STARTS[1], 0.82, (g, u, t) -> {
                Vec3 d = heading(g, 0.62 - 0.4 * u);
                Vec3 pos = g.a().add(d.scale(3.7 - 0.8 * u)).add(0, 0.75 + 0.35 * u, 0);
                return lookAt(pos, g.a().add(0, 1.1, 0));
            }),
            new Cut("S1 snowflake from above", SHOT_STARTS[1], SHOT_STARTS[2], 1.1, (g, u, t) -> {
                // Rises from the flake to watch the frost race out over the land toward the rim.
                double h = 16.0 + 64.0 * u + 30.0 * u * u;
                Vec3 off = heading(g, 0.9 * u).scale(1.6 + 0.04 * h);
                return lookAt(g.a().add(off).add(0, h, 0), g.a());
            }),
            new Cut("S2 frost wave flight", SHOT_STARTS[2], SHOT_STARTS[3], 1.15, (g, u, t) -> {
                Vec3 d = heading(g, 0.6), side = new Vec3(-d.z, 0, d.x);
                double w = wave(g, t);
                Vec3 pos = g.a().add(d.scale(w + 9.0 - 13.0 * u)).add(side.scale(-4.0 + 2.0 * u)).add(0, 2.3 + 0.9 * u, 0);
                Vec3 target = g.a().add(d.scale(Math.max(2.0, w - 4.0))).add(side.scale(2.0)).add(0, 0.8, 0);
                return lookAt(pos, target);
            }),
            new Cut("S3 mob in crystal", SHOT_STARTS[3], SHOT_STARTS[4], 0.8, (g, u, t) -> {
                double ang = -0.55 + 1.05 * u;
                Vec3 toCam = g.subject().subtract(g.a());
                Vec3 base = new Vec3(-toCam.x, 0, -toCam.z);
                base = base.lengthSqr() < 1e-6 ? g.fw().scale(-1) : base.normalize();
                Vec3 side = new Vec3(-base.z, 0, base.x);
                Vec3 dir = base.scale(Math.cos(ang)).add(side.scale(Math.sin(ang)));
                Vec3 pos = g.subject().add(dir.scale(3.5 - 0.6 * u)).add(0, 1.2 + 0.35 * u, 0);
                return lookAt(pos, g.subject().add(0, 0.95, 0));
            }),
            new Cut("S4 column and crown", SHOT_STARTS[4], SHOT_STARTS[5], 1.15, (g, u, t) -> {
                Vec3 d = heading(g, -0.35 + 0.2 * u);
                double b = Math.max(0.0, t - CROWN_BURST);
                double dist = 41.0 + 0.08 * (t - SHOT_STARTS[4]) + 1.3 * b - 0.016 * b * b;
                double H = IceDomainDraw.COLUMN_HEIGHT * Math.min(1.0, Math.max(0.0, (t - COLUMN_START) / (double) (CROWN_BURST - COLUMN_START)));
                Vec3 pos = g.a().add(d.scale(dist)).add(0, 2.0 + 0.2 * b, 0);
                double look = t < CROWN_BURST ? Math.max(8.0, H * 0.85) : IceDomainDraw.COLUMN_HEIGHT * 0.8 + 4.0;
                return lookAt(pos, g.a().add(0, look, 0));
            }),
            new Cut("S5 crystal world wide", SHOT_STARTS[5], SHOT_STARTS[6], 1.2, (g, u, t) -> s5(g, u)),
            new Cut("S6 return to eyes", SHOT_STARTS[6], CUTSCENE_TICKS, 1.0, (g, u, t) -> {
                AtomicCinematic.Pose from = s5(g, 1.0);
                AtomicCinematic.Pose to = lookAt(g.eye(), g.eye().add(g.look().scale(10.0)));
                return FugaCinematic.blend(from, to, (float) ease(u));
            })
    );

    private static Cut cutAt(double age) {
        for (Cut c : CUTS) {
            if (age < c.t1()) return c;
        }
        return CUTS.get(CUTS.size() - 1);
    }

    /** Pure camera pose for cutscene age, or null once the cutscene is over. */
    static AtomicCinematic.Pose cameraFor(CastState s, double age, Vec3 subject, Vec3 eye, Vec3 look) {
        if (s == null || s.castSite() == null || age < 0.0 || age >= CUTSCENE_TICKS) return null;
        Rig rig = Rig.of(s, subject, eye, look);
        Cut cut = cutAt(age);
        double u = Mth.clamp((age - cut.t0()) / (double) (cut.t1() - cut.t0()), 0.0, 1.0);
        return cut.path().at(rig, u, age);
    }

    static double lens(double age) {
        if (age < 0.0 || age >= CUTSCENE_TICKS) return 1.0;
        return cutAt(age).lens();
    }

    /** Letterbox bar share (0..0.22 of screen height per bar) during the cutscene. */
    static double bars(double age) {
        if (age < 0.0 || age >= CUTSCENE_TICKS) return 0.0;
        double in = ease(age / 14.0);
        double out = 1.0 - ease((age - (CUTSCENE_TICKS - 18.0)) / 18.0);
        double kick = age >= CROWN_BURST && age < CROWN_BURST + 16.0
                ? 0.045 * Math.sin(Math.PI * (age - CROWN_BURST) / 16.0) : 0.0;
        return Mth.clamp((0.105 + kick) * in * out, 0.0, 0.22);
    }

    // ---- Payload handling & shared client state ----

    public static void onPayload(IceDomainPayload p) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != world) reset();
        world = client.level;
        if (world == null) return;
        long now = world.getGameTime();
        switch (p.phase()) {
            case IceDomainPayload.START -> {
                Entity caster = world.getEntity(p.casterId());
                float yaw = caster != null ? caster.getYRot() : 0f;
                Cast c = new Cast(p.casterId(), p.startedAt(), new Vec3(p.x(), p.y(), p.z()), yaw);
                if (p.entityIds().length >= 3) {
                    c.radiusBlocks = Math.max(16, p.entityIds()[0]);
                    c.domainTicks = Math.max(100, p.entityIds()[1]);
                    c.freezeTicks = Math.max(40, p.entityIds()[2]);
                }
                CASTS.put(p.casterId(), c);
            }
            case IceDomainPayload.FREEZE -> {
                Cast c = CASTS.get(p.casterId());
                int dur = c != null ? c.freezeTicks : 300;
                for (int id : p.entityIds()) {
                    FROZEN.put(id, new FrozenVisual(id, now, dur));
                }
            }
            case IceDomainPayload.SHATTER -> {
                for (int id : p.entityIds()) {
                    FROZEN.remove(id);
                }
                SHATTERS.addLast(new ShatterBurst(new Vec3(p.x(), p.y(), p.z()), now));
                while (SHATTERS.size() > 64) SHATTERS.removeFirst();
            }
            case IceDomainPayload.THAW -> {
                for (int id : p.entityIds()) {
                    FROZEN.remove(id);
                }
            }
            case IceDomainPayload.END, IceDomainPayload.CANCEL -> {
                Cast c = CASTS.get(p.casterId());
                if (c != null && c.startedAt == p.startedAt() && c.endedAt < 0) {
                    c.endedAt = now;
                }
            }
        }
    }

    static List<CastState> casts() {
        if (world == null || CASTS.isEmpty()) return List.of();
        List<CastState> out = new ArrayList<>(CASTS.size());
        for (Cast c : CASTS.values()) {
            out.add(new CastState(c.casterId, c.startedAt, c.castSite, c.centre, c.yaw,
                    c.radiusBlocks, c.domainTicks, c.freezeTicks, c.endedAt));
        }
        return out;
    }

    static Collection<FrozenVisual> frozenVisuals() { return FROZEN.values(); }

    /** The caster's frost footprints with their age at {@code now}. */
    /** QA: how many frost footprints the caster has left. */
    public static int stepCount(int casterId) {
        Cast c = CASTS.get(casterId);
        return c == null ? 0 : c.steps.size();
    }

    static List<IceDomainDraw.Step> steps(int casterId, double now) {
        Cast c = CASTS.get(casterId);
        if (c == null || c.steps.isEmpty()) return List.of();
        List<IceDomainDraw.Step> out = new ArrayList<>(c.steps.size());
        for (double[] s : c.steps) out.add(new IceDomainDraw.Step(new Vec3(s[0], s[1], s[2]), now - s[3]));
        return out;
    }
    static Collection<ShatterBurst> shatters() { return SHATTERS; }

    static boolean isLocalPlayerFrozen() {
        if (FROZEN.isEmpty()) return false;
        Minecraft client = Minecraft.getInstance();
        var player = client == null ? null : client.player;
        return player != null && FROZEN.containsKey(player.getId());
    }

    private static Cast localCastObj() {
        if (CASTS.isEmpty() || world == null) return null;
        Minecraft client = Minecraft.getInstance();
        var player = client == null ? null : client.player;
        if (player == null) return null;
        return CASTS.get(player.getId());
    }

    private static double castAge(Cast c, float partial) {
        return world == null || c == null ? -1.0 : (world.getGameTime() + partial) - c.startedAt;
    }

    private static boolean menuOpen(Minecraft client) {
        return client == null || client.screen != null || !client.isWindowActive();
    }

    private static boolean directing(Minecraft client, Cast c) {
        if (client == null || c == null || client.player == null || client.level == null || !client.player.isAlive() || client.player.isSpectator()) {
            return false;
        }
        if (localCast != c.startedAt) {
            localCast = c.startedAt;
            skipped = false;
        }
        return GodWandConfig.CLIENT.iceCutscene && !skipped && !menuOpen(client);
    }

    /** True while the directed cutscene camera owns the screen (hides crosshair/HUD/hand). */
    public static boolean active() {
        if (CASTS.isEmpty() || world == null) return false;
        Minecraft client = Minecraft.getInstance();
        Cast c = localCastObj();
        if (c == null || c.endedAt >= 0) return false;
        double age = castAge(c, 0f);
        return age >= 0.0 && age < CUTSCENE_TICKS && directing(client, c);
    }

    /** True while the local player cannot move (caster during cutscene, or any frozen player). */
    public static boolean movementLocked() {
        if (CASTS.isEmpty() && FROZEN.isEmpty()) return false;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || !client.player.isAlive() || client.player.isSpectator()) return false;
        if (isLocalPlayerFrozen()) return true;
        Cast c = localCastObj();
        if (c == null || c.endedAt >= 0) return false;
        double age = castAge(c, 0f);
        return age >= 0.0 && age < CUTSCENE_TICKS;
    }

    public static boolean rotationLocked() {
        return active();
    }

    public static boolean hidesHand() {
        return active();
    }

    public static boolean escape() {
        if (!active()) return false;
        skipped = true;
        return true;
    }

    public static double fov(double current, float delta) {
        if (!active() || !GodWandConfig.CLIENT.cameraFov) return current;
        Cast c = localCastObj();
        if (c == null) return current;
        return Mth.clamp(current * lens(castAge(c, delta)), 30.0, 120.0);
    }

    /** Cold night intensity (0..1) for any viewer within 256 blocks of an active Ice Domain. */
    static double night(Minecraft client, float partial) {
        if (world == null || client.player == null || CASTS.isEmpty()) return 0.0;
        double now = world.getGameTime() + partial;
        double best = 0.0;
        for (Cast c : CASTS.values()) {
            if (c.centre.distanceToSqr(client.player.position()) > 256.0 * 256.0) continue;
            double age = now - c.startedAt;
            double endAge = c.endedAt < 0 ? -1.0 : now - c.endedAt;
            best = Math.max(best, IceDomainSequence.nightDepth(age, endAge));
        }
        return best;
    }

    public static void tick(Minecraft client) {
        if (client.level != world || client.player == null) {
            if (world != null) reset();
            return;
        }
        long now = world.getGameTime();
        for (var it = CASTS.values().iterator(); it.hasNext();) {
            Cast c = it.next();
            Entity caster = world.getEntity(c.casterId);
            if (caster != null) {
                c.yaw = caster.getYRot();
                if (c.endedAt < 0 && now - c.startedAt >= CUTSCENE_TICKS) {
                    double[] last = c.steps.peekLast();
                    if (last == null || Math.hypot(caster.getX() - last[0], caster.getZ() - last[2]) >= 0.9) {
                        c.steps.addLast(new double[]{caster.getX(), caster.getY(), caster.getZ(), now});
                    }
                }
                while (!c.steps.isEmpty() && (c.steps.size() > 48 || now - c.steps.peekFirst()[3] > 90)) c.steps.removeFirst();
            }
            if (c.endedAt >= 0 && now - c.endedAt > NIGHT_FADE_OUT + 10) {
                it.remove();
            } else if (c.endedAt < 0 && now - c.startedAt > CUTSCENE_TICKS + c.domainTicks + 200) {
                c.endedAt = now;
            }
        }
        FROZEN.values().removeIf(fv -> now - fv.frozenAt() > fv.durationTicks() + 40);
        SHATTERS.removeIf(s -> now - s.tick() > 40);

        Cast mine = localCastObj();
        if (mine != null && mine.endedAt < 0) {
            double age = now - mine.startedAt;
            if (beatCast != mine.startedAt) {
                beatCast = mine.startedAt;
                lastAge = age;
                if (age < 4) GodWandCinematicEngine.addTrauma(0.25f, 10);
            }
            if (lastAge < FLAKE_START && age >= FLAKE_START) GodWandCinematicEngine.addTrauma(0.5f, 12);
            if (lastAge < WAVE_START && age >= WAVE_START) GodWandCinematicEngine.addTrauma(0.35f, 14);
            if (lastAge < CROWN_BURST && age >= CROWN_BURST) GodWandCinematicEngine.addTrauma(0.95f, 22);
            lastAge = age;
            if (age < CUTSCENE_TICKS && !menuOpen(client)
                    && GLFW.glfwGetKey(client.getWindow().getWindow(), GLFW.GLFW_KEY_F5) == GLFW.GLFW_PRESS) {
                skipped = true;
            }
        }

        // Drive GateNight together with Silent Gate and Sword Rain so the cold night holds for the whole domain.
        double n = Math.max(Math.max(SilentGateRenderer.night(client, 0), SwordRainRenderer.night(client, 0)), night(client, 0));
        if (n > 0 || !CASTS.isEmpty()) {
            GateNight.tick(world, n);
        }
    }

    public static AtomicCinematic.Pose camera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        if (!active()) return null;
        Minecraft client = Minecraft.getInstance();
        Cast c = localCastObj();
        if (c == null || client.player == null || world == null) return null;
        double age = castAge(c, delta);
        CastState state = new CastState(c.casterId, c.startedAt, c.castSite, c.centre, c.yaw,
                c.radiusBlocks, c.domainTicks, c.freezeTicks, c.endedAt);
        Vec3 subject = nearestFrozenPos(c.castSite, c.casterId, delta);
        Vec3 eye = client.player.getEyePosition(delta);
        Vec3 look = client.player.getViewVector(delta);
        AtomicCinematic.Pose pose = cameraFor(state, age, subject, eye, look);
        if (pose == null || age >= RETURN_START) return pose;
        // Hills: never inside the ground (the paths are written for flat land around the cast site).
        Vec3 p = pose.position();
        int gy = world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(p.x), (int) Math.floor(p.z));
        return gy + 1.2 > p.y ? new AtomicCinematic.Pose(new Vec3(p.x, gy + 1.2, p.z), pose.yaw(), pose.pitch()) : pose;
    }

    private static Vec3 nearestFrozenPos(Vec3 origin, int casterId, float partial) {
        if (world == null || FROZEN.isEmpty()) return null;
        Vec3 best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (FrozenVisual fv : FROZEN.values()) {
            if (fv.entityId() == casterId) continue;
            Entity e = world.getEntity(fv.entityId());
            if (e instanceof LivingEntity living && living.isAlive()) {
                Vec3 p = living.getPosition(partial);
                double d2 = p.distanceToSqr(origin);
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Draws cutscene scope bars, ESC skip hint, and frozen-player frost vignette + cracks. */
    public static void render(GuiGraphics g, DeltaTracker tracker) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || world == null) return;
        float partial = tracker.getGameTimeDeltaPartialTick(false);
        int w = g.guiWidth(), h = g.guiHeight();

        // 1. Frozen-player frost vignette & crystalline cracks (never uses vanilla ticksFrozen)
        FrozenVisual self = FROZEN.get(client.player.getId());
        if (self != null) {
            double elapsed = (world.getGameTime() + partial) - self.frozenAt();
            double strength = Mth.clamp(1.0 - elapsed / Math.max(1.0, self.durationTicks()), 0.15, 1.0);
            renderFrostVignette(g, w, h, (float) strength);
        }

        // 2. Cutscene letterbox bars + skip hint
        if (!active()) return;
        Cast c = localCastObj();
        if (c == null) return;
        double age = castAge(c, partial);
        int barH = (int) Math.round(h * bars(age));
        if (barH > 0) {
            g.fill(0, 0, w, barH, 0xFF000000);
            g.fill(0, h - barH, w, h, 0xFF000000);
        }
        if (age > 12 && age < CUTSCENE_TICKS - 20) {
            g.drawCenteredString(client.font, Component.translatable("gui.godwand.atomic_skip"),
                    w / 2, h - Math.max(barH, 12) + 2, 0xA0D8F4FF);
        }
    }

    private static void renderFrostVignette(GuiGraphics g, int w, int h, float strength) {
        int border = Math.max(18, (int) (Math.min(w, h) * 0.14f * strength));
        int edgeAlpha = (int) (155 * strength);
        int edgeColor = (edgeAlpha << 24) | 0xA8ECFF;
        // Soft translucent pale-cyan frost frame around all four edges
        g.fillGradient(0, 0, w, border, edgeColor, 0x00A8ECFF);
        g.fillGradient(0, h - border, w, h, 0x00A8ECFF, edgeColor);
        int sideAlpha = (int) (110 * strength);
        g.fill(0, 0, Math.max(8, border / 2), h, (sideAlpha << 24) | 0xB8F2FF);
        g.fill(w - Math.max(8, border / 2), 0, w, h, (sideAlpha << 24) | 0xB8F2FF);

        // Crystalline crack streaks radiating inward from the four corners
        var m = g.pose().last().pose();
        var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[][] corners = {{0, 0, 1, 1}, {w, 0, -1, 1}, {0, h, 1, -1}, {w, h, -1, -1}};
        int alpha = (int) (210 * strength);
        for (int ci = 0; ci < corners.length; ci++) {
            float cx = corners[ci][0], cy = corners[ci][1], sx = corners[ci][2], sy = corners[ci][3];
            for (int r = 0; r < 3; r++) {
                double ang = 0.25 + r * 0.42;
                float len = (float) (Math.min(w, h) * (0.14 + 0.06 * r) * strength);
                float ex = cx + (float) (Math.cos(ang) * len) * sx;
                float ey = cy + (float) (Math.sin(ang) * len) * sy;
                float nx = -(ey - cy) / (len + 1f) * 1.4f;
                float ny = (ex - cx) / (len + 1f) * 1.4f;
                buf.addVertex(m, cx - nx, cy - ny, 0).setColor(235, 252, 255, alpha);
                buf.addVertex(m, cx + nx, cy + ny, 0).setColor(235, 252, 255, alpha);
                buf.addVertex(m, ex, ey, 0).setColor(160, 232, 255, 0);
                buf.addVertex(m, ex, ey, 0).setColor(160, 232, 255, 0);
            }
        }
        var mesh = buf.build();
        if (mesh != null) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferUploader.drawWithShader(mesh);
            RenderSystem.disableBlend();
        }
    }

    public static void reset() {
        CASTS.clear();
        FROZEN.clear();
        SHATTERS.clear();
        world = null;
        localCast = beatCast = Long.MIN_VALUE;
        skipped = false;
        lastAge = 0;
    }
}
