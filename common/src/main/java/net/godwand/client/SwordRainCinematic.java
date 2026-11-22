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

import static net.godwand.client.FugaCinematic.look;
import static net.godwand.skill.SwordRainSequence.*;

/** Directed camera, input locks, sneak/ESC handling, the WAIT hint and the 開天 impact frame of Sword Rain (storyboard v1). */
public final class SwordRainCinematic {
    private SwordRainCinematic() {}

    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int WAIT = Phase.WAIT.ordinal(), ATTACKING = Phase.ATTACK.ordinal();
    /** Attack ticks during which 開天 is stamped on the screen: the blade is about to land. */
    static final int KAITIAN_FROM = 172, KAITIAN_TO = 181;
    private static final ResourceLocation KAITIAN = ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/kaitian.png");
    private static final int KAITIAN_W = 512, KAITIAN_H = 256;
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
        /** At least {@code clear} blocks above the ground at {@code q}. */
        Vec3 above(Vec3 q, double clear) {
            double g = ground == null ? a.y : ground.y(q.x, q.z);
            return Double.isFinite(g) && q.y < g + clear ? new Vec3(q.x, g + clear, q.z) : q;
        }
        /** Horizontal unit from the finisher point back toward the caster. */
        Vec3 home() { Vec3 d = new Vec3(a.x - p.x, 0, a.z - p.z); return d.lengthSqr() < 1e-6 ? fw.scale(-1) : d.normalize(); }
    }
    interface Path { AtomicCinematic.Pose at(Rig g, double u, double t); }
    /** A shot: from tick t0 to t1 (build ticks for BUILD, ticks after the command for ATTACK), its camera as a function of progress u (0..1) and time t. */
    record Cut(String name, int t0, int t1, double lens, Path path) {}
    private static double ease(double u) { return u * u * (3 - 2 * u); }

    static final List<Cut> BUILD = List.of(
            // Close on the face and the joined hands, square on, pushing in slowly (reference 05).
            new Cut("B1 hand seal", B1, B2, .7, (g, u, t) -> look(g.rel(g.c(), 2.3 - .6 * ease(u), .15, 1.45), g.c().add(0, 1.3, 0))),
            // From the ground under them, looking up as they rise into the shaft of light and the dial writes itself above (reference 04).
            new Cut("B2 rise and the dial", B2, B3, 1.1, (g, u, t) -> look(g.above(g.rel(g.a(), 7 + 7 * u, 2, .4), .6), g.c().add(0, 2 + 20 * ease(u), 0))),
            // Round them close as the rings of master swords appear (reference 02).
            new Cut("B3 vortex", B3, B4, .95, (g, u, t) -> {
                double th = Math.PI * 1.3 * u - .4;
                Vec3 o = g.c().add(g.fw().scale(Math.cos(th) * 7.5)).add(g.r().scale(Math.sin(th) * 7.5)).add(0, 1.8 - .6 * u, 0);
                return look(o, g.c().add(0, 1, 0));
            }),
            // Square on from far below on a long lens: the caster small in the light, the wall of swords filling the sky behind (reference 03).
            new Cut("B4 wall of swords", B4, B5, .45, (g, u, t) -> look(g.above(g.rel(g.a(), 62 - 8 * u, 0, 1.5), 1.5), g.c().add(0, 10 + 4 * u, 0))),
            // Very wide from the ground, drifting sideways, the field of swords overhead turning point-down (reference 04).
            new Cut("B5 the field takes aim", B5, BUILD_TICKS, 1.15, (g, u, t) -> look(g.above(g.rel(g.a(), 52, 26 - 14 * u, 1.2), 1.2), g.rel(g.a(), 8, 0, 34))));

    static final List<Cut> ATTACK = List.of(
            // Side on at the shoulder as the arm goes out (reference 07).
            new Cut("A1 command", A1, A2, .75, (g, u, t) -> look(g.rel(g.c(), 1.2 + .3 * u, 3.2, 1.5), g.rel(g.c(), .9, 0, 1.3))),
            // On the ground in the field looking up into the rain (reference 01).
            new Cut("A2 rain from below", A2, A3, 1.1, (g, u, t) -> {
                Vec3 o = g.above(g.rel(g.a(), 30 + 6 * u, -4, 0), 1);
                return look(o, o.add(g.fw().scale(-40)).add(0, 38, 0));
            }),
            // Low and sideways across the land as the swords strike round the lens (reference 08).
            new Cut("A3 low track", A3, A4, .9, (g, u, t) -> {
                Vec3 o = g.above(g.rel(g.a(), 40, -30 + 60 * u, 0), 2.5);
                return look(o, o.add(g.r().scale(20)).add(g.fw().scale(8)).add(0, 1.5, 0));
            }),
            // Close on the one 開天 is meant for, pinned by swords (references 09, 10).
            new Cut("A4 the target", A4, A5, .8, (g, u, t) -> look(g.above(g.p().add(g.home().scale(9 - 2 * u)).add(g.r().scale(3)).add(0, 3.5, 0), 2), g.p().add(0, 1.2, 0))),
            // Wide and low as the wave of impacts sweeps the field (reference 11).
            new Cut("A5 impact wave", A5, A6, 1.0, (g, u, t) -> look(g.above(g.rel(g.a(), 50, -70 + 10 * u, 3), 3), g.rel(g.a(), 60, 10, 4))),
            // Following the arm as the last swords run up in ribbons (reference 12).
            new Cut("A6 streams", A6, F1, .9, (g, u, t) -> look(g.rel(g.c(), 6, 4, .5 + 2 * u), g.c().add(0, 4 + 14 * ease(u), 0))),
            // Under the giant sword, looking up along its blade as it forms in the torn cloud (reference 13).
            new Cut("F1 giant sword", F1, F2, .75, (g, u, t) -> { Vec3 mid = giantMid(g); return look(g.above(mid.add(giantFace(g).scale(150 - 20 * u)).add(0, -70, 0), 2), mid); }),
            // Very far off: the caster tiny, the giant blade and its two flanks starting to fall (reference 06).
            new Cut("F2 wide fall", F2, F3, .55, (g, u, t) -> look(g.above(g.rel(g.a(), -55 - 8 * u, -30, 10), 4), g.a().add(giantMid(g)).scale(.5))),
            // The blade comes straight down at the lens; it holds as 開天 is stamped.
            new Cut("F3 開天", F3, F4, .7, (g, u, t) -> look(g.above(g.p().add(g.home().scale(45)).add(giantSide(g).scale(30)).add(0, 4, 0), 3), SwordRainDraw.giantTip(g.f()))),
            // Thrown back and up by the blast (reference 11).
            new Cut("F4 impact", F4, FINISH_TO, 1.1, (g, u, t) -> {
                double k = 1 - Math.pow(1 - u, 3);
                return look(g.above(g.p().add(g.home().scale(20 + 55 * k)).add(0, 6 + 26 * k, 0), 3), g.p().add(0, 5, 0));
            }));

    /** Middle of the giant sword's blade, and a horizontal unit across it (to look at its whole length from the side). */
    private static Vec3 giantMid(Rig g) { return SwordRainDraw.giantTip(g.f()).subtract(SwordRainDraw.giantAxis(g.f()).scale(SwordRainDraw.GIANT_LENGTH * .5)); }
    /** Out of the giant blade's broad face (the camera there sees its width, not its edge). */
    private static Vec3 giantFace(Rig g) { Vec3 f = giantSide(g).cross(SwordRainDraw.giantAxis(g.f())); return f.y < 0 ? f.scale(-1).normalize() : f.normalize(); }
    private static Vec3 giantSide(Rig g) { Vec3 s = SwordRainDraw.giantAxis(g.f()).cross(UP); return s.lengthSqr() < 1e-6 ? g.r() : s.normalize(); }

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
        Cut c = cutAt(build ? BUILD : ATTACK, t);
        double u = Mth.clamp((t - c.t0()) / (double) (c.t1() - c.t0()), 0, 1);
        return c.path().at(g, u, t);
    }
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

    /** The director owns the screen (crosshair, hand and toasts hidden). */
    public static boolean active() {
        var client = Minecraft.getInstance();
        var f = SwordRainRenderer.localFrame(0);
        return present(client, f) && !menuOpen(client) && directing() && directed(f);
    }
    /** The caster is held in the air for the whole cast; the server pins them too. */
    public static boolean movementLocked() { return present(Minecraft.getInstance(), SwordRainRenderer.localFrame(0)); }
    /** While the director has the view the mouse turns nothing; in WAIT the player aims 開天. */
    public static boolean rotationLocked() { return active(); }

    public static void tick(Minecraft client) {
        var f = SwordRainRenderer.localFrame(0);
        if (!present(client, f)) { if (f == null) reset(); return; }
        double age = f.age(), cmd = f.attackAge();
        if (beatCast != f.startedAt()) { beatCast = f.startedAt(); lastAge = age; lastCmd = cmd; sneakHeld = true; if (age < 6) GodWandCinematicEngine.addTrauma(.3f, 10); }
        if (lastAge < BANG && age >= BANG) GodWandCinematicEngine.addTrauma(.8f, 16);
        if (lastAge < B5 && age >= B5) GodWandCinematicEngine.addTrauma(.3f, 14);
        if (lastCmd < 0 && cmd >= 0) GodWandCinematicEngine.addTrauma(.6f, 14);
        // The rain is felt the whole time it falls, hardest when it is thickest.
        if (cmd >= A2 && cmd < A6 && (int) cmd % 3 == 0) GodWandCinematicEngine.addTrauma((float) (.1 + .14 * Math.min(1, (cmd - A2) / (A5 - A2))), 6);
        if (lastCmd < F2 && cmd >= F2) GodWandCinematicEngine.addTrauma(.3f, 20);
        if (lastCmd < IMPACTS[0] && cmd >= IMPACTS[0]) GodWandCinematicEngine.addTrauma(1f, 30);
        for (int k = 1; k < IMPACTS.length; k++) if (lastCmd < IMPACTS[k] && cmd >= IMPACTS[k]) GodWandCinematicEngine.addTrauma(.85f, 24);
        lastAge = age; lastCmd = cmd;
        if (directing() && !menuOpen(client) && directed(f)) GodWandCinematicEngine.setFovPunch((float) lens(f), 2);
        // A held use button is one click: holding it does not give the command the instant the wait begins.
        if (f.phase() == 0) client.options.keyUse.setDown(false);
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
        return true;
    }

    public static void reset() { cast = cancelSent = beatCast = Long.MIN_VALUE; skipped = false; SwordRainRenderer.ink = 0; }

    public static AtomicCinematic.Pose camera(float delta, Vec3 vanilla, float vanillaYaw, float vanillaPitch) {
        var f = SwordRainRenderer.localFrame(delta);
        // The 開天 ink for the post chain, set every frame before the world is drawn (inverted every other tick for the first six).
        double k = kaitian(f, true, GodWandConfig.CLIENT.impactFrames);
        SwordRainRenderer.ink = k > 0 && f.attackAge() < KAITIAN_FROM + 4 ? ((int) f.attackAge() % 2 == 0 ? 1 : 2)
                : f != null && f.phase() == 0 && f.age() >= BANG && f.age() < BANG + 2 && GodWandConfig.CLIENT.impactFrames ? 1 : impactInk(f);
        if (!active()) return null;
        var level = Minecraft.getInstance().level;
        return cameraFor(f, (x, z) -> level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)));
    }

    /** Gold impact frames (ink 5 then 6) for the first ticks of each blade of 開天 landing. */
    static float impactInk(Frame f) {
        if (f == null || !GodWandConfig.CLIENT.impactFrames) return 0;
        for (int at : IMPACTS) { double t = f.attackAge() - at; if (t >= 0 && t < 3) return (int) t % 2 == 0 ? 5 : 6; }
        return 0;
    }

    /** HUD: the WAIT hint, and 開天 stamped over the frame. */
    public static void render(GuiGraphics graphics, DeltaTracker timer) {
        float partial = timer.getGameTimeDeltaPartialTick(false);
        var client = Minecraft.getInstance();
        var f = SwordRainRenderer.localFrame(partial);
        if (menuOpen(client) || !present(client, f)) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        if (f.phase() == WAIT) {
            String hint = Component.translatable("message.godwand.sword_command").getString(), stop = Component.translatable("message.godwand.sword_cancel").getString();
            graphics.drawString(client.font, hint, (width - client.font.width(hint)) / 2, height - 62, 0xFFFFE7A8, true);
            graphics.drawString(client.font, stop, (width - client.font.width(stop)) / 2, height - 50, 0xFFB8B0A0, true);
        }
        double k = kaitian(f, true, GodWandConfig.CLIENT.impactFrames);
        if (k <= 0) return;
        double pop = 1 + .25 * Math.max(0, 1 - (f.attackAge() - KAITIAN_FROM) / 4);
        int w = (int) (width * .62 * pop), h = w * KAITIAN_H / KAITIAN_W, x = (width - w) / 2, y = (height - h) / 2;
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        graphics.setColor(1, 1, 1, (float) k);
        graphics.blit(KAITIAN, x, y, w, h, 0, 0, KAITIAN_W, KAITIAN_H, KAITIAN_W, KAITIAN_H);
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
