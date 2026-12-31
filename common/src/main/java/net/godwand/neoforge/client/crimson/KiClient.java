package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import com.mojang.math.Axis;
import net.godwand.client.BlockDominionPose;
import net.godwand.client.BlockDominionRenderer;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.skill.BlockDominionRules;
import net.godwand.skill.KiServer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
    private static final int SPHERE_RECOVERY = KiServer.BOMB_RECOVERY;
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
        /** Where the last drawn dodge pose carried the head, relative to standing upright. The aura leans on it. */
        Vec3 crown = Vec3.ZERO;
        int orbitSide;
        /** An awakening that began in the air leaves no cracks hanging there. */
        boolean grounded;
        /** Lying flat on the wind as of the last tick, whatever pose a cast draws over it. */
        boolean flat;
        /** How far the lens of a wave has come round to the aim, kept so the shot leaves from there. */
        double back;
        /** How far a wall behind has pushed the aiming lens out beside the shoulder, eased over time so turning never snaps it. */
        double pinned, pinnedAt;
        /** Too cramped behind the thrower, so this sphere is aimed from the eyes. */
        boolean ownEyes;
        /** The player left this scene's camera. The skill itself goes on. */
        boolean skipped;
        double exitLift;
        double farBack = -1, farUp;
        /** Ground the awakening tears loose, as it was before the server took it. */
        final Map<BlockPos, net.minecraft.world.level.block.state.BlockState> uprooted = new LinkedHashMap<>();
        /** Where each torn block hangs in this frame, and the bed it left. */
        final List<Vec3[]> afloat = new ArrayList<>();
        /** The last kick into fast flight: tick, place and direction. */
        int rushAt = -100;
        Vec3 rushFrom, rushWay;
        /** Which way a dodge threw the body. Its force goes the other way. */
        Vec3 thrown;
        /** How far the aiming lens had moved over the shoulder when this step began, 0 to 1. */
        double shoulder;
        /** The body as it was last drawn before it left. */
        Smear smear;
        Cue previousDodge;
        /** Pose clock of a dodge: it runs like age, but lingers in the held pose. {@code from} is the previous dodge's when this one began. */
        double beat, pace = 1, from;
        double beat(float pt) { return beat + pace * pt; }
        /** Dodge as drawn. Leaning back into a block hides the belly, so it becomes a crouch. */
        int style;
        final double side;
        final List<Echo> echoes = new ArrayList<>();
        Fx pendingImpact;
        /** Where a finished beam hangs: muzzle, muzzle seen from the eye, direction, right. */
        Vec3[] rest;
        List<Fragment> fragments;
        Cue(Fx f) { this.f = f; style = f.data() & 7; side = (f.data() & KiServer.MIRROR) == 0 ? 1 : -1; start = clock - f.age(); beat = f.age(); seed = f.source() * 31L + f.pos().hashCode(); }
        boolean gathering() {
            return f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB && f.angle() == KiServer.GATHERING;
        }
        double age(float pt) {
            double age = clock - start + pt;
            return gathering() ? min(age, KiServer.BOMB_AIM) : age;
        }
        /** Ticks spent aiming the finished sphere. The cast waits for them, the energy keeps moving, and the throw carries them on. */
        double held;
        /** How far this player rises under their own sphere, -1 until measured. */
        double lift = -1;
        /** Diving head first, 0 to 1. */
        /** The creature shown giving its strength to the sphere: 0 undecided, -1 nobody fits. */
        int giver, giverSide;
        double held(float pt) { return gathering() ? max(0, clock - start + pt - KiServer.BOMB_AIM) : held; }
    }
    /** Sample displacement once per tick, not per frame. Recent travel pulls the
     * lower strands, the slower history keeps the crest moving after a stop. */
    static final class Trail {
        Vec3 last, previous = Vec3.ZERO, drag = Vec3.ZERO;
        double landing, previousLanding;
        boolean falling;
        final Vec3[] path = new Vec3[36];

        /** Where the body flew, and how strongly it glowed there. */
        final Vec3[] air = new Vec3[52];
        final double[] force = new double[52];

        void soar(Vec3 body, double glow) {
            if (air[0] == null) Arrays.fill(air, body);
            boolean jump = body.distanceToSqr(air[0]) > 64;
            System.arraycopy(air, 0, air, 1, air.length - 1);
            System.arraycopy(force, 0, force, 1, force.length - 1);
            air[0] = body;
            // Both ends of a teleport stay dark, or one block of light would join the two places.
            if (jump) force[1] = 0;
            force[0] = jump ? 0 : glow;
        }

        // A mote remains at the interpolated position where it was shed.
        // Advancing its age with the render clock keeps it still between ticks.
        Vec3 origin(Vec3 foot, double age, float pt) {
            if (path[0] == null || age <= 0) return foot;
            double delay = min(path.length-1.001, age+1-pt);
            int i = (int) delay;
            return path[i].lerp(path[i+1],delay-i);
        }

        /**
         * How far the flown path has swung away from a flame that streams straight back, in the units of comet() in the shader,
         * or null without a path to follow. The flame bends by this, so it and the light left behind stay one stream in a turn.
         */
        Vec3 bend(Vec3 back, float pt) {
            if (air[0] == null) return null;
            Vec3 body = air[1].lerp(air[0], pt), found = null;
            for (int i = 1; i < air.length - 1 && force[i] > 0 && force[i + 1] > 0; i++) {
                Vec3 at = air[i + 1].lerp(air[i], pt).subtract(body);
                double run = at.dot(back), late = run - .8;
                if (run < 2.5) continue;
                found = at.subtract(back.scale(run)).scale(2 * (late + 1) / (late * late));
                if (run > 6) break;
            }
            return found == null || found.lengthSqr() < 1 ? found : found.normalize();
        }

        /** Flight leapt forward within the last few ticks. Seen from the movement alone, so watchers see it too. */
        boolean surges() {
            double pace = path[0].distanceTo(path[1]);
            return pace > 2.2 && pace - path[4].distanceTo(path[5]) > 1.2;
        }

        void advance(Vec3 pos, boolean grounded) {
            Vec3 step = last == null ? Vec3.ZERO : pos.subtract(last);
            // Only a teleport starts afresh. Flight passes two blocks a tick, and at that limit every mote jumped along with him.
            boolean jump = step.lengthSqr() > 64;
            if (last == null || jump) Arrays.fill(path,pos);
            else {
                System.arraycopy(path,0,path,1,path.length-1);
                path[0] = pos;
            }
            last = pos;
            if (jump) {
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
        return ease(0,plant,t)*(1-ease(type == 3 || type == 6 ? 5.8 : 6.2, 10.9,t));
    }

    /** Beats per tick: in at full speed, linger, then ease home. A spin finishes first, and moving feet would skate on a slow clock. */
    static double pace(int type, double beat, boolean moving) {
        if (moving) return 1;
        if (type == 7) return 1 - .4 * ease(9.6, 10.2, beat);
        return 1 - .72 * ease(3.4, 4.4, beat) + .32 * ease(6, 7, beat);
    }

    /** How much the held pose breathes. Nothing while he gets there or once he is home. */
    private static double living(int type, double beat) {
        return dodgeWeight(type, beat) * ease(3.5, 5, beat) * (1 - ease(8, 10, beat));
    }

    /** Walking, flying, striking or casting by his own effort. The server's slide at the start does not count. */
    private static boolean busy(Cue d) {
        if (d.age(0) <= 5) return false;
        int id = d.f.source();
        Cue beam = beams.get(id), bomb = bombs.get(id), step = steps.get(id);
        if (charges.containsKey(id) || beam != null && beam.age(0) < beam.f.data()
                || bomb != null && bomb.age(0) < KiServer.BOMB_THROW + 34 || step != null && step.fade < 0) return true;
        return mc.level.getEntity(id) instanceof LivingEntity e && (e.swinging || e.position().distanceToSqr(e.xo, e.yo, e.zo) > .0025);
    }

    static double dodgeTurn(int type, double t) {
        // Slip past the attack without turning our back on the attacker.
        if (type == 7) return 2 * PI * ease(.2, 9.6, t);
        double angle = switch (type) { case 1 -> .5; case 2 -> -.5; case 4 -> 1.2; case 5 -> -.85; default -> 0; };
        return angle * ease(0, 3.2, t) * (1 - ease(5, 10.9, t));
    }

    private static double turnWithFollowThrough(Cue d, float pt) {
        double t = d.beat(pt), turn = dodgeTurn(d.style, t) * (d.style == 2 ? 1 : d.side);
        Cue previous = d.previousDodge;
        if (previous == null || t >= CHAIN) return turn;
        double last = dodgeTurn(previous.style, previous.beat(pt)) * (previous.style == 2 ? 1 : previous.side);
        // A spin past the halfway mark runs on to a full circle. Wrapping its angle flipped him around in one frame.
        double full = previous.style == 7 && dodgeTurn(7, d.from) > PI ? 2 * PI * previous.side : 0;
        return last + (turn+full-last)*ease(0,CHAIN,t);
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
        double age = d.beat(pt), turn = slipYaw(d.style,age,delta);
        Cue prev = d.previousDodge;
        if (prev == null || age >= CHAIN) return turn;
        double old = slipYaw(prev.style,prev.beat(pt),delta);
        return old+(turn-old)*ease(0,3,age);
    }

    /** Where his flame points: up while he stands, swinging back past the feet as he lies down. */
    private static Vec3 streaming(Player p, float pt, double flat) {
        return tilted(p, pt, flat * (toRadians(BlockDominionPose.bodyPitchDegrees(p.getId(), pt)) - PI));
    }

    /** An upright line of the body, leaned forward by this angle as {@link BlockDominionPose} leans it. */
    private static Vec3 tilted(Player p, float pt, double angle) {
        return UP.scale(cos(angle)).add(Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)).scale(sin(angle)));
    }

    /** Lying flat needs speed along the line of sight. Rising, sinking and drifting stay upright. */
    static boolean prone(Vec3 step, Vec3 look) {
        double pace = step.length();
        return pace > .42 && step.dot(look) > .6 * pace;
    }

    private static boolean soaring, jumpWas, sprintWas, sneakWas;
    private static int rushStart = -100;
    /** Ticks a kick lasts, and the wait before the next one. */
    static final int RUSH = 16, RUSH_WAIT = 32;

    /** Extra blocks per tick on top of the normal flight speed. All of it at once, then it runs out. */
    static double rush(double age) {
        return age < 0 || age >= RUSH ? 0 : 2.6 * (1 - ease(2, RUSH, age));
    }
    private static int jumpTap;
    private static Vec3 course = Vec3.ZERO;

    private static boolean landing;

    /** Double tap jump in the air to fly while the aura burns, the way Block Wings do. */
    private static void steer() {
        var me = mc.player;
        Cue c = localInstinct();
        double t = c == null ? -1 : c.age(0);
        boolean able = t >= KiServer.CUTSCENE && t < KiServer.CUTSCENE + c.f.data() - 1 && c.fade < 0 && me.isAlive() && !me.isSpectator()
                && !me.isPassenger() && !cutscene() && !BlockDominionRenderer.isLocalWingFlying();
        boolean jump = mc.screen == null && me.input.jumping, fresh = jump && !jumpWas;
        jumpWas = jump;
        jumpTap--;
        if (clock - struckAt < 7 && struck > .12 && !soaring && !me.onGround()) me.setDeltaMovement(0, -1.4, 0);
        if (soaring && able && me.onGround() && course.y <= 0) {
            double force = KiServer.strike(-courseWas.y);
            struck = max(.12, force);
            struckAt = clock;
            BlockDominionPose.touchDown(me.getId(), mc.level.getGameTime() - (force > 0 ? 0 : 9));
            soar(false);
            landing = true;
            receive(new Fx(Kind.KI_LAND, me.getId(), me.position(), Vec3.ZERO, (float) force, force == 0 ? 0 : round(3 + 3 * force), 0, 0, 0));
            landing = false;
            // He keeps going down with the ground he breaks.
            if (force > 0) me.setDeltaMovement(0, -1.4, 0);
        } else if (soaring && !able) soar(false);
        else if (fresh && able && (soaring || !me.onGround())
                && !(BlockDominionRenderer.isLocalManualActive() && BlockDominionRenderer.localReserveCount() >= BlockDominionRules.MIN_FLIGHT_BLOCKS)) {
            if (jumpTap > 0) soar(!soaring);
        }
        if (fresh) jumpTap = jumpTap > 0 ? 0 : 9;
        if (!soaring) return;
        if (me.getAbilities().flying) { me.getAbilities().flying = false; me.onUpdateAbilities(); }
        if (me.isFallFlying()) me.stopFallFlying();
        boolean held = mc.screen != null;
        int ahead = held ? 0 : (int) signum(me.input.forwardImpulse), right = held ? 0 : -(int) signum(me.input.leftImpulse);
        int lift = held ? 0 : (jump ? 1 : 0) - (me.input.shiftKeyDown ? 1 : 0);
        boolean fast = ahead > 0 && (mc.options.keySprint.isDown() || me.isSprinting());
        course = BlockDominionRules.stepFlightVelocity(course, me.getViewVector(1), Vec3.directionFromRotation(0, me.getYRot()),
                ahead, right, lift, fast, BlockDominionRules.DEFAULT_CAPACITY);
        // Only a fresh press of the sprint key kicks. One pressed too early waits its turn.
        boolean sprint = mc.options.keySprint.isDown();
        if (ahead > 0 && sprint && !sprintWas && clock - rushStart >= RUSH_WAIT) {
            rushStart = clock;
            sprintWas = true;
        } else if (!sprint) sprintWas = false;
        me.setNoGravity(true);
        me.fallDistance = 0;
        me.setDeltaMovement(course.add(me.getViewVector(1).scale(rush(clock - rushStart))));
    }

    private static double wind, windWas, lean, leanWas, struck;
    private static int struckAt = -100;
    private static float headingWas;
    private static Vec3 courseWas = Vec3.ZERO;

    /** Speed the lens can feel: the view opens up, leans into turns, and air streaks by. */
    private static void feelWind() {
        float heading = mc.player.getYRot();
        double turn = net.minecraft.util.Mth.wrapDegrees(heading - headingWas);
        headingWas = heading;
        courseWas = course;
        windWas = wind;
        leanWas = lean;
        wind += ((soaring ? ease(.8, 2.6, course.length() + rush(clock - rushStart)) : 0) - wind) * .2;
        lean += (max(-10, min(10, turn * .9)) * wind - lean) * .22;
    }

    /** What the controls guide should cover: 0 nothing, 1 the four moves, 2 with Silver Sense on, 3 in flight. */
    public static int guide() {
        Cue i = localInstinct(), b = localBomb();
        // The film needs no keys, and a sphere being aimed brings its own hint.
        if (cutscene() || inCut(i, 0) || b != null && b.age(0) < KiServer.BOMB_IMPACT) return 0;
        if (soaring) return 3;
        return i != null && i.fade < 0 && i.age(0) < KiServer.CUTSCENE + i.f.data() ? 2 : 1;
    }

    public static boolean outrunsTerrain() { return soaring && mc.player != null; }

    public static boolean outruns(net.minecraft.core.BlockPos pos) {
        return outrunsTerrain() && pos.equals(mc.player.blockPosition());
    }

    /** He flies on the aura alone. His own client knows it, the others see it in the missing gravity. */
    public static boolean flies(Entity e) {
        return e == mc.player ? soaring : e.isNoGravity() && evading(e);
    }

    /** Flying fast enough to lie flat, also while a beam or a dodge holds the drawn pose upright. */
    public static boolean fliesFlat(Entity e) {
        Cue c = instincts.get(e.getId());
        return c != null && c.flat && flies(e);
    }

    /** On his feet with a wave between or leaving his palms: he only gets on at a slow walk. */
    public static boolean braced() {
        if (mc.player == null || soaring) return false;
        Cue wave = beams.get(mc.player.getId());
        return charges.containsKey(mc.player.getId()) || wave != null && wave.age(0) < wave.f.data();
    }

    private static void soar(boolean on) {
        soaring = on;
        // Held since before take-off is no fresh press.
        sprintWas = mc.options.keySprint.isDown();
        // A run before take-off would go on as full speed with no key held.
        if (on) mc.player.setSprinting(false);
        rushStart = -100;
        course = mc.player.getDeltaMovement();
        mc.player.setNoGravity(on);
        net.godwand.platform.Services.NETWORK.sendToServer(new net.godwand.neoforge.crimson.CrimsonNet.Input(on ? KiServer.FLY : KiServer.LAND, 0));
        if (on) KiSound.play("takeoff", mc.player.getId(), 48, .5);
    }

    private static Flow flow(Cue c, Player player, float pt) {
        if (c == null || c.trail == null || inCut(c, pt)) return Flow.STILL;
        var trail = c.trail;
        var dodge = dodges.get(player.getId());
        double flat = BlockDominionPose.glideWeight(player.getId(), pt);
        if (flat > .02) {
            Vec3 body = tilted(player, pt, toRadians(BlockDominionPose.bodyPitchDegrees(player.getId(), pt)));
            Vec3 upright = streaming(player, pt, flat), bent = trail.bend(body.reverse(), pt);
            return new Flow(bent == null ? upright : upright.lerp(body.reverse().add(bent), ease(.55, .95, flat)), body, 0, -flat);
        }
        Vec3 tilt = Vec3.ZERO;
        double spin = 0;
        if (dodge != null && dodge.beat(pt) < 12) {
            // Outside the dodge the aura ignores a crouch or a bowed head, so ease in and out of the real head.
            double t = dodge.beat(pt);
            tilt = dodge.crown.scale((dodge.previousDodge == null ? ease(0, 2, t) : 1) * (1 - ease(9.5, 12, t)));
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

    static final Map<Integer, Cue> charges = new HashMap<>(), beams = new HashMap<>(), instincts = new HashMap<>(),
            bombs = new HashMap<>(), dodges = new HashMap<>();
    private static final List<Cue> marks = new ArrayList<>();
    private record Afterglow(Vec3 at, int start, double size, int tint) {}
    private static Afterglow embers;
    private static CameraType savedCamera;

    private KiClient() {}

    // ---------------------------------------------------------------- state


    static void reset() {
        soaring = false;
        rushStart = -100;
        opening = null;
        echoWide = echoSlim = null;
        embers = null;
        charges.clear(); beams.clear(); instincts.clear(); bombs.clear(); dodges.clear(); marks.clear(); steps.clear();
        aimed = aimedBefore = null;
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
            KiSound.cut("bomb_gather", id);
            KiSound.cut("bomb_throw", id);
            return;
        }
        var c = new Cue(f);
        if (f.kind() == Kind.KI_BOMB && bombs.get(id) != null && bombs.get(id).gathering()) {
            c.held = bombs.get(id).held(0);
            c.skipped = bombs.get(id).skipped;
            if (!c.gathering()) {
                KiSound.cut("bomb_gather", id);
                KiSound.play("bomb_throw", id, 160, .85);
            }
        }
        // Replays resume at server age without repeating the initial sound.
        if (f.age() > 0) {
            switch (f.kind()) {
                case KI_INSTINCT -> instincts.put(id, c);
                case KI_CHARGE -> { beams.remove(id); charges.put(id, c); }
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
            case KI_CHARGE -> { beams.remove(id); charges.put(id, c); KiSound.pace("charge_build", id, 48, .42, (double) KiServer.CHARGE_FULL / f.data()); }
            case KI_CANCEL -> { charges.remove(id); KiSound.cut("charge_build", id); }
            case KI_BEAM -> {
                Cue charging = charges.remove(id);
                if (charging != null) { c.orbitSide = charging.orbitSide; c.back = charging.back; c.pinned = charging.pinned; }
                beams.put(id, c);
                KiSound.cut("charge_build", id);
                KiSound.play("beam_fire", id, 128, .8);
            }
            case KI_STEP -> {
                Cue old = steps.get(id);
                if (f.data() < 0) { if (old != null && old.fade < 0) old.fade = clock; return; }
                if (old != null) { c.held = stepPose(id, 0); c.shoulder = shoulder(id, 0); }
                steps.put(id, c);
                if (f.data() == 0) KiSound.play("aim", id, 16, .35);
            }
            case KI_TELEPORT -> {
                // A dodge out of a blast has no stance to come down from.
                Cue left = steps.remove(id);
                if (left != null && left.f.data() > 0 && left.fade < 0) { c.held = 1; c.shoulder = left.shoulder; c.smear = left.smear; }
                marks.add(c);
                KiSound.play("step", id, 48, .95);
            }
            case KI_LAND -> {
                // The caster has drawn it at the touch of the ground, not when the server got round to answering.
                if (mine(f) && !landing) return;
                marks.add(c);
                if (!mine(f)) BlockDominionPose.touchDown(id, mc.level.getGameTime() - (f.angle() > 0 ? 0 : 9));
                if (f.angle() > 0) KiSound.play("land", id, 64, .4 + .2 * f.angle());
                else KiSound.play("step", id, 24, .3);
                BlockPos under = BlockPos.containing(f.pos().subtract(0, .2, 0));
                var chips = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, mc.level.getBlockState(under));
                if (!mc.level.getBlockState(under).isAir()) for (int i = 0; i < 10 + 50 * f.angle(); i++) {
                    double a = i * 2.39996, out = .15 + .35 * hash(i, 98);
                    mc.level.addParticle(chips, f.pos().x + cos(a) * .8, f.pos().y + .15, f.pos().z + sin(a) * .8, cos(a) * out, .2 + .4 * hash(i, 99) * f.angle(), sin(a) * out);
                }
            }
            case KI_INSTINCT -> { for (var at : KiServer.uprooted(mc.level, f.pos())) c.uprooted.put(at, mc.level.getBlockState(at)); c.grounded = !mc.level.noCollision(new net.minecraft.world.phys.AABB(f.pos(), f.pos()).inflate(.3, 0, .3).expandTowards(0, -.3, 0)); instincts.put(id, c); KiSound.play("awaken", id, 128, 1); }
            case KI_END -> { var i = instincts.get(id); if (i != null && i.fade < 0) dim(i); }
            case KI_DODGE -> {
                Cue previous = dodges.put(id, c);
                if (previous != null && previous.beat < 11) {
                    previous.previousDodge = null;
                    c.previousDodge = previous;
                    c.from = previous.beat;
                }
                marks.add(c);
                KiSound.play("dodge", id, 32, .6);
            }
            case KI_BOMB -> {
                c.sources = gather(f.pos());
                Cue aimed = bombs.put(id, c);
                if (aimed != null && aimed.gathering()) c.ownEyes = aimed.ownEyes;
                KiSound.play("bomb_gather", id, 160, .85);
            }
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
        KiSound.cut("bomb_throw", c.f.source());
        KiSound.play("bomb_impact", c.f.source(), c.f.pos(), 256, 1);
    }
    /** The aura starts to go out, called off or worn off. */
    private static void dim(Cue c) {
        c.fade = clock;
        KiSound.cut("awaken", c.f.source());
        KiSound.play("aura_end", c.f.source(), 48, .4);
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
        return embers != null || !steps.isEmpty() || !charges.isEmpty() || !beams.isEmpty() || !instincts.isEmpty() || !bombs.isEmpty() || !marks.isEmpty();
    }

    /** The storm above the bomb replaces the sky, clouds included. */
    public static boolean replacesSky() {
        Cue b = localBomb();
        if (light == null || GodWandConfig.CLIENT.liteVfx || world != mc.level) return false;
        Cue waking = localInstinct();
        if (inCut(waking, 0) && waking.age(0) >= 14) return true;
        if (b == null) return false;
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

    /** Ticks a finished beam needs to thin out, blink and fall into pieces. It has no force left by then. */
    static final int WAVE_EXIT = 18;
    /** The lens watches the beam die before it goes back to the shoulder. */
    static final int WAVE_RETURN = WAVE_EXIT + 4;
    static double waveExit(double age, int life) {
        return max(0, min(1, (age - life + 2) / WAVE_EXIT));
    }

    /** The arms stay out until the last piece has left the hands. */
    static double waveHold(double age, int life) {
        return 1 - ease(life + 2, life + WAVE_EXIT - 2, age);
    }

    static double wavePose(float pt) {
        var charge = charges.get(mc.player.getId());
        if (charge != null) return ease(0, 9, charge.age(pt));
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : waveHold(shot.age(pt), shot.f.data());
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

    private static Cue localInstinct() { return mc == null || mc.player == null ? null : instincts.get(mc.player.getId()); }
    private static Cue localBomb() { return mc == null || mc.player == null ? null : bombs.get(mc.player.getId()); }
    /** Second eruption, while the column stands at its full height. */
    static final int SECOND_BURST = 112;
    /**
     * Clock of the awakening's staging: poses, camera, how far each effect has opened. It lingers for 60 ticks at the
     * height of the release. Whatever moves by itself keeps running on the real clock. godwand_ki.fsh has the same line.
     */
    static double stage(double t) { return t - 60 * ease(76, 170, t); }
    private static boolean inCut(Cue c, float pt) { return c != null && c.age(pt) < KiServer.CUTSCENE; }
    /** Instinct state (after the cutscene) and its fade, 1 = full aura. */
    private static double aura(Cue c, float pt) {
        double t = stage(c.age(pt));
        double on = ease(14, 54, t) * .52 + ease(61, 68, t) * .48;
        on *= 1 - .68 * ease(48, 59, t) * (1 - ease(60, 64, t));
        on *= 1 - .56 * ease(109, 135, t) * (1 - ease(152, 181, t));
        int end = c.f.data() + KiServer.CUTSCENE;
        double fadeAt = c.fade >= 0 ? c.fade - c.start : end;
        return on * (1 - CrimsonSlash.ease(fadeAt, fadeAt + KiServer.FADE, c.age(pt)));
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
    public static boolean wideShot() { return filmed(localBomb()); }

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

    /** Raw power hides the hollow while its walls are missing, and lets go before the camera returns through it. */
    static double murkStep(double now, int waiting, double hit) {
        double goal = hit < 0 || hit > 84 ? 0 : min(1, waiting / 4.);
        return hit >= 0 && hit < 12 ? 1 : now + max(hit > 84 ? -.036 : -.05, min(.2, goal - now));
    }

    // Meshes arrive in batches with short gaps between them. Opening in the first gap let the cover part and close again.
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
        // A wall meshed while the hole still grows is meshed again a moment later. The fireball and what it leaves cover the wait.
        if (carving) return 0;
        double hit = b == null ? -1 : b.age(0) - KiServer.BOMB_IMPACT;
        // At two or three frames a second no share of a frame is enough before the hollow opens.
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
        Cue i = localInstinct(), b = localBomb();
        return filmed(i) && inCut(i, 0) || filmed(b) && b.age(0) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY;
    }
    /** Where the running scene last placed the camera. */
    static CrimsonClient.View filmedFrom;

    /** What the body of this entity is doing, for the public API. Null while Silver Sense only glows. */
    public static net.godwand.api.client.GodWandClientApi.EntityCastState cast(int id, float pt) {
        if (mc != null && world != mc.level) return null;
        Cue c;
        int phase;
        if ((c = dodges.get(id)) != null && c.beat(pt) < 12) phase = 4;
        else if ((c = bombs.get(id)) != null && c.age(pt) < KiServer.BOMB_THROW + 34) phase = 5;
        else if ((c = beams.get(id)) != null) phase = 2;
        else if ((c = charges.get(id)) != null) phase = 1;
        else if ((c = steps.get(id)) != null && stepPose(id, pt) > 0) phase = 0;
        else if ((c = instincts.get(id)) != null && c.fade < 0 && c.age(pt) < KiServer.CUTSCENE) phase = 3;
        else return null;
        return new net.godwand.api.client.GodWandClientApi.EntityCastState(net.godwand.api.GodWandSkill.KI,
                net.godwand.api.client.GodWandClientApi.CastPose.KI, phase, (float) c.age(pt), true,
                mc != null && mc.player != null && mc.player.getId() == id && cutscene());
    }

    private static boolean filmed(Cue c) { return GodWandConfig.CLIENT.kiCutscene && c != null && !c.skipped; }

    /** Esc or the perspective key: back to the player's own view. Returns whether a scene was playing. */
    public static boolean skipCamera() {
        if (!cutscene()) return false;
        if (localInstinct() != null) localInstinct().skipped = true;
        if (localBomb() != null) localBomb().skipped = true;
        return true;
    }

    public static void tick() {
        if (world != mc.level) reset();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        clock++;
        opening = openingCrater();
        if (KiTerrain.REPLACED) unmeshed = opening != null && wideShot() ? KiTerrain.waiting() : 0;
        murkBefore = murk;
        carving = localBomb() != null && carving(localBomb());
        if (KiTerrain.REPLACED && opening != null && !carving && wideShot() && localBomb().age(0) > KiServer.BOMB_IMPACT) KiTerrain.hurry();
        // Up to three sections may never be drawn at all, behind the lens for one.
        if (carving || unmeshed > 3) busyAt = clock;
        double sinceHit = localBomb() == null ? -1 : localBomb().age(0) - KiServer.BOMB_IMPACT;
        lifted = lifts(lifted, clock - busyAt, sinceHit);
        murk = murkStep(murk, lifted ? 0 : 4, sinceHit);
        if (KiServer.equipped(mc.player)) {
            if (echoWide == null && echoSlim == null) echoModel(mc.player);
            if (light != null && !GodWandConfig.CLIENT.liteVfx) light.prepare();
        }
        if (embers != null && clock - embers.start >= 18) embers = null;
        Cue hovering = localBomb();
        if (hovering != null && hovering.age(0) < KiServer.BOMB_IMPACT) {
            mc.player.setDeltaMovement(Vec3.ZERO);
            Vec3 base = hovering.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0);
            if (hovering.lift < 0) hovering.lift = KiServer.headroom(mc.player, base);
            Vec3 seat = KiServer.seat(base, hovering.lift, hovering.gathering(), hovering.age(0));
            if (mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(seat.subtract(mc.player.position())))) mc.player.setPos(seat);
        }
        // The server holds the caster where the awakening began. Falling here meanwhile would jerk back every tick.
        Cue waking = localInstinct();
        if (inCut(waking, 0) && mc.player.isAlive()) {
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(waking.f.pos());
        }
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
        beams.values().removeIf(c -> c.age(0) > c.f.data() + WAVE_RETURN || gone(c));
        instincts.values().removeIf(c -> !alive(c) || gone(c));
        bombs.values().removeIf(c -> c.age(0) > KiServer.BOMB_IMPACT + SPHERE_RECOVERY + CRATER_SETTLE
                || c.gathering() && clock - c.start > KiServer.BOMB_AIM + KiServer.AIM_LIMIT + 10);
        charges.forEach((id, c) -> {
            if (c.age(0) > c.f.data() - 3) KiSound.hold("charge_loop", id, 48, .3, c.f.data() < KiServer.CHARGE_FULL ? 1.2 : 1);
            if (c.age(0) == c.f.data()) KiSound.play("charge_full", id, 48, .6);
        });
        beams.forEach((id, c) -> {
            if (c.age(0) < c.f.data()) KiSound.hold("beam_loop", id, 128, .36, c.f.end() == 1 ? 1.12 : 1);
            else if (c.age(0) == c.f.data()) KiSound.play("beam_end", id, 96, .5);
        });
        bombs.forEach((id, c) -> { if (c.gathering() && clock - c.start > KiServer.BOMB_AIM - 8) KiSound.hold("bomb_hold", id, 160, .6, 1); });
        for (var c : dodges.values()) {
            if (c.previousDodge != null) c.previousDodge.beat += c.previousDodge.pace;
            c.beat += c.pace;
            c.pace = pace(c.style, c.beat, busy(c));
        }
        // Age still has to pass for the shock and the afterimages.
        dodges.values().removeIf(c -> c.beat > 12 && c.age(0) > 20);
        stepAim();
        steer();
        // Sneak is still down from calling the sphere, so only a fresh press calls it off.
        boolean sneak = mc.options.keyShift.isDown();
        if (sneak && !sneakWas && mc.screen == null && hovering != null && hovering.gathering())
            net.godwand.platform.Services.NETWORK.sendToServer(new net.godwand.neoforge.crimson.CrimsonNet.Input(KiServer.CANCEL, 0));
        sneakWas = sneak;
        if (braced()) mc.player.setSprinting(false);
        feelWind();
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
            double pace = p.position().distanceTo(new Vec3(p.xo, p.yo, p.zo));
            boolean leaping = steps.containsKey(p.getId()) || marks.stream().anyMatch(m -> m.f.kind() == Kind.KI_TELEPORT && m.f.source() == p.getId() && m.age(0) < 3);
            // A Flash Step is a jump in place, not speed.
            if (!leaping) c.flat = prone(p.position().subtract(p.xo, p.yo, p.zo), p.getViewVector(1));
            if (!BlockDominionRenderer.isEntityWingFlying(p.getId())) BlockDominionPose.tickEntity(p, p.isNoGravity() && !inCut(c, 0),
                    prone(p.position().subtract(p.xo, p.yo, p.zo), p.getViewVector(1)), false,
                    charges.containsKey(p.getId()) || beams.containsKey(p.getId()), mc.level.getGameTime());
            // Only a body lying flat on the wind leaves light behind. Hovering does not.
            c.trail.soar(p.position().add(0, .95, 0), p.onGround() || leaping ? 0
                    : (p.isFallFlying() ? 1 : ease(.45, .95, BlockDominionPose.glideWeight(p.getId(), 1))) * ease(.25, .7, pace));
            Vec3 going = p.position().subtract(p.xo, p.yo, p.zo);
            if (p.isNoGravity() && !leaping && clock - c.rushAt > RUSH && c.trail.surges()) {
                c.rushAt = clock;
                c.rushWay = c.trail.path[0].subtract(c.trail.path[1]).normalize();
                c.rushFrom = c.trail.path[1].add(0, .95, 0);
                KiSound.play("rush", p.getId(), 96, .55);
            }
            double t = c.age(0);
            if (c.fade < 0 && t >= KiServer.CUTSCENE + c.f.data()) dim(c);
            double glow = inCut(c, 0) ? 0 : aura(c, 0), stream = BlockDominionRenderer.isEntityWingFlying(p.getId()) ? 0 : c.trail.force[0];
            // Under the calm end of the awakening the light around him is already there.
            if (t > 200) KiSound.hold("aura_loop", p.getId(), 24, .12 * min(1, (t - 200) / 70) * max(glow, t < KiServer.CUTSCENE ? 1 : 0) * (1 - .6 * stream), 1);
            if (stream > .05) KiSound.hold("flight_loop", p.getId(), 64, .15 * stream, 1);
        }
        for (var c : bombs.values()) {
            double t = c.age(0);
            // They turn to face what they are giving to. The next movement packet turns them back.
            if (t > 58 && t < KiServer.BOMB_THROW) for (var e : mc.level.getEntitiesOfClass(LivingEntity.class,
                    new net.minecraft.world.phys.AABB(c.f.pos(), c.f.pos()).inflate(KiServer.GIVERS, 60, KiServer.GIVERS), KiServer::gives)) {
                Vec3 way = c.f.pos().subtract(e.position());
                float turn = net.minecraft.util.Mth.rotLerp((float) ease(58, 76, t), e.yBodyRot, (float) toDegrees(atan2(-way.x, way.z)));
                e.yBodyRot = e.yHeadRot = turn;
            }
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
        glowDisc(s, c, right, right.cross(look).normalize(), r, rgb, alpha);
    }

    /** The same light lying on the ground. One that faces the camera is cut along a straight line where it sinks in. */
    private static void pool(CrimsonScene s, Vec3 c, double r, int rgb, double alpha) {
        if (alpha > .003 && r > 0) glowDisc(s, c, new Vec3(1, 0, 0), new Vec3(0, 0, 1), r, rgb, alpha);
    }

    private static void glowDisc(CrimsonScene s, Vec3 c, Vec3 right, Vec3 up, double r, int rgb, double alpha) {
        int n = r < .3 ? 10 : 20, cc = argb(rgb, alpha), z = argb(rgb, 0);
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
        double r = bombRadius(t), distance = axis.length(), live = t + c.held(pt);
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
                double swirl = sin(a * 5 + theta * 11 - live * .13) * sin(theta * 9 + live * .07);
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
        default void prepare() {}
        void close();
    }
    public static LightPass light = new KiLight();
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
        if (bomb != null && bomb.age(pt) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY) {
            time = bomb.age(pt);
            center = bombAt(bomb, time);
            radius = time < KiServer.BOMB_IMPACT ? bombRadius(time) : bomb.f.width();
            kind = time < KiServer.BOMB_IMPACT ? 1 : 2;
            // The way it is flying right now. Its wake of light streams off the other end.
            axis = kind == 1 && time > KiServer.BOMB_THROW ? bombAt(bomb, min(time + .5, KiServer.BOMB_IMPACT - .01)).subtract(bombAt(bomb, time - .5)).normalize()
                    : kind == 2 ? new Vec3(bomb.held, 0, 0) : bomb.f.look().subtract(bomb.f.pos()).normalize();
            motion = kind == 2 ? murkBefore + (murk - murkBefore) * pt : bomb.held(pt);
        } else if (shot != null || charge != null) {
            time = shot != null ? shot.age(pt) : charge.age(pt);
            if (shot != null && time >= 2) {
                kind = 3;
                Vec3[] line = line(shot, mc.player, pt);
                Vec3 dir = line[2], muzzle = line[0];
                Vec3 end = time >= shot.f.data() && embers != null ? embers.at
                        : beamEnd(mc.player, muzzle, dir, shot.f.end() == 1 ? 240 : 160);
                center = first ? line[1] : muzzle;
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
            // Keep the view and variant in the integer part. The fraction runs
            // while the finished beam thins, blinks and breaks up.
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
        // Before the light pass: it reads the depth and lights them like the rest of the world.
        for (var c : instincts.values()) uproot(e, c, pt);
        lit = illuminate(e, pt);
        for (Cue step : steps.values()) departure(e, step, pt);
        for (Cue step : marks) if (step.f.kind() == Kind.KI_TELEPORT && step.age(pt) < 12)
            transit(e, step, pt);
            else if (step.f.kind() == Kind.KI_DODGE && !step.echoes.isEmpty()) echoes(e, step, pt);
        boolean pressure = !GodWandConfig.CLIENT.liteVfx && castingWave();
        if (pressure || !steps.isEmpty() || !instincts.isEmpty() || !bombs.isEmpty() || !marks.isEmpty()) scene.kit(e, false, s -> {
            eye = s.eye();
            landingMark(s, pt);
            for (var c : instincts.values()) {
                contrail(s, c, pt, false);
            }
            if (pressure) waveDebris(s, pt);
            for (var c : instincts.values()) {
                if (c.grounded && (!lit || !mine(c.f))) cracks(s, c, pt);
            }
            for (var c : marks) { recoil(s, c, pt, false); if (!c.echoes.isEmpty()) outlines(s, c, pt); }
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
            for (var c : instincts.values()) {
                contrail(s, c, pt, true);
                shatter(s, c, pt);
                eruption(s, c, c.f.pos(), c.age(pt));
                current(s, c, pt);
                rush(s, c, pt);
                instinct(s, c, pt);
            }
            gale(s, pt);
            for (var c : marks) { mark(s, c, pt); recoil(s, c, pt, true); }
            for (var c : bombs.values()) bomb(s, c, pt);
        });
    }

    private static Vec3 chargingPoint(Player p, float pt, boolean first, double power) {
        Vec3 dir = p.getViewVector(pt);
        Vec3 right = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        double pull = ease(0, 1, power);
        if (first) return p.getEyePosition(pt).add(dir.scale(.84 - .11 * pull))
                .add(right.scale(.052 + .19 * pull)).add(dir.cross(right).scale(.19 + .13 * pull));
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
        return p.getEyePosition(pt).add(dir.scale(.74)).add(dir.cross(across).scale(.46));
    }

    /** The line a beam is drawn along. It follows the aim while it fires. What remains afterwards dies where it hung. */
    private static Vec3[] line(Cue c, Player p, float pt) {
        if (c.rest != null) return c.rest;
        Vec3[] now = {muzzle(p, pt), nearMuzzle(p, pt), p.getViewVector(pt), Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90)};
        if (c.age(pt) >= c.f.data()) c.rest = now;
        return now;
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
            // Without the aura the beam is a clean column. Torn air and loose light belong to the awakened one.
            boolean calm = c.f.end() != 1;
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
                for (int i = 0; i < (calm ? 1 : 3); i++) {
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
            if (calm) return;
            if (t < 8) {
                Vec3 side = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
                Vec3 vertical = side.cross(axis);
                double advance = min(23, reach * ease(2, 5, t));
                double burst = ease(2.5, 3.8, t) * (1 - ease(4, 8, t)) * .87;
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
            double fade = sin(PI * u) * .94 * (1 - ease(reach - 2, reach, dist)) * (1 - ease(life - 4, life, t));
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
        Vec3[] line = line(c, p, pt);
        Vec3 dir = line[2], from = line[0];
        Vec3 end = beamEnd(p, from, dir, 160 * (boost ? 1.5 : 1));
        double grow = ease(0, 3, t), fade = 1 - ease(life - 6, life + 4, t);
        double r = c.f.width() * grow * (.92 + .08 * sin(t * 2.3));
        int outer = boost ? 0x9fb4ff : 0x1f7cff, mid = boost ? 0xd6e8ff : 0x79c8ff;
        double len = end.distanceTo(from);
        if (len < .02 || r < .001 || fade <= 0) return;
        boolean first = p == mc.player && mc.options.getCameraType().isFirstPerson();
        if (first) {
            // Start below the screen and converge on the actual hit, even at steep pitch.
            from = line[1];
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

    /** Height of a torn block above its bed. It works loose, the release flings it up, then it hangs in the column. */
    static double heave(double now, double loose, double wild) {
        return (.6 + 1.1 * wild) * ease(loose, loose + 24, now) + (1 + 3.4 * wild) * ease(61, 74, now)
                + (.8 + 2.2 * wild) * ease(70, 150, now) + (.5 + wild) * ease(SECOND_BURST - 1, SECOND_BURST + 9, now);
    }

    /** How far a block gives way to the line between the lens and the caster, so it never drifts across him. */
    static Vec3 aside(Vec3 at, Vec3 lens, Vec3 caster) {
        Vec3 line = caster.subtract(lens);
        double along = max(0, min(1, at.subtract(lens).dot(line) / max(1e-6, line.lengthSqr())));
        Vec3 off = at.subtract(lens.add(line.scale(along)));
        double gap = off.length();
        if (gap >= 2.4) return Vec3.ZERO;
        // Never down into the ground.
        Vec3 way = new Vec3(off.x, .5 * abs(off.y), off.z);
        way = way.lengthSqr() < 1e-6 ? new Vec3(-line.z, 0, line.x) : way;
        return way.normalize().scale(1.6 * (1 - ease(0, 2.4, gap)));
    }

    /** Real ground lifted out around the caster. Where the world keeps its blocks these are copies, and they sink back into place. */
    private static void uproot(RenderLevelStageEvent e, Cue c, float pt) {
        double now = c.age(pt);
        c.afloat.clear();
        if (c.uprooted.isEmpty() || now > 190) return;
        Vec3 camera = e.getCamera().getPosition(), foot = c.f.pos();
        var buffers = BODIES;
        var layers = new HashSet<RenderType>();
        var random = net.minecraft.util.RandomSource.create();
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.set(e.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            int i = 0;
            for (var piece : c.uprooted.entrySet()) {
                BlockPos bed = piece.getKey();
                double wild = hash(++i, 41), loose = KiServer.looseAt(foot, bed), up = heave(now, loose, wild);
                if (now < loose) continue;
                double fall = 146 + 16 * hash(i, 42), size = 1.004, settle = 1;
                if (mc.level.isEmptyBlock(bed)) {
                    // Nothing to come back to: carried off by the last of the column.
                    up += 5 * pow(max(0, now - fall) / 26, 2);
                    size *= 1 - ease(fall, fall + 26, now);
                } else {
                    double drop = min(1, max(0, now - fall) / 13);
                    settle = 1 - drop * drop;
                    if (drop == 1) continue;
                }
                double hang = ease(0, 1.6, up) * settle;
                Vec3 home = Vec3.atCenterOf(bed), out = home.subtract(foot).multiply(1, 0, 1).normalize();
                Vec3 at = home.add(out.scale(.7 * wild * ease(61, 80, now) * settle))
                        .add(0, up * settle + hang * .14 * sin(now * .11 + 9 * wild) + .03 * settle * rumble(now) * sin(now * 2.9 + i), 0);
                at = at.add(aside(at, camera, foot.add(0, 1, 0)).scale(hang));
                size *= ease(3.5, 7.5, at.distanceTo(camera));
                if (size < .02) continue;
                if (hang > .3) c.afloat.add(new Vec3[]{at, home.add(0, .5, 0)});
                var pose = new PoseStack();
                pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
                float turn = (float) (hang * (.35 + (wild - .5) * .02 * (now - loose))), tilt = (float) (hang * (.2 + .5 * hash(i, 43)));
                pose.mulPose(new org.joml.Quaternionf().rotationY(turn).rotateAxis(tilt, (float) -out.z, 0, (float) out.x));
                pose.scale((float) size, (float) size, (float) size);
                pose.translate(-.5, -.5, -.5);
                var layer = net.minecraft.client.renderer.ItemBlockRenderTypes.getMovingBlockRenderType(piece.getValue());
                layers.add(layer);
                // Lit from where it hangs. Its bed is dark while the ground is still whole.
                mc.getBlockRenderer().renderBatched(piece.getValue(), BlockPos.containing(at.add(0, 1, 0)), mc.level, pose, buffers.getBuffer(layer), false, random);
            }
            for (var layer : layers) buffers.endBatch(layer);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** What holds the torn ground up: current climbs out of each bed and jumps between neighbours, as under Hollow Purple. */
    private static void current(CrimsonScene s, Cue c, float pt) {
        double now = c.age(pt), power = 1 - ease(150, 172, now);
        int beat = (int) (now / 2);
        for (int i = 0; i < c.afloat.size(); i++) {
            Vec3 at = c.afloat.get(i)[0];
            disc(s, at, 1.15, 0x2f7dff, .2 * power * ease(2, 5, at.distanceTo(eye)));
            if (hash(i * 31 + beat * 17, 61) > .5) bolt(s, c.afloat.get(i)[1], at, i * 97 + beat, power * (.5 + .5 * hash(i + beat, 62)));
            if (hash(i * 13 + beat * 29, 63) < .55) continue;
            Vec3 next = null;
            for (int j = 0; j < i; j++) {
                Vec3 other = c.afloat.get(j)[0];
                if (other.distanceToSqr(at) < (next == null ? 64 : next.distanceToSqr(at))) next = other;
            }
            if (next != null) bolt(s, at, next, i * 71 + beat, .8 * power);
        }
    }

    /** A jagged spark that takes a new path on every beat. */
    private static void bolt(CrimsonScene s, Vec3 from, Vec3 to, int seed, double alpha) {
        Vec3 way = to.subtract(from);
        double far = from.lerp(to, .5).distanceTo(eye), wide = .012 + .0016 * far, kink = .13 * way.length();
        alpha *= ease(2, 5, far);
        if (alpha < .02 || way.lengthSqr() < .04) return;
        int n = 7;
        Vec3[] at = new Vec3[n];
        double[] width = new double[n], glow = new double[n];
        for (int i = 0; i < n; i++) {
            double u = i / (n - 1.), loose = i == 0 || i == n - 1 ? 0 : kink;
            at[i] = from.add(way.scale(u)).add((hash(seed * 7 + i, 64) - .5) * loose, (hash(seed * 7 + i, 65) - .5) * loose, (hash(seed * 7 + i, 66) - .5) * loose);
            width[i] = wide;
            glow[i] = alpha;
        }
        strand(s, at, width, 7, 0x2466ff, glow, .3);
        strand(s, at, width, 2.4, 0x6cc4ff, glow, .75);
        strand(s, at, width, 1, 0xf2fdff, glow, 1);
    }

    /**
     * A shock wave as a body in the world: a bell of thin vapour, narrow ahead and open behind, with a lip round the mouth.
     * Like any thin shell it is clear where you look straight through it and bright where it turns away from you.
     */
    private static void shell(CrimsonScene s, Vec3 mouth, Vec3 ahead, double radius, double depth, double alpha) {
        if (alpha < .01) return;
        Vec3 x = ahead.cross(abs(ahead.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), y = ahead.cross(x);
        final int around = 48, rows = 9;
        Vec3[][] at = new Vec3[rows][around + 1];
        double[][] light = new double[rows][around + 1];
        for (int i = 0; i < rows; i++) {
            // The last two rows are the lip: its crest, then out to nothing.
            boolean lip = i == rows - 1;
            double u = min(1, i / (rows - 2.)), r = radius * (lip ? 1.1 : .12 + .88 * pow(u, .55)), slope = radius * .484 * pow(max(.05, u), -.45);
            for (int j = 0; j <= around; j++) {
                double a = 2 * PI * j / around;
                Vec3 out = x.scale(cos(a)).add(y.scale(sin(a)));
                Vec3 p = at[i][j] = mouth.add(out.scale(r)).add(ahead.scale(depth * (lip ? -.03 : 1 - u)));
                Vec3 look = p.subtract(eye), normal = out.scale(depth).add(ahead.scale(slope)).normalize();
                double turned = 1 - abs(normal.dot(look.normalize()));
                light[i][j] = lip ? 0 : alpha * ease(.7, 2.4, look.length()) * (u == 1 ? .95 : pow(u, 1.6) * (.1 + .75 * turned * turned))
                        * (.86 + .14 * sin(3 * a + 1.3));
            }
        }
        for (int i = 1; i < rows; i++) for (int j = 0; j < around; j++) {
            int near = i >= rows - 2 ? 0xe6faff : 0x5fb6ff;
            s.quad(at[i - 1][j], at[i - 1][j + 1], at[i][j + 1], at[i][j], argb(0x5fb6ff, light[i - 1][j]), argb(0x5fb6ff, light[i - 1][j + 1]),
                    argb(near, light[i][j + 1]), argb(near, light[i][j]));
        }
    }

    /** A flash where a flyer kicked off. A shock around him swept over the lens and laid a blue dome on the whole sky. */
    private static void rush(CrimsonScene s, Cue c, float pt) {
        double t = clock + pt - c.rushAt;
        if (c.rushFrom == null || t < 0 || t > 20) return;
        double clear = ease(2, 5, c.rushFrom.distanceTo(eye));
        disc(s, c.rushFrom, 1.2 + 1.3 * ease(0, 4, t), 0x57b8ff, .5 * clear * (1 - ease(1, 7, t)));
        disc(s, c.rushFrom, .7, 0xf4fdff, .7 * clear * (1 - ease(0, 4, t)));
        if (GodWandConfig.CLIENT.liteVfx) return;
        for (int i = 0; i < 34; i++) {
            double life = 10 + 10 * hash(i, 71), w = t / life;
            if (w >= 1) continue;
            Vec3 loose = new Vec3(hash(i, 72) - .5, hash(i, 73) - .5, hash(i, 74) - .5).normalize();
            Vec3 way = loose.subtract(c.rushWay.scale(.9 + loose.dot(c.rushWay)));
            mote(s, c.rushFrom.add(way.scale((1 + 3.6 * hash(i, 75)) * (1 - pow(1 - w, 2.4)))), .025 + .04 * hash(i, 76), 1 - ease(.35, 1, w));
        }
    }

    /** Air going by a fast flyer, kept well off the line of sight. */
    private static void gale(CrimsonScene s, float pt) {
        double k = windWas + (wind - windWas) * pt;
        Vec3 way = courseWas.lerp(course, pt);
        if (k < .05 || way.lengthSqr() < .01 || GodWandConfig.CLIENT.liteVfx || cutscene()) return;
        way = way.normalize();
        Vec3 x = way.cross(abs(way.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize(), y = way.cross(x);
        double t = clock + pt;
        for (int i = 0; i < 28; i++) {
            double lap = t * (.044 + .022 * hash(i, 91)) + hash(i, 92), u = lap - floor(lap);
            int one = i + 29 * (int) floor(lap);
            double a = 2 * PI * hash(one, 93), r = 3 + 4 * hash(one, 94);
            Vec3 q = eye.add(x.scale(cos(a) * r)).add(y.scale(sin(a) * r)).add(way.scale(26 - 34 * u));
            ribbon(s, q, q.add(way.scale(3 + 3 * k)), .026, 0, 0xcfeaff, .52 * k * sin(PI * u) * ease(2.5, 5, q.distanceTo(eye)), 0);
        }
    }

    /** A dodge pushes the air away on the side the body left: one shock, and dark grit in the other pass. */
    private static void recoil(CrimsonScene s, Cue c, float pt, boolean glow) {
        double t = c.age(pt) - RECOIL;
        if (c.thrown == null || t < 0 || t > 13 || dodges.get(c.f.source()) != c) return;
        Vec3 out = c.thrown.reverse(), hub = c.f.pos().add(0, 1.15, 0);
        if (glow) {
            double u = t / 5.5, reach = 1 - pow(1 - min(1, u), 2);
            if (u >= 1) return;
            shell(s, hub.add(out.scale(.55 + 1.05 * reach)), c.thrown, .25 + 1.05 * reach, .25 + .75 * reach, pow(1 - u, 1.4));
            return;
        }
        for (int i = 0; i < 18; i++) {
            double u = t / (6 + 5 * hash(i, 81));
            if (u >= 1) continue;
            Vec3 way = out.add(new Vec3(hash(i, 82) - .5, hash(i, 83) - .5, hash(i, 84) - .5).scale(1.1));
            Vec3 q = hub.add(0, 1.1 * (hash(i, 85) - .5), 0).add(way.scale(.3 + (.7 + 1.7 * hash(i, 86)) * (1 - pow(1 - u, 2.6))));
            double size = (.022 + .034 * hash(i, 87)) * (1 - .5 * u), alpha = (1 - ease(.5, 1, u)) * ease(1.8, 3.4, q.distanceTo(eye));
            // Two layers give a grain a firm middle. One alone is a smudge.
            disc(s, q, size * 1.7, 0x07080e, .8 * alpha);
            disc(s, q, size * 1.1, 0x07080e, alpha);
        }
    }
    /** The body is well on its way by now, so its direction can be read off the pose. */
    private static final int RECOIL = 2;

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
        Vec3[] line = firing ? line(cue, p, pt) : null;
        Vec3 dir = firing ? line[2] : p.getViewVector(pt);
        Vec3 right = firing ? line[3] : Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        Vec3 up = right.cross(dir);
        Vec3 source = firing ? line[0] : chargingPoint(p, pt, first, power);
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
            if (!silver && i % 3 != 0) continue;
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

    /** Moments the power bursts out again, closer together as it builds. */
    static final int[] PULSES = {12, 22, 31, 39, 46, 52, 57, 62, 72, 82, 92, 102, SECOND_BURST, 122, 132, 142, 152, 162};

    /** Tremor of the awakening. It never rests while power pours out, and it is gone once the caster stands at ease. */
    static double rumble(double t) {
        double force = .36 * ease(4, 12, t) + .62 * ease(16, 58, t);
        for (int burst : new int[]{62, SECOND_BURST}) force += 1.35 * ease(burst - 2, burst, t) * exp(-max(0, t - burst) * .055);
        for (int pulse : PULSES) if (t >= pulse) force += .4 * exp(-(t - pulse) * .4);
        return force * (1 - ease(164, 181, t));
    }

    private static double jolt(double t, int axis) {
        return .6 * sin(t * 2.7 + axis * 1.9) + .4 * sin(t * 4.3 + axis * 4.1);
    }

    private static double hash(int i, int salt) {
        double v = sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return v - floor(v);
    }

    /** Hoops of air that leave the ground with every pulse and climb while they widen. */
    private static void hoops(CrimsonScene s, Vec3 foot, double t) {
        for (int pulse : PULSES) {
            double u = (t - pulse) / 16;
            if (u <= 0 || u >= 1) continue;
            double r = (.7 + 5.5 * u * (1.6 - .6 * u)) * (1 + .7 * ease(60, 64, t)), alpha = min(1, .25 + rumble(t)) * (1 - u);
            ring(s, foot.add(0, .1 + 6.5 * u * u, 0), UP, r, .08 + .25 * u, 0xd5f9ff, alpha);
            ring(s, foot.add(0, .1 + 2.6 * u * u, 0), UP, r * 1.35, .05 + .2 * u, 0x5fb4ff, .7 * alpha);
        }
    }

    /** Motes of light stream up without a pause, and every pulse throws up more of them. */
    private static void eruption(CrimsonScene s, Cue c, Vec3 foot, double t) {
        if (t > 250) return;
        int count = GodWandConfig.CLIENT.liteVfx ? 5 : 15;
        Vec3 view = eye.subtract(foot).multiply(1, 0, 1).normalize();
        double force = min(1, 2 * rumble(t)), far = farLens(t), wide = ease(60, 66, t);
        for (int i = 0; i < 12 * count; i++) {
            // Every lap starts somewhere else, so it never reads as a loop.
            double lap = t / (9 + 13 * hash(i, 11)) + hash(i, 12), u = lap - floor(lap);
            int seed = i * 53 + (int) floor(lap) * 7;
            double angle = 2 * PI * hash(seed, 13), wild = hash(seed, 14);
            Vec3 out = new Vec3(cos(angle), 0, sin(angle));
            double radius = 1.1 + 5.5 * pow(hash(seed, 15), 1.3) + wide * (2.6 + 3 * hash(seed, 17)), y = (3 + 13 * wild) * (1 + .6 * wide) * u * (.45 + .55 * u);
            // Leave a gap in front of the face.
            if (out.dot(view) > .6 && radius < 3.4) continue;
            Vec3 at = foot.add(out.scale(radius + .05 * y + .22 * sin(.21 * t + 6 * wild))).add(0, y, 0);
            double alpha = force * ease(0, .08, u) * (1 - ease(.6, 1, u));
            if (alpha < .02 || at.distanceToSqr(eye) < 5) continue;
            mote(s, at, (.022 + .06 * pow(hash(seed, 16), 3)) * (1 + 1.1 * far) * (1 - .4 * u), alpha * (.8 + .2 * sin(t * .9 + 20 * wild)));
        }
        for (int pulse : PULSES) {
            double age = t - pulse;
            if (age <= 0 || age > 26) continue;
            for (int i = 0; i < count; i++) {
                int seed = pulse * 91 + i;
                double angle = 2 * PI * hash(seed, 1), wild = hash(seed, 2), rise = .34 + .42 * wild;
                Vec3 out = new Vec3(cos(angle), 0, sin(angle));
                double y = rise * age - .022 * age * age;
                if (y < 0 || out.dot(view) > .75) continue;
                Vec3 at = foot.add(out.scale(1.1 + 2.6 * hash(seed, 3) + 3.2 * wide + (.05 + .13 * hash(seed, 4)) * age)).add(0, .05 + y, 0);
                if (at.distanceToSqr(eye) < 3) continue;
                double size = .04 + .12 * pow(hash(seed, 5), 2), alpha = 1 - ease(18, 26, age);
                mote(s, at, size * .55, alpha);
            }
        }
    }

    /** Moments along the flown path, counted in ticks back from now, close enough together that no stretch is longer than a block. */
    static double[] strides(Vec3[] air, float pt) {
        var ticks = new ArrayList<Double>();
        for (int i = 0; i < air.length - 2; i++) {
            int parts = (int) min(8, max(1, ceil(air[i].lerp(air[i + 1], 1 - pt).distanceTo(air[i + 1].lerp(air[i + 2], 1 - pt)))));
            for (int j = 0; j < parts; j++) ticks.add(i + j / (double) parts);
        }
        ticks.add(air.length - 2.);
        return ticks.stream().mapToDouble(x -> x).toArray();
    }

    /** Broad blue light left behind in flight: pale along the middle, deep at the edges, wider and fainter with age. */
    private static void contrail(CrimsonScene s, Cue c, float pt, boolean glow) {
        if (c.trail == null || c.trail.air[0] == null || !(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double a = aura(c, pt);
        // From the front it is far off behind him, thin as a thread sticking out of his head.
        if (a <= .01 || inCut(c, pt) || p == mc.player && mc.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK) return;
        // A kick covers five blocks in a tick. Filled in between, or the light would start behind the lens just then.
        double[] ticks = strides(c.trail.air, pt);
        int n = ticks.length, last = c.trail.air.length - 2;
        Vec3[] at = new Vec3[n];
        double[] width = new double[n], alpha = new double[n];
        double most = 0, t = c.age(pt);
        Vec3 body = p.getPosition(pt).add(0, .95, 0);
        for (int i = 0; i < n; i++) {
            double tick = ticks[i], u = tick / last, back = min(last + .999, tick + 1 - pt);
            int k = (int) back;
            double force = c.trail.force[k] == 0 || c.trail.force[k + 1] == 0 ? 0 : c.trail.force[k] + (c.trail.force[k + 1] - c.trail.force[k]) * (back - k);
            at[i] = c.trail.air[k].lerp(c.trail.air[k + 1], back - k);
            // Drawn out to a point. Spreading, it looked like smoke.
            width[i] = .8 * pow(1 - u, .7) * (1 + .12 * sin(tick * .9 - t * .8));
            // It runs past the lens. Any wider there and it fanned out over half the picture, apart from the flame.
            width[i] = min(width[i], .05 + .17 * at[i].distanceTo(eye));
            // It takes over where the flame thins out. Laid over the flame it was a hard white rod.
            // What has already passed the lens is gone, or it smears off to one side.
            most = max(most, alpha[i] = a * force * (1 - u) * ease(2.5, 6.5, at[i].distanceTo(body)) * ease(.4, 2, at[i].subtract(eye).dot(body.subtract(eye).normalize())));
        }
        if (most < .01) return;
        if (!glow) {
            strand(s, at, width, 1, 0x0a5cf0, alpha, .5);
            return;
        }
        strand(s, at, width, 1.1, 0x1a74ff, alpha, .45);
        strand(s, at, width, .55, 0x74b4ff, alpha, .5);
        for (int i = 0; i < n; i++) alpha[i] *= 1 - ticks[i] / last;
        strand(s, at, width, .24, 0xe2efff, alpha, .4);
    }

    private static void instinct(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), a = aura(c, pt);
        if (a <= .002 || p == mc.player && mc.options.getCameraType().isFirstPerson() && !cutscene()) return;
        Vec3 foot = p.getPosition(pt);
        var rand = new Random(c.seed);
        boolean detailed = lit && mine(c.f);
        if (!detailed) flames(s, p, pt, t, a, rand);
        double peak = ease(61, 67, t) * (1 - ease(99, 122, stage(t)));
        if (inCut(c, pt)) hoops(s, foot, t);
        for (int burst : new int[]{62, SECOND_BURST}) {
            double u = (t - burst) / 26;
            if (u < 0 || u >= 1) continue;
            double r = .64 + 19 * (1 - pow(1 - u, 2));
            ring(s, foot.add(0, .09, 0), UP, r, .08 + u * .41, 0xd5f9ff, 1 - u);
            for (int i = 0; i < 7; i++) {
                arc(s, foot.add(0, .17 + u * (i % 3) * .4, 0), UP, r * (1 + .04 * sin(i * 17)),
                        .9 * i + u * .4, .75, .06 + .21 * u, 0xc5dcff, 1 - u);
            }
        }
        if (GodWandConfig.CLIENT.liteVfx) return;
        if (charges.containsKey(p.getId()) || beams.containsKey(p.getId())) return;
        Flow wind = flow(c, p, pt);
        // Specks of light break off the whole body and stay where they were shed: no trails, nothing that circles the feet.
        Vec3 view = eye.subtract(foot).multiply(1, 0, 1).normalize();
        Vec3 brow = wind.landing() < 0 ? foot.add(0, .95, 0).add(wind.tilt().scale(.75)) : foot.add(0, p.getEyeHeight(), 0).add(wind.tilt());
        // At speed they are strung out over many blocks, so more of them are shed.
        int shed = 64 + (int) (110 * BlockDominionPose.glideWeight(p.getId(), pt));
        for (int i = 0; i < shed; i++) {
            double life = 16 + 18 * hash(i, 21), lap = t / life + hash(i, 22), u = lap - floor(lap);
            int seed = i * 53 + (int) floor(lap) * 7;
            double angle = 2 * PI * hash(seed, 23), out = u * (2 - u);
            Vec3 way = new Vec3(cos(angle), 0, sin(angle));
            Vec3 q = (c.trail == null ? foot : c.trail.origin(foot, u * life, pt)).add(way.scale(.35 + (.4 + 1.7 * hash(seed, 24) + peak) * out))
                    .add(0, .3 + 1.5 * hash(seed, 25) + (.3 + 1.2 * hash(seed, 26) + 3 * peak) * u, 0);
            // Bright when shed, then a long fade where it hangs. Nothing switches off as the camera turns or passes.
            // Left far behind in flight they would shrink to nothing. They swell a little as they thin out.
            double size = (.012 + .02 * hash(seed, 27)) * (1 + .11 * min(24, max(0, q.distanceTo(foot) - 3))), power = a * ease(0, .12, u) * (1 - ease(.25, 1, u)) * faceClearance(eye, brow, q)
                    * (1 - ease(.7, .9, way.dot(view)) * (1 - ease(1.5, 4, q.distanceTo(foot)))) * ease(.8, 2.6, q.distanceTo(eye));
            // Deep blue near the ground, lighter above, like the flame they leave.
            disc(s, q, size * 3.6, q.y - foot.y < .9 ? 0x1f78ff : 0x3f8dff, power * .5);
            disc(s, q, size, 0xf0f8ff, power);
        }
    }

    /** White-blue flickering tongues round the body. */
    private static void flames(CrimsonScene s, Player p, float pt, double t, double a, Random rand) {
        Vec3 foot = p.getPosition(pt);
        double h = p.getBbHeight();
        if (p == mc.player && mc.options.getCameraType().isFirstPerson() && !cutscene()) return;
        double flat = BlockDominionPose.glideWeight(p.getId(), pt);
        Vec3 up = flat > .02 ? streaming(p, pt, flat) : UP, side = Vec3.directionFromRotation(0, net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot) + 90);
        Vec3 deep = side.cross(up), root = foot.add(0, .95, 0).subtract(up.scale(.95)), toward = eye.subtract(root);
        Vec3 view = toward.subtract(up.scale(toward.dot(up))).normalize();
        for (int i = 0; i < 32; i++) {
            double ang = i * PI / 16 + .12 * sin(t * .16 + i);
            double phase = (rand.nextDouble() + t * (.033 + .025 * rand.nextDouble())) % 1;
            Vec3 out = side.scale(cos(ang)).add(deep.scale(sin(ang)));
            double light = a * sin(PI * phase) * (1 - .89 * max(0, out.dot(view)));
            double y = phase * h * .94;
            Vec3 base = root.add(out.scale(.33 + .16 * sin(phase * PI))).add(up.scale(y));
            Vec3 bend = base.add(out.scale(.12 + .12 * sin(t * .37 + i))).add(up.scale(.39));
            Vec3 tip = base.add(out.scale(.18 * cos(t * .4 + i))).add(up.scale(.62 + .43 * rand.nextDouble()));
            int blue = i % 4 == 0 ? 0x1c50ff : 0x257dff;
            ribbon(s, base, bend, .06, .29, blue, 0, .64 * light);
            ribbon(s, bend, tip, .29, 0, blue, .64 * light, 0);
            ribbon(s, base, bend, .01, .095, 0xd3faff, 0, .94 * light);
            ribbon(s, bend, tip, .095, 0, 0xffffff, .94 * light, 0);
        }
    }

    // These models never enter the level or share bones with the live renderer.
    private static PlayerModel<AbstractClientPlayer> echoWide, echoSlim;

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

    // ---------------------------------------------------------------- LMB step: stance, flicker, landing figure

    /** Casters aiming or leaving, by entity. data 0 = button held, above 0 = ticks until they leave for {@code pos}. */
    private static final Map<Integer, Cue> steps = new HashMap<>();
    /** Where the local caster would land, this tick and the one before. */
    private static KiServer.Landing aimed, aimedBefore;
    private static boolean wound(Cue c) { return c.f.kind() == Kind.KI_TELEPORT && c.held > 0; }

    private static Cue arrival(int id, float pt) {
        for (int i = marks.size() - 1; i >= 0; i--) {
            Cue c = marks.get(i);
            if (c.f.source() == id && wound(c) && c.age(pt) < 10) return c;
        }
        return null;
    }

    /** Weight of the two-finger stance: it holds through the step and comes down after landing. */
    private static double stepPose(int id, float pt) {
        Cue c = steps.get(id);
        if (c != null) {
            double in = c.held + (1 - c.held) * ease(0, c.f.data() > 0 ? 3 : 5, c.age(pt));
            return c.fade < 0 ? in : in * (1 - ease(0, 5, clock + pt - c.fade));
        }
        c = arrival(id, pt);
        return c == null ? 0 : 1 - ease(3.5, 10, c.age(pt));
    }

    /** From straight behind, the caster's own back hides the landing figure, so a held step looks past the shoulder. A quick tap hardly moves the lens. */
    private static double shoulder(int id, float pt) {
        Cue c = steps.get(id);
        if (c != null) return (c.f.data() > 0 ? c.shoulder : ease(0, 7, c.age(pt))) * (c.fade < 0 ? 1 : 1 - ease(0, 5, clock + pt - c.fade));
        c = arrival(id, pt);
        return c == null ? 0 : c.shoulder * (1 - ease(1, 10, c.age(pt)));
    }

    /** Two fingers on the brow with the free arm. A bent elbow and a rigid armoured sleeve need different shoulders. */
    private static void fingers(PlayerModel<?> m, LivingEntity p, float k, boolean bent) {
        boolean left = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        var arm = left ? m.leftArm : m.rightArm;
        float side = left ? 1 : -1;
        arm.xRot += ((bent ? -2.35f : -2.6f) - arm.xRot) * k;
        arm.yRot += ((bent ? -.44f : 0) * side - arm.yRot) * k;
        arm.zRot += ((bent ? -.61f : -.245f) * side - arm.zRot) * k;
    }

    /** Body and head may stand 50 degrees apart, and the fingers then miss the brow. Turn the body to where the caster looks. */
    private static void square(Cue c) {
        if (mc.level.getEntity(c.f.source()) instanceof LivingEntity p)
            p.yBodyRot += .5f * net.minecraft.util.Mth.wrapDegrees(p.yHeadRot - p.yBodyRot);
    }

    private static void stepAim() {
        steps.entrySet().removeIf(e -> {
            Cue c = e.getValue();
            var p = mc.level.getEntity(e.getKey());
            return p == null || !p.isAlive() || c.fade >= 0 && clock - c.fade > 5 || c.f.data() > 0 && c.age(0) > c.f.data() + 20;
        });
        for (Cue c : steps.values()) if (c.fade < 0) square(c);
        for (Cue c : marks) if (wound(c) && c.age(0) < 5) square(c);
        Cue c = steps.get(mc.player.getId());
        if (c == null || c.fade >= 0) { aimed = aimedBefore = null; return; }
        if (c.f.data() > 0) return;
        aimedBefore = aimed;
        aimed = KiServer.landing(mc.player, mc.player.getEyePosition(), mc.player.getViewVector(1));
    }

    private static Vec3 landingSpot(float pt) {
        Cue c = steps.get(mc.player.getId());
        if (c == null || c.fade >= 0) return null;
        if (c.f.data() > 0) return c.f.pos();
        if (aimed == null) return null;
        return aimedBefore == null ? aimed.at() : aimedBefore.at().lerp(aimed.at(), pt);
    }

    /** Iris holds the game's shared buffers back until the level is done and ignores endBatch(type), so bodies drew late under another view. */
    private static final net.minecraft.client.renderer.MultiBufferSource.BufferSource BODIES =
            net.minecraft.client.renderer.MultiBufferSource.immediate(new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 16));

    /** One still figure of a player. */
    private static void figure(RenderLevelStageEvent e, PlayerModel<AbstractClientPlayer> m, Vec3 at, float yaw, RenderType layer, int colour) {
        Vec3 camera = e.getCamera().getPosition();
        var buffers = BODIES;
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.set(e.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            m.hat.copyFrom(m.head);
            m.jacket.copyFrom(m.body);
            m.rightSleeve.copyFrom(m.rightArm);
            m.leftSleeve.copyFrom(m.leftArm);
            m.leftPants.copyFrom(m.leftLeg);
            m.rightPants.copyFrom(m.rightLeg);
            PoseStack pose = new PoseStack();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            pose.scale(-.9375f, -.9375f, .9375f);
            pose.translate(0, -1.501, 0);
            m.renderToBuffer(pose, buffers.getBuffer(layer), LightTexture.FULL_BRIGHT,
                    OverlayTexture.pack(OverlayTexture.u(.3f), OverlayTexture.v(false)), colour);
            buffers.endBatch(layer);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** Skin over plain light: dark clothes alone turned into a grey smudge. */
    private static void ghostly(RenderLevelStageEvent e, AbstractClientPlayer p, PlayerModel<AbstractClientPlayer> m, Vec3 at, float yaw, double alpha) {
        figure(e, m, at, yaw, RenderType.entityTranslucentEmissive(LIGHT), argb(0x6cc4ff, .42 * alpha));
        figure(e, m, at, yaw, RenderType.entityTranslucentEmissive(p.getSkin().texture()), argb(0xbfe8ff, .8 * alpha));
    }

    /** Hidden players and spectators leave no figure. */
    private static AbstractClientPlayer figureOf(Cue c) {
        return mc.level.getEntity(c.f.source()) instanceof AbstractClientPlayer p
                && !p.isInvisibleTo(mc.player) && !p.isSpectator() ? p : null;
    }
    private static boolean behindOwnEyes(Player p) { return p == mc.player && mc.options.getCameraType().isFirstPerson(); }

    private static PlayerModel<AbstractClientPlayer> stanceModel(AbstractClientPlayer p) {
        var m = echoModel(p);
        if (!p.getMainHandItem().isEmpty())
            (p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? m.rightArm : m.leftArm).xRot = (float) (-PI / 10);
        return m;
    }

    /** The body comes apart into streaks while it leaves. The caster alone sees where they will land. */
    private static void departure(RenderLevelStageEvent e, Cue c, float pt) {
        var p = figureOf(c);
        if (p == null) return;
        double t = c.age(pt);
        if (c.f.data() > 0 && c.fade < 0) {
            c.smear = new Smear(p, pt);
            c.smear.draw(e, p, p.getPosition(pt), leaving(t / c.f.data()), (int) t);
        }
        Vec3 to = p == mc.player ? landingSpot(pt) : null;
        if (to == null) return;
        double away = e.getCamera().getPosition().distanceTo(to.add(0, 1, 0));
        double alpha = (.78 + .1 * sin((clock + pt) * .35)) * (c.f.data() > 0 ? 1 - ease(0, c.f.data(), t) : c.held > 0 ? 1 : ease(0, 3, t)) * ease(1.5, 3.5, away);
        if (alpha >= .012) ghostly(e, p, stanceModel(p), to, c.f.data() > 0 ? c.f.angle() : aimed.yaw(), alpha);
    }

    /** A ring at the feet and a small crystal over the head. Both grow with distance, or a far landing would be a dot. */
    private static void landingMark(CrimsonScene s, float pt) {
        Vec3 to = landingSpot(pt);
        if (to == null || steps.get(mc.player.getId()).f.data() > 0) return;
        double t = clock + pt, size = max(1, eye.distanceTo(to) / 26), k = ease(2, 4, eye.distanceTo(to));
        for (int i = 0; i < 2; i++)
            arc(s, to.add(0, .06, 0), UP, .62 * size, t * .05 + i * PI, 2.5, .055 * size, 0x8fdcff, k);
        shard(s, to.add(0, 2.1 + .32 * size + .05 * size * sin(t * .16), 0), PI / 2, t * .09, .2 * size, k, 0x6fcdff);
    }

    /** What is left of the body thins out where it stood, and the same streaks close into the body at the landing. */
    private static void transit(RenderLevelStageEvent e, Cue c, float pt) {
        var p = figureOf(c);
        if (p == null || !travels(c)) return;
        double t = c.age(pt);
        // A dodge out of a blast never showed the body leaving, so take it as it stands now.
        if (c.smear == null) c.smear = new Smear(p, pt);
        // The caster looks out from the landing and would only see the leftovers through their own back.
        if (!behindOwnEyes(p)) c.smear.draw(e, p, c.f.look(), left(t), 9 + (int) t);
        Phase in = arriving(t);
        // Other clients slide the body over for three ticks. The streaks wait at the landing.
        if (in.share > 0) new Smear(p, pt).draw(e, p, in.body || p == mc.player ? p.getPosition(pt) : c.f.pos(), in, 20 + (int) t);
    }

    private static boolean travels(Cue c) { return c.f.pos().distanceToSqr(c.f.look()) > .42; }

    /** How much of the body is streaks (0 to 1), how far they reach in blocks, and whether the solid body still stands between them. */
    record Phase(double share, double reach, boolean body) {}
    static Phase leaving(double u) {
        return u < .42 ? new Phase(.32 * ease(.1, .42, u), .1 + .5 * u, true) : new Phase(1 - .3 * ease(.42, 1.1, u), .5 + .75 * ease(.55, 1, u), false);
    }
    static Phase left(double t) { return new Phase(.7 * (1 - ease(0, 3.8, t)), 1.25 + .16 * t, false); }
    static Phase arriving(double t) {
        return t < 2.4 ? new Phase(.35 + .65 * ease(0, 1.8, t), 1.3 - .85 * ease(0, 2.2, t), false)
                : new Phase(.6 * (1 - ease(2.4, 5.5, t)), .45 * (1 - ease(2, 6, t)), true);
    }

    /** True while only streaks stand in for this body, so the game must not draw it. */
    public static boolean smeared(Entity entity) {
        int id = entity.getId();
        Cue c = steps.get(id);
        if (c != null && c.f.data() > 0 && c.fade < 0) return !leaving(c.age(lastPartial) / c.f.data()).body;
        for (int i = marks.size() - 1; i >= 0; i--) {
            c = marks.get(i);
            if (c.f.kind() == Kind.KI_TELEPORT && c.f.source() == id) return travels(c) && !arriving(c.age(lastPartial)).body;
        }
        return false;
    }

    /** The quads a player was just drawn with: skin, armour, cape and wand. Upright streaks take their colour from points on them. */
    private static final class Smear implements net.minecraft.client.renderer.MultiBufferSource {
        private final Map<RenderType, Sheet> sheets = new LinkedHashMap<>();
        private final double area;

        Smear(AbstractClientPlayer p, float pt) {
            var renderer = mc.getEntityRenderDispatcher().getRenderer(p);
            PoseStack pose = new PoseStack();
            Vec3 offset = renderer.getRenderOffset(p, pt);
            pose.translate(offset.x, offset.y, offset.z);
            renderer.render(p, net.minecraft.util.Mth.rotLerp(pt, p.yRotO, p.getYRot()), pt, pose, this, mc.getEntityRenderDispatcher().getPackedLightCoords(p, pt));
            // Glint, name tag and other overlays carry no colour of the body.
            sheets.keySet().removeIf(type -> type.format() != com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY
                    || type.mode() != com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
            double sum = 0;
            for (Sheet sheet : sheets.values()) sum = sheet.measure(sum);
            area = sum;
        }

        @Override public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(RenderType type) { return sheets.computeIfAbsent(type, k -> new Sheet()); }

        void draw(RenderLevelStageEvent e, AbstractClientPlayer p, Vec3 at, Phase phase, int beat) {
            if (area <= 0 || phase.share <= 0) return;
            boolean own = behindOwnEyes(p);
            Vec3 camera = e.getCamera().getPosition(), base = at.subtract(camera);
            var look = e.getCamera().getLookVector();
            double flat = max(1e-4, hypot(look.x, look.z)), sx = -look.z / flat, sz = look.x / flat;
            double thin = max(1, base.length() / 14);
            int count = (int) ((GodWandConfig.CLIENT.liteVfx ? 240 : 900) / thin * (own ? .5 : 1));
            var buffers = BODIES;
            var view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            try {
                view.set(e.getModelViewMatrix());
                RenderSystem.applyModelViewMatrix();
                double from = 0;
                for (var entry : sheets.entrySet()) {
                    Sheet sheet = entry.getValue();
                    if (sheet.quads() == 0) continue;
                    var out = buffers.getBuffer(entry.getKey());
                    for (int i = 0; i < count; i++) {
                        double pick = hash(i, 10 * beat + 1) * area;
                        if (pick < from || pick >= sheet.end || hash(i, 0) >= phase.share) continue;
                        int q = sheet.at(pick);
                        double a = hash(i, 10 * beat + 2), b = hash(i, 10 * beat + 3), r = hash(i, 10 * beat + 8);
                        double up = .05 + phase.reach * pow(hash(i, 10 * beat + 4), 1.6), down = .05 + phase.reach * pow(hash(i, 10 * beat + 5), 1.6);
                        double half = (.005 + .015 * pow(hash(i, 10 * beat + 6), 2)) * thin;
                        double x = base.x + sheet.mix(q, 0, a, b), z = base.z + sheet.mix(q, 2, a, b);
                        double y = base.y + sheet.mix(q, 1, a, b) + (phase.body ? 0 : (hash(i, 10 * beat + 7) - .5) * .7 * phase.reach);
                        double wx = sx, wz = sz;
                        if (own) {
                            // Around the caster's own eyes they pass at the edges of the view and leave the aim clear.
                            double turn = (i % 2 == 0 ? 1 : -1) * (.42 + .75 * a), reach = .8 + .6 * b, c = cos(turn), n = sin(turn);
                            x = reach * (look.x / flat * c + sx * n);
                            z = reach * (look.z / flat * c + sz * n);
                            y = (r - .5) * 1.5;
                            wx = -z / reach;
                            wz = x / reach;
                            half *= .32;
                        }
                        sheet.streak(out, q, a, b, x, y, z, wx * half, wz * half, up, down);
                    }
                    from = sheet.end;
                    buffers.endBatch(entry.getKey());
                }
            } finally {
                view.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        }
    }

    /** Vertices as the game wrote them: x y z, u v, normal. */
    private static final class Sheet implements com.mojang.blaze3d.vertex.VertexConsumer {
        private static final int STRIDE = 8;
        private float[] data = new float[64 * STRIDE];
        private int[] colour = new int[64], light = new int[64];
        private double[] sums = {};
        private int size;
        double end;

        int quads() { return sums.length; }
        double measure(double sum) {
            sums = new double[size / 4];
            for (int q = 0; q < sums.length; q++) {
                Vec3 o = corner(q, 0);
                sums[q] = sum += corner(q, 1).subtract(o).cross(corner(q, 3).subtract(o)).length();
            }
            return end = sum;
        }
        private Vec3 corner(int q, int i) { int k = (q * 4 + i) * STRIDE; return new Vec3(data[k], data[k + 1], data[k + 2]); }
        int at(double pick) {
            int i = Arrays.binarySearch(sums, pick);
            return min(sums.length - 1, i < 0 ? -i - 1 : i + 1);
        }
        double mix(int q, int field, double a, double b) {
            int k = q * 4 * STRIDE + field;
            return (1 - b) * ((1 - a) * data[k] + a * data[k + STRIDE]) + b * ((1 - a) * data[k + 3 * STRIDE] + a * data[k + 2 * STRIDE]);
        }
        /** Pointed at both ends, one texel for its whole length. */
        void streak(com.mojang.blaze3d.vertex.VertexConsumer out, int q, double a, double b, double x, double y, double z, double wx, double wz, double up, double down) {
            double[] ys = {up, up * .45, -down * .45, -down};
            for (int i = 0; i < 3; i++) {
                double top = i == 0 ? 0 : 1, low = i == 2 ? 0 : 1;
                put(out, q, a, b, x - wx * top, y + ys[i], z - wz * top);
                put(out, q, a, b, x - wx * low, y + ys[i + 1], z - wz * low);
                put(out, q, a, b, x + wx * low, y + ys[i + 1], z + wz * low);
                put(out, q, a, b, x + wx * top, y + ys[i], z + wz * top);
            }
        }
        private void put(com.mojang.blaze3d.vertex.VertexConsumer out, int q, double a, double b, double x, double y, double z) {
            int k = q * 4 * STRIDE;
            out.addVertex((float) x, (float) y, (float) z).setColor(colour[q * 4]).setUv((float) mix(q, 3, a, b), (float) mix(q, 4, a, b))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light[q * 4]).setNormal(data[k + 5], data[k + 6], data[k + 7]);
        }

        @Override public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) {
            if (size == colour.length) {
                data = Arrays.copyOf(data, data.length * 2);
                colour = Arrays.copyOf(colour, size * 2);
                light = Arrays.copyOf(light, size * 2);
            }
            int k = size++ * STRIDE;
            data[k] = x; data[k + 1] = y; data[k + 2] = z;
            colour[size - 1] = -1;
            return this;
        }
        private Sheet set(int field, float u, float v) { int k = (size - 1) * STRIDE + field; data[k] = u; data[k + 1] = v; return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) { colour[size - 1] = a << 24 | r << 16 | g << 8 | b; return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) { return set(3, u, v); }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) { return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) { light[size - 1] = u & 0xffff | v << 16; return this; }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) { data[size * STRIDE - 1] = z; return set(5, x, y); }
    }

    /** A stance the dodge has already left, kept in the world for a few ticks. */
    private record Echo(Vec3 at, org.joml.Matrix4f root, net.minecraft.client.model.geom.PartPose[] parts, double born) {}
    // The stance before the dodge, then the held one as the body unwinds. Never two at once: they piled up into a smudge.
    private static final double[] ECHO_AT = {0, 6.4};
    // One flat shade in the shape of the body, faint. The rim drawn round it is what the eye catches.
    private static final net.minecraft.resources.ResourceLocation LIGHT = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand", "textures/misc/white.png");

    static double ghost(double age) { return .5 * ease(0, .7, age) * (1 - ease(1.6, 5.4, age)); }

    private static void rememberStance(PlayerModel<?> m, AbstractClientPlayer p, Cue d, float pt) {
        double t = d.age(pt);
        int next = d.echoes.size();
        // Taken by the pose clock, so the second shade is left as he leaves the pose, not while he holds it.
        if (GodWandConfig.CLIENT.liteVfx || next >= ECHO_AT.length || d.beat(pt) < ECHO_AT[next]) return;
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
        var buffers = BODIES;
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
                        OverlayTexture.NO_OVERLAY, argb(RIM, .16 * alpha));
            }
            buffers.endBatch(layer);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static final int RIM = 0x05060c;

    /** A box of the body in the space around the lens. */
    record Slab(org.joml.Matrix4f pose, org.joml.Matrix4f back, float[] low, float[] high) {
        Slab(org.joml.Matrix4f pose, float[] low, float[] high) { this(pose, pose.invert(new org.joml.Matrix4f()), low, high); }

        /** The line from the lens through this point crosses the box, before or behind it. */
        boolean covers(org.joml.Vector3f at) {
            var from = back.transformPosition(new org.joml.Vector3f());
            var way = back.transformPosition(new org.joml.Vector3f(at)).sub(from);
            double near = 0, far = Double.MAX_VALUE;
            for (int k = 0; k < 3; k++) {
                double a = (low[k] - .012 - from.get(k)) / way.get(k), b = (high[k] + .012 - from.get(k)) / way.get(k);
                near = max(near, min(a, b));
                far = min(far, max(a, b));
            }
            return near < far;
        }
    }

    /** The outer contour of a body made of boxes, as short lines. Edges in front of or behind another box are left out. */
    static List<org.joml.Vector3f[]> contour(List<Slab> boxes) {
        var lines = new ArrayList<org.joml.Vector3f[]>();
        for (var box : boxes) {
            var lens = box.back.transformPosition(new org.joml.Vector3f());
            for (int axis = 0; axis < 3; axis++) for (int corner = 0; corner < 4; corner++) {
                int b = (axis + 1) % 3, c = (axis + 2) % 3;
                boolean top = (corner & 1) != 0, end = (corner & 2) != 0;
                // On the contour one of the two faces that meet here looks at the lens and the other does not.
                boolean first = top ? lens.get(b) > box.high[b] : lens.get(b) < box.low[b], second = end ? lens.get(c) > box.high[c] : lens.get(c) < box.low[c];
                if (first == second) continue;
                org.joml.Vector3f old = null;
                org.joml.Vector3f[] run = null;
                for (int i = 0; i <= 8; i++) {
                    var at = new org.joml.Vector3f();
                    at.setComponent(axis, box.low[axis] + (box.high[axis] - box.low[axis]) * i / 8f);
                    at.setComponent(b, top ? box.high[b] : box.low[b]);
                    at.setComponent(c, end ? box.high[c] : box.low[c]);
                    box.pose.transformPosition(at);
                    if (old != null) {
                        var middle = new org.joml.Vector3f(old).lerp(at, .5f);
                        // One line for as long as it stays in sight. Short ones overlapped and showed as beads.
                        if (boxes.stream().anyMatch(other -> other != box && other.covers(middle))) run = null;
                        else if (run == null) lines.add(run = new org.joml.Vector3f[]{old, at});
                        else run[1] = at;
                    }
                    old = at;
                }
            }
        }
        return lines;
    }

    private static void outlines(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof AbstractClientPlayer p) || p.isInvisibleTo(mc.player)
                || p == mc.player && mc.options.getCameraType().isFirstPerson() || dodges.get(p.getId()) != c) return;
        var m = echoModel(p);
        var bones = new net.minecraft.client.model.geom.ModelPart[]{m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
        float arm = p.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM ? 2 : 3;
        float[][] low = {{-4, -8, -4}, {-4, 0, -2}, {-arm, -2, -2}, {-1, -2, -2}, {-2, 0, -2}, {-2, 0, -2}};
        float[][] high = {{4, 0, 4}, {4, 12, 2}, {1, 10, 2}, {arm, 10, 2}, {2, 12, 2}, {2, 12, 2}};
        for (var a : low) for (int k = 0; k < 3; k++) a[k] /= 16;
        for (var a : high) for (int k = 0; k < 3; k++) a[k] /= 16;
        for (var echo : c.echoes) {
            double far = eye.distanceTo(echo.at.add(0, 1, 0)), alpha = .8 * ghost(c.age(pt) - echo.born) * ease(1.5, 2.8, far);
            if (alpha < .02) continue;
            var boxes = new ArrayList<Slab>();
            for (int i = 0; i < bones.length; i++) {
                bones[i].loadPose(echo.parts[i]);
                var pose = new PoseStack();
                pose.translate(echo.at.x - eye.x, echo.at.y - eye.y, echo.at.z - eye.z);
                pose.mulPose(echo.root);
                pose.scale(-.9375f, -.9375f, .9375f);
                pose.translate(0, -1.501, 0);
                bones[i].translateAndRotate(pose);
                boxes.add(new Slab(new org.joml.Matrix4f(pose.last().pose()), low[i], high[i]));
            }
            // As deep as the shade inside it, see echoes().
            double deeper = 1 + 1.05 / max(1.5, far), wide = .012 + .0055 * far;
            for (var line : contour(boxes)) {
                Vec3 a = eye.add(new Vec3(line[0]).scale(deeper)), b = eye.add(new Vec3(line[1]).scale(deeper)), over = b.subtract(a).normalize().scale(.5 * wide);
                ribbon(s, a.subtract(over), b.add(over), wide * 4, wide * 4, RIM, .4 * alpha, .4 * alpha);
                ribbon(s, a.subtract(over), b.add(over), wide, wide, RIM, alpha, alpha);
            }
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

    /** A round speck with its bloom. For the glow pass: blended, the blue halo turned to soot in front of the white column. */
    private static void mote(CrimsonScene s, Vec3 at, double size, double alpha) {
        alpha *= ease(.8, 2, at.distanceTo(eye));
        disc(s, at, size * 5.5, 0x2f86ff, .26 * alpha);
        disc(s, at, size * 2.6, 0x79c8ff, .5 * alpha);
        disc(s, at, size * 1.15, 0xf6fdff, alpha);
    }

    private static void cube(CrimsonScene s, Vec3 at, double spin, double size, double alpha, int tint) {
        chip(s, at, new Vec3(cos(spin), 0, sin(spin)), 0, size, 1, alpha * ease(.6, 1.6, at.distanceTo(eye)), 0xf2ffff, tone(tint, 1.25, .35), tone(tint, .8, .1));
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

    /** The awakening breaks a skin of light off the body, speck by speck. */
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
            mote(s, q, (.02 + .035 * seed * seed) * (1 - .5 * u), open * (1 - ease(.5, 1, u)));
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
                ribbon(s, at, at.add(0, 90 * grow, 0), r * .5, r * .1, 0xbfe0ff, .6 * k, 0);
            }
            case KI_LAND -> {
                double f = c.f.angle(), r = f > 0 ? c.f.width() : 1.5, u = t / (f > 0 ? 13 : 7);
                if (u < 1) {
                    double out = 1 - pow(1 - u, 3), k = (1 - u) * (1 - u);
                    for (int i = 0; i < 4; i++)
                        arc(s, at.add(0, .12 + .1 * i, 0), UP, r * (.35 + (1.25 + .12 * i) * out), i * 1.7, 1.9, (.16 + .3 * f) * (1 - .6 * u), 0x8fd4ff, .7 * k);
                    pool(s, at.add(0, .08, 0), r * (.5 + .5 * out), 0x3389ff, .5 * k * (.4 + .6 * f));
                }
                if (f <= 0 || GodWandConfig.CLIENT.liteVfx) return;
                pool(s, at.add(0, .1, 0), r * .75, 0xf4fdff, .9 * (1 - ease(0, 5, t)));
                ribbon(s, at, at.add(0, 5 + 9 * f, 0), .9 + f, .1, 0x9fdcff, .7 * (1 - ease(0, 6, t)), 0);
                for (int i = 0; i < 30; i++) {
                    double a = i * 2.39996, speed = .25 + .5 * hash(i, 95), rise = .3 + .55 * hash(i, 96), life = 9 + 9 * hash(i, 97);
                    if (t >= life) continue;
                    Vec3 way = new Vec3(cos(a) * speed, 0, sin(a) * speed);
                    spark(s, at.add(way.scale(2 + t)).add(0, .2 + rise * t - .035 * t * t, 0), way.add(0, rise - .07 * t, 0), .05 + .05 * f, 1 - t / life, 0x59b4ff);
                }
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
        // The power left in the hollow comes apart into blocks of light that climb out of it.
        for (int i = 0; i < (GodWandConfig.CLIENT.liteVfx ? 40 : 170) && t > 6 && t < 112; i++) {
            double life = 30 + 26 * hash(i, 31), lap = t / life + hash(i, 32), u = lap - floor(lap);
            int seed = i * 53 + (int) floor(lap) * 7;
            double angle = 2 * PI * hash(seed, 33), radius = c.f.width() * (.1 + .85 * sqrt(hash(seed, 34)));
            Vec3 at = c.f.look().add(cos(angle) * radius, -8 + (24 + 48 * hash(seed, 35)) * u, sin(angle) * radius);
            double alpha = ease(6, 18, t) * (1 - ease(96, 112, t)) * ease(0, .12, u) * (1 - ease(.55, 1, u)) * ease(4, 12, at.distanceTo(eye));
            cube(s, at, angle + 3 * u, (.12 + .5 * pow(hash(seed, 36), 3)) * (1 - .6 * u), alpha, 0x3f9dff);
        }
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
        // It swells upwards, not around its centre, so the caster keeps a clear view of the target below it.
        Vec3 from = c.f.pos().add(0, .25 * bombRadius(min(t, KiServer.BOMB_THROW)), 0), to = c.f.look();
        if (t < KiServer.BOMB_THROW) return from.add(0, .4 * sin(t * .08) * (1 - ease(KiServer.BOMB_THROW - 20, KiServer.BOMB_THROW, t))
                - 1.7 * ease(KiServer.BOMB_THROW - 22, KiServer.BOMB_THROW - 5, t) * (1 - ease(KiServer.BOMB_THROW - 5, KiServer.BOMB_THROW, t)), 0);
        if (t >= KiServer.BOMB_IMPACT) return to;
        double u = (t - KiServer.BOMB_THROW) / KiServer.BOMB_FLIGHT;
        // Accelerate out of the overhead hold. The apex delays the drop, keeping
        // the lower limb clear of the ground until the final approach.
        double travel = u * (.24 + u * (1.3 - .54 * u));
        // An early push, or the ball hangs there for half a second after the arms have finished.
        travel += 9 * u * u * pow(1 - u, 6);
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
        double r = bombRadius(t), motion = t + c.held(pt);
        if (!lit || !mine(c.f)) {
            disc(s, at, r * 1.7, 0x245aff, .24);
            for (int i = 0; i < 4; i++) {
                double a = i * 2.4 + motion * .016;
                Vec3 n = new Vec3(sin(a), cos(motion * .024 + i), cos(a)).normalize();
                arc(s, at, n, r * (1.02 + .04 * (i % 3)), a + motion * .09, 4.8, r * .033, 0x81dbff, .64);
                arc(s, at, n, r * 1.17, a - motion * .06, 2.6, r * .018, 0xffffff, .8);
            }
        }
        boolean lite = GodWandConfig.CLIENT.liteVfx;
        Vec3 base = c.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0);
        double cast = t - KiServer.BOMB_THROW;
        if (cast > 0) {
            if (lit && mine(c.f)) return;
            Vec3 path = c.f.look().subtract(c.f.pos()).normalize();
            for (int i = 0; i < 3; i++) {
                double u = (cast - i * 8) / 15;
                if (u < 0 || u >= 1) continue;
                Vec3 hub = bombAt(c, KiServer.BOMB_THROW + i * 8);
                ring(s,hub,path,r*(.96+.95*u),.16+.9*u,0x95ecff,.16*(1-u));
            }
            return;
        }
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
        offering(s, c, pt, at, r);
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
            double tail = .03 + .06 * pow(.5 + .5 * sin(index * 3.85), 2);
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
    static double waveOrbit(double held, double release, double back) {
        // Three quarters from the ball side, so both hands frame it. Then on round behind the shoulder to aim.
        double front = PI + (.82 - PI) * ease(0, 23, held);
        front += (AIM_ORBIT - front) * back;
        // A shot let go early still comes round to the shoulder, so every beam is steered from there.
        return front + (AIM_ORBIT - front) * waveTurn(release);
    }

    static double waveTurn(double release) { return .145 * ease(0, 4, release) + .855 * ease(0, 12, release); }

    /** Just off straight behind, so the head stays clear of the crosshair. */
    static final double AIM_ORBIT = PI - .38;
    /** How far the shot of the face has given way to the aiming view. The face keeps it until the charge is full. */
    static double aimBack(double held, double full) { return ease(0, 12, held - full); }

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

    /** Ease the lens off any block it brushes past, so a leaf or a loose block never fills the frame. */
    private static Vec3 roomy(Vec3 at, double room) {
        if (room < .01) return at;
        var box = new net.minecraft.world.phys.AABB(at, at).inflate(room);
        for (var shape : mc.level.getBlockCollisions(null, box)) for (var b : shape.toAabbs()) {
            Vec3 off = at.subtract(max(b.minX, min(b.maxX, at.x)), max(b.minY, min(b.maxY, at.y)), max(b.minZ, min(b.maxZ, at.z)));
            double gap = off.length();
            if (gap > 1e-4 && gap < room) at = at.add(off.scale(room / gap - 1));
        }
        return at;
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

    private static Vec3 waveLens(Player p, Vec3 eye, Vec3 desired, double reveal) {
        Vec3 offset = desired.subtract(eye);
        double lift = waveLift(boomRoom(p, eye, offset.scale(1.24)));
        if (lift == 0) return desired;
        Vec3 high = offset.add(0, min(1.65 + 2.55*reveal, offset.horizontalDistance()*.66)*lift, 0);
        return eye.add(high.scale(boomRoom(p, eye, high)));
    }

    record InstinctLens(double range, double height, double focus, double bank) {}

    // One continuous shot through the release, close-up and return to play.
    static InstinctLens instinctLens(double t, boolean rear) {
        double draw = ease(0,58,t), compress = ease(36,61,t);
        double burst = ease(62,96,t), calm = ease(98,150,t);
        double breathe = ease(136,168,t), pull = ease(162,207,t);
        double home = rear ? ease(166,220,t) : 0;
        double range = 3.56-1.47*draw-.22*compress+4.75*burst-5.36*calm-.17*breathe+2.91*pull;
        double height = 1.19+.2*draw-.56*compress-.23*burst+.82*calm+.11*breathe-.57*pull+.66*home;
        // Lift over the near shoulder and grass on the way back. The
        // endpoints have zero slope so control returns at vanilla eye height.
        if (rear) height += 1.42*exitArc(t);
        double focus = 1.08-.15*draw+1.95*burst-1.48*calm+.14*breathe-.46*pull+.54*home;
        return new InstinctLens(range,height,focus,-1.34*draw+2.43*burst-1.09*calm);
    }

    static final double FAR_LENS = 18;

    /** How far the lens has withdrawn to take in the whole column. The release throws it back, and from there it only ever comes closer. */
    static double farLens(double now) { return ease(63.5,74,now)*(1-ease(86,206,now)); }

    /** Way round the caster: starts on the left of the picture and only ever travels right, on past the face to the shoulder. */
    static double azimuth(double now, boolean rear) {
        return 1.17-.45*ease(-40,150,now)-ease(60,230,now)-(rear ? PI-.28 : 0)*ease(222,KiServer.CUTSCENE,now);
    }

    /** Anything at all beside the lens, grass included: at this distance one blade fills the frame. */
    private static boolean crowded(Vec3 lens) {
        for (var at : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(lens.subtract(1.5, 1.5, 1.5)),
                net.minecraft.core.BlockPos.containing(lens.add(1.5, 1.5, 1.5))))
            if (!mc.level.getBlockState(at).getShape(mc.level, at).isEmpty()) return true;
        return false;
    }

    // Settle the whole shot once, before it starts: which side, how high the far seat is, how far the way home clears the shoulder.
    // Left to right is the one wanted. The mirrored way round is only for a caster with a wall on that side.
    private static void planInstinctShot(Cue cue, Player p, Vec3 foot, Vec3 front, Vec3 right, boolean rear) {
        cue.orbitSide = 1;
        cue.farBack = 0;
        double best = -9;
        for (int side = 1; side >= -1; side -= 2) {
            double lift = 0, blocked = 0;
            if (rear) {
                blocked = exitBlocked(p, foot, front, right, side, 0);
                if (blocked > 0) {
                    double high = exitBlocked(p, foot, front, right, side, 1.24);
                    if (high < blocked) { blocked = high; lift = 1.24; }
                }
            }
            for (double up = 3.5; up < 19; up += 2.5) {
                double room = 1, score = 0;
                for (int now = 66; now <= 204 && room >= .4; now += 6) {
                    // Sight line from the shins, or a crest in the foreground hides the caster.
                    room = min(room, boomRoom(p, foot.add(0,.6,0), farSeat(front, right, side, rear, now, 1, up).subtract(0,.6,0)));
                }
                if (room < .4) room = 0;
                else for (int now = 66; now <= 204; now += 6)
                    if (crowded(foot.add(farSeat(front, right, side, rear, now, room, up)))) score -= .05;
                score += room - .012*up - .07*blocked - (side < 0 ? .45 : 0);
                if (score <= best) continue;
                best = score;
                cue.orbitSide = side;
                cue.exitLift = lift;
                cue.farBack = room;
                cue.farUp = up*room;
            }
        }
    }

    /** Lens relative to the caster's feet while the column stands. */
    private static Vec3 farSeat(Vec3 front, Vec3 right, int side, boolean rear, double now, double room, double up) {
        var frame = instinctLens(stage(now), rear);
        double angle = side * azimuth(now, rear), far = farLens(now) * room;
        return front.scale(cos(angle)).add(right.scale(sin(angle))).scale(frame.range + far*FAR_LENS).add(0, frame.height + far*up, 0);
    }

    /** Samples of the way home with something in the picture. Foliage has an outline but no collision shape. */
    private static int exitBlocked(Player p, Vec3 foot, Vec3 front, Vec3 right, int side, double lift) {
        int blocked = 0;
        for (int t=175;t<=214;t+=3) {
            var frame = instinctLens(t,true);
            double angle = side*azimuth(t+60,true);
            Vec3 end = foot.add(front.scale(frame.range*cos(angle))).add(right.scale(frame.range*sin(angle)))
                    .add(0,frame.height+lift*exitArc(t),0);
            if (mc.level.clip(new ClipContext(foot.add(0,frame.focus,0),end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p))
                    .getType()!=HitResult.Type.MISS) blocked++;
        }
        return blocked;
    }

    private static double exitArc(double t) {
        return ease(171,198,t)*(1-ease(198,220,t));
    }

    static final int GIVER_CUT = 84, GIVER_END = 128;

    /** How far this creature has raised its arms to the sphere above, 0 to 1. A pose only: the mob itself does nothing. */
    public static double giving(Entity e, float pt) {
        if (bombs.isEmpty() || world != mc.level || !KiServer.gives(e)) return 0;
        double most = 0;
        for (Cue c : bombs.values()) {
            double t = c.age(pt);
            if (t < 62 || t > KiServer.BOMB_THROW + 8 || c.f.pos().subtract(e.position()).horizontalDistance() > KiServer.GIVERS) continue;
            most = max(most, ease(62, 80, t) * (1 - ease(KiServer.BOMB_THROW - 4, KiServer.BOMB_THROW + 8, t)));
        }
        return most;
    }

    /** Degrees this creature still has to turn to face the sphere it gives to. */
    public static float turnToSphere(LivingEntity e, float pt) {
        Vec3 from = e.getPosition(pt), to = null;
        for (Cue c : bombs.values()) if (to == null || c.f.pos().distanceToSqr(from) < to.distanceToSqr(from)) to = c.f.pos();
        if (to == null) return 0;
        return net.minecraft.util.Mth.wrapDegrees((float) toDegrees(atan2(from.x - to.x, to.z - from.z)) - net.minecraft.util.Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
    }

    private static Vec3 giverLens(Entity e, Vec3 sphere, int side, double turn, float pt) {
        Vec3 way = sphere.subtract(e.getPosition(pt)).multiply(1, 0, 1);
        way = way.lengthSqr() < .01 ? new Vec3(1, 0, 0) : way.normalize();
        double a = side * turn, size = max(e.getBbHeight(), e.getBbWidth() * 1.35);
        return e.getPosition(pt).add(new Vec3(way.x * cos(a) - way.z * sin(a), 0, way.x * sin(a) + way.z * cos(a)).scale(1.35 + 1.25 * size))
                .add(0, .6 + .2 * size, 0);
    }

    /** One creature with open sky above it and room for the lens beside it, villagers first. */
    private static void chooseGiver(Cue c, Vec3 sphere) {
        c.giver = -1;
        var near = mc.level.getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(c.f.pos(), c.f.pos()).inflate(36, 60, 36), e -> KiServer.gives(e) && giving(e, 0) > 0);
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)
                + (e instanceof net.minecraft.world.entity.npc.AbstractVillager ? 0 : 400) + (e.isBaby() ? 400 : 0)));
        for (var e : near.subList(0, min(12, near.size()))) {
            Vec3 head = e.getEyePosition();
            if (!open(e, head, sphere.lerp(head, .3))) continue;
            for (int side : new int[]{1, -1}) if (dry(e, head, giverLens(e, sphere, side, .75, 1)) && dry(e, head, giverLens(e, sphere, side, 1.25, 1)) && dry(e, head, giverLens(e, sphere, side, 1.75, 1))) {
                c.giver = e.getId();
                c.giverSide = side;
                return;
            }
        }
    }

    private static boolean dry(Entity e, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, e)).getType() == HitResult.Type.MISS;
    }

    private static boolean open(Entity e, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
    }

    /** From its side, low, swinging round until the sphere stands over it. */
    private static CrimsonClient.View giverShot(Cue c, Vec3 sphere, double t, float pt) {
        if (t < GIVER_CUT || t >= GIVER_END) return null;
        if (c.giver == 0) chooseGiver(c, sphere);
        if (c.giver < 0 || !(mc.level.getEntity(c.giver) instanceof LivingEntity e) || !e.isAlive()) return null;
        double u = (t - GIVER_CUT) / (GIVER_END - GIVER_CUT);
        Vec3 head = e.getPosition(pt).add(0, e.getBbHeight() * .9, 0);
        Vec3 lens = roomy(clear(e, head, giverLens(e, sphere, c.giverSide, .75 + u, pt)), .3);
        Vec3 near = head.subtract(lens).normalize(), far = sphere.subtract(lens).normalize();
        return look(lens, lens.add(near.lerp(far, .06 + .24 * ease(.15, 1, u))), -2.5 * c.giverSide * (1 - u), true);
    }

    /** Soft lights leaving the raised hands of the creature in the shot, gathering speed towards the sphere. */
    private static void offering(CrimsonScene s, Cue c, float pt, Vec3 at, double r) {
        if (c.giver <= 0 || !(mc.level.getEntity(c.giver) instanceof LivingEntity e)) return;
        double t = c.age(pt), on = giving(e, pt) * ease(70, 82, t) * (1 - ease(GIVER_END + 4, GIVER_END + 24, t));
        if (on <= .01) return;
        Vec3 way = at.subtract(e.position()).multiply(1, 0, 1).normalize();
        Vec3 hands = e.getPosition(pt).add(way.scale(e.getBbWidth() * .75)).add(0, e.getBbHeight() * (e instanceof net.minecraft.world.entity.npc.AbstractVillager ? .95 : 1.3), 0);
        Vec3 sink = at.add(hands.subtract(at).normalize().scale(.95 * r));
        disc(s, hands, 1.15 + .1 * sin(t * .9), 0x2f9dff, .42 * on);
        disc(s, hands, .2, 0xe9fdff, .85 * on);
        for (int i = 0; i < 16; i++) {
            double lap = t / 34 + i / 16., u = lap - floor(lap), sway = 2.4 * i;
            Vec3 q = hands.lerp(sink, u * u).add(cos(sway + t * .1) * .5 * sin(PI * u), .5 * u, sin(sway + t * .1) * .5 * sin(PI * u));
            double shine = on * ease(0, .08, u) * (1 - ease(.8, 1, u)), size = .1 + .55 * u;
            disc(s, q, size * 2.4, 0x2b8dff, .4 * shine);
            disc(s, q, size * .8, 0xdffaff, .9 * shine);
        }
    }

    public static CrimsonClient.View camera(Entity entity, float pt, Vec3 vanilla, float yaw, float pitch, float roll) {
        if (mc.player != entity || mc.level == null || world != mc.level || !(entity instanceof Player p)) return null;
        var cfg = GodWandConfig.CLIENT;
        double shake = cfg.cameraShake;
        var ins = localInstinct();
        // The view opens up with the kick and settles as it runs out.
        double kicked = clock + pt - rushStart;
        double open = .11 * (windWas + (wind - windWas) * pt);
        if (soaring && kicked < 2 * RUSH) open += .14 * ease(0, 2.5, kicked) * (1 - ease(6, 2 * RUSH, kicked));
        if (open > .002) CrimsonClient.lens = 1 + open * min(1, shake);
        if (filmed(ins) && inCut(ins, pt)) {
            double now = ins.age(pt), t = stage(now);
            Vec3 foot = ins.f.pos(), fwd = face(ins), right = new Vec3(-fwd.z, 0, fwd.x);
            var lensPath = instinctLens(t, cfg.instinctCamera == 0);
            if (ins.farBack < 0) planInstinctShot(ins, p, foot, fwd, right, cfg.instinctCamera == 0);
            double yawOffset = azimuth(now, cfg.instinctCamera == 0)*ins.orbitSide, range = lensPath.range;
            double height = lensPath.height + ins.exitLift*exitArc(t), focus = lensPath.focus, bank = lensPath.bank*ins.orbitSide;
            double far = farLens(now);
            double impulse = ((.13 * ease(32, 55, now) + .9 * ease(60, 63, now)) * (1 - ease(64, 72, now))
                    + .8 * ease(SECOND_BURST - 2, SECOND_BURST + 1, now) * (1 - ease(SECOND_BURST + 2, SECOND_BURST + 18, now))) * shake;
            Vec3 dir = fwd.scale(cos(yawOffset)).add(right.scale(sin(yawOffset)));
            Vec3 lens = foot.add(dir.scale(range + far*FAR_LENS*ins.farBack)).add(right.scale(.025 * impulse * sin(now * 1.23)))
                    .add(0, height + far*ins.farUp + .036 * impulse * sin(now * 1.71), 0);
            // Shaken hard up to the release. From afar the column does the work, and a steady lens shows how large it is.
            double tremor = shake * rumble(now) * (1 - .68 * ease(63, 72, now));
            lens = lens.add(right.scale(.012 * range * tremor * jolt(now, 1))).add(0, .014 * range * tremor * jolt(now, 2), 0);
            Vec3 subject = foot.add(0, focus, 0);
            // Tilt up as it backs away, so the column climbs out of the frame above the caster.
            var view = look(clear(p, subject, lens), subject.add(0, .21*far*FAR_LENS*ins.farBack, 0), bank, true);
            return new CrimsonClient.View(view.pos(), (float) (view.yaw() + 1.1 * tremor * jolt(now, 3)),
                    (float) (view.pitch() + 1.3 * tremor * jolt(now, 4)), (float) (view.roll() + 1.5 * tremor * jolt(now, 5)), true);
        }
        var bomb = localBomb();
        if (filmed(bomb) && bomb.age(pt) < KiServer.BOMB_IMPACT + SPHERE_RECOVERY) {
            double t = bomb.age(pt);
            Vec3 foot = p.getPosition(pt), target = bomb.f.look();
            // From where he stood: he may be falling into his own crater, and a line from him would swing about.
            Vec3 toward = target.subtract(bomb.f.pos()).multiply(1, 0, 1);
            // How far the ball comes down on the caster himself.
            double near = 1 - ease(20, 45, toward.length());
            Vec3 fwd = toward.lengthSqr() < 9 ? Vec3.directionFromRotation(0, yaw) : toward.normalize(), right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 sphere = bombAt(bomb, t);
            var giver = giverShot(bomb, sphere, t, pt);
            if (giver != null) return giver;
            Vec3 chest = foot.add(0, 1.37, 0);
            double cast = t - KiServer.BOMB_THROW;
            double hit = t - KiServer.BOMB_IMPACT;
            double pull = ease(18, 75, t), turn = ease(18, 150, t);
            // Follow the same side of the throwing arm throughout the shot.
            double wind = ease(138, 184, t), swing = ease(-4, 4, cast);
            // From the front the forward whip is foreshortened away. Slide to the profile before the release.
            double angle = .24 + .63 * turn - .21 * wind + .56 * ease(-20, -1, cast)
                    // The lens whips round behind the thrower as the ball leaves, so it flies away over the shoulder.
                    + 1.7 * ease(1, 13, cast);
            Vec3 orbit = fwd.scale(cos(angle)).add(right.scale(sin(angle)));
            double close = 3.89 + .26 * swing + .6 * ease(2,11,cast);
            double wide = 3.6 + 18.5 * pull + 10.5 * ease(76, 130, t);
            double height = .54 + 1.3 * pull + 1.8 * ease(87, 137, t);
            Vec3 windup = foot.add(orbit.scale(wide + (close - wide) * wind))
                    .add(0, height + (.21 + .28 * swing - height) * wind - .35 * ease(1, 10, cast), 0);
            double lift = .26 * pull + .17 * ease(93, 135, t);
            Vec3 hands = chest.lerp(sphere, lift * (1 - wind)).add(0,
                    .46 * ease(3, 22, t) + .29 * wind - .76 * swing, 0);
            double launch = ease(15 - 13 * near, 30 - 13 * near, cast), flight = ease(14, 36, cast);
            double shock = ease(-1, 6, hit), rise = ease(6, 48, hit);
            double slam = shake * sin(max(0, cast + 1) * .97) * exp(-max(0, cast + 1)*.28);
            double tear = max(0, hit - 12);
            double kick = shake * (sin(max(0, hit)*1.14) * exp(-max(0, hit)*.19) + .5 * sin(tear*1.3) * exp(-tear*.21));
            Vec3 focus = sphere.lerp(target, .23 * ease(5, 15, cast) * (1 - flight))
                    .add(0, 4 * flight + 6 * shock - 15 * rise, 0);
            // Keep the side view anchored by the caster as the ball passes overhead.
            // Let the projectile cross the frame before tracking its descent.
            Vec3 bankView = bomb.f.pos().subtract(0, KiServer.BOMB_HEIGHT, 0)
                    .add(right.scale(20 + 22 * near)).add(fwd.scale(9)).add(0, 7.5 + 6 * near, 0);
            // Keep the far wall and floor inside the fog range. Widen the
            // initial blast view more than the slower survey of the crater.
            double wideHit = min(1.5,max(1,bomb.f.width()/39.));
            double survey = wideHit + (1. - wideHit)*rise*.63;
            Vec3 rimView = target.add(right.scale((43 - 14 * rise)*survey))
                    .add(fwd.scale((-53 + 10 * rise)*survey)).add(0, (27 + 37 * rise)*survey, 0);
            Vec3 lens = bankView.lerp(rimView, ease(-4, 13, hit));
            // Raise the sight line over the crater rim, then tilt down to show the excavation.
            Vec3 pivot = chest.lerp(sphere.add(0, 8 * flight, 0), launch);
            Vec3 at = roomy(clear(p, pivot, windup.lerp(lens, launch)), 1.7 * sin(PI * launch))
                    .add(right.scale(.42*kick)).add(0, .24*slam + 1.84*kick, 0);
            double bank = -3.6 * sin(PI * turn) + 3.4 * sin(PI * launch) + 4.2 * kick - 3.6 * slam;
            // Leave the hands at once, hold the thrower low in the frame, then track the ball alone.
            Vec3 aim = hands.lerp(chest.add(0, .8, 0).lerp(focus, .18 + .82 * launch), ease(3, 12, cast));
            double sight = ease(141, KiServer.BOMB_AIM, t) * (1 - ease(KiServer.BOMB_AIM, 184, t));
            if (sight > 0) {
                if (bomb.gathering()) {
                    // Straight up there is only the ball. Exactly straight down has no heading, and the picture spun.
                    float top = (float) (-90 + 65 * sight), low = (float) (90 - 2 * sight);
                    p.setXRot(max(top, min(low, p.getXRot())));
                    p.xRotO = max(top, min(low, p.xRotO));
                }
                Vec3 view = p.getViewVector(pt);
                Vec3 origin = p.getEyePosition(pt);
                // Never lower than level, and only partly up behind a downward look: all the way, the lens went into the ball
                // over his head, and not at all, he slid off the top of the picture.
                Vec3 level = Vec3.directionFromRotation(0, p.getViewYRot(pt));
                Vec3 boom = Vec3.directionFromRotation(.6f * max(0, p.getViewXRot(pt)), p.getViewYRot(pt)).scale(-5.4).add(level.cross(UP).scale(2.05)).add(0, .46, 0);
                // Backed against a slope the lens ended up in his hair. Aim through his own eyes instead, and stay there
                // for the whole throw: turning would flip between the two seats.
                if (mc.options.getCameraType().isFirstPerson() && boomRoom(p, origin, boom) < .5) bomb.ownEyes = true;
                Vec3 rear = bomb.ownEyes ? origin : clear(p, origin, origin.add(boom));
                // Sweep around the shoulder instead of crossing the caster on the way back.
                double sweep = sin(sight * PI);
                Vec3 outside = right.scale(3.1 * sweep);
                at = clear(p, origin, at.lerp(rear, sight).add(outside));
                // Along the view. Turned towards the ground it hits, the picture jumped with every ledge in between.
                Vec3 aimPoint = rear.add(view.scale(7));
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
            }
            // Stop drawing the caster before the lens enters the head: aiming, in a shaft, and
            // at fractional ticks immediately before the HUD comes back.
            if (mc.options.getCameraType().isFirstPerson() && at.distanceToSqr(p.getEyePosition(pt)) < 1.44)
                return new CrimsonClient.View(vanilla, yaw, pitch, roll, false);
            return look(at, aim, bank, true);
        }
        // Keep the aiming direction under player control during the shoulder shot.
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_FRONT) {
            Cue charge = charges.get(p.getId()), shot = beams.get(p.getId());
            if (charge != null || shot != null) {
                double t = shot != null ? shot.age(pt) : charge.age(pt);
                double weight = shot == null ? ease(0, 14, t) : waveHold(t, shot.f.data());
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
                if (shot == null) cast.back = aimBack(t, charge.f.data());
                double back = cast.back;
                if (cast.orbitSide == 0) {
                    cast.orbitSide = chooseShoulder(p,eye,side,dir);
                }
                double tight = 1-ease(1.35,2.55,vanilla.distanceTo(eye));
                double aim = max(back, waveTurn(release));
                double room = boomRoom(p, eye, side.scale(4 * sin(AIM_ORBIT) * cast.orbitSide).add(dir.scale(4 * cos(AIM_ORBIT))).add(0, .3, 0));
                cast.pinned += (1 - ease(.45, .95, room) - cast.pinned) * (aim == 0 ? 1 : 1 - exp(-.22 * max(0, t - cast.pinnedAt)));
                cast.pinnedAt = t;
                double beside = cast.pinned * aim;
                double arc = (waveOrbit(held, release, back) - 1.72*tight*(1-enter)*(1-aim) - 1.1*beside)*cast.orbitSide;
                double reveal = ease(0, 11, release);
                double close = enter * (1 - reveal) * (1 - back);
                double range = 4 - close * (1.03 + 1.05 * draw) + 1.8 * surge
                        + .71 * kick + .32 * surge * ease(14, 47, t) + .2 * recoil - 1.2 * beside * surge;
                Vec3 offset = eye.add(side.scale(range * sin(arc))).add(dir.scale(range * cos(arc)))
                        .add(0, -close * (.42 - .16 * draw) + .3 * back * (1 - surge) + 1.11 * surge, 0);
                Vec3 target = eye.add(side.scale(.22 * close)).add(dir.scale(.56 * reveal + 5.14 * surge))
                        .add(0, -(.51 - .14 * draw) * close - .33 * reveal * (1 - surge), 0);
                double blend = shot == null ? ease(0, 6, t) : 1 - ease(shot.f.data() + 8, shot.f.data() + WAVE_RETURN, t);
                Vec3 lens = vanilla.lerp(waveLens(p, eye, offset, reveal), blend);
                if (lens.distanceToSqr(eye) < 1.44)
                    return new CrimsonClient.View(eye, yaw, pitch, roll, false);
                CrimsonClient.View view = look(lens,
                        // Parallel to the shot while he aims, so the middle of the picture is where it goes. Measured from the
                        // lens itself, which a wall or the ground may have pushed away from the place it wanted.
                        eye.add(dir).lerp(target, blend).lerp(lens.add(dir.scale(5)), aim), -1.64 * kick, true);
                return new CrimsonClient.View(view.pos(), (float) (view.yaw() + dx),
                        (float) (view.pitch() + dy), (float) (view.roll() + bank), true);
            }
        }
        double over = mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK ? shoulder(p.getId(), pt) : 0;
        Vec3 rest = over == 0 ? vanilla : clear(p, p.getEyePosition(pt), vanilla.add(Vec3.directionFromRotation(0, yaw + 90).scale(1.35 * over)).add(0, .2 * over, 0));
        Cue step = localStep(pt);
        if (step != null && shake > 0) {
            double t = step.age(pt), pulse = (1 - ease(0, 9, t)) * min(1, shake);
            double kick = pulse * cos(t * .77);
            if (!mc.options.getCameraType().isFirstPerson()) {
                Vec3 travel = step.f.pos().subtract(step.f.look());
                // Pull away from the body on its own side: seen from the front, trailing the travel put the lens inside it.
                double lag = min(3.2, travel.length() * .45) * (1 - ease(0, 5, t)) * min(1, shake);
                Vec3 lens = clear(p, p.getEyePosition(pt), rest.add(rest.subtract(p.getEyePosition(pt)).normalize().scale(lag)));
                return new CrimsonClient.View(lens, yaw, pitch, roll, true);
            }
            // Catch up from just behind the eyes, then settle without changing the player's aim.
            Vec3 travel = step.f.pos().subtract(step.f.look());
            double lag = min(.72, travel.length()*.16) * (1 - ease(0, 4.6, t)) * min(1, shake);
            Vec3 lens = clear(p, vanilla, vanilla.subtract(travel.normalize().scale(lag)));
            return new CrimsonClient.View(lens, yaw, (float)(pitch+.56*kick), (float)(roll-2.35*kick), false);
        }
        // First-person option: tilt toward each dodge.
        var d = dodges.get(p.getId());
        if (d != null && cfg.instinctCamera == 1 && mc.options.getCameraType().isFirstPerson()) {
            double t = d.beat(pt), k = dodgeWeight(d.style, t) * shake;
            int type = d.style;
            Vec3 fwd = Vec3.directionFromRotation(0, yaw), right = new Vec3(-fwd.z, 0, fwd.x);
            double side = type == 1 ? -1 : type == 2 ? 1 : type == 4 ? 1 : 0;
            Vec3 pos = vanilla.add(right.scale(side * .35 * k)).add(fwd.scale(type == 0 || type == 5 ? -.3 * k : 0)).add(0, type == 3 ? -.45 * k : 0, 0);
            return new CrimsonClient.View(pos, yaw, (float) (pitch + (type == 0 ? -6 * k : 0)), (float) (roll + side * 14 * k + (type == 4 ? 10 * k : 0)), false);
        }
        double since = clock + pt - struckAt, thud = since > 20 ? 0 : shake * struck * exp(-.24 * since);
        double tip = min(1, shake) * (leanWas + (lean - leanWas) * pt);
        if (over == 0 && thud < .01 && abs(tip) < .02) return null;
        return new CrimsonClient.View(rest.add(0, -.16 * thud * cos(.9 * since), 0), yaw, (float) (pitch + 2.8 * thud * sin(1.4 * since)),
                (float) (roll + tip + 1.5 * thud * sin(1.1 * since + .6)), !mc.options.getCameraType().isFirstPerson());
    }

    // ---------------------------------------------------------------- poses

    public static boolean poweringUp(LivingEntity entity, float pt) {
        return inCut(instincts.get(entity.getId()), pt);
    }

    /** Rotation between upper arm and forearm, in radians. A rigid chestplate
     * keeps the original arm mesh so its sleeves cannot intersect a bent elbow. */
    public static float elbow(LivingEntity entity, float pt) {
        Cue cue = instincts.get(entity.getId());
        double step = stepPose(entity.getId(), pt);
        if (cue == null && step == 0 && !charges.containsKey(entity.getId()) && !beams.containsKey(entity.getId())) return 0;
        if (!entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()) return 0;
        var charge = charges.get(entity.getId());
        if (charge != null) return (float) (ease(0, 7, charge.age(pt)) * (.84 + .21 * ease(0, charge.f.data(), charge.age(pt))));
        var beam = beams.get(entity.getId());
        if (beam != null) return (float) ((.84 + .21 * ease(0,1,beam.f.angle())) * (1 - ease(0, 2.5, beam.age(pt))));
        var slip = dodges.get(entity.getId());
        if (slip == null && gliding(entity, pt) > .02f) return 1.1f * gliding(entity, pt);
        if (slip != null) {
            double age = slip.beat(pt);
            double bend = dodgeWeight(slip.style,age-.36);
            if (slip.previousDodge != null && age < CHAIN) {
                var prior = slip.previousDodge;
                double last = dodgeWeight(prior.style,prior.beat(pt)-.36);
                bend = last+(bend-last)*ease(0,CHAIN,age);
            }
            return (float)(bend*.86);
        }
        // The arm straightens inside the flash of arrival, so the light has the same shape as the sleeve.
        if (!inCut(cue, pt)) return steps.containsKey(entity.getId()) ? (float) (1.05 * step) : 0;
        double t = stage(cue.age(pt));
        double coil = ease(5, 34, t) * (1 - ease(59, 65, t));
        double drive = ease(60, 68, t) * (1 - ease(106, 136, t));
        return (float) ((1.18 + .33 * ease(41, 56, t)) * coil + 1.07 * drive);
    }

    /** The one arm that bends, 1 right and 2 left, or 0 for both. The step keeps the wand arm straight. */
    public static int bentArm(LivingEntity entity, float pt) {
        int id = entity.getId();
        if (dodges.containsKey(id) || charges.containsKey(id) || beams.containsKey(id) || inCut(instincts.get(id), pt) || stepPose(id, pt) == 0 && gliding(entity, pt) <= .02f) return 0;
        return entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 2 : 1;
    }

    /** How far a caster has gone over from hovering to flying flat. Block Wings keep their own pose. */
    public static float gliding(LivingEntity entity, float pt) {
        return !instincts.containsKey(entity.getId()) || BlockDominionRenderer.isEntityWingFlying(entity.getId()) ? 0
                : BlockDominionPose.glideWeight(entity.getId(), pt);
    }

    /** In the air on Silver Sense, hovering or flat. */
    public static boolean flying(LivingEntity entity, float pt) {
        int id = entity.getId();
        return instincts.containsKey(id) && !BlockDominionRenderer.isEntityWingFlying(id)
                && max(BlockDominionPose.glideWeight(id, pt), BlockDominionPose.hoverWeight(id, pt)) > .02f;
    }

    /** One fist leads, the other rides at the hip, one leg trails high. The body itself is laid flat by {@link BlockDominionPose}. */
    private static void flyPose(PlayerModel<?> m, LivingEntity entity, float k, float pt) {
        boolean right = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        float side = right ? 1 : -1, t = entity.tickCount + pt;
        float sway = (float) (.05 * sin(t * .16)), flutter = (float) (.022 * sin(t * .83));
        var lead = right ? m.rightArm : m.leftArm;
        var rear = right ? m.leftArm : m.rightArm;
        var straight = right ? m.rightLeg : m.leftLeg;
        var high = right ? m.leftLeg : m.rightLeg;
        straight.xRot += (.06f + flutter - straight.xRot) * k;
        straight.zRot += (.04f * side - straight.zRot) * k;
        high.xRot += (.46f + sway - high.xRot) * k;
        high.zRot += (-.09f * side - high.zRot) * k;
        m.body.yRot += (.2f * side - m.body.yRot) * k;
        m.body.zRot += (.07f * side - m.body.zRot) * k;
        anchorTorso(m, k);
        lead.xRot += (-2.98f + .5f * sway - lead.xRot) * k;
        lead.yRot *= 1 - k;
        lead.zRot += (-.03f * side - lead.zRot) * k;
        lead.y -= 1.7f * k;
        rear.xRot += (.34f - sway - rear.xRot) * k;
        rear.yRot *= 1 - k;
        rear.zRot += (-.3f * side - rear.zRot) * k;
        // Nose down he folds up: both legs together, the free arm flat along the body.
        float dive = k * (float) ease(108, 140, BlockDominionPose.bodyPitchDegrees(entity.getId(), pt));
        high.xRot += (.12f - high.xRot) * dive;
        rear.xRot += (.1f - rear.xRot) * dive;
        rear.zRot += (-.1f * side - rear.zRot) * dive;
    }

    private static final java.util.Set<PlayerModel<?>> tilted = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    // Vanilla never clears these. A lean cut short stayed for good, and the ready stance added to it on every frame.
    static void straighten(PlayerModel<?> m) {
        m.head.zRot = m.body.zRot = 0;
        m.head.x = m.head.z = m.body.x = m.body.z = 0;
    }

    public static void pose(PlayerModel<?> m, LivingEntity entity, float pt) {
        int id = entity.getId();
        if (tilted.remove(m)) straighten(m);
        if (net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(entity)) return;
        if (instincts.containsKey(id) || dodges.containsKey(id) || charges.containsKey(id) || beams.containsKey(id)
                || bombs.containsKey(id) || steps.containsKey(id) || arrival(id, pt) != null) tilted.add(m);
        posed: {
            var dodge = dodges.get(id);
            if (dodge != null && dodge.beat(pt) < 12) {
                blendDodgePose(m, dodge, pt);
                double beat = dodge.beat(pt), alive = living(dodge.style, beat), time = dodge.age(pt);
                // setupAnim or straighten() reset all of these each frame.
                m.body.zRot += (float) (.026 * sin(time * .55) * alive);
                m.rightArm.zRot += (float) (.035 * sin(time * .55 - .9) * alive);
                m.leftArm.zRot -= (float) (.035 * sin(time * .55 - 1.6) * alive);
                anchorTorso(m, 1-ease(9.5,12,beat));
                if (entity instanceof Player p) m.head.yRot += (float)toRadians(hipCorrection(p,dodge,pt));
                if (entity instanceof AbstractClientPlayer p) {
                    rememberStance(m, p, dodge, pt);
                    dodge.crown = crown(m, p, pt);
                    if (dodge.thrown == null && dodge.age(pt) >= RECOIL) {
                        Vec3 way = dodge.crown.subtract(dodge.previousDodge == null ? Vec3.ZERO : dodge.previousDodge.crown);
                        if (way.lengthSqr() > .01) dodge.thrown = way.normalize();
                    }
                }
                break posed;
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
                double live = t + bomb.held(pt);
                float strain = (float) (.039 * sin(.19*live) + .022 * sin(.44*live)) * (1 - slam);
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
                float rightStep = m.rightLeg.xRot, leftStep = m.leftLeg.xRot;
                float weight = (float) (beam == null ? ease(0, 7, t) : waveHold(t, beam.f.data()));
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
                // On the move the legs walk under the braced torso. A slow walk swings them little, so it is widened.
                float walk = entity.isNoGravity() ? 0 : (float) ease(.03, .2, entity.walkAnimation.speed(pt)), wide = 1 + .5f * weight;
                m.rightLeg.xRot += (rightStep * wide - m.rightLeg.xRot) * walk;
                m.leftLeg.xRot += (leftStep * wide - m.leftLeg.xRot) * walk;
                m.rightLeg.zRot *= 1 - .7f * walk;
                m.leftLeg.zRot *= 1 - .7f * walk;
                m.rightLeg.yRot *= 1 - .7f * walk;
                m.leftLeg.yRot *= 1 - .7f * walk;
                break posed;
            }
            var ins = instincts.get(id);
            if (!inCut(ins, pt)) {
                float glide = gliding(entity, pt);
                if (glide > .02f) {
                    if (entity instanceof Player p && behindOwnEyes(p)) return;
                    flyPose(m, entity, glide, pt);
                    break posed;
                }
                float k = (float) stepPose(id, pt);
                if (k <= 0 || behindOwnEyes(entity instanceof Player p ? p : null)) return;
                fingers(m, entity, k, elbow(entity, pt) > 0);
                m.head.xRot += .13f * k;
                // The knees give only while standing. A walking caster keeps the walk.
                float still = k * (1 - min(1, entity.walkAnimation.speed(pt) * 2.5f));
                float side = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
                m.leftLeg.xRot += (-.34f * side - m.leftLeg.xRot) * still;
                m.rightLeg.xRot += (.34f * side - m.rightLeg.xRot) * still;
                m.leftLeg.y = m.rightLeg.y = m.leftLeg.y + .69f * still;
                m.body.xRot += .1f * still;
                m.body.yRot += .2f * side * still;
                anchorTorso(m, still);
                break posed;
            }
            double now = ins.age(pt), t = stage(now);
            float stance = (float) (ease(0, 13, t) * (1 - ease(185, 217, t)));
            float brace = (float) (ease(3, 33, t) * (1 - ease(59, 65, t)));
            float release = (float) (ease(59, 66, t) * (1 - ease(110, 137, t)));
            float bow = (float) (ease(110, 130, t) * (1 - ease(140, 167, t)));
            float tension = (float) ((.05 * sin(now * 2.41) + .034 * sin(now * 3.7)) * min(1.6, rumble(now)));
            float heave = (float) (sin((now - 65) * .24) * release * (1-ease(67,115,t)));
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
        }
        // All Ki poses must carry the outer skin layers with their parent parts.
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    /** How far the air lifts the cloak off a back these poses bend, or -1 while they leave the back alone. */
    public static float cape(LivingEntity entity, float pt) {
        int id = entity.getId();
        Cue ins = instincts.get(id), slip = dodges.get(id), charge = charges.get(id), beam = beams.get(id), bomb = bombs.get(id);
        if (inCut(ins, pt)) {
            double t = ins.age(pt);
            return (float) (min(1.5, rumble(t)) * (.42 + .13 * sin(t * .83) + .07 * sin(t * 2.1)));
        }
        if (slip != null && slip.beat(pt) < 12) return (float) (.6 * sin(PI * slip.beat(pt) / 12));
        if (beam != null) return (float) (waveHold(beam.age(pt), beam.f.data()) * (.5 + .1 * sin(beam.age(pt) * 1.3)));
        if (charge != null) return (float) (min(1, charge.age(pt) / charge.f.data()) * (.2 + .06 * sin(charge.age(pt) * .9)));
        return bomb != null && bomb.age(pt) < KiServer.BOMB_THROW + 34 || stepPose(id, pt) > 0 ? 0
                : gliding(entity, pt) > .02f ? gliding(entity, pt) * (float) (.11 + .05 * sin((entity.tickCount + pt) * .9)) : -1;
    }

    /** Centre of the head in the world, less the same point of a player standing still. */
    private static Vec3 crown(PlayerModel<?> m, AbstractClientPlayer p, float pt) {
        var stack = new PoseStack();
        rotate(stack, Axis.YP.rotationDegrees(180 - net.minecraft.util.Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)));
        flip(p, stack, pt);
        Vec3 up = torsoOffset(0, -4, m.head.xRot, m.head.yRot, m.head.zRot);
        var at = stack.last().pose().transformPosition(new org.joml.Vector3f((float) -(m.head.x + up.x) / 16,
                1.501f - (float) (m.head.y + up.y) / 16, (float) (m.head.z + up.z) / 16).mul(.9375f));
        return new Vec3(at.x, at.y - CROWN, at.z);
    }
    private static final double CROWN = .9375 * 1.751;

    private static void rotate(PoseStack stack, org.joml.Quaternionf rotation) {
        stack.mulPose(rotation);
    }

    // Preserve the follow-through of the previous dodge during a barrage.
    // Blend against the actual walk pose so the last frame never snaps to idle.
    private static void blendDodgePose(PlayerModel<?> m, Cue cue, float pt) {
        double t = cue.beat(pt);
        boolean chain = cue.previousDodge != null && t < CHAIN;
        if (!chain && t >= 2 && t < 9.5) {
            dodgePose(m, cue.style, cue.side, t);
            return;
        }
        var parts = new net.minecraft.client.model.geom.ModelPart[]{m.head,m.body,m.rightArm,m.leftArm,m.rightLeg,m.leftLeg};
        var saved = new net.minecraft.client.model.geom.PartPose[parts.length];
        for (int i=0; i<parts.length; i++) saved[i] = parts[i].storePose();
        if (chain) {
            dodgePose(m, cue.previousDodge.style, cue.previousDodge.side, cue.previousDodge.beat(pt));
            for (int i=0; i<parts.length; i++) {
                var old = parts[i].storePose();
                parts[i].loadPose(saved[i]);
                saved[i] = old;
            }
        }
        dodgePose(m, cue.style, cue.side, t);
        float u = (float)(chain ? 1-ease(0, CHAIN, t) : t < 2 ? 1-ease(0, 2, t) : ease(9.5, 12, t));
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
        return cue != null && cue.beat(pt)<12 || stepPose(entity.getId(), pt) > 0;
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

    /** Coming back up, the torso swings past the middle and settles from the far side. Straight back looked like a rewind. */
    static double carry(double t) { return 1 - 1.55 * ease(4.4, 9.2, t); }

    /** Side the torso hangs towards while it weaves under a strike: 1 at the start, -1 at the end. */
    private static double weave(double t) { return cos(PI * ease(1.6, 8.2, t)); }

    // Written for a lean to the caster's left. side = -1 swaps the limbs and every sideways angle.
    private static void dodgePose(PlayerModel<?> m, int type, double side, double t) {
        // Feet first, then the torso, then the arms, both into the dodge and out of it.
        float k = (float) dodgeWeight(type, t), trail = (float) dodgeWeight(type, t - .95), step = (float) dodgeWeight(type, t + .7), s = (float) side;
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
        float sway = s * (float) carry(t);
        h.xRot *= 1 - .6f * k;
        switch (type) {
            case 0 -> {
                bone(b, -1.02f*k, .24f*sway*k, .2f*sway*k);
                h.xRot -= .34f*k;
                h.zRot = .12f*sway*k;
                bone(upper, .62f*trail, 0, .72f*s*trail);
                bone(lower, .18f*trail, 0, -.98f*s*trail);
                bone(far, -.72f*step, 0, .24f*s*step);
                bone(near, .1f*step, 0, -.3f*s*step);
                far.z = near.z = -3.2f*step;
            }
            case 3 -> {
                bone(b, 1.42f*k, .3f*sway*k, -.26f*sway*k);
                h.zRot = -.1f*sway*k;
                bone(upper, -.32f*trail, 0, .5f*s*trail);
                bone(lower, 1.25f*k, 0, -.62f*s*k);
                bone(far, .5f*step, 0, .7f*s*step);
                bone(near, -.62f*step, 0, -.62f*s*step);
                far.z = near.z = 4.4f*step;
            }
            case 4 -> {
                bone(b, -.3f*k, .2f*sway*k, .16f*sway*k);
                h.zRot = .08f*sway*k;
                bone(upper, .85f*trail, 0, .32f*s*trail);
                bone(lower, -.55f*k, 0, -.2f*s*k);
                bone(far, .46f*step, 0, .2f*s*step);
                bone(near, -.5f*step, 0, -.24f*s*step);
            }
            case 6 -> {
                float w = (float) weave(t), late = (float) weave(t - 1);
                bone(b, 1.02f*k, -.4f*s*w*k, .78f*s*w*k);
                h.zRot = .3f*s*w*k;
                bone(upper, (.2f + .5f*max(late, 0))*trail, 0, (.3f + .6f*max(late, 0))*s*trail);
                bone(lower, (.2f + .5f*max(-late, 0))*trail, 0, -(.3f + .6f*max(-late, 0))*s*trail);
                bone(far, .3f*step, 0, .62f*s*step);
                bone(near, -.36f*step, 0, -.62f*s*step);
                far.z = near.z = 2.6f*step;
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
                bone(b, .3f*k, -.42f*sway*k, .72f*sway*k);
                h.zRot = .26f*sway*k;
                bone(upper, .5f*trail, 0, .95f*s*trail);
                bone(lower, .75f*k, 0, -.28f*s*k);
                bone(near, -.34f*step, 0, -.36f*s*step);
                bone(far, .22f*step, 0, .62f*s*step);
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

    public static void flip(AbstractClientPlayer p, PoseStack stack, float pt) {
        var d = dodges.get(p.getId());
        if (d == null) return;
        double t = d.beat(pt);
        int type = d.style;
        double blend = d.previousDodge == null ? 1 : ease(0,CHAIN,t);
        double k = dodgeWeight(type, t) * blend;
        double pitch = type == 0 ? 3*k : 0;
        double roll = dodgeBank(d,t)*k;
        if (blend < 1) {
            int previous = d.previousDodge.style;
            double left = (1-blend)*dodgeWeight(previous,d.previousDodge.beat(pt));
            if (previous == 0) pitch += 3*left;
            roll += dodgeBank(d.previousDodge,d.previousDodge.beat(pt))*left;
        }
        rotate(stack, Axis.YP.rotationDegrees((float)hipCorrection(p,d,pt)));
        rotate(stack, Axis.ZP.rotationDegrees((float)roll));
        rotate(stack, Axis.YP.rotation((float)turnWithFollowThrough(d,pt)));
        rotate(stack, Axis.XP.rotationDegrees((float)pitch));
    }

    private static double dodgeBank(Cue d, double t) {
        return switch (d.style) {
            case 1 -> 9*carry(t);
            case 2 -> -9*carry(t);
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
        Cue aiming = charges.get(mc.player.getId()), shot = beams.get(mc.player.getId());
        double sure = mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK ? 0
                : shot != null ? max(shot.back, waveTurn(shot.age(pt))) * waveHold(shot.age(pt), shot.f.data())
                : aiming != null ? aimBack(aiming.age(pt), aiming.f.data()) : 0;
        if (sure > .02) {
            int x = g.guiWidth() / 2, y = g.guiHeight() / 2, tint = argb(0x95ffff, sure);
            for (int i : new int[]{-1, 1}) {
                g.fill(x + (i < 0 ? -8 : 5), y, x + (i < 0 ? -4 : 9), y + 1, tint);
                g.fill(x, y + (i < 0 ? -8 : 5), x + 1, y + (i < 0 ? -4 : 9), tint);
            }
            g.fill(x, y, x + 1, y + 1, tint);
        }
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
