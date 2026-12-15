package net.godwand.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.godwand.config.GodWandConfig;
import net.godwand.network.IceDomainPayload;
import net.godwand.skill.IceDomainSequence;
import net.godwand.skill.IceTimeDome;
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
    /** A world slash seen on this client: who cut it, when, from where and its heading. */
    public record Slash(int casterId, long startedAt, Vec3 origin, double fx, double fz) {}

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
        boolean maybeOwnable;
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
    /** Shift has been up since the cutscene started, so a press now is a new one (it skips the cutscene). */
    private static boolean shiftArmed;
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
                // (owner, 2026-12-06: too far off, the land not even drawn) in close over the root, rising as the frost runs out under it
                double turn = 0.5 - 0.4 * u;
                Vec3 dir = nod.scale(-Math.cos(turn)).add(side.scale(Math.sin(turn)));
                Vec3 pos = g.a().add(dir.scale(24.0 + 10.0 * u)).add(0, 30.0 + 14.0 * u, 0);
                return lookAt(pos, g.a().add(dir.scale(-18.0 - 20.0 * u)));
            }),
            // 8. Cut down to run with the frost: the camera ahead of the wave front, backwards, looking back at it, spikes thrusting up both sides.
            new Cut("S7 running with the frost", SHOT_STARTS[7], SHOT_STARTS[8], 1.1, 0, (g, u, t) -> {
                double lane = IceDomainSequence.laneAngle(Mth.floor(g.a().x), Mth.floor(g.a().z));
                Vec3 d = new Vec3(Math.cos(lane), 0, Math.sin(lane)), side = new Vec3(-d.z, 0, d.x);
                // (owner, 2026-12-06: too slow, too short) racing out just ahead of the front, low, looking across the lane and back at the
                // frost coming, then panning on ahead as it overtakes and runs out to the edge
                // (owner, 2026-12-06, again: "đi chậm hơn tí") a touch slower: it rides three quarters of the front's speed and pans less.
                double R = g.s().radiusBlocks(), r = Math.min(0.75 * wave(g, t) + 12.0, R * 0.55) + 0.1 * (t - SHOT_STARTS[7]), phi = -0.9 + 1.9 * ease(u);   // (owner, 2026-12-08: "xoay nhanh hơn") turning nearly twice as far
                Vec3 pos = g.a().add(d.scale(r)).add(side.scale(-6.0)).add(0, 5.0 + 3.0 * u, 0);
                Vec3 view = side.scale(Math.cos(phi)).add(d.scale(Math.sin(phi)));
                return lookAt(pos, pos.add(view.scale(30.0)).add(0, -7.0, 0));
            }),
            // 9-10. (owner, 2026-12-06: "camera đẩy về player smooth hơn không có bị dừng rồi mới tiến") one unbroken move: sideways and in
            // across the frozen land with the lily held in frame, then on in low over the ice to the caster's eyes; one curve, no stop where
            // the two shots meet.
            // (owner, 2026-12-10: "camera ngước ra xong ngước lên") inside the domain, low, drifting round and back: looking out at the far
            // wall as its panes rise out of the ground, then tilting up with the growing edge to the crown as it shuts. (owner, 2026-12-10:
            // r49's was the easier to watch; then "spread -> sáng -> đóng lồng -> đi ngang seamless") cut to on a white flash, gliding on into the pass.
            // (owner, 2026-12-10: "đi ngang liên tục từ từ, ngước lên theo đóng lồng rồi từ từ nhìn ngang rồi di chuyển tiếp rồi về player")
            // one unbroken move from the flash: trucking slowly round from near the rim, looking up with the dome as it is built, then
            // easing the look down to the lily as it carries on, and in home.
            new Cut("S8 the dome built, round the frozen land", SHOT_STARTS[8], SHOT_STARTS[10], 1.1, 0, (g, u, t) -> homePath(g, t)),
            new Cut("S10 low over the ice, home", SHOT_STARTS[10], CUTSCENE_TICKS, 1.1, 0, (g, u, t) -> homePath(g, t))
    );

    /**
     * Shots 8 and 10 as one move. The pass: an arc round the lily from near the rim, drawing in toward the caster as it trucks (owner,
     * 2026-12-06: longer, and in a little faster); then on in over the ice and into the caster's eyes. Two cubic curves joined with the same
     * velocity, run on one speed curve that keeps moving from the cut in and only slows as it arrives.
     */
    private static AtomicCinematic.Pose homePath(Rig g, double t) {
        double R = g.s().radiusBlocks();
        Vec3 lh = new Vec3(g.look().x, 0, g.look().z);
        lh = lh.lengthSqr() < 1e-6 ? g.fw() : lh.normalize();
        Vec3 side = new Vec3(-lh.z, 0, lh.x), end = lh.scale(-0.6).add(side.scale(0.45));
        double thE0 = Math.atan2(end.z, end.x);
        // (owner, 2026-12-07: "lúc thu vô thì thu vô ngay cái cột, lần nào cũng vậy") the pass ends where the way in to the caster is open
        double thE = thE0 + homeTurn(g, thE0, R, lh);
        java.util.function.DoubleFunction<Vec3> arc = k -> homeArc(g, thE, R, k);
        Vec3 a0 = arc.apply(0.0), b0 = arc.apply(1.0);
        Vec3 va = arc.apply(0.01).subtract(a0).scale(100.0), vb = b0.subtract(arc.apply(0.99)).scale(100.0);
        // (owner, 2026-12-07: "cho nó đi dài hơn 1 chút") the pass takes more of the time, the way in less
        // (owner, 2026-12-10: "sau khi ngước lên xong thì vừa ngước xuống từ từ vừa quay lại player luôn") a slow truck while the dome
        // is built (to CURTAIN_END), then straight on in home, at the same pace at the join and easing a little as it arrives
        double sb = 1.0 / 3.0, s;
        if (t < CURTAIN_END) s = sb * Mth.clamp((t - SHOT_STARTS[8]) / (double) (CURTAIN_END - SHOT_STARTS[8]), 0.0, 1.0);
        else {
            double v = Mth.clamp((t - CURTAIN_END) / (double) (CUTSCENE_TICKS - CURTAIN_END), 0.0, 1.0);
            // the home leg's ds/dt at its start matches the truck's: (1 - sb) f'(0) / home ticks = sb / truck ticks
            double k = (double) (CUTSCENE_TICKS - CURTAIN_END) / (CURTAIN_END - SHOT_STARTS[8]) * sb / (1.0 - sb);
            s = sb + (1.0 - sb) * Math.min(1.0, k * v + (3.0 - 2.0 * k) * v * v + (k - 2.0) * v * v * v);
        }
        Vec3 pos;
        if (s < sb) {
            pos = bezier(a0, a0.add(va.scale(1.0 / 3.0)), b0.subtract(vb.scale(1.0 / 3.0)), b0, s / sb);
        } else {
            Vec3 p2 = g.eye().subtract(lh.scale(7.0)).add(0, 0.5, 0);
            pos = bezier(b0, b0.add(vb.scale((1.0 - sb) / (3.0 * sb))), p2, g.eye(), (s - sb) / (1.0 - sb));
        }
        Vec3 lily = g.a().add(0, IceDomainDraw.COLUMN_HEIGHT * 0.45, 0), home = g.eye().add(g.look().scale(10.0));
        double lk = ease((s - sb) / (0.55 * (1.0 - sb)));   // on the way in the look comes down onto the caster, not up into the lily
        Vec3 target = lily.scale(1.0 - lk).add(home.scale(lk));
        // while the dome is built the look rises with its growing edge on the far side, then settles back down onto the lily
        // (owner, 2026-12-10: "cúi xuống sớm hơn") the look comes down with the light running down the dome
        double dw = 1.0 - ease((t - IceDomainDraw.BACK_START) / (double) IceDomainDraw.DOME_BACK);   // slowly, with the light running back down the dome
        if (dw > 0.0) {
            Vec3 dir = new Vec3(pos.x - g.a().x, 0, pos.z - g.a().z).normalize();
            double ph = 0.5 * Math.PI * (0.04 + 0.9 * IceDomainDraw.curtainDrop(t - 4.0));   // the look trails the edge a little
            Vec3 edge = g.a().add(dir.scale(-R * Math.cos(ph))).add(0, R * Math.sin(ph), 0);
            target = target.lerp(edge, dw);
        }
        return lookAt(pos, target);
    }

    /** The pass round the lily, {@code k} (0..1) along it, ending at angle {@code thE}. */
    private static Vec3 homeArc(Rig g, double thE, double R, double k) {
        // (owner, 2026-12-07: "đoạn cuối tự dưng nó đứng yên" - after the run with the frost the pass seemed to stand still) a wider
        // sweep round the lily, so it trucks on at the frost run's pace
        double th = thE - 0.35 * (1.0 - k), rr = R * (0.45 + 0.18 * (1.0 - k));   // (owner, 2026-12-10: slow) a short sweep while the dome is built   // (owner, 2026-12-07: slower) a shorter sweep, inside the frost front
        return g.a().add(Math.cos(th) * rr, 4.8 - 1.8 * k, Math.sin(th) * rr);
    }

    /** Per cast, the turn added to the end of the pass so the way in to the caster misses the domain's pillars of ice (blocks). */
    private static final Map<Long, Double> HOME_TURN = new HashMap<>();

    /** Picked once, at the cut to the pass: of a few turns, the nearest to none whose end of the pass and way in are clear of blocks. */
    private static double homeTurn(Rig g, double thE0, double R, Vec3 lh) {
        long key = g.s().startedAt() * 31L + g.s().casterId();
        Double have = HOME_TURN.get(key);
        if (have != null) return have;
        var mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return 0.0;   // no world (unit tests): the plain pass
        double best = 0.0;
        for (double off : new double[]{0.0, 0.35, -0.35, 0.7, -0.7, 1.05, -1.05, 1.4}) {
            double th = thE0 + off;
            Vec3 b0 = homeArc(g, th, R, 1.0), p2 = g.eye().subtract(lh.scale(7.0)).add(0, 0.5, 0);
            if (open(mc, homeArc(g, th, R, 0.75), b0) && open(mc, b0, p2) && open(mc, p2, g.eye())) { best = off; break; }
        }
        if (HOME_TURN.size() > 32) HOME_TURN.clear();
        HOME_TURN.put(key, best);
        return best;
    }

    /** No block between {@code a} and {@code b} (with a block's room round the line: two rays, a little apart). */
    private static boolean open(Minecraft mc, Vec3 a, Vec3 b) {
        for (double dy : new double[]{0.0, 1.2}) {
            var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(a.add(0, dy, 0), b.add(0, dy, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) return false;
        }
        return true;
    }

    private static Vec3 bezier(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double k) {
        double m = 1.0 - k;
        return p0.scale(m * m * m).add(p1.scale(3 * m * m * k)).add(p2.scale(3 * m * k * k)).add(p3.scale(k * k * k));
    }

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
        if (d >= 0 && d < 1) ink = 11;   // (r118 review: the inked outlines were a second style) the clean flat black-and-white
        else if (d >= 1) white = 0.7 * Math.exp(-(d - 1) / 5.0);   // burning off slowly into the flower
        double p = age - 3;
        if (p >= 0) white = Math.max(white, 0.14 * Math.exp(-p / 2.0));
        double e = age - ENERGY_DOWN;
        if (e >= 0) white = Math.max(white, 0.2 * Math.exp(-e / 2.5));
        // The second impact: the light lands at the root and the frost goes out.
        // (owner, 2026-12-10: "spread -> sáng -> chuyển cảnh sang đóng lồng") a white flash carries the cut from the frost run to the dome
        double f = age - SHOT_STARTS[8];
        if (f >= -4 && f < 0) white = Math.max(white, 0.85 * ((f + 4) / 4.0) * ((f + 4) / 4.0));
        else if (f >= 0) white = Math.max(white, 0.85 * Math.exp(-f / 4.0));
        double w = age - WAVE_START;
        if (w >= 0 && w < 2) ink = 12;   // (r118 review: no strobe) one style held for both frames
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
                c.maybeOwnable = !(caster instanceof net.minecraft.world.entity.player.Player);
                if (p.entityIds().length >= 3) {
                    c.radiusBlocks = Math.max(16, p.entityIds()[0]);
                    c.domainTicks = Math.max(100, p.entityIds()[1]);
                    c.freezeTicks = Math.max(40, p.entityIds()[2]);
                }
                CASTS.put(p.casterId(), c);
                IceAuraSounds.cast(client, "ice_domain_cast", p.casterId(), p.startedAt(), c.castSite, 6f);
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
                IceAuraSounds.cast(client, "ice_spear", p.casterId(), p.startedAt(), from, 4f);
                if (client.player != null && p.casterId() == client.player.getId() && f.length >= 4) diveReadyAt = now + f[3];
                while (DIVES.size() > 16) DIVES.remove(0);
                if (client.player != null && p.casterId() == client.player.getId() && GodWandConfig.CLIENT.iceMoveCameras) {
                    diveMine = DIVES.get(DIVES.size() - 1);
                    diveOrigin = client.player.position();
                    auraCam = false; auraWeight = 0;
                }
            }
            case IceDomainPayload.SLASH -> {
                int[] f = p.entityIds();
                if (f.length < 2) break;
                double fx = f[0] / 10000.0, fz = f[1] / 10000.0;
                Vec3 o = new Vec3(p.x(), p.y(), p.z());
                SLASHES.add(new Slash(p.casterId(), p.startedAt(), o, fx, fz));
                IceAuraSounds.cast(client, "ice_slash", p.casterId(), p.startedAt(), o, 4f);
                if (client.player != null && p.casterId() == client.player.getId() && f.length >= 3) slashReadyAt = now + f[2];
                while (SLASHES.size() > 8) SLASHES.remove(0);
                if (client.player != null && p.casterId() == client.player.getId()) {
                    slashMine = SLASHES.get(SLASHES.size() - 1);
                    // back to where the cut was made (the run carried on while the packet came) and stopped there
                    if (client.player.position().distanceToSqr(o) < 36.0) client.player.setPos(o);
                    client.player.setDeltaMovement(Vec3.ZERO);
                    slashCam = GodWandConfig.CLIENT.iceMoveCameras;
                    auraCam = false; auraWeight = 0;   // the sword takes over from the aura
                }
            }
            case IceDomainPayload.AURA -> {
                Cast c = CASTS.get(p.casterId());
                if (c == null || c.startedAt != p.startedAt()) {
                    // a move made without a domain (iceMovesWithoutDomain): the aura alone
                    c = BARE.computeIfAbsent(p.casterId(), id -> new Cast(id, p.startedAt(), new Vec3(p.x(), p.y(), p.z()), 0f));
                }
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
                IceAuraSounds.domainEnded(p.casterId());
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
        if (world == null || (c == null || c.endedAt >= 0) && !GodWandConfig.SERVER.iceMovesWithoutDomain) return null;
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

    /** The closed dome over {@code p} (its cast), or null: Ice Domain's held time on this client ({@link IceTimeDome}). */
    private static Cast domeOver(Vec3 p) {
        return domeOver(null, p);
    }

    /** Companion casters' owners stay unaffected by their follower's dome on the client as on the server. */
    private static Cast domeOver(Entity target) {
        return target == null ? null : domeOver(target, target.position());
    }

    private static Cast domeOver(Entity target, Vec3 p) {
        if (world == null || CASTS.isEmpty() || IceTimeDome.scale() >= 1.0) return null;
        long now = world.getGameTime();
        for (Cast c : CASTS.values()) {
            if (c.endedAt >= 0 || now < IceTimeDome.closedAt(c.startedAt)) continue;
            if (c.maybeOwnable && target != null && world.getEntity(c.casterId) instanceof net.minecraft.world.entity.OwnableEntity own
                    && own.getOwner() == target) continue;
            if (IceTimeDome.inside(c.castSite, c.radiusBlocks, p)) return c;
        }
        return null;
    }

    /** Whether {@code e} is held in a dome's slowed or stopped time on this client (drawn shivering and tinted ice blue). */
    public static boolean chilled(Entity e) {
        return !IceTimeDome.exempt(e) && domeOver(e) != null;
    }

    public static boolean timeHeld(Entity e) {
        if (IceTimeDome.exempt(e)) return false;
        Cast c = domeOver(e);
        return c != null && !IceTimeDome.due(IceTimeDome.closedAt(c.startedAt), world.getGameTime(), IceTimeDome.scale());
    }

    public static boolean timeHeldAt(Vec3 p) {
        Cast c = domeOver(p);
        return c != null && !IceTimeDome.due(IceTimeDome.closedAt(c.startedAt), world.getGameTime(), IceTimeDome.scale());
    }

    private static long heldParticleTick = Long.MIN_VALUE;
    private static int heldParticleCount, heldParticlePrune;
    private static final int MAX_HELD_PARTICLES = 600, MAX_HELD_PARTICLES_LITE = 200;

    /** 0 = tick normally, 1 = hold frozen, 2 = prune oldest excess held particle to prevent time-stop buildup lag. */
    public static int holdOrPruneParticle(Vec3 p) {
        if (!timeHeldAt(p)) return 0;
        long now = world == null ? 0L : world.getGameTime();
        if (now != heldParticleTick) {
            int cap = GodWandConfig.CLIENT.liteVfx ? MAX_HELD_PARTICLES_LITE : MAX_HELD_PARTICLES;
            heldParticlePrune = Math.max(0, heldParticleCount - cap);
            heldParticleCount = 0;
            heldParticleTick = now;
        }
        if (heldParticlePrune > 0) {
            heldParticlePrune--;
            return 2;
        }
        heldParticleCount++;
        return 1;
    }

    /** The speed of time where {@code e} is on this client: the dome's once it has shut over it, else 1. */
    public static double timeFactor(Entity e) {
        return domeOver(e) != null ? IceTimeDome.scale() : 1.0;
    }

    /** The rain's own clock (owner, 2026-12-10: "bên trong mưa có chậm lại không? time stop thì bên trong không dính mưa cũng ổn"):
     *  vanilla's ticks outside a dome; under one it runs at the dome's speed (held still at 0, and then not drawn at all). */
    private static double rainTicks, rainSpeed = 1.0;
    private static int rainVanilla = Integer.MIN_VALUE;

    /** Once per frame, as the rain is drawn: the clock to scroll it by, given vanilla's tick count. */
    public static double rainClock(int vanillaTicks, float partial, Vec3 camera) {
        double speed = world != null && domeOver(camera) != null ? IceTimeDome.scale() : 1.0;
        if (speed >= 1.0) {
            rainVanilla = Integer.MIN_VALUE;
            return (double) vanillaTicks + partial;
        }
        int delta = vanillaTicks - rainVanilla;
        if (rainVanilla == Integer.MIN_VALUE || delta < 0 || delta >= 40) {
            rainTicks = vanillaTicks;
        } else {
            rainTicks += delta * rainSpeed;
        }
        rainVanilla = vanillaTicks;
        rainSpeed = speed;
        return rainTicks + partial * rainSpeed;
    }

    /** No rain under a dome whose time is stopped. */
    public static boolean rainHeld(Vec3 camera) {
        return world != null && IceTimeDome.scale() <= 0.0 && domeOver(camera) != null;
    }

    public static float timePartial(Entity e, float partial) {
        if (IceTimeDome.exempt(e)) return partial;
        Cast c = domeOver(e);
        return c == null ? partial : IceTimeDome.partial(IceTimeDome.closedAt(c.startedAt), world.getGameTime(), partial, IceTimeDome.scale());
    }

    /** Client animation/pose state for {@link net.godwand.api.client.GodWandClientApi}. */
    public static net.godwand.api.client.GodWandClientApi.EntityCastState entityCastState(int entityId, float partialTick, boolean isLocal) {
        if (world == null) return null;
        Slash latestSlash = null;
        for (Slash s : SLASHES) {
            if (s.casterId() == entityId && (latestSlash == null || s.startedAt() > latestSlash.startedAt())) latestSlash = s;
        }
        if (latestSlash != null) {
            double age = steadyAge(latestSlash.startedAt(), partialTick);
            if (age >= 0.0 && age < SLASH_END) {
                int phase = age < SLASH_CUT ? 0 : (age < SLASH_CLICK ? 1 : 2);
                return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                        net.godwand.api.GodWandSkill.ICE_DOMAIN,
                        net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_SLASH,
                        phase, (float) age, true, isLocal && slashCam && slashWeight > 0.01);
            }
        }
        Dive latestDive = null;
        for (Dive d : DIVES) {
            if (d.casterId() == entityId && (latestDive == null || d.startedAt() > latestDive.startedAt())) latestDive = d;
        }
        if (latestDive != null) {
            double age = steadyAge(latestDive.startedAt(), partialTick);
            if (age >= 0.0 && age < DIVE_END) {
                int phase = age < DIVE_FORM ? 0 : (age < DIVE_HIT ? 1 : 2);
                return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                        net.godwand.api.GodWandSkill.ICE_DOMAIN,
                        net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_DIVE,
                        phase, (float) age, true, isLocal && diveMine != null && diveWeight > 0.01);
            }
        }
        Cast c = CASTS.get(entityId);
        Cast auraCast = (c != null && c.endedAt < 0 && c.auraSince >= 0 && c.auraEnd < 0) ? c : BARE.get(entityId);
        if (auraCast != null && auraCast.auraSince >= 0 && auraCast.auraEnd < 0) {
            double age = Math.max(0.0, steadyAge(auraCast.auraSince, partialTick));
            int phase = age < AURA_CHARGE ? 0 : 1;
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.ICE_DOMAIN,
                    net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_AURA,
                    phase, (float) age, true, isLocal && auraCam && auraWeight > 0.01);
        }
        if (c != null && c.endedAt < 0) {
            double age = castAge(c, partialTick);
            if (age >= 0.0 && age < CUTSCENE_TICKS) {
                return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                        net.godwand.api.GodWandSkill.ICE_DOMAIN,
                        net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_CAST,
                        IceDomainSequence.shot(age), (float) age, true, isLocal && active());
            }
        }
        return null;
    }

    /** True while {@code entityId} is drawing/sheathing the temporary Ice Slash katana so addons can hide held wands. */
    public static boolean isHoldingIceSword(int entityId) {
        if (world == null) return false;
        Slash latest = null;
        for (Slash s : SLASHES) {
            if (s.casterId() == entityId && (latest == null || s.startedAt() > latest.startedAt())) latest = s;
        }
        if (latest == null) return false;
        double age = steadyAge(latest.startedAt(), 0f);
        return age >= 0.0 && age < SLASH_END && IceSlashPose.rig(age).solid() > 0.2;
    }

    static List<Dive> dives() { return DIVES; }

    static List<Slash> slashes() { return SLASHES; }

    /** Whether {@code id} is casting Ice Domain now (in their domain, or diving or slashing): lit full, eyes aglow (owner, 2026-12-08). */
    public static boolean lit(int id) {
        if (CASTS.containsKey(id)) return true;
        for (Dive d : DIVES) if (d.casterId() == id) return true;
        for (Slash s : SLASHES) if (s.casterId() == id) return true;
        return false;
    }

    /** Everyone {@link #lit} now. */
    /** Auras held without a domain, by caster (the moves without a domain, iceMovesWithoutDomain). */
    private static final java.util.Map<Integer, Cast> BARE = new java.util.HashMap<>();

    /** Casters with an aura held (or dying away) and no domain of their own drawing it. */
    static List<Integer> bareAuras(double now) {
        if (BARE.isEmpty()) return List.of();
        BARE.values().removeIf(c -> c.auraSince < 0 || c.auraEnd >= 0 && now - c.auraEnd > 30);
        List<Integer> out = new ArrayList<>();
        for (var e : BARE.entrySet()) if (!CASTS.containsKey(e.getKey())) out.add(e.getKey());
        return out;
    }

    static {
        net.godwand.item.GodWandItem.clientIceAura = IceDomainCinematic::ownDomainLive;
    }

    /** {ticks held, ticks since let go (-1 while held)} of a caster's frost aura at {@code now}, or null when there is none to draw. */
    static double[] aura(int casterId, double now) {
        Cast c = CASTS.get(casterId);
        if (c == null || c.auraSince < 0) c = BARE.get(casterId);
        if (c == null || c.auraSince < 0 || c.endedAt >= 0) return null;
        double off = c.auraEnd < 0 ? -1.0 : now - c.auraEnd;
        return off > 24.0 ? null : new double[]{now - c.auraSince, off};
    }

    /** The local player's own domain is up and its cutscene over, or the moves work without one: right click holds the aura. */
    public static boolean ownDomainLive() {
        if (GodWandConfig.SERVER.iceMovesWithoutDomain) return true;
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
    static void shatterAt(Vec3 pos, double now) {
        SHATTERS.addLast(new ShatterBurst(pos, (long) now));
        while (SHATTERS.size() > 64) SHATTERS.removeFirst();
    }
    static void forgetFrozen(int id) { FROZEN.remove(id); }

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
        return world == null || c == null ? -1.0 : steadyAge(c.startedAt, partial);
    }

    // (checklist 5, anti-rewind; owner, 2026-12-09: the slash camera "không mượt") the server's time packets after a slow tick pull
    // getGameTime() back, and every shot driven off it jumped back with them. Each moment (keyed by when it started) gets a clock that
    // runs on the client's own ticks and only ever moves forward.
    private static long clientTicks;
    private static final Map<Long, Double> CLOCK_OFFSET = new HashMap<>();

    /** Ticks since {@code startedAt} (server time) at {@code partial}, never going back. */
    static double steadyAge(long startedAt, float partial) {
        if (world == null) return -1.0;
        double local = clientTicks + partial, off = world.getGameTime() + partial - local;
        Double prev = CLOCK_OFFSET.get(startedAt);
        if (prev != null) off = Math.max(prev, off);
        else if (CLOCK_OFFSET.size() > 64) CLOCK_OFFSET.clear();
        CLOCK_OFFSET.put(startedAt, off);
        return local + off - startedAt;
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
        // (owner, 2026-12-10: slashing on the run, the shot stayed where the cut began while the caster ran on) held where they cut until
        // the slash shot hands back
        if (slashMine != null && slashWeight > 0.0) return true;
        if (CASTS.isEmpty() && FROZEN.isEmpty()) return false;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || !client.player.isAlive() || client.player.isSpectator()) return false;
        if (isLocalPlayerFrozen()) return true;
        Cast c = localCastObj();
        if (c == null || c.endedAt >= 0) return false;
        double age = castAge(c, 0f);
        // (owner, 2026-12-06: "esc để thoát cutscene và di chuyển bình thường") skipped, the caster walks; the server lets go once they move
        return age >= 0.0 && age < CUTSCENE_TICKS && !(skipped && localCast == c.startedAt);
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
        if (!GodWandConfig.CLIENT.cameraFov) return current;
        if (!active()) {
            Minecraft client = Minecraft.getInstance();
            Slash sl = slashMine;
            if (sl != null && slashCam && world != null && client.player != null && !menuOpen(client)) {
                double t = slashCamT(steadyAge(sl.startedAt(), delta));
                double w = ease(slashShotWeight(t));
                if (w > 0.001) return Mth.clamp(current * Mth.lerp(w, 1.0, slashLens(t)), 30.0, 120.0);
            }
            return current;
        }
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

    /** How hard a dive shakes this client's view, 0..1: full for the caster's own, by distance (out to 140) for anyone else. */
    private static double diveShake(Minecraft client, Dive d) {
        double byDist = Math.max(0.0, 1.0 - client.player.position().distanceTo(d.target()) / 140.0);
        return d.casterId() == client.player.getId() ? Math.max(0.9, byDist) : byDist;
    }

    public static void tick(Minecraft client) {
        clientTicks++;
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
                // (owner, 2026-12-08: "spear đâm xuống không thấy có tí shake nào") it lands up to DIVE_REACH away, where the old 90-block
                // fall-off left almost nothing: the caster always feels their own blow; others by distance, out to 140
                double k = diveShake(client, d);
                if (k > 0) GodWandCinematicEngine.addTrauma((float) k, 22);
                if (d == diveMine) GodWandCinematicEngine.setFovPunch(0.86f, 3);   // (after r117) a punch in on the blow, eased back
                ImpactDebrisRenderer.groundWave(d.target(), 40, 0xBFE8FF);   // the ground heaves and stones fly as it drives in
            }
            // (owner, 2026-12-06) a second blow as it drives in to its full depth and breaks
            long deep = d.startedAt() + IceDomainSequence.DIVE_HIT + (long) IceDomainDraw.PIERCE_TICKS;
            if (deep > lastDiveCheck && deep <= now) {
                double k = diveShake(client, d);
                if (k > 0) GodWandCinematicEngine.addTrauma((float) (0.75 * k), 16);
                ImpactDebrisRenderer.groundWave(d.target(), 30, 0xFFFFFF);
            }
            double da = now - d.startedAt(), near = diveShake(client, d);
            // the rumble of the dive building to the strike (owner, 2026-12-05: shake), harder the nearer it comes
            if (near > 0 && da >= IceDomainSequence.DIVE_FORM && da < IceDomainSequence.DIVE_HIT && (long) da % 2 == 0) {
                double u = (da - IceDomainSequence.DIVE_FORM) / (IceDomainSequence.DIVE_HIT - IceDomainSequence.DIVE_FORM);
                GodWandCinematicEngine.addTrauma((float) ((0.06 + 0.4 * u * u) * near), 4);
            }
            if (near > 0 && da > IceDomainSequence.DIVE_HIT + 2 && da < IceDomainSequence.DIVE_HIT + 40 && (long) da % 3 == 0)
                GodWandCinematicEngine.holdTrauma((float) (0.35 * (1.0 - (da - IceDomainSequence.DIVE_HIT) / 40.0) * near));   // a floor, so it never cuts the blow short
        }
        lastDiveCheck = now;
        DIVES.removeIf(d -> now - d.startedAt() > IceDomainSequence.DIVE_END + 5);
        if (diveMine != null && !DIVES.contains(diveMine)) diveMine = null;
        // The slash: a jolt as the sword swings through, then the cut shakes whoever it runs past.
        for (Slash sl : SLASHES) {
            double t = now - sl.startedAt();
            double away = client.player.position().distanceTo(sl.origin());
            if (t == IceDomainSequence.SLASH_CUT) {
                // (owner, 2026-12-08: iai) the cut is silent: a flinch, nothing more
                if (away < 40) GodWandCinematicEngine.addTrauma(0.2f, 5);
            }
            // the click home: the second blow, the whole cut shaking
            if (t == IceDomainSequence.SLASH_CLICK) {
                if (away < 170) GodWandCinematicEngine.addTrauma((float) (0.9 * (1.0 - away / 170.0)), 18);
                if (sl == slashMine) GodWandCinematicEngine.setFovPunch(0.86f, 1);   // crisp 1-tick punch on the click
                ImpactDebrisRenderer.groundWave(sl.origin(), 30, 0xFFFFFF);
            }
            // (owner, 2026-12-08) the world torn open along the line after the cut's impact frames: the big blow
            if (t == IceDomainSequence.SLASH_CUT + Math.round(IceDomainDraw.RIFT_TEAR)) {
                if (away < 170) GodWandCinematicEngine.addTrauma((float) (1.0 * (1.0 - away / 170.0)), 10);
                if (sl == slashMine) GodWandCinematicEngine.setFovPunch(0.84f, 1);
                ImpactDebrisRenderer.groundWave(sl.origin(), 34, 0xE8F4FF);
            }
            // the rift bursting
            if (t == IceDomainSequence.SLASH_CLICK + Math.round(IceDomainDraw.RIFT_BURST) && away < 170)
                GodWandCinematicEngine.addTrauma((float) (0.75 * (1.0 - away / 170.0)), 14);
            // each cut after the click jolts as it is slashed, the last hardest
            for (int i = 0; i < IceDomainDraw.AFTER_CUTS; i++) {
                if (t != IceDomainSequence.SLASH_CLICK + Math.round(IceDomainDraw.afterCutStart(i))) continue;
                boolean last = i == IceDomainDraw.AFTER_CUTS - 1;
                if (away < (last ? 120 : 60)) GodWandCinematicEngine.addTrauma(last ? 0.6f : 0.12f, last ? 14 : 4);
            }
            // (owner, 2026-12-06: the world cut, hurting the world far off) after the click the ground across the cut heaves, ring after
            // ring running out to its far edge, stones flung up all along it
            for (int ring = 0; ring < SLASH_FAR.length; ring++) {
                double R = SLASH_FAR[ring];
                if (t != IceDomainSequence.SLASH_CLICK + Math.round(IceDomainDraw.RIFT_BURST) + 1 + Math.round(3.0 * R / IceDomainSequence.SLASH_LENGTH * 4.0)) continue;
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
        // (owner, 2026-12-10: "hơi im ắng quá") a quiet ambience while under a live domain, once its cutscene has played
        boolean under = false;
        for (Cast c : CASTS.values())
            if (c.endedAt < 0 && now - c.startedAt >= IceDomainSequence.CUTSCENE_TICKS - 20
                    && IceTimeDome.inside(c.castSite, c.radiusBlocks, client.player.position())) under = true;
        IceAuraSounds.ambience(client, under);
        // The aura's pressure (owner, 2026-12-05): each surge thumps out over the ground and shakes whoever is near.
        for (Cast c : BARE.values()) {   // an aura without a domain sounds the same
            long held = now - c.auraSince;
            Entity e = c.auraSince < 0 || c.auraEnd >= 0 || held <= 0 || CASTS.containsKey(c.casterId) ? null : world.getEntity(c.casterId);
            if (e != null) IceAuraSounds.held(client, e, held);
        }
        for (Cast c : CASTS.values()) {
            long held = now - c.auraSince;
            if (c.auraSince < 0 || c.auraEnd >= 0 || c.endedAt >= 0 || held <= 0) continue;
            Entity ae = world.getEntity(c.casterId);
            if (ae != null) IceAuraSounds.held(client, ae, held);
            if (held != IceDomainSequence.AURA_CHARGE && held % IceDomainSequence.AURA_PULSE != 0) continue;   // the release, then each surge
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
            if (lastAge < WAVE_START && age >= WAVE_START) GodWandCinematicEngine.addTrauma(1.0f, 24);
            if (lastAge < ENERGY_DOWN && age >= ENERGY_DOWN) GodWandCinematicEngine.addTrauma(0.5f, 14);
            // Phase one is elegant (owner, 2026-12-04): only a faint tremor as the stem grows.
            if (age >= COLUMN_START && age < STEM_UP && (int) age % 4 == 0)
                GodWandCinematicEngine.addTrauma((float) (0.02 + 0.04 * (age - COLUMN_START) / (STEM_UP - COLUMN_START)), 6);
            // The spread hammers on (owner, 2026-12-04: faster, relentless): a jolt every other tick, the shock rings harder still.
            // (owner, 2026-12-07: "spread thêm tí shake để impact hơn") harder throughout
            // (owner, after r113: "đoạn shake bị lẹm qua đoạn lướt ngang") all of it stays in the spread's own shots: its last blow lands
            // ten ticks before the cut to the pass, and at the cut whatever is left dies in a few ticks
            int calm = IceDomainSequence.SHOT_STARTS[8];
            if (age >= WAVE_START && age < Math.min(WAVE_END, calm - 10) && (int) age % 2 == 0) GodWandCinematicEngine.addTrauma(0.2f, 6);
            for (double sh : IceDomainDraw.SHOCKS) if (sh > 0 && lastAge < WAVE_START + sh && age >= WAVE_START + sh) GodWandCinematicEngine.addTrauma(0.6f, 12);
            if (lastAge < calm - 10 && age >= calm - 10) GodWandCinematicEngine.addTrauma(0.5f, 9);
            if (lastAge < calm && age >= calm) GodWandCinematicEngine.addTrauma(0.0f, 3);
            if (age >= WAVE_START && lastAge <= WAVE_END && age < calm) {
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
            // (owner, 2026-12-06) Shift leaves the cutscene too - a fresh press: the cast itself is sneak + right click, still held as it starts.
            boolean shift = client.options.keyShift.isDown();
            if (age < CUTSCENE_TICKS && !menuOpen(client)) {
                if (!shift) shiftArmed = true;
                else if (shiftArmed && age > 10) skipped = true;
            } else shiftArmed = false;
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

    // (owner, 2026-12-06: the camera kept being pulled in or switched round by blocks) every move's shot goes straight through them
    private static final double auraOff = 0.55, auraReach = 1.0;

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
        }
        if (held && auraCam && Math.hypot(client.player.getX() - auraFrom.x, client.player.getZ() - auraFrom.z) > 0.3) auraCam = false;   // walking, not falling or jumping
        double dt = auraClock < 0 ? 0 : Mth.clamp(now - auraClock, 0.0, 6.0);   // a long frame still moves it on; a pause does not jump it
        auraClock = now;
        auraWeight = auraBlend(auraWeight, held && auraCam && !menuOpen(client), dt);
        if (auraWeight <= 0.0 || c.auraSince < 0) return null;
        Vec3 feet = client.player.getPosition(delta);
        AtomicCinematic.Pose shot = auraShot(feet, auraYaw, now - c.auraSince, auraOff, auraReach);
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

    /** Dynamic FOV multiplier through the world slash's beats: balanced telephoto draw into panoramic horizon cut. */
    static double slashLens(double t) {
        double cut = IceDomainSequence.SLASH_CUT, ck = IceDomainSequence.SLASH_CLICK;
        if (t < 10.0) return 1.0 - 0.12 * ease(t / 10.0);
        if (t < cut) return 0.88 - 0.06 * ease((t - 10.0) / (cut - 10.0));
        if (t < ck) return 1.12 + 0.08 * ease((t - cut) / (ck - cut));
        if (t < ck + 12.0) return 1.20;
        return 1.20 - 0.20 * ease((t - (ck + 12.0)) / 28.0);
    }

    /**
     * The slash shot {@code t} ticks in, for a cut from {@code o} heading {@code fw} (unit, flat), from {@code sideSign} of the caster
     * (+1 their right), its distances scaled by {@code reach}.
     */
    /** (owner, 2026-12-09: "thêm 1 cái hit stop", the mark tried with it dropped: "bỏ chữ đi") the slash's hit-stop: on the click the shot
     *  all but stops for HIT_STOP ticks under a held impact frame, then runs on. */
    static final double HIT_STOP = 4.0;

    /** The slash shot's own clock for {@code raw} ticks since the slash: stalled through the hit-stop. */
    static double slashCamT(double raw) {
        double ck = IceDomainSequence.SLASH_CLICK;
        if (raw < ck) return raw;
        if (raw < ck + HIT_STOP) return ck + 0.06 * (raw - ck);
        return raw - 0.94 * HIT_STOP;
    }

    static AtomicCinematic.Pose slashShot(Vec3 o, Vec3 fw, double t, double sideSign, double reach) {
        Vec3 side = new Vec3(-fw.z, 0, fw.x).scale(sideSign);
        double cut = IceDomainSequence.SLASH_CUT;
        if (t < cut) {
            // (owner, 2026-12-09: the slash's camera "không mượt lắm") one move, not two eased legs that met at a dead stop at tick 10: a low
            // orbit round the sheath, through the old tick-10 mark, pushing in to the hilt and face, still moving as it cuts to the swing.
            double u0 = t / cut, u = 0.3 * u0 + 0.7 * ease(u0);
            double f = bez(2.35, 1.80, 1.55, u), sd = bez(-0.95, 0.90, 0.62, u), y = bez(0.68, 0.88, 0.96, u);
            Vec3 pos = o.add(fw.scale(f * reach)).add(side.scale(sd * reach)).add(0, y, 0);
            return lookAt(pos, o.add(fw.scale(bez(0.32, 0.30, 0.30, u))).add(0, bez(0.96, 1.06, 1.14, u), 0));
        }
        double ck = IceDomainSequence.SLASH_CLICK;
        // Continuous wide crane-orbit through the sheathing (no post-cut stall), kicking into click recoil.
        double span = ck - cut, k = t - cut;
        double u = Mth.clamp(k / span, 0.0, 1.0);
        double e = k < span
                ? 0.22 * (1.0 - Math.exp(-Math.max(0.0, k) / 2.2)) + 0.78 * (0.45 * u + 0.55 * u * u)
                : 1.0 + 0.34 * (1.0 - Math.exp(-(k - span) / 4.0)) + 0.016 * (k - span);
        Vec3 pos = o.subtract(fw.scale((3.6 + 5.2 * e) * reach)).add(side.scale((1.4 + 7.2 * e) * reach)).add(0, 1.15 + 3.8 * e, 0);
        double hc = Mth.clamp((t - ck - 12.0) / 24.0, 0.0, 1.0), home = hc * hc * (3.0 - 2.0 * hc);
        pos = pos.lerp(o.add(0, 1.62, 0), home);
        Vec3 look = o.add(fw.scale(26.0 + 14.0 * e)).add(side.scale(-0.6 * e)).add(0, 3.6 + 0.9 * e, 0)
                .lerp(o.add(fw.scale(22.0)).add(0, 1.62, 0), home);
        return lookAt(pos, look);
    }

    /** A smooth curve from {@code a} to {@code c} passing through {@code b} half way. */
    private static double bez(double a, double b, double c, double u) {
        double m = 2.0 * b - 0.5 * (a + c);
        return (1 - u) * (1 - u) * a + 2 * u * (1 - u) * m + u * u * c;
    }

    static Slash localSlash() { return slashMine; }
    static Dive localDive() { return diveMine; }

    /** How much of the slash shot shows {@code t} ticks in: in over 3 ticks, held, back to the player's view over the last 8. */
    static double slashShotWeight(double t) {
        double end = IceDomainSequence.SLASH_CLICK + 40.0;   // through the burst and the cuts after it
        return Mth.clamp(Math.min(t / 3.0, (end - t) / 16.0), 0.0, 1.0);   // (r128 review: it landed dead) eased home over sixteen
    }

    private static AtomicCinematic.Pose slashCamera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        Minecraft client = Minecraft.getInstance();
        Slash sl = slashMine;
        if (sl == null || !slashCam || world == null || client.player == null || menuOpen(client)) { slashWeight = 0; return null; }
        double t = slashCamT(steadyAge(sl.startedAt(), delta));
        slashWeight = slashShotWeight(t);
        if (slashWeight <= 0.0) return null;
        AtomicCinematic.Pose shot = slashShot(sl.origin(), new Vec3(sl.fx(), 0, sl.fz()), t, 1.0, 1.0);
        double w = ease(slashWeight);
        // (r120 review: handing back, the camera slid through the caster's body) it arcs up over the head on the way home
        double lift = t > IceDomainSequence.SLASH_CLICK ? 1.6 * Math.sin(Math.PI * w) : 0.0;
        return new AtomicCinematic.Pose(vanilla.lerp(shot.position(), w).add(0, lift, 0),
                Mth.rotLerp((float) w, vanillaYaw, shot.yaw()), Mth.lerp((float) w, vanillaPitch, shot.pitch()));
    }

    // ---- The dragon dive's shot (owner, 2026-12-05: the dive looked cheap; in the player's own view the dragon was mostly out of frame):
    // over the caster's shoulder, raised, the dragon forming in the sky and plunging onto the target in frame; an impact frame on the strike,
    // then thrown back and up as the frost bursts out, easing into a drift; then control returns.
    private static Dive diveMine;
    private static Vec3 diveOrigin = Vec3.ZERO;
    private static double diveWeight;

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
        // (r118 review: no hold on the formed spear, a flat side-on fall) a slow push in on the sigil while it forms and holds, then the
        // camera sinks low and swings to a three-quarter view as the spear falls past it
        double form = IceDomainSequence.DIVE_FORM;
        // (r120 review: the push-in did not register) a real dolly toward the sigil, a fifth of the way there
        Vec3 formEnd = base.lerp(from, 0.2);
        if (t < form) {
            double u = t / form;
            Vec3 pos = base.lerp(formEnd, u * (0.6 + 0.4 * u));
            Vec3 head = from, low = target.lerp(o, 0.3).add(0, 2.0, 0);
            return lookAt(pos, head.scale(0.65).add(low.scale(0.35)));
        }
        Vec3 fallEnd = base.add(aim.scale(1.5)).add(0, 0.6, 0).add(aim.scale(3.0 + 0.06 * dist)).subtract(side.scale(9.0 * reach)).add(0, -1.0, 0);   // (r124 review) swung well aside, clear of the spikes in front   // (r123 review: the spikes in front covered the spear) not so low
        if (t < hit) {
            double u = (t - form) / (hit - form), s = IceDomainDraw.diveS(t);
            Vec3 pos = formEnd.lerp(fallEnd, u * u * (3.0 - 2.0 * u) * 0.85 + 0.15 * u);
            // (owner, 2026-12-07: the meteor in place of the long dragon, whose body always crossed the frame) the camera looks up toward
            // the meteor falling out of the storm and follows it down onto the target
            Vec3 head = from.add(target.subtract(from).scale(Math.min(1.0, s))), low = target.lerp(o, 0.3).add(0, 2.0, 0);
            double m = 0.35 + 0.65 * s * s;   // (r102: the spear stayed above the frame) the look leans up to it early on   // (r97: looking straight up put the meteor behind the lily's heart) half way up the drop
            return lookAt(pos, head.scale(1.0 - m).add(low.scale(m)));
        }
        double k = t - hit, e = 1.0 - Math.exp(-k / 4.0);
        // (r118 review: the shot ended standing still) thrown back and up, and still travelling when it hands back to the player
        Vec3 pos = fallEnd.subtract(aim.scale((6.0 * e + 0.25 * k) * reach)).add(0, 4.0 * e + 0.15 * k, 0);
        return lookAt(pos, target.add(0, 1.5 + 2.0 * e, 0));
    }

    /** How much of the dive shot shows {@code t} ticks in: in over 4 ticks, held, back to the player's view over the last 8. */
    static double diveShotWeight(double t) {
        double end = IceDomainSequence.DIVE_HIT + 26.0;
        return Mth.clamp(Math.min(t / 4.0, (end - t) / 12.0), 0.0, 1.0);
    }

    private static AtomicCinematic.Pose diveCamera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        Minecraft client = Minecraft.getInstance();
        Dive d = diveMine;
        if (d == null || world == null || client.player == null || menuOpen(client)) { diveWeight = 0; return null; }
        double t = steadyAge(d.startedAt(), delta);
        diveWeight = diveShotWeight(t);
        if (diveWeight <= 0.0) return null;
        AtomicCinematic.Pose shot = diveShot(diveOrigin, d.from(), d.target(), t, 1.0, 1.0);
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
        // (owner, 2026-12-06: the camera jumped up a few blocks on the way back to the player) it passes through blocks: no lift over the
        // heightmap (that also counted the domain's own ice spikes).
        return pose;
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
                double d = steadyAge(diveMine.startedAt(), partial) - IceDomainSequence.DIVE_HIT;
                if (d < 0) return null;
                // (owner, 2026-12-06: the dive felt weak) two frames on the strike, and again as it drives in to its full depth
                double k = d - IceDomainDraw.PIERCE_TICKS;
                if (k >= 0) {
                    if (k < 2) return new double[]{11, 0};   // (r118 review: the alternation strobed) the drive-in held white for two frames
                    double w = 0.5 * Math.exp(-(k - 2) / 3.0);
                    return w < 0.01 ? null : new double[]{0, w};
                }
                if (d < 2) return new double[]{12, 0};   // the strike held black for two
                return new double[]{0, 0.6 * Math.exp(-(d - 2) / 2.0)};
            }
            // The slash's impact frame as the sword swings through: black on white for a tick, then white burning off.
            if (slashMine == null || world == null || GodWandConfig.CLIENT.iceMoveCameras == false) return null;
            double d = steadyAge(slashMine.startedAt(), partial) - IceDomainSequence.SLASH_CUT;
            if (d < 0) return null;
            double k = d - (IceDomainSequence.SLASH_CLICK - IceDomainSequence.SLASH_CUT);
            if (k >= 0) {
                if (k < HIT_STOP) return new double[]{9, 0};
                double w = 0.26 * Math.exp(-(k - HIT_STOP) / 2.2);
                return w < 0.01 ? null : new double[]{0, w};
            }
            if (d < 1.0) return new double[]{9, 0};
            double w = 0.28 * Math.exp(-(d - 1.0) / 1.8);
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

        // 2. Cutscene letterbox bars + skip hint (and subtle cinema bars during World Slash)
        if (!active()) {
            if (slashCam && slashWeight > 0.01) {
                int barH = (int) Math.round(h * 0.072 * ease(slashWeight));
                if (barH > 0) {
                    g.fill(0, 0, w, barH, 0xFF000000);
                    g.fill(0, h - barH, w, h, 0xFF000000);
                }
            }
            return;
        }
        Cast c = localCastObj();
        if (c == null) return;
        double age = castAge(c, partial);
        int barH = (int) Math.round(h * bars(age));
        if (barH > 0) {
            g.fill(0, 0, w, barH, 0xFF000000);
            g.fill(0, h - barH, w, h, 0xFF000000);
        }
        // (owner, 2026-12-09: like the other skills) the hint shows at the start, then goes after about three seconds
        if (age > 12 && age < 72) {
            int alpha = (int) Math.round(0xA0 * Math.min(1.0, (age - 12) / 6.0) * Math.min(1.0, (72 - age) / 12.0));
            if (alpha > 4) g.drawCenteredString(client.font, Component.translatable("gui.godwand.atomic_skip"),
                    w / 2, h - Math.max(barH, 12) + 2, alpha << 24 | 0xDCE9F7);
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
        rainVanilla = Integer.MIN_VALUE;
        CLOCK_OFFSET.clear();
        clouds(Minecraft.getInstance(), false);
        CASTS.clear();
        IceAuraSounds.reset();
        BARE.clear();
        FROZEN.clear();
        DIVES.clear();
        SLASHES.clear();
        SHATTERS.clear();
        world = null;
        // (owner, 2026-12-10: "đổi world thì nó ghi 2400s") the ready times are game times of the world left behind
        diveReadyAt = slashReadyAt = auraReadyAt = 0L;
        localCast = beatCast = Long.MIN_VALUE;
        skipped = false;
        lastAge = 0;
        heldParticleTick = Long.MIN_VALUE;
        heldParticleCount = heldParticlePrune = 0;
    }

    /** Also mask third-party clouds for exactly the lifetime of the vanilla cloud override. */
    public static boolean hidesClouds() {
        return savedClouds != null;
    }
}
