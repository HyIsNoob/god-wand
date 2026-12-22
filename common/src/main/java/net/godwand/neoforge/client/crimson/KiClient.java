package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import com.mojang.math.Axis;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.skill.KiServer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static java.lang.Math.*;

/** Client side of the ki kit (mode 13): every visual, the two cutscene cameras, poses and the dodge body moves. */
public final class KiClient {
    private static final Minecraft mc = Minecraft.getInstance();
    private static int clock;
    private static final int SPHERE_RECOVERY = 119;
    /** Crater walls keep their priority this long after the camera returns. */
    private static final int CRATER_SETTLE = 60;
    private static Object world;

    static final class Cue {
        final Fx f;
        final int start;
        int fade = -1;
        Vec3[] sources;
        long seed;
        Trail trail;
        int orbitSide;
        double exitLift;
        double farBack = -1, farUp;
        Cue previousDodge;
        /** Dodge as drawn. Leaning back into a block hides the belly, so it becomes a crouch. */
        int style;
        final double side;
        final List<Echo> echoes = new ArrayList<>();
        Fx pendingImpact;
        List<Fragment> fragments;
        Cue(Fx f) { this.f = f; style = f.data() & 7; side = (f.data() & KiServer.MIRROR) == 0 ? 1 : -1; start = clock - f.age(); seed = f.source() * 31L + f.pos().hashCode(); }
        boolean gathering() {
            return f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB && f.angle() == KiServer.GATHERING;
        }
        double age(float pt) {
            double age = clock - start + pt;
            return gathering() ? min(age, KiServer.BOMB_AIM) : age;
        }
    }
    /** Sample displacement once per tick, not per frame. Recent travel pulls the
     * lower strands, the slower history keeps the crest moving after a stop. */
    static final class Trail {
        Vec3 last, previous = Vec3.ZERO, drag = Vec3.ZERO;
        double landing, previousLanding;
        boolean falling;
        final Vec3[] path = new Vec3[15];

        // A mote remains at the interpolated position where it was shed.
        // Advancing its age with the render clock keeps it still between ticks.
        Vec3 origin(Vec3 foot, double age, float pt) {
            if (path[0] == null || age <= 0) return foot;
            double delay = min(path.length-1.001, age+1-pt);
            int i = (int) delay;
            return path[i].lerp(path[i+1],delay-i);
        }

        void advance(Vec3 pos, boolean grounded) {
            Vec3 step = last == null ? Vec3.ZERO : pos.subtract(last);
            if (last == null || step.lengthSqr()>4) Arrays.fill(path,pos);
            else {
                System.arraycopy(path,0,path,1,path.length-1);
                path[0] = pos;
            }
            last = pos;
            if (step.lengthSqr() > 4) {
                previous = drag = Vec3.ZERO;
                landing = previousLanding = 0;
                falling = false;
                return;
            }
            previous = drag;
            Vec3 target = step.scale(-3.25);
            if (target.lengthSqr() > 1.69) target = target.normalize().scale(1.3);
            drag = drag.lerp(target, .34);
            previousLanding = landing;
            landing = falling && grounded ? 1 : landing * .76;
            falling = !grounded && step.y < -.13;
        }

        Vec3 offset(float pt) {
            return previous.lerp(drag, pt);
        }
    }

    /** World-space displacement at shoulder height, plus the rotation of the flow. */
    public record Flow(Vec3 drag, Vec3 tilt, double spin, double landing) {
        static final Flow STILL = new Flow(Vec3.ZERO, Vec3.ZERO, 0, 0);
    }

    /** Ticks a dodge takes to grow out of the one before it. */
    private static final double CHAIN = 4.2;

    // The evasive beat comes early. Hold clearance, then let weight settle back
    // through the feet instead of reversing the whole pose at constant speed.
    static double dodgeWeight(int type, double t) {
        double plant = type == 3 || type == 6 ? 3.3 : type == 5 ? 3.1 : 2.9;
        return ease(0,plant,t)*(1-ease(type == 6 ? 7.2 : type == 7 ? 6.8 : 5.1, 10.9,t));
    }

    static double dodgeTurn(int type, double t) {
        // Slip past the attack without turning our back on the attacker.
        if (type == 7) return 2 * PI * ease(.2, 9.6, t);
        double angle = switch (type) { case 1 -> .5; case 2 -> -.5; case 4 -> 1.2; case 5 -> -.85; default -> 0; };
        return angle * ease(0, 3.2, t) * (1 - ease(5, 10.9, t));
    }

    private static Vec3 dodgeTilt(Vec3 front, int type, double side, double t) {
        double k = dodgeWeight(type, t);
        return switch (type) {
            case 0 -> front.scale(-.61*k).add(0,-.36*k,0);
            case 1, 2 -> new Vec3(-front.z,0,front.x).scale((type==1 ? -.62 : .62)*k).add(0,-.3*k,0);
            case 3 -> front.scale(.3*k).add(0,-.62*k,0);
            case 4 -> front.scale(-.16*k).add(0,-.07*k,0);
            case 6 -> new Vec3(-front.z,0,front.x).scale(-.48*side*weave(t)*k).add(front.scale(.2*k)).add(0,-.5*k,0);
            case 5 -> front.cross(UP).scale(-.24*k).subtract(front.scale(.18*k)).add(0,-.15*k,0);
            default -> Vec3.ZERO;
        };
    }

    private static double turnWithFollowThrough(Cue d, float pt) {
        double t = d.age(pt), turn = dodgeTurn(d.style, t) * (d.style == 2 ? 1 : d.side);
        Cue previous = d.previousDodge;
        if (previous == null || t >= CHAIN) return turn;
        double last = dodgeTurn(previous.style, previous.age(pt)) * (previous.style == 2 ? 1 : previous.side);
        // A finished spin is the starting stance again, not a turn to unwind.
        last = net.minecraft.util.Mth.wrapDegrees(toDegrees(last)) * PI / 180;
        return last + (turn-last)*ease(0,CHAIN,t);
    }

    // Vanilla turns the pelvis towards lateral velocity. Keep the stance
    // open to the attacker and counter-rotate the head to preserve aim.
    static double slipYaw(int type, double age, double headDelta) {
        if (type == 4 || type == 5) return -.58*max(-85,min(85,headDelta))*dodgeWeight(type,age);
        if (type != 1 && type != 2) return 0;
        return -.77*max(-85,min(85,headDelta))*dodgeWeight(type,age);
    }

    private static double hipCorrection(Player p, Cue d, float pt) {
        double body = net.minecraft.util.Mth.rotLerp(pt,p.yBodyRotO,p.yBodyRot);
        double head = net.minecraft.util.Mth.rotLerp(pt,p.yHeadRotO,p.yHeadRot);
        double delta = net.minecraft.util.Mth.wrapDegrees(head-body);
        double age = d.age(pt), turn = slipYaw(d.style,age,delta);
        Cue prev = d.previousDodge;
        if (prev == null || age >= CHAIN) return turn;
        double old = slipYaw(prev.style,prev.age(pt),delta);
        return old+(turn-old)*ease(0,3,age);
    }

    private static Flow flow(Cue c, Player player, float pt) {
        if (c == null || c.trail == null || inCut(c, pt)) return Flow.STILL;
        var trail = c.trail;
        var dodge = dodges.get(player.getId());
        Vec3 tilt = Vec3.ZERO;
        double spin = 0;
        if (dodge != null && dodge.age(pt) < 12) {
            double t = dodge.age(pt);
            Vec3 front = Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot));
            tilt = dodgeTilt(front, dodge.style, dodge.side, t);
            if (dodge.previousDodge != null && t < 3) {
                Cue previous = dodge.previousDodge;
                tilt = dodgeTilt(front, previous.style, previous.side, previous.age(pt)).lerp(tilt, ease(0,3,t));
            }
            spin = turnWithFollowThrough(dodge, pt);
        } else if (charges.containsKey(player.getId()) || beams.containsKey(player.getId())) {
            // Follow the turning shoulders, not the camera orbit or a stale world direction.
            Vec3 front = Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot));
            var charge = charges.get(player.getId());
            var beam = beams.get(player.getId());
            double brace = beam != null ? 1-ease(0,3,beam.age(pt)) : ease(0,12,charge.age(pt));
            spin = .84*brace;
            tilt = front.scale(.075*brace);
        }
        return new Flow(trail.offset(pt), tilt, spin,
                trail.previousLanding + pt * (trail.landing - trail.previousLanding));
    }

    private static final Map<Integer, Cue> charges = new HashMap<>(), beams = new HashMap<>(), instincts = new HashMap<>(),
            bombs = new HashMap<>(), dodges = new HashMap<>();
    private static final List<Cue> marks = new ArrayList<>();
    private record Afterglow(Vec3 at, int start, double size, int tint) {}
    private static Afterglow embers;
    private static CameraType savedCamera;

    private KiClient() {}

    // ---------------------------------------------------------------- state

    private static int rearShoulder;

    static void reset() {
        rearShoulder = 0;
        opening = null;
        echoWide = echoSlim = null;
        embers = null;
        charges.clear(); beams.clear(); instincts.clear(); bombs.clear(); dodges.clear(); marks.clear();
        world = mc == null ? null : mc.level;
        restoreCamera();
    }
    private static boolean mine(Fx f) { return mc.player != null && f.source() == mc.player.getId(); }

    public static void receive(Fx f) {
        if (world != mc.level) reset();
        if (mc.level == null || mc.player == null) return;
        int id = f.source();
        if (f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB && f.angle() == KiServer.DISMISSED) {
            bombs.remove(id);
            return;
        }
        var c = new Cue(f);
        // Replays resume at server age without repeating the initial sound.
        if (f.age() > 0) {
            switch (f.kind()) {
                case KI_INSTINCT -> instincts.put(id, c);
                case KI_CHARGE -> charges.put(id, c);
                case KI_BEAM -> { charges.remove(id); beams.put(id, c); }
                case KI_BOMB -> {
                    if (f.age() < KiServer.BOMB_THROW) c.sources = gather(f.pos());
                    bombs.put(id, c);
                }
                default -> {}
            }
            return;
        }
        switch (f.kind()) {
            case KI_CHARGE -> { charges.put(id, c); sound(f.pos(), SoundEvents.BEACON_POWER_SELECT, .8f, 1.6f); }
            case KI_CANCEL -> charges.remove(id);
            case KI_BEAM -> {
                Cue charging = charges.remove(id);
                if (charging != null) c.orbitSide = charging.orbitSide;
                beams.put(id, c);
                sound(f.pos(), SoundEvents.BEACON_ACTIVATE, 1.2f, .6f);
                sound(f.pos(), SoundEvents.DRAGON_FIREBALL_EXPLODE, .5f, 1.8f);
            }
            case KI_TELEPORT -> {
                marks.add(c);
                sound(f.pos(), SoundEvents.ILLUSIONER_MIRROR_MOVE, .66f, 1.82f);
                sound(f.pos(), SoundEvents.PLAYER_ATTACK_SWEEP, .76f, 1.38f);
            }
            case KI_INSTINCT -> { instincts.put(id, c); sound(f.pos(), SoundEvents.BEACON_ACTIVATE, 1f, .5f); }
            case KI_END -> { var i = instincts.get(id); if (i != null && i.fade < 0) i.fade = clock; }
            case KI_DODGE -> {
                Cue previous = dodges.put(id, c);
                if (previous != null && previous.age(0) < 11) {
                    previous.previousDodge = null;
                    c.previousDodge = previous;
                }
                marks.add(c);
                sound(f.pos(), SoundEvents.PLAYER_ATTACK_SWEEP, .6f, 1.9f);
            }
            case KI_BOMB -> { c.sources = gather(f.pos()); bombs.put(id, c); sound(f.pos(), SoundEvents.BEACON_AMBIENT, 1.4f, .5f); }
            case KI_BOMB_HIT -> {
                // The server can finish first when the client stalls loading terrain.
                // Keep the impact flash, debris and audio on the rendered contact frame.
                Cue flight = bombs.get(id);
                if (flight != null && flight.age(0) < KiServer.BOMB_IMPACT && flight.f.look().distanceToSqr(f.pos()) < .01)
                    flight.pendingImpact = f;
                else impact(c);
            }
            default -> {}
        }
    }
    private static void impact(Cue c) {
        marks.add(c);
        sound(c.f.pos(), SoundEvents.DRAGON_FIREBALL_EXPLODE, 3f, .5f);
        sound(c.f.pos(), SoundEvents.LIGHTNING_BOLT_THUNDER, 3f, .7f);
    }
    private static void sound(Vec3 at, SoundEvent s, float volume, float pitch) {
        float v = volume * GodWandConfig.CLIENT.soundVolume;
        if (v > 0 && mc.level != null) mc.level.playLocalSound(at.x, at.y, at.z, s, SoundSource.PLAYERS, v, pitch, false);
    }

    /** Leaves, logs, ground and living things around the sphere: where its streams of light come from. */
    private static Vec3[] gather(Vec3 sphere) {
        var out = new ArrayList<Vec3>();
        var rand = new Random(sphere.hashCode());
        Vec3 base = sphere.subtract(0, KiServer.BOMB_HEIGHT, 0);
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 2600 && out.size() < 46; i++) {
            pos.set(base.x + rand.nextInt(65) - 32, base.y + rand.nextInt(25) - 8, base.z + rand.nextInt(65) - 32);
            var state = mc.level.getBlockState(pos);
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(BlockTags.FLOWERS)) out.add(Vec3.atCenterOf(pos));
        }
        for (int i = 0; i < 40; i++) {
            double a = rand.nextDouble() * PI * 2, r = 6 + rand.nextDouble() * 34;
            Vec3 top = base.add(cos(a) * r, 12, sin(a) * r);
            var hit = mc.level.clip(new ClipContext(top, top.subtract(0, 40, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
            if (hit.getType() != HitResult.Type.MISS) out.add(hit.getLocation());
        }
        return out.toArray(new Vec3[0]);
    }

    public static boolean active() {
        return embers != null || !charges.isEmpty() || !beams.isEmpty() || !instincts.isEmpty() || !bombs.isEmpty() || !marks.isEmpty();
    }

    /** The storm above the bomb replaces the sky, clouds included. */
    public static boolean replacesSky() {
        Cue b = localBomb();
        if (light == null || GodWandConfig.CLIENT.liteVfx || b == null || world != mc.level) return false;
        double t = b.age(0);
        return t >= 58 && t < KiServer.BOMB_IMPACT + 62;
    }

    /** The dodge state is running: shots go past this entity instead of hitting it. */
    public static boolean evading(Entity e) {
        Cue c = instincts.get(e.getId());
        return c != null && world == mc.level && c.fade < 0
                && c.age(0) >= KiServer.CUTSCENE && c.age(0) < KiServer.CUTSCENE + c.f.data();
    }

    /** An arrow passing an Instinct caster. Its critical sparks would cover the body and look like a hit. */
    public static boolean slipping(Entity arrow) {
        for (int id : instincts.keySet()) {
            Entity caster = arrow.level().getEntity(id);
            if (caster != null && caster.getBoundingBox().inflate(2.5).contains(arrow.position())) return true;
        }
        return false;
    }

    public static boolean castingWave() {
        return mc.player != null && world == mc.level
                && (charges.containsKey(mc.player.getId()) || beams.containsKey(mc.player.getId()));
    }

    static double waveExit(double age, int life) {
        return max(0, min(1, (age - life + 3) / 9));
    }

    static double wavePose(float pt) {
        var charge = charges.get(mc.player.getId());
        if (charge != null) return ease(0, 9, charge.age(pt));
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : 1 - ease(shot.f.data() - 3, shot.f.data() + 5, shot.age(pt));
    }

    // Use the power in the release packet so a late observer sees the same draw.
    static double waveDraw(Cue cue, double age) {
        boolean fired = cue.f.kind() == Kind.KI_BEAM;
        double power = fired ? cue.f.angle() : age / cue.f.data();
        return ease(0, .85, power) * (fired ? 1 - ease(0, 2.5, age) : 1);
    }

    static double wavePull(float pt) {
        var charge = charges.get(mc.player.getId());
        if (charge != null) return waveDraw(charge, charge.age(pt));
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : waveDraw(shot, shot.age(pt));
    }

    // A short follow-through, with the elbows absorbing the first recoil.
    static double armDrive(double age) {
        double t = max(0, age - 2.5);
        return ease(0, 2.5, age) - .185 * sin(t * .91) * exp(-.36 * t);
    }

    static double thrust(float pt) {
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : armDrive(shot.age(pt)) * wavePose(pt);
    }

    private static Cue localInstinct() { return mc.player == null ? null : instincts.get(mc.player.getId()); }
    private static Cue localBomb() { return mc.player == null ? null : bombs.get(mc.player.getId()); }
    private static boolean inCut(Cue c, float pt) { return c != null && c.age(pt) < KiServer.CUTSCENE; }
    /** Instinct state (after the cutscene) and its fade, 1 = full aura. */
    private static double aura(Cue c, float pt) {
        double t = c.age(pt);
        double on = ease(14, 54, t) * .52 + ease(61, 68, t) * .48;
        on *= 1 - .68 * ease(48, 59, t) * (1 - ease(60, 64, t));
        on *= 1 - .56 * ease(109, 135, t) * (1 - ease(152, 181, t));
        int end = c.f.data() + KiServer.CUTSCENE;
        double fadeAt = c.fade >= 0 ? c.fade - c.start : end;
        return on * (1 - CrimsonSlash.ease(fadeAt, fadeAt + KiServer.FADE, t));
    }
    private static boolean alive(Cue c) {
        double t = c.age(0);
        int end = c.f.data() + KiServer.CUTSCENE;
        double fadeAt = c.fade >= 0 ? c.fade - c.start : end;
        return t < fadeAt + KiServer.FADE;
    }

    /** Local player held still: a cutscene of this kit plays. */
    public static boolean frozen() {
        var b = localBomb();
        return inCut(localInstinct(), 0) || b != null && b.age(0) < KiServer.BOMB_IMPACT;
    }
    /** The crater being meshed. Chunk workers read it, so the tick publishes a finished value. */
    public static volatile Opening opening;

    public record Opening(Vec3 hub, double reach, Vec3 viewer) {
        /** Build order inside the crater. The core is about to be removed, so the walls that stay come first. */
        public double order(Vec3 section) {
            // The camera is on its way back: whatever the player is about to face comes first.
            if (viewer != null) return section.distanceTo(viewer);
            double fromHub = section.distanceTo(hub);
            return fromHub > reach - 28 ? fromHub : 1000 + fromHub;
        }

        /** Squared distance used to sort queued builds. Crater sections go right behind the ones around the lens. */
        public double rank(Vec3 section, double distance) {
            // Vanilla skips its neighbour check under 24 blocks. Stay above that.
            return distance <= 577 || section.distanceTo(hub) >= reach ? distance : 577 + .01 * order(section);
        }
    }

    /** The lens flies far from the player, through sections the player never saw. */
    public static boolean wideShot() { return GodWandConfig.CLIENT.kiCutscene && localBomb() != null; }

    /** Crater sections still waiting for a mesh, counted by the renderer each frame. */
    public static int unmeshed;
    private static double murk, murkBefore;
    private static boolean lifted;
    private static int busyAt;
    private static int rockStart, rockLeft, rockSince;

    /** The server is still removing blocks. Rock near the rim goes last, so count samples until they stop changing. */
    private static boolean carving(Cue b) {
        double hit = b.age(0) - KiServer.BOMB_IMPACT;
        if (hit < 0) rockLeft = -1;
        if (hit < 0 || hit > 88) return false;
        int rock = 0;
        for (int i = 0; i < 160; i++) {
            double y = 1 - 2 * (i + .5) / 160, flat = sqrt(1 - y * y), a = i * 2.39996;
            var state = mc.level.getBlockState(BlockPos.containing(b.f.look().add(
                    new Vec3(cos(a) * flat, y, sin(a) * flat).scale(b.f.width() * (i % 4 == 0 ? .6 : .93)))));
            if (!state.isAir() && state.getFluidState().isEmpty()) rock++;
        }
        if (rockLeft < 0) rockStart = rock;
        if (rock != rockLeft) { rockLeft = rock; rockSince = clock; }
        return hit < 8 || digging(rockStart, rockLeft, clock - rockSince);
    }

    /** A busy server pauses for up to a second between bites. Protected blocks can stay, so the wait has an end. */
    static boolean digging(int start, int left, int quiet) {
        return quiet < (left < start && left * 16 > start ? 20 : 4);
    }
    private static boolean carving;

    /** Dust hides the hollow while its walls are missing, and lets go before the camera returns through it. */
    static double murkStep(double now, int waiting, double hit) {
        double goal = hit < 0 || hit > 98 ? 0 : min(1, waiting / 4.);
        return hit >= 0 && hit < 12 ? 1 : now + max(-.08, min(.2, goal - now));
    }

    // Meshes arrive in batches with short gaps between them. Opening in the first gap let the dust part and close again.
    static boolean lifts(boolean lifted, int quiet, double hit) {
        return hit >= 12 && (lifted || quiet >= 8);
    }

    public static boolean craterSection(BlockPos origin) {
        Opening crater = opening;
        return crater != null && Vec3.atLowerCornerOf(origin).add(8, 8, 8).distanceTo(crater.hub) < crater.reach;
    }

    /** Nanoseconds this frame may spend on crater meshes. Light while the sphere flies, heavy once it bursts. */
    public static long wallBudget(long lastFrame) {
        Cue b = localBomb();
        // A wall meshed while the hole still grows is meshed again a moment later. The fireball and its dust cover the wait.
        if (carving) return 0;
        double hit = b == null ? -1 : b.age(0) - KiServer.BOMB_IMPACT;
        // At two or three frames a second no share of a frame is enough before the dust lifts.
        // One pause is better than opening it on holes. Nothing waits by then on a machine that keeps up.
        return hit > 94 && hit < SPHERE_RECOVERY && unmeshed > 24 ? 2_000_000_000 : wallBudget(lastFrame, hit >= 0);
    }

    // A share of the frame, so a slow machine does not take longer to close the walls than a fast one.
    static long wallBudget(long lastFrame, boolean burst) {
        return burst ? max(12_000_000, min(400_000_000, lastFrame * 3 / 5)) : 4_000_000;
    }

    private static Opening openingCrater() {
        Cue b = localBomb();
        if (b == null || b.fragments == null || b.fragments.isEmpty()) return null;
        double hit = b.age(0) - KiServer.BOMB_IMPACT;
        // Half the diagonal of a section on top of the blast radius.
        if (hit >= SPHERE_RECOVERY + CRATER_SETTLE) return null;
        boolean returning = hit > 80;
        return new Opening(b.f.look(), b.f.width() + (returning ? 38 : 14), returning ? mc.player.getEyePosition() : null);
    }

    public static boolean cutscene() {
        if (!GodWandConfig.CLIENT.kiCutscene) return false;
        var b = localBomb();
        return inCut(localInstinct(), 0) || b != null && b.age(0) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY;
    }

    public static void tick() {
        if (world != mc.level) reset();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        clock++;
        opening = openingCrater();
        murkBefore = murk;
        carving = localBomb() != null && carving(localBomb());
        // Up to three sections may never be drawn at all, behind the lens for one.
        if (carving || unmeshed > 3) busyAt = clock;
        double sinceHit = localBomb() == null ? -1 : localBomb().age(0) - KiServer.BOMB_IMPACT;
        lifted = lifts(lifted, clock - busyAt, sinceHit);
        murk = murkStep(murk, lifted ? 0 : 4, sinceHit);
        if (KiServer.equipped(mc.player)) {
            if (echoWide == null && echoSlim == null) echoModel(mc.player);
            if (light != null && !GodWandConfig.CLIENT.liteVfx) light.prepareStep();
        }
        if (embers != null && clock - embers.start >= 18) embers = null;
        Cue hovering = localBomb();
        if (hovering != null && hovering.age(0) < KiServer.BOMB_IMPACT) mc.player.setDeltaMovement(Vec3.ZERO);
        Cue wave = beams.get(mc.player.getId());
        if (wave != null && wave.age(0) == wave.f.data() && !GodWandConfig.CLIENT.liteVfx) {
            Vec3 origin = muzzle(mc.player, 1);
            double range = wave.f.end() == 1 ? 240 : 160;
            Vec3 hit = beamEnd(mc.player, origin, mc.player.getViewVector(1), range);
            if (hit.distanceTo(origin) < range - .05)
                embers = new Afterglow(hit, clock, wave.f.width(), wave.f.end() == 1 ? 0xbbceff : 0x54caff);
        }
        charges.values().removeIf(c -> c.age(0) > 20 * 30 || gone(c));
        // A caster who only turns the head keeps the old hips, which swings the palms across the chest.
        for (int id : charges.keySet()) if (mc.level.getEntity(id) instanceof LivingEntity caster)
            caster.yBodyRot += .4f * net.minecraft.util.Mth.wrapDegrees(caster.yHeadRot - caster.yBodyRot);
        // The guard faces where the caster looks. Hips left behind at 45 degrees hide one leg behind the other.
        for (int id : instincts.keySet()) if (mc.level.getEntity(id) instanceof LivingEntity caster && readiness(caster, 0) > 0)
            caster.yBodyRot += .3f * readiness(caster, 0) * net.minecraft.util.Mth.wrapDegrees(caster.yHeadRot - caster.yBodyRot);
        beams.values().removeIf(c -> c.age(0) > c.f.data() + 6 || gone(c));
        instincts.values().removeIf(c -> !alive(c) || gone(c));
        bombs.values().removeIf(c -> c.age(0) > KiServer.BOMB_IMPACT + SPHERE_RECOVERY + CRATER_SETTLE
                || c.gathering() && clock - c.start > KiServer.BOMB_AIM + KiServer.AIM_LIMIT + 10);
        dodges.values().removeIf(c -> c.age(0) > 20);
        // The server slides the player during the dodge, so look behind the spot being reached.
        dodges.forEach((id, c) -> {
            if (c.style != 0 || c.age(0) > 4 || !(mc.level.getEntity(id) instanceof LivingEntity dodger)) return;
            Vec3 slide = dodger.position().subtract(dodger.xo, dodger.yo, dodger.zo);
            Vec3 back = dodger.position().subtract(Vec3.directionFromRotation(0, dodger.yBodyRot).scale(.95));
            for (int lead = 0; lead < 4; lead += 3) for (double up : new double[]{.5, 1.4}) {
                BlockPos at = BlockPos.containing(back.add(slide.scale(lead)).add(0, up, 0));
                if (!mc.level.getBlockState(at).getCollisionShape(mc.level, at).isEmpty()) c.style = 3;
            }
        });
        marks.removeIf(c -> c.age(0) > (c.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB_HIT ? 60 : 20));
        // Third person for the dodge state when chosen; give the old view back when it ends.
        var mineInstinct = localInstinct();
        boolean third = mineInstinct != null && !inCut(mineInstinct, 0) && aura(mineInstinct, 0) > .05 && GodWandConfig.CLIENT.instinctCamera == 0;
        if (third && savedCamera == null) { savedCamera = mc.options.getCameraType(); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); }
        else if (!third) restoreCamera();
        if (inCut(mineInstinct, 0)) {
            float yaw = (float) toDegrees(atan2(-mineInstinct.f.look().x, mineInstinct.f.look().z));
            mc.player.setYRot(yaw); mc.player.yRotO = yaw; mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.yHeadRot = mc.player.yHeadRotO = yaw;
            mc.player.setXRot(0); mc.player.xRotO = 0;
        }
        var rand = mc.level.getRandom();
        for (var c : instincts.values()) {
            Entity e = mc.level.getEntity(c.f.source());
            if (!(e instanceof Player p)) continue;
            if (c.trail == null) c.trail = new Trail();
            c.trail.advance(p.position(), p.onGround());
            double t = c.age(0);
            if ((int) t == 2) sound(p.position(), SoundEvents.DRAGON_FIREBALL_EXPLODE, .8f, .6f);
            if ((int) t == 44) sound(p.position(), SoundEvents.BEACON_POWER_SELECT, 1.2f, .5f);
            if ((int) t == 118) sound(p.position(), SoundEvents.LIGHTNING_BOLT_THUNDER, .9f, 1.6f);
            if ((int) t == 160) sound(p.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5f, 1.4f);
            if ((int) t == 200) sound(p.position(), SoundEvents.BEACON_ACTIVATE, 1.2f, 1.3f);
        }
        for (var c : bombs.values()) {
            double t = c.age(0);
            if (t >= KiServer.BOMB_THROW && t < KiServer.BOMB_IMPACT && c.fragments == null
                    && !GodWandConfig.CLIENT.liteVfx) c.fragments = sampleFragments(c);
            if (mine(c.f) && (t == KiServer.BOMB_IMPACT + 20 || t == KiServer.BOMB_IMPACT + 48))
                mc.levelRenderer.needsUpdate();
            if (c.pendingImpact != null && t >= KiServer.BOMB_IMPACT) {
                impact(new Cue(c.pendingImpact));
                c.pendingImpact = null;
            }
            if (c.gathering() && t == KiServer.BOMB_AIM) continue;
            if (t < 20 || t > KiServer.BOMB_THROW || c.sources == null || c.sources.length == 0) continue;
            for (int i = 0; i < 3; i++) {
                Vec3 s = c.sources[rand.nextInt(c.sources.length)];
                mc.level.addParticle(ParticleTypes.END_ROD, s.x, s.y, s.z, 0, .08, 0);
            }
            if ((int) t % 40 == 20) sound(c.f.pos(), SoundEvents.BEACON_AMBIENT, 2f, .5f + (float) t / 400);
            if ((int) t == KiServer.BOMB_THROW) sound(c.f.pos(), SoundEvents.WITHER_SHOOT, 2f, .5f);
        }
    }
    private static boolean gone(Cue c) { var e = mc.level.getEntity(c.f.source()); return e != null && !e.isAlive(); }
    private static void restoreCamera() {
        if (savedCamera != null) { mc.options.setCameraType(savedCamera); savedCamera = null; }
    }

    // ---------------------------------------------------------------- drawing helpers

    private static int argb(int rgb, double a) { return ((int) (255 * max(0, min(1, a))) << 24) | (rgb & 0xffffff); }
    private static Vec3 eye;

    /** Camera-facing soft strip from a to b, half widths wa/wb, brightest on the axis. */
    private static void ribbon(CrimsonScene s, Vec3 a, Vec3 b, double wa, double wb, int rgb, double alphaA, double alphaB) {
        Vec3 side = b.subtract(a).cross(a.add(b).scale(.5).subtract(eye));
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize();
        Vec3 sa = side.scale(wa), sb = side.scale(wb);
        int ca = argb(rgb, alphaA), cb = argb(rgb, alphaB), z = argb(rgb, 0);
        s.quad(a.subtract(sa), a, b, b.subtract(sb), z, ca, cb, z);
        s.quad(a, a.add(sa), b.add(sb), b, ca, z, z, cb);
    }
    /** Soft strip through several points. Neighbours share their edge, so a bend shows no gaps. */
    private static void strand(CrimsonScene s, Vec3[] p, double[] w, double scale, int rgb, double[] alpha, double gain) {
        Vec3 oldSide = null;
        for (int i = 0; i < p.length; i++) {
            Vec3 along = p[min(i + 1, p.length - 1)].subtract(p[max(i - 1, 0)]);
            Vec3 side = along.cross(p[i].subtract(eye));
            side = side.lengthSqr() < 1e-10 ? (oldSide == null ? UP : oldSide) : side.normalize();
            if (oldSide != null && side.dot(oldSide) < 0) side = side.reverse();
            if (i > 0) {
                Vec3 sa = oldSide.scale(w[i - 1] * scale), sb = side.scale(w[i] * scale);
                int ca = argb(rgb, alpha[i - 1] * gain), cb = argb(rgb, alpha[i] * gain), z = argb(rgb, 0);
                s.quad(p[i - 1].subtract(sa), p[i - 1], p[i], p[i].subtract(sb), z, ca, cb, z);
                s.quad(p[i - 1], p[i - 1].add(sa), p[i].add(sb), p[i], ca, z, z, cb);
            }
            oldSide = side;
        }
    }

    /** Camera-facing soft disc. */
    private static void disc(CrimsonScene s, Vec3 c, double r, int rgb, double alpha) {
        if (alpha <= .003 || r <= 0) return;
        Vec3 look = c.subtract(eye);
        if (look.lengthSqr() < 1e-6) return;
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize();
        int n = 20, cc = argb(rgb, alpha), z = argb(rgb, 0);
        Vec3 prev = c.add(right.scale(r));
        for (int i = 1; i <= n; i++) {
            double a = 2 * PI * i / n;
            Vec3 p = c.add(right.scale(cos(a) * r)).add(up.scale(sin(a) * r));
            s.quad(c, c, prev, p, cc, cc, z, z);
            prev = p;
        }
    }
    /** Flat soft ring of radius r about the normal. */
    private static void ring(CrimsonScene s, Vec3 c, Vec3 normal, double r, double w, int rgb, double alpha) {
        if (alpha <= .003 || r <= 0) return;
        Vec3 u = normal.cross(abs(normal.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), v = normal.cross(u).normalize();
        int n = 40, m = argb(rgb, alpha), z = argb(rgb, 0);
        for (int i = 0; i < n; i++) {
            double a0 = 2 * PI * i / n, a1 = 2 * PI * (i + 1) / n;
            Vec3 d0 = u.scale(cos(a0)).add(v.scale(sin(a0))), d1 = u.scale(cos(a1)).add(v.scale(sin(a1)));
            Vec3 i0 = c.add(d0.scale(max(0, r - w))), i1 = c.add(d1.scale(max(0, r - w))), m0 = c.add(d0.scale(r)), m1 = c.add(d1.scale(r));
            Vec3 o0 = c.add(d0.scale(r + w)), o1 = c.add(d1.scale(r + w));
            s.quad(i0, i1, m1, m0, z, z, m, m);
            s.quad(m0, m1, o1, o0, m, m, z, z);
        }
    }
    private static double ease(double a, double b, double t) { return CrimsonSlash.ease(a, b, t); }

    private static final Vec3 UP = new Vec3(0, 1, 0);

    // An open, tapering arc. Tilt its plane to wrap around a moving charge or surge.
    private static void arc(CrimsonScene s, Vec3 center, Vec3 axis, double radius, double angle,
                            double sweep, double width, int color, double strength) {
        arc(s,center,axis,radius,angle,sweep,width,color,strength,null);
    }

    // Fade a wake before it crosses the projected head, including old cues
    // which can otherwise sweep across the player on a reversal.
    static double faceClearance(Vec3 camera, Vec3 head, Vec3 point) {
        Vec3 ray = head.subtract(camera);
        if (ray.lengthSqr() < .01) return 1;
        double depth = point.subtract(camera).dot(ray)/ray.lengthSqr();
        if (depth <= 0) return 0;
        double gap = point.distanceTo(camera.add(ray.scale(depth)))/depth;
        return ease(.55,.82,gap);
    }

    private static void arc(CrimsonScene s, Vec3 center, Vec3 axis, double radius, double angle,
                            double sweep, double width, int color, double strength, Vec3 head) {
        Vec3 u = axis.cross(abs(axis.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 v = axis.cross(u).normalize();
        Vec3 prev = null;
        double last = 0;
        for (int i = 0; i <= 24; i++) {
            double f = i / 24., a = angle + sweep * f;
            Vec3 next = center.add(u.scale(radius * cos(a))).add(v.scale(radius * sin(a)));
            double w = width * sin(PI * f);
            if (prev != null) {
                double fade = head == null ? 1 : faceClearance(eye,head,prev.lerp(next,.5));
                if (fade > .001) ribbon(s, prev, next, last, w, color, strength*fade, strength*fade);
            }
            prev = next;
            last = w;
        }
    }

    // Tessellate the visible cap up to its perspective tangent. The shell occludes
    // terrain behind it and keeps a blue edge even against bright daylight.
    private static void sphere(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        if (t >= KiServer.BOMB_IMPACT) return;
        Vec3 center = bombAt(c, t), axis = eye.subtract(center);
        double r = bombRadius(t), distance = axis.length();
        if (distance <= r) return;
        axis = axis.normalize();
        Vec3 u = axis.cross(abs(axis.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 v = axis.cross(u);
        Vec3[] row = new Vec3[49];
        int[] colors = new int[49];
        for (int i = 0; i <= 12; i++) {
            double theta = acos(r / distance) * i / 12;
            Vec3 pole = center.add(axis.scale(r * cos(theta)));
            Vec3 left = null, upperLeft = null;
            int lc = 0, ulc = 0;
            for (int j = 0; j <= 48; j++) {
                double a = j * PI / 24;
                Vec3 q = pole.add(u.scale(r * sin(theta) * cos(a))).add(v.scale(r * sin(theta) * sin(a)));
                double swirl = sin(a * 5 + theta * 11 - t * .13) * sin(theta * 9 + t * .07);
                double hot = min(1, max(0, 1.04 - pow(i / 12., 1.45) + .30 * swirl * i / 12));
                int color = 0xff0000ff | (int)(9 + 225 * hot * hot) << 16 | (int)(52 + 190 * hot) << 8;
                if (i > 0 && j > 0) s.quad(upperLeft, row[j], q, left, ulc, colors[j], color, lc);
                upperLeft = row[j]; ulc = colors[j];
                row[j] = left = q; colors[j] = lc = color;
            }
        }
    }

    // ---------------------------------------------------------------- render

    /** The level pass sets the frame time for the HUD across versions 1.20.1 to 26.x. */
    private static float lastPartial;

    /** Optional world-depth lighting supplied by the loader. */
    public interface LightPass {
        boolean draw(RenderLevelStageEvent e, Vec3 actor, double age, double aura,
                     Vec3 center, double radius, double time, int kind, Vec3 axis, double motion, Flow flow);
        default void prepareStep() {}
        void close();
    }
    public static LightPass light;
    private static boolean lit;

    private static boolean illuminate(RenderLevelStageEvent e, float pt) {
        if (light == null || GodWandConfig.CLIENT.liteVfx) return false;
        Cue ins = localInstinct(), bomb = localBomb();
        int id = mc.player.getId();
        Cue shot = beams.get(id), charge = charges.get(id);
        Vec3 actor = mc.player.getPosition(pt);
        double age = ins == null ? -1 : ins.age(pt);
        double aura = ins == null || mc.options.getCameraType().isFirstPerson() && !cutscene() ? 0 : aura(ins, pt);
        Vec3 center = actor;
        double radius = 0, time = 0;
        int kind = 0;
        Vec3 axis = Vec3.ZERO;
        double motion = 0;
        boolean first = mc.options.getCameraType().isFirstPerson();
        for (Cue mark : marks) {
            if (mine(mark.f) && mark.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_TELEPORT && mark.age(pt) < 8) {
                motion = -(1 - ease(.3, 6.5, mark.age(pt))) * (first ? 1 : .57);
                time = mark.age(pt);
                Vec3 travel = mark.f.pos().subtract(mark.f.look()).normalize();
                Vec3 right = Vec3.directionFromRotation(0, mc.player.getViewYRot(pt) + 90);
                axis = new Vec3(travel.dot(right), travel.y, first ? 1 : 0);
            }
        }
        if (bomb != null && bomb.age(pt) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY) {
            time = bomb.age(pt);
            center = bombAt(bomb, time);
            radius = time < KiServer.BOMB_IMPACT ? bombRadius(time) : bomb.f.width();
            kind = time < KiServer.BOMB_IMPACT ? 1 : 2;
            axis = bomb.f.look().subtract(bomb.f.pos()).normalize();
            motion = kind == 2 ? murkBefore + (murk - murkBefore) * pt : 0;
        } else if (shot != null || charge != null) {
            time = shot != null ? shot.age(pt) : charge.age(pt);
            if (shot != null && time >= 2) {
                kind = 3;
                Vec3 dir = mc.player.getViewVector(pt);
                Vec3 muzzle = muzzle(mc.player, pt);
                Vec3 end = time >= shot.f.data() && embers != null ? embers.at
                        : beamEnd(mc.player, muzzle, dir, shot.f.end() == 1 ? 240 : 160);
                center = first ? nearMuzzle(mc.player, pt) : muzzle;
                axis = center.vectorTo(end);
                double now = clock + pt;
                spear = time < 5 || spearAt > now ? axis.length() : settle(spear, axis.length(), now - spearAt);
                spearAt = now;
                axis = axis.normalize().scale(spear * ease(2, 5, time));
                radius = shot.f.width();
            } else {
                kind = 4;
                radius = shot == null ? min(1, time / charge.f.data()) : shot.f.angle();
                center = chargingPoint(mc.player, pt, first, radius);
                if (shot != null) {
                    axis = new Vec3(ease(0, 1.6, time), 0, 0);
                    center = center.lerp(first ? nearMuzzle(mc.player, pt) : muzzle(mc.player, pt), ease(0, 2.5, time));
                    time = radius * (shot.f.end() == 1 ? KiServer.CHARGE_FULL / 2 : KiServer.CHARGE_FULL) + time;
                }
            }
            motion = (first ? -1 : 1) * ((shot != null ? shot.f.end() == 1 : charge.f.width() > 0) ? 2 : 1);
            // Keep the view and variant in the integer part. The next nine ticks
            // clear the beam from the hands outward, then let the strike fade.
            if (kind == 3) motion += copySign(.4 * waveExit(time, shot.f.data()), motion);
        } else if (embers != null && motion == 0 && !cutscene()) {
            kind = 5;
            center = embers.at;
            radius = embers.size;
            time = clock + pt - embers.start;
        } else if (motion == 0 && (ins == null || age >= KiServer.CUTSCENE && aura == 0)) return false;
        return light.draw(e, actor, age, aura, center, radius, time, kind, axis, motion, flow(ins, mc.player, pt));
    }
    public static void render(RenderLevelStageEvent e, CrimsonScene scene) {
        if (mc.level == null || mc.player == null || world != mc.level) return;
        float pt = lastPartial = e.partial();
        lit = illuminate(e, pt);
        for (Cue step : marks) if (step.f.kind() == Kind.KI_TELEPORT && step.age(pt) < 12)
            afterimages(e, step, pt);
            else if (step.f.kind() == Kind.KI_DODGE && !step.echoes.isEmpty()) echoes(e, step, pt);
        boolean pressure = !GodWandConfig.CLIENT.liteVfx && castingWave();
        if (pressure || !instincts.isEmpty() || !bombs.isEmpty() || !marks.isEmpty()) scene.kit(e, false, s -> {
            eye = s.eye();
            for (var c : marks) if (c.f.kind() == Kind.KI_TELEPORT) stepBody(s, c, c.age(pt));
            for (var c : instincts.values()) shatter(s, c, pt);
            if (pressure) waveDebris(s, pt);
            for (var c : instincts.values()) {
                if (!lit || !mine(c.f)) cracks(s, c, pt);
                if (!GodWandConfig.CLIENT.liteVfx) rubble(s, c, pt);
            }
            for (var c : bombs.values()) {
                if (!lit || !mine(c.f)) sphere(s, c, pt);
                if (c.fragments != null) fragments(s, c, pt);
            }
        });
        scene.kit(e, true, s -> {
            eye = s.eye();
            if (embers != null) trailingLight(s, embers, pt);
            for (var c : charges.values()) charge(s, c, pt);
            for (var c : beams.values()) beam(s, c, pt);
            for (var c : instincts.values()) instinct(s, c, pt);
            for (var c : marks) mark(s, c, pt);
            for (var c : bombs.values()) bomb(s, c, pt);
        });
    }

    private static Vec3 chargingPoint(Player p, float pt, boolean first, double power) {
        Vec3 dir = p.getViewVector(pt);
        Vec3 right = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        double pull = ease(0, 1, power);
        if (first) return p.getEyePosition(pt).add(dir.scale(.84 - .11 * pull))
                .add(right.scale(.052 + .127 * pull)).add(dir.cross(right).scale(.135 + .009 * pull));
        // Match the cupped wrists in shoulder space even when the view
        // turns faster than the body during the draw.
        float yaw = net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
        Vec3 front = Vec3.directionFromRotation(0, yaw);
        // Midpoint between the two palms. It stays put while the torso winds up.
        return p.getPosition(pt).add(front.scale(.19)).add(front.cross(UP).scale(.234)).add(0,1.026,0);
    }

    private static Vec3 muzzle(Player p, float pt) {
        return p.getEyePosition(pt).add(0, -.25, 0).add(p.getViewVector(pt).scale(.8));
    }

    private static Vec3 nearMuzzle(Player p, float pt) {
        Vec3 dir = p.getViewVector(pt);
        Vec3 across = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        return p.getEyePosition(pt).add(dir.scale(.62)).add(dir.cross(across).scale(.246));
    }

    private static void charge(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), full = c.f.data(), k = min(1, t / full);
        if (lit && mine(c.f)) {
            waveAir(s, c, p, pt, false);
            return;
        }
        boolean boost = c.f.width() > 0;
        int outer = boost ? 0xa9c4ff : 0x2f8dff, mid = boost ? 0xd8ecff : 0x8fd3ff;
        Vec3 at = chargingPoint(p, pt, p == mc.player && mc.options.getCameraType().isFirstPerson(), k);
        double r = (.09 + .16 * k) * (boost ? 1.04 : 1);
        double step = floor(k * 4), flash = k < 1 ? max(0, 1 - (k * 4 - step) * 6) : .4 + .3 * sin(t * 1.7);
        if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
            r *= .34;
        }
        for (int i = 0; i < 3; i++) {
            double a = i * PI * 2 / 3;
            arc(s, at, new Vec3(cos(a), .55, sin(a)).normalize(), r * (1.2 + .3 * flash),
                    a + t * .26, 4, .11 * r, mid, .9);
        }
        disc(s, at, r * 3.2, outer, .35 + .25 * flash);
        disc(s, at, r * 1.6, mid, .8);
        disc(s, at, r * .8, 0xffffff, 1);
    }

    private static double spear, spearAt;

    /** Beam length on screen. A ledge that lasts two ticks must not chop the beam in half and hand it back. */
    static double settle(double shown, double target, double ticks) {
        return target + (shown - target) * exp(-ticks * (target < shown ? .55 : .8));
    }

    private static Vec3 beamEnd(Player p, Vec3 from, Vec3 dir, double range) {
        var hit = mc.level.clip(new ClipContext(from, from.add(dir.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? from.add(dir.scale(range)) : hit.getLocation();
    }
    private static void beam(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), life = c.f.data();
        if (lit && mine(c.f)) {
            waveAir(s, c, p, pt, true);
            if (t < 3 || t >= life || mc.options.getCameraType().isFirstPerson()) return;
            Vec3 axis = p.getViewVector(pt);
            Vec3 origin = muzzle(p, pt);
            double range = c.f.end() == 1 ? 240 : 160;
            double reach = origin.distanceTo(beamEnd(p, origin, axis, range));
            if (reach < range - .05 && t >= 5) {
                // Intermittent oblique spray pulled back along the edges of the strike.
                Vec3 side = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
                Vec3 vertical = side.cross(axis);
                Vec3 tip = origin.add(axis.scale(reach));
                double extent = min(reach * .16, c.f.width());
                for (int i = 0; i < 3; i++) {
                    double clock = (t - 5) / (5.3 + .73 * i) + i * .29;
                    double u = clock - floor(clock);
                    double a = .44 + i * 1.26 + .48 * sin(floor(clock) * 3.9 + i);
                    Vec3 radial = side.scale(cos(a)).add(vertical.scale(sin(a)));
                    Vec3 start = tip.add(radial.scale(extent * .16));
                    Vec3 end = tip.add(radial.scale(extent * (1.13 + u))).subtract(axis.scale(extent * (.51 + u)));
                    double intensity = sin(u * PI) * ease(5, 7, t) * (1 - ease(life - 5, life, t));
                    ribbon(s, start, end, extent * .15, 0, 0x4b99ff, intensity * .73, 0);
                    ribbon(s, start, end, extent * .046, 0, 0xe2fbff, intensity, .22 * intensity);
                }
            }
            if (t < 8) {
                Vec3 side = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
                Vec3 vertical = side.cross(axis);
                double advance = min(23, reach * ease(2, 5, t));
                double burst = ease(2.5, 3.8, t) * (1 - ease(4, 8, t)) * (c.f.end() == 1 ? .46 : .87);
                for (int i = 0; i < 9; i++) {
                    double a = i * 2.39996;
                    Vec3 ray = side.scale(cos(a)).add(vertical.scale(sin(a)));
                    double r = min(c.f.width() * .75, .38 + advance * .17);
                    Vec3 head = origin.add(axis.scale(advance)).add(ray.scale(.46 * r));
                    Vec3 tail = origin.add(axis.scale(advance * (.34 + .25 * sin(7 * a)))).add(ray.scale(1.57 * r));
                    ribbon(s, tail, head, .012, .22 * r, 0x4595ff, 0, burst * .79);
                    ribbon(s, tail, head, .008, .06 * r, 0xdcffff, 0, burst);
                }
            }
            // Two broken compression fronts peel off the edges in the plane normal to firing.
            double cycle = (t - 3) / 7.;
            double u = cycle - floor(cycle);
            double dist = 1.3 + min(19, reach) * u;
            double size = min(c.f.width() * .62, .38 + .17 * dist) * (1.18 + .38 * u);
            double fade = sin(PI * u) * (c.f.end() == 1 ? .69 : .94) * (1 - ease(reach - 2, reach, dist)) * (1 - ease(life - 4, life, t));
            if (fade <= .01) return;
            Vec3 center = origin.add(axis.scale(dist));
            double phase = floor(cycle) * 2.4 + u * .71;
            // Uneven strokes at uneven depths. Two matched halves closed into a perfect hoop.
            for (int i = 0; i < 4; i++) {
                double jag = abs(sin(i * 2.3 + floor(cycle) * 1.7)), start = phase + i * 1.62 + .5 * jag, wide = size * (.86 + .3 * jag);
                Vec3 at = center.subtract(axis.scale(size * .5 * jag));
                arc(s, at, axis, wide, start, .5 + .8 * jag, .15 * size, 0x287bff, .6 * fade);
                arc(s, at, axis, wide, start, .5 + .8 * jag, .05 * size, 0xe7ffff, fade);
            }
            return;
        }
        boolean boost = c.f.end() == 1;
        Vec3 dir = p.getViewVector(pt), from = muzzle(p, pt);
        Vec3 end = beamEnd(p, from, dir, 160 * (boost ? 1.5 : 1));
        double grow = ease(0, 3, t), fade = 1 - ease(life - 6, life + 4, t);
        double r = c.f.width() * grow * (.92 + .08 * sin(t * 2.3));
        int outer = boost ? 0x9fb4ff : 0x1f7cff, mid = boost ? 0xd6e8ff : 0x79c8ff;
        double len = end.distanceTo(from);
        if (len < .02 || r < .001 || fade <= 0) return;
        boolean first = p == mc.player && mc.options.getCameraType().isFirstPerson();
        if (first) {
            // Start below the screen and converge on the actual hit, even at steep pitch.
            from = nearMuzzle(p, pt);
        }
        Vec3 tip = from.lerp(end, ease(0, 2.5, t));
        Vec3 side = dir.cross(abs(dir.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 vertical = side.cross(dir);
        // The core expands beyond the hands. Bound the near glow by its angle at the eye.
        double base = min(r, first ? .14 : .52);
        double spread = min(r, base + .19 * from.distanceTo(tip));
        ribbon(s, from, tip, base * 1.8, spread * 1.8, outer, .46 * fade, .44 * fade);
        ribbon(s, from, tip, base, spread, mid, .76 * fade, .84 * fade);
        ribbon(s, from, tip, base * .43, spread * .43, 0xffffff, fade, fade);
        for (int lane = 0; lane < 2; lane++) {
            Vec3 prev = null;
            double last = 0;
            for (int i = 0; i <= 72; i++) {
                double u = i * i / (72. * 72), a = lane * PI + u * min(42, len * .58) - t * .58;
                double width = min(r, base + u * from.distanceTo(tip) * .12);
                double rad = width * (.82 + .11 * sin(a * 3));
                Vec3 q = from.lerp(tip, u).add(side.scale(rad * cos(a))).add(vertical.scale(rad * sin(a)));
                if (prev != null) ribbon(s, prev, q, last, width * .075, mid, .57 * fade, .57 * fade);
                prev = q;
                last = width * .075;
            }
        }
        for (int i = 0; i < 6; i++) {
            double span = min(48, len);
            double along = (t * 1.3 + i * span / 6) % span;
            double width = min(r, base + along * .12);
            Vec3 center = from.lerp(tip, along / len);
            ring(s, center, dir, width * 1.35, width * .045, mid, .34 * fade);
            arc(s, center, dir, width * 1.57, t * .32 + i, 3.8, width * .065, 0xa6dbff, .52 * fade);
        }
        if (!first) {
            disc(s, from, base * 2.6, outer, .52 * fade);
            disc(s, from, base * 1.3, 0xffffff, .66 * fade);
        }
        if (t > 2.5) {
            double impact = min(r, tip.distanceTo(eye) * .066);
            disc(s, tip, impact * 3.6, outer, .55 * fade);
            disc(s, tip, impact * 1.8, 0xffffff, .95 * fade);
            ring(s, tip, dir, impact * (2 + (t * .6) % 2), impact * .21, mid, .6 * fade);
        }
    }

    // Slabs along the impact rim, then loose shards pulled into the updraft.
    // Face colors are relative to the light at the center of the crater.
    private static void rubble(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        if (t >= 136) return;
        int ground = groundTint(c.f.pos());
        double lift = .19 * ease(17, 56, t) + .81 * ease(62, 97, t);
        double opacity = ease(8, 24, t) * (1 - ease(111, 134, t));
        Random rng = new Random(c.seed);
        Vec3 center = c.f.pos();
        for (int i = 0; i < 138; i++) {
            boolean slab = i < 46;
            double a = i * 2.39996 + (slab ? 0 : lift * (1 + rng.nextDouble()));
            double radius = slab ? 2.7 + rng.nextDouble() * 1.65 : 1.75 + rng.nextDouble() * 4.9;
            double size = slab ? .09 + rng.nextDouble() * .27 : .028 + .12 * pow(rng.nextDouble(), 3);
            double y = slab ? .03 : lift * (1 + rng.nextDouble() * 7);
            if (!slab) radius += ease(62, 109, t) * (1.2 + i % 5);
            double angle = .24 + .58 * rng.nextDouble() + (slab ? 0 : lift * 5);
            Vec3 out = new Vec3(cos(a), 0, sin(a));
            Vec3 pos = center.add(out.scale(radius)).add(0, y, 0);
            // Keep foreground debris clear of the caster throughout the dolly.
            Vec3 sight = eye.subtract(center);
            double foreground = out.dot(sight.normalize());
            double alpha = opacity * (1 - ease(.64, .87, foreground));
            if (pos.distanceToSqr(eye) < 1.6 || alpha < .005 || y < 1 && behindPlant(pos)) continue;
            double glow = (t < 43 ? .06 : .2) + .3 * lift * (1 - ease(1.8, 5.5, radius));
            chip(s, pos, out, angle, size, .86, alpha, tone(ground, .62, glow), tone(ground, .43, glow * .6), tone(ground, .25, .08));
        }
    }

    // The column paints over the grass but not over its depth, which punched holes into a slab behind it.
    private static boolean behindPlant(Vec3 pos) {
        Vec3 toward = eye.subtract(pos).multiply(1, 0, 1).normalize().scale(.5);
        for (int i = 0; i < 9; i++)
            if (!mc.level.getBlockState(BlockPos.containing(pos.add(toward.scale(i)).add(0, .3, 0))).isAir()) return true;
        return false;
    }

    // Short-lived fragments follow a ballistic path. Sample the same path a
    // fraction of a tick behind the head so the streak follows its velocity.
    private static void spark(CrimsonScene s, Vec3 pos, Vec3 velocity, double size, double strength, int tint) {
        double distance = pos.distanceTo(eye);
        strength *= ease(.7, 1.8, distance);
        if (strength < .015) return;
        Vec3 tail = pos.subtract(velocity);
        ribbon(s, tail, pos, 0, size * 1.7, tint, 0, strength * .64);
        ribbon(s, tail, pos, 0, size * .57, 0xecffff, 0, strength);
        disc(s, pos, size * 2.8, tint, strength * .29);
        disc(s, pos, size * .76, 0xf2ffff, strength);
    }

    private static void trailingLight(CrimsonScene s, Afterglow glow, float pt) {
        double t = clock + pt - glow.start;
        Random rng = new Random(glow.start);
        for (int i = 0; i < 52; i++) {
            double a = i * 2.39996;
            double u = t / (9 + rng.nextDouble() * 9);
            double speed = glow.size * (.64 + rng.nextDouble() * 1.5);
            double lift = 2.6 + rng.nextDouble() * 4;
            if (u >= 1) continue;
            Vec3 lateral = new Vec3(cos(a), 0, sin(a)).scale(speed);
            Vec3 pos = glow.at.add(lateral.scale(.39 + u)).add(0, .15 * speed + lift * u - 3.4 * u * u, 0);
            spark(s, pos, lateral.add(0, lift - 6.8 * u, 0).scale(.079), .153, 1 - u * u, glow.tint);
        }
    }

    private static void waveAir(CrimsonScene s, Cue cue, Player p, float pt, boolean firing) {
        double t = cue.age(pt);
        boolean first = mc.options.getCameraType().isFirstPerson();
        boolean silver = firing ? cue.f.end() == 1 : cue.f.width() > 0;
        int tint = silver ? 0xaabfff : 0x3ebaff;
        double power = firing ? cue.f.angle() : min(1, t / cue.f.data());
        Vec3 dir = p.getViewVector(pt);
        Vec3 right = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        Vec3 up = right.cross(dir);
        Vec3 source = firing ? muzzle(p, pt) : chargingPoint(p, pt, first, power);
        Random rand = new Random(cue.seed);
        if (!firing) {
            for (int i = 0; i < 62; i++) {
                double a = i * 2.39996;
                double u = (rand.nextDouble() + t / (10 + 14 * rand.nextDouble())) % 1;
                double span = (first ? .94 : 2.21) * (.41 + .74 * rand.nextDouble());
                double size = (.009 + .031 * pow(rand.nextDouble(), 3)) * (first ? .47 : 1);
                Vec3 radial = right.scale(cos(a)).add(up.scale(sin(a)));
                Vec3 drift = dir.scale(rand.nextDouble() * 1.7 - .49).add(radial.cross(dir).scale(.44));
                Vec3 point = source.add(radial.scale(span * (1 - u * u))).add(drift.scale(span * u * (1 - u)));
                Vec3 speed = drift.scale(1 - 2 * u).subtract(radial.scale(2 * u)).scale(span * .061);
                double shine = sin(PI * u) * (.32 + .68 * u) * ease(0, .44, power);
            if (i % 3 == 0) shard(s, point, a + 3 * u, i + t * .2, size * 2.1 + (first ? .007 : .016), shine, tint);
            else spark(s, point, speed, size, shine, tint);
            }
            return;
        }
        if (t < 2) return;
        if (p.onGround() && t < 17) {
            Vec3 foot = p.getPosition(pt);
            for (int i = 0; i < 49; i++) {
                double u = (t - 2 - rand.nextDouble() * 3) / (7 + 5 * rand.nextDouble());
                double reach = rand.nextDouble() * 6 + 2;
                double side = (i % 2 == 0 ? 1 : -1) * (.4 + rand.nextDouble());
                double rise = .17 + rand.nextDouble() * .61;
                Vec3 drift = right.scale(side).add(right.cross(UP).scale(.8 - 1.6 * rand.nextDouble()));
                if (u <= 0 || u >= 1) continue;
                Vec3 pos = foot.add(drift.scale(.51 + u * reach)).add(0, .05 + rise * u, 0);
                double opacity = sin(PI * u) * ease(1.3, 2.8, eye.distanceTo(pos)) * (first ? .45 : .71);
                disc(s, pos, (.11 + u * .48) * rise, 0xcfe6ff, .23 * opacity);
                ribbon(s, pos.subtract(drift.scale(.78)), pos, 0, .14 * rise, tint, 0, .54 * opacity);
            }
            rand = new Random(cue.seed);
        }
        if (!first) for (int i = 0; i < 3; i++) {
            double u = (t - 2 - 2.2 * i) / 10;
            brokenRing(s, source.add(dir.scale(.4 + i * 1.1 + 3.4 * max(0, u))), dir,
                    .7 + (3.1 - .6 * i) * (1 - pow(1 - max(0, min(1, u)), 2.2)), .24, u, .6, tint);
        }
        double range = silver ? 240 : 160;
        Vec3 target = beamEnd(p, source, dir, range);
        double len = source.distanceTo(target);
        double fade = 1 - ease(cue.f.data() - 2, cue.f.data() + 5, t);
        for (int i = 0; i < 156; i++) {
            double a = i * 2.39996 + .53 * rand.nextDouble();
            double life = 6 + 12 * rand.nextDouble();
            double u = (rand.nextDouble() + (t - 2) / life) % 1;
            double travel = 2 + rand.nextDouble() * 8;
            double size = .016 + .058 * pow(rand.nextDouble(), 3);
            Vec3 radial = right.scale(cos(a)).add(up.scale(sin(a)));
            boolean contact = i >= 92;
            if (contact && (t < 5 || len >= range - .05)) continue;
            double extent = contact ? min(cue.f.width(), len * .14) : .38;
            Vec3 origin = contact ? target : source;
            Vec3 push = radial.scale(travel * (contact ? 1.45 : .63))
                    .add(dir.scale(contact ? -travel * .72 : travel * (i % 3 == 0 ? -.58 : 1.35)));
            if (contact) push = push.add(0, 2.4, 0);
            Vec3 point = origin.add(radial.scale(extent * .64)).add(push.scale(u)).add(0, -3.2 * u * u, 0);
            Vec3 speed = push.add(0, -6.4 * u, 0).scale(.72 / life);
            double birth = ease(0, 2, t - (contact ? 5 : 2) - u * life);
            double burst = 1 + (contact ? 1.15 : .78) * (1 - ease(5, 14, t));
            spark(s, point, speed.scale(burst), size * (contact ? 2.6 : 1) * sqrt(burst),
                    fade * birth * (1 - u * u), tint);
        }
    }

    // Loose stones lift under sustained pressure and scatter on release.
    private static void waveDebris(CrimsonScene s, float pt) {
        Player p = mc.player;
        if (!p.onGround() || mc.options.getCameraType().isFirstPerson()) return;
        Cue shot = beams.get(p.getId());
        Cue cue = shot != null ? shot : charges.get(p.getId());
        double t = cue.age(pt);
        if (shot != null && t >= 19) return;
        double power = shot == null ? min(1, t / cue.f.data()) : shot.f.angle();
        double kick = shot == null ? 0 : max(0, t - 2);
        double hold = shot == null ? t : power * KiServer.CHARGE_FULL / (1 + shot.f.end());
        Vec3 foot = p.getPosition(pt);
        int ground = groundTint(foot);
        Random rng = new Random(p.getId());
        boolean first = mc.options.getCameraType().isFirstPerson();
        Vec3 palm = chargingPoint(p, pt, first, power);
        Vec3 sight = palm.subtract(eye).normalize();
        Vec3 forward = p.getViewVector(pt);
        for (int i = 0; i < 34; i++) {
            double a = i * 2.39996, distance = 1.25 + 2.35 * rng.nextDouble();
            double size = .029 + .079 * pow(rng.nextDouble(), 2);
            double lift = ease(.15 + .44 * rng.nextDouble(), 1, power);
            double u = min(1, kick / (10 + 7 * rng.nextDouble()));
            double height = lift * (.17 + .89 * rng.nextDouble() + .11 * sin(hold * .18 + a));
            Vec3 out = new Vec3(cos(a), 0, sin(a));
            Vec3 pos = foot.add(out.scale(distance + 6 * u)).add(0, height * (1 - u) + 5 * u * (1 - u), 0);
            double fade = lift * (1 - ease(.53, 1, u)) * ease(1.9, 3.4, eye.distanceTo(pos));
            // Do not let a chip silhouette cut through the palms or the discharge.
            Vec3 view = pos.subtract(eye).normalize();
            fade *= ease(.25, .45, view.distanceTo(sight));
            if (shot != null) {
                Vec3 side = sight.cross(forward).normalize();
                fade *= ease(.18, .39, abs(view.dot(side)));
            }
            if (fade > .01) chip(s, pos, out, a + .055 * hold + 9 * u, size, .86, fade,
                    // The scene is graded down while charging, so the stone cannot stay at noon brightness.
                    tone(ground, .56, .16 + .34 * power), tone(ground, .36, .1 + .2 * power), tone(ground, .17, .06));
        }
    }

    private static int groundTint(Vec3 foot) {
        // Broken ground shows the soil, not the grass on top of it.
        BlockPos pos = BlockPos.containing(foot.x, foot.y - 1.2, foot.z);
        int color = mc.level.getBlockState(pos).getMapColor(mc.level, pos).col;
        if (color == 0) return 0x887869;
        int red = color >> 16 & 255, green = color >> 8 & 255, blue = color & 255, gray = (red + green + blue) / 3;
        return (red + gray) / 2 << 16 | (green + gray) / 2 << 8 | (blue + gray) / 2;
    }

    /** Material colour under the current light, mixed with the blue cast by the ki. */
    static int tone(int color, double light, double glow) {
        glow = max(0, min(1, glow));
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            double base = (color >> shift & 255) * light * (1 - glow) + (0x8fe0ff >> shift & 255) * glow;
            out |= (int) min(255, base) << shift;
        }
        return out;
    }

    private static void chip(CrimsonScene s, Vec3 pos, Vec3 out, double angle, double size,
                             double aspect, double alpha, int top, int side, int bottom) {
        Vec3 x = out.scale(cos(angle)).add(UP.scale(sin(angle))).scale(size);
        Vec3 z = out.cross(UP).scale(size * .86);
        Vec3 h = UP.scale(cos(angle)).subtract(out.scale(sin(angle))).scale(size * (aspect));
        Vec3 a0 = pos.subtract(x).subtract(z), b0 = pos.subtract(x).add(z);
        Vec3 c0 = pos.add(x).add(z), d0 = pos.add(x).subtract(z);
        int glint = argb(top, alpha);
        int blue = argb(side, alpha);
        int dark = argb(bottom, alpha);
        // shortcut: texels only on chips large on screen, sample the block's sprite if distant debris ever needs it.
        int n = size > .02 * pos.distanceTo(eye) ? 4 : 1;
        face(s, n, a0.subtract(h), b0.subtract(h), c0.subtract(h), d0.subtract(h), blue, blue, dark, dark);
        face(s, n, a0.add(h), b0.add(h), c0.add(h), d0.add(h), glint, glint, blue, blue);
        face(s, n, a0.add(h), b0.add(h), b0.subtract(h), a0.subtract(h), glint, glint, blue, blue);
        face(s, n, b0.add(h), c0.add(h), c0.subtract(h), b0.subtract(h), blue, dark, dark, dark);
        face(s, n, c0.add(h), d0.add(h), d0.subtract(h), c0.subtract(h), dark, dark, dark, dark);
        face(s, n, d0.add(h), a0.add(h), a0.subtract(h), d0.subtract(h), dark, blue, dark, dark);
    }

    /** One face of a chip, cut into n by n flat texels so near rock carries a block's grain. */
    private static void face(CrimsonScene s, int n, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd) {
        if (n == 1) {
            s.quad(a, b, c, d, ca, cb, cc, cd);
            return;
        }
        for (int i = 0; i < n * n; i++) {
            double u = (i % n) / (double) n, v = (i / n) / (double) n, w = 1. / n;
            int tint = texel(net.minecraft.util.FastColor.ARGB32.lerp((float) (v + w / 2),
                    net.minecraft.util.FastColor.ARGB32.lerp((float) (u + w / 2), ca, cb),
                    net.minecraft.util.FastColor.ARGB32.lerp((float) (u + w / 2), cd, cc)), i);
            s.quad(a.lerp(b, u).lerp(d.lerp(c, u), v), a.lerp(b, u + w).lerp(d.lerp(c, u + w), v),
                    a.lerp(b, u + w).lerp(d.lerp(c, u + w), v + w), a.lerp(b, u).lerp(d.lerp(c, u), v + w), tint, tint, tint, tint);
        }
    }

    static int texel(int argb, int i) {
        double k = .72 + .13 * ((i * 7 + i / 4 * 3) % 11 % 5);
        int out = argb & 0xff000000;
        for (int shift = 0; shift < 24; shift += 8) out |= min(255, (int) ((argb >> shift & 255) * k)) << shift;
        return out;
    }

    private static void cracks(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        if (t > KiServer.CUTSCENE + 200) return;
        double grow = ease(1, 7, t), alpha = .85 * (1 - ease(KiServer.CUTSCENE, KiServer.CUTSCENE + 200, t));
        var rand = new Random(c.seed);
        Vec3 o = c.f.pos().add(0, .03, 0);
        for (int k = 0; k < 13; k++) {
            double a = 2 * PI * k / 13 + rand.nextDouble() * .4, length = (2.5 + rand.nextDouble() * 3.5) * grow;
            Vec3 p = o;
            double w = .105;
            for (double l = 0; l < length; l += .55) {
                a += (rand.nextDouble() - .5) * 1.35;
                Vec3 q = p.add(cos(a) * .55, 0, sin(a) * .55);
                Vec3 side = new Vec3(-sin(a), 0, cos(a)).scale(w);
                int col = argb(0x07060b, alpha);
                s.quad(p.subtract(side), p.add(side), q.add(side.scale(.7)), q.subtract(side.scale(.7)), col, col, col, col);
                if (l > .6 && l < 3.5) {
                    Vec3 fork = q.add(cos(a + 1.1) * .72, 0, sin(a + 1.1) * .72);
                    s.quad(q, q.add(side), fork, fork, col, col, col, col);
                }
                p = q; w *= .82;
            }
        }
        int dark = argb(0x0b0a10, alpha * .7);
        double r = 1.4 * grow;
        for (int i = 0; i < 16; i++) {
            double a0 = 2 * PI * i / 16, a1 = 2 * PI * (i + 1) / 16;
            s.quad(o, o, o.add(cos(a0) * r, 0, sin(a0) * r), o.add(cos(a1) * r, 0, sin(a1) * r), dark, dark, argb(0, 0), argb(0, 0));
        }
    }

    private static Vec3 body(Player p, float pt) { return p.getPosition(pt).add(0, p.getBbHeight() * .5, 0); }
    private static Vec3 face(Cue c) { return c.f.look().multiply(1, 0, 1).normalize(); }

    private static void instinct(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), a = aura(c, pt);
        if (a <= .002 || p == mc.player && mc.options.getCameraType().isFirstPerson() && !cutscene()) return;
        Vec3 foot = p.getPosition(pt);
        var rand = new Random(c.seed);
        boolean detailed = lit && mine(c.f);
        if (!detailed) flames(s, p, pt, t, a, rand);
        double peak = ease(61, 67, t) * (1 - ease(99, 122, t));
        // Air streams skim the floor towards the stance, then reverse at release.
        if (t > 16 && t < 62 && !GodWandConfig.CLIENT.liteVfx) {
            double pull = ease(16, 38, t) * (1 - ease(57, 62, t));
            for (int i = 0; i < 36; i++) {
                double u = (i * .618 + t * (.037 + .003 * (i % 5))) % 1;
                double angle = 2.4 * i + .52 * u;
                Vec3 out = new Vec3(cos(angle), 0, sin(angle));
                Vec3 tip = foot.add(out.scale(.46 + 4 * (1 - u))).add(0, .065 + .29 * pow(u, 6), 0);
                Vec3 tail = tip.add(out.scale(.72)).add(out.cross(UP).scale(.21));
                ribbon(s, tip, tail, .036, 0, 0xa6dcff, .82 * pull * sin(PI * u), 0);
            }
        }
        if (t >= 62 && t < 88) {
            double u = (t - 62) / 26;
            double r = .64 + 14 * (1 - pow(1 - u, 2));
            ring(s, foot.add(0, .09, 0), UP, r, .08 + u * .41, 0xd5f9ff, 1 - u);
            for (int i = 0; i < 7; i++) {
                arc(s, foot.add(0, .17 + u * (i % 3) * .4, 0), UP, r * (1 + .04 * sin(i * 17)),
                        .9 * i + u * .4, .75, .06 + .21 * u, 0xc5dcff, 1 - u);
            }
        }
        if (GodWandConfig.CLIENT.liteVfx) return;
        if (charges.containsKey(p.getId()) || beams.containsKey(p.getId())) return;
        Flow wind = flow(c, p, pt);
        double energy = max(wind.landing(), min(1, wind.drag().length() + wind.tilt().length()*1.5));
        double rest = ease(214, 237, t) * (1 - energy);
        if (t > 152) silverFlames(s,foot,wind,t,a*ease(152,180,t),energy,c.trail,pt);
        // The low jets fan out in all directions and curl upwards as they dissipate.
        for (int i = 0; i < 29; i++) {
            double u = (t * (.018 + .004 * (i % 5)) + i * .618) % 1;
            double angle = i * 2.4 + .65 * u + wind.spin();
            Vec3 dir = new Vec3(cos(angle), 0, sin(angle));
            double span = 1.23 + .97 * abs(sin(i * 11.)) + peak;
            double h = .06 + u * u * (.18 + .81 * abs(cos(i * 8.7)));
            Vec3 root = c.trail == null ? foot : c.trail.origin(foot,9*u,pt);
            Vec3 q = root.add(dir.scale(.46 + span * u * (1 + .29 * wind.landing())))
                    .add(0, h, 0).add(wind.drag().scale(.76 * u));
            if (eye.distanceToSqr(q) < .64) continue;
            Vec3 tangent = dir.scale(.31).add(dir.cross(UP).scale(.19 * u)).add(0, .45 * u * u, 0);
            double power = a * sin(PI * u) * (p.onGround() ? 1 : .28) * (1 - rest*.79);
            ribbon(s, q, q.subtract(tangent), .018, .004, 0xb6f2ff, power * .83, 0);
            ribbon(s, q, q.subtract(tangent.scale(1.43)), .11, .026, 0x438cff, power * .29, 0);
            disc(s, q, .032, 0xd5f5ff, power);
        }
        // Dust climbs into the updraft. Offset its path in depth so the lens passes between motes.
        Vec3 view = eye.subtract(foot).multiply(1, 0, 1).normalize();
        Vec3 brow = foot.add(0,p.getEyeHeight(),0).add(wind.tilt().scale(1.15));
        int count = t < 148 ? 108 : 54;
        for (int i = 0; i < count; i++) {
            double speed = .009 + rand.nextDouble() * .022;
            double u = (rand.nextDouble() + t * speed) % 1;
            double angle = i * 2.4 + u * .59 + wind.spin()*(1-u)*(1-u)
                    + ease(212, 230, t) * .36*sin(i*9.7 + u*5.3);
            Vec3 out = new Vec3(cos(angle), 0, sin(angle));
            double dist = (.46 + rand.nextDouble() * (i < 72 ? 1.09 : 2.8)) * (1 + peak * u);
            double y = u * (1.9 + rand.nextDouble() * 1.68 + peak * 5);
            double size = .009 + rand.nextDouble() * .018;
            if (out.dot(view) > .71 && y > .7 || out.dot(view) > .92) continue;
            Vec3 root = c.trail == null ? foot : c.trail.origin(foot,12*u,pt);
            Vec3 q = root.add(out.scale(dist + .12 * sin(angle + 5 * u))).add(0, y, 0)
                    .add(wind.tilt().scale(min(1.35, y)*(1-u)));
            if (eye.distanceToSqr(q) < .36) continue;
            double power = a * sin(PI * u) * (i < 72 ? 1 : 1 - ease(110, 148, t));
            if (t > 148) {
                // Thin flecks lift out of the wake; a few catch the light broadside.
                double glint = pow(.5 + .5*sin(12*u+i), 5);
                Vec3 drift = wind.drag().scale(.11*(1-u)).add(out.cross(UP).scale(.06*cos(angle+u*5)));
                Vec3 tail = q.add(drift).add(0, -.019-speed*2.25-.032*glint, 0);
                power *= (.43 + .57*glint) * (1 - .23*rest) * faceClearance(eye,brow,q.lerp(tail,.5));
                if (power < .002) continue;
                ribbon(s, q, tail, size*3.1, .001, 0x8fc4ff, power*.52, 0);
                ribbon(s, q, tail, size*.91, .001, 0xe1fbff, power, 0);
                if (glint > .54) {
                    double shine = power*(glint-.54)*2;
                    disc(s,q,size*3.6,0x86b8ff,.58*shine);
                    disc(s,q,size*1.64,0xf4ffff,shine);
                    if ((i&3)==0) ribbon(s,q.add(0,size*4,0),q.add(0,-size*4,0),size*.31,0,0xe4eeff,shine,0);
                }
                continue;
            }
            disc(s, q, size * 4, 0x4497ff, power * .41);
            disc(s, q, size, 0xf5ffff, power);
            ribbon(s, q, q.add(out.scale(-.025 * peak)).add(wind.drag().scale(.21)).add(0, -(.04 + speed * 2 + .43 * peak), 0),
                    size * .61, 0, 0xbceaff, power, 0);
        }
    }

    // Tapered curls break up the veil above the shoulders. Each draws its own
    // rising tip and trailing hem, so the outline never becomes a flat cap.
    private static void silverFlames(CrimsonScene s, Vec3 foot, Flow wind, double t, double a, double energy, Trail trail, float pt) {
        Vec3 view = eye.subtract(foot).multiply(1,0,1).normalize();
        for (int i=0; i<15; i++) {
            // Each tongue peels away from the rising column. A shared gust
            // bends neighbouring tips a little later than their roots.
            double phase = t*(.059+.014*sin(i*3.71)) + .618*i;
            double u = phase-floor(phase);
            Vec3 source = trail == null ? foot : trail.origin(foot, u*12,pt);
            double angle = i*2.4 + 2.1*floor(phase) + .27*sin(.073*t+i) + wind.spin()*(1-u);
            Vec3 out = new Vec3(cos(angle),0,sin(angle));
            double back = 1-ease(-.18,.36,view.dot(out));
            if (back <= 0) continue;
            double root = .09 + .51*(.5+.5*sin(i*9.3)) + 1.18*u*u;
            double flicker = .5+.5*sin(5.93*i+4.9*u+.056*t);
            double span = (.62+.22*cos(i*7.45)+.25*energy+.24*flicker)*(.21+.79*sin(PI*pow(u,.75)));
            // The leeward flame breaks away early, leaving space between bursts.
            double gustSide = out.x*sin(.103*t)+out.z*cos(.079*t);
            double shedAt = .76+.19*gustSide;
            double gain = a*back*(.61+.39*energy)*sin(PI*u)*(.74+.22*sin(i*12.42))*(1-ease(shedAt,1,u));
            span *= 1+.24*gustSide;
            double drift = .16*u*(.5+.5*sin(.14*t+angle));
            Vec3 across = out.cross(UP);
            Vec3[] path = new Vec3[9];
            double[] wide = new double[9], bright = new double[9];
            for (int j=0;j<=8;j++) {
                double v = j/8., y = root+span*v;
                double gust = sin(.21*t-3.7*y+1.3*out.x)+.45*sin(.37*t-6.8*y+out.z);
                double r = .48+.17*sin(i*8.3)+.38*u*u+(.22+.23*energy)*sin(PI*v*.82)*u+.09*v*gust+drift*v;
                double whip = (.12*sin(v*5.2-u*6.28+i)+.15*gust)*v;
                Vec3 q = source.add(out.scale(r)).add(across.scale(whip)).add(0,y,0)
                        .add(wind.drag().scale(.14*y*v)).add(wind.tilt().scale(min(y,1.42)*(1-u)));
                // Broaden the base and let occasional tips shed into the updraft.
                double shed = ease(.31,.73,u)*ease(.25,.68,flicker);
                double neck = 1-shed*exp(-80*pow(v-.74+.31*u,2));
                double w = sin(PI*pow(v,.59))*(1-.48*v)*(.91+.57*flicker)*neck;
                path[j] = q;
                wide[j] = w;
                // Loose tips high above the head or far behind read as feathers against the sky. Measure from
                // the body: while falling, the trail the flame springs from still hangs overhead.
                bright[j] = gain*(1-ease(1.95,2.6,q.y-foot.y))*(1-ease(1.2,2.1,q.subtract(foot).horizontalDistance()));
            }
            strand(s,path,wide,.29,0x4f86ff,bright,.4);
            strand(s,path,wide,.15,0x9fd2ff,bright,.56);
            strand(s,path,wide,.06,0xf4faff,bright,.46);
        }
    }

    /** White-blue flickering tongues round the body. */
    private static void flames(CrimsonScene s, Player p, float pt, double t, double a, Random rand) {
        Vec3 foot = p.getPosition(pt);
        double h = p.getBbHeight();
        if (p == mc.player && mc.options.getCameraType().isFirstPerson() && !cutscene()) return;
        Vec3 view = eye.subtract(foot).multiply(1, 0, 1).normalize();
        for (int i = 0; i < 32; i++) {
            double ang = i * PI / 16 + .12 * sin(t * .16 + i);
            double phase = (rand.nextDouble() + t * (.033 + .025 * rand.nextDouble())) % 1;
            Vec3 out = new Vec3(cos(ang), 0, sin(ang));
            double light = a * sin(PI * phase) * (1 - .89 * max(0, out.dot(view)));
            double y = phase * h * .94;
            Vec3 base = foot.add(out.scale(.33 + .16 * sin(phase * PI))).add(0, y, 0);
            Vec3 bend = base.add(out.scale(.12 + .12 * sin(t * .37 + i))).add(0, .39, 0);
            Vec3 tip = base.add(out.scale(.18 * cos(t * .4 + i))).add(0, .62 + .43 * rand.nextDouble(), 0);
            int blue = i % 4 == 0 ? 0x5945ff : 0x257dff;
            ribbon(s, base, bend, .06, .29, blue, 0, .64 * light);
            ribbon(s, bend, tip, .29, 0, blue, .64 * light, 0);
            ribbon(s, base, bend, .01, .095, 0xd3faff, 0, .94 * light);
            ribbon(s, bend, tip, .095, 0, 0xffffff, .94 * light, 0);
        }
        arc(s, foot.add(0, .06, 0), UP, .77, t * .13, 4.4, .045, 0xc4f5ff, a);
    }

    // These models never enter the level or share bones with the live renderer.
    private static PlayerModel<AbstractClientPlayer> echoWide, echoSlim;

    static double echoLag(double length, int index) {
        return min(length * (.32 + .23 * index), 1.16 + index * (1.16 + index * .12));
    }

    static double echoLift(double length, double lag) {
        // A shallow arc clears ledges, with both endpoints planted even on short steps.
        double u = min(1, lag / min(length, 8));
        return min(.62, length * .09) * 4 * u * (1 - u);
    }

    // Older silhouettes lose cohesion first. The departure imprint stays briefly at the takeoff point.
    static double echoOpacity(int i, double t) {
        double onset = i == 3 ? 0 : .36 * (2 - i);
        double life = i == 3 ? 9.5 : 9 - 1.55*i;
        return (i == 3 ? .43 : .58 - .13*i) * ease(onset - .8, onset + .48, t)
                * (1 - ease(onset + .65, life, t));
    }

    private static PlayerModel<AbstractClientPlayer> echoModel(AbstractClientPlayer p) {
        boolean slim = p.getSkin().model() == PlayerSkin.Model.SLIM;
        if (slim && echoSlim == null) echoSlim = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
        if (!slim && echoWide == null) echoWide = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        var m = slim ? echoSlim : echoWide;
        // A model that never went through an entity renderer still counts as a baby and draws half size.
        m.young = false;
        m.setAllVisible(true);
        // Step echoes and dodge ghosts share it, and each sets only the bones it needs.
        for (var bone : new net.minecraft.client.model.geom.ModelPart[]{m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) bone.resetPose();
        return m;
    }

    private static void afterimages(RenderLevelStageEvent e, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof AbstractClientPlayer p)
                || p.isInvisibleTo(mc.player) || p.isSpectator()) return;
        Vec3 travel = c.f.pos().subtract(c.f.look());
        double len = travel.length(), t = c.age(pt);
        if (len < .65) return;
        Vec3 dir = travel.normalize(), camera = e.getCamera().getPosition();
        float yaw = dir.horizontalDistance() < .01 ? c.f.angle() : (float)toDegrees(atan2(-dir.x, dir.z));
        var m = echoModel(p);
        var buffers = mc.renderBuffers().bufferSource();
        var layer = RenderType.entityTranslucentEmissive(p.getSkin().texture());
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.set(e.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            for (int i = 3; i >= 0; i--) {
                boolean start = i == 3;
                if (!start && (GodWandConfig.CLIENT.liteVfx && i > 0 || len < 2.25 + 2.45 * i)) continue;
                double opacity = echoOpacity(i, t);
                if (opacity < .012) continue;
                // Let the wake follow through towards the landing, with a small lateral weight shift.
                double follow = ease(0, 8, t);
                double lag = start ? len : echoLag(len, i) * (1 - .32 * follow);
                double phase = 1.21 - 1.32*i + .48*follow;
                float stride = start ? -.18f : (float)sin(phase);
                float lean = start ? .17f : (float)(.41 + .25*cos(phase));
                Vec3 feet = c.f.pos().subtract(dir.scale(lag))
                        .add(-dir.z*.16*stride, start ? 0 : echoLift(len, lag) + .09*cos(phase), dir.x*.16*stride);
                double alpha = .82 * opacity * ease(2, 3.8, camera.distanceTo(feet.add(0, 1, 0)));
                if (alpha < .012) continue;
                m.head.xRot = -.78f*lean;
                m.head.yRot = -.22f*stride;
                m.rightLeg.xRot = -.23f - .95f*stride;
                m.leftLeg.xRot = -.19f + .98f*stride;
                m.rightArm.xRot = .32f + 1.06f*stride;
                m.leftArm.xRot = .25f - 1.03f*stride;
                m.rightArm.zRot = .21f + .1f*stride;
                m.leftArm.zRot = -.18f + .09f*stride;
                m.hat.copyFrom(m.head);
                m.jacket.copyFrom(m.body);
                m.rightSleeve.copyFrom(m.rightArm);
                m.leftSleeve.copyFrom(m.leftArm);
                m.leftPants.copyFrom(m.leftLeg);
                m.rightPants.copyFrom(m.rightLeg);
                PoseStack pose = new PoseStack();
                pose.translate(feet.x-camera.x, feet.y-camera.y+.91, feet.z-camera.z);
                pose.mulPose(Axis.YP.rotationDegrees(180-yaw));
                pose.mulPose(Axis.XP.rotation(lean));
                pose.mulPose(Axis.YP.rotation(.22f*stride));
                pose.mulPose(Axis.ZP.rotation(-.09f*stride));
                pose.scale(-1, -1, 1);
                pose.translate(0, -.59, 0);
                m.renderToBuffer(pose, buffers.getBuffer(layer), LightTexture.FULL_BRIGHT,
                        OverlayTexture.pack(OverlayTexture.u(start ? .3f : .4f), OverlayTexture.v(false)),
                        argb(start ? 0x86d4ff : i == 0 ? 0x7be6ff : 0x4cb0ff, alpha));
            }
            buffers.endBatch(layer);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** A stance the dodge has already left, kept in the world for a few ticks. */
    private record Echo(Vec3 at, org.joml.Matrix4f root, net.minecraft.client.model.geom.PartPose[] parts, double born) {}
    // The stance before the dodge, then the held one as the body unwinds. Never two at once: they piled up into a smudge.
    private static final double[] ECHO_AT = {0, 5.2};
    // Plain light in the shape of the body. The skin's own whites and blacks turned grey when blended.
    private static final net.minecraft.resources.ResourceLocation LIGHT = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    static double ghost(double age) { return .42 * ease(0, .7, age) * (1 - ease(1.2, 5, age)); }

    private static void rememberStance(PlayerModel<?> m, AbstractClientPlayer p, Cue d, float pt) {
        double t = d.age(pt);
        int next = d.echoes.size();
        if (GodWandConfig.CLIENT.liteVfx || next >= ECHO_AT.length || t < ECHO_AT[next]) return;
        var stack = new PoseStack();
        rotate(stack, Axis.YP.rotationDegrees(180 - net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)));
        flip(p, stack, pt);
        var parts = new net.minecraft.client.model.geom.PartPose[]{m.head.storePose(), m.body.storePose(),
                m.rightArm.storePose(), m.leftArm.storePose(), m.rightLeg.storePose(), m.leftLeg.storePose()};
        d.echoes.add(new Echo(p.getPosition(pt), new org.joml.Matrix4f(stack.last().pose()), parts, t));
    }

    private static void echoes(RenderLevelStageEvent e, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof AbstractClientPlayer p) || p.isInvisibleTo(mc.player)
                || p == mc.player && mc.options.getCameraType().isFirstPerson() || dodges.get(p.getId()) != c) return;
        Vec3 camera = e.getCamera().getPosition();
        var m = echoModel(p);
        var buffers = mc.renderBuffers().bufferSource();
        var layer = RenderType.entityTranslucentEmissive(LIGHT);
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.set(e.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            for (var echo : c.echoes) {
                double alpha = ghost(c.age(pt) - echo.born) * ease(1.5, 2.8, camera.distanceTo(echo.at.add(0, 1, 0)));
                if (alpha < .012) continue;
                var bones = new net.minecraft.client.model.geom.ModelPart[]{m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
                for (int i = 0; i < bones.length; i++) bones[i].loadPose(echo.parts[i]);
                // The outer skin layer would light the same body twice.
                m.setAllVisible(false);
                for (var bone : bones) bone.visible = true;
                PoseStack pose = new PoseStack();
                // Same picture on screen, a block deeper, so a ghost only shows beside the body and never over it.
                float deeper = (float) (1 + 1.05 / max(1.5, camera.distanceTo(echo.at.add(0, 1, 0))));
                pose.scale(deeper, deeper, deeper);
                pose.translate(echo.at.x - camera.x, echo.at.y - camera.y, echo.at.z - camera.z);
                pose.mulPose(echo.root);
                pose.scale(-.9375f, -.9375f, .9375f);
                pose.translate(0, -1.501, 0);
                m.renderToBuffer(pose, buffers.getBuffer(layer), LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, argb(0x7fd6ff, alpha));
            }
            buffers.endBatch(layer);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** A turning crystal pane: white heart, tinted body, soft halo. Alpha blended, it keeps its colour in daylight. */
    private static void shard(CrimsonScene s, Vec3 p, double spin, double tilt, double size, double alpha, int tint) {
        alpha *= ease(.6, 1.6, p.distanceTo(eye));
        if (alpha < .02) return;
        Vec3 view = eye.subtract(p).normalize();
        Vec3 x = view.cross(UP).normalize(), y = x.cross(view);
        Vec3 u = x.scale(cos(spin)).add(y.scale(sin(spin)));
        double open = abs(cos(tilt));
        Vec3 v = u.cross(view).scale(size * (.13 + .47 * open));
        u = u.scale(size);
        Vec3[] rim = {u, v.add(u.scale(.24)), u.scale(-.82), v.scale(-1).subtract(u.scale(.15))};
        int heart = argb(0xf6ffff, alpha), edge = argb(tint, alpha * (.62 + .3 * open));
        int glow = argb(tint, alpha * .34), clear = argb(tint, 0);
        for (int i = 0; i < 4; i++) {
            Vec3 a = rim[i], b = rim[(i + 1) % 4];
            s.quad(p.add(a), p.add(b), p.add(b.scale(1.9)), p.add(a.scale(1.9)), glow, glow, clear, clear);
            s.quad(p, p.add(a), p.add(b), p, heart, edge, edge, heart);
        }
    }

    /** Pressure ring that breaks into segments as it spreads. {@code u} runs from 0 to 1. */
    private static void brokenRing(CrimsonScene s, Vec3 hub, Vec3 axis, double radius, double width, double u, double alpha, int tint) {
        if (u <= 0 || u >= 1) return;
        Vec3 x = axis.cross(abs(axis.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), y = axis.cross(x);
        for (int i = 0; i < 72; i++) {
            double hold = .5 + .3 * sin(i * .611 + 2.1) + .2 * sin(i * 1.571);
            double k = alpha * (1 - ease(.18 + .62 * hold, .36 + .64 * hold, u));
            if (k < .02) continue;
            double a0 = i * PI / 36, a1 = a0 + PI / 36;
            double w = width * (.35 + .65 * hold) * (1 - .8 * u) * min(1, k * 1.6);
            Vec3 a = x.scale(cos(a0)).add(y.scale(sin(a0))), b = x.scale(cos(a1)).add(y.scale(sin(a1)));
            k *= ease(.6, 1.8, eye.distanceTo(hub.add(a.scale(radius))));
            int core = argb(0xe9fdff, k), body = argb(tint, k * .7), clear = argb(tint, 0);
            s.quad(hub.add(a.scale(radius)), hub.add(b.scale(radius)), hub.add(b.scale(radius + w * .35)),
                    hub.add(a.scale(radius + w * .35)), core, core, body, body);
            s.quad(hub.add(a.scale(radius)), hub.add(b.scale(radius)), hub.add(b.scale(radius - w)),
                    hub.add(a.scale(radius - w)), core, core, clear, clear);
        }
    }

    /** Point on a standing body, in blocks: x across the shoulders, y up, z along the facing. */
    static Vec3 bodyPoint(int i) {
        double a = .5 + .5 * sin(i * 12.989), b = .5 + .5 * sin(i * 78.233 + 1.3), z = .11 * sin(i * 37.7);
        return switch (i % 6) {
            case 0 -> new Vec3(.42 * (a - .5), 1.42 + .4 * b, z * 1.7);
            case 1, 2 -> new Vec3(.46 * (a - .5), .74 + .66 * b, z);
            case 3 -> new Vec3((a < .5 ? -.35 : .35) + .1 * sin(i), .76 + .62 * b, z);
            default -> new Vec3((a < .5 ? -.13 : .13) + .07 * sin(i), .06 + .66 * b, z);
        };
    }

    /** The solid half of the step: the body left behind breaks up, the arriving one lands inside a jagged comet. */
    private static void stepBody(CrimsonScene s, Cue c, double t) {
        Vec3 to = c.f.pos(), from = c.f.look(), delta = to.subtract(from);
        double distance = delta.length();
        if (distance < .1) return;
        Vec3 dir = delta.scale(1 / distance);
        Vec3 side = dir.horizontalDistance() < .05 ? new Vec3(1, 0, 0) : dir.cross(UP).normalize();
        Vec3 front = UP.cross(side);
        boolean lite = GodWandConfig.CLIENT.liteVfx;
        boolean inside = mine(c.f) && mc.options.getCameraType().isFirstPerson();
        int tint = instincts.containsKey(c.f.source()) ? 0x8fa6ff : 0x2f9dff;

        // The imprint cracks from the feet up. A third of the pieces are dragged after the caster.
        for (int i = 0; i < (lite ? 16 : 54); i++) {
            Vec3 b = bodyPoint(i);
            double seed = .5 + .5 * sin(i * 5.17), birth = .5 + 1.3 * b.y;
            double u = (t - birth) / (8 + 8 * seed);
            if (u >= 1) continue;
            double go = max(0, u), out = go * (2 - go);
            Vec3 q = from.add(side.scale(b.x * (1 + 2.1 * out))).add(front.scale(b.z * (1 + 4 * out)))
                    .add(0, b.y + (.12 + .62 * seed) * out, 0)
                    .add(dir.scale(i % 3 == 0 ? min(distance, 7) * go * go : .5 * seed * out));
            shard(s, q, i * 1.7 + 1.6 * out, i + t * (.12 + .3 * seed), (.075 + .085 * seed) * (1 - .45 * go),
                    ease(-.4, .8, t) * (1 - ease(.42, 1, go)), tint);
        }
        // The nearer afterimages shed smaller flakes of their own as they fade.
        for (int i = 0; i < (lite || distance < 2.3 ? 0 : 30); i++) {
            int ghost = i % 3;
            double seed = .5 + .5 * sin(i * 9.31), u = (t - 1.4 - .5 * (2 - ghost) - 2 * seed) / (6 + 4 * seed);
            if (u <= 0 || u >= 1) continue;
            Vec3 b = bodyPoint(i * 7 + 1);
            double lag = echoLag(distance, ghost);
            Vec3 q = to.subtract(dir.scale(lag * (1 - .3 * u))).add(side.scale(b.x * (1 + 1.5 * u)))
                    .add(0, b.y + echoLift(distance, lag) + .42 * u * u, 0);
            shard(s, q, i * 2.3 - u, i + t * .3, .045 + .05 * seed, .9 * sin(PI * min(1, .25 + u)), tint);
        }
        // Loose ground kicked forward by the landing.
        int soil = groundTint(to);
        for (int i = 0; i < (lite ? 5 : 15); i++) {
            double seed = .5 + .5 * sin(i * 4.7), u = (t - .6) / (7 + 5 * seed);
            if (u <= 0 || u >= 1) continue;
            Vec3 out = new Vec3(cos(i * 2.4), 0, sin(i * 2.4));
            Vec3 q = to.add(out.scale(.35 + (.5 + .9 * seed) * u)).add(dir.scale(.9 * u * seed))
                    .add(0, .05 + (2.1 + 1.8 * seed) * u * (1 - u), 0);
            if (q.distanceToSqr(eye) < 7) continue;
            chip(s, q, out, i + t * .4, .025 + .035 * seed, .9, 1 - ease(.6, 1, u),
                    tone(soil, .8, .05), tone(soil, .56, 0), tone(soil, .34, 0));
        }
        brokenRing(s, to.add(0, .07, 0), UP, .45 + 2.5 * (1 - pow(1 - min(1, t / 11), 2.4)), .34, t / 11, .85, tint);
        if (inside) return;

        // Shreds of light snap onto the body as it arrives.
        for (int i = 0; i < (lite ? 6 : 20); i++) {
            double seed = .5 + .5 * sin(i * 3.31), u = t / (2.4 + 1.6 * seed);
            if (u >= 1) continue;
            Vec3 b = bodyPoint(i * 5 + 2);
            Vec3 q = to.add(side.scale(b.x)).add(0, b.y, 0)
                    .add(side.scale(b.x * 3.4).subtract(dir.scale(1.1 + 1.6 * seed)).add(0, .7 * sin(i), 0).scale((1 - u) * (1 - u)));
            shard(s, q, i + 2 * u, i + t * .5, .10 * (1 - .5 * u), 1 - ease(.7, 1, u), tint);
        }
        Vec3 core = to.add(0, .92, 0);
        double k = ease(-.5, .4, t) * (1 - ease(2.2, 7.5, t));
        if (k > .01) {
            comet(s, core, dir, min(distance, 15) * (1 - ease(.4, 7, t)), t, k, tint);
            corona(s, core, dir, (1.18 + .1 * t) * (1 - .3 * ease(3, 7, t)), t, k, tint);
        }
        brokenRing(s, core.subtract(dir.scale(.5 + .22 * t)), dir, .7 + 1.5 * (1 - pow(1 - min(1, t / 8), 2)), .24, t / 8, .8, tint);
    }

    /** Jagged ki shell held behind the body, its teeth swept away from the motion. Redrawn every tick like hand animation. */
    private static void corona(CrimsonScene s, Vec3 core, Vec3 dir, double reach, double t, double alpha, int tint) {
        Vec3 view = eye.subtract(core).normalize();
        alpha *= ease(1.4, 3, eye.distanceTo(core));
        Vec3 x = view.cross(UP).normalize(), y = x.cross(view);
        Vec3 back = view.scale(dir.dot(view)).subtract(dir);
        Vec3 hub = core.subtract(view.scale(.42));
        int beat = (int) floor(t / 2), count = GodWandConfig.CLIENT.liteVfx ? 18 : 44, ring = 32;
        int clear = argb(tint, 0), body = argb(0x3f8dff, alpha * .42);
        Vec3 last = x.scale(.7);
        for (int i = 1; i <= ring; i++) {
            Vec3 now = x.scale(cos(i * 2 * PI / ring) * .7).add(y.scale(sin(i * 2 * PI / ring)));
            s.quad(hub.add(last.scale(reach * .4)), hub.add(now.scale(reach * .4)), hub.add(now.scale(reach * .74)), hub.add(last.scale(reach * .74)), clear, clear, body, body);
            s.quad(hub.add(last.scale(reach * .74)), hub.add(now.scale(reach * .74)), hub.add(now.scale(reach * 1.08)), hub.add(last.scale(reach * 1.08)), body, body, clear, clear);
            last = now;
        }
        // Licks of uneven length, all bent the way the air is dragged. Straight even teeth read as a paper star.
        double[] wide = {.35, 1, .8, .42, .02}, bright = {.25, 1, .9, .6, 0};
        for (int i = 0; i < count; i++) {
            double jag = pow(.5 + .5 * sin(i * 41.3 + beat * 17.9), 2.2);
            double a = i * 2 * PI / count + .12 * sin(i * 3.1 + beat * 2.3);
            Vec3 out = x.scale(cos(a) * .7).add(y.scale(sin(a))), turn = x.scale(-sin(a)).add(y.scale(cos(a)));
            double trail = max(0, out.dot(back)), length = reach * (.3 + .6 * jag + trail * (.3 + 1.1 * jag));
            Vec3 bend = back.scale(.9).add(turn.scale(.45 * signum(turn.dot(back)) + .25 * sin(i * 2.3)));
            Vec3[] path = new Vec3[5];
            for (int j = 0; j < 5; j++) {
                double u = j / 4.;
                path[j] = hub.add(out.scale(reach * .6 + length * .75 * u)).add(bend.scale(length * u * u));
            }
            double thick = .05 + .09 * abs(sin(i * 12.7 + beat * 5.3));
            strand(s, path, wide, thick * 1.7, 0x3a8cff, bright, alpha * .7);
            strand(s, path, wide, thick * .62, 0xe9fdff, bright, alpha);
        }
    }

    /** Tapering wake of loose streaks. A single closed band read as a tube of glass. */
    private static void comet(CrimsonScene s, Vec3 core, Vec3 dir, double length, double t, double alpha, int tint) {
        if (length < .6) return;
        Vec3 side = dir.horizontalDistance() < .05 ? new Vec3(1, 0, 0) : dir.cross(UP).normalize(), top = side.cross(dir);
        int count = GodWandConfig.CLIENT.liteVfx ? 7 : 20;
        for (int i = 0; i < count; i++) {
            double seed = .5 + .5 * sin(i * 9.17), flick = .6 + .4 * sin(i * 5.3 + floor(t) * 2.7), a = i * 2.39996;
            double away = .08 + .6 * sqrt((i + .5) / count), span = length * (.3 + .7 * seed) * (1 - .35 * away);
            Vec3 radial = side.scale(cos(a) * .72).add(top.scale(sin(a)));
            Vec3[] path = new Vec3[9];
            double[] wide = new double[9], bright = new double[9];
            for (int j = 0; j <= 8; j++) {
                double u = j / 8.;
                Vec3 q = core.subtract(dir.scale(.2 + span * u))
                        .add(radial.scale(away * (1 - .55 * u) + .07 * u * sin(u * 7 + i - t * .8)));
                double lens = eye.distanceTo(q);
                path[j] = q;
                wide[j] = min(1, .3 * lens) * sin(PI * pow(.12 + .88 * u, .45)) * (1 - .4 * u) + .02;
                bright[j] = alpha * flick * pow(1 - u, 1.2) * ease(1.3, 3.4, lens);
            }
            double broad = .1 + .16 * seed;
            strand(s, path, wide, broad, i % 3 == 0 ? tint : 0x2f7dff, bright, .62);
            strand(s, path, wide, broad * .34, i % 2 == 0 ? 0xf2ffff : 0x9fe8ff, bright, .95);
        }
    }

    /** The awakening breaks a crystal skin off the body. */
    private static void shatter(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt) - 62;
        if (t < 0 || t > 46 || !(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        Vec3 foot = p.getPosition(pt), front = face(c), side = front.cross(UP);
        for (int i = 0; i < (GodWandConfig.CLIENT.liteVfx ? 20 : 84); i++) {
            Vec3 b = bodyPoint(i);
            double seed = .5 + .5 * sin(i * 6.41), u = t / (20 + 26 * seed);
            if (u >= 1) continue;
            double out = 1 - pow(1 - u, 3.2);
            Vec3 way = side.scale(b.x * 2.4 + .5 * sin(i * 2.4)).add(front.scale(cos(i * 2.4))).normalize();
            Vec3 q = foot.add(side.scale(b.x)).add(front.scale(b.z)).add(way.scale((.6 + 3.4 * seed * seed) * out))
                    .add(0, b.y + (1 - .5 * seed) * out + (.7 + 1.9 * seed) * u, 0);
            // Keep the face clear for the camera in front of it.
            double open = faceClearance(eye, foot.add(0, p.getEyeHeight(), 0), q);
            shard(s, q, i * 1.7 + 2.2 * out, i + t * (.05 + .12 * seed), (.05 + .10 * seed * seed) * (1 - .62 * u),
                    open * (1 - ease(.5, 1, u)), 0x58c4ff);
        }
    }

    private static void stepTrails(CrimsonScene s, Cue c, double t) {
        if (t >= 13) return;
        Vec3 to = c.f.pos(), from = c.f.look(), delta = to.subtract(from);
        double distance = delta.length();
        if (distance < .1) return;
        Vec3 dir = delta.normalize(), side = dir.cross(UP);
        side = side.lengthSqr() < .001 ? new Vec3(1,0,0) : side.normalize();
        Vec3 across = side.cross(dir);
        boolean lite = GodWandConfig.CLIENT.liteVfx;
        double snap = 1 - ease(.4, 5, t);
        int tint = instincts.containsKey(c.f.source()) ? 0xc3ccff : 0x45baff;
        // Split the wake into staggered, tapering slipstreams. Leave gaps across long jumps.
        for (int i = 0; i < (lite ? 6 : 13); i++) {
            double a = i*2.39996, seed = .5 + .5*sin(i*78.91);
            boolean leaving = i%4 == 0;
            double life = t / (4 + seed*6);
            if (life >= 1) continue;
            double span = min(distance*.89, (leaving ? 2 : 3) + seed*min(14, distance*.64));
            double width = .014 + .042*seed;
            Vec3 hub = (leaving ? from : to).add(0,.94,0);
            Vec3 offset = side.scale(.45*cos(a)).add(across.scale(.83*sin(a)));
            Vec3 prev = null;
            for (int j = 0; j <= 6; j++) {
                double u = j / 6., q = life + (1-life)*u;
                Vec3 cross = offset.scale(.71 + .57*q + .14*sin(6*q+a+t*.42));
                Vec3 node = hub.add(cross).add(dir.scale((leaving ? 1 : -1)*span*(.065 + q*q)));
                if (prev != null) {
                    double k = (1-life)*(1-u)*(.43 + .30*cos(3*u+a));
                    ribbon(s,prev,node,width*2.9,width*2.5,tint,k*.44,k*.33);
                    ribbon(s,prev,node,width,width*.54,0xe2ffff,k,k*.78);
                }
                prev = node;
            }
        }
        if (snap > 0 && (!mine(c.f) || !mc.options.getCameraType().isFirstPerson())) {
            Vec3 core = to.add(0,.88,0).subtract(dir.scale(.36));
            disc(s,core,1.39,tint,.33*snap);
        }
    }

    private static Cue localStep(float pt) {
        for (int i = marks.size()-1; i >= 0; i--) {
            Cue c = marks.get(i);
            if (mine(c.f) && c.f.kind() == Kind.KI_TELEPORT && c.age(pt) < 10) return c;
        }
        return null;
    }

    private static void mark(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        Vec3 at = c.f.pos();
        switch (c.f.kind()) {
            case KI_TELEPORT -> stepTrails(s, c, t);
            case KI_DODGE -> {
                var entity = mc.level.getEntity(c.f.source());
                if (!(entity instanceof Player p)) return;
                Flow wind = flow(instincts.get(p.getId()), p, pt);
                Vec3 now = p.getPosition(pt);
                Vec3 head = now.add(0,p.getEyeHeight(),0).add(wind.tilt().scale(1.05));
                double k = 1 - ease(0, 7, t);
                if (k <= 0) return;
                Vec3 mid = at.add(0, c.style == 3 ? 1.52 : 1.14, 0);
                Vec3 look = c.f.look().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : c.f.look().normalize();
                Vec3 axis = c.style == 3 ? UP : look;
                double sweep = .29 + 1.09*ease(0, 7, t);
                Vec3 front = Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot));
                Vec3[] path = new Vec3[9];
                double[] wide = new double[9], bright = new double[9];
                for (int j = 0; j <= 8; j++) {
                    double u = j / 8.;
                    path[j] = now.add(0, 1.3, 0).add(dodgeTilt(front, c.style, c.side, t - 2.7*u)).subtract(front.scale(.2));
                    wide[j] = sin(PI*pow(1 - u, .7)) + .2*(1 - u);
                    bright[j] = k * (1 - u) * faceClearance(eye, head, path[j]);
                }
                if (path[0].distanceToSqr(path[8]) > .01) {
                    strand(s, path, wide, .3, 0x3f8cff, bright, .5);
                    strand(s, path, wide, .16, 0xa8e2ff, bright, .7);
                }
                if (!GodWandConfig.CLIENT.liteVfx && k > 0) {
                    Vec3 tangent = axis.cross(abs(axis.y) > .9 ? new Vec3(1,0,0) : UP).normalize();
                    Vec3 normal = axis.cross(tangent);
                    for (int j=0;j<8;j++) {
                        double phi = j*2.4 + .37*c.style;
                        Vec3 radial = tangent.scale(cos(phi)).add(normal.scale(sin(phi)));
                        Vec3 end = mid.add(radial.scale(sweep*(1.1+.21*sin(j*7.1))));
                        Vec3 tail = end.add(axis.scale(.14+.22*cos(j))).subtract(radial.scale(.1+.16*k));
                        ribbon(s,end,tail,.024,.001,0xc1faff,k*.79*faceClearance(eye,head,end.lerp(tail,.5)),0);
                    }
                }
                Vec3 across = look.cross(UP).normalize();
                for (int i = 0; i < 4; i++) {
                    double phase = i*2.4+c.style;
                    double h = .26 + i*.34+.13*sin(phase);
                    Vec3 start = at.add(0,h+.18*cos(phase),0).lerp(now,.34*(1+sin(phase)));
                    Vec3 end = now.add(0,h,0).add(wind.tilt().scale(h)).add(across.scale(.17*sin(phase)));
                    if (start.distanceToSqr(end) < .003) continue;
                    Vec3 control = start.lerp(end,.42).add(wind.drag().scale(.26)).add(0,.38*sin(phase)+.23*k,0);
                    Vec3 prev = start;
                    for (int n = 1; n <= 6; n++) {
                        double u = n / 6.;
                        Vec3 next = bez(start, control, end, u);
                        double w = (.017+.026*abs(sin(phase)))*faceClearance(eye,head,prev.lerp(next,.5));
                        ribbon(s,prev,next,w*sin(PI*(u-1./6)),w*sin(PI*u),0xc9f4ff,.74*k,.65*k);
                        prev = next;
                    }
                }
            }
            case KI_BOMB_HIT -> {
                double r = c.f.width(), k = 1 - ease(10, 60, t);
                if (t < 22) {
                    double front = 1 - exp(-.16 * t);
                    for (int i = 0; i < 4; i++) {
                        double a = i * 2.39996;
                        arc(s, at.add(0, .7 + 3 * front + sin(3*a), 0), UP,
                                r * (.62 + (1.7 + .27*sin(a*4))*front), a, .5 + .36*abs(sin(a)),
                                1.4 - .9*front, 0xaeeeff, (1-ease(2,8,t))*.42);
                    }
                }
                if (!GodWandConfig.CLIENT.liteVfx) {
                    // Fragments leave the rim on separate arcs, then fall back as the light fades.
                    Random rand = new Random(c.seed);
                    for (int i = 0; i < 22; i++) {
                        double a = i * 2.39996, speed = .45 + rand.nextDouble() * .94;
                        double rise = .44 + 1.88 * rand.nextDouble(), dt = t - 6 * rand.nextDouble();
                        if (dt < 0 || dt > 39) continue;
                        Vec3 out = new Vec3(cos(a),0,sin(a));
                        Vec3 node = at.add(out.scale(r*.39 + dt * speed)).add(0, dt*(rise-.045*dt), 0);
                        double heat = ease(0,4,dt)*(1-ease(14,39,dt));
                        Vec3 velocity = out.scale(speed).add(0,rise-.09*dt,0);
                        double hot = heat*(1-ease(6,23,dt));
                        disc(s,node,.4,0x57ceff,.5*hot);
                        ribbon(s,node,node.subtract(velocity.scale(.8+.4*sin(i))),.1,0,0xeeffff,.8*hot,0);
                    }
                }
                // Fade on the same clock even after the post pass releases the camera.
                if (mine(c.f)) k *= .35 * (1 - ease(4, 13, t));
                double grow = ease(0, 12, t);
                double rays = k * (1 - ease(2, 7, t)) * .53;
                for (int i = 0; i < 24; i++) {
                    double angle = i * PI / 12 + .09 * sin(i * 8.9), v = .3 + .7 * abs(sin(i * 13.3));
                    Vec3 dir = new Vec3(cos(angle), v * 1.6, sin(angle));
                    Vec3 root = at.add(dir.scale(r * .45 * grow));
                    Vec3 tip = at.add(dir.scale(r * (1.6 + v) * ease(0, 16, t)));
                    ribbon(s, root, tip, r * .15, 0, 0x2454ff, .47 * rays, 0);
                    ribbon(s, root, tip, r * .032, 0, 0xaeffff, .64 * rays, 0);
                }
                disc(s, at, r * (.6 + 1.2 * grow), 0x3389ff, .39 * k);
                disc(s, at, r * (.3 + .7 * grow), 0xffffff, .45 * k);
                ring(s, at.add(0, .5, 0), new Vec3(0, 1, 0), r * .5 + t * 1.6, 1.4, 0xd5ebff, .8 * k);
                ring(s, at.add(0, .5, 0), new Vec3(0, 1, 0), r * .3 + t * 1.0, .9, 0xffffff, .6 * k);
                ribbon(s, at, at.add(0, 90 * grow, 0), r * .5, r * .1, 0xbfe0ff, .6 * k, 0);
            }
            default -> {}
        }
    }

    private record Fragment(Vec3 start, Vec3 radial, double speed, double rise, double delay,
                            double size, double spin, int color, int cubes) {}

    // Sample intact material while the sphere is airborne. Never modify the level here.
    private static List<Fragment> sampleFragments(Cue c) {
        var result = new ArrayList<Fragment>();
        var random = new Random(c.seed);
        Vec3 target = c.f.look();
        double radius = c.f.width();
        int slabs = 0, blocks = 0;
        for (int i = 0; i < 700; i++) {
            double a = i * 2.39996, r = (.19 + random.nextDouble() * .76) * radius;
            double vein = .5 + .5 * sin(a * 5 + 1.5 * sin(a * 3));
            a += .15 * sin(a * 5);
            Vec3 out = new Vec3(cos(a), 0, sin(a));
            Vec3 offset = target.add(out.scale(r));
            BlockPos pos = BlockPos.containing(offset.add(0, random.nextDouble() * radius * .56, 0));
            if (!mc.level.hasChunkAt(pos)) continue;
            for (int j = 0; j < 20 && mc.level.isEmptyBlock(pos); j++) pos = pos.below();
            // The blast throws out the ground under the grass, with only a few leaves.
            if (!mc.level.getBlockState(pos).is(BlockTags.LEAVES) || random.nextInt(5) > 0) pos = pos.below(1 + random.nextInt(9));
            var state = mc.level.getBlockState(pos);
            Vec3 start = Vec3.atCenterOf(pos);
            if (state.isAir() || !state.getFluidState().isEmpty() || start.distanceTo(target) > radius) continue;
            int color = state.getMapColor(mc.level, pos).col;
            // Leaves and turf thrown through dust lose their green.
            if ((color >> 8 & 255) > max(color >> 16 & 255, color & 255)) color = 0x7d785f;
            // Three sizes: joined slabs, whole blocks, then grit.
            int cubes = slabs < 26 ? 4 + slabs % 4 : 1;
            double size = slabs < 9 ? 1.7 + .8 * random.nextDouble() : slabs < 26 ? .85 + .6 * random.nextDouble() : blocks < 95 ? .5 + .32 * random.nextDouble() : .11 + .2 * pow(random.nextDouble(), 2);
            if (slabs < 26) slabs++; else blocks++;
            double mass = min(1, size / 1.4);
            double speed = (.49 + random.nextDouble() * 1.28) * (1 - .3 * mass);
            double rise = (1.65 + vein * 1.5 + random.nextDouble() * 1.1) * (1 - .34 * mass);
            result.add(new Fragment(start, out, speed, rise, r * .16 + random.nextDouble()*4.,
                    size, (.16 + random.nextDouble()*.42) / (1 + 2*mass), color == 0 ? 0x887869 : color, cubes));
        }
        return result;
    }

    /** Leading edge of the fireball. The shader draws the same curve. */
    static double blastFront(double hit, double reach) {
        return 9 + (reach * 1.02 - 9) * (1 - exp(-.17 * hit));
    }

    private static void fragments(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt) - KiServer.BOMB_IMPACT;
        if (t < 0 || t > 66) return;
        double cover = blastFront(t, c.f.width()) * (1 - ease(15, 27, t));
        for (Fragment piece : c.fragments) {
            double u = t - piece.delay;
            if (u <= 0 || u >= 54) continue;
            // Render only where the server actually removed the original block.
            if (!mc.level.isEmptyBlock(BlockPos.containing(piece.start))) continue;
            Vec3 pos = piece.start.add(piece.radial.scale(piece.speed * u * (1 - .008*u)))
                    .add(0, u * (piece.rise - (.056 + .012 * piece.size) * u), 0);
            // The fireball is opaque. Pieces show once they outrun it or it tears open.
            if (pos.distanceTo(c.f.look()) < cover * .97) continue;
            double alpha = ease(0, 2, u) * (1 - ease(41, 54, u)) * ease(1, 5, pos.distanceTo(eye));
            Vec3 velocity = piece.radial.scale(piece.speed*(1-.016*u)).add(0,piece.rise-(.112+.024*piece.size)*u,0);
            if (piece.cubes > 1) {
                Vec3 tail = pos.subtract(velocity.scale(4.6));
                ribbon(s,pos,tail,1.7*piece.size,.4,0x77716a,.5*alpha,0);
            }
            if (piece.size > .5 && u < 14) {
                double heat = alpha*(1-ease(3,14,u));
                Vec3 tail = pos.subtract(velocity.scale(.8));
                ribbon(s,pos,tail,.5*piece.size,0,0x549fff,.4*heat,0);
            }
            double hot = .62 * (1 - ease(3, 16, u));
            int top = tone(piece.color, .84, hot), side = tone(piece.color, .58, hot*.7), under = tone(piece.color, .32, hot*.35);
            double turn = piece.spin * u;
            Vec3 x = piece.radial.scale(cos(turn)).add(UP.scale(sin(turn))), h = UP.scale(cos(turn)).subtract(piece.radial.scale(sin(turn)));
            Vec3 z = piece.radial.cross(UP);
            for (int i = 0; i < piece.cubes; i++) {
                Vec3 cube = i == 0 ? pos : pos.add(x.scale(1.9*piece.size*((i&1)*2-1)*(i>4?0:1)))
                        .add(z.scale(1.64*piece.size*(i>2?1:0))).add(h.scale(1.9*piece.size*(i>4?i==5?1:-1:0)));
                chip(s, cube, piece.radial, turn, piece.size, 1, alpha, top, side, under);
            }
        }
    }

    /** Sphere position for its age: above the caster, then thrown at the target. */
    static Vec3 bombAt(Cue c, double t) {
        Vec3 from = c.f.pos(), to = c.f.look();
        if (t < KiServer.BOMB_THROW) return from.add(0, .4 * sin(t * .08) * (1 - ease(KiServer.BOMB_THROW - 20, KiServer.BOMB_THROW, t))
                - 1.7 * ease(KiServer.BOMB_THROW - 22, KiServer.BOMB_THROW - 5, t) * (1 - ease(KiServer.BOMB_THROW - 5, KiServer.BOMB_THROW, t)), 0);
        if (t >= KiServer.BOMB_IMPACT) return to;
        double u = (t - KiServer.BOMB_THROW) / KiServer.BOMB_FLIGHT;
        // Accelerate out of the overhead hold. The apex delays the drop, keeping
        // the lower limb clear of the ground until the final approach.
        double travel = u * (.24 + u * (1.3 - .54 * u));
        // An early push, or the ball hangs there for half a second after the arms have finished.
        travel += 2.2 * u * u * pow(1 - u, 5);
        // Keep the centre above the rim until the last few ticks, then drive it into the target.
        double altitude = min(24, from.distanceTo(to) * .27) * u*u * (1 - u*u*u*u) * 1.94;
        return from.lerp(to, travel).add(0, altitude, 0);
    }
    static double bombRadius(double t) {
        return KiServer.BOMB_SPHERE * (.034 + .22 * ease(13, 65, t)
                + .40 * ease(46, 119, t) + .29 * ease(98, 161, t) + .056 * ease(145, 186, t));
    }
    private static void bomb(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        if (t >= KiServer.BOMB_IMPACT) return;
        Vec3 at = bombAt(c, t);
        double r = bombRadius(t);
        if (!lit || !mine(c.f)) {
            disc(s, at, r * 1.7, 0x245aff, .24);
            for (int i = 0; i < 4; i++) {
                double a = i * 2.4 + t * .016;
                Vec3 n = new Vec3(sin(a), cos(t * .024 + i), cos(a)).normalize();
                arc(s, at, n, r * (1.02 + .04 * (i % 3)), a + t * .09, 4.8, r * .033, 0x81dbff, .64);
                arc(s, at, n, r * 1.17, a - t * .06, 2.6, r * .018, 0xffffff, .8);
            }
        }
        boolean lite = GodWandConfig.CLIENT.liteVfx;
        Vec3 base = c.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0);
        double cast = t - KiServer.BOMB_THROW;
        if (cast > 0) {
            Vec3 feet = mc.level.getEntity(c.f.source()) instanceof Player p ? p.getPosition(pt) : base;
            if (cast < 9) {
                double u = ease(0, 9, cast);
                ring(s, feet.add(0, 2, 0), c.f.look().subtract(c.f.pos()).normalize(), .5 + 4.2 * u, .42 * (1 - u) + .05, 0xc4f4ff, .5 * (1 - u));
                ring(s, feet.add(0, .1, 0), UP, .4 + 4.6 * u, .3 * (1 - u) + .04, 0x7fd6ff, .4 * (1 - u));
            }
            Vec3 path = c.f.look().subtract(c.f.pos()).normalize();
            Vec3 side = path.cross(UP);
            side = side.lengthSqr() < .001 ? new Vec3(1,0,0) : side.normalize();
            Vec3 cross = path.cross(side);
            // The wake follows the actual ballistic path, with breaks between filaments.
            for (int i = 0; i < (lite ? 4 : 9); i++) {
                double a = i * 2.39996 + .18 * sin(i + cast * .081);
                Vec3 radial = side.scale(cos(a)).add(cross.scale(sin(a)));
                double span = min(cast, 3 + 6 * (.5 + .5 * sin(i * 3.4)));
                Vec3[] nodes = new Vec3[10];
                double[] wide = new double[10], bright = new double[10];
                for (int j = 0; j <= 9; j++) {
                    double u = j / 9.;
                    double curl = .29 * u * sin(a * 3 + u * 5 - cast * .14);
                    Vec3 drift = radial.scale(cos(curl)).add(path.cross(radial).scale(sin(curl)));
                    Vec3 node = bombAt(c, t - u * span).add(drift.scale(r * (1.01 + u * (.13 + .24 * sin(a*6 + u*3)))));
                    double fade = (1 - u) * ease(0, 7, cast) * (.62 + .38 * sin(i * 7 + cast * .17 - u * 4));
                    nodes[j] = node;
                    wide[j] = 1 - .8 * u;
                    bright[j] = fade;
                }
                strand(s, nodes, wide, .61, 0x218dff, bright, .27);
                strand(s, nodes, wide, .11, 0xb5faff, bright, .55);
            }
            for (int i = 0; i < 3; i++) {
                double u = (cast - i * 8) / 15;
                if (u < 0 || u >= 1) continue;
                Vec3 hub = bombAt(c, KiServer.BOMB_THROW + i * 8);
                ring(s,hub,path,r*(.96+.95*u),.16+.9*u,0x95ecff,.16*(1-u));
            }
            return;
        }
        double motion = c.gathering() ? clock - c.start + pt : t;
        double lift = ease(7, 27, t) * (1 - ease(177, 190, t));
        Vec3 foot = mc.level.getEntity(c.f.source()) instanceof Player p ? p.getPosition(pt) : base;
        for (int i = 0; i < (lite ? 10 : 36); i++) {
            double u = (motion * (.018 + .005 * sin(i)) + i * .618) % 1;
            double a = i * 2.39996 + .049 * motion + 2.1 * u;
            double span = (.55 + .9 * u) * (.8 + .28 * cos(i * 3.1));
            Vec3 mote = foot.add(span * cos(a), .08 + 4.8 * u * u, span * sin(a));
            double strength = lift * sin(PI * u);
            disc(s, mote, .15, 0x43dfff, strength * .48);
            ribbon(s, mote, mote.add(.09*sin(a), -.04 - .4*u, -.09*cos(a)), .034, 0, 0xddffff, strength, 0);
        }
        for (int i = 0; i < (lite ? 10 : 30); i++) {
            // Grit circling low around the feet, pulled in and lifted once per lap.
            double u = (motion * .011 * (1 + .4 * sin(i * 3.3)) + i * .382) % 1, a = i * 2.39996 + 3.4 * u;
            Vec3 out = new Vec3(cos(a), 0, sin(a));
            chip(s, foot.add(out.scale(1.95 - 1.05 * u)).add(0, .07 + .5 * u * u, 0), out, a + 4 * u, .022 + .03 * pow(.5 + .5 * sin(i * 7.7), 2),
                    1, lift * .62 * sin(PI * u), 0xd8f8ff, 0x7fdcff, 0x3fa8e8);
        }
        if (t < 8 || c.sources == null || motion > KiServer.BOMB_AIM) return;
        double on = ease(8, 27, t) * (1 - ease(140, KiServer.BOMB_AIM, t));
        if (on <= 0) return;
        var rand = new Random(c.seed);
        List<Vec3> from = new ArrayList<>(Arrays.asList(c.sources));
        for (var e : mc.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(48, 60, 48),
                x -> x.isAlive() && x.getId() != c.f.source())) {
            if (from.size() >= c.sources.length + 20) break;
            from.add(e.getPosition(pt).add(0, e.getBbHeight() * .6, 0));
        }
        int index = 0;
        for (Vec3 src : from) {
            boolean living = index++ >= c.sources.length;
            if (lite && !living && index % 3 != 0) continue;
            Vec3 delta = at.subtract(src);
            double bend = .27 + .63 * rand.nextDouble();
            Vec3 ctrl = src.lerp(at, .09).add(delta.cross(UP).scale(bend)).add(0, 10 + rand.nextDouble() * 13, 0);
            double phase = (t / (39 + rand.nextDouble() * 36) + rand.nextDouble()) % 1;
            double u = .12 * phase + .88 * phase * phase;
            double size = (living ? 1.14 : .48 + .46 * rand.nextDouble());
            int color = living ? 0xffe99b : src.y > base.y + 1.5 ? 0x65ffbd : 0x51cfff;
            double strength = on * ease(0, .16, phase) * (1 - ease(.87, 1, phase));
            double tail = .047 + .23 * pow(.5 + .5 * sin(index * 3.85), 2);
            // The last visible knot hits the near surface, not the hidden centre.
            Vec3 incoming = ctrl.subtract(at).normalize();
            Vec3 sink = at.add(incoming.scale(.98*r));
            Vec3 head = bez(src, ctrl, sink, u);
            double absorb = on*ease(.82,.98,phase)*(1-ease(.98,1,phase));
            if (!lite && absorb > .003) {
                disc(s,head,2.2*size,0x86cfff,.62*absorb);
                disc(s,head,.63*size,0xf4ffff,absorb);
            }
            disc(s, src, size * .8, color, .56 * on * (1 - phase));
            disc(s, head, 1.12 * size, color, .44 * strength);
            if (!lite && index % 3 != 0) {
                for (int j = 0; j < 4; j++) {
                    double a = 2.4*j + .094*t + index;
                    double lag = (.011+.015*j)*(.9+.32*sin(index+j*5.3));
                    double spread = (.18+.13*j)*sin(PI*phase);
                    Vec3 speck = bez(src,ctrl,sink,max(0,u-lag)).add(cos(a)*spread, .24*sin(2*a), sin(a)*spread);
                    chip(s, speck, new Vec3(cos(a),0,sin(a)), a, .045+.017*j, 1.14,
                            strength*.86, 0xffffff, color, color);
                }
            }
            disc(s, head, .44 * size, color, strength);
            disc(s, head, .22 * size, 0xffffff, strength);
            Vec3 prev = head;
            for (int j = 1; j <= 10; j++) {
                double f = j * .1;
                Vec3 next = bez(src, ctrl, sink, max(0, u - f * tail * (.42 + .58*phase)));
                double w = size * (1.1 - f) * (.52 + .48 * sin(PI * phase));
                ribbon(s, prev, next, .48*w, .42*w, color, .56*strength*(1.1-f), .56*strength*(1-f));
                ribbon(s, prev, next, .087*w, .076*w, 0xeaffff, strength*(1.1-f), strength*(1-f));
                prev = next;
            }
        }
    }
    private static Vec3 bez(Vec3 a, Vec3 b, Vec3 c, double u) {
        return a.scale((1 - u) * (1 - u)).add(b.scale(2 * u * (1 - u))).add(c.scale(u * u));
    }

    // ---------------------------------------------------------------- camera

    // Keep the lens outside the player while moving between opposite sides of the cast.
    // A short charge turns back from the angle already reached instead of snapping to front.
    static double waveOrbit(double held, double release) {
        // Three quarters from the ball side, so both hands frame it.
        double front = PI + (.82 - PI) * ease(0, 23, held);
        // Lead the blast just enough to keep the near edge of the beam off the lens.
        double turn = .145 * ease(0, 4, release) + .855 * ease(0, 12, release);
        return front + (2.11 - front) * turn;
    }

    private static CrimsonClient.View look(Vec3 from, Vec3 at, double roll, boolean detached) {
        Vec3 d = at.subtract(from);
        float yaw = (float) toDegrees(atan2(-d.x, d.z)), pitch = (float) -toDegrees(atan2(d.y, d.horizontalDistance()));
        return new CrimsonClient.View(from, yaw, pitch, (float) roll, detached);
    }
    /** Pull the lens in front of a wall between the subject and the wanted spot. */
    private static Vec3 clear(Entity e, Vec3 subject, Vec3 want) {
        var hit = mc.level.clip(new ClipContext(subject, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
        return hit.getType() == HitResult.Type.MISS ? want : hit.getLocation().lerp(subject, .12);
    }

    // Sample the camera boom, including its near plane. A single ray misses adjacent
    // ledges and can put the lens between the skull and a solid wall.
    private static double boomRoom(Entity p, Vec3 eye, Vec3 offset) {
        double distance = offset.length();
        if (distance < .001) return 1;
        double room = 1;
        for (int i = -1; i <= 1; i++) {
            Vec3 start = eye.add(0, i * .21, 0);
            Vec3 end = start.add(offset);
            var hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
            if (hit.getType() != HitResult.Type.MISS)
                room = min(room, max(0, (start.distanceTo(hit.getLocation()) - .32) / distance));
        }
        return room;
    }

    static double waveLift(double room) {
        return 1 - ease(.78, 1., room);
    }

    // Commit to the roomier side before winding up. Switching shoulders in the
    // middle of a shot would reverse the apparent travel of the beam.
    private static double orbitRoom(Player p, Vec3 eye, Vec3 side, Vec3 dir) {
        double sideRoom = boomRoom(p, eye, side.scale(5).add(0, .5, 0));
        double rearRoom = boomRoom(p, eye, side.scale(6).subtract(dir.scale(3.6)).add(0, 1.2, 0));
        return sideRoom + rearRoom * 1.5;
    }

    private static int chooseShoulder(Player p, Vec3 eye, Vec3 side, Vec3 dir) {
        // The left shoulder hides the ball. Take it only when the right is really blocked.
        return orbitRoom(p,eye,side,dir) + .8 < orbitRoom(p,eye,side.reverse(),dir) ? -1 : 1;
    }

    private static Vec3 rearOffset(Vec3 eye, Vec3 vanilla, Vec3 side, Vec3 dir, int sign, double tight) {
        // When backed against a wall the rear quadrant is blocked. Rest just
        // forward of the shoulder so a small yaw change cannot crest the ledge.
        Vec3 shoulder = eye.add(side.scale(sign*3.25)).add(dir.scale(.48)).add(0,.57,0);
        return vanilla.lerp(shoulder,tight);
    }

    private static Vec3 waveLens(Player p, Vec3 eye, Vec3 desired, double reveal, double blend) {
        Vec3 offset = desired.subtract(eye);
        double lift = waveLift(boomRoom(p, eye, offset.scale(1.24)));
        if (lift == 0) return desired;
        Vec3 high = offset.add(0, min(1.65 + 2.55*reveal, offset.horizontalDistance()*.66)*lift*blend, 0);
        return eye.add(high.scale(boomRoom(p, eye, high)));
    }

    record InstinctLens(double angle, double range, double height, double focus, double bank) {}

    // One continuous shot through the release, close-up and return to play.
    static InstinctLens instinctLens(double t, boolean rear) {
        double draw = ease(0,58,t), compress = ease(36,61,t);
        double burst = ease(62,96,t), calm = ease(98,150,t);
        double breathe = ease(136,168,t), pull = ease(162,207,t);
        double home = rear ? ease(166,220,t) : 0;
        double angle = -.8+.64*draw+.67*ease(51,94,t)-.53*calm-.14*breathe+(PI+.16)*home;
        double range = 3.56-1.47*draw-.22*compress+4.75*burst-5.36*calm-.17*breathe+2.91*pull;
        double height = 1.19+.2*draw-.56*compress-.23*burst+.82*calm+.11*breathe-.57*pull+.66*home;
        // Lift over the near shoulder and grass on the way back. The
        // endpoints have zero slope so control returns at vanilla eye height.
        if (rear) height += 1.42*exitArc(t);
        double focus = 1.08-.15*draw+1.95*burst-1.48*calm+.14*breathe-.46*pull+.54*home;
        return new InstinctLens(angle,range,height,focus,-1.34*draw+2.43*burst-1.09*calm);
    }

    static final double FAR_LENS = 23;

    /** How far the lens has withdrawn to take in the whole column. Same move, no cut. */
    static double farLens(double t) { return ease(68,87,t)*(1-ease(108,143,t)); }

    // Settle the far shot once, before the lens leaves. Hills call for a higher seat, a cave for none.
    private static void planFarLens(Cue cue, Player p, Vec3 foot, Vec3 front, Vec3 right, int side, boolean rear) {
        cue.farBack = 0;
        double best = 0;
        for (double up = 5.5; up < 21; up += 3) {
            double room = 1;
            for (int t = 78; t <= 118; t += 8) {
                var frame = instinctLens(t, rear);
                Vec3 out = front.scale(cos(frame.angle)).add(right.scale(side*sin(frame.angle)));
                // Sight line from the shins, or a crest in the foreground hides the caster.
                room = min(room, boomRoom(p, foot.add(0,.6,0), out.scale(FAR_LENS + 5).add(0,up,0)));
            }
            double score = room - .012*up;
            if (score <= best || room < .4) continue;
            best = score;
            cue.farBack = (FAR_LENS + 5)*room - 5;
            cue.farUp = up*room;
        }
    }

    // Foliage has an outline but no collision shape. Score the whole exit
    // arc once so the camera never swaps shoulders midway through a take.
    private static void planInstinctExit(Cue cue, Player p, Vec3 foot, Vec3 front, Vec3 right) {
        double best = Double.MAX_VALUE;
        for (int route=0;route<4;route++) {
            int sign = route%2==0 ? 1 : -1;
            double lift = route < 2 ? 0 : 1.24;
            double score = lift*.45;
            for (int t=175;t<=214 && score<best;t+=3) {
                var frame = instinctLens(t,true);
                Vec3 target = foot.add(0,frame.focus,0);
                Vec3 end = foot.add(front.scale(frame.range*cos(frame.angle)))
                        .add(right.scale(sign*frame.range*sin(frame.angle)))
                        .add(0,frame.height+lift*exitArc(t),0);
                var obstruction = mc.level.clip(new ClipContext(target,end,ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE,p));
                if (obstruction.getType()!=HitResult.Type.MISS) score++;
            }
            if (score<best) {
                best = score;
                cue.orbitSide = sign;
                cue.exitLift = lift;
            }
            if (best==0) return;
        }
    }

    private static double exitArc(double t) {
        return ease(171,198,t)*(1-ease(198,220,t));
    }

    public static CrimsonClient.View camera(Entity entity, float pt, Vec3 vanilla, float yaw, float pitch, float roll) {
        if (mc.player != entity || mc.level == null || world != mc.level || !(entity instanceof Player p)) return null;
        var cfg = GodWandConfig.CLIENT;
        double shake = cfg.cameraShake;
        var ins = localInstinct();
        if (cfg.kiCutscene && inCut(ins, pt)) {
            double t = ins.age(pt);
            Vec3 foot = ins.f.pos(), fwd = face(ins), right = new Vec3(-fwd.z, 0, fwd.x);
            var lensPath = instinctLens(t, cfg.instinctCamera == 0);
            if (ins.orbitSide == 0) {
                if (cfg.instinctCamera == 0) planInstinctExit(ins,p,foot,fwd,right);
                else ins.orbitSide = 1;
            }
            double yawOffset = lensPath.angle*ins.orbitSide, range = lensPath.range;
            double height = lensPath.height + ins.exitLift*exitArc(t), focus = lensPath.focus, bank = lensPath.bank*ins.orbitSide;
            if (ins.farBack < 0) planFarLens(ins, p, foot, fwd, right, ins.orbitSide, cfg.instinctCamera == 0);
            double far = farLens(t);
            double impulse = (.13 * ease(32, 55, t) + 1.43 * ease(60, 63, t)) * (1 - ease(64, 78, t)) * shake;
            Vec3 dir = fwd.scale(cos(yawOffset)).add(right.scale(sin(yawOffset)));
            Vec3 lens = foot.add(dir.scale(range + far*ins.farBack)).add(right.scale(.025 * impulse * sin(t * 1.23)))
                    .add(0, height + far*ins.farUp + .036 * impulse * sin(t * 1.71), 0);
            Vec3 subject = foot.add(0, focus, 0);
            // Tilt up as it backs away, so the column climbs out of the frame above the caster.
            return look(clear(p, subject, lens), subject.add(0, .21*far*ins.farBack, 0), bank, true);
        }
        var bomb = localBomb();
        if (cfg.kiCutscene && bomb != null && bomb.age(pt) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY) {
            double t = bomb.age(pt);
            Vec3 foot = p.getPosition(pt), target = bomb.f.look();
            Vec3 toward = target.subtract(foot).multiply(1, 0, 1);
            Vec3 fwd = toward.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, yaw) : toward.normalize(), right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 sphere = bombAt(bomb, t);
            Vec3 chest = foot.add(0, 1.37, 0);
            double cast = t - KiServer.BOMB_THROW;
            double hit = t - KiServer.BOMB_IMPACT;
            double pull = ease(18, 75, t), turn = ease(18, 150, t);
            // Follow the same side of the throwing arm throughout the shot.
            double wind = ease(138, 184, t), swing = ease(-4, 4, cast);
            // From the front the forward whip is foreshortened away. Slide to the profile before the release.
            double angle = .24 + .63 * turn - .21 * wind + .56 * ease(-20, -1, cast);
            Vec3 orbit = fwd.scale(cos(angle)).add(right.scale(sin(angle)));
            double close = 3.89 + .26 * swing + 2.8 * ease(2,11,cast);
            double wide = 3.6 + 18.5 * pull + 10.5 * ease(76, 130, t);
            double height = .54 + 1.3 * pull + 1.8 * ease(87, 137, t);
            Vec3 windup = foot.add(orbit.scale(wide + (close - wide) * wind))
                    .add(0, height + (.21 + .28 * swing - height) * wind, 0);
            double lift = .26 * pull + .17 * ease(93, 135, t);
            Vec3 hands = chest.lerp(sphere, lift * (1 - wind)).add(0,
                    .46 * ease(3, 22, t) + .29 * wind - .76 * swing, 0);
            double launch = ease(7, 23, cast), flight = ease(10, 36, cast);
            double shock = ease(-1, 6, hit), rise = ease(6, 48, hit);
            double slam = shake * sin(max(0, cast + 1) * .97) * exp(-max(0, cast + 1)*.28);
            double tear = max(0, hit - 12);
            double kick = shake * (sin(max(0, hit)*1.14) * exp(-max(0, hit)*.19) + .5 * sin(tear*1.3) * exp(-tear*.21));
            Vec3 focus = sphere.lerp(target, .23 * ease(5, 15, cast) * (1 - flight))
                    .add(0, 4 * flight + 6 * shock - 15 * rise, 0);
            // Keep the side view anchored by the caster as the ball passes overhead.
            // Let the projectile cross the frame before tracking its descent.
            Vec3 bankView = bomb.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0)
                    .add(right.scale(20)).add(fwd.scale(9)).add(0, 7.5, 0);
            // Keep the far wall and floor inside the fog range. Widen the
            // initial blast view more than the slower survey of the crater.
            double wideHit = min(1.5,max(1,bomb.f.width()/39.));
            double survey = wideHit + (1. - wideHit)*rise*.63;
            Vec3 rimView = target.add(right.scale((43 - 14 * rise)*survey))
                    .add(fwd.scale((-53 + 10 * rise)*survey)).add(0, (27 + 37 * rise)*survey, 0);
            Vec3 lens = bankView.lerp(rimView, ease(-4, 13, hit));
            // Raise the sight line over the crater rim, then tilt down to show the excavation.
            Vec3 pivot = chest.lerp(sphere.add(0, 8 * flight, 0), launch);
            Vec3 at = clear(p, pivot, windup.lerp(lens, launch))
                    .add(right.scale(.42*kick)).add(0, .24*slam + 1.84*kick, 0);
            double bank = -3.6 * sin(PI * turn) + 3.4 * sin(PI * launch) + 4.2 * kick - 3.6 * slam;
            // Start the pullback before tilting up. Keep the hands in the lower
            // third until there is room for the ball to cross the lens.
            Vec3 aim = hands.lerp(focus, launch*ease(9,22,cast));
            double sight = ease(141, KiServer.BOMB_AIM, t) * (1 - ease(KiServer.BOMB_AIM, 184, t));
            if (sight > 0) {
                Vec3 view = p.getViewVector(pt);
                Vec3 origin = p.getEyePosition(pt);
                Vec3 rear = clear(p, origin, origin.subtract(view.scale(5.4)).add(0, .46, 0)
                        .add(view.cross(UP).normalize().scale(2.05)));
                Vec3 mark = KiServer.bombAim(p, bomb.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0), bomb.f.width());
                Vec3 point = mark == null ? origin.add(view.scale(120)) : mark;
                // Sweep around the shoulder instead of crossing the caster on the way back.
                double sweep = sin(sight * PI);
                Vec3 outside = right.scale(3.1 * sweep);
                at = clear(p, origin, at.lerp(rear, sight).add(outside));
                Vec3 aimPoint = rear.add(point.subtract(rear).normalize().scale(7));
                aim = aim.lerp(aimPoint, sight).lerp(chest, .61 * sweep);
                bank *= 1 - sight;
            }
            if (hit > 91) {
                // Descend behind the caster while keeping the crater in frame. Blend
                // back to the live aim, including any turn the player made in flight.
                double back = ease(91, SPHERE_RECOVERY, hit);
                Vec3 shoulder = vanilla.add(right.scale(4)).add(fwd.scale(-7)).add(0, 12, 0);
                at = bez(at, shoulder, vanilla, back);
                Vec3 look = vanilla.add(p.getViewVector(pt).scale(max(10, target.distanceTo(foot))));
                aim = aim.lerp(look, ease(95, SPHERE_RECOVERY, hit));
                bank *= 1 - back;
                // Stop drawing the caster before the lens enters the head, including
                // at fractional ticks immediately before the HUD comes back.
                if (mc.options.getCameraType().isFirstPerson() && at.distanceToSqr(p.getEyePosition(pt)) < 1.44)
                    return new CrimsonClient.View(vanilla, yaw, pitch, roll, false);
            }
            return look(at, aim, bank, true);
        }
        // Keep the aiming direction under player control during the shoulder shot.
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_FRONT) {
            Cue charge = charges.get(p.getId()), shot = beams.get(p.getId());
            if (charge != null || shot != null) {
                double t = shot != null ? shot.age(pt) : charge.age(pt);
                double weight = shot == null ? ease(0, 14, t) : 1 - ease(shot.f.data() - 4, shot.f.data() + 6, t);
                double power = shot != null ? shot.f.angle() : min(1, t / charge.f.data());
                double surge = shot == null ? 0 : ease(3, 14, t);
                double kick = shot == null ? 0 : ease(2.6, 5, t) * (1 - ease(5, 14, t)) * shake;
                // Build up pressure, kick on launch and absorb the returning impulse.
                double launch = shot == null ? 0 : max(0, t - 2);
                double hit = shot == null ? 0 : ease(0, .84, launch) * exp(-.29 * launch) * (.48 + .52 * power);
                double rebound = shot == null ? 0 : max(0, t - 5);
                double impact = sin(1.08 * rebound) * exp(-.39 * rebound) * power;
                double load = shot == null ? .27 * power * power + .41 * CrimsonMotion.chargeBeat(power)
                        : .24 + .56 * exp(-.12 * launch) + .18 * power * pow(sin(.46 * launch), 4);
                // The hands snap up, the camera follows a little later, then settles.
                double rumble = shake * weight * (load + .85 * hit);
                double recoil = shake * hit * sin(1.11 * launch);
                double dx = rumble * (.52 * sin(1.56 * t) + .31 * sin(2.46 * t + .87));
                double dy = rumble * (.83 * sin(1.97 * t + .44) + .33 * sin(2.64 * t))
                        - 4.38 * recoil;
                dx += shake * .93 * impact;
                dy += shake * 1.96 * impact;
                double bank = rumble * .47 * sin(t * 1.22) - shake * .71 * impact + .86 * recoil;
                if (mc.options.getCameraType().isFirstPerson()) {
                    return new CrimsonClient.View(vanilla, (float) (yaw + dx * .61),
                            (float) (pitch + dy * .72), (float) (roll + bank), false);
                }
                Vec3 eye = p.getEyePosition(pt), dir = p.getViewVector(pt);
                Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
                double held = shot == null ? t : power * KiServer.CHARGE_FULL / (1 + shot.f.end());
                double release = shot == null ? 0 : t;
                double enter = ease(0, 23, held);
                double draw = ease(0, 1, power);
                Cue cast = shot != null ? shot : charge;
                if (cast.orbitSide == 0) {
                    cast.orbitSide = rearShoulder != 0 ? rearShoulder : chooseShoulder(p,eye,side,dir);
                }
                double tight = 1-ease(1.35,2.55,vanilla.distanceTo(eye));
                rearShoulder = tight > 0 ? cast.orbitSide : 0;
                double arc = (waveOrbit(held, release)-1.72*tight*(1-enter))*cast.orbitSide;
                double reveal = ease(0, 11, release);
                double close = enter * (1 - reveal);
                double range = 4 - close * (1.03 + 1.05 * draw) + 3.34 * surge
                        + .71 * kick + .32 * surge * ease(14, 47, t) + .2 * recoil;
                Vec3 offset = eye.add(side.scale(range * sin(arc))).add(dir.scale(range * cos(arc)))
                        .add(0, -close * (.42 - .16 * draw) + 1.11 * surge, 0);
                Vec3 target = eye.add(side.scale(.22 * close)).add(dir.scale(.56 * reveal + 5.14 * surge))
                        .add(0, -(.51 - .14 * draw) * close - .33 * reveal * (1 - surge), 0);
                double blend = shot == null ? ease(0, 6, t) : 1 - ease(shot.f.data() - 10, shot.f.data() + 6, t);
                Vec3 rear = rearOffset(eye,vanilla,side,dir,cast.orbitSide,tight);
                Vec3 lens = waveLens(p, eye, rear.lerp(offset, blend), reveal, max(tight,blend));
                if (lens.distanceToSqr(eye) < 1.44)
                    return new CrimsonClient.View(eye, yaw, pitch, roll, false);
                CrimsonClient.View view = look(lens,
                        eye.add(dir).add(0,-.47*tight,0).lerp(target, blend), -1.64 * kick, true);
                return new CrimsonClient.View(view.pos(), (float) (view.yaw() + dx),
                        (float) (view.pitch() + dy), (float) (view.roll() + bank), true);
            }
        }
        Cue step = localStep(pt);
        if (step != null && shake > 0) {
            double t = step.age(pt), pulse = (1 - ease(0, 9, t)) * min(1, shake);
            double kick = pulse * cos(t * .77);
            if (!mc.options.getCameraType().isFirstPerson()) {
                Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
                Vec3 pivot = p.getEyePosition(pt);
                double track = pulse * (.73 + .27 * ease(0, 1.7, t));
                Vec3 lens = clear(p, pivot, vanilla.add(side.scale(3.21*track)).add(0,.86*track,0));
                Vec3 aim = vanilla.add(Vec3.directionFromRotation(pitch,yaw).scale(max(1, vanilla.distanceTo(pivot))));
                return look(lens, aim.add(0,-.53*pulse,0), roll-2.8*kick, true);
            }
            // Catch up from just behind the eyes, then settle without changing the player's aim.
            Vec3 travel = step.f.pos().subtract(step.f.look());
            double lag = min(.72, travel.length()*.16) * (1 - ease(0, 4.6, t)) * min(1, shake);
            Vec3 lens = clear(p, vanilla, vanilla.subtract(travel.normalize().scale(lag)));
            return new CrimsonClient.View(lens, yaw, (float)(pitch+.56*kick), (float)(roll-2.35*kick), false);
        }
        // Keep the same shoulder in tight quarters before and after the orbit.
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK && KiServer.equipped(p)) {
            Vec3 eye = p.getEyePosition(pt);
            double tight = 1-ease(1.35,2.55,vanilla.distanceTo(eye));
            if (tight > 0) {
                Vec3 dir = p.getViewVector(pt), side = Vec3.directionFromRotation(0,yaw+90);
                // Keep this shoulder until vanilla has cleared the wall. Re-scoring
                // each frame swaps sides when turning past a block corner.
                if (rearShoulder == 0) rearShoulder = chooseShoulder(p,eye,side,dir);
                Vec3 rear = rearOffset(eye,vanilla,side,dir,rearShoulder,tight);
                Vec3 lens = waveLens(p,eye,rear,0,tight);
                if (lens.distanceToSqr(eye) > 1.44)
                    return look(lens,eye.add(dir).add(0,-.47*tight,0),roll,true);
            } else rearShoulder = 0;
        } else rearShoulder = 0;
        // First-person option: tilt toward each dodge.
        var d = dodges.get(p.getId());
        if (d != null && cfg.instinctCamera == 1 && mc.options.getCameraType().isFirstPerson()) {
            double t = d.age(pt), k = dodgeWeight(d.style, t) * shake;
            int type = d.style;
            Vec3 fwd = Vec3.directionFromRotation(0, yaw), right = new Vec3(-fwd.z, 0, fwd.x);
            double side = type == 1 ? -1 : type == 2 ? 1 : type == 4 ? 1 : 0;
            Vec3 pos = vanilla.add(right.scale(side * .35 * k)).add(fwd.scale(type == 0 || type == 5 ? -.3 * k : 0)).add(0, type == 3 ? -.45 * k : 0, 0);
            return new CrimsonClient.View(pos, yaw, (float) (pitch + (type == 0 ? -6 * k : 0)), (float) (roll + side * 14 * k + (type == 4 ? 10 * k : 0)), false);
        }
        return null;
    }

    // ---------------------------------------------------------------- poses

    public static boolean poweringUp(LivingEntity entity, float pt) {
        return inCut(instincts.get(entity.getId()), pt);
    }

    /** Rotation between upper arm and forearm, in radians. A rigid chestplate
     * keeps the original arm mesh so its sleeves cannot intersect a bent elbow. */
    public static float elbow(LivingEntity entity, float pt) {
        Cue cue = instincts.get(entity.getId());
        if (cue == null && !charges.containsKey(entity.getId()) && !beams.containsKey(entity.getId())) return 0;
        if (!entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()) return 0;
        var charge = charges.get(entity.getId());
        if (charge != null) return (float) (ease(0, 7, charge.age(pt)) * (.84 + .21 * ease(0, charge.f.data(), charge.age(pt))));
        var beam = beams.get(entity.getId());
        if (beam != null) return (float) ((.84 + .21 * ease(0,1,beam.f.angle())) * (1 - ease(0, 2.5, beam.age(pt))));
        var slip = dodges.get(entity.getId());
        if (slip != null) {
            double age = slip.age(pt);
            double bend = dodgeWeight(slip.style,age-.36);
            if (slip.previousDodge != null && age < CHAIN) {
                var prior = slip.previousDodge;
                double last = dodgeWeight(prior.style,prior.age(pt)-.36);
                bend = last+(bend-last)*ease(0,CHAIN,age);
            }
            return (float)(bend*.86);
        }
        if (!inCut(cue, pt)) return 0;
        double t = cue.age(pt);
        double coil = ease(5, 34, t) * (1 - ease(59, 65, t));
        double drive = ease(60, 68, t) * (1 - ease(106, 136, t));
        return (float) ((1.18 + .33 * ease(41, 56, t)) * coil + 1.07 * drive);
    }

    // Weight of the loose guard held between dodges. Walking, sneaking and other actions keep their own pose.
    private static float readiness(LivingEntity entity, float pt) {
        Cue cue = instincts.get(entity.getId());
        if (cue == null || !entity.onGround() || entity.isCrouching() || entity.isPassenger() || entity.isUsingItem()
                || entity == mc.player && mc.options.getCameraType().isFirstPerson()) return 0;
        double settled = inCut(cue, pt) ? ease(196, 222, cue.age(pt)) : aura(cue, pt);
        return (float) (settled * (1 - ease(.05, .4, entity.walkAnimation.speed(pt))) * (1 - ease(0, .2, entity.getAttackAnim(pt))));
    }

    private static void readyPose(PlayerModel<?> m, double t, float w) {
        float sway = (float) sin(t * .157), late = (float) sin(t * .157 - .9);
        m.body.yRot += (.42f + .05f * late) * w;
        m.body.xRot += (.13f + .035f * sway) * w;
        m.body.zRot += .012f * (float) sin(t * .083) * w;
        // Boots wide apart, knees loaded. Close parallel legs looked like a soldier waiting.
        m.rightLeg.xRot += .27f * w;
        m.leftLeg.xRot -= .31f * w;
        m.rightLeg.zRot += .29f * w;
        m.leftLeg.zRot -= .27f * w;
        m.rightLeg.y += (.95f + .12f * sway) * w;
        m.leftLeg.y += (.95f + .12f * sway) * w;
        m.rightArm.xRot += (.1f + .1f * late) * w;
        m.rightArm.zRot += (.3f + .04f * sway) * w;
        m.leftArm.xRot -= (.52f - .1f * late) * w;
        m.leftArm.zRot -= (.2f + .04f * sway) * w;
        anchorTorso(m, w);
    }

    public static void pose(PlayerModel<?> m, LivingEntity entity, float pt) {
        int id = entity.getId();
        float ready = readiness(entity, pt);
        if (ready > 0 && !poweringUp(entity, pt)) readyPose(m, instincts.get(id).age(pt), ready);
        posed: {
            var dodge = dodges.get(id);
            if (dodge != null && !charges.containsKey(id) && !beams.containsKey(id) && !bombs.containsKey(id)
                    && !(entity == mc.player && localStep(pt) != null)) keepStance(m, dodge, pt);
            if (dodge != null && dodge.age(pt) < 12) {
                blendDodgePose(m, dodge, pt);
                keepStance(m, dodge, pt);
                anchorTorso(m, 1-ease(8,12,dodge.age(pt)));
                if (entity instanceof Player p) m.head.yRot += (float)toRadians(hipCorrection(p,dodge,pt));
                if (entity instanceof AbstractClientPlayer p) rememberStance(m, p, dodge, pt);
                break posed;
            }
            if (entity == mc.player && !mc.options.getCameraType().isFirstPerson()) {
                Cue step = localStep(pt);
                if (step != null && !charges.containsKey(id) && !beams.containsKey(id)) {
                    double age = step.age(pt);
                    float k = (float)(1 - ease(4, 10, age));
                    float sink = (float)(ease(0, 1.8, age) * (1 - ease(1.8, 5, age)));
                    float drop = 1.8f*k + 1.25f*sink;
                    m.body.xRot = .46f*k + .13f*sink;
                    m.body.yRot = -.27f*k;
                    m.head.z = m.body.z = -4.6f*k - sink;
                    m.head.y = m.body.y = drop;
                    m.leftArm.y = 2 + drop + .8f*k;
                    m.rightArm.y = 2 + drop - .8f*k;
                    m.leftArm.z = m.body.z + 1.3f*k;
                    m.rightArm.z = m.body.z - 1.3f*k;
                    m.rightArm.xRot = 1.12f*k;
                    m.leftArm.xRot = -.87f*k + .24f*sink;
                    m.rightArm.zRot = .32f*k;
                    m.leftArm.zRot = -.29f*k;
                    m.rightLeg.xRot = -.64f*k;
                    m.leftLeg.xRot = .78f*k;
                    m.rightLeg.zRot = .17f*k;
                    m.leftLeg.zRot = -.22f*k;
                    m.rightLeg.y = 12 + 2.55f*k;
                    m.leftLeg.y = 12 + 3.55f*k;
                    break posed;
                }
            }
            var bomb = bombs.get(id);
            if (bomb != null && bomb.age(pt) < KiServer.BOMB_THROW + 34) {
                double t = bomb.age(pt);
                double cast = t - KiServer.BOMB_THROW;
                float lift = (float) ease(1, 24, t);
                float wind = (float) ease(-26, -5, cast);
                float slam = (float) ease(-3, 2, cast);
                float follow = (float) (ease(0, 4, cast) * (1 - ease(11, 22, cast)));
                float settle = (float) (1 - ease(15, 34, cast));
                float strain = (float) (.039 * sin(.19*t) + .022 * sin(.44*t)) * (1 - slam);
                float spread = (float) (.93 * sin(PI*lift) + .47 * lift - .25 * wind + strain);
                float raise = (-3.02f * lift - .5f * wind + 2.5f * slam + .3f * follow) * settle;
                m.rightArm.xRot = raise - strain * lift + .13f*follow;
                m.leftArm.xRot = raise + strain * lift - .22f*follow;
                m.rightArm.zRot = -spread * settle; m.leftArm.zRot = spread * settle;
                m.rightArm.yRot = -.18f * slam * settle; m.leftArm.yRot = -m.rightArm.yRot;
                m.body.xRot = (-.12f * lift - .36f * wind + 1.13f * slam + .3f * follow) * settle;
                m.head.xRot += (-.7f * lift + .69f * wind + .33f * slam) * settle;
                m.rightLeg.zRot = .21f * lift * settle;
                m.leftLeg.zRot = -.26f * lift * settle;
                m.leftLeg.xRot = -.26f * lift * settle;
                m.rightLeg.xRot = (.14f * lift + .26f * slam) * settle;
                // Move the shoulders with the pitched torso, bracing over the forward foot.
                float brace = settle * (.46f * slam + .54f * follow);
                m.leftLeg.xRot -= .39f * brace;
                m.rightLeg.xRot += .21f * brace;
                m.head.xRot += .16f * follow;
                m.body.yRot = -.21f*brace;
                anchorTorso(m, lift*settle);
                break posed;
            }
            var beam = beams.get(id);
            var charge = charges.get(id);
            if (beam != null || charge != null) {
                // The hand renderer calls setupAnim again and resets only the arm.
                // Its sleeve must stay in the same local space as the vanilla hand.
                if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) return;
                double t = beam != null ? beam.age(pt) : charge.age(pt);
                float weight = (float) (beam == null ? ease(0, 7, t) : 1 - ease(beam.f.data() - 3, beam.f.data() + 5, t));
                float push = beam == null ? 0 : (float) ease(0, 2.5, t);
                double power = beam == null ? min(1, t / charge.f.data()) : beam.f.angle();
                float pull = (float) ease(0, 1, power) * (1 - push);
                float brace = weight * (1 - push);
                float drive = weight * push;
                float settle = beam == null ? (float) ease(3, 14, t) : weight;
                float twist = .23f * brace + .60f * pull + .09f * drive;
                m.body.yRot = twist;
                float snap = drive * (float) (1 - ease(4, 11, t));
                float recoil = drive * (float) (push - armDrive(t));
                m.body.xRot = weight * .12f + .11f * snap - .69f * recoil;
                m.head.xRot += .09f * snap - .46f * recoil + .17f * brace - .11f * pull;
                m.head.yRot += .16f * (brace - pull);
                m.rightArm.x = -5 * (float) cos(twist);
                m.leftArm.x = -m.rightArm.x;
                m.rightArm.z = 5 * (float) sin(twist) + 7 * recoil;
                m.leftArm.z = -5 * (float) sin(twist) + 7 * recoil;
                m.rightArm.y = 2 + .4f * brace;
                m.leftArm.y = 2 + .12f * brace;
                // Solved with the bent elbow so the rear palm sits under the ball and the lead palm over it.
                float strain = brace * (float) (power * (.012 * sin(1.9 * t) + .009 * sin(3.1 * t)));
                float thrust = drive * ((float) (-PI / 2) + m.head.xRot);
                m.rightArm.xRot = -.47f * brace + strain + thrust;
                m.leftArm.xRot = -.70f * brace - strain + thrust;
                m.rightArm.yRot = -.09f * brace + drive * (m.head.yRot - .28f);
                m.leftArm.yRot = 1.06f * brace + drive * (m.head.yRot + .28f);
                m.rightArm.zRot = .04f * brace;
                m.leftArm.zRot = .82f * brace;
                // Rear heel takes the load first. Keep the planted foot quiet on release.
                m.rightLeg.zRot = .19f * weight + .07f * settle;
                m.leftLeg.zRot = -.14f * weight - .04f * settle;
                m.rightLeg.xRot = .35f * weight + .045f * snap;
                m.leftLeg.xRot = -.23f * settle;
                m.rightLeg.yRot = .21f * settle;
                m.leftLeg.yRot = -.08f * settle;
                break posed;
            }
            var ins = instincts.get(id);
            if (!inCut(ins, pt)) {
                if (ready <= 0) return;
                break posed;
            }
            double t = ins.age(pt);
            float stance = (float) (ease(0, 13, t) * (1 - ease(185, 217, t)));
            float brace = (float) (ease(3, 33, t) * (1 - ease(59, 65, t)));
            float release = (float) (ease(59, 66, t) * (1 - ease(110, 137, t)));
            float bow = (float) (ease(110, 130, t) * (1 - ease(140, 167, t)));
            float tension = (float) ((.038 * sin(t * 1.41) + .016 * sin(t * 2.31)) * (brace + release));
            float heave = (float) (sin((t - 65) * .24) * release * (1-ease(67,115,t)));
            float breath = (float)(sin((t-119)*.122)*ease(112,142,t)*(1-ease(195,218,t)));
            float lead = (float)(ease(5,32,t)*(1-ease(51,68,t))-.6*ease(66,82,t)*(1-ease(96,131,t)));
            // Draw one shoulder in ahead of the opposite fist, load the
            // hips, then let the head follow the release a beat later.
            float gather = (float)(ease(24,46,t)*(1-ease(48,62,t)));
            float clench = (float) (ease(36, 55, t) * (1 - ease(59, 64, t)));
            float recoil = (float) (ease(63, 70, t) * (1 - ease(71, 97, t)));
            // Keep the boots planted. Pivot the torso around the hip, carry head and arms with it.
            float lean = .26f * brace + .21f * clench - .12f * release + .038f * heave + .12f * bow;
            float drop = (float) (12 * (1 - cos(lean))) + 1.35f * brace + .77f * clench + .14f * heave;
            float reach = (float) (-12 * sin(lean));
            m.body.xRot = lean;
            m.body.y = drop;
            m.body.z = reach;
            m.head.y = drop;
            m.head.z = reach;
            m.head.xRot = .56f * brace + .18f * clench - .56f * release + .39f * bow + tension;
            m.head.yRot = -.21f * lead + .23f*gather;
            m.head.xRot += .045f*breath;
            m.body.yRot = .16f*lead - .23f*gather;
            // Correct for the tilted legs' projected height. The toe of either
            // foot must stay on the ground when the torso snaps backwards.
            float spread = .29f * stance + .065f * clench;
            float settle = (float) (12 * (1 - cos(spread)) - 2 * sin(spread)) + .49f * stance;
            m.rightLeg.y = m.leftLeg.y = 12 + settle;
            // Overlap the inner top corners of the splayed legs with the belt.
            float hip = settle + (float) (2.7 * sin(spread));
            m.body.y += hip;
            m.head.y += hip;
            m.rightLeg.zRot = spread;
            m.leftLeg.zRot = -spread;
            m.rightLeg.xRot = m.leftLeg.xRot = 0;
            float lift = 1.3f * brace + .76f * clench + .84f * release + .26f * heave;
            float snap = (float) (ease(59, 64, t) * (1 - ease(65, 76, t)));
            m.rightArm.y = 2 + drop + hip - lift - .35f*lead + .26f*breath;
            m.leftArm.y = 2 + drop + hip - lift + .35f*lead + .21f*breath;
            m.rightArm.z = reach + 5*(float)sin(m.body.yRot);
            m.leftArm.z = reach - 5*(float)sin(m.body.yRot);
            m.rightArm.y -= .83f*gather;
            m.leftArm.y += .41f*gather;
            float draw = -.55f * brace - .17f * clench - .42f * release + .53f * snap - .19f * recoil;
            m.rightArm.xRot = draw + tension + .15f*lead + .05f*breath - .28f*gather;
            m.leftArm.xRot = draw - .16f * release - tension - .13f*lead + .04f*breath + .19f*gather;
            m.rightArm.zRot = .115f * stance + .38f * brace + .30f * release + .22f * snap + tension;
            m.rightArm.zRot -= .16f*release + .09f*snap;
            m.leftArm.zRot = -m.rightArm.zRot - .08f*lead + .11f*heave;
            float relax = (float)(ease(85,118,t)*(1-ease(159,189,t)));
            m.leftArm.xRot -= .14f*relax;
            m.leftArm.y += .46f*relax;
            m.head.yRot += .14f*relax;
            m.rightArm.yRot = -.55f * brace - .46f * release;
            m.leftArm.yRot = .55f * brace + .46f * release;
            if (ready > 0) readyPose(m, t, ready);
        }
        // All Ki poses must carry the outer skin layers with their parent parts.
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    private static void rotate(PoseStack stack, org.joml.Quaternionf rotation) {
        stack.mulPose(rotation);
    }

    // Preserve the follow-through of the previous dodge during a barrage.
    // Blend against the actual walk pose so the last frame never snaps to idle.
    private static void blendDodgePose(PlayerModel<?> m, Cue cue, float pt) {
        double t = cue.age(pt);
        boolean chain = cue.previousDodge != null && t < CHAIN;
        if (!chain && t >= 2 && t < 8) {
            dodgePose(m, cue.style, cue.side, t);
            return;
        }
        var parts = new net.minecraft.client.model.geom.ModelPart[]{m.head,m.body,m.rightArm,m.leftArm,m.rightLeg,m.leftLeg};
        var saved = new net.minecraft.client.model.geom.PartPose[parts.length];
        for (int i=0; i<parts.length; i++) saved[i] = parts[i].storePose();
        if (chain) {
            dodgePose(m, cue.previousDodge.style, cue.previousDodge.side, cue.previousDodge.age(pt));
            for (int i=0; i<parts.length; i++) {
                var old = parts[i].storePose();
                parts[i].loadPose(saved[i]);
                saved[i] = old;
            }
        }
        dodgePose(m, cue.style, cue.side, t);
        float u = (float)(chain ? 1-ease(0, CHAIN, t) : t < 2 ? 1-ease(0, 2, t) : ease(8, 12, t));
        for (int i=0; i<parts.length; i++) {
            var part = parts[i];
            var old = saved[i];
            part.x += (old.x-part.x)*u;
            part.y += (old.y-part.y)*u;
            part.z += (old.z-part.z)*u;
            part.xRot += (old.xRot-part.xRot)*u;
            part.yRot += (old.yRot-part.yRot)*u;
            part.zRot += (old.zRot-part.zRot)*u;
        }
    }

    // Minecraft rotates the torso around its neck. Solve the neck from the
    // final leg roots AFTER blending, or the belt tears open during a pivot.
    static Vec3 neckFromHips(Vec3 hips, float pitch, float yaw, float roll) {
        return hips.subtract(torsoOffset(0,12,pitch,yaw,roll));
    }

    private static Vec3 torsoOffset(float x, float y, float pitch, float yaw, float roll) {
        var v = new org.joml.Vector3f(x,y,0).rotate(new org.joml.Quaternionf().rotationZYX(roll,yaw,pitch));
        return new Vec3(v.x,v.y,v.z);
    }

    public static boolean dodging(LivingEntity entity, float pt) {
        var cue = dodges.get(entity.getId());
        return cue != null && cue.age(pt)<12;
    }

    // A splayed leg drops one top corner below the belt. Sink the torso by as much, or daylight shows through the waist.
    static double hipOverlap(double lx, double lz, double rx, double rz) {
        return min(1.5, sin(abs(lz)+abs(rz)) + .9*sin(max(abs(lx),abs(rx))));
    }

    private static void anchorTorso(PlayerModel<?> m, double blend) {
        var b = m.body;
        var l = m.leftLeg;
        var r = m.rightLeg;
        Vec3 hips = new Vec3((l.x+r.x)*.5, (l.y+r.y)*.5-.35+hipOverlap(l.xRot,l.zRot,r.xRot,r.zRot), (l.z+r.z)*.5);
        Vec3 neck = neckFromHips(hips,b.xRot,b.yRot,b.zRot);
        float weight = (float)blend;
        b.x += (float)(neck.x-b.x)*weight;
        b.y += (float)(neck.y-b.y)*weight;
        b.z += (float)(neck.z-b.z)*weight;
        m.head.x += (b.x-m.head.x)*weight;
        m.head.y += (b.y-m.head.y)*weight;
        m.head.z += (b.z-m.head.z)*weight;
        for (int side=-1; side<=1; side+=2) {
            var arm = side<0 ? m.rightArm : m.leftArm;
            Vec3 shoulder = torsoOffset(side*5,2,b.xRot,b.yRot,b.zRot);
            arm.x += (float)(b.x+shoulder.x-arm.x)*weight;
            arm.y += (float)(b.y+shoulder.y-arm.y)*weight;
            arm.z += (float)(b.z+shoulder.z-arm.z)*weight;
        }
    }

    /** Both hips drop until the straighter leg carries the weight, however wide the stance. */
    private static void plant(PlayerModel<?> m) {
        var l = m.leftLeg;
        var r = m.rightLeg;
        l.y = r.y = 24 - 12 * (float) max(cos(l.xRot) * cos(l.zRot), cos(r.xRot) * cos(r.zRot));
    }

    /** Side the torso hangs towards while it weaves under a strike: 1 at the start, -1 at the end. */
    private static double weave(double t) { return cos(PI * ease(1.6, 8.2, t)); }

    // Written for a lean to the caster's left. side = -1 swaps the limbs and every sideways angle.
    private static void dodgePose(PlayerModel<?> m, int type, double side, double t) {
        float k = (float) dodgeWeight(type, t), trail = (float) dodgeWeight(type, t - .95), s = (float) side;
        var b = m.body;
        var h = m.head;
        if (type == 5) {
            // Sweep the rear shoulder out of reach, keeping the lead foot planted.
            m.head.yRot += .75f*k;
            m.head.zRot = .13f*k;
            m.body.xRot = .21f*k;
            m.body.yRot = -.34f*k;
            m.rightArm.xRot = -.92f*k;
            m.leftArm.xRot = .85f*trail;
            m.rightArm.zRot = .22f*k;
            m.leftArm.zRot = -.46f*trail;
            m.rightLeg.xRot = -.52f*k;
            m.leftLeg.xRot = .38f*trail;
            m.rightLeg.zRot = .27f*k;
            m.leftLeg.zRot = -.31f*k;
            m.rightLeg.y = 12 + 1.8f*k;
            m.leftLeg.y = 12 + 1.45f*k;
            return;
        }
        if (type == 2) s = -1;
        var upper = s > 0 ? m.rightArm : m.leftArm;
        var lower = s > 0 ? m.leftArm : m.rightArm;
        var far = s > 0 ? m.rightLeg : m.leftLeg;
        var near = s > 0 ? m.leftLeg : m.rightLeg;
        h.xRot *= 1 - .6f * k;
        switch (type) {
            case 0 -> {
                bone(b, -1.02f*k, .24f*s*k, .2f*s*k);
                h.xRot -= .34f*k;
                h.zRot = .12f*s*k;
                bone(upper, .62f*trail, 0, .72f*s*trail);
                bone(lower, .18f*trail, 0, -.98f*s*trail);
                bone(far, -.72f*k, 0, .24f*s*k);
                bone(near, .1f*k, 0, -.3f*s*k);
                far.z = near.z = -3.2f*k;
            }
            case 3 -> {
                bone(b, 1.3f*k, .3f*s*k, -.12f*s*k);
                h.zRot = -.1f*s*k;
                bone(upper, -.32f*trail, 0, .5f*s*trail);
                bone(lower, 1.25f*k, 0, -.62f*s*k);
                bone(far, .5f*k, 0, .7f*s*k);
                bone(near, -.62f*k, 0, -.62f*s*k);
                far.z = near.z = 4.4f*k;
            }
            case 4 -> {
                bone(b, -.3f*k, .2f*s*k, .16f*s*k);
                h.zRot = .08f*s*k;
                bone(upper, .85f*trail, 0, .32f*s*trail);
                bone(lower, -.55f*k, 0, -.2f*s*k);
                bone(far, .46f*k, 0, .2f*s*k);
                bone(near, -.5f*k, 0, -.24f*s*k);
            }
            case 6 -> {
                float w = (float) weave(t), late = (float) weave(t - 1);
                bone(b, 1.02f*k, -.4f*s*w*k, .78f*s*w*k);
                h.zRot = .3f*s*w*k;
                bone(upper, (.2f + .5f*max(late, 0))*trail, 0, (.3f + .6f*max(late, 0))*s*trail);
                bone(lower, (.2f + .5f*max(-late, 0))*trail, 0, -(.3f + .6f*max(-late, 0))*s*trail);
                bone(far, .3f*k, 0, .62f*s*k);
                bone(near, -.36f*k, 0, -.62f*s*k);
                far.z = near.z = 2.6f*k;
            }
            case 7 -> {
                // Arms open with the turn and come back in to stop it.
                float open = (float) (ease(.6, 3.2, t) * (1 - ease(6.4, 10.9, t)));
                bone(b, .24f*k, .3f*s*k, .36f*s*k);
                h.zRot = .16f*s*k;
                bone(upper, .3f*open, 0, 1.05f*s*open);
                bone(lower, -.35f*open, 0, -.8f*s*open);
                bone(far, .3f*k, 0, .6f*s*k);
                bone(near, -.22f*k, 0, -.2f*s*k);
            }
            default -> {
                bone(b, .3f*k, -.42f*s*k, .72f*s*k);
                h.zRot = .26f*s*k;
                bone(upper, .5f*trail, 0, .95f*s*trail);
                bone(lower, .75f*k, 0, -.28f*s*k);
                bone(near, -.34f*k, 0, -.36f*s*k);
                bone(far, .22f*k, 0, .62f*s*k);
            }
        }
        plant(m);
        // The eyes stay on the attacker while the hips turn, then whip round with the spin.
        double turn = dodgeTurn(type, t) * (type == 2 ? 1 : side);
        double hold = type == 7 ? sqrt(sin(PI * min(1, max(0, t / 9.6)))) : 1;
        h.yRot -= (float) (max(-1.25, min(1.25, net.minecraft.util.Mth.wrapDegrees(toDegrees(turn)) * PI / 180)) * hold);
    }

    private static void bone(net.minecraft.client.model.geom.ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }

    // Boots never close up while a dodge unwinds. Turned to the side they merged into a single post.
    private static void keepStance(PlayerModel<?> m, Cue dodge, float pt) {
        double t = dodge.age(pt);
        float gap = .23f * (float) ((dodge.previousDodge == null ? ease(0, 2, t) : 1) * (1 - ease(13, 20, t)) * (1 - dodgeWeight(dodge.style, t)));
        m.rightLeg.zRot = max(m.rightLeg.zRot, gap);
        m.leftLeg.zRot = min(m.leftLeg.zRot, -gap);
        m.rightLeg.xRot += .7f * gap;
        m.leftLeg.xRot -= .7f * gap;
    }

    public static void flip(AbstractClientPlayer p, PoseStack stack, float pt) {
        var d = dodges.get(p.getId());
        if (d == null) return;
        double t = d.age(pt);
        int type = d.style;
        double blend = d.previousDodge == null ? 1 : ease(0,CHAIN,t);
        double k = dodgeWeight(type, t) * blend;
        double pitch = type == 0 ? 3*k : 0;
        double roll = dodgeBank(d,t)*k;
        if (blend < 1) {
            int previous = d.previousDodge.style;
            double left = (1-blend)*dodgeWeight(previous,d.previousDodge.age(pt));
            if (previous == 0) pitch += 3*left;
            roll += dodgeBank(d.previousDodge,d.previousDodge.age(pt))*left;
        }
        rotate(stack, Axis.YP.rotationDegrees((float)hipCorrection(p,d,pt)));
        rotate(stack, Axis.ZP.rotationDegrees((float)roll));
        rotate(stack, Axis.YP.rotation((float)turnWithFollowThrough(d,pt)));
        rotate(stack, Axis.XP.rotationDegrees((float)pitch));
    }

    private static double dodgeBank(Cue d, double t) {
        return switch (d.style) {
            case 1 -> 9;
            case 2 -> -9;
            case 5 -> -13;
            case 6 -> 7*d.side*weave(t);
            case 7 -> 5*d.side;
            default -> 0;
        };
    }

    // ---------------------------------------------------------------- hud

    public static void hud(net.minecraft.client.gui.GuiGraphics g) {
        if (mc.player == null || world != mc.level) return;
        float pt = lastPartial;
        double white = 0;
        for (var c : marks) if (c.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB_HIT
                && c.f.pos().distanceTo(mc.player.position()) < 160) white = max(white, .11 * (1 - ease(0, 5, c.age(pt))));
        if (cutscene()) {
            Cue orb = localBomb();
            double bars = orb == null || orb.age(pt) > KiServer.BOMB_IMPACT + SPHERE_RECOVERY ? 1 : 1 - ease(91, SPHERE_RECOVERY, orb.age(pt) - KiServer.BOMB_IMPACT);
            int band = (int) (g.guiHeight() * .065 * bars);
            g.fill(0, 0, g.guiWidth(), band, 0xff030510);
            g.fill(0, g.guiHeight() - band, g.guiWidth(), g.guiHeight(), 0xff030510);
        }
        if (white > .003) g.fill(0, 0, g.guiWidth(), g.guiHeight(), argb(0xffffff, white));
        var held = localBomb();
        if (held != null && held.gathering() && held.age(pt) >= KiServer.BOMB_AIM) {
            Vec3 point = KiServer.bombAim(mc.player, held.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0), held.f.width());
            int x = g.guiWidth()/2, y = g.guiHeight()/2;
            int tint = point == null ? 0xffffbd73 : 0xff95ffff;
            for (int i : new int[]{-1, 1}) {
                g.fill(x + 5*i, y, x + 9*i, y + 1, tint);
                g.fill(x, y + 5*i, x + 1, y + 9*i, tint);
            }
            g.fill(x, y, x + 1, y + 1, tint);
            int left = max(0, KiServer.AIM_LIMIT - (clock - held.start - KiServer.BOMB_AIM));
            var tip = net.minecraft.network.chat.Component.translatable(point == null
                    ? "hud.godwand.ki.select" : "hud.godwand.ki.throw",
                    point == null ? 0 : Math.round(point.distanceTo(mc.player.getEyePosition())), (left + 19)/20);
            g.drawCenteredString(mc.font, tip, x, g.guiHeight() - 42, tint);
        }
        var ch = charges.get(mc.player.getId());
        if (ch != null && GodWandConfig.CLIENT.skillHud) {
            int level = (int) min(10, ch.age(pt) * 10 / ch.f.data());
            int x = g.guiWidth() / 2 - 29, y = g.guiHeight() - 55;
            g.fill(x - 2, y - 2, x + 61, y + 5, 0xb0101734);
            for (int i = 0; i < 10; i++) {
                int color = i >= level ? 0x80405b83 : level == 10 ? 0xfff3ffff
                        : ch.f.width() > 0 ? 0xffc4d9ff : 0xff40ceff;
                g.fill(x + i * 6, y, x + i * 6 + 5, y + 3, color);
            }
        }
    }
}
