package net.godwand.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.godwand.client.SwordRainRenderer.Frame;
import net.godwand.config.GodWandConfig;
import net.godwand.network.SwordRainCancelPayload;
import net.godwand.platform.Services;
import net.godwand.skill.SwordRainSequence.Phase;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static net.godwand.skill.SwordRainSequence.*;

/** Directed camera, input locks, sneak/ESC handling, the WAIT hint and the 開天 impact frame of Sword Rain (storyboard v1). */
public final class SwordRainCinematic {
    private SwordRainCinematic() {}

    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int WAIT = Phase.WAIT.ordinal(), ATTACKING = Phase.ATTACK.ordinal();
    /** Attack ticks during which 開天 is stamped on the screen: the blade is about to land. */
    static final int KAITIAN_FROM = 322, KAITIAN_TO = 328;  // gone before the blade lands (owner, 2026-11-27: it hid the blow)
    static final ResourceLocation KAITIAN = ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/kaitian.png");
    static final int KAITIAN_W = 512, KAITIAN_H = 256;
    /** Ticks after it lands that the stamp leaves the screen for a card in the world behind 開天 (see SwordRainRenderer.kaitianCard). */
    static final int KAITIAN_SETTLED = 3;
    private static long cast = Long.MIN_VALUE, cancelSent = Long.MIN_VALUE, beatCast = Long.MIN_VALUE;
    private static boolean skipped, sneakHeld;
    private static double lastAge, lastCmd;

    // ---- shots ----

    /** The caster's frame of reference: anchor, forward and right along their yaw, where they hover now, where 開天 lands, the ground. */
    record Rig(Frame f, Vec3 a, Vec3 fw, Vec3 r, Vec3 c, Vec3 p, SwordRainDraw.Ground ground) {
        static Rig of(Frame f, SwordRainDraw.Ground ground) {
            double y = Math.toRadians(f.yaw());
            Vec3 fw = new Vec3(-Math.sin(y), 0, Math.cos(y)), r = new Vec3(-fw.z, 0, fw.x);
            return new Rig(f, f.anchor(), fw, r, SwordRainDraw.caster(f), f.finisher() == null ? f.anchor() : f.finisher(), ground);
        }
        Vec3 rel(Vec3 o, double ahead, double right, double up) { return o.add(fw.scale(ahead)).add(r.scale(right)).add(0, up, 0); }
        /** At least {@code clear} blocks above the cast's own ground (the lower of the caster's and the target's): every shot keeps the framing it
         *  has on level land and passes through the hills and trees in its way (owner, 2026-11-26: lifted over them, the shots lost the caster). */
        Vec3 above(Vec3 q, double clear) {
            double g = Math.min(a.y, p.y);
            return q.y < g + clear ? new Vec3(q.x, g + clear, q.z) : q;
        }
        /** Horizontal unit from the finisher point back toward the caster. */
        Vec3 home() { Vec3 d = new Vec3(a.x - p.x, 0, a.z - p.z); return d.lengthSqr() < 1e-6 ? fw.scale(-1) : d.normalize(); }
    }
    interface Path { AtomicCinematic.Pose at(Rig g, double u, double t); }
    /** A shot: from tick t0 to t1 (build ticks for BUILD, ticks after the command for ATTACK), its camera as a function of progress u (0..1) and time t. */
    record Cut(String name, int t0, int t1, double lens, Path path) {}
    private static double ease(double u) { return u * u * (3 - 2 * u); }

    /** Middle of the wall of portals, at the height of its centre. */
    private static Vec3 wallCentre(Rig g) { return g.a().add(g.fw().scale(-WALL_BACK)).add(0, WALL_UP, 0); }
    private static double thrown(double t, double from, double over) { return 1 - Math.pow(1 - Mth.clamp((t - from) / over, 0, 1), 3); }

    /** The build, shot by shot (owner's script, 2026-11-23). */
    static final List<Cut> BUILD = List.of(
            // 1. Arms crossed, rising; the camera glides smoothly in from a low wide to close in front.
            new Cut("B1 gathering", B1, JUMP, .85, (g, u, t) -> {
                // Gliding in close on the caster on the ground, still moving as the frame glitches and they are gone.
                double k = u * (1.5 - .5 * u);
                return look(g.rel(g.c(), 12 - 8.5 * k, .4, 2.2 - 1.4 * k), g.c().add(0, 1.4, 0));
            }),
            // 1b. Cut: from the ground where they stood, the dust still bursting, looking up - they are already high above (owner, 2026-11-23).
            new Cut("B1b already above", JUMP, B2, .9, (g, u, t) -> look(g.rel(g.a(), 7 - 2 * u, 4, 5 + 2 * u), g.c().add(0, 1, 0))),
            // 2. A cut: close on the face, pulling slowly out; the arms go up and the camera is thrown back hard, dust and light bursting, the first portals glinting.
            new Cut("B2 face, then thrown back", B2, B3, .75, (g, u, t) -> {
                // Thrown back fast and still flying back, slower and slower, when the cut comes (owner, 2026-11-23: it must never come to rest).
                double s = Math.max(0, t - (BANG - 1)), k = 1 - Math.exp(-s / 6) + .015 * s, slow = (Math.min(t, BANG) - B2) / (BANG - B2);
                return look(g.rel(g.c(), 1.5 + .7 * slow + 15 * k, .1, 1.6 - 2.2 * k), g.c().add(0, 1.6 + 2.6 * k, 0));
            }),
            // 3. Still, by the wall and oblique, as the portals spread fast and the swords slide slowly out of them.
            new Cut("B3 the wall opens", B3, B4, .8, (g, u, t) -> {
                Vec3 w = wallCentre(g);
                return look(w.add(g.fw().scale(9 + 2 * u)).add(g.r().scale(18 - 8 * u)).add(0, -7 + 2 * u, 0), w.add(g.r().scale(-10 - 4 * u)).add(0, -5 + 1.5 * u, 0));
            }),
            // 4. The wide (owner, 2026-11-23): from close in front of the caster, pulled straight back and away, fast then slower and never stopping,
            //    until the whole wall and the dial fill the frame round them.
            new Cut("B4 the wide", B4, B5, 1.2, (g, u, t) -> {
                Vec3 w = wallCentre(g);
                double s = t - B4, back = 3 + 80 * (1 - Math.exp(-s / 16)) + .25 * s, k = 1 - Math.exp(-s / 20);  // owner: not so far
                Vec3 o = g.c().add(g.fw().scale(back)).add(0, 1.2 + 8 * k, 0);
                return look(o, g.c().add(0, 1.4, 0).add(w.add(0, 26, 0).subtract(g.c().add(0, 1.4, 0)).scale(k)));
            }),
            // 5. Back at the caster's shoulder, looking down at the field as they do.
            new Cut("B5 the shoulder", B5, BUILD_TICKS, .9, (g, u, t) -> {
                Vec3 eye = g.c().add(0, 1.62, 0);
                return look(eye.add(g.fw().scale(-3.4)).add(g.r().scale(-1.15)).add(0, 1.2, 0), SwordRainDraw.fieldAhead(g.a(), g.f().yaw()));
            }));

    /** The attack and 開天, shot by shot. */
    static final List<Cut> ATTACK = List.of(
            // 1. Close beside the caster: both hands thrust down, and the shaking as the swords pour out.
            new Cut("A1 hands thrust down", A1, A2, .8, (g, u, t) -> look(g.rel(g.c(), .8 - .9 * u, 3.4 + .8 * u, 1.3 + .3 * u), g.rel(g.c(), .6, 0, 1.0))),
            // 2. Low on the ground far out, the widest lens, looking up at the wall pouring swords; they strike round the lens, and one comes straight into
            //    it (the frame breaks: the cut).
            new Cut("A2 from the ground", A2, A3, 1.5, (g, u, t) -> {
                // Knocked back a little each time a sword strikes close by, settling forward again (owner, 2026-11-23).
                Vec3 back = SwordRainDraw.straight(g.f().yaw()), flatBack = new Vec3(back.x, 0, back.z).normalize();
                Vec3 o = SwordRainDraw.lensCam(g.f(), g.ground(), Math.min(t, SwordRainDraw.LENS_HIT)).add(flatBack.scale(SwordRainCinematic.recoil));
                double s = t - SwordRainDraw.LENS_HIT;
                // Owner, 2026-11-26: the shot sat too far up - looking up at the wall less steeply.
                if (s <= 0) return look(o, o.subtract(back.add(flatBack).scale(.5).scale(40)));
                // Struck (owner, 2026-11-23): knocked back off its feet - hurled back and up, flipping over backwards as the glass flies.
                // Thrown onto its back, looking up into the sky - not over the top (going past straight up the view would turn round at once).
                double k = 1 - Math.exp(-s / 5), flip = ease(Math.min(1, s / SwordRainDraw.TUMBLE)) * Math.toRadians(40);
                Vec3 at = o.add(flatBack.scale(9 * k)).add(0, 1.6 * Math.sin(Math.PI * Math.min(1, s / SwordRainDraw.TUMBLE)) + .5 * k, 0);
                Vec3 fwd = flatBack.scale(-1), dir = fwd.scale(Math.cos(flip)).add(0, Math.sin(flip), 0);
                return look(at, at.add(dir.scale(10)));
            }),
            // 3. Wide and high to one side: the whole field under the rain, the wall still firing.
            new Cut("A3 the scale", A3, A4, 1.05, (g, u, t) -> look(g.rel(g.a(), 40 + 10 * u, -150, 32), g.rel(g.a(), 85, 0, 4))),
            // 4. Close on the creature that is hit from every side, bristling with swords.
            //    (owner, 2026-11-24: redone) Low, circling the creature the whole time so the swords come at it from every side; at each stab the
            //    lens snaps in close on the hit and eases back out, nearer each time, and on the last it holds tight and low looking up at it.
            new Cut("A4 bristling", A4, A5, .8, (g, u, t) -> {
                double punch = 0;
                for (int st : SwordRainCinematic.STABS) if (t >= st) punch = Math.max(punch, Math.exp(-(t - st) / 3.5));
                // On the creature itself and sized to it (owner, 2026-11-27: a boss filled none of the frame): framed round its own body.
                double[] mob = SwordRainRenderer.subject(g.f());
                Vec3 base = new Vec3(mob[0], mob[1], mob[2]);
                double sz = Math.max(1, mob[3] / 2);
                double a = -1.1 + 2.3 * ease(u), rad = (9 - 3.5 * u - 1.4 * punch) * sz;  // gentler punch-ins (owner, 2026-11-24: the shot jerked)
                Vec3 dir = g.home().scale(Math.cos(a)).add(g.r().scale(Math.sin(a)));
                Vec3 o = g.above(base.add(dir.scale(rad)).add(0, (.7 + .9 * Math.sin(u * Math.PI) - .4 * punch) * sz, 0), 1.2);
                // On a big body each stab draws the lens to a different place on it, so the blows land all over it.
                Vec3 spot = Vec3.ZERO;
                int last = -1;
                for (int i = 0; i < SwordRainCinematic.STABS.length; i++) if (t >= SwordRainCinematic.STABS[i]) last = i;
                if (sz > 1.5 && last >= 0) spot = new Vec3((hash01(last, 91) - .5) * .7 * mob[4], (hash01(last, 92) - .5) * .6 * mob[3], (hash01(last, 93) - .5) * .7 * mob[4]);
                return look(o, base.add(spot.scale(Math.min(1, punch * 1.5 + .5))).add(dir.scale(-.6 * punch)).add(0, (1.3 + .3 * punch) * sz, 0));
            }),
            // 5. Far down the field looking back at the wall as it pours its swords at the lens.
            new Cut("A5 the wall firing", A5, A6, 1.0, (g, u, t) -> look(g.above(g.rel(g.a(), 190 - 15 * u, 8, 10), 4), g.rel(g.a(), 0, 0, WALL_UP - 4))),
            // 6. Wide and to the side: every portal lets its last sword go and they flow up together in rivers into the storm over the target.
            new Cut("A6 the river of swords", A6, A6 + HUSH, 1.0, (g, u, t) -> {
                // The rain stops; a beat of silence on the wall, every portal holding its last sword (HUSH), the camera creeping in; then they all go
                // up together and the camera tilts up with them as they climb away into the storm (owner, 2026-11-23).
                Vec3 w = wallCentre(g);
                double up = ease(Math.max(0, Math.min(1, (t - A6 - HUSH + 1) / 16.0)));
                Vec3 o = g.above(w.add(g.fw().scale(95 - 18 * u)).add(g.r().scale(-75 + 8 * u)).add(0, -18, 0), 3);
                return look(o, w.add(g.fw().scale(40)).add(0, 4 + 100 * up, 0));
            }),
            // 7. Inside the coil (owner, 2026-11-24: the rise needed a better shot): at the foot of the helix over the target, looking back at the
            //    wall as the two rivers of blades pour in over the field, then tilting up and rising up the middle as they wind round and round the
            //    lens, turning with them, the storm closing overhead.
            new Cut("A7 inside the coil", A6 + HUSH, F2, 1.25, (g, u, t) -> {
                // Ends looking straight up the axis (owner, 2026-11-24): the coil centred in the frame, winding up round 開天 overhead.
                double k = ease(u), lift = 2.5 + 45 * k * k, pitch = Math.toRadians(8 + 81 * ease(Math.min(1, u * 1.2)));
                double turn = 2.6 * u * u + .3 * u;
                Vec3 h = g.home(), spun = new Vec3(h.x * Math.cos(turn) - h.z * Math.sin(turn), 0, h.x * Math.sin(turn) + h.z * Math.cos(turn));
                Vec3 o = g.above(g.p().add(0, lift, 0), 2.5);
                return look(o, o.add(spun.scale(Math.cos(pitch) * 10)).add(0, Math.sin(pitch) * 10, 0));
            }),
            // 8. Low and far, looking up: the giant sword comes down out of the cloud, slowly, then faster and faster against the wind, tearing it open.
            new Cut("F2 the sword comes down", F2, F3, .8, (g, u, t) -> {
                // One move, no cut (owner, 2026-11-23: the blade was lost between two shots): from low and far, the lens on the storm right over the
                // target where the blade will come through, the camera flies in and up under it until it looks straight up the blade's line, then
                // turns slowly as the blade drills down through the cloud, which is thrown out into a ring round it (refs 24, 25).
                double m = ease(Math.max(0, Math.min(1, (t - F2) / (double) (TUNNEL + 6 - F2))));
                double v = Math.max(0, Math.min(1, (t - TUNNEL) / (double) (F3 - TUNNEL)));
                Vec3 far = g.above(g.p().add(g.home().scale(80)).add(g.r().scale(18)).add(0, 14, 0), 12);  // owner, 2026-11-27: higher and nearer
                Vec3 under = g.p().add(g.home().scale(6)).add(0, CLOUD_BASE - 45 - 6 * v, 0);
                Vec3 o = far.add(under.subtract(far).scale(m));
                double spin = v * .6;
                Vec3 lean = g.home().scale(Math.cos(spin)).add(g.r().scale(Math.sin(spin))).scale(4 * m);
                return look(o, g.p().add(0, CLOUD_BASE + 15 + (CLOUD_TOP + 25 - CLOUD_BASE) * m, 0).add(lean));
            }),
            // 9. Close by the ground as it is about to land: 開天.
            // A little further back than it was (owner, 2026-11-29: "too close, a bit further is ok").
            new Cut("F3 開天", F3, F4, .85, (g, u, t) -> look(g.above(g.p().add(g.home().scale(28 - 3 * u)).add(0, 12, 0), 10), SwordRainDraw.giantTip(g.f()))),
            // 10. Skimming the ground: thrown back low along the land by the blast, gliding on as the other two land in turn.
            new Cut("F4 skimming the ground", F4, FINALE - 4, 1.1, (g, u, t) -> {
                double k = thrown(t, F4, 22);
                return look(g.above(g.p().add(g.home().scale(10 + 70 * k + 8 * u)).add(g.r().scale(10 * Math.sin(u * Math.PI))), 8), g.p().add(0, 40 + 30 * k, 0));
            }),
            // 11. The second rain (owner, 2026-11-23): low beside the blades looking straight up at the torn storm as the risen swords come pouring
            //     back down out of it, rising slowly ...
            new Cut("F5 looking up", FINALE - 4, FINALE + FALL_LEAD + FINALE_FALL - 1, 1.2, (g, u, t) -> {
                Vec3 o = g.above(g.p().add(g.home().scale(24)).add(g.r().scale(-11)), 12 + 3 * u);
                return look(o, g.p().add(g.home().scale(20)).add(0, 150 + 20 * u, 0));
            }),
            // 12. ... cut to the ground at the blades' feet: the swords strike in a wave running out from them, and the camera is driven back
            //     low over the land ahead of it, fast then slower, shaken by every sword that lands close.
            new Cut("F5b the wave", FINALE + FALL_LEAD + FINALE_FALL - 1, FINISH_TO, 1.15, (g, u, t) -> {
                double s = Math.max(0, t - (FINALE + FALL_LEAD + FINALE_FALL - 1)), back = 10 + 80 * (1 - Math.exp(-s / 9)) + .6 * s;
                Vec3 o = g.above(g.p().add(g.home().scale(back)).add(g.r().scale(8)), 8);
                return look(o, g.p().add(0, 18 + 10 * (1 - Math.exp(-s / 9)), 0));
            }));

    private static Cut cutAt(List<Cut> cuts, double t) {
        for (Cut c : cuts) if (t < c.t1()) return c;
        return cuts.get(cuts.size() - 1);
    }

    /** The directed view for {@code f}, or null where the player has the view (WAIT, the END, a cancelled or unknown phase). */
    static AtomicCinematic.Pose cameraFor(Frame f, SwordRainDraw.Ground ground) {
        if (f == null || f.anchor() == null) return null;
        boolean build = f.phase() == 0, attack = f.attackAge() >= 0 && f.attackAge() < FINISH_TO;
        if (!build && !attack) return null;
        Rig g = Rig.of(f, ground);
        double t = build ? Math.min(f.age(), BUILD_TICKS - 1e-3) : f.attackAge();
        List<Cut> cuts = build ? BUILD : ATTACK;
        Cut c = cutAt(cuts, t);
        double u = Mth.clamp((t - c.t0()) / (double) (c.t1() - c.t0()), 0, 1);
        AtomicCinematic.Pose pose = c.path().at(g, u, t);
        // Two neighbouring setups close together: no cut, the camera glides from the last into this one (owner: cutting between near shots jerked).
        int n = cuts.indexOf(c);
        if (n > 0 && t - c.t0() < GLIDE) {
            Cut prev = cuts.get(n - 1);
            AtomicCinematic.Pose from = prev.path().at(g, 1, c.t0() - 1e-3);
            if (from.position().distanceTo(c.path().at(g, 0, c.t0()).position()) < GLIDE_REACH)
                pose = FugaCinematic.blend(from, pose, (float) ease((t - c.t0()) / GLIDE));
        }
        return pose;
    }
    static final double GLIDE = 12, GLIDE_REACH = 12;
    static double lens(Frame f) {
        if (f.phase() == 0) return cutAt(BUILD, f.age()).lens();
        return f.attackAge() >= 0 && f.attackAge() < FINISH_TO ? cutAt(ATTACK, f.attackAge()).lens() : 1;
    }

    /** 0..1 strength of the 開天 stamp: only the caster sees it, and only with impact frames on. */
    static double kaitian(Frame f, boolean caster, boolean impactFrames) {
        if (!caster || !impactFrames || f == null) return 0;
        double c = f.attackAge();
        if (c < KAITIAN_FROM || c >= KAITIAN_TO) return 0;
        return Math.min(1, (KAITIAN_TO - c) / 3);
    }

    // ---- control ----

    private static boolean present(Minecraft client, Frame f) {
        boolean ok = f != null && client.player != null && client.level != null && client.player.isAlive() && !client.player.isSpectator();
        if (ok && cast != f.startedAt()) { cast = f.startedAt(); skipped = false; }
        return ok;
    }
    private static boolean directing() { return GodWandConfig.CLIENT.swordCutscene && !skipped; }
    private static boolean menuOpen(Minecraft client) { return client.screen != null || !client.isWindowActive(); }
    private static boolean directed(Frame f) { return f.phase() == 0 || f.attackAge() >= 0 && f.attackAge() < FINISH_TO; }

    /** The first-person hand is hidden whenever the camera is not the player's own: the directed shots and the aiming view behind them. */
    public static boolean hidesHand() {
        var client = Minecraft.getInstance();
        var f = SwordRainRenderer.localFrame(0);
        return present(client, f) && !menuOpen(client) && directing() && (directed(f) || f.phase() == WAIT) || quietHud();
    }
    /** The aftermath, while 開天's blades stand over the land and crumble (art review, 2026-11-26): the hand and the cooldown line would sit in
     *  the middle of the view, so they wait until the blades are gone. */
    public static boolean quietHud() {
        var f = SwordRainRenderer.localFrame(0);
        return f != null && f.attackAge() >= FINISH_TO && f.attackAge() < FINISH_TO + SwordRainDraw.CRUMBLE_FROM + SwordRainDraw.CRUMBLE_TICKS;
    }

    /** The director owns the screen (crosshair, hand and toasts hidden). */
    public static boolean active() {
        var client = Minecraft.getInstance();
        var f = SwordRainRenderer.localFrame(0);
        return present(client, f) && !menuOpen(client) && directing() && directed(f);
    }
    static boolean shouldLockClientMovement(int phase, double attackAge, boolean directing) {
        if (phase == 0 || phase == WAIT) return true;
        return directing && attackAge < FINISH_TO;
    }

    /** The caster is held in the air during BUILD/WAIT and the directed attack; unlocked immediately when the camera returns at FINISH_TO or when skipping the cutscene. */
    public static boolean movementLocked() {
        var f = SwordRainRenderer.localFrame(0);
        return present(Minecraft.getInstance(), f) && shouldLockClientMovement(f.phase(), f.attackAge(), directing());
    }
    /** While the director has the view the mouse turns nothing; in WAIT the player aims 開天. */
    public static boolean rotationLocked() { return active(); }

    public static void tick(Minecraft client) {
        var f = SwordRainRenderer.localFrame(0);
        if (!present(client, f)) { if (f == null) reset(); return; }
        double age = f.age(), cmd = f.attackAge();
        if (beatCast != f.startedAt()) { beatCast = f.startedAt(); lastAge = age; lastCmd = cmd; sneakHeld = true; if (age < 6) GodWandCinematicEngine.addTrauma(.3f, 10); }
        if (lastAge < BANG && age >= BANG) GodWandCinematicEngine.addTrauma(.8f, 16);
        if (lastAge < B1 + 2 && age >= B1 + 2) GodWandCinematicEngine.addTrauma(.2f, 12);
        // The portals open with a rumble as the wave runs out.
        if (age >= WAVE && age < WAVE + SPREAD && (int) age % 6 == 0) GodWandCinematicEngine.addTrauma(.05f, 6);
        if (lastCmd < 0 && cmd >= 0) GodWandCinematicEngine.addTrauma(.6f, 14);
        // Rising smoothly (owner, 2026-11-23: it stuttered): moved here on the client every tick along the same line the server holds it on.
        SwordRainDraw.activeHoverLimit = maxHoverClearance(client.level, f.anchor());
        if (movementLocked() && client.player != null) {
            Vec3 at = f.anchor().add(0, hover(client.level, f.anchor(), age, cmd >= DROP_AT ? cmd - DROP_AT : -1), 0);
            client.player.setPos(at.x, at.y, at.z);
        }
        // A1: the shaking as the swords pour out; the sword into the lens breaks the frame.
        // Close by the caster as the swords start to fly: a tremor that grows with the rain, one sword, then more, then the downpour (owner).
        if (cmd >= RAIN_FROM && cmd < A2 && (int) cmd != (int) lastCmd)
            GodWandCinematicEngine.addTrauma((float) (.02 + .14 * Math.pow((cmd - RAIN_FROM) / (double) (A2 - RAIN_FROM), 1.6)), 4);  // owner: lighter again
        if (lastCmd < SwordRainDraw.LENS_HIT && cmd >= SwordRainDraw.LENS_HIT) GodWandCinematicEngine.addTrauma(.9f, 12);
        for (int st : STABS) if (lastCmd < st && cmd >= st) GodWandCinematicEngine.addTrauma(.25f, 5);
        // The wall lets every sword go at once after the pause: one heavy jolt (checked before lastCmd moves on).
        if (lastCmd < A6 + HUSH && cmd >= A6 + HUSH) GodWandCinematicEngine.addTrauma(.45f, 10);
        if (lastCmd < SwordRainDraw.HUSH_FLARE && cmd >= SwordRainDraw.HUSH_FLARE) GodWandCinematicEngine.addTrauma(.3f, 6);
        // The giant blade pushing through the air shakes the view more and more as it comes.
        if (cmd >= F2 && cmd < IMPACT && (int) cmd % 2 == 0) GodWandCinematicEngine.addTrauma((float) (.05 + .4 * finisherDrop(cmd)), 5);
        // The rain is felt the whole time it falls, hardest when it is thickest.
        if (cmd >= A2 && cmd < A6 && (int) cmd % 2 == 0) GodWandCinematicEngine.addTrauma((float) (.16 + .16 * Math.min(1, (cmd - A2) / (A5 - A2))), 6);  // owner: the rain wants more
        if (lastCmd < F2 && cmd >= F2) GodWandCinematicEngine.addTrauma(.3f, 20);
        if (lastCmd < IMPACTS[0] && cmd >= IMPACTS[0]) GodWandCinematicEngine.addTrauma(1f, 30);
        for (int k = 1; k < IMPACTS.length; k++) if (lastCmd < IMPACTS[k] && cmd >= IMPACTS[k]) GodWandCinematicEngine.addTrauma(.85f, 24);
        lastAge = age; lastCmd = cmd;
        if (directing() && !menuOpen(client) && directed(f)) GodWandCinematicEngine.setFovPunch((float) lens(f), 2);
        // The skimming shot shakes as it races over the ground.
        // (The skim has no jolts: its sway is in the shot itself.)
        // The second rain's wave pounds the ground shot as it runs past.
        if (cmd >= FINALE + FALL_LEAD + FINALE_FALL && cmd < FINALE + FALL_LEAD + FINALE_FALL + WAVE_TICKS + 6)
            GodWandCinematicEngine.addTrauma(.46f, 5);
        // ... and the sky rumbles as it pours out of the storm, growing as it nears.
        if (cmd >= FINALE && cmd < FINALE + FALL_LEAD + FINALE_FALL)
            GodWandCinematicEngine.addTrauma((float) (.14 + .03 * (cmd - FINALE)), 4);
        // The ground shot is knocked back by the swords striking close by.
        recoil *= .8;
        if (cmd >= A2 && cmd < A3 && SwordRainDraw.nearest < 7) recoil = Math.min(3.5, recoil + 1.1 * (1 - SwordRainDraw.nearest / 7));
        // A sword flashing past or striking close by the lens jolts it (owner, 2026-11-23: every near sword shakes the camera, for the force of it).
        double near = SwordRainDraw.nearest;
        // Lighter where swords are always near (owner, 2026-11-23: the creature shot and the skims shook too hard).
        double nearScale = cmd >= A4 && cmd < A5 ? .25 : f.phase() == 0 && age >= B4 && age < B5 ? 0 : 1;
        if (directing() && near < 9) GodWandCinematicEngine.addTrauma((float) (.38 * nearScale * (1 - near / 9)), 4);
        // From the ground under the pouring wall (owner: it wanted more): a steady pounding, the rain landing all round.
        if (cmd >= A2 && cmd < A3 && (int) cmd % 2 == 0) GodWandCinematicEngine.addTrauma((float) (.16 + .12 * (cmd - A2) / (A3 - A2)), 5);
        // The storm heaving as the blade drills through it.
        if (cmd >= TUNNEL && cmd < IMPACT && (int) cmd % 2 == 0) GodWandCinematicEngine.addTrauma(.25f, 5);
        // A held use button is one click: holding it does not give the command the instant the wait begins.
        if (f.phase() == 0) client.options.keyUse.setDown(false);
        // B5: the caster's own view turns down onto the field (owner: looking down at the creatures), so the aiming view that follows is the same shot.
        // Only while the camera flies in: from the shoulder view on, the player already turns it to aim (owner, 2026-11-26: the wait was dead).
        if (f.phase() == 0 && age >= B5 - SETTLE && age < B5 && directing() && client.player != null) {
            client.player.setXRot(Mth.lerp(.12f, client.player.getXRot(), 32f));
            client.player.setYRot(Mth.rotLerp(.12f, client.player.getYRot(), f.yaw()));
        }
        if (skipped && f.phase() >= ATTACKING && cancelSent != f.startedAt()) {
            cancelSent = f.startedAt();
            Services.NETWORK.sendToServer(new SwordRainCancelPayload(f.startedAt()));
        }
        boolean sneak = !menuOpen(client) && client.options.keyShift.isDown();
        if (sneak && !sneakHeld && age > 8 && f.phase() <= WAIT && cancelSent != f.startedAt()) {
            cancelSent = f.startedAt();
            Services.NETWORK.sendToServer(new SwordRainCancelPayload(f.startedAt()));
        }
        sneakHeld = sneak;
        if (!menuOpen(client) && GLFW.glfwGetKey(client.getWindow().getWindow(), GLFW.GLFW_KEY_F5) == GLFW.GLFW_PRESS) skipped = true;
    }

    /** ESC: cancels in WAIT, skips the directed view otherwise. True when the key was used. */
    public static boolean escape() {
        var f = SwordRainRenderer.localFrame(0);
        if (!present(Minecraft.getInstance(), f)) return false;
        if (f.phase() == WAIT) {
            if (cancelSent != f.startedAt()) { cancelSent = f.startedAt(); Services.NETWORK.sendToServer(new SwordRainCancelPayload(f.startedAt())); }
            return true;
        }
        if (!active()) return false;
        skipped = true;
        if (f.phase() >= ATTACKING && cancelSent != f.startedAt()) {
            cancelSent = f.startedAt();
            Services.NETWORK.sendToServer(new SwordRainCancelPayload(f.startedAt()));
        }
        return true;
    }

    public static void reset() { cast = cancelSent = beatCast = Long.MIN_VALUE; skipped = false; SwordRainRenderer.ink = 0; SwordRainDraw.activeHoverLimit = HOVER; }

    public static AtomicCinematic.Pose camera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        var f = SwordRainRenderer.localFrame(delta);
        // The 開天 ink for the post chain, set every frame before the world is drawn (inverted every other tick for the first six).
        double k = kaitian(f, true, GodWandConfig.CLIENT.impactFrames);
        SwordRainRenderer.ink = k > 0 && f.attackAge() < KAITIAN_FROM + 4 ? ((int) f.attackAge() % 2 == 0 ? 1 : 2)
                : f != null && f.phase() == 0 && f.age() >= BANG && f.age() < BANG + 2 && GodWandConfig.CLIENT.impactFrames ? 1
                : censorBeat(f) ? censorInk(censor(f), GatePostFx.ready(), censorFlip(f.attackAge()))
                : censorCut(f) > 0 ? censorCut(f)
                : stabInk(f) > 0 ? stabInk(f) : impactInk(f);
        var client = Minecraft.getInstance();
        // Waiting for the command: just behind and above the caster, looking where they look (down onto the field), so they can aim 開天.
        if (f != null && (f.phase() == WAIT || f.phase() == 0 && f.age() >= B5) && present(client, f) && !menuOpen(client) && directing() && client.player != null) {
            var shoulder = FugaCinematic.shoulder(client.player.getPosition(delta), client.player.getViewYRot(delta), client.player.getViewXRot(delta));
            return clearSight(shoulder, client.player.getEyePosition(delta), client.level, client.player, false);
        }
        // Into the aiming view without a cut (owner, 2026-11-24): the wide flies in over its last SETTLE ticks and lands on the shoulder view itself.
        if (f != null && f.phase() == 0 && f.age() >= B5 - SETTLE && f.age() < B5 && present(client, f) && !menuOpen(client) && directing()
                && client.player != null && client.level != null) {
            var lvl = client.level;
            var wide = cameraFor(f, (x, z) -> localSurfaceY(lvl, Mth.floor(x), Mth.floor(z), f.anchor().y));
            var shoulder = clearSight(FugaCinematic.shoulder(client.player.getPosition(delta), client.player.getViewYRot(delta), client.player.getViewXRot(delta)),
                    client.player.getEyePosition(delta), lvl, client.player, false);
            if (wide != null) {
                var blended = FugaCinematic.blend(wide, shoulder, (float) homeEase((f.age() - (B5 - SETTLE)) / SETTLE * HOME_TICKS));
                return clearSight(blended, client.player.getEyePosition(delta), lvl, client.player, false);
            }
        }
        // The skimming shot leans over (a Dutch angle) and rocks.
        // Looking up through the storm, the view turns slowly.
        boolean skim = false;  // owner, 2026-11-23: no skim shots any more
        double age = f == null ? 0 : f.phase() == 0 ? f.age() : f.attackAge();
        double tumble = f == null ? -1 : f.attackAge() - SwordRainDraw.LENS_HIT;
        GodWandCinematicEngine.dutch = f != null && active() && tumble >= 0 && tumble < SwordRainDraw.TUMBLE ? (float) (100 * ease(tumble / SwordRainDraw.TUMBLE))  // rolling as it goes over, not spinning
                // Inside the coil: the frame rolls with the blades winding round it.
                : f != null && active() && f.attackAge() >= A6 + HUSH && f.attackAge() < F2 ? (float) (14 * ease((f.attackAge() - A6 - HUSH) / (double) (F2 - A6 - HUSH)))
                : f != null && active() && f.attackAge() >= TUNNEL && f.attackAge() < F3 ? (float) ((f.attackAge() - TUNNEL) * 2.2)
                // The fast sideways skims (owner, 2026-11-23): leaning and rocking as they race, the frame smeared along the way they move.
                // Owner, 2026-11-23: not rocking - one lean to the side, held, as if banking past.
                // Banked from its first frame and rolling a little with the sway, like a drone in a turn.
                : skim ? (float) (6 + 1.2 * Math.sin(age * .23) + .5 * Math.sin(age * .53)) : 0;
        // The struck lens (owner, 2026-11-24: not a sticker of cracks): the post chain breaks the frame itself into slid, colour-split shards to the cut.
        GatePostFx.shatter = f != null && active() && tumble >= 0 && tumble < SwordRainDraw.TUMBLE ? (float) Math.min(1, .35 + tumble / 2) : 0;
        GatePostFx.blur = 0;  // owner, 2026-11-23: no smear on the skims
        GatePostFx.blurX = 1; GatePostFx.blurY = 0;
        if (!active()) return null;
        var level = client.level;
        var pose = cameraFor(f, (x, z) -> localSurfaceY(level, Mth.floor(x), Mth.floor(z), f.anchor().y));
        // The last shot glides into the caster's own eyes, so the cut back to play is a move, not a jump (owner, 2026-11-23).
        double home = f.attackAge() - (FINISH_TO - HOME_TICKS);
        if (pose != null && home > 0 && client.player != null) {
            Vec3 eye = client.player.getEyePosition(delta);
            pose = FugaCinematic.blend(pose, look(eye, eye.add(client.player.getViewVector(delta).scale(10))), (float) homeEase(home));
        }
        // In the Nether or under a solid roof/overhang (excluding tree leaves), never fling the camera onto the roof; pull into clear sight instead.
        boolean roofed = isUnderSolidRoof(level, f.anchor());
        boolean wide = f.phase() == 0 && f.age() >= B4 && f.age() < B5;
        if (pose != null && !wide && !roofed) pose = overLand(pose, level, home <= 0);  // gliding home it keeps the turn of the glide
        if (pose != null && level != null) pose = aboveFluid(pose, level, home <= 0);
        if (pose != null && level != null && client.player != null) {
            Vec3 focus = lookedAt != null ? lookedAt : SwordRainDraw.caster(f).add(0, 1.4, 0);
            if (roofed || isInsideSolid(level, pose.position()) || censorBeat(f)) {
                pose = clearSight(pose, focus, level, client.player, home <= 0);
                pose = aboveFluid(pose, level, home <= 0);
            }
        }
        return pose;
    }

    static boolean isUnderSolidRoof(net.minecraft.client.multiplayer.ClientLevel level, Vec3 pos) {
        if (level == null || pos == null) return false;
        if (level.dimensionType().hasCeiling()) return true;
        int bx = Mth.floor(pos.x), bz = Mth.floor(pos.z);
        int startY = Mth.floor(pos.y) + 2, limitY = startY + 24;
        var bp = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int y = startY; y <= limitY; y++) {
            bp.set(bx, y, bz);
            if (!level.isInWorldBounds(bp)) break;
            var st = level.getBlockState(bp);
            if (!st.isAir() && st.getFluidState().isEmpty()
                    && !st.getCollisionShape(level, bp).isEmpty()
                    && !st.is(net.minecraft.tags.BlockTags.LEAVES)) {
                return true;
            }
        }
        return false;
    }

    static double fluidLiftY(double camY, double fluidTopY, double ceilingY) {
        double desired = Math.max(camY, fluidTopY + 1.5);
        if (Double.isFinite(ceilingY)) desired = Math.min(desired, ceilingY - 0.6);
        return Math.max(camY, desired);
    }

    static AtomicCinematic.Pose aboveFluid(AtomicCinematic.Pose pose, net.minecraft.client.multiplayer.ClientLevel level, boolean reaim) {
        if (pose == null || level == null) return pose;
        Vec3 p = pose.position();
        var atPos = net.minecraft.core.BlockPos.containing(p);
        var belowPos = net.minecraft.core.BlockPos.containing(p.x, p.y - 0.65, p.z);
        boolean inAt = level.isInWorldBounds(atPos) && !level.getFluidState(atPos).isEmpty();
        boolean inBelow = level.isInWorldBounds(belowPos) && !level.getFluidState(belowPos).isEmpty();
        if (!inAt && !inBelow) return pose;
        int bx = atPos.getX(), bz = atPos.getZ();
        int startY = Mth.floor(p.y - 0.65);
        int topFluidY = inAt ? atPos.getY() : belowPos.getY();
        double ceilingY = Double.POSITIVE_INFINITY;
        var bp = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 64; dy++) {
            int y = startY + dy;
            bp.set(bx, y, bz);
            if (!level.isInWorldBounds(bp)) break;
            var st = level.getBlockState(bp);
            if (!st.getFluidState().isEmpty()) {
                topFluidY = y;
            } else if (!st.isAir() && !st.getCollisionShape(level, bp).isEmpty()) {
                ceilingY = y;
                break;
            } else if (y > topFluidY + 2) {
                break;
            }
        }
        double safeY = fluidLiftY(p.y, topFluidY + 1.0, ceilingY);
        if (safeY <= p.y + 1e-3) return pose;
        Vec3 q = new Vec3(p.x, safeY, p.z);
        if (!reaim || lookedAt == null || lookedAt.distanceToSqr(q) < 1) return new AtomicCinematic.Pose(q, pose.yaw(), pose.pitch());
        return look(q, lookedAt);
    }

    private static boolean isInsideSolid(net.minecraft.client.multiplayer.ClientLevel level, Vec3 pos) {
        var bp = net.minecraft.core.BlockPos.containing(pos);
        if (!level.isInWorldBounds(bp)) return false;
        var st = level.getBlockState(bp);
        return !st.isAir() && st.getFluidState().isEmpty() && !st.getCollisionShape(level, bp).isEmpty();
    }

    /** Pulls a camera pose toward {@code focus} whenever solid blocks/ceilings lie between them so roofs & Nether terrain never block sight. */
    static AtomicCinematic.Pose clearSight(AtomicCinematic.Pose pose, Vec3 focus, net.minecraft.client.multiplayer.ClientLevel level,
                                           net.minecraft.world.entity.Entity viewer, boolean reaim) {
        if (pose == null || focus == null || level == null || viewer == null) return pose;
        Vec3 cam = pose.position();
        Vec3 delta = cam.subtract(focus);
        double dist = delta.length();
        if (dist < 0.25) return pose;
        var hit = level.clip(new net.minecraft.world.level.ClipContext(focus, cam,
                net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE, viewer));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return pose;
        double hitDist = hit.getLocation().distanceTo(focus);
        Vec3 safe = focus.add(delta.scale(Math.max(0.05, hitDist - 0.45) / dist));
        if (reaim && focus.distanceToSqr(safe) > 0.25) return look(safe, focus);
        return new AtomicCinematic.Pose(safe, pose.yaw(), pose.pitch());
    }

    /** What the last shot looked at: a shot lifted over the land turns to keep it in frame. */
    private static Vec3 lookedAt;
    static AtomicCinematic.Pose look(Vec3 position, Vec3 target) { lookedAt = target; return FugaCinematic.look(position, target); }
    /** How far the camera is lifted over the land now, and where the shot put it last frame (a jump of more than a few blocks is a cut). */
    private static double groundLift;
    private static Vec3 lastShot;
    /** On uneven land a shot made for level ground runs into the hills (owner, 2026-11-26: pushed through them or held back by them it stuck,
     *  and inside them it showed the hollow undersides): the camera rides up over the land under it - a cone over the ground round it, so it rises
     *  and settles smoothly, leaves not counted - and turns to keep what it looks at in the middle of the frame, so nothing is lost or held. */
    static AtomicCinematic.Pose overLand(AtomicCinematic.Pose pose, net.minecraft.client.multiplayer.ClientLevel level, boolean reaim) {
        Vec3 p = pose.position();
        double floor = Double.NEGATIVE_INFINITY;
        int bx = Mth.floor(p.x), bz = Mth.floor(p.z);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (!level.getChunkSource().hasChunk((bx + dx) >> 4, (bz + dz) >> 4)) continue;
            // Over the treetops too (owner, 2026-11-27: inside the leaves the opening shot saw nothing); it turns to its subject, so lifting loses nothing.
            int h = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx + dx, bz + dz);
            if (!level.isInWorldBounds(new net.minecraft.core.BlockPos(bx + dx, h - 1, bz + dz))) continue;
            floor = Math.max(floor, h - .45 * Math.max(0, Math.hypot(bx + dx + .5 - p.x, bz + dz + .5 - p.z) - .7));
        }
        int centerH = level.getChunkSource().hasChunk(bx >> 4, bz >> 4)
                ? level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz) : 0;
        boolean overFluid = level.getChunkSource().hasChunk(bx >> 4, bz >> 4)
                && level.isInWorldBounds(new net.minecraft.core.BlockPos(bx, centerH - 1, bz))
                && !level.getFluidState(new net.minecraft.core.BlockPos(bx, centerH - 1, bz)).isEmpty();
        if (lookedAt != null) {
            double hx = lookedAt.x - p.x, hz = lookedAt.z - p.z, hDist = Math.hypot(hx, hz);
            if (hDist > 3.5) {
                double ux = hx / hDist, uz = hz / hDist;
                for (int dist = 2; dist <= 6; dist += 2) {
                    if (dist >= hDist - 1.5) break;
                    int fx = Mth.floor(p.x + ux * dist), fz = Mth.floor(p.z + uz * dist);
                    if (!level.getChunkSource().hasChunk(fx >> 4, fz >> 4)) continue;
                    int fh = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, fx, fz);
                    if (!level.isInWorldBounds(new net.minecraft.core.BlockPos(fx, fh - 1, fz))) continue;
                    double rayY = p.y + (lookedAt.y - p.y) * (dist / hDist);
                    if (fh + 0.6 > rayY) {
                        floor = Math.max(floor, fh + 0.6 - 0.35 * dist);
                    }
                }
            }
        }
        double need = Double.isFinite(floor) ? Math.max(0, floor + 1.2 - p.y) : 0;
        boolean cut = lastShot == null || lastShot.distanceToSqr(p) > 36;
        lastShot = p;
        groundLift = cut ? need : groundLift + (need - groundLift) * (need > groundLift ? .3 : .1);
        double minLift = overFluid ? Math.max(0, centerH + 1.2 - p.y) : Math.max(0, need - .8);
        double lift = Math.max(groundLift, minLift);  // never more than a little inside while it eases up
        if (lift < 1e-3) return pose;
        Vec3 q = p.add(0, lift, 0);
        if (!reaim || lookedAt == null || lookedAt.distanceToSqr(q) < 1) return new AtomicCinematic.Pose(q, pose.yaw(), pose.pitch());
        return look(q, lookedAt);
    }

    /** The lens breaking: a white flash; the broken glass itself is the post chain's (GatePostFx.shatter), set in the renderer. */
    static void shatter(GuiGraphics g, int width, int height, double t) {
        if (t < 3) g.fill(0, 0, width, height, ((int) (200 * (1 - t / 3)) << 24) | 0xFFF6E0);
    }

    /** Gold impact frames (ink 5 then 6) for the first ticks of each blade of 開天 landing. */
    static float impactInk(Frame f) {
        if (f == null || !GodWandConfig.CLIENT.impactFrames) return 0;
        for (int at : IMPACTS) { double t = f.attackAge() - at; if (t >= 0 && t < 3) return (int) t % 2 == 0 ? 5 : 6; }
        return 0;
    }

    /** HUD: the WAIT hint, and 開天 stamped over the frame. */
    /** Share of the screen's height each black bar covers: they slide in as the cast begins, close in hard on the burst and the command and settle
     *  back, open away while the caster aims (play), close in tighter for 開天 and bite in on each of its blows, then slide out at the end. */
    static double bars(Frame f) {
        if (f.phase() == WAIT) return 0;
        double a = f.age(), c = f.attackAge();
        if (c < 0) {
            if (a >= B5) return .1 * (1 - ease(Math.min(1, (a - B5) / 12)));
            return .1 * ease(Math.min(1, a / 15)) + kick(a - BANG, .05);
        }
        double base = c < F1 ? .1 * ease(Math.min(1, c / 6)) : .1 + .035 * ease(Math.min(1, (c - F1) / 20));
        // The sword in the lens (owner, 2026-11-27): the bars draw back off the frame as it strikes, so the blade runs out to the frame's edge.
        if (c >= SwordRainDraw.LENS_HIT && c < A3) return base * (1 - ease(Math.min(1, (c - SwordRainDraw.LENS_HIT) / 2.5)));
        double k = kick(c, .06) + kick(c - SwordRainDraw.LENS_HIT, .04);
        for (int i = 0; i < IMPACTS.length; i++) k += kick(c - IMPACTS[i], i == 0 ? .07 : .045);
        double out = 1 - ease(Math.max(0, Math.min(1, (c - FINISH_TO + 10) / 25)));
        return Math.min(.24, (base + k) * out);
    }
    /** Anime speed lines (owner, 2026-11-23): thin bright streaks racing across the frame on the skims, and drawn in toward the middle as the giant
     *  blade comes down and the camera flies in under it. */
    static void speedLines(GuiGraphics g, Frame f, int width, int height, int bar) {
        if (!directing()) return;
        double a = f.age(), c = f.attackAge(), t = c >= 0 ? c : a;
        boolean skim = false;
        boolean fall = c >= F2 && c < F3;
        if (!skim && !fall) return;
        // Soft tapered streaks of light (owner, 2026-11-23: the hard pixel lines looked poor), each sliding on its own path, drawn added.
        var m = g.pose().last().pose();
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        int n = 0;
        for (int i = 0; i < 34; i++) {
            double speed = .035 + .03 * hash01(i, 3), run = hash01(i, 4) + t * speed;
            int cycle = (int) Math.floor(run);
            double u = run - cycle, h1 = hash01(i * 31 + cycle, 5), h2 = hash01(i * 17 + cycle, 6);
            double fade = Math.sin(Math.PI * u);
            if (skim) {
                double y = bar + 6 + h1 * (height - 2 * bar - 12);
                if (Math.abs(y - height / 2.0) < height * .16) continue;  // the middle stays clear
                double len = width * (.18 + .3 * h2), x = (1.3 - 1.6 * u) * width;
                n += streak(b, m, x, y, x + len, y, .6 + 1.4 * h2, .5, 0xFFF1D0, .55 * fade);
            } else {
                double th = h1 * Math.PI * 2, cx = width / 2.0, cy = height / 2.0, R = Math.hypot(cx, cy) * (1.05 - .55 * u), L = R * (.18 + .15 * h2);
                double ct = Math.cos(th), st = Math.sin(th);
                n += streak(b, m, cx + ct * R, cy + st * R, cx + ct * (R - L), cy + st * (R - L), .8 + 1.6 * h2, .3, 0xF2EEFF, .45 * fade);
            }
        }
        var mesh = b.build();
        if (mesh == null || n == 0) return;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
    private static double hash01(int i, int salt) { double h = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453; return h - Math.floor(h); }
    /** One streak from (x0, y0) to (x1, y1), {@code w} pixels thick at its widest (at share {@code at} of the way), tapering to points at both ends:
     *  a long diamond, bright at the waist, fading to nothing at the tips. */
    private static int streak(com.mojang.blaze3d.vertex.BufferBuilder b, org.joml.Matrix4f m, double x0, double y0, double x1, double y1, double w, double at, int rgb, double alpha) {
        double dx = x1 - x0, dy = y1 - y0, l = Math.hypot(dx, dy);
        if (l < 1 || alpha <= .01) return 0;
        float mx = (float) (x0 + dx * at), my = (float) (y0 + dy * at), nx = (float) (-dy / l * w), ny = (float) (dx / l * w);
        int r = rgb >> 16 & 255, gr = rgb >> 8 & 255, bl = rgb & 255, a = (int) (Math.min(1, alpha) * 255);
        b.addVertex(m, (float) x0, (float) y0, 0).setColor(r, gr, bl, 0);
        b.addVertex(m, mx - nx, my - ny, 0).setColor(r, gr, bl, a);
        b.addVertex(m, (float) x1, (float) y1, 0).setColor(r, gr, bl, 0);
        b.addVertex(m, mx + nx, my + ny, 0).setColor(r, gr, bl, a);
        return 1;
    }
    static final int SKIM_BEAT = 6, HOME_TICKS = 36;
    /** Ticks the wide flies in to the shoulder before the player aims (B5 - SETTLE .. B5). */
    static final double SETTLE = 30;
    /** The stabs in the close shot (owner, 2026-11-23: anime impact frames, "xing xing xing"): attack ticks of each, closer and closer together. */
    static final int[] STABS = {A4 + 6, A4 + 13, A4 + 19, A4 + 24, A4 + 28, A4 + 31, A4 + 34, A4 + 36};
    /** Which stab is flashing now (-1 none): each holds its inked frame a tick and a half. */
    static int stabAt(double c) { for (int i = 0; i < STABS.length; i++) if (c >= STABS[i] && c < STABS[i] + 1.5) return i; return -1; }
    /** The stab's impact frame: white on black, then black on white, by turns. */
    /** The skewering as an anime censor shot (owner, 2026-11-24): the whole close shot in two tones, nothing of the world left, only the creature
     *  and the swords driven into it, black on white, flipped to white on black on each stab. */
    static boolean censorBeat(Frame f) {
        return f != null && f.finisher() != null && GodWandConfig.CLIENT.impactFrames && directing() && f.attackAge() >= A4 && f.attackAge() < A5;
    }
    /** Chroma-key backdrop only when the vanilla post chain owns depth; under a shader pack deferred geometry lacks scene depth so Sobel ink runs instead. */
    static boolean censor(Frame f) {
        return censorBeat(f) && GatePostFx.ready() && !AtomicPostFx.shaderPackActive();
    }
    /** Ink uniform during the censor beat: chroma-key (7/8) in vanilla, Sobel manga ink (2/1) under shader packs, or 0 if post-FX disabled. */
    static float censorInk(boolean chromaKey, boolean shaderInkReady, boolean flipped) {
        if (chromaKey) return flipped ? 8 : 7;
        return shaderInkReady ? (flipped ? 1 : 2) : 0;
    }
    /** Whether the censor frame is flipped (white on black) now (owner, 2026-11-24): on the very tick a sword goes in, never even - about half the hits a
     *  short flip, every fourth a longer one, some a double (flip, back, flip again), the rest none - so the flicker stutters like the drawn kind. */
    static boolean censorFlip(double c) {
        for (int j = 0; j < SwordRainDraw.CENSOR_SWORDS; j++) {
            double t = c - SwordRainDraw.censorHitAt(j), h = SwordRainDraw.censorHash(j, 471);
            if (t < 0) break;
            // Owner, 2026-11-24: too much flicker - one hit in four flips, briefly, and only every other one of those a little longer.
            if (h < .75) continue;
            double len = j % 2 == 0 ? .7 : .3;
            if (t < len) return true;
        }
        return false;
    }
    /** The censor shot's slashes: on most hits one or two thin white cuts drawn right across the frame, tapered at both ends, a thin dark edge so
     *  they read on the white frames too; each lives a tick and a half, thinning away. */
    static void censorSlashes(GuiGraphics g, double c, int width, int height) {
        var m = g.pose().last().pose();
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        double R = Math.hypot(width, height);
        int n = 0;
        for (int j = 0; j < SwordRainDraw.CENSOR_SWORDS; j++) {
            double t = c - SwordRainDraw.censorHitAt(j);
            if (t < 0) break;
            if (t > 1.5 || SwordRainDraw.censorHash(j, 472) < .35) continue;
            int lines = SwordRainDraw.censorHash(j, 473) < .4 ? 2 : 1;
            for (int l = 0; l < lines; l++) {
                double th = (SwordRainDraw.censorHash(j * 2 + l, 474) - .5) * 1.4 + (l == 1 ? .5 : 0);
                double cx = width * (.3 + .4 * SwordRainDraw.censorHash(j * 2 + l, 475)), cy = height * (.3 + .4 * SwordRainDraw.censorHash(j * 2 + l, 476));
                double dx = Math.cos(th) * R, dy = Math.sin(th) * R, w = (2.5 + 3.5 * SwordRainDraw.censorHash(j, 477)) * (1 - t / 1.5) * width / 640.0;
                n += streak(b, m, cx - dx, cy - dy, cx + dx, cy + dy, w + 1.2 * width / 640.0, .5, 0x000000, .8);
                n += streak(b, m, cx - dx, cy - dy, cx + dx, cy + dy, w, .5, 0xFFFFFF, 1);
            }
        }
        var mesh = b.build();
        if (mesh == null || n == 0) return;
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.disableCull();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull(); RenderSystem.disableBlend();
    }
    /** Impact frames cutting into and out of the censor shot (owner, 2026-11-24: smoother cuts): the two ticks before it, the outgoing shot in
     *  ink, black on white then white on black; the two after it, the next shot white on black then black on white. 0 outside them. */
    static float censorCut(Frame f) {
        if (f == null || f.finisher() == null || !GodWandConfig.CLIENT.impactFrames || !directing()) return 0;
        double c = f.attackAge();
        if (c >= A4 - 2 && c < A4) return c < A4 - 1 ? 2 : 1;
        if (c >= A5 && c < A5 + 2) return c < A5 + 1 ? 1 : 2;
        return 0;
    }
    static float stabInk(Frame f) {
        if (f == null || !GodWandConfig.CLIENT.impactFrames || !directing()) return 0;
        int i = stabAt(f.attackAge());
        return i < 0 ? 0 : i % 2 == 0 ? 1 : 2;
    }  // owner, 2026-11-23: back to the player slowly
    static double recoil;
    /** On the impact frames of 開天's blows: thick ink strokes bursting out from the centre (the drawn speed burst of an anime impact frame). */
    static void impactLines(GuiGraphics g, Frame f, int width, int height) {
        double c = f.attackAge();
        int k = -1, stab = stabAt(c);
        for (int i = 0; i < IMPACTS.length; i++) if (c >= IMPACTS[i] && c < IMPACTS[i] + 4) k = i;
        if (k < 0 && stab < 0 || !GodWandConfig.CLIENT.impactFrames) return;
        // On a stab's frame the strokes take the tone opposite its ground, and burst from a point off the centre that moves stab to stab.
        int tone = stab < 0 ? 0x140A00 : stab % 2 == 0 ? 0xFFFFFF : 0x000000;
        if (stab >= 0) k = stab;
        var m = g.pose().last().pose();
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        double cx = width * (stab < 0 ? .5 : .35 + .3 * hash01(stab, 61)), cy = height * (stab < 0 ? .5 : .38 + .24 * hash01(stab, 62)), R = Math.hypot(width / 2.0, height / 2.0);
        double t = stab < 0 ? c - IMPACTS[k] : c - STABS[stab];
        int n = 0;
        for (int i = 0; i < 44; i++) {
            double th = hash01(i + k * 50, 31) * Math.PI * 2, r0 = R * (.32 + .3 * hash01(i, 32) - .05 * t), r1 = R * 1.05;
            n += streak(b, m, cx + Math.cos(th) * r0, cy + Math.sin(th) * r0, cx + Math.cos(th) * r1, cy + Math.sin(th) * r1, 2 + 6 * hash01(i, 33), .8, tone, .85);
        }
        var mesh = b.build();
        if (mesh == null || n == 0) return;
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        RenderSystem.disableBlend();
    }
    /** How far the last shot has glided home, 0..1: in and out very gently (smootherstep). */
    static double homeEase(double home) { double u = Math.max(0, Math.min(1, home / HOME_TICKS)); return u * u * u * (u * (u * 6 - 15) + 10); }
    /** The field of view while the director has the screen (owner, 2026-11-23: a wide personal FOV such as Quake Pro spoils the shots): every
     *  shot is framed on a 70 degree lens whatever the player's setting, the shots' own zooms kept; gliding home it eases back to theirs. */
    public static double fov(double fov, float delta) {
        var client = Minecraft.getInstance();
        if (!active()) return fov;
        var f = SwordRainRenderer.localFrame(delta);
        double user = client.options.fov().get();
        if (f == null || user <= 1) return fov;
        // Into the aiming view the lens eases to the player's own with the camera (owner, 2026-11-26: it snapped to theirs when the aim began).
        double home = f.attackAge() < 0 ? homeEase((f.age() - (B5 - SETTLE)) / SETTLE * HOME_TICKS) : homeEase(f.attackAge() - (FINISH_TO - HOME_TICKS));
        double target = 70 + (user - 70) * home;
        return fov * target / user;
    }
    /** A bite of {@code size} that snaps in at t = 0 and eases back over twelve ticks. */
    private static double kick(double t, double size) { return t < 0 || t > 12 ? 0 : size * (t < 1.5 ? t / 1.5 : 1 - ease((t - 1.5) / 10.5)); }

    public static void render(GuiGraphics graphics, DeltaTracker timer) {
        float partial = timer.getGameTimeDeltaPartialTick(false);
        var client = Minecraft.getInstance();
        var f = SwordRainRenderer.localFrame(partial);
        if (menuOpen(client) || !present(client, f)) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        // The letterbox, alive with the cut (owner, 2026-11-23: dynamic black bars).
        double bar = directing() ? bars(f) : 0;
        SwordRainRenderer.bar = (float) bar;
        int bh = (int) Math.round(height * bar);
        // Everything drawn into the picture lies under the bars, always (owner, 2026-11-29: some shots' lines ran over them, some under).
        speedLines(graphics, f, width, height, bh);
        if (directing() && !censorBeat(f)) impactLines(graphics, f, width, height);
        if (censorBeat(f)) censorSlashes(graphics, f.attackAge(), width, height);
        if (bh > 0) { graphics.fill(0, 0, width, bh, 0xFF020103); graphics.fill(0, height - bh, width, height, 0xFF020103); }
        // The hit itself (art review, 2026-11-26: no single moment hit): a white flash over everything as each blade goes in, gone in a few ticks.
        for (int i = 0; i < IMPACTS.length; i++) {
            double t = f.attackAge() - IMPACTS[i];
            if (t < 0 || t >= 4 || !GodWandConfig.CLIENT.impactFrames) continue;
            int a = (int) (255 * (i == 0 ? .9 : .55) * Math.pow(1 - t / 4, 1.6));
            if (a > 0) graphics.fill(0, 0, width, height, a << 24 | 0xFFF6E4);
        }
        if (f.phase() == WAIT) {
            String hint = Component.translatable("message.godwand.sword_command").getString(), stop = Component.translatable("message.godwand.sword_cancel").getString();
            graphics.drawString(client.font, hint, (width - client.font.width(hint)) / 2, height - 62, 0xFFFFE7A8, true);
            graphics.drawString(client.font, stop, (width - client.font.width(stop)) / 2, height - 50, 0xFFB8B0A0, true);
        }
        // The sword into the lens: the frame breaks for three ticks (the cut to the next shot).
        double lens = f.attackAge() - SwordRainDraw.LENS_HIT;
        if (lens >= 0 && lens < SwordRainDraw.TUMBLE && directing()) shatter(graphics, width, height, lens);
        double k = kaitian(f, true, GodWandConfig.CLIENT.impactFrames);
        if (k <= 0) return;
        // One stamp, big and hard (owner, 2026-11-27): thrown at the screen oversized and slammed down, shaking as it lands, an echo of it
        // bursting outward and fading behind.
        double t = f.attackAge() - KAITIAN_FROM;
        int full = (int) (width * .9), h = full * KAITIAN_H / KAITIAN_W, cx = width / 2, cy = height / 2;
        double pop = 1 + .7 * Math.pow(Math.max(0, 1 - t / 2.5), 2);
        int jx = t < 3 ? (int) ((hash01((int) (t * 4), 31) - .5) * width * .02 * (1 - t / 3)) : 0, jy = t < 3 ? (int) ((hash01((int) (t * 4), 32) - .5) * height * .02 * (1 - t / 3)) : 0;
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        if (t >= .5 && t < 5) {
            double echo = 1 + .5 * (t - .5) / 4.5;
            int w = (int) (full * echo), hh = (int) (h * echo);
            graphics.setColor(1, 1, 1, (float) (k * .4 * (1 - (t - .5) / 4.5)));
            graphics.blit(KAITIAN, cx - w / 2, cy - hh / 2, w, hh, 0, 0, KAITIAN_W, KAITIAN_H, KAITIAN_W, KAITIAN_H);
        }
        int w = (int) (full * pop), hh = (int) (h * pop);
        graphics.setColor(1, 1, 1, (float) k);
        // Settled, it is drawn in the world behind the blade instead, which then comes down over it.
        if (t < KAITIAN_SETTLED) graphics.blit(KAITIAN, cx - w / 2 + jx, cy - hh / 2 + jy, w, hh, 0, 0, KAITIAN_W, KAITIAN_H, KAITIAN_W, KAITIAN_H);
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
