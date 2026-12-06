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

    /** A dragon dive seen on this client: who cast it, when it began, where it forms and where it strikes. */
    public record Dive(int casterId, long startedAt, Vec3 from, Vec3 target) {}
    /** A world slash seen on this client: who cut it, when, from where, its heading and its sheets (in order along the cut). */
    public record Slash(int casterId, long startedAt, Vec3 origin, double fx, double fz, List<IceDomainSequence.Spike> sheets) {}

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
        /** The frost aura: held since auraSince, let go at auraEnd (-1 while held or never). */
        long auraSince = -1L, auraEnd = -1L;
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
    private static final List<Dive> DIVES = new ArrayList<>();
    private static final List<Slash> SLASHES = new ArrayList<>();
    private static long lastDiveCheck = Long.MIN_VALUE;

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

    private static double ease(double u) {
        u = Mth.clamp(u, 0.0, 1.0);
        return u * u * (3.0 - 2.0 * u);
    }

    private static AtomicCinematic.Pose lookAt(Vec3 pos, Vec3 target) {
        return FugaCinematic.look(pos, target);
    }

    /** Horizontal unit direction {@code turn} radians from the caster's facing. */
    private static Vec3 heading(Rig g, double turn) {
        return g.fw().scale(Math.cos(turn)).add(g.r().scale(Math.sin(turn)));
    }

    /**
     * The stem and the drain as one unbroken move (owner, 2026-12-04: the cut between them flipped the view back and forth): low by the foot
     * of the stem looking up it as it shoots up, the camera already turning round it, drawing back and rising, until it looks across the
     * drained land up at the bud - a steady orbit that never stops or turns back.
     */
    private static AtomicCinematic.Pose riseAndDrain(Rig g, double t) {
        double s = Mth.clamp((hushTime(t) - COLUMN_START) / (double) (SHOT_STARTS[4] - COLUMN_START), 0.0, 1.0);
        Vec3 nod = IceDomainDraw.nodDir(g.s().yaw()), side = new Vec3(-nod.z, 0, nod.x);
        double R = Math.max(32.0, g.s().radiusBlocks()), turn = -0.1 + 1.05 * s;
        Vec3 out = side.scale(Math.cos(turn)).add(nod.scale(-Math.sin(turn)));
        Vec3 pos = g.a().add(out.scale(28.0 + (R * 0.95 - 28.0) * s)).add(0, 3.0 + 17.0 * s * s, 0);
        double H = IceDomainDraw.COLUMN_HEIGHT;
        double tip = Math.max(6.0, H * easeOut((t - COLUMN_START) / (double) (STEM_UP - COLUMN_START)));
        double ly = Mth.lerp(IceDomainDraw.smooth((t - 140.0) / 50.0), tip, H * (0.75 + 0.3 * s));
        return lookAt(pos, IceDomainDraw.stemAt(g.a(), nod, Math.min(ly, H), H).add(0, Math.max(0.0, ly - H), 0));
    }

    /**
     * Cutscene time for the camera's move, running at a quarter speed through the beat of stillness before the bloom (owner, 2026-12-04:
     * the camera kept its pace through the quiet): eased down over 10 ticks from just before DRAIN_END, held slow until CROWN_BURST.
     */
    static double hushTime(double t) {
        double from = DRAIN_END - 4.0, u = (Math.min(t, CROWN_BURST) - from) / 6.0;
        if (u <= 0.0) return t;
        double area = u <= 1.0 ? u * u * u - u * u * u * u / 2.0 : 0.5 + (u - 1.0);   // the integral of smoothstep
        return t - 0.75 * 6.0 * area;
    }

    /** Radius the frost wave has reached at cutscene tick {@code t}. */
    private static double wave(Rig g, double t) {
        return IceDomainSequence.waveRadius(t, g.s().radiusBlocks());
    }

    private static double easeOut(double u) {
        u = Mth.clamp(u, 0.0, 1.0);
        return 1.0 - (1.0 - u) * (1.0 - u) * (1.0 - u);
    }

    /** The lily's heart in the world at full height, and the way its face looks (its axis). */
    private static Vec3 flowerCore(Rig g) {
        Vec3 nod = IceDomainDraw.nodDir(g.s().yaw());
        double H = IceDomainDraw.COLUMN_HEIGHT;
        return IceDomainDraw.stemAt(g.a(), nod, H, H).add(IceDomainDraw.flowerFrame(nod).axis().scale(4.0));
    }

    /**
     * Storyboard (owner, 2026-12-03: "đạo diễn lại"): several shots, smooth where neighbours meet, cut where they are far apart, with shakes
     * and an impact frame on the bloom. {@code glide} > 0: the first ticks of the shot blend in from where the last one ended.
     */
    record Cut(String name, int t0, int t1, double lens, int glide, Path path) {}

    static final List<Cut> CUTS = List.of(
            // 1. Low by the caster, circling slowly and rising, as the wand is planted and the frost ring goes out.
            // (owner, 2026-12-04) Close at the caster's shoulder, then thrown back and up behind them, looking down at the frost veins
            // creeping out from their feet.
            new Cut("S0 the wand planted", SHOT_STARTS[0], SHOT_STARTS[1], 0.9, 0, (g, u, t) -> {
                Vec3 fw = new Vec3(g.fw().x, 0, g.fw().z);
                fw = fw.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : fw.normalize();
                Vec3 side = new Vec3(-fw.z, 0, fw.x);
                double e = easeOut(u);
                Vec3 pos = g.a().subtract(fw.scale(1.6 + 8.0 * e)).add(side.scale(0.6 + 1.2 * e)).add(0, 1.9 + 3.2 * e, 0);
                return lookAt(pos, g.a().add(fw.scale(1.5 * (1.0 - e))).add(0, 0.3 + 0.8 * e, 0));
            }),
            // 2. High over the caster, rising and turning slowly while the snowflake draws itself into the ground, piece by piece.
            new Cut("S1 snowflake from above", SHOT_STARTS[1], SHOT_STARTS[2], 1.0, 0, (g, u, t) -> {
                // (owner, 2026-12-04: an impact push-out as the flake starts) sinking slowly in, then thrown up and back the moment the
                // flake strikes, easing into a steady rise that never stops.
                double k = t - FLAKE_START;
                double h = k < 0 ? 9.0 + 0.15 * k : 9.0 + 22.0 * (1.0 - Math.exp(-k / 4.0)) + 0.35 * k;   // (owner, 2026-12-04: closer at the start)
                Vec3 off = heading(g, 0.6 + 0.5 * u).scale(1.5 + 0.03 * h);
                return lookAt(g.a().add(off).add(0, h, 0), g.a());
            }),
            // 2. Low by the foot of the stem as it shoots up out of the flake inside the wind, looking up its length (owner, 2026-12-04: the
            // cutscene opens on the stem growing).
            new Cut("S2 the stem shoots up", SHOT_STARTS[2], SHOT_STARTS[3], 1.1, 0, (g, u, t) -> riseAndDrain(g, t)),
            // 4. The bud drains the world (owner, 2026-12-04): wide and low across the land, light lifting off it everywhere and flowing up
            // into the bud, the sky winding into a vortex over it; the camera drifting in and round, never still.
            new Cut("S3 the world drained", SHOT_STARTS[3], SHOT_STARTS[4], 1.1, 0, (g, u, t) -> riseAndDrain(g, t)),
            // 5. Impact - the bloom: cut on the burst (impact frame), the flower facing the lens, the camera thrown back, then drifting on.
            new Cut("S4 the lily bursts open", SHOT_STARTS[4], SHOT_STARTS[5], 1.15, 0, (g, u, t) -> {
                Vec3 nod = IceDomainDraw.nodDir(g.s().yaw());
                Vec3 core = flowerCore(g);
                Vec3 axis = IceDomainDraw.flowerFrame(nod).axis();
                Vec3 view = axis.scale(0.55).add(nod.scale(0.35)).add(g.r().scale(0.3)).normalize();
                double b = Math.max(0.0, t - CROWN_BURST);
                double d = 30.0 + 30.0 * (1.0 - Math.exp(-b / 6.0)) + 0.3 * b;
                return lookAt(core.add(view.scale(d)), core.add(0, -4.0, 0));
            }),
            // 6. (owner, 2026-12-04: not the close angle) Low and far off, the whole stem in view: the light packed into the heart falls down it
            // and lands at the root - impact - the frost goes out.
            new Cut("S5 the light falls to the root", SHOT_STARTS[5], SHOT_STARTS[6], 1.05, 0, (g, u, t) -> {
                Vec3 nod = IceDomainDraw.nodDir(g.s().yaw());
                double H = IceDomainDraw.COLUMN_HEIGHT;
                double y = t < ENERGY_DOWN ? H * 0.92 : Math.max(2.0, H * (1.0 - IceDomainDraw.energyFall(t)));
                Vec3 pos = g.a().add(heading(g, -1.1 + 0.25 * u).scale(48.0 - 10.0 * u)).add(0, 2.5 + 1.5 * u, 0);
                return lookAt(pos, IceDomainDraw.stemAt(g.a(), nod, y, H));
            }),
            // 7. The frost goes out fast and far, seen high from behind the flower's nod (so its petals lean away and leave the view open).
            new Cut("S6 the spread from on high", SHOT_STARTS[6], SHOT_STARTS[7], 1.1, 0, (g, u, t) -> {
                double R = g.s().radiusBlocks();
                Vec3 nod = IceDomainDraw.nodDir(g.s().yaw()), side = new Vec3(-nod.z, 0, nod.x);
                double turn = 0.5 - 0.4 * u;
                Vec3 dir = nod.scale(-Math.cos(turn)).add(side.scale(Math.sin(turn)));
                Vec3 pos = g.a().add(dir.scale(R * (1.15 - 0.1 * u))).add(0, R * 0.85 + 20.0 - 4.0 * u, 0);
                return lookAt(pos, g.a().add(dir.scale(R * 0.15)));
            }),
            // 8. Cut down to run with the frost: the camera ahead of the wave front, backwards, looking back at it, spikes thrusting up both sides.
            new Cut("S7 running with the frost", SHOT_STARTS[7], SHOT_STARTS[8], 1.1, 0, (g, u, t) -> {
                double lane = IceDomainSequence.laneAngle(Mth.floor(g.a().x), Mth.floor(g.a().z));
                Vec3 d = new Vec3(Math.cos(lane), 0, Math.sin(lane)), side = new Vec3(-d.z, 0, d.x);
                // Looking across the lane, panning slowly from a little behind (the frost coming) to ahead (the frost running on).
                double R = g.s().radiusBlocks(), r = R * (0.46 + 0.22 * u), phi = -0.45 + 1.15 * ease(u);
                Vec3 pos = g.a().add(d.scale(r)).add(side.scale(-6.0)).add(0, 6.0 + 2.0 * u, 0);
                Vec3 view = side.scale(Math.cos(phi)).add(d.scale(Math.sin(phi)));
                return lookAt(pos, pos.add(view.scale(30.0)).add(0, -7.0, 0));
            }),
            // 9. Low across the frozen land, sideways (a truck), the lily held in frame, spikes and crystal sliding past; it ends where the
            // flight home begins, looking at the same point.
            new Cut("S8 round the frozen land", SHOT_STARTS[8], SHOT_STARTS[9], 1.1, 0, (g, u, t) -> {
                double R = g.s().radiusBlocks();
                Vec3 lh = new Vec3(g.look().x, 0, g.look().z);
                lh = lh.lengthSqr() < 1e-6 ? g.fw() : lh.normalize();
                Vec3 side = new Vec3(-lh.z, 0, lh.x);
                Vec3 end = lh.scale(-0.6).add(side.scale(0.45));
                double k = 0.15 * u + 0.85 * ease(u), th = Math.atan2(end.z, end.x) - 0.6 * (1.0 - k);
                Vec3 pos = g.a().add(Math.cos(th) * R * 0.75, 4.6 - 1.4 * k, Math.sin(th) * R * 0.75);
                return lookAt(pos, g.a().add(0, IceDomainDraw.COLUMN_HEIGHT * 0.45, 0));
            }),
            // 10. Low over the ice, slowly, from far out behind the caster in toward them and into their eyes, one unbroken move (owner, 2026-12-04).
            new Cut("S9 low over the ice, home", SHOT_STARTS[9], CUTSCENE_TICKS, 1.1, 14, (g, u, t) -> {
                double R = g.s().radiusBlocks();
                Vec3 lh = new Vec3(g.look().x, 0, g.look().z);
                lh = lh.lengthSqr() < 1e-6 ? g.fw() : lh.normalize();
                Vec3 side = new Vec3(-lh.z, 0, lh.x);
                Vec3 p0 = g.a().add(lh.scale(-R * 0.6)).add(side.scale(R * 0.45)).add(0, 3.2, 0);
                Vec3 p1 = g.a().add(lh.scale(-R * 0.32)).add(side.scale(R * 0.12)).add(0, 2.6, 0);
                Vec3 p2 = g.eye().subtract(lh.scale(7.0)).add(0, 0.5, 0);
                double k = 0.2 * u + 0.8 * ease(u), m = 1.0 - k;
                Vec3 pos = p0.scale(m * m * m).add(p1.scale(3 * m * m * k)).add(p2.scale(3 * m * k * k)).add(g.eye().scale(k * k * k));
                Vec3 lily = g.a().add(0, IceDomainDraw.COLUMN_HEIGHT * 0.45, 0), home = g.eye().add(g.look().scale(10.0));
                double lk = ease((u - 0.4) / 0.6);
                return lookAt(pos, lily.scale(1.0 - lk).add(home.scale(lk)));
            })
    );

    private static int cutIndex(double age) {
        for (int i = 0; i < CUTS.size(); i++) if (age < CUTS.get(i).t1()) return i;
        return CUTS.size() - 1;
    }

    private static Cut cutAt(double age) {
        return CUTS.get(cutIndex(age));
    }

    private static AtomicCinematic.Pose at(Cut c, Rig g, double t) {
        return c.path().at(g, Mth.clamp((t - c.t0()) / (double) (c.t1() - c.t0()), 0.0, 1.0), t);
    }

    /** Pure camera pose for cutscene age, or null once the cutscene is over. */
    static AtomicCinematic.Pose cameraFor(CastState s, double age, Vec3 subject, Vec3 eye, Vec3 look) {
        if (s == null || s.castSite() == null || age < 0.0 || age >= CUTSCENE_TICKS) return null;
        Rig rig = Rig.of(s, subject, eye, look);
        int i = cutIndex(age);
        Cut cut = CUTS.get(i);
        AtomicCinematic.Pose p = at(cut, rig, age);
        if (cut.glide() > 0 && i > 0 && age - cut.t0() < cut.glide()) {
            Cut prev = CUTS.get(i - 1);
            double k = (age - cut.t0()) / cut.glide();
            p = FugaCinematic.blend(at(prev, rig, prev.t1()), p, (float) (k * k * k * (k * (k * 6 - 15) + 10)));
        }
        return p;
    }

    static double lens(double age) {
        if (age < 0.0 || age >= CUTSCENE_TICKS) return 1.0;
        int i = cutIndex(age);
        Cut cut = CUTS.get(i);
        if (cut.glide() > 0 && i > 0 && age - cut.t0() < cut.glide()) {
            double k = ease((age - cut.t0()) / cut.glide());
            return CUTS.get(i - 1).lens() + (cut.lens() - CUTS.get(i - 1).lens()) * k;
        }
        return cut.lens();
    }

    /** Impact frames, the anime kind (as Silent Gate's): {ink 0/1/2, white flash 0..1}; the bloom gets two inked frames and a flash. */
    static double[] impact(double age) {
        double ink = 0, white = 0;
        double d = age - CROWN_BURST;
        // A bright impact frame as the point of light hits the lens (owner, 2026-12-04): black on white, then white burning off onto the flower.
        if (d >= 0 && d < 1) ink = 2;
        else if (d >= 1) white = 0.7 * Math.exp(-(d - 1) / 5.0);   // burning off slowly into the flower
        double p = age - 3;
        if (p >= 0) white = Math.max(white, 0.14 * Math.exp(-p / 2.0));
        double e = age - ENERGY_DOWN;
        if (e >= 0) white = Math.max(white, 0.2 * Math.exp(-e / 2.5));
        // The second impact: the light lands at the root and the frost goes out.
        double w = age - WAVE_START;
        if (w >= 0 && w < 2) ink = w < 1 ? 2 : 1;
        else if (w >= 2) white = Math.max(white, 0.4 * Math.exp(-(w - 2) / 2.5));
        return new double[]{ink, white < 0.01 ? 0 : white};
    }

    /** Letterbox bar share (0..0.22 of screen height per bar) during the cutscene. */
    static double bars(double age) {
        if (age < 0.0 || age >= CUTSCENE_TICKS) return 0.0;
        double in = ease(age / 14.0);
        double out = 1.0 - ease((age - (CUTSCENE_TICKS - 18.0)) / 18.0);
        double kick = 0.0;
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
            case IceDomainPayload.DIVE -> {
                int[] f = p.entityIds();
                Vec3 target = new Vec3(p.x(), p.y(), p.z());
                Vec3 from = f.length >= 3 ? new Vec3(f[0] + 0.5, f[1], f[2] + 0.5) : target.add(0, 60, 0);
                DIVES.add(new Dive(p.casterId(), p.startedAt(), from, target));
                if (client.player != null && p.casterId() == client.player.getId() && f.length >= 4) diveReadyAt = now + f[3];
                while (DIVES.size() > 16) DIVES.remove(0);
                if (client.player != null && p.casterId() == client.player.getId() && GodWandConfig.CLIENT.iceMoveCameras) {
                    diveMine = DIVES.get(DIVES.size() - 1);
                    diveOrigin = client.player.position();
                    divePickFor = Long.MIN_VALUE;
                    auraCam = false; auraWeight = 0;
                }
            }
            case IceDomainPayload.SLASH -> {
                int[] f = p.entityIds();
                if (f.length < 2) break;
                double fx = f[0] / 10000.0, fz = f[1] / 10000.0;
                Vec3 o = new Vec3(p.x(), p.y(), p.z());
                var sheets = new ArrayList<>(IceDomainSequence.slashSheets(o.x, o.z, fx, fz));
                sheets.sort(java.util.Comparator.comparingDouble(IceDomainSequence.Spike::dist));
                SLASHES.add(new Slash(p.casterId(), p.startedAt(), o, fx, fz, sheets));
                if (client.player != null && p.casterId() == client.player.getId() && f.length >= 3) slashReadyAt = now + f[2];
                while (SLASHES.size() > 8) SLASHES.remove(0);
                if (client.player != null && p.casterId() == client.player.getId()) {
                    slashMine = SLASHES.get(SLASHES.size() - 1);
                    slashCam = GodWandConfig.CLIENT.iceMoveCameras;
                    auraCam = false; auraWeight = 0;   // the sword takes over from the aura
                }
            }
            case IceDomainPayload.AURA -> {
                Cast c = CASTS.get(p.casterId());
                if (c == null || c.startedAt != p.startedAt()) break;
                if (p.entityIds().length > 0 && p.entityIds()[0] == 1) {
                    c.auraSince = now; c.auraEnd = -1L;
                    if (client.player != null && client.player.position().distanceTo(new Vec3(p.x(), p.y(), p.z())) < 24)
                        GodWandCinematicEngine.addTrauma(0.3f, 10);
                    if (client.player != null && p.casterId() == client.player.getId()) auraPending = true;   // decided on the next frame
                }
                else {
                    if (c.auraSince >= 0 && c.auraEnd < 0) c.auraEnd = now;
                    if (client.player != null && p.casterId() == client.player.getId() && p.entityIds().length >= 2) auraReadyAt = now + p.entityIds()[1];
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

    // ---- The domain's moves' cooldowns, for the HUD (owner, 2026-12-06: shown like Purple's); the server sends each with the move.
    private static long diveReadyAt, slashReadyAt, auraReadyAt;

    /** Ticks left on the local player's dragon dive, world slash and aura, or null when they have no domain up. */
    public static int[] moveCooldowns() {
        Cast c = localCastObj();
        if (c == null || c.endedAt >= 0 || world == null) return null;
        long now = world.getGameTime();
        return new int[]{(int) Math.max(0, diveReadyAt - now), (int) Math.max(0, slashReadyAt - now), (int) Math.max(0, auraReadyAt - now)};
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

    static List<Dive> dives() { return DIVES; }

    static List<Slash> slashes() { return SLASHES; }

    static {
        net.godwand.item.GodWandItem.clientIceAura = IceDomainCinematic::ownDomainLive;
    }

    /** {ticks held, ticks since let go (-1 while held)} of a caster's frost aura at {@code now}, or null when there is none to draw. */
    static double[] aura(int casterId, double now) {
        Cast c = CASTS.get(casterId);
        if (c == null || c.auraSince < 0 || c.endedAt >= 0) return null;
        double off = c.auraEnd < 0 ? -1.0 : now - c.auraEnd;
        return off > 24.0 ? null : new double[]{now - c.auraSince, off};
    }

    /** The local player's own domain is up and its cutscene over: left click is the dive. */
    public static boolean ownDomainLive() {
        if (world == null || CASTS.isEmpty()) return false;
        Cast c = localCastObj();
        return c != null && c.endedAt < 0 && castAge(c, 0f) >= CUTSCENE_TICKS;
    }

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
        return active() || auraWeight > 0.15 || slashWeight > 0.15 || diveWeight > 0.15;   // the aura, slash and dive shots look at the caster from outside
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
                // c.yaw stays as cast: the lily nods to a side fixed by it, and must not turn when the caster looks round.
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
        clouds(client, !CASTS.isEmpty());
        // A dive's strike shakes whoever is near, by distance (the large tier: it is a blow from the sky).
        for (Dive d : DIVES) {
            long hit = d.startedAt() + IceDomainSequence.DIVE_HIT;
            if (hit > lastDiveCheck && hit <= now) {
                double dist = client.player.position().distanceTo(d.target());
                if (dist < 90) GodWandCinematicEngine.addTrauma((float) (1.0 - dist / 90.0), 18);
                ImpactDebrisRenderer.groundWave(d.target(), 40, 0xBFE8FF);   // the ground heaves and stones fly as it drives in
            }
            // (owner, 2026-12-06) a second blow as it drives in to its full depth and breaks
            long deep = d.startedAt() + IceDomainSequence.DIVE_HIT + (long) IceDomainDraw.PIERCE_TICKS;
            if (deep > lastDiveCheck && deep <= now) {
                double dist = client.player.position().distanceTo(d.target());
                if (dist < 70) GodWandCinematicEngine.addTrauma((float) (0.75 * (1.0 - dist / 70.0)), 14);
                ImpactDebrisRenderer.groundWave(d.target(), 30, 0xFFFFFF);
            }
            double da = now - d.startedAt(), near = Math.max(0.0, 1.0 - client.player.position().distanceTo(d.target()) / 90.0);
            // the rumble of the dive building to the strike (owner, 2026-12-05: shake), harder the nearer it comes
            if (near > 0 && da >= IceDomainSequence.DIVE_FORM && da < IceDomainSequence.DIVE_HIT && (long) da % 2 == 0) {
                double u = (da - IceDomainSequence.DIVE_FORM) / (IceDomainSequence.DIVE_HIT - IceDomainSequence.DIVE_FORM);
                GodWandCinematicEngine.addTrauma((float) ((0.06 + 0.4 * u * u) * near), 4);
            }
            if (near > 0 && da > IceDomainSequence.DIVE_HIT + 2 && da < IceDomainSequence.DIVE_HIT + 40 && (long) da % 3 == 0)
                GodWandCinematicEngine.addTrauma((float) (0.3 * (1.0 - (da - IceDomainSequence.DIVE_HIT) / 40.0) * near), 6);
        }
        lastDiveCheck = now;
        DIVES.removeIf(d -> now - d.startedAt() > IceDomainSequence.DIVE_END + 5);
        if (diveMine != null && !DIVES.contains(diveMine)) diveMine = null;
        // The slash: a jolt as the sword swings through, then the cut shakes whoever it runs past.
        for (Slash sl : SLASHES) {
            double t = now - sl.startedAt();
            double away = client.player.position().distanceTo(sl.origin());
            if (t == IceDomainSequence.SLASH_CUT) {
                if (away < 40) GodWandCinematicEngine.addTrauma(0.7f, 14);
                ImpactDebrisRenderer.groundWave(sl.origin(), 18, 0xE8F4FF);
            }
            // the click home: the second blow, the whole cut shaking
            if (t == IceDomainSequence.SLASH_CLICK) {
                if (away < 170) GodWandCinematicEngine.addTrauma((float) (0.9 * (1.0 - away / 170.0)), 18);
                ImpactDebrisRenderer.groundWave(sl.origin(), 30, 0xFFFFFF);
            }
            // (owner, 2026-12-06: the world cut, hurting the world far off) after the click the ground across the cut heaves, ring after
            // ring running out to its far edge, stones flung up all along it
            for (int ring = 0; ring < SLASH_FAR.length; ring++) {
                double R = SLASH_FAR[ring];
                if (t != IceDomainSequence.SLASH_CLICK + 1 + Math.round(3.0 * R / IceDomainSequence.SLASH_LENGTH * 4.0)) continue;
                int n = 3 + 2 * ring;
                for (int i = 0; i < n; i++) {
                    double th = IceDomainSequence.SLASH_ARC * (2.0 * (i + 0.5) / n - 1.0);
                    double gx = sl.origin().x + (sl.fx() * Math.cos(th) - sl.fz() * Math.sin(th)) * R;
                    double gz = sl.origin().z + (sl.fz() * Math.cos(th) + sl.fx() * Math.sin(th)) * R;
                    ImpactDebrisRenderer.groundWave(new Vec3(gx, sl.origin().y, gz), 8 + 0.05 * R, 0xE8F4FF);
                }
            }
            double prev = IceDomainSequence.slashFront(t - 1), cur = IceDomainSequence.slashFront(t);
            if (cur > prev) {
                Vec3 rel = client.player.position().subtract(sl.origin());
                double r = Math.hypot(rel.x, rel.z), th = Math.atan2(rel.x * -sl.fz() + rel.z * sl.fx(), rel.x * sl.fx() + rel.z * sl.fz());
                double off = Math.max(0.0, Math.abs(th) - IceDomainSequence.SLASH_ARC) * r;   // how far outside the arc, along its rim
                if (r >= prev - 20 && r <= cur + 20 && off < 30) GodWandCinematicEngine.addTrauma((float) (0.5 * (1.0 - off / 30.0)), 10);
            }
        }
        SLASHES.removeIf(sl -> now - sl.startedAt() > IceDomainSequence.SLASH_END + 5);
        // The aura's pressure (owner, 2026-12-05): each surge thumps out over the ground and shakes whoever is near.
        for (Cast c : CASTS.values()) {
            long held = now - c.auraSince;
            if (c.auraSince < 0 || c.auraEnd >= 0 || c.endedAt >= 0 || held <= 0 || held % IceDomainSequence.AURA_PULSE != 0) continue;
            Entity e = world.getEntity(c.casterId);
            if (e == null) continue;
            ImpactDebrisRenderer.groundWave(e.position(), 12, 0xBFE8FF);
            double dist = client.player.position().distanceTo(e.position());
            if (dist < 40) GodWandCinematicEngine.addTrauma((float) (0.32 * (1.0 - dist / 40.0)), 8);
        }
        if (slashMine != null && !SLASHES.contains(slashMine)) slashMine = null;
        SHATTERS.removeIf(s -> now - s.tick() > 40);

        Cast mine = localCastObj();
        if (mine != null && mine.endedAt < 0) {
            double age = now - mine.startedAt;
            if (beatCast != mine.startedAt) {
                beatCast = mine.startedAt;
                lastAge = age;
                if (age < 4) GodWandCinematicEngine.addTrauma(0.18f, 10);
            }
            if (lastAge < FLAKE_START && age >= FLAKE_START) GodWandCinematicEngine.addTrauma(0.4f, 10);   // the flake strikes (owner)
            if (lastAge < WAVE_START && age >= WAVE_START) GodWandCinematicEngine.addTrauma(0.85f, 20);
            if (lastAge < ENERGY_DOWN && age >= ENERGY_DOWN) GodWandCinematicEngine.addTrauma(0.5f, 14);
            // Phase one is elegant (owner, 2026-12-04): only a faint tremor as the stem grows.
            if (age >= COLUMN_START && age < STEM_UP && (int) age % 4 == 0)
                GodWandCinematicEngine.addTrauma((float) (0.02 + 0.04 * (age - COLUMN_START) / (STEM_UP - COLUMN_START)), 6);
            // The spread hammers on (owner, 2026-12-04: faster, relentless): a jolt every other tick, the shock rings harder still.
            if (age >= WAVE_START && age < WAVE_END && (int) age % 2 == 0) GodWandCinematicEngine.addTrauma(0.12f, 5);
            for (double sh : IceDomainDraw.SHOCKS) if (sh > 0 && lastAge < WAVE_START + sh && age >= WAVE_START + sh) GodWandCinematicEngine.addTrauma(0.35f, 10);
            if (lastAge < WAVE_END && age >= WAVE_END) GodWandCinematicEngine.addTrauma(0.3f, 12);
            if (age >= WAVE_START && lastAge <= WAVE_END) {
                Vec3 cam = client.gameRenderer.getMainCamera().getPosition();
                for (var p : IceDomainSequence.spikes(Mth.floor(mine.castSite.x), Mth.floor(mine.castSite.z), mine.radiusBlocks)) {
                    double at = waveArrival(p.dist(), mine.radiusBlocks);
                    if (lastAge < at && age >= at) {
                        double dist = cam.distanceTo(mine.castSite.add(p.dx(), 0, p.dz()));
                        if (dist < 50) GodWandCinematicEngine.addTrauma((float) (0.5 * (1.0 - dist / 50.0)), 10);
                    }
                }
            }
            // The world being drained: a low rumble growing toward the burst.

            if (lastAge < CROWN_BURST && age >= CROWN_BURST) GodWandCinematicEngine.addTrauma(0.9f, 24);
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

    // ---- The frost aura's shot (design 2026-12-02): while the hold that started standing still lasts, the camera swings out to frame the
    // caster powering up; once they move it glides back to their own view and stays there for the rest of the hold.
    private static boolean auraCam, auraPending;
    private static Vec3 auraFrom = Vec3.ZERO;
    private static float auraYaw;
    private static double auraWeight, auraClock = -1.0;

    /** The blend toward the aura shot after {@code dt} ticks: out over about 10 ticks, back over about 8. */
    static double auraBlend(double w, boolean want, double dt) {
        return Mth.clamp(w + (want ? dt / 10.0 : -dt / 8.0), 0.0, 1.0);
    }

    /** The aura shot {@code held} ticks in: low in front of the caster and to one side, looking up at them, drawing back and circling slowly. */
    static AtomicCinematic.Pose auraShot(Vec3 feet, float yaw, double held) {
        return auraShot(feet, yaw, held, 0.55, 1.0);
    }

    /** As above from {@code off} radians round from straight in front, its distance scaled by {@code reach}. */
    static AtomicCinematic.Pose auraShot(Vec3 feet, float yaw, double held, double off, double reach) {
        double k = 1.0 - Math.exp(-held / 25.0);
        double a = Math.toRadians(yaw) + off + Math.signum(off) * 0.012 * held;   // in front of the caster (MC yaw 0 faces +Z), to one side
        Vec3 dir = new Vec3(-Math.sin(a), 0, Math.cos(a));
        Vec3 pos = feet.add(dir.scale((4.5 + 4.5 * k) * reach)).add(0, 0.6 + 1.6 * k, 0);
        return lookAt(pos, feet.add(0, 1.5, 0));
    }

    private static double auraOff = 0.55, auraReach = 1.0;

    /**
     * Where the aura shot is taken from, chosen once per hold (owner, 2026-12-05: the shot was pulled in among the domain's spikes, a wall of
     * glass filling the frame): the side and distance whose whole path sees the caster.
     */
    private static void pickAuraShot(Vec3 feet, float yaw) {
        Vec3 chest = feet.add(0, 1.4, 0);
        int best = -1;
        auraOff = 0.55; auraReach = 1.0;
        for (double reach : new double[]{1.0, 0.75, 0.55}) {
            for (double off : new double[]{0.55, -0.55, 1.3, -1.3, 2.2, -2.2}) {
                int clear = 0;
                for (double h : new double[]{0, 12, 30, 60}) if (clearShot(chest, auraShot(feet, yaw, h, off, reach).position())) clear++;
                if (clear > best) { best = clear; auraOff = off; auraReach = reach; }
                if (clear == 4) return;
            }
        }
    }

    private static AtomicCinematic.Pose auraCamera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        Minecraft client = Minecraft.getInstance();
        Cast c = localCastObj();
        if (c == null || client.player == null || world == null) { auraWeight = 0; auraClock = -1; return null; }
        double now = world.getGameTime() + delta;
        boolean held = c.auraSince >= 0 && c.auraEnd < 0 && c.endedAt < 0;
        if (auraPending) {
            // The shot runs only when the hold starts standing still; moving at the start means no camera at all (no jerk).
            auraPending = false;
            Vec3 v = client.player.getDeltaMovement();
            auraCam = held && GodWandConfig.CLIENT.iceMoveCameras && Math.hypot(v.x, v.z) < 0.03;
            auraFrom = client.player.position();
            auraYaw = client.player.getYRot();
            if (auraCam) pickAuraShot(auraFrom, auraYaw);
        }
        if (held && auraCam && Math.hypot(client.player.getX() - auraFrom.x, client.player.getZ() - auraFrom.z) > 0.3) auraCam = false;   // walking, not falling or jumping
        double dt = auraClock < 0 ? 0 : Mth.clamp(now - auraClock, 0.0, 6.0);   // a long frame still moves it on; a pause does not jump it
        auraClock = now;
        auraWeight = auraBlend(auraWeight, held && auraCam && !menuOpen(client), dt);
        if (auraWeight <= 0.0 || c.auraSince < 0) return null;
        Vec3 feet = client.player.getPosition(delta);
        AtomicCinematic.Pose shot = auraShot(feet, auraYaw, now - c.auraSince, auraOff, auraReach);
        // Never through a wall or into the ground: pulled in to what stands between the caster and the shot.
        Vec3 from = feet.add(0, 1.5, 0), to = shot.position();
        var hit = world.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE, client.player));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
            shot = lookAt(hit.getLocation().add(from.subtract(to).normalize().scale(0.4)), from);
        double w = ease(auraWeight);
        return new AtomicCinematic.Pose(vanilla.lerp(shot.position(), w),
                Mth.rotLerp((float) w, vanillaYaw, shot.yaw()), Mth.lerp((float) w, vanillaPitch, shot.pitch()));
    }

    // ---- The world slash's shots (owner, 2026-12-05, refs hslash-*): close and low on the sword drawn up out of the ground, the face over
    // the readied blade, an impact frame on the swing, then low behind the caster as the cut runs out across the frame; then control returns.
    private static Slash slashMine;
    /** How far out across the cut the ground heaves after the click. */
    private static final double[] SLASH_FAR = {45.0, 90.0, 140.0};
    private static boolean slashCam;
    private static double slashWeight;

    /** The side of the caster (+1 / -1) and how far out (1 = as written, less to stay clear) this slash's shots are taken from. */
    private static long slashPickFor = Long.MIN_VALUE;
    private static double slashSide = 1.0, slashReach = 1.0, slashPullSide = 1.0, slashPullReach = 1.0;

    /**
     * The slash shot {@code t} ticks in, for a cut from {@code o} heading {@code fw} (unit, flat), from {@code sideSign} of the caster
     * (+1 their right), its distances scaled by {@code reach} (owner, 2026-12-05, refs hslash-*).
     */
    static AtomicCinematic.Pose slashShot(Vec3 o, Vec3 fw, double t, double sideSign, double reach) {
        Vec3 side = new Vec3(-fw.z, 0, fw.x).scale(sideSign);
        double cut = IceDomainSequence.SLASH_CUT;
        if (t < 9) {
            // (owner, 2026-12-06: a draw and a cut) the sheath forming across the hips, the hands closing on it: close, at hip height, from
            // the front and to the side, pushing slowly in.
            double u = t / 9.0;
            Vec3 pos = o.add(fw.scale((2.3 - 0.4 * u) * reach)).add(side.scale((1.3 - 0.2 * u) * reach)).add(0, 0.85 + 0.15 * u, 0);
            return lookAt(pos, o.add(fw.scale(0.3)).add(0, 0.95 + 0.25 * u, 0));
        }
        if (t < cut) {
            // Low in front, looking up past the hilt and the gleam at the sheath's mouth to the caster's face, pushing in, slowing.
            double u = (t - 9.0) / (cut - 9.0);
            Vec3 pos = o.add(fw.scale((2.0 - 0.5 * u) * reach)).add(side.scale(0.35 * reach)).add(0, 0.7 + 0.1 * u, 0);
            return lookAt(pos, o.add(fw.scale(0.3)).add(0, 1.3 + 0.1 * u, 0));
        }
        if (t >= IceDomainSequence.SLASH_CLICK - 8) {
            // The blade slid home: low, behind and to the sheath's side, the caster on a third of the frame, the cut stretching away past
            // them when it flashes at the click; drifting slowly on.
            double u = t - (IceDomainSequence.SLASH_CLICK - 8);
            Vec3 pos = o.subtract(side.scale(2.6 * reach)).subtract(fw.scale(1.6 - 0.03 * u)).add(0, 1.15 + 0.01 * u, 0);
            return lookAt(pos, o.add(fw.scale(4.0 + 0.05 * u)).add(0, 1.3, 0));
        }
        // Thrown back on the swing, low behind the caster, a small figure at the foot of the frame with the cut running out across it,
        // easing into a drift that never stops.
        double k = t - cut, e = 1.0 - Math.exp(-k / 4.0);
        // (owner, 2026-12-06: the cut runs far now) pulled further back and up so it shows running out to the horizon
        Vec3 pos = o.subtract(fw.scale((4.5 + 6.0 * e + 0.15 * k) * reach)).add(side.scale((1.2 + 0.8 * e) * reach))
                .add(0, 1.4 + 3.0 * e + 0.06 * k, 0);
        return lookAt(pos, o.add(fw.scale(30.0 + 30.0 * e)).add(0, 4.0 + 3.0 * e, 0));
    }

    /** How much of the slash shot shows {@code t} ticks in: in over 3 ticks, held, back to the player's view over the last 8. */
    static double slashShotWeight(double t) {
        double end = IceDomainSequence.SLASH_CLICK + 14.0;
        return Mth.clamp(Math.min(t / 3.0, (end - t) / 8.0), 0.0, 1.0);
    }

    /** True when the shot at {@code pos} has a clear line to the caster's chest and is not inside a block. */
    private static boolean clearShot(Vec3 chest, Vec3 pos) {
        var bp = net.minecraft.core.BlockPos.containing(pos);
        if (!world.getBlockState(bp).getCollisionShape(world, bp).isEmpty()) return false;
        var hit = world.clip(new net.minecraft.world.level.ClipContext(chest, pos, net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /**
     * Chooses once per slash where its shots are taken from (owner, 2026-12-05: the domain is thick with ice spikes and the shot kept ending
     * up inside them): for the close shots and for the pull-back apart, the side and distance whose whole path sees the caster.
     */
    private static void pickSlashShot(Slash sl) {
        if (slashPickFor == sl.startedAt()) return;
        slashPickFor = sl.startedAt();
        Vec3 o = sl.origin(), fw = new Vec3(sl.fx(), 0, sl.fz()), chest = o.add(0, 1.4, 0);
        double[] r = pickShot(o, fw, chest, new double[]{0, 6, 12, 15, 19}, new double[]{1.0, 0.8, 0.6});
        slashSide = r[0]; slashReach = r[1];
        r = pickShot(o, fw, chest, new double[]{20, 24, 32, 38, 44, 52}, new double[]{1.0, 0.7, 1.4});
        slashPullSide = r[0]; slashPullReach = r[1];
    }

    private static double[] pickShot(Vec3 o, Vec3 fw, Vec3 chest, double[] times, double[] reaches) {
        int best = -1;
        double bestSide = 1.0, bestReach = 1.0;
        for (double reach : reaches) {
            for (double sideSign : new double[]{1.0, -1.0}) {
                int clear = 0;
                for (double t : times) if (clearShot(chest, slashShot(o, fw, t, sideSign, reach).position())) clear++;
                if (clear > best) { best = clear; bestSide = sideSign; bestReach = reach; }
                if (clear == times.length) return new double[]{bestSide, bestReach};
            }
        }
        return new double[]{bestSide, bestReach};
    }

    private static AtomicCinematic.Pose slashCamera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        Minecraft client = Minecraft.getInstance();
        Slash sl = slashMine;
        if (sl == null || !slashCam || world == null || client.player == null || menuOpen(client)) { slashWeight = 0; return null; }
        double t = world.getGameTime() + delta - sl.startedAt();
        slashWeight = slashShotWeight(t);
        if (slashWeight <= 0.0) return null;
        pickSlashShot(sl);
        boolean draw = t < IceDomainSequence.SLASH_CUT;
        AtomicCinematic.Pose shot = slashShot(sl.origin(), new Vec3(sl.fx(), 0, sl.fz()), t, draw ? slashSide : slashPullSide,
                draw ? slashReach : slashPullReach);
        // Still blocked here and there: risen clear rather than pulled in (pulled in, it stared at the caster's back).
        Vec3 at = shot.position();
        var bp = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int i = 0; i < 24; i++) {
            bp.set(Mth.floor(at.x), Mth.floor(at.y), Mth.floor(at.z));
            if (world.getBlockState(bp).getCollisionShape(world, bp).isEmpty()) break;
            at = at.add(0, 1.0, 0);
        }
        if (at != shot.position()) shot = lookAt(at, at.add(Vec3.directionFromRotation(shot.pitch(), shot.yaw())));
        double w = ease(slashWeight);
        return new AtomicCinematic.Pose(vanilla.lerp(shot.position(), w),
                Mth.rotLerp((float) w, vanillaYaw, shot.yaw()), Mth.lerp((float) w, vanillaPitch, shot.pitch()));
    }

    // ---- The dragon dive's shot (owner, 2026-12-05: the dive looked cheap; in the player's own view the dragon was mostly out of frame):
    // over the caster's shoulder, raised, the dragon forming in the sky and plunging onto the target in frame; an impact frame on the strike,
    // then thrown back and up as the frost bursts out, easing into a drift; then control returns.
    private static Dive diveMine;
    private static Vec3 diveOrigin = Vec3.ZERO;
    private static long divePickFor = Long.MIN_VALUE;
    private static double diveSide = 1.0, diveReach = 1.0, diveWeight;

    /** The dive shot {@code t} ticks in, for a caster at {@code o} striking {@code target} from {@code from}. */
    static AtomicCinematic.Pose diveShot(Vec3 o, Vec3 from, Vec3 target, double t, double sideSign, double reach) {
        Vec3 aim = new Vec3(target.x - o.x, 0, target.z - o.z);
        aim = aim.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : aim.normalize();
        Vec3 side = new Vec3(-aim.z, 0, aim.x).scale(sideSign);
        double hit = IceDomainSequence.DIVE_HIT;
        // well back and up behind the caster, framing the target low in the frame so the dragon comes down into it from the top (looking up
        // at the sky only put the lily's flower in the way)
        double dist = Math.hypot(target.x - o.x, target.z - o.z);
        // (r69: the dive comes down from the sky behind the caster, so a camera behind them sat inside the giant body) well out to the
        // side and back: the dragon is seen side-on, plunging the whole height of the frame onto the target
        Vec3 base = o.subtract(aim.scale((5.0 + 0.05 * dist) * reach)).add(side.scale((12.0 + 0.3 * dist) * reach)).add(0, 3.0 + 0.04 * dist, 0);
        if (t < hit) {
            double u = t / hit, s = IceDomainDraw.diveS(t);
            Vec3 pos = base.add(aim.scale(1.5 * u)).add(0, -0.4 * u, 0);
            return lookAt(pos, target.lerp(o, 0.3).add(0, 12.0 * (1.0 - s) + 2.0, 0));
        }
        double k = t - hit, e = 1.0 - Math.exp(-k / 4.0);
        Vec3 pos = base.add(aim.scale(1.5)).add(0, -0.4, 0).subtract(aim.scale((6.0 * e + 0.08 * k) * reach)).add(0, 4.0 * e + 0.05 * k, 0);
        return lookAt(pos, target.add(0, 1.5 + 2.0 * e, 0));
    }

    /** How much of the dive shot shows {@code t} ticks in: in over 4 ticks, held, back to the player's view over the last 8. */
    static double diveShotWeight(double t) {
        double end = IceDomainSequence.DIVE_HIT + 26.0;
        return Mth.clamp(Math.min(t / 4.0, (end - t) / 8.0), 0.0, 1.0);
    }

    private static AtomicCinematic.Pose diveCamera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        Minecraft client = Minecraft.getInstance();
        Dive d = diveMine;
        if (d == null || world == null || client.player == null || menuOpen(client)) { diveWeight = 0; return null; }
        double t = world.getGameTime() + delta - d.startedAt();
        diveWeight = diveShotWeight(t);
        if (diveWeight <= 0.0) return null;
        if (divePickFor != d.startedAt()) {
            divePickFor = d.startedAt();
            int best = -1;
            Vec3 chest = diveOrigin.add(0, 1.4, 0);
            search:
            for (double reach : new double[]{1.0, 0.7, 0.45}) {
                for (double sideSign : new double[]{1.0, -1.0}) {
                    int clear = 0;
                    for (double tt : new double[]{0, 10, 18, 26, 40}) if (clearShot(chest, diveShot(diveOrigin, d.from(), d.target(), tt, sideSign, reach).position())) clear++;
                    if (clear > best) { best = clear; diveSide = sideSign; diveReach = reach; }
                    if (clear == 5) break search;
                }
            }
        }
        AtomicCinematic.Pose shot = diveShot(diveOrigin, d.from(), d.target(), t, diveSide, diveReach);
        Vec3 at = shot.position();
        var bp = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int i = 0; i < 24; i++) {
            bp.set(Mth.floor(at.x), Mth.floor(at.y), Mth.floor(at.z));
            if (world.getBlockState(bp).getCollisionShape(world, bp).isEmpty()) break;
            at = at.add(0, 1.0, 0);
        }
        if (at != shot.position()) shot = lookAt(at, at.add(Vec3.directionFromRotation(shot.pitch(), shot.yaw())));
        double w = ease(diveWeight);
        return new AtomicCinematic.Pose(vanilla.lerp(shot.position(), w),
                Mth.rotLerp((float) w, vanillaYaw, shot.yaw()), Mth.lerp((float) w, vanillaPitch, shot.pitch()));
    }

    public static AtomicCinematic.Pose camera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        if (!active()) {
            AtomicCinematic.Pose sp = slashCamera(delta, vanilla, vanillaYaw, vanillaPitch);
            if (sp == null) sp = diveCamera(delta, vanilla, vanillaYaw, vanillaPitch);
            return sp != null ? sp : auraCamera(delta, vanilla, vanillaYaw, vanillaPitch);
        }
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

    /** {ink, white} for the local caster's cutscene now, or null when they are not watching it. */
    static double[] impactNow(float partial) {
        if (!active()) {
            // The dive's impact frame on the strike (the same beat as the slash's).
            if (diveMine != null && world != null && (slashMine == null || diveMine.startedAt() > slashMine.startedAt())) {
                double d = world.getGameTime() + partial - diveMine.startedAt() - IceDomainSequence.DIVE_HIT;
                if (d < 0) return null;
                // (owner, 2026-12-06: the dive felt weak) two frames on the strike, and again as it drives in to its full depth
                double k = d - IceDomainDraw.PIERCE_TICKS;
                if (k >= 0) {
                    if (k < 1) return new double[]{1, 0};
                    if (k < 2) return new double[]{2, 0};
                    double w = 0.5 * Math.exp(-(k - 2) / 3.0);
                    return w < 0.01 ? null : new double[]{0, w};
                }
                if (d < 1) return new double[]{2, 0};
                if (d < 2) return new double[]{1, 0};
                return new double[]{0, 0.6 * Math.exp(-(d - 2) / 2.0)};
            }
            // The slash's impact frame as the sword swings through: black on white for a tick, then white burning off.
            if (slashMine == null || world == null || GodWandConfig.CLIENT.iceMoveCameras == false) return null;
            double d = world.getGameTime() + partial - slashMine.startedAt() - IceDomainSequence.SLASH_CUT;
            if (d < 0) return null;
            // (owner, 2026-12-06: a real impact frame) two frames on the cut - black on white, then the reverse - and again on the click
            double k = d - (IceDomainSequence.SLASH_CLICK - IceDomainSequence.SLASH_CUT);
            if (k >= 0) {
                if (k < 1) return new double[]{2, 0};
                if (k < 2) return new double[]{1, 0};
                double w = 0.45 * Math.exp(-(k - 2) / 3.0);
                return w < 0.01 ? null : new double[]{0, w};
            }
            if (d < 1) return new double[]{2, 0};
            if (d < 2) return new double[]{1, 0};
            double w = 0.55 * Math.exp(-(d - 2) / 3.0);
            return w < 0.01 ? null : new double[]{0, w};
        }
        Cast c = localCastObj();
        return c == null ? null : impact(castAge(c, partial));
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
                    w / 2, h - Math.max(barH, 12) + 2, 0xA0DCE9F7);
        }
    }

    private static void renderFrostVignette(GuiGraphics g, int w, int h, float strength) {
        int border = Math.max(18, (int) (Math.min(w, h) * 0.14f * strength));
        int edgeAlpha = (int) (155 * strength);
        int edgeColor = (edgeAlpha << 24) | 0xAFCEE9;
        // Soft translucent pale-cyan frost frame around all four edges
        g.fillGradient(0, 0, w, border, edgeColor, 0x00AFCEE9);
        g.fillGradient(0, h - border, w, h, 0x00AFCEE9, edgeColor);
        int sideAlpha = (int) (110 * strength);
        g.fill(0, 0, Math.max(8, border / 2), h, (sideAlpha << 24) | 0xC4D3E4);
        g.fill(w - Math.max(8, border / 2), 0, w, h, (sideAlpha << 24) | 0xC4D3E4);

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

    private static net.minecraft.client.CloudStatus savedClouds;

    /** Vanilla clouds draw through the domain's sky: hidden while a domain is up, the player's own setting put back after. */
    private static void clouds(Minecraft client, boolean hide) {
        var opt = client.options.cloudStatus();
        if (hide && savedClouds == null) {
            savedClouds = opt.get();
            opt.set(net.minecraft.client.CloudStatus.OFF);
        } else if (!hide && savedClouds != null) {
            opt.set(savedClouds);
            savedClouds = null;
        }
    }

    public static void reset() {
        clouds(Minecraft.getInstance(), false);
        CASTS.clear();
        FROZEN.clear();
        DIVES.clear();
        SHATTERS.clear();
        world = null;
        localCast = beatCast = Long.MIN_VALUE;
        skipped = false;
        lastAge = 0;
    }
}
