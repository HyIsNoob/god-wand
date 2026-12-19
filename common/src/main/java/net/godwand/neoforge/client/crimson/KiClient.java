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
        Cue(Fx f) { this.f = f; start = clock; seed = f.source() * 31L + f.pos().hashCode(); }
        double age(float pt) { return clock - start + pt; }
    }
    private static final Map<Integer, Cue> charges = new HashMap<>(), beams = new HashMap<>(), instincts = new HashMap<>(),
            bombs = new HashMap<>(), dodges = new HashMap<>();
    private static final List<Cue> marks = new ArrayList<>();
    private static CameraType savedCamera;

    private KiClient() {}

    // ---------------------------------------------------------------- state

    private static void reset() {
        charges.clear(); beams.clear(); instincts.clear(); bombs.clear(); dodges.clear(); marks.clear();
        world = mc.level;
        restoreCamera();
    }
    private static boolean mine(Fx f) { return mc.player != null && f.source() == mc.player.getId(); }

    public static void receive(Fx f) {
        if (world != mc.level) reset();
        if (mc.level == null || mc.player == null) return;
        int id = f.source();
        var c = new Cue(f);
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
        var rand = mc.level.random;
        for (var c : instincts.values()) {
            Entity e = mc.level.getEntity(c.f.source());
            if (!(e instanceof Player p)) continue;
            double a = aura(c, 0);
            if (a > .2 && rand.nextFloat() < .6 * a)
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
            if (t < 20 || t > KiServer.BOMB_THROW || c.sources == null) continue;
            for (int i = 0; i < 3; i++) {
                Vec3 s = c.sources[rand.nextInt(max(1, c.sources.length))];
                mc.level.addParticle(ParticleTypes.END_ROD, s.x, s.y, s.z, 0, .08, 0);
            }
            if ((int) t % 40 == 20) sound(c.f.pos(), SoundEvents.BEACON_AMBIENT, 2f, .5f + (float) t / 400);
            if ((int) t == KiServer.BOMB_THROW) sound(c.f.pos(), SoundEvents.WITHER_SHOOT, 2f, .5f);
        }
    }
    private static boolean gone(Cue c) { var e = mc.level.getEntity(c.f.source()); return e == null || !e.isAlive(); }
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

    // ---------------------------------------------------------------- render

    /** Set by the level pass of this frame; the HUD reads it (no portable timer API across 1.20.1–26.x). */
    private static float lastPartial;
    public static void render(RenderLevelStageEvent e, CrimsonScene scene) {
        if (mc.level == null || mc.player == null || world != mc.level) return;
        float pt = lastPartial = e.partial();
        scene.kit(e, false, s -> { eye = s.eye(); for (var c : instincts.values()) cracks(s, c, pt); });
        scene.kit(e, true, s -> {
            eye = s.eye();
            for (var c : charges.values()) charge(s, c, pt);
            for (var c : beams.values()) beam(s, c, pt);
            for (var c : instincts.values()) instinct(s, c, pt);
            for (var c : marks) mark(s, c, pt);
            for (var c : bombs.values()) bomb(s, c, pt);
        });
    }

    private static Vec3 hands(Player p, float pt) {
        Vec3 look = p.getViewVector(pt);
        return p.getEyePosition(pt).add(0, -.45, 0).add(look.scale(.7));
    }

    private static void charge(CrimsonScene s, Cue c, float pt) {
        if (!(mc.level.getEntity(c.f.source()) instanceof Player p)) return;
        double t = c.age(pt), full = c.f.data(), k = min(1, t / full);
        boolean boost = c.f.width() > 0;
        int outer = boost ? 0xa9c4ff : 0x2f8dff, mid = boost ? 0xd8ecff : 0x8fd3ff;
        Vec3 at = hands(p, pt).add(p.getViewVector(pt).scale(-.25));
        double r = (.15 + .45 * k) * (boost ? 1.6 : 1);
        double step = floor(k * 4), flash = k < 1 ? max(0, 1 - (k * 4 - step) * 6) : .4 + .3 * sin(t * 1.7);
        disc(s, at, r * 3.2, outer, .35 + .25 * flash);
        disc(s, at, r * 1.6, mid, .8);
        disc(s, at, r * .8, 0xffffff, 1);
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
        Vec3 dir = p.getViewVector(pt), from = p.getEyePosition(pt).add(0, -.25, 0).add(dir.scale(.8));
        Vec3 end = beamEnd(p, from, dir, 160 * (boost ? 1.5 : 1));
        double grow = ease(0, 3, t), fade = 1 - ease(life - 6, life + 4, t);
        double r = c.f.width() * grow * (.92 + .08 * sin(t * 2.3));
        int outer = boost ? 0x9fb4ff : 0x1f7cff, mid = boost ? 0xd6e8ff : 0x79c8ff;
        double len = end.distanceTo(from);
        // Grow out from the hands over the first ticks.
        Vec3 tip = from.add(dir.scale(len * ease(0, 2.5, t)));
        ribbon(s, from, tip, r * 1.9, r * 1.9, outer, .45 * fade, .45 * fade);
        ribbon(s, from, tip, r * 1.05, r * 1.05, mid, .85 * fade, .85 * fade);
        ribbon(s, from, tip, r * .45, r * .45, 0xffffff, fade, fade);
        // Rings running along the beam and a flare at each end.
        for (int i = 0; i < 6; i++) {
            double along = ((t * 1.8 + i * len / 6) % max(1, len));
            ring(s, from.add(dir.scale(along)), dir, r * 1.35, r * .25, mid, .5 * fade);
        }
        disc(s, from, r * 2.6, outer, .7 * fade);
        disc(s, from, r * 1.4, 0xffffff, .9 * fade);
        if (t > 2.5) {
            disc(s, tip, r * 3.6 * (1 + .15 * sin(t * 3.1)), outer, .7 * fade);
            disc(s, tip, r * 2.1, 0xffffff, .95 * fade);
            ring(s, tip, dir, r * (2 + (t * .6) % 2), r * .4, mid, .6 * fade);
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
            double w = .16;
            for (double l = 0; l < length; l += .55) {
                a += (rand.nextDouble() - .5) * .9;
                Vec3 q = p.add(cos(a) * .55, 0, sin(a) * .55);
                Vec3 side = new Vec3(-sin(a), 0, cos(a)).scale(w);
                int col = argb(0x07060b, alpha);
                s.quad(p.subtract(side), p.add(side), q.add(side.scale(.7)), q.subtract(side.scale(.7)), col, col, col, col);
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
            if (burst > 0) {
                disc(s, mid, 3.4 + sin(t * 1.3), 0xb7a6ff, .35 * burst);
                for (int i = 0; i < 26; i++) {
                    Vec3 d = new Vec3(rand.nextGaussian(), abs(rand.nextGaussian()) * 1.4, rand.nextGaussian()).normalize();
                    double phase = (t * (.05 + .05 * rand.nextDouble()) + rand.nextDouble()) % 1;
                    Vec3 a = mid.add(d.scale(.6 + 7 * phase)), b = mid.add(d.scale(.6 + 7 * phase + 1.6 + 2 * rand.nextDouble()));
                    ribbon(s, a, b, .16, 0, i % 3 == 0 ? 0xc3a8ff : 0xffffff, burst * (1 - phase), 0);
                }
            }
            if (t >= 150 && t < 202) eyeGlint(s, p, pt, t - 150);
        }
        double a = aura(c, pt);
        if (a > .01) flames(s, p, pt, t, a, rand);
    }

    /** The close-up glint: a red four-point star on the right eye, a ring, blue sparks. */
    private static void eyeGlint(CrimsonScene s, Player p, float pt, double t) {
        Vec3 fwd = Vec3.directionFromRotation(0, p.getViewYRot(pt)), right = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 at = p.getEyePosition(pt).add(fwd.scale(.27)).add(right.scale(.11)).add(0, .02, 0);
        double grow = ease(6, 12, t) * (1 - ease(44, 52, t));
        double flare = grow * (1 + .25 * sin(t * 1.9));
        Vec3 view = at.subtract(eye).normalize(), u = view.cross(new Vec3(0, 1, 0)).normalize(), v = u.cross(view).normalize();
        ribbon(s, at.subtract(u.scale(.55 * flare)), at.add(u.scale(.55 * flare)), .02, .02, 0xff1630, .95 * grow, .95 * grow);
        ribbon(s, at.subtract(v.scale(.35 * flare)), at.add(v.scale(.35 * flare)), .018, .018, 0xff1630, .95 * grow, .95 * grow);
        disc(s, at, .07 * flare, 0xffffff, grow);
        disc(s, at, .16 * flare, 0xff3048, .6 * grow);
        ring(s, at, view.reverse(), .13 + .02 * t * grow, .01, 0xffffff, .7 * grow * (1 - ease(20, 40, t)));
        var rand = new Random(p.getId());
        for (int i = 0; i < 18; i++) {
            Vec3 d = new Vec3(rand.nextGaussian(), rand.nextGaussian(), rand.nextGaussian()).scale(.35);
            Vec3 q = at.add(d).add(0, ((t * .01 + rand.nextDouble()) % 1) * .3, 0);
            disc(s, q, .012 + .01 * rand.nextDouble(), 0x7fb4ff, grow * (.5 + .5 * sin(t * .7 + i)));
        }
    }

    /** White-blue flickering tongues round the body. */
    private static void flames(CrimsonScene s, Player p, float pt, double t, double a, Random rand) {
        Vec3 foot = p.getPosition(pt);
        double h = p.getBbHeight();
        disc(s, foot.add(0, h * .55, 0), 1.25 + .08 * sin(t * 1.1), 0x6f8fff, .18 * a);
        for (int i = 0; i < 22; i++) {
            double ang = rand.nextDouble() * PI * 2, rad = .3 + .22 * rand.nextDouble();
            double speed = .09 + .06 * rand.nextDouble(), phase = (t * speed + rand.nextDouble()) % 1;
            double y = rand.nextDouble() * h * .9 + phase * .9;
            Vec3 base = foot.add(cos(ang) * rad, y, sin(ang) * rad);
            Vec3 tip = base.add(cos(ang) * .08, .45 + .35 * rand.nextDouble(), sin(ang) * .08);
            double flick = (1 - phase) * (.6 + .4 * sin(t * 1.7 + i * 2.1)) * a;
            ribbon(s, base, tip, .11, 0, i % 4 == 0 ? 0x8a7dff : 0x7fb0ff, .55 * flick, 0);
            ribbon(s, base, tip, .05, 0, 0xffffff, .8 * flick, 0);
        }
    }

    private static void mark(CrimsonScene s, Cue c, float pt) {
        double t = c.age(pt);
        Vec3 at = c.f.pos();
        switch (c.f.kind()) {
            case KI_TELEPORT -> {
                double k = 1 - ease(0, 8, t);
                // Afterimage at the old spot and a flash where the caster lands.
                Vec3 old = c.f.look();
                ribbon(s, old, old.add(0, 1.9, 0), .45, .45, 0x9fd0ff, .55 * k, .55 * k);
                ribbon(s, old, old.add(0, 1.9, 0), .18, .18, 0xffffff, .8 * k, .8 * k);
                ring(s, at.add(0, .05, 0), new Vec3(0, 1, 0), .4 + t * .35, .12, 0xffffff, .8 * k);
                disc(s, at.add(0, 1, 0), 1.2 * k, 0xc9e6ff, .6 * k);
                for (int i = 0; i < 6; i++) {
                    double y = .2 + i * .3;
                    ribbon(s, at.add(0, y, 0), at.add(0, y + .9 + .4 * (i % 2), 0), .04, 0, 0xffffff, .8 * k, 0);
                }
            }
            case KI_DODGE -> {
                double k = 1 - ease(0, 9, t);
                Vec3 mid = at.add(0, c.f.data() == 3 ? .5 : 1, 0);
                ring(s, mid, new Vec3(0, 1, 0), .6 + t * .32, .07, 0xffffff, .9 * k);
                Vec3 look = c.f.look().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : c.f.look().normalize();
                ring(s, mid.add(look.scale(.4)), look, .35 + t * .25, .05, 0xdfe9ff, .7 * k);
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
                double grow = ease(0, 12, t);
                disc(s, at, r * (.6 + 1.2 * grow), 0x8fc4ff, .7 * k);
                disc(s, at, r * (.3 + .7 * grow), 0xffffff, .9 * k);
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
        if (t < KiServer.BOMB_THROW) return from.add(0, .4 * sin(t * .08), 0);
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
        double r = bombRadius(t) * (1 + .03 * sin(t * .9));
        disc(s, at, r * 1.8, 0x3d8bff, .3);
        disc(s, at, r * 1.15, 0x9fd4ff, .75);
        disc(s, at, r * .75, 0xeaf6ff, .9);
        disc(s, at, r * .35, 0xffffff, 1);
        for (int i = 0; i < 3; i++) {
            Vec3 n = new Vec3(sin(t * .02 + i * 2.1), cos(t * .017 + i), sin(t * .013 + i * 1.3)).normalize();
            ring(s, at, n, r * 1.02, r * .05, 0xffffff, .35);
        }
        if (t < 20 || t > KiServer.BOMB_THROW || c.sources == null) return;
        double on = ease(20, 34, t) * (1 - ease(KiServer.BOMB_THROW - 10, KiServer.BOMB_THROW, t));
        var rand = new Random(c.seed);
        List<Vec3> from = new ArrayList<>(Arrays.asList(c.sources));
        for (var e : mc.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(48, 60, 48),
                x -> x.isAlive() && x.getId() != c.f.source())) {
            if (from.size() > 70) break;
            from.add(e.getPosition(pt).add(0, e.getBbHeight() * .6, 0));
        }
        for (Vec3 src : from) {
            Vec3 ctrl = src.lerp(at, .5).add(0, 6 + rand.nextDouble() * 6, 0);
            for (int j = 0; j < 3; j++) {
                double u = (t * (.012 + .006 * rand.nextDouble()) + rand.nextDouble()) % 1;
                Vec3 a = bez(src, ctrl, at, u), b = bez(src, ctrl, at, min(1, u + .05));
                ribbon(s, a, b, .12, .06, j == 0 ? 0xffffff : 0x9fd4ff, .8 * on, .8 * on);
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
                double r = 5.5 - 2 * ease(0, 40, t);
                Vec3 at = mid.add(fwd.scale(r * .7)).add(right.scale(r * .7)).add(0, 1.2 + .6 * ease(0, 40, t), 0);
                return look(clear(p, mid, at).add(rx, ry, 0), mid, 0, true);
            } else if (t < 60) {
                double u = ease(40, 60, t);
                Vec3 at = mid.add(fwd.scale(6 + 2 * u)).add(right.scale(-2)).add(0, .4, 0);
                return look(clear(p, mid, at).add(rx, ry, 0), mid.add(0, 4 + 8 * u, 0), 0, true);
            } else if (t < 150) {
                double a = toRadians(40 * ease(60, 150, t));
                Vec3 dir = fwd.scale(cos(a)).add(right.scale(sin(a)));
                Vec3 subject = foot.add(0, ease(70, 112, t) * 1.0 + .5, 0);
                Vec3 at = subject.add(dir.scale(4.2)).add(0, .8, 0);
                return look(clear(p, subject, at).add(rx, ry, 0), subject, sin(t * 1.9) * 2.5 * jitter, true);
            } else if (t < 200) {
                Vec3 face = p.getEyePosition(pt);
                double push = ease(150, 200, t);
                Vec3 eyeR = face.add(fwd.scale(.27)).add(right.scale(.11));
                Vec3 at = eyeR.add(fwd.scale(.75 - .3 * push)).add(right.scale(.05)).add(0, .02, 0);
                return look(at, eyeR, 0, true);
            } else {
                double u = ease(200, KiServer.CUTSCENE, t);
                Vec3 subject = foot.add(0, 1.1, 0);
                Vec3 at = subject.add(fwd.scale(3.6 + .6 * u)).add(right.scale(.6)).add(0, .1, 0);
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
                Vec3 at = foot.add(fwd.scale(-9 - 6 * u)).add(right.scale(5)).add(0, 1 + 3 * u, 0);
                return look(clear(p, subject, at), subject.lerp(sphere, .55 + .25 * u), sin(t * .05) * 2, true);
            } else if (t < KiServer.BOMB_THROW) {
                Vec3 subject = p.getEyePosition(pt);
                Vec3 at = subject.add(fwd.scale(-2.6)).add(right.scale(1.1)).add(0, .5, 0);
                return look(clear(p, subject, at), target, 0, true);
            } else if (t < KiServer.BOMB_IMPACT) {
                Vec3 run = target.subtract(sphere);
                Vec3 back = run.lengthSqr() < 1e-4 ? fwd : run.normalize();
                Vec3 at = sphere.subtract(back.scale(bombRadius(t) * 2.4 + 6)).add(0, 5, 0);
                return look(at, target, 0, true);
            } else {
                double u = ease(KiServer.BOMB_IMPACT, KiServer.BOMB_IMPACT + 34, t);
                Vec3 subject = foot.add(0, 1.6, 0);
                Vec3 at = subject.add(fwd.scale(-4)).add(0, 3, 0);
                double quake = shake * (1 - u) * 1.5;
                return look(clear(p, subject, at).add(sin(t * 3.1) * .12 * quake, cos(t * 2.7) * .12 * quake, 0), target, sin(t * 2) * 3 * quake, true);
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
        var bomb = bombs.get(id);
        if (bomb != null) {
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

    /** Whole-body moves about the hips: lying in the crater, getting up, and each dodge. */
    public static void flip(AbstractClientPlayer p, PoseStack stack, float pt) {
        var ins = instincts.get(p.getId());
        if (ins != null && ins.age(pt) < 112) {
            double up = ease(70, 112, ins.age(pt));
            double lie = 1 - up;
            stack.translate(0, .25 * lie, 0);
            stack.mulPose(Axis.XP.rotationDegrees((float) (-90 * lie)));
            return;
        }
        var d = dodges.get(p.getId());
        if (d == null) return;
        double t = d.age(pt);
        if (t >= 9) return;
        double k = sin(PI * t / 9), pivot = p.getBbHeight() * .5;
        switch (d.f.data()) {
            case 0 -> stack.mulPose(Axis.XP.rotationDegrees((float) (-38 * k)));
            case 1 -> stack.mulPose(Axis.ZP.rotationDegrees((float) (-24 * k)));
            case 2 -> stack.mulPose(Axis.ZP.rotationDegrees((float) (24 * k)));
            case 3 -> { stack.translate(0, -.55 * k, 0); stack.mulPose(Axis.XP.rotationDegrees((float) (22 * k))); }
            case 4 -> stack.mulPose(Axis.YP.rotationDegrees((float) (360 * ease(0, 9, t))));
            case 5 -> { stack.translate(0, pivot, 0); stack.mulPose(Axis.XP.rotationDegrees((float) (-360 * ease(0, 9, t)))); stack.translate(0, -pivot, 0); }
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
            for (int f : new int[]{44, 62, 70, 78, 86, 94, 102, 110}) if (t >= f) white = max(white, .85 * (1 - ease(f, f + 4, t)));
            white = max(white, ease(116, 122, t) * (1 - ease(146, 156, t)));
            if (t >= 198) white = max(white, .9 * (1 - ease(198, 206, t)));
        }
        for (var c : marks) if (c.f.kind() == net.godwand.neoforge.crimson.CrimsonNet.Kind.KI_BOMB_HIT
                && c.f.pos().distanceTo(mc.player.position()) < 160) white = max(white, .9 * (1 - ease(0, 24, c.age(pt))));
        if (white > .003) g.fill(0, 0, g.guiWidth(), g.guiHeight(), argb(0xffffff, white));
        var ch = charges.get(mc.player.getId());
        if (ch != null && GodWandConfig.CLIENT.skillHud) {
            int level = (int) min(10, ch.age(pt) * 10 / ch.f.data());
            g.drawCenteredString(mc.font, net.godwand.item.GodWandItem.chargeMeter(level, 10), g.guiWidth() / 2, g.guiHeight() / 2 + 16, -1);
        }
    }
}
