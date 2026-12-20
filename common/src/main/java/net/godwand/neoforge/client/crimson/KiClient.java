package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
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
    private static Object world;

    static final class Cue {
        final Fx f;
        final int start;
        int fade = -1;
        Vec3[] sources;
        long seed;
        Cue(Fx f) { this.f = f; start = clock - f.age(); seed = f.source() * 31L + f.pos().hashCode(); }
        double age(float pt) { return clock - start + pt; }
    }
    private static final Map<Integer, Cue> charges = new HashMap<>(), beams = new HashMap<>(), instincts = new HashMap<>(),
            bombs = new HashMap<>(), dodges = new HashMap<>();
    private static final List<Cue> marks = new ArrayList<>();
    private static CameraType savedCamera;

    private KiClient() {}

    // ---------------------------------------------------------------- state

    static void reset() {
        charges.clear(); beams.clear(); instincts.clear(); bombs.clear(); dodges.clear(); marks.clear();
        world = mc == null ? null : mc.level;
        restoreCamera();
    }
    private static boolean mine(Fx f) { return mc.player != null && f.source() == mc.player.getId(); }

    public static void receive(Fx f) {
        if (world != mc.level) reset();
        if (mc.level == null || mc.player == null) return;
        int id = f.source();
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
                charges.remove(id); beams.put(id, c);
                sound(f.pos(), SoundEvents.BEACON_ACTIVATE, 1.2f, .6f);
                sound(f.pos(), SoundEvents.DRAGON_FIREBALL_EXPLODE, .5f, 1.8f);
            }
            case KI_TELEPORT -> { marks.add(c); sound(f.pos(), SoundEvents.ILLUSIONER_MIRROR_MOVE, .9f, 1.5f); }
            case KI_INSTINCT -> { instincts.put(id, c); sound(f.pos(), SoundEvents.BEACON_ACTIVATE, 1f, .5f); }
            case KI_END -> { var i = instincts.get(id); if (i != null && i.fade < 0) i.fade = clock; }
            case KI_DODGE -> { dodges.put(id, c); marks.add(c); sound(f.pos(), SoundEvents.PLAYER_ATTACK_SWEEP, .6f, 1.9f); }
            case KI_BOMB -> { c.sources = gather(f.pos()); bombs.put(id, c); sound(f.pos(), SoundEvents.BEACON_AMBIENT, 1.4f, .5f); }
            case KI_BOMB_HIT -> {
                marks.add(c);
                sound(f.pos(), SoundEvents.DRAGON_FIREBALL_EXPLODE, 3f, .5f);
                sound(f.pos(), SoundEvents.LIGHTNING_BOLT_THUNDER, 3f, .7f);
            }
            default -> {}
        }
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
        return !charges.isEmpty() || !beams.isEmpty() || !instincts.isEmpty() || !bombs.isEmpty() || !marks.isEmpty();
    }

    static boolean castingWave() {
        return mc.player != null && world == mc.level
                && (charges.containsKey(mc.player.getId()) || beams.containsKey(mc.player.getId()));
    }

    static double wavePose(float pt) {
        var charge = charges.get(mc.player.getId());
        if (charge != null) return ease(0, 9, charge.age(pt));
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : 1 - ease(shot.f.data() - 3, shot.f.data() + 5, shot.age(pt));
    }

    static double thrust(float pt) {
        var shot = beams.get(mc.player.getId());
        return shot == null ? 0 : ease(0, 4, shot.age(pt)) * wavePose(pt);
    }

    private static Cue localInstinct() { return mc.player == null ? null : instincts.get(mc.player.getId()); }
    private static Cue localBomb() { return mc.player == null ? null : bombs.get(mc.player.getId()); }
    private static boolean inCut(Cue c, float pt) { return c != null && c.age(pt) < KiServer.CUTSCENE; }
    /** Instinct state (after the cutscene) and its fade, 1 = full aura. */
    private static double aura(Cue c, float pt) {
        double t = c.age(pt);
        if (t < KiServer.CUTSCENE - 24) return 0;
        double on = CrimsonSlash.ease(KiServer.CUTSCENE - 24, KiServer.CUTSCENE - 10, t);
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
        return inCut(localInstinct(), 0) || b != null && b.age(0) < KiServer.BOMB_THROW;
    }
    public static boolean cutscene() {
        if (!GodWandConfig.CLIENT.kiCutscene) return false;
        var b = localBomb();
        return inCut(localInstinct(), 0) || b != null && b.age(0) < KiServer.BOMB_IMPACT + 34;
    }

    public static void tick() {
        if (world != mc.level) reset();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        clock++;
        charges.values().removeIf(c -> c.age(0) > 20 * 30 || gone(c));
        beams.values().removeIf(c -> c.age(0) > c.f.data() + 6 || gone(c));
        instincts.values().removeIf(c -> !alive(c) || gone(c));
        bombs.values().removeIf(c -> c.age(0) > KiServer.BOMB_IMPACT + 40);
        dodges.values().removeIf(c -> c.age(0) > 12);
        marks.removeIf(c -> c.age(0) > (c.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB_HIT ? 60 : 16));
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
            double a = aura(c, 0);
            if (a > .2 && rand.nextFloat() < .12 * a)
                mc.level.addParticle(ParticleTypes.END_ROD, p.getX() + rand.nextGaussian() * .35, p.getY() + rand.nextDouble() * 2, p.getZ() + rand.nextGaussian() * .35, 0, .05, 0);
            double t = c.age(0);
            if (t > 60 && t < 118 && rand.nextFloat() < .7)
                mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.getX() + rand.nextGaussian(), p.getY() + rand.nextDouble() * 2.4, p.getZ() + rand.nextGaussian(), rand.nextGaussian() * .3, .2, rand.nextGaussian() * .3);
            if ((int) t == 2) sound(p.position(), SoundEvents.DRAGON_FIREBALL_EXPLODE, .8f, .6f);
            if ((int) t == 44) sound(p.position(), SoundEvents.BEACON_POWER_SELECT, 1.2f, .5f);
            if ((int) t == 118) sound(p.position(), SoundEvents.LIGHTNING_BOLT_THUNDER, .9f, 1.6f);
            if ((int) t == 160) sound(p.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5f, 1.4f);
            if ((int) t == 200) sound(p.position(), SoundEvents.BEACON_ACTIVATE, 1.2f, 1.3f);
        }
        for (var c : bombs.values()) {
            double t = c.age(0);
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
        Vec3 u = axis.cross(abs(axis.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 v = axis.cross(u).normalize();
        Vec3 prev = null;
        double last = 0;
        for (int i = 0; i <= 24; i++) {
            double f = i / 24., a = angle + sweep * f;
            Vec3 next = center.add(u.scale(radius * cos(a))).add(v.scale(radius * sin(a)));
            double w = width * sin(PI * f);
            if (prev != null) ribbon(s, prev, next, last, w, color, strength, strength);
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

    /** Set by the level pass of this frame; the HUD reads it (no portable timer API across 1.20.1–26.x). */
    private static float lastPartial;

    /** Optional world-depth lighting supplied by the loader. */
    public interface LightPass {
        boolean draw(RenderLevelStageEvent e, Vec3 actor, double age, double aura,
                     Vec3 center, double radius, double time, int kind, Vec3 axis, double motion);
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
        Cue dodge = dodges.get(id);
        if (dodge != null) {
            double u = dodge.age(pt) / 9.;
            if (u >= 0 && u < 1) {
                motion = sin(PI * u);
                int type = dodge.f.data();
                axis = new Vec3(type == 1 ? -1 : type == 2 ? 1 : .4, type == 3 ? -1 : .25, 0);
            }
        }
        for (Cue mark : marks) {
            if (mine(mark.f) && mark.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_TELEPORT && mark.age(pt) < 8) {
                motion = -1 + ease(0, 8, mark.age(pt));
            }
        }
        if (bomb != null && bomb.age(pt) < KiServer.BOMB_IMPACT + 34) {
            time = bomb.age(pt);
            center = bombAt(bomb, time);
            radius = bombRadius(time);
            kind = time < KiServer.BOMB_IMPACT ? 1 : 2;
        } else if (shot != null || charge != null) {
            time = shot != null ? shot.age(pt) : charge.age(pt);
            kind = shot != null ? 3 : 4;
            if (shot != null) {
                Vec3 dir = mc.player.getViewVector(pt);
                Vec3 muzzle = muzzle(mc.player, pt);
                Vec3 end = beamEnd(mc.player, muzzle, dir, shot.f.end() == 1 ? 240 : 160);
                center = first ? nearMuzzle(mc.player, pt) : muzzle;
                axis = center.vectorTo(end).scale(ease(0, 2.5, time));
                radius = shot.f.width() * ease(0, 3, time) * (1 - ease(shot.f.data() - 6, shot.f.data() + 4, time));
            } else {
                center = chargingPoint(mc.player, pt, first);
                radius = min(1, time / charge.f.data());
            }
            motion = (first ? -1 : 1) * ((shot != null ? shot.f.end() == 1 : charge.f.width() > 0) ? 2 : 1);
        } else if (motion == 0 && (ins == null || age >= KiServer.CUTSCENE && aura == 0)) return false;
        return light.draw(e, actor, age, aura, center, radius, time, kind, axis, motion);
    }
    public static void render(RenderLevelStageEvent e, CrimsonScene scene) {
        if (mc.level == null || mc.player == null || world != mc.level) return;
        float pt = lastPartial = e.partial();
        lit = illuminate(e, pt);
        if (!instincts.isEmpty() || !bombs.isEmpty()) scene.kit(e, false, s -> {
            eye = s.eye();
            for (var c : instincts.values()) {
                if (!lit || !mine(c.f)) cracks(s, c, pt);
                if (!GodWandConfig.CLIENT.liteVfx) rubble(s, c, pt);
            }
            for (var c : bombs.values()) if (!lit || !mine(c.f)) sphere(s, c, pt);
        });
        scene.kit(e, true, s -> {
            eye = s.eye();
            for (var c : charges.values()) charge(s, c, pt);
            for (var c : beams.values()) beam(s, c, pt);
            for (var c : instincts.values()) instinct(s, c, pt);
            for (var c : marks) mark(s, c, pt);
            for (var c : bombs.values()) bomb(s, c, pt);
        });
    }

    private static Vec3 chargingPoint(Player p, float pt, boolean first) {
        Vec3 dir = p.getViewVector(pt);
        Vec3 right = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        return p.getEyePosition(pt).add(dir.scale(first ? .77 : .52))
                .add(dir.cross(right).scale(first ? .19 : .51));
    }

    private static Vec3 muzzle(Player p, float pt) {
        return p.getEyePosition(pt).add(0, -.25, 0).add(p.getViewVector(pt).scale(.8));
    }

    private static Vec3 nearMuzzle(Player p, float pt) {
        Vec3 dir = p.getViewVector(pt);
        Vec3 across = Vec3.directionFromRotation(0, p.getViewYRot(pt) + 90);
        return p.getEyePosition(pt).add(dir.scale(.62)).add(dir.cross(across).scale(.53));
    }

    private static void charge(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), full = c.f.data(), k = min(1, t / full);
        boolean boost = c.f.width() > 0;
        int outer = boost ? 0xa9c4ff : 0x2f8dff, mid = boost ? 0xd8ecff : 0x8fd3ff;
        Vec3 at = chargingPoint(p, pt, p == mc.player && mc.options.getCameraType().isFirstPerson());
        double r = (.15 + .45 * k) * (boost ? 1.25 : 1);
        double step = floor(k * 4), flash = k < 1 ? max(0, 1 - (k * 4 - step) * 6) : .4 + .3 * sin(t * 1.7);
        if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
            r *= .34;
        }
        if (!lit || !mine(c.f)) {
            for (int i = 0; i < 3; i++) {
                double a = i * PI * 2 / 3;
                arc(s, at, new Vec3(cos(a), .55, sin(a)).normalize(), r * (1.2 + .3 * flash),
                        a + t * .26, 4, .11 * r, mid, .9);
            }
            disc(s, at, r * 3.2, outer, .35 + .25 * flash);
            disc(s, at, r * 1.6, mid, .8);
            disc(s, at, r * .8, 0xffffff, 1);
        }
        var rand = new Random(c.seed);
        for (int i = 0; i < 14; i++) {
            Vec3 d = new Vec3(rand.nextGaussian(), rand.nextGaussian(), rand.nextGaussian()).normalize();
            double phase = (t * (.07 + .05 * rand.nextDouble()) + rand.nextDouble()) % 1;
            Vec3 a = at.add(d.scale(2.4 * (1 - phase))), b = at.add(d.scale(2.4 * (1 - phase) + .5));
            ribbon(s, b, a, .03, .015, mid, 0, .7 * phase);
        }
    }

    private static Vec3 beamEnd(Player p, Vec3 from, Vec3 dir, double range) {
        var hit = mc.level.clip(new ClipContext(from, from.add(dir.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? from.add(dir.scale(range)) : hit.getLocation();
    }
    private static void beam(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), life = c.f.data();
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
        if (lit && mine(c.f)) {
            // Keep trailing vortex filaments outside the core, with alternating chirality.
            for (int lane = 0; lane < 5; lane++) {
                Vec3 last = null;
                double reach = min(from.distanceTo(tip), 36);
                double intensity = fade * (first ? .42 : .88);
                for (int i = 0; i <= 54; i++) {
                    double u = i / 54., z = u * reach;
                    double a = lane * 2.4 + (lane % 2 == 0 ? 1 : -1) * (z * .46 - t * .39);
                    double width = min(r, base + z * (first ? .112 : .225) / (1 + z * .047));
                    double rad = width * (1.22 + .32 * sin(a * .73));
                    Vec3 next = from.add(dir.scale(z)).add(side.scale(rad * cos(a))).add(vertical.scale(rad * sin(a)));
                    double w = width * .044 * sin(PI * u);
                    if (last != null) ribbon(s, last, next, w, w, lane < 3 ? mid : 0xffffff, intensity, intensity);
                    last = next;
                }
            }
            // The shader supplies the body. Peel thin sheets of compressed air off it.
            for (int i = 0; i < 32; i++) {
                double a = 2.4 * i + t * .067;
                Vec3 radial = side.scale(cos(a)).add(vertical.scale(sin(a)));
                double u = (i * .618 + t * .068) % 1;
                double z = (.055 + .945 * u) * min(32, from.distanceTo(tip));
                double near = base + min(r, z * .21 / (1 + z * .045));
                Vec3 pt0 = from.add(dir.scale(z)).add(radial.scale(near * (.83 + .34 * sin(i))));
                double alpha = sin(PI * u) * fade;
                ribbon(s, pt0, pt0.add(dir.scale(1.5 + u * 7)).add(radial.scale(.7 * near)),
                        .036 * near, 0, i % 3 == 0 ? 0xffffff : mid, alpha, 0);
            }
            return;
        }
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
        double lift = ease(29, 107, t);
        double opacity = ease(0, 7, t) * (1 - ease(112, 134, t));
        Random rng = new Random(c.seed);
        Vec3 center = c.f.pos();
        for (int i = 0; i < 138; i++) {
            boolean slab = i < 46;
            double a = i * 2.39996 + (slab ? 0 : lift * (1 + rng.nextDouble()));
            double radius = slab ? 3.1 + rng.nextDouble() * 1.9 : 1.75 + rng.nextDouble() * 4.9;
            double size = slab ? .13 + rng.nextDouble() * .34 : .036 + .18 * pow(rng.nextDouble(), 3);
            double y = slab ? .03 : lift * (1 + rng.nextDouble() * 7);
            double angle = .24 + .58 * rng.nextDouble() + (slab ? 0 : lift * 5);
            Vec3 out = new Vec3(cos(a), 0, sin(a));
            Vec3 pos = center.add(out.scale(radius)).add(0, y, 0);
            if (pos.distanceToSqr(eye) < 1.6) continue;
            Vec3 x = out.scale(cos(angle)).add(UP.scale(sin(angle))).scale(size);
            Vec3 z = out.cross(UP).scale(size * .86);
            Vec3 h = UP.scale(cos(angle)).subtract(out.scale(sin(angle))).scale(size * (slab ? .71 : .81));
            Vec3 a0 = pos.subtract(x).subtract(z), b0 = pos.subtract(x).add(z);
            Vec3 c0 = pos.add(x).add(z), d0 = pos.add(x).subtract(z);
            int glint = argb(t < 43 ? 0x37435e : 0x92c1ff, opacity);
            int blue = argb(t < 43 ? 0x344060 : 0x5256a9, opacity);
            int dark = argb(0x0c0d21, opacity);
            s.quad(a0.subtract(h), b0.subtract(h), c0.subtract(h), d0.subtract(h), blue, blue, dark, dark);
            s.quad(a0.add(h), b0.add(h), c0.add(h), d0.add(h), glint, glint, blue, blue);
            s.quad(a0.add(h), b0.add(h), b0.subtract(h), a0.subtract(h), glint, glint, blue, blue);
            s.quad(b0.add(h), c0.add(h), c0.subtract(h), b0.subtract(h), blue, dark, dark, dark);
            s.quad(c0.add(h), d0.add(h), d0.subtract(h), c0.subtract(h), dark, dark, dark, dark);
            s.quad(d0.add(h), a0.add(h), a0.subtract(h), d0.subtract(h), dark, blue, dark, dark);
        }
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
        double t = c.age(pt);
        Vec3 mid = body(p, pt), foot = p.getPosition(pt), fwd = face(c), right = new Vec3(-fwd.z, 0, fwd.x);
        var rand = new Random(c.seed);
        if (t < KiServer.CUTSCENE) {
            // Lying in the crater: a white sphere of light, then the pillar and orbs, then the burst.
            Vec3 lying = foot.add(0, .35, 0);
            double sphere = ease(0, 6, t) * (1 - ease(110, 122, t));
            disc(s, lying, 1.6 + .2 * sin(t * .9), 0xe8f1ff, .55 * sphere);
            disc(s, lying, .8, 0xffffff, .7 * sphere);
            if (t < 6) ring(s, foot.add(0, .1, 0), new Vec3(0, 1, 0), 1 + t * 1.4, .4, 0xffffff, .8 * (1 - t / 6));
            double pillar = ease(40, 46, t) * (1 - ease(64, 76, t));
            if (pillar > 0) {
                ribbon(s, foot, foot.add(0, 70, 0), 1.3, .5, 0x9fc3ff, .5 * pillar, 0);
                ribbon(s, foot, foot.add(0, 70, 0), .45, .15, 0xffffff, pillar, 0);
            }
            double orbs = ease(42, 50, t) * (1 - ease(96, 110, t));
            for (int i = 0; i < 6 && orbs > 0; i++) {
                double a = i * PI / 3 + t * .05;
                Vec3 o = foot.add(right.scale(cos(a) * 2.4)).add(fwd.scale(sin(a) * 2.4)).add(0, .6 + .3 * sin(t * .2 + i), 0);
                disc(s, o, .55, 0xdfe9ff, .5 * orbs); disc(s, o, .22, 0xffffff, orbs);
            }
            double burst = ease(60, 64, t) * (1 - ease(116, 124, t));
            if (lit && mine(c.f)) burst *= .24;
            if (burst > 0 && !GodWandConfig.CLIENT.liteVfx) {
                // Wind shear on either side of the column.
                for (int lane = 0; lane < 9; lane++) {
                    double u = (lane * .387 + t * .021) % 1;
                    double rad = 1.6 + 6 * u;
                    Vec3 last = null;
                    for (int j = 0; j <= 32; j++) {
                        double v = j / 32., a = lane * 2.4 + t * .095 - v * 4.2;
                        Vec3 next = foot.add(cos(a) * rad, .13 + (1 - v) * (1 - v) * u * 6, sin(a) * rad);
                        double w = sin(PI * v) * .22 * u;
                        double power = burst * sin(PI * u) * 3;
                        if (last != null) ribbon(s, last, next, w, w, 0xd8e6ff, power, power);
                        last = next;
                    }
                }
            }
            if (burst > 0) {
                for (int i = 0; i < 9; i++) {
                    double ang = i * 2 * PI / 9, u = (t * .045 + i * .31) % 1;
                    Vec3 root = foot.add(cos(ang) * 1.35, .02, sin(ang) * 1.35);
                    Vec3 peak = foot.add(cos(ang + .5) * (2 + u), 4 + 8 * u, sin(ang + .5) * (2 + u));
                    double light = sin(PI * u) * burst;
                    ribbon(s, root, peak, .94, 0, 0x5534ff, light * .88, 0);
                    ribbon(s, root, peak, .24, .03, 0xe6eeff, light, 0);
                }
                ring(s, foot.add(0, .08, 0), UP, 1 + (t % 12) * .57, .23, 0xcccaff, burst * (1 - t % 12 / 12));

                disc(s, mid, 3.4 + sin(t * 1.3), 0xb7a6ff, .35 * burst);
                for (int i = 0; i < 26; i++) {
                    Vec3 d = new Vec3(rand.nextGaussian(), abs(rand.nextGaussian()) * 1.4, rand.nextGaussian()).normalize();
                    double phase = (t * (.05 + .05 * rand.nextDouble()) + rand.nextDouble()) % 1;
                    Vec3 a = mid.add(d.scale(.6 + 7 * phase)), b = mid.add(d.scale(.6 + 7 * phase + 1.6 + 2 * rand.nextDouble()));
                    ribbon(s, a, b, .16, 0, i % 3 == 0 ? 0xc3a8ff : 0xffffff, burst * (1 - phase), 0);
                }
            }
        }
        double a = aura(c, pt);
        if (a > .01) flames(s, p, pt, t, lit && mine(c.f) ? .26 * a : a, rand);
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

    private static void mark(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        Vec3 at = c.f.pos();
        switch (c.f.kind()) {
            case KI_TELEPORT -> {
                double k = 1 - ease(0, 8, t);
                if (k <= 0) return;
                Vec3 old = c.f.look(), path = at.subtract(old).normalize();
                Vec3 side = path.cross(UP);
                side = side.lengthSqr() < 1e-5 ? new Vec3(1, 0, 0) : side.normalize();
                // Bands of the departing silhouette break loose at different speeds.
                for (int i = 0; i < 24; i++) {
                    double y = .04 + i * .078;
                    double spread = y < .78 ? .19 : y < 1.4 ? .46 : .24;
                    double slip = (1 - k) * (.3 + 1.35 * abs(sin(17 * i)));
                    Vec3 p = old.add(0, y, 0).add(path.scale(slip));
                    Vec3 left = p.subtract(side.scale(spread)), right = p.add(side.scale(spread));
                    if (y < .78) {
                        Vec3 split = side.scale(.13 * (1 - y));
                        left = left.subtract(split);
                        right = right.add(split);
                        ribbon(s, left, p.subtract(split), .064, .064, 0xa8faff, k, .68 * k);
                        ribbon(s, right, p.add(split), .064, .064, 0xa8faff, k, .68 * k);
                    } else {
                        ribbon(s, left, right, .064, .064, 0x9cefff, k, k);
                    }
                    if (i % 3 == 0) ribbon(s, left, left.add(path.scale(1 + slip)), .055, 0, 0x4aaaff, k, 0);
                }
                double radius = .38 + t * .4;
                if (mine(c.f)) {
                    Vec3 focus = eye.add(mc.player.getViewVector(pt).scale(2));
                    Vec3 right = Vec3.directionFromRotation(0, mc.player.getViewYRot(pt) + 90);
                    Vec3 up = right.cross(mc.player.getViewVector(pt)).normalize();
                    for (int i = 0; i < 32; i++) {
                        double angle = i * 2.4, radial = 1 + .43 * abs(sin(i * 51.));
                        Vec3 dir = right.scale(cos(angle) * 1.65).add(up.scale(sin(angle)));
                        ribbon(s, focus.add(dir.scale(radial * (.51 + .12 * t))),
                                focus.add(dir.scale(2.2)), .004, .033, 0xb6efff, 0, k * .83);
                    }
                }
                ring(s, at.add(0, .07, 0), UP, radius, .11, 0xffffff, .9 * k);
                ring(s, old.add(0, .07, 0), UP, radius * .7, .09, 0x72cbff, k);
                arc(s, at.add(0, .65, 0), path, radius, t * .55, 4.8, .15, 0x94deff, k);
                for (int i = 0; i < 14; i++) {
                    double a = i * PI / 7, y = .14 + i * .117;
                    Vec3 edge = at.add(cos(a) * radius, .02, sin(a) * radius);
                    ribbon(s, edge, edge.add(0, 1.3 + .9 * sin(i * 7) + t * .13, 0), .085, 0, 0xd2ffff, k, 0);
                    Vec3 offset = side.scale(cos(a) * .52).add(0, y, 0);
                    Vec3 tail = old.lerp(at, min(.97, t * .12 + .18 * sin(a) + .18)).add(offset);
                    ribbon(s, tail, at.add(offset), .015, .044, i % 3 == 0 ? 0xffffff : 0x59bcff, 0, .79 * k);
                }
            }
            case KI_DODGE -> {
                double k = 1 - ease(0, 9, t);
                Vec3 mid = at.add(0, c.f.data() == 3 ? .5 : 1, 0);
                ring(s, mid, new Vec3(0, 1, 0), .6 + t * .32, .07, 0xffffff, .9 * k);
                Vec3 look = c.f.look().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : c.f.look().normalize();
                ring(s, mid.add(look.scale(.4)), look, .35 + t * .25, .05, 0xdfe9ff, .7 * k);
                Vec3 axis = look.add(0, .33, 0).normalize();
                arc(s, mid, axis, .51 + t * .23, t * .55, 4.5, .14, 0xffffff, k);
                arc(s, mid, axis, .66 + t * .24, PI + t * .55, 3.7, .08, 0x9defff, k);
                // Streaks left behind the move.
                var e = mc.level.getEntity(c.f.source());
                Vec3 now = e == null ? at : e.getPosition(pt);
                Vec3 run = at.subtract(now);
                if (run.lengthSqr() < .01) run = look.scale(-.6);
                for (int i = 0; i < 5; i++) {
                    Vec3 o = now.add(0, .25 + i * .35, 0);
                    ribbon(s, o, o.add(run.scale(1.4 + .3 * i)), .05, 0, 0xffffff, .7 * k, 0);
                }
            }
            case KI_BOMB_HIT -> {
                double r = c.f.width(), k = 1 - ease(10, 60, t);
                if (lit && mine(c.f)) k *= .39;
                double grow = ease(0, 12, t);
                for (int i = 0; i < 24; i++) {
                    double angle = i * PI / 12, v = .3 + .7 * abs(sin(i * 13.3));
                    Vec3 dir = new Vec3(cos(angle), v * 1.6, sin(angle));
                    Vec3 root = at.add(dir.scale(r * .45 * grow));
                    Vec3 tip = at.add(dir.scale(r * (1.6 + v) * ease(0, 16, t)));
                    ribbon(s, root, tip, r * .15, 0, 0x2454ff, .47 * k, 0);
                    ribbon(s, root, tip, r * .032, 0, 0xaeffff, .64 * k, 0);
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

    /** Sphere position for its age: above the caster, then thrown at the target. */
    static Vec3 bombAt(Cue c, double t) {
        Vec3 from = c.f.pos(), to = c.f.look();
        if (t < KiServer.BOMB_THROW) return from.add(0, .4 * sin(t * .08) * (1 - ease(KiServer.BOMB_THROW - 20, KiServer.BOMB_THROW, t)), 0);
        double u = min(1, (t - KiServer.BOMB_THROW) / KiServer.BOMB_FLIGHT);
        return from.lerp(to, u * u * (1.6 - .6 * u));
    }
    static double bombRadius(double t) {
        return KiServer.BOMB_SPHERE * (.06 + .94 * ease(20, KiServer.BOMB_THROW - 20, t));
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
        if (t > KiServer.BOMB_THROW) {
            Vec3 back = bombAt(c, max(KiServer.BOMB_THROW, t - 9)).subtract(at);
            ribbon(s, at, at.add(back), r, r * .5, 0x54cbff, .8, 0);
        }
        if (t < 20 || t > KiServer.BOMB_THROW || c.sources == null) return;
        double on = ease(20, 34, t) * (1 - ease(KiServer.BOMB_THROW - 10, KiServer.BOMB_THROW, t));
        var rand = new Random(c.seed);
        List<Vec3> from = new ArrayList<>(Arrays.asList(c.sources));
        for (var e : mc.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(48, 60, 48),
                x -> x.isAlive() && x.getId() != c.f.source())) {
            if (from.size() >= c.sources.length + 20) break;
            from.add(e.getPosition(pt).add(0, e.getBbHeight() * .6, 0));
        }
        for (Vec3 src : from) {
            Vec3 ctrl = src.lerp(at, .12).add(at.subtract(src).cross(UP).scale(.43))
                    .add(0, 14 + rand.nextDouble() * 12, 0);
            double u = (t * (.015 + .009 * rand.nextDouble()) + rand.nextDouble()) % 1;
            Vec3 head = bez(src, ctrl, at, u);
            int color = rand.nextDouble() > .33 ? 0x2ffff3 : 0x9affa2;
            disc(s, head, 1.65, color, .36 * on);
            disc(s, head, .62, color, on);
            disc(s, head, .28, 0xffffff, on);
            Vec3 prev = head;
            for (int j = 1; j <= 8; j++) {
                double f = j / 8.;
                Vec3 next = bez(src, ctrl, at, max(0, u - .32 * f));
                ribbon(s, prev, next, .75 * (1.125 - f), .75 * (1 - f), color, .44 * on * (1.125 - f), .44 * on * (1 - f));
                ribbon(s, prev, next, .16 * (1.125 - f), .16 * (1 - f), 0xdefffb, on * (1.125 - f), on * (1 - f));
                prev = next;
            }
        }
    }
    private static Vec3 bez(Vec3 a, Vec3 b, Vec3 c, double u) {
        return a.scale((1 - u) * (1 - u)).add(b.scale(2 * u * (1 - u))).add(c.scale(u * u));
    }

    // ---------------------------------------------------------------- camera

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

    public static CrimsonClient.View camera(Entity entity, float pt, Vec3 vanilla, float yaw, float pitch, float roll) {
        if (mc.player != entity || mc.level == null || world != mc.level || !(entity instanceof Player p)) return null;
        var cfg = GodWandConfig.CLIENT;
        double shake = cfg.cameraShake;
        var ins = localInstinct();
        if (cfg.kiCutscene && inCut(ins, pt)) {
            double t = ins.age(pt);
            Vec3 foot = ins.f.pos(), fwd = face(ins), right = new Vec3(-fwd.z, 0, fwd.x), mid = foot.add(0, .5, 0);
            double jitter = shake * (t > 60 && t < 120 ? .8 : .2);
            double rx = sin(t * 2.7) * .04 * jitter, ry = cos(t * 3.3) * .04 * jitter;
            if (t < 40) {
                double r = 1.4 + 1.5 * ease(0, 40, t);
                Vec3 at = mid.add(fwd.scale(r * .7)).add(right.scale(r * .7)).add(0, 6.5 - 4.7 * ease(0, 40, t), 0);
                return look(clear(p, mid, at).add(rx, ry, 0), mid, 0, true);
            } else if (t < 60) {
                double u = ease(40, 60, t);
                Vec3 at = mid.add(fwd.scale(6 + 2 * u)).add(right.scale(-2)).add(0, .4, 0);
                return look(clear(p, mid, at).add(rx, ry, 0), mid.add(0, .5 + 2.3 * u, 0), 0, true);
            } else if (t < 138) {
                double a = toRadians(-15 + 75 * ease(60, 140, t));
                Vec3 dir = fwd.scale(cos(a)).add(right.scale(sin(a)));
                Vec3 subject = foot.add(0, ease(70, 112, t) * 1.0 + .5, 0);
                double pull = ease(60, 89, t) * (1 - ease(97, 127, t));
                Vec3 at = subject.add(dir.scale(4 + 8 * pull)).add(0, .54 - 1.26 * pull, 0);
                subject = subject.add(0, 2.8 * pull, 0);
                return look(clear(p, subject, at).add(rx, ry, 0), subject, sin(t * 1.9) * .55 * jitter - 5 * pull, true);
            } else {
                // Leave the face and skin untouched. Ease from the portrait into the full reveal.
                double orbit = ease(138, 191, t);
                double reveal = ease(176, KiServer.CUTSCENE, t);
                Vec3 subject = p.getEyePosition(pt).add(0, -.045, 0).lerp(foot.add(0, 1.08, 0), reveal);
                Vec3 at = subject.add(fwd.scale(1.18 - .34 * orbit + 2.89 * reveal))
                        .add(right.scale(-.67 + .85 * orbit + .42 * reveal)).add(0, -.075 - .6 * reveal, 0);
                return look(clear(p, subject, at), subject, 0, true);
            }
        }
        var bomb = localBomb();
        if (cfg.kiCutscene && bomb != null && bomb.age(pt) < KiServer.BOMB_IMPACT + 34) {
            double t = bomb.age(pt);
            Vec3 foot = p.getPosition(pt), target = bomb.f.look();
            Vec3 toward = target.subtract(foot).multiply(1, 0, 1);
            Vec3 fwd = toward.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, yaw) : toward.normalize(), right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 sphere = bombAt(bomb, t);
            if (t < 30) {
                Vec3 subject = foot.add(0, 1.4, 0);
                Vec3 at = foot.add(fwd.scale(3.2)).add(right.scale(.8)).add(0, .3, 0);
                return look(clear(p, subject, at), subject.add(0, .9 * ease(0, 30, t), 0), 0, true);
            } else if (t < KiServer.BOMB_THROW - 20) {
                double u = ease(30, KiServer.BOMB_THROW - 20, t);
                Vec3 subject = foot.add(0, 1.2, 0);
                double azimuth = -1.32 + 2.05 * u;
                Vec3 radial = fwd.scale(-cos(azimuth)).add(right.scale(sin(azimuth)));
                double lift = ease(77, 146, t);
                Vec3 at = foot.add(radial.scale(23 + 15 * u)).add(0, 2 + 29 * lift, 0);
                return look(clear(p, subject, at), subject.lerp(sphere, .47 + .42 * u), -6 * sin(PI * u), true);
            } else if (t < KiServer.BOMB_THROW) {
                Vec3 subject = p.getEyePosition(pt);
                Vec3 at = subject.add(fwd.scale(-2.6)).add(right.scale(1.1)).add(0, .5, 0);
                return look(clear(p, subject, at), target, 0, true);
            } else if (t < KiServer.BOMB_IMPACT) {
                Vec3 run = target.subtract(sphere);
                Vec3 back = run.lengthSqr() < 1e-4 ? fwd : run.normalize();
                Vec3 at = sphere.subtract(back.scale(bombRadius(t) * 2.4 + 6)).add(0, 5, 0);
                return look(clear(p, sphere, at.add(right.scale(16))), sphere.lerp(target, .25), 0, true);
            } else {
                double u = ease(KiServer.BOMB_IMPACT, KiServer.BOMB_IMPACT + 34, t);
                Vec3 subject = foot.add(0, 1.6, 0);
                Vec3 at = target.add(fwd.scale(-59 - 19 * u)).add(right.scale(21)).add(0, 14 + 15 * u, 0);
                double quake = shake * (1 - u) * 1.5;
                return look(clear(p, subject, at).add(sin(t * 3.1) * .12 * quake, cos(t * 2.7) * .12 * quake, 0), target.add(0, 14, 0), sin(t * 2) * 3 * quake, true);
            }
        }
        // Shoulder clearance while charging. Keep free aim and the vanilla pitch.
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
            Cue charge = charges.get(p.getId()), shot = beams.get(p.getId());
            if (charge != null || shot != null) {
                double weight = shot == null ? ease(0, 8, charge.age(pt))
                        : 1 - ease(shot.f.data() - 5, shot.f.data() + 5, shot.age(pt));
                Vec3 side = Vec3.directionFromRotation(0, yaw + 90);
                double surge = shot == null ? 0 : ease(0, 6, shot.age(pt));
                Vec3 offset = vanilla.add(side.scale((3.5 + .64 * surge) * weight))
                        .add(0, (.56 + .58 * surge) * weight, 0);
                Vec3 target = p.getEyePosition(pt).add(p.getViewVector(pt).scale(12));
                return look(clear(p, p.getEyePosition(pt), offset), target, 0, true);
            }
        }
        // First-person option: tilt toward each dodge.
        var d = dodges.get(p.getId());
        if (d != null && cfg.instinctCamera == 1 && mc.options.getCameraType().isFirstPerson()) {
            double t = d.age(pt), k = sin(PI * min(1, t / 9)) * shake;
            int type = d.f.data();
            Vec3 fwd = Vec3.directionFromRotation(0, yaw), right = new Vec3(-fwd.z, 0, fwd.x);
            double side = type == 1 ? -1 : type == 2 ? 1 : type == 4 ? 1 : 0;
            Vec3 pos = vanilla.add(right.scale(side * .35 * k)).add(fwd.scale(type == 0 || type == 5 ? -.3 * k : 0)).add(0, type == 3 ? -.45 * k : 0, 0);
            return new CrimsonClient.View(pos, yaw, (float) (pitch + (type == 0 ? -6 * k : 0)), (float) (roll + side * 14 * k + (type == 4 ? 10 * k : 0)), false);
        }
        return null;
    }

    // ---------------------------------------------------------------- poses

    public static void pose(PlayerModel<?> m, LivingEntity entity, float pt) {
        int id = entity.getId();
        var dodge = dodges.get(id);
        if (dodge != null && dodge.age(pt) < 9) {
            float k = (float) sin(PI * dodge.age(pt) / 9);
            float side = dodge.f.data() == 1 ? -1 : 1;
            m.rightArm.zRot = .67f * k;
            m.leftArm.zRot = -.67f * k;
            m.rightLeg.xRot = side * .49f * k;
            m.leftLeg.xRot = -side * .49f * k;
            if (dodge.f.data() == 3) m.head.xRot = -.64f * k;
            if (dodge.f.data() == 0) m.head.xRot = .43f * k;
            return;
        }
        var bomb = bombs.get(id);
        if (bomb != null && bomb.age(pt) < KiServer.BOMB_THROW + 34) {
            double t = bomb.age(pt);
            double up = ease(0, 18, t) * (1 - ease(KiServer.BOMB_THROW - 4, KiServer.BOMB_THROW + 4, t));
            double throwing = ease(KiServer.BOMB_THROW - 4, KiServer.BOMB_THROW + 6, t) * (1 - ease(KiServer.BOMB_THROW + 20, KiServer.BOMB_THROW + 34, t));
            float x = (float) (-PI * up - 1.3 * throwing);
            m.rightArm.xRot = x; m.leftArm.xRot = x;
            m.rightArm.zRot = (float) (.18 * up); m.leftArm.zRot = (float) (-.18 * up);
            m.rightArm.yRot = m.leftArm.yRot = 0;
            if (up > .5) m.head.xRot = (float) (-.6 * up);
            return;
        }
        var beam = beams.get(id);
        var charge = charges.get(id);
        if (beam != null || charge != null) {
            double k = beam != null ? 1 : min(1, charge.age(pt) / 4);
            if (beam != null) {
                m.rightArm.xRot = m.leftArm.xRot = (float) (-PI / 2 + m.head.xRot);
                m.rightArm.yRot = (float) (-.18 + m.head.yRot); m.leftArm.yRot = (float) (.18 + m.head.yRot);
            } else {
                m.rightArm.xRot = (float) (-.5 * k); m.leftArm.xRot = (float) (-.5 * k);
                m.rightArm.yRot = (float) (-.55 * k); m.leftArm.yRot = (float) (.25 * k);
                m.rightArm.zRot = (float) (.25 * k); m.leftArm.zRot = (float) (.05 * k);
            }
            return;
        }
        var ins = instincts.get(id);
        if (ins != null && ins.age(pt) < KiServer.CUTSCENE && ins.age(pt) > 100) {
            double k = ease(100, 120, ins.age(pt));
            m.rightArm.zRot = (float) (.35 * k); m.leftArm.zRot = (float) (-.35 * k);
        }
    }

    private static void rotate(PoseStack stack, org.joml.Quaternionf rotation) {
        stack.mulPose(rotation);
    }

    /** Model front points down local -Z after the vanilla yaw rotation. */
    public static void flip(AbstractClientPlayer p, PoseStack stack, float pt) {
        var ins = instincts.get(p.getId());
        if (ins != null && ins.age(pt) < 112) {
            double up = ease(70, 112, ins.age(pt));
            double lie = 1 - up;
            stack.translate(0, .32 * lie, -.88 * lie);
            rotate(stack, Axis.XP.rotationDegrees((float) (90 * lie)));
            return;
        }
        var d = dodges.get(p.getId());
        if (d == null) return;
        double t = d.age(pt);
        if (t >= 9) return;
        double k = sin(PI * t / 9), pivot = p.getBbHeight() * .5;
        switch (d.f.data()) {
            case 0 -> rotate(stack, Axis.XP.rotationDegrees((float) (38 * k)));
            case 1 -> rotate(stack, Axis.ZP.rotationDegrees((float) (24 * k)));
            case 2 -> rotate(stack, Axis.ZP.rotationDegrees((float) (-24 * k)));
            case 3 -> { rotate(stack, Axis.XP.rotationDegrees((float) (-49 * k))); }
            case 4 -> rotate(stack, Axis.YP.rotationDegrees((float) (360 * ease(0, 9, t))));
            case 5 -> { stack.translate(0, pivot, 0); rotate(stack, Axis.XP.rotationDegrees((float) (-360 * ease(0, 9, t)))); stack.translate(0, -pivot, 0); }
            default -> {}
        }
    }

    // ---------------------------------------------------------------- hud

    public static void hud(net.minecraft.client.gui.GuiGraphics g) {
        if (mc.player == null || world != mc.level) return;
        float pt = lastPartial;
        double white = 0;
        var ins = localInstinct();
        if (inCut(ins, pt) && GodWandConfig.CLIENT.kiCutscene) {
            double t = ins.age(pt);
            white = max(white, .7 * (1 - ease(0, 5, t)));
            for (int f : new int[]{44, 62}) if (t >= f) white = max(white, .32 * (1 - ease(f, f + 4, t)));
            white = max(white, ease(118, 123, t) * (1 - ease(124, 136, t)));
        }
        for (var c : marks) if (c.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB_HIT
                && c.f.pos().distanceTo(mc.player.position()) < 160) white = max(white, .57 * (1 - ease(0, 5, c.age(pt))));
        if (cutscene()) {
            int band = (int) (g.guiHeight() * .065);
            g.fill(0, 0, g.guiWidth(), band, 0xff030510);
            g.fill(0, g.guiHeight() - band, g.guiWidth(), g.guiHeight(), 0xff030510);
        }
        if (white > .003) g.fill(0, 0, g.guiWidth(), g.guiHeight(), argb(0xffffff, white));
        var ch = charges.get(mc.player.getId());
        if (ch != null && GodWandConfig.CLIENT.skillHud) {
            int level = (int) min(10, ch.age(pt) * 10 / ch.f.data());
            int x = g.guiWidth() / 2 - 29, y = g.guiHeight() / 2 - 22;
            g.fill(x - 2, y - 2, x + 61, y + 5, 0xb0101734);
            for (int i = 0; i < 10; i++) {
                int color = i >= level ? 0x80405b83 : level == 10 ? 0xfff3ffff
                        : ch.f.width() > 0 ? 0xffc4d9ff : 0xff40ceff;
                g.fill(x + i * 6, y, x + i * 6 + 5, y + 3, color);
            }
        }
    }
}
