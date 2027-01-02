package net.godwand.neoforge.client.crimson;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.client.DomainEvents.RenderLevelStageEvent;
import net.godwand.client.DomainGuides;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.skill.DisintegrationServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.*;

import static java.lang.Math.*;

/**
 * Disintegration Client — mathematically synced to the real RMS waveform of disintegration.ogg (30.04s / 600t):
 *   0-30t   (0.0-1.5s)   : "DISINTEGRATION!" voice call + caster close-up
 *   30-50t  (1.5-2.5s)   : BIG burst (rms 0.49) -> ground sanctuary seal slams open
 *   50-140t (2.5-7.0s)   : 7 full-color bloomed rune magic circles stack upward
 *   140-200t (7.0-10.0s) : Quiet shimmer -> 6 interlocking glowing chains wrap & bind the arena
 *   200-230t (10.0-11.5s): Swell -> REAL blocks crack loose, glow & lift off the ground
 *   230t    (11.5s)      : PEAK DROP (rms 0.547!) -> B/W impact frame + COLOSSAL BEAM TO BEDROCK
 *   230-410t (11.5-20.5s): Flying blocks spin, heat white-hot, shrink & shatter into particles
 *   410-600t (20.5-30.0s): Calm -> aftershock rumble (470t) -> fade & smooth ease back
 */
public final class DisintegrationClient {
    private static final ResourceLocation WHEEL_ICON = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/gui/disintegration_wheel.png");
    private static final ResourceLocation TEX_CROWN = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/fx/disintegration_circle_crown.png");
    private static final ResourceLocation TEX_RUNE = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/fx/disintegration_circle_rune.png");
    private static final ResourceLocation TEX_SEAL = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/fx/disintegration_circle_seal.png");
    private static final ResourceLocation TEX_WAVE = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/fx/disintegration_circle_wave.png");
    private static final ResourceLocation SND_DISINTEGRATION = ResourceLocation.fromNamespaceAndPath(
            "godwand", "disintegration");

    private static final int SKY_TOP     = 0x260A0B;
    private static final int SKY_MID     = 0x5C1B18;
    private static final int SKY_HORIZ   = 0x9E4322;
    private static final int GOLD_SOLAR  = 0xFFD966;
    private static final int AMBER_FIRE  = 0xFF942E;
    private static final int BLOOM_GOLD  = 0xFFBB33;
    private static final int IVORY_HOT   = 0xFFF4CE;
    private static final int CRIMSON_RED = 0xFF4F38;
    private static final int CHAIN_LIGHT = 0xFFEAC2;
    private static final int CORE_WHITE  = 0xFFFFFF;

    private static final Minecraft mc = Minecraft.getInstance();
    private static final Map<Integer, Cast> casts = new LinkedHashMap<>();
    private static boolean skipCutscene;
    private static int tickCount;

    /** Real sampled surface block that lifts, spins, glows white-hot, shrinks & shatters into particles. */
    private static final class DebrisBlock {
        final Vec3 origin;
        final int rgb;
        final double delay;
        final double life;
        final double riseSpeed;
        final double spiralDir;
        final double spinSpeed;
        final double wobble;
        final float baseScale;

        DebrisBlock(Vec3 origin, int rgb, Random rng) {
            this.origin = origin;
            this.rgb = rgb;
            this.delay = rng.nextDouble() * 90.0;       // staggered peeling across CONVERGE & BEAM
            this.life = 58.0 + rng.nextDouble() * 52.0; // time until completely disintegrated
            this.riseSpeed = 0.24 + rng.nextDouble() * 0.42;
            this.spiralDir = rng.nextBoolean() ? 1.0 : -1.0;
            this.spinSpeed = 0.08 + rng.nextDouble() * 0.14;
            this.wobble = rng.nextDouble() * PI * 2.0;
            this.baseScale = 0.48f + rng.nextFloat() * 0.36f;
        }
    }

    private static final class Cast {
        final int sourceId;
        final boolean isLocal;
        boolean casting;
        int startTick;
        Vec3 target;
        Vec3 casterPos;
        float yaw;
        float radius;
        int maxRange;
        boolean debrisSampled;
        int subjectId = -1;
        boolean subjectPicked;
        Vec3 subjectPos;
        final List<DebrisBlock> debris = new ArrayList<>();
        final List<SoundInstance> activeSounds = new ArrayList<>();

        Cast(Fx f, int now) {
            sourceId = f.source();
            isLocal = mc.player != null && f.source() == mc.player.getId();
            casting = f.kind() == Kind.DISINTEGRATION_CAST;
            startTick = now - f.age();
            target = f.pos();
            casterPos = casting ? f.look() : (mc.player != null ? mc.player.position() : f.pos());
            yaw = f.angle();
            radius = max(4f, f.width());
            maxRange = f.data() > 0 ? f.data() : GodWandConfig.SERVER.disintegrationRange;
        }

        double age(float pt) { return (tickCount - startTick) + pt; }

        void sampleDebris() {
            if (debrisSampled || mc.level == null) return;
            debrisSampled = true;
            Random rng = new Random(sourceId * 7919L + target.hashCode());
            int maxCount = 130;
            double r = radius;
            for (int tries = 0; tries < 420 && debris.size() < maxCount; tries++) {
                double ang = rng.nextDouble() * PI * 2.0;
                double dist = sqrt(rng.nextDouble()) * r;
                int x = Mth.floor(target.x + cos(ang) * dist);
                int z = Mth.floor(target.z + sin(ang) * dist);
                int startY = Mth.floor(target.y) + 8;
                for (int y = startY; y >= Mth.floor(target.y) - 10; y--) {
                    BlockPos bp = new BlockPos(x, y, z);
                    if (!mc.level.hasChunkAt(bp)) break;
                    BlockState st = mc.level.getBlockState(bp);
                    if (st.isAir()) continue;
                    int col = st.getMapColor(mc.level, bp).col;
                    if (col == 0) col = 0x8A7F70;
                    debris.add(new DebrisBlock(new Vec3(x + 0.5, y + 0.5, z + 0.5), col, rng));
                    break;
                }
            }
        }

        void stopAllSounds() {
            if (activeSounds.isEmpty()) return;
            var mgr = mc.getSoundManager();
            for (SoundInstance s : activeSounds) mgr.stop(s);
            activeSounds.clear();
        }
    }

    private DisintegrationClient() {}

    public static void receive(Fx f) {
        if (f.kind() == Kind.DISINTEGRATION_CANCEL) {
            var removed = casts.remove(f.source());
            if (removed != null) {
                removed.stopAllSounds();
                if (removed.isLocal) skipCutscene = false;
            }
            return;
        }
        if (f.kind() == Kind.DISINTEGRATION_AIM) {
            var old = casts.put(f.source(), new Cast(f, tickCount));
            if (old != null) old.stopAllSounds();
            if (mc.player != null && f.source() == mc.player.getId()) skipCutscene = false;
            return;
        }
        if (f.kind() == Kind.DISINTEGRATION_CAST) {
            var old = casts.put(f.source(), new Cast(f, tickCount));
            if (old != null) old.stopAllSounds();
            var c = casts.get(f.source());
            c.sampleDebris();
            if (c.isLocal) skipCutscene = false;
            if (shouldHear(c)) playMainTrack(c);
        }
    }

    public static void reset() {
        for (Cast c : casts.values()) c.stopAllSounds();
        casts.clear();
        skipCutscene = false;
        tickCount = 0;
    }

    public static void tick() {
        if (mc.level == null || mc.player == null) { reset(); return; }
        if (mc.isPaused()) return;
        tickCount++;
        var it = casts.entrySet().iterator();
        while (it.hasNext()) {
            var c = it.next().getValue();
            if (c.casting) {
                double age = c.age(0);
                if (age >= DisintegrationServer.CAST_TICKS) {
                    c.stopAllSounds();
                    it.remove();
                    continue;
                }
                if (!c.debrisSampled) c.sampleDebris();
                spawnDisintegrationParticles(c, age);
            } else if (c.isLocal && !DisintegrationServer.equipped(mc.player)) {
                c.stopAllSounds();
                it.remove();
            }
        }
    }

    /** Spawns real Minecraft dust/glow/spark particles tearing off lifted blocks & inside the beam. */
    private static void spawnDisintegrationParticles(Cast c, double age) {
        if (mc.level == null) return;
        var rng = mc.level.random;
        if (age >= DisintegrationServer.CONVERGE_START && age <= DisintegrationServer.BEAM_END + 20) {
            boolean beam = age >= DisintegrationServer.BEAM_START;
            int burst = beam ? 22 : 8;
            for (int i = 0; i < burst; i++) {
                double ang = rng.nextDouble() * PI * 2.0;
                double dist = sqrt(rng.nextDouble()) * c.radius * 1.1;
                double px = c.target.x + cos(ang) * dist;
                double pz = c.target.z + sin(ang) * dist;
                double py = c.target.y + (beam ? rng.nextDouble() * 48.0 - 4.0 : rng.nextDouble() * 4.0);
                mc.level.addParticle(
                        i % 3 == 0 ? ParticleTypes.END_ROD : i % 3 == 1 ? ParticleTypes.FLAME : ParticleTypes.FIREWORK,
                        px, py, pz,
                        (rng.nextDouble() - 0.5) * 0.25,
                        0.18 + rng.nextDouble() * 0.48,
                        (rng.nextDouble() - 0.5) * 0.25);
            }
        }
        // Extra bursts directly off each actively disintegrating block
        if (age >= DisintegrationServer.CONVERGE_START && age <= DisintegrationServer.BEAM_END + 40) {
            int spawned = 0;
            for (DebrisBlock d : c.debris) {
                double bt = age - (DisintegrationServer.CONVERGE_START + d.delay);
                if (bt < 0 || bt > d.life || spawned >= 16) continue;
                double k = bt / d.life;
                if (k > 0.25 && rng.nextFloat() < 0.45f) {
                    Vec3 p = debrisPos(c, d, bt);
                    mc.level.addParticle(
                            k > 0.65 ? ParticleTypes.END_ROD : ParticleTypes.WAX_OFF,
                            p.x, p.y, p.z,
                            (rng.nextDouble() - 0.5) * 0.18,
                            0.12 + rng.nextDouble() * 0.26,
                            (rng.nextDouble() - 0.5) * 0.18);
                    spawned++;
                }
            }
        }
    }

    private static boolean shouldHear(Cast c) {
        return mc.player != null && (c.isLocal || mc.player.position().distanceToSqr(c.target) < 256.0 * 256.0);
    }

    private static void playMainTrack(Cast c) {
        float gain = GodWandConfig.CLIENT.soundVolume;
        if (gain <= 0.01f) return;
        SoundInstance si = new SimpleSoundInstance(
                SND_DISINTEGRATION, SoundSource.PLAYERS, gain, 1.0f, RandomSource.create(),
                false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true);
        c.activeSounds.add(si);
        mc.getSoundManager().play(si);
    }

    public static boolean active() { return !casts.isEmpty(); }

    public static boolean localAiming() {
        if (mc.player == null) return false;
        var c = casts.get(mc.player.getId());
        return c != null && !c.casting;
    }

    public static boolean cutscene() {
        if (mc.player == null || skipCutscene || !GodWandConfig.CLIENT.cutscenes()) return false;
        var c = casts.get(mc.player.getId());
        return c != null && c.casting && c.age(0) < DisintegrationServer.CAST_TICKS;
    }

    /** True while the given player is casting Disintegration (hides their held wand since this skill uses hands only). */
    public static boolean hidingWand(Entity e) {
        if (e == null || !GodWandConfig.CLIENT.cutscenes()) return false;
        var c = casts.get(e.getId());
        return c != null && c.casting && c.age(0) < DisintegrationServer.CAST_TICKS;
    }

    public static boolean skipCamera() {
        if (!cutscene()) return false;
        skipCutscene = true;
        return true;
    }

    /** 0..1 dissolve progress for a mob currently crumbling inside the Disintegration beam. */
    public static double dissolve(Entity e, float pt) {
        if (casts.isEmpty() || mc.level == null || !(e instanceof LivingEntity l) || !l.isAlive() || e.isSpectator()) return 0;
        double most = 0;
        for (Cast c : casts.values()) {
            if (!c.casting || e.getId() == c.sourceId) continue;
            double t = c.age(pt);
            if (t < DisintegrationServer.BEAM_START || t > DisintegrationServer.KILL_TICK + 10) continue;
            Vec3 d = e.position().subtract(c.target);
            if (d.horizontalDistance() > c.radius || d.y < -12 || d.y > DisintegrationServer.BEAM_TOP) continue;
            most = max(most, clamp01((t - DisintegrationServer.BEAM_START) / (double) (DisintegrationServer.KILL_TICK - DisintegrationServer.BEAM_START)));
        }
        return most;
    }

    /** 0..1 dissolve progress for a lifted BlockDisplay crumbling inside the Disintegration cylinder. */
    public static double dissolveBlock(Entity e, float pt) {
        if (casts.isEmpty() || mc.level == null || e == null || e.isRemoved()) return 0;
        for (Cast c : casts.values()) {
            if (!c.casting) continue;
            double t = c.age(pt);
            if (t < DisintegrationServer.CONVERGE_START || t > DisintegrationServer.BEAM_END + 100) continue;
            Vec3 d = e.position().subtract(c.target);
            if (d.horizontalDistance() > c.radius + 4.0 || d.y < -16 || d.y > DisintegrationServer.BEAM_TOP) continue;
            double start = 10.0 + (Math.abs(e.getId() * 31) % 42);
            return clamp01(((e.tickCount + pt) - start) / 76.0);
        }
        return 0;
    }

    /** How strongly a mob trapped inside the Disintegration cylinder raises its arms/glows (0..1, mirrors KiClient.giving). */
    public static double trapped(Entity e, float pt) {
        if (casts.isEmpty() || mc.level == null || !(e instanceof LivingEntity l) || !l.isAlive() || e.isSpectator()) return 0;
        double most = 0;
        for (Cast c : casts.values()) {
            if (!c.casting || e.getId() == c.sourceId) continue;
            double t = c.age(pt);
            if (t < DisintegrationServer.CHAINS_START || t > DisintegrationServer.BEAM_END) continue;
            Vec3 d = e.position().subtract(c.target);
            if (d.horizontalDistance() > c.radius || d.y < -12 || d.y > DisintegrationServer.BEAM_TOP) continue;
            double fade = ease(DisintegrationServer.CHAINS_START, DisintegrationServer.CHAINS_START + 20, t)
                    * (1.0 - ease(DisintegrationServer.BEAM_END - 20, DisintegrationServer.BEAM_END, t));
            most = max(most, fade);
        }
        return most;
    }

    /** Degrees a trapped mob turns to face the center annihilation beam. */
    public static float turnToCenter(LivingEntity e, float pt) {
        Vec3 from = e.getPosition(pt);
        Vec3 to = null;
        double best = Double.MAX_VALUE;
        for (Cast c : casts.values()) {
            if (!c.casting || e.getId() == c.sourceId) continue;
            double d = c.target.distanceToSqr(from);
            if (d < best) { best = d; to = c.target; }
        }
        if (to == null) return 0;
        return Mth.wrapDegrees((float) toDegrees(atan2(from.x - to.x, to.z - from.z)) - Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
    }

    /** Picks a trapped mob inside the cylinder (villagers/animals first, like World Sphere's chooseGiver) for the close-up shot. */
    private static void chooseSubject(Cast c) {
        if (c.subjectPicked || mc.level == null) return;
        c.subjectPicked = true;
        double r = c.radius;
        AABB box = new AABB(c.target.x - r, c.target.y - 10, c.target.z - r,
                c.target.x + r, c.target.y + 40, c.target.z + r);
        List<LivingEntity> near = mc.level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator() && e.getId() != c.sourceId);
        if (near.isEmpty()) return;
        near.sort(Comparator.comparingDouble(e ->
                e.distanceToSqr(c.target) + (e instanceof net.minecraft.world.entity.npc.AbstractVillager ? 0 : 120) + (e.isBaby() ? 150 : 0)));
        LivingEntity pick = near.get(0);
        c.subjectId = pick.getId();
        c.subjectPos = pick.position();
    }

    private static Vec3 subjectFocus(Cast c, float delta) {
        if (c.subjectId >= 0 && mc.level != null) {
            Entity e = mc.level.getEntity(c.subjectId);
            if (e != null && e.isAlive()) {
                c.subjectPos = e.getPosition(delta);
            }
        }
        return c.subjectPos != null ? c.subjectPos : c.target;
    }

    /** Camera mathematically locked to the exact RMS waveform beats of disintegration.ogg. */
    public static CrimsonClient.View camera(Entity entity, float delta) {
        if (mc.player == null || entity != mc.player || !cutscene()) return null;
        var c = casts.get(mc.player.getId());
        if (c == null || !c.casting) return null;

        double t = c.age(delta);
        if (t < 0 || t >= DisintegrationServer.CAST_TICKS) return null;

        Vec3 target = c.target;
        Vec3 caster = c.casterPos.add(0, 1.4, 0);
        Vec3 toTarget = target.subtract(caster);
        double horizDist = max(1.0, toTarget.horizontalDistance());
        Vec3 fwd = new Vec3(toTarget.x / horizDist, 0, toTarget.z / horizDist);
        double baseAng = atan2(-fwd.z, -fwd.x);
        double r = c.radius;

        double midDist = max(r * 3.8, 72.0);
        double wideDist = max(r * 4.8, 96.0);

        Vec3 pos;
        Vec3 look;
        float roll = 0f;

        if (t < DisintegrationServer.INCANT_END) {
            // 0.0-1.5s: "DISINTEGRATION!" close-up orbit around caster
            double k = ease(0, DisintegrationServer.INCANT_END, t);
            double ang = baseAng + PI * 0.72 - k * 0.75;
            pos = caster.add(cos(ang) * (4.2 + k * 1.4), -0.25 + k * 0.65, sin(ang) * (4.2 + k * 1.4));
            look = caster.add(0, 0.25, 0);
            roll = (float) (sin(k * PI) * -1.8);
        } else if (t < DisintegrationServer.CIRCLES_FULL) {
            // 1.5-7.0s: Sweeping rising shot as seal slams open & 7 circles stack vertically
            double k = ease(DisintegrationServer.INCANT_END, DisintegrationServer.CIRCLES_FULL, t);
            double ang = baseAng - 0.8 + k * 1.25;
            double dist = midDist * (0.82 + 0.18 * k);
            pos = new Vec3(target.x + cos(ang) * dist, target.y + 8.0 + k * 54.0, target.z + sin(ang) * dist);
            look = target.add(0, 10.0 + k * 48.0, 0);
        } else if (t < DisintegrationServer.CHAINS_START + 35) {
            // 7.0-8.75s: Spiraling descent around the 6 interlocking chains binding the arena
            double k = ease(DisintegrationServer.CIRCLES_FULL, DisintegrationServer.CHAINS_START + 35, t);
            double ang = baseAng + 0.45 + k * 0.85;
            double dist = midDist * 0.90;
            pos = new Vec3(target.x + cos(ang) * dist, target.y + 62.0 - k * 44.0, target.z + sin(ang) * dist);
            look = target.add(0, 58.0 - k * 44.0, 0);
            roll = (float) (sin(k * PI) * 1.4);
        } else if (t < DisintegrationServer.KILL_TICK) {
            // 8.75-15.75s: STEADY, ULTRA-CLEAR CLOSE-UP locked directly on ONE single mob crumbling into big crisp particles!
            chooseSubject(c);
            Vec3 focus = subjectFocus(c, delta);
            boolean hasMob = c.subjectId >= 0;
            double closeDist = hasMob ? 3.8 : 11.5;
            double k = ease(DisintegrationServer.CHAINS_START + 35, DisintegrationServer.KILL_TICK, t);
            double ang = baseAng + 1.35 + k * 0.38;
            double camY = hasMob ? 1.25 + k * 0.35 : 2.6 + k * 2.2;
            pos = focus.add(cos(ang) * (closeDist + k * 0.6), camY, sin(ang) * (closeDist + k * 0.6));
            look = focus.add(hasMob ? cos(ang + PI * 0.5) * 0.35 : 0, hasMob ? 1.15 : 2.8, hasMob ? sin(ang + PI * 0.5) * 0.35 : 0);
        } else if (t < DisintegrationServer.BEAM_END) {
            // 15.75-20.5s: ONLY AFTER mobs & blocks turn to dust, smoothly pull FAR BACK to the colossal beam!
            double k = ease(DisintegrationServer.KILL_TICK, DisintegrationServer.BEAM_END, t);
            double pull = smooth(0.0, 0.28, k);
            Vec3 focus = subjectFocus(c, delta);
            double startDist = c.subjectId >= 0 ? 9.0 : 15.7;
            double ang = baseAng + 2.02 + k * 0.68;
            double dist = startDist + pull * (wideDist - startDist);
            Vec3 nearPos = focus.add(cos(ang) * dist, 3.0 + pull * 36.0, sin(ang) * dist);
            Vec3 farPos = new Vec3(target.x + cos(ang) * dist, target.y + 38.0 + k * 8.0, target.z + sin(ang) * dist);
            pos = lerpVec(nearPos, farPos, pull);
            look = lerpVec(focus.add(0, 3.2, 0), target.add(0, 22.0, 0), pull);
            double bt = t - DisintegrationServer.BEAM_START;
            double shake = exp(-bt * 0.05) * 1.2 * GodWandConfig.CLIENT.cameraShake;
            pos = pos.add(sin(bt * 2.0) * shake * 0.45, cos(bt * 2.5) * shake * 0.35, sin(bt * 1.4 + 0.9) * shake * 0.45);
        } else {
            // 20.5-30.0s: Calm -> aftershock pulse at 470t -> serene ease back to caster
            double k = ease(DisintegrationServer.BEAM_END, DisintegrationServer.CAST_TICKS, t);
            double ang = baseAng + 2.70;
            Vec3 from = new Vec3(target.x + cos(ang) * wideDist, target.y + 46.0, target.z + sin(ang) * wideDist);
            double at = t - DisintegrationServer.AFTERSHOCK_TICK;
            if (at >= 0 && at < 25) {
                double s = exp(-at * 0.14) * 1.15 * GodWandConfig.CLIENT.cameraShake;
                from = from.add(sin(at * 2.3) * s, cos(at * 2.9) * s * 0.7, 0);
            }
            Vec3 endPos = mc.player.getEyePosition(delta).subtract(mc.player.getLookAngle().scale(4.0));
            pos = lerpVec(from, endPos, k);
            look = lerpVec(target.add(0, 20.0, 0), target.add(0, 4.0, 0), k);
        }

        Vec3 dir = look.subtract(pos);
        float yaw = (float) toDegrees(atan2(-dir.x, dir.z));
        float pitch = (float) -toDegrees(atan2(dir.y, max(1e-5, dir.horizontalDistance())));
        return new CrimsonClient.View(pos, yaw, pitch, roll, true);
    }

    public static void hud(GuiGraphics g) {
        if (mc.player == null) return;
        var c = casts.get(mc.player.getId());
        if ((c == null || !c.casting) && !mc.options.hideGui && DisintegrationServer.equipped(mc.player)) {
            DomainGuides.draw(g, mc, 0);
        }
        if (c == null) return;
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();

        if (!c.casting) {
            g.drawCenteredString(mc.font, Component.translatable("hud.godwand.disintegration.aim", c.maxRange), w / 2, h - 54, 0xFFFFE082);
            return;
        }

        double t = c.age(mc.getTimer().getGameTimeDeltaPartialTick(false));
        if (cutscene()) {
            int bar = (int) (h * 0.095 * smooth(0, 10, t) * (1.0 - smooth(DisintegrationServer.CAST_TICKS - 24, DisintegrationServer.CAST_TICKS, t)));
            if (bar > 0) {
                g.fill(0, 0, w, bar, 0xF0060204);
                g.fill(0, h - bar, w, h, 0xF0060204);
            }
            String line;
            int col;
            if (t < 38) {
                line = "✦  DISINTEGRATION  ✦";
                col = 0xFFFFFFFF;
            } else if (t >= 140 && t < 228) {
                line = "O Spirit of Light, reduce all to nothingness...";
                col = 0xFFFFE599;
            } else {
                line = Component.translatable("hud.godwand.disintegration.cast").getString();
                col = 0xAAFFEAB0;
            }
            g.drawCenteredString(mc.font, line, w / 2, h - max(18, bar / 2 + 4), col);
        }

        // B/W manga impact frame right before the 11.50s (t=230) peak drop!
        if (GodWandConfig.CLIENT.impactFrames && t >= DisintegrationServer.BEAM_START - 3 && t < DisintegrationServer.BEAM_START) {
            g.fill(0, 0, w, h, t < DisintegrationServer.BEAM_START - 1.5 ? 0xE6000000 : 0xE6FFFFFF);
        }
        // Brief crisp ignition flash (kept gentle so the close-up disintegration stays crystal clear!)
        double bt = t - DisintegrationServer.BEAM_START;
        if (bt >= 0 && bt < 8) {
            float flash = (float) pow(1.0 - bt / 8.0, 2.2) * 0.28f;
            g.fill(0, 0, w, h, ((int) (flash * 255) << 24) | 0xFFF7E0);
        }
        // Subtle aftershock pulse flash at t=470 (23.5s)
        double at = t - DisintegrationServer.AFTERSHOCK_TICK;
        if (at >= 0 && at < 12) {
            float flash = (float) pow(1.0 - at / 12.0, 2.2) * 0.22f;
            g.fill(0, 0, w, h, ((int) (flash * 255) << 24) | 0xFFE0A3);
        }
    }

    public static void render(RenderLevelStageEvent event) {
        if (casts.isEmpty() || mc.level == null || mc.player == null) return;
        float pt = event.partial();
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f m = event.getModelViewMatrix();

        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);

        // Pass 1: Crimson-amber storm sky dome
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder skyBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean hasSky = false;
        for (Cast c : casts.values()) {
            if (!c.casting) continue;
            double t = c.age(pt);
            if (t < 0 || t > DisintegrationServer.CAST_TICKS) continue;
            double skyAlpha = smooth(20, 65, t) * (1.0 - smooth(DisintegrationServer.FADE_START + 60, DisintegrationServer.CAST_TICKS, t));
            if (skyAlpha > 0.01) {
                emitSkyDome(skyBuf, m, c.target.subtract(cam), 260.0, (float) (skyAlpha * 0.84));
                hasSky = true;
            }
        }
        flushBuffer(skyBuf, hasSky);

        // Pass 1b: Crisp, depth-tested, face-shaded 3D mob break-apart cubes (ZERO inside-out mush!)
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        BufferBuilder ashBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean hasAsh = false;
        Vec3 camLook = Vec3.directionFromRotation(event.getCamera().getXRot(), event.getCamera().getYRot());
        Vec3 camRight = camLook.cross(new Vec3(0, 1, 0));
        camRight = camRight.lengthSqr() > 1e-4 ? camRight.normalize() : new Vec3(1, 0, 0);
        for (Cast c : casts.values()) {
            if (!c.casting) continue;
            double t = c.age(pt);
            if (t < DisintegrationServer.BEAM_START || t > DisintegrationServer.KILL_TICK + 28) continue;
            if (emitMobAshDispersion(ashBuf, m, c, t, cam, camRight, pt)) hasAsh = true;
        }
        flushBuffer(ashBuf, hasAsh);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        // Pass 2: Double-bloomed 512x512 full-color rune-inscribed magic circles (additive blend!)
        // Real textured Minecraft BlockDisplay clones are animated server-side (Earth Drill style).
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

        drawTexturedLayer(m, cam, pt, TEX_SEAL, 0);
        drawTexturedLayer(m, cam, pt, TEX_WAVE, 3);
        drawTexturedLayer(m, cam, pt, TEX_RUNE, 1);
        drawTexturedLayer(m, cam, pt, TEX_CROWN, 2);

        // Pass 4: Untextured additive geometry (chains, disintegration shards, mob glow, beam, shockwaves)
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean hasVerts = false;
        for (Cast c : casts.values()) {
            if (!c.casting) {
                if (c.isLocal && DisintegrationServer.equipped(mc.player)) {
                    Vec3 aim = DisintegrationServer.targetGround(mc.player, mc.player.getEyePosition(pt), mc.player.getViewVector(pt));
                    float pulse = 0.80f + 0.20f * (float) sin((tickCount + pt) * 0.22);
                    emitCylinder(buf, m, aim.subtract(cam), 0.24, 38.0, IVORY_HOT, 0.58f * pulse, 8);
                    hasVerts = true;
                }
                continue;
            }
            double t = c.age(pt);
            if (t < 0 || t > DisintegrationServer.CAST_TICKS) continue;
            emitGeometry(buf, m, c, t, cam, pt);
            hasVerts = true;
        }
        flushBuffer(buf, hasVerts);

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** Renders 180 crisp, depth-sorted, face-shaded 3D cubes peeling off ONE mob across the screen (camRight). */
    private static boolean emitMobAshDispersion(BufferBuilder buf, Matrix4f m, Cast c, double t, Vec3 cam, Vec3 camRight, float pt) {
        if (mc.level == null) return false;
        chooseSubject(c);
        Entity target = c.subjectId >= 0 ? mc.level.getEntity(c.subjectId) : null;
        if (!(target instanceof LivingEntity ent) || !ent.isAlive()) return false;

        double progress = clamp01((t - DisintegrationServer.BEAM_START) / (double) (DisintegrationServer.KILL_TICK - DisintegrationServer.BEAM_START));
        double after = t > DisintegrationServer.KILL_TICK ? clamp01((t - DisintegrationServer.KILL_TICK) / 28.0) : 0.0;
        Vec3 base = ent.getPosition(pt).subtract(cam);
        double w = max(0.55, ent.getBbWidth() * 0.72);
        double h = max(1.25, ent.getBbHeight());
        // Light golden-white dust motes trailing behind the real UV-mapped shattering mob model tiles
        int count = 48;
        long seed = ent.getId() * 2654435761L;
        boolean drew = false;
        for (int i = 0; i < count; i++) {
            double h1 = hash(seed + i * 31L);
            double h2 = hash(seed + i * 97L + 13L);
            double h3 = hash(seed + i * 193L + 29L);
            double peelOrder = 0.65 * (1.0 - h2) + 0.35 * (1.0 - h1);
            double localK = clamp01((progress - peelOrder * 0.58) / 0.44 + after * 0.55);
            if (localK <= 0.12 || localK >= 1.0) continue;
            double lx = (h1 - 0.5) * w * 1.05;
            double ly = h2 * h;
            double lz = (h3 - 0.5) * w * 1.05;
            double accel = localK * localK;
            double along = accel * (1.8 + h1 * 3.0);
            double up = accel * (0.65 + h2 * 1.85) + sin(localK * PI + h3 * 6.0) * 0.10;
            Vec3 pos = base.add(lx + camRight.x * along, ly + up, lz + camRight.z * along);
            float size = (float) ((0.028 + (i % 3) * 0.010) * (1.0 - localK * 0.55));
            float alpha = (float) (smooth(0.12, 0.25, localK) * (1.0 - smooth(0.72, 1.0, localK)));
            if (alpha <= 0.03f) continue;
            int rgb = i % 2 == 0 ? GOLD_SOLAR : CORE_WHITE;
            emitShadedCube(buf, m, pos, size, localK * 7.2 + h1 * 6.0, localK * 5.0 + h2 * 6.0, rgb, alpha);
            drew = true;
        }
        return drew;
    }

    /** Solid 3D tumbling cube with CCW outward faces & per-face directional shading so every piece reads razor-sharp. */
    private static void emitShadedCube(BufferBuilder buf, Matrix4f m, Vec3 c, float h, double ax, double ay, int rgb, float a) {
        double cx = cos(ax), sx = sin(ax), cy = cos(ay), sy = sin(ay);
        float[][] pts = {
                {-h, -h, -h}, { h, -h, -h}, { h,  h, -h}, {-h,  h, -h},
                {-h, -h,  h}, { h, -h,  h}, { h,  h,  h}, {-h,  h,  h}
        };
        float[][] r = new float[8][3];
        for (int i = 0; i < 8; i++) {
            double x = pts[i][0], y = pts[i][1], z = pts[i][2];
            double y1 = y * cx - z * sx, z1 = y * sx + z * cx;
            double x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
            r[i][0] = (float) (c.x + x2);
            r[i][1] = (float) (c.y + y1);
            r[i][2] = (float) (c.z + z2);
        }
        int[][] faces = {{0,3,2,1},{4,5,6,7},{0,1,5,4},{2,3,7,6},{0,4,7,3},{1,2,6,5}};
        float[] shade = {0.82f, 0.90f, 0.65f, 1.00f, 0.78f, 0.86f};
        int rr = (rgb >> 16) & 255, gg = (rgb >> 8) & 255, bb = rgb & 255;
        for (int fi = 0; fi < 6; fi++) {
            float k = shade[fi];
            int shaded = (((int) (rr * k)) << 16) | (((int) (gg * k)) << 8) | ((int) (bb * k));
            int col = pack(shaded, a);
            for (int vi : faces[fi]) {
                buf.addVertex(m, r[vi][0], r[vi][1], r[vi][2]).setColor(col);
            }
        }
    }

    /** Approximates a mob's recognizable body color so breaking fragments clearly read as its own model. */
    private static int mobBodyColor(LivingEntity ent) {
        String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType()).getPath();
        if (id.contains("zombie")) return 0x5E8E4A;
        if (id.contains("creeper")) return 0x4BB843;
        if (id.contains("skeleton") || id.contains("stray")) return 0xDFDFD4;
        if (id.contains("villager") || id.contains("wandering_trader")) return 0x9C6B43;
        if (id.contains("pig")) return 0xF0A6A6;
        if (id.contains("sheep")) return 0xF2F2EE;
        if (id.contains("cow")) return 0x7A543E;
        if (id.contains("enderman")) return 0xA855F7;
        if (id.contains("spider")) return 0x8B2E2E;
        if (id.contains("slime")) return 0x67C958;
        if (id.contains("golem")) return 0xD8D2C5;
        if (id.contains("blaze")) return 0xFFBA26;
        if (id.contains("wither")) return 0x7B7D8C;
        return 0xFFE39A;
    }

    private static double hash(long x) {
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        x = x ^ (x >>> 31);
        return ((x >>> 11) & 0x1FFFFFFFFFFFFFL) / (double) 0x20000000000000L;
    }

    private static Vec3 debrisPos(Cast c, DebrisBlock d, double bt) {
        double yOff = bt * d.riseSpeed + sin(bt * 0.14 + d.wobble) * 0.6;
        Vec3 rel = d.origin.subtract(c.target);
        double ang = bt * 0.025 * d.spiralDir;
        double pull = 1.0 - smooth(0, d.life, bt) * 0.35;
        double rx = (rel.x * cos(ang) - rel.z * sin(ang)) * pull;
        double rz = (rel.x * sin(ang) + rel.z * cos(ang)) * pull;
        return new Vec3(c.target.x + rx, d.origin.y + yOff, c.target.z + rz);
    }

    /** Renders real blocks flying up, tumbling, heating white-hot, shrinking & shattering into voxel shards! */
    private static void emitDisintegratingBlocks(BufferBuilder buf, Matrix4f m, Cast c, double t, Vec3 cam) {
        for (DebrisBlock d : c.debris) {
            double bt = t - (DisintegrationServer.CONVERGE_START + d.delay);
            if (bt < 0 || bt > d.life) continue;
            double k = bt / d.life; // 0 = tearing loose, 1 = completely disintegrated
            Vec3 pos = debrisPos(c, d, bt).subtract(cam);
            // Shrink sharply as it gets disintegrated particle-by-particle
            float size = d.baseScale * (float) (k < 0.35 ? 1.0 : 1.0 - smooth(0.35, 1.0, k));
            if (size < 0.04f) continue;
            // Shift color from real block color -> glowing amber -> blinding white!
            int col = k < 0.45
                    ? lerpColor(d.rgb, AMBER_FIRE, smooth(0.1, 0.45, k))
                    : lerpColor(AMBER_FIRE, CORE_WHITE, smooth(0.45, 0.90, k));
            float alpha = (float) (1.0 - smooth(0.75, 1.0, k));
            emitTumblingCube(buf, m, pos, size * 0.5f, bt * d.spinSpeed, bt * d.spinSpeed * 0.7, pack(col, alpha));
        }
    }

    /** Tiny glowing dust cubes bursting outward from each disintegrating block (particle-by-particle effect). */
    private static void emitDisintegrationShards(BufferBuilder buf, Matrix4f m, Cast c, double t, Vec3 cam) {
        if (t < DisintegrationServer.CONVERGE_START || t > DisintegrationServer.BEAM_END + 60) return;
        for (DebrisBlock d : c.debris) {
            double bt = t - (DisintegrationServer.CONVERGE_START + d.delay);
            if (bt < 8 || bt > d.life + 18) continue;
            double k = clamp01((bt - 8) / d.life);
            Vec3 center = debrisPos(c, d, min(bt, d.life)).subtract(cam);
            for (int s = 0; s < 4; s++) {
                double sa = d.wobble + s * (PI * 0.5) + bt * 0.08 * d.spiralDir;
                double spread = k * (2.4 + (s % 2) * 1.4);
                Vec3 sp = center.add(cos(sa) * spread, k * 2.2 + sin(sa * 2) * 0.5, sin(sa) * spread);
                float a = (float) ((1.0 - k) * 0.95);
                int col = pack(s % 2 == 0 ? CORE_WHITE : GOLD_SOLAR, a);
                float hs = (float) ((1.0 - k * 0.6) * 0.14);
                emitTumblingCube(buf, m, sp, hs, sa, sa * 0.6, col);
            }
        }
    }

    private static void emitTumblingCube(BufferBuilder buf, Matrix4f m, Vec3 c, float h, double ax, double ay, int col) {
        double cx = cos(ax), sx = sin(ax), cy = cos(ay), sy = sin(ay);
        float[][] pts = {
                {-h, -h, -h}, { h, -h, -h}, { h,  h, -h}, {-h,  h, -h},
                {-h, -h,  h}, { h, -h,  h}, { h,  h,  h}, {-h,  h,  h}
        };
        float[][] r = new float[8][3];
        for (int i = 0; i < 8; i++) {
            double x = pts[i][0], y = pts[i][1], z = pts[i][2];
            double y1 = y * cx - z * sx, z1 = y * sx + z * cx;
            double x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
            r[i][0] = (float) (c.x + x2);
            r[i][1] = (float) (c.y + y1);
            r[i][2] = (float) (c.z + z2);
        }
        int[][] faces = {{0,1,2,3},{4,7,6,5},{0,4,5,1},{2,6,7,3},{0,3,7,4},{1,5,6,2}};
        for (int[] f : faces) {
            for (int vi : f) {
                buf.addVertex(m, r[vi][0], r[vi][1], r[vi][2]).setColor(col);
            }
        }
    }

    /** Renders every circle twice: soft wider amber-gold BLOOM halo + razor-sharp full-color core! */
    private static void emitBloomedCircle(BufferBuilder buf, Matrix4f m, Vec3 c, double r, double spin, float a) {
        emitTexCircle(buf, m, c.add(0, -0.05, 0), r * 1.13, spin, BLOOM_GOLD, a * 0.42f);
        emitTexCircle(buf, m, c, r, spin, CORE_WHITE, a);
    }

    private static void drawTexturedLayer(Matrix4f m, Vec3 cam, float pt, ResourceLocation tex, int kind) {
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        boolean drew = false;
        for (Cast c : casts.values()) {
            double r = c.radius;
            if (!c.casting) {
                if (kind == 0 && c.isLocal && DisintegrationServer.equipped(mc.player)) {
                    Vec3 aim = DisintegrationServer.targetGround(mc.player, mc.player.getEyePosition(pt), mc.player.getViewVector(pt));
                    float pulse = 0.80f + 0.20f * (float) sin((tickCount + pt) * 0.22);
                    emitBloomedCircle(buf, m, aim.subtract(cam).add(0, 0.16, 0), r * 1.18, (tickCount + pt) * 0.03, 0.92f * pulse);
                    drew = true;
                }
                continue;
            }
            double t = c.age(pt);
            if (t < 0 || t > DisintegrationServer.CAST_TICKS) continue;
            double converge = smooth(DisintegrationServer.CONVERGE_START, DisintegrationServer.BEAM_START, t);
            double globalFade = 1.0 - smooth(DisintegrationServer.FADE_START + 55, DisintegrationServer.CAST_TICKS, t);
            Vec3 base = c.target.subtract(cam);

            if (kind == 0) {
                double incA = smooth(0, 10, t) * (1.0 - smooth(DisintegrationServer.INCANT_END + 16, DisintegrationServer.INCANT_END + 52, t));
                if (incA > 0.01) {
                    emitBloomedCircle(buf, m, c.casterPos.subtract(cam).add(0, 0.14, 0), 4.2 * (0.4 + 0.6 * smooth(0, 14, t)), t * 0.04, (float) (incA * 0.98));
                    drew = true;
                }
                double sealGrow = smooth(DisintegrationServer.SEAL_START, DisintegrationServer.SEAL_FULL, t);
                if (sealGrow > 0.01 && globalFade > 0.01) {
                    emitBloomedCircle(buf, m, base.add(0, 0.18, 0), r * 1.30 * (0.35 + 0.65 * sealGrow), t * 0.018, (float) (sealGrow * globalFade * 0.98));
                    drew = true;
                }
            } else if (kind == 3) {
                double stagger = (DisintegrationServer.CIRCLES_FULL - DisintegrationServer.CIRCLES_START) / (double) DisintegrationServer.LAYER_COUNT;
                for (int i : new int[]{1, 4}) {
                    double appear = DisintegrationServer.CIRCLES_START + i * stagger;
                    double form = smooth(appear, appear + 14.0, t);
                    double out = 1.0 - smooth(DisintegrationServer.FADE_START + i * 14.0, DisintegrationServer.FADE_START + i * 14.0 + 48.0, t);
                    double a = form * out;
                    if (a <= 0.01) continue;
                    double y = DisintegrationServer.LAYER_HEIGHTS[i] * (1.0 - converge * 0.06) + sin(t * 0.06 + i) * 0.6;
                    double lr = r * DisintegrationServer.LAYER_SCALES[i] * (0.2 + 0.8 * form) * (1.0 - converge * 0.10);
                    emitBloomedCircle(buf, m, base.add(0, y, 0), lr, t * (0.022 + i * 0.004) * (i % 2 == 0 ? 1 : -1), (float) (a * 0.98));
                    drew = true;
                }
            } else if (kind == 1) {
                double stagger = (DisintegrationServer.CIRCLES_FULL - DisintegrationServer.CIRCLES_START) / (double) DisintegrationServer.LAYER_COUNT;
                for (int i : new int[]{0, 2, 3}) {
                    double appear = DisintegrationServer.CIRCLES_START + i * stagger;
                    double form = smooth(appear, appear + 14.0, t);
                    double out = 1.0 - smooth(DisintegrationServer.FADE_START + i * 14.0, DisintegrationServer.FADE_START + i * 14.0 + 48.0, t);
                    double a = form * out;
                    if (a <= 0.01) continue;
                    double y = DisintegrationServer.LAYER_HEIGHTS[i] * (1.0 - converge * 0.06) + sin(t * 0.06 + i) * 0.6;
                    double lr = r * DisintegrationServer.LAYER_SCALES[i] * (0.2 + 0.8 * form) * (1.0 - converge * 0.10);
                    emitBloomedCircle(buf, m, base.add(0, y, 0), lr, t * (0.022 + i * 0.004) * (i % 2 == 0 ? 1 : -1), (float) (a * 0.98));
                    drew = true;
                }
            } else {
                double incA = smooth(0, 10, t) * (1.0 - smooth(DisintegrationServer.INCANT_END + 14, DisintegrationServer.INCANT_END + 48, t));
                if (incA > 0.01) {
                    double yawRad = toRadians(c.yaw);
                    Vec3 back = new Vec3(sin(yawRad), 0, -cos(yawRad));
                    Vec3 hc = c.casterPos.subtract(cam).add(back.scale(0.85)).add(0, 1.85, 0);
                    emitVerticalTexCircle(buf, m, hc, 2.75, yawRad, t * 0.04, BLOOM_GOLD, (float) (incA * 0.42));
                    emitVerticalTexCircle(buf, m, hc, 2.4, yawRad, t * 0.04, CORE_WHITE, (float) (incA * 0.98));
                    drew = true;
                }
                double stagger = (DisintegrationServer.CIRCLES_FULL - DisintegrationServer.CIRCLES_START) / (double) DisintegrationServer.LAYER_COUNT;
                for (int i = DisintegrationServer.LAYER_COUNT - 2; i < DisintegrationServer.LAYER_COUNT; i++) {
                    double appear = DisintegrationServer.CIRCLES_START + i * stagger;
                    double form = smooth(appear, appear + 16.0, t);
                    double out = 1.0 - smooth(DisintegrationServer.FADE_START + i * 14.0, DisintegrationServer.FADE_START + i * 14.0 + 52.0, t);
                    double a = form * out;
                    if (a <= 0.01) continue;
                    double y = DisintegrationServer.LAYER_HEIGHTS[i] * (1.0 - converge * 0.06);
                    double lr = r * DisintegrationServer.LAYER_SCALES[i] * (0.2 + 0.8 * form) * (1.0 - converge * 0.10);
                    emitBloomedCircle(buf, m, base.add(0, y, 0), lr, t * 0.025 * (i % 2 == 0 ? 1 : -1), (float) a);
                    drew = true;
                }
            }
        }
        flushBuffer(buf, drew);
    }

    private static void emitGeometry(BufferBuilder buf, Matrix4f m, Cast c, double t, Vec3 cam, float pt) {
        Vec3 base = c.target.subtract(cam);
        double r = c.radius;
        double converge = smooth(DisintegrationServer.CONVERGE_START, DisintegrationServer.BEAM_START, t);
        double globalFade = 1.0 - smooth(DisintegrationServer.FADE_START + 55, DisintegrationServer.CAST_TICKS, t);
        double bedrockDrop = max(20.0, c.target.y - (mc.level != null ? mc.level.getMinBuildHeight() : -64));

        // Hide clutter (glow cylinder, extra motes, pillars, beam) while the close-up lens focuses strictly on ONE crumbling mob!
        boolean focusCloseUp = c.isLocal && cutscene() && c.subjectId >= 0
                && t >= DisintegrationServer.CHAINS_START + 35 && t < DisintegrationServer.KILL_TICK;
        double clutter = focusCloseUp ? 0.0 : 1.0;

        // 1) Disintegration sub-voxel glowing dust shards bursting off flying blocks
        if (clutter > 0.01) emitDisintegrationShards(buf, m, c, t, cam);

        // 2) 6 spiraling interlocking glowing chains (manga panel reference)
        double chainIn = smooth(DisintegrationServer.CHAINS_START, DisintegrationServer.CHAINS_FULL, t) * (focusCloseUp ? 0.16 : 1.0);
        if (chainIn > 0.01 && globalFade > 0.01) {
            double topY = DisintegrationServer.LAYER_HEIGHTS[DisintegrationServer.LAYER_COUNT - 1];
            emitSpiralingChains(buf, m, base, r * (1.16 - converge * 0.14), topY, t, 6, (float) (chainIn * globalFade * 0.92));
        }

        // 3) 12 rising golden light pillars
        double pillarA = smooth(DisintegrationServer.CIRCLES_START, DisintegrationServer.CIRCLES_FULL, t) * globalFade * (focusCloseUp ? 0.12 : 1.0);
        if (pillarA > 0.01) {
            double topY = DisintegrationServer.LAYER_HEIGHTS[DisintegrationServer.LAYER_COUNT - 1];
            double cageR = r * 1.04 * (1.0 - converge * 0.10);
            for (int k = 0; k < 12; k++) {
                double ang = t * 0.01 + k * (PI * 2.0 / 12);
                emitCylinder(buf, m, base.add(cos(ang) * cageR, 0.2, sin(ang) * cageR), 0.26 + 0.18 * converge, topY, GOLD_SOLAR, (float) (pillarA * 0.45), 4);
            }
        }

        // 4) Ambient mob glow & rising embers (disabled during close-up so the crumbling mob silhouette is 100% clean!)
        double mobFx = smooth(DisintegrationServer.CHAINS_START, DisintegrationServer.CONVERGE_START + 20, t) * globalFade * clutter;
        if (mobFx > 0.01 && mc.level != null) {
            AABB box = new AABB(c.target.x - r, c.target.y - 8, c.target.z - r, c.target.x + r, c.target.y + DisintegrationServer.BEAM_TOP, c.target.z + r);
            boolean disintegrating = t >= DisintegrationServer.BEAM_START;
            for (LivingEntity ent : mc.level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e.getId() != c.sourceId)) {
                Vec3 ep = ent.getPosition(pt).subtract(cam);
                double w = max(0.8, ent.getBbWidth() * 1.15);
                double h = max(1.6, ent.getBbHeight());
                int mCol = disintegrating ? GOLD_SOLAR : AMBER_FIRE;
                emitCylinder(buf, m, ep, w * (disintegrating ? 0.80 : 0.65), h + (disintegrating ? 4.0 : 1.5), mCol, (float) (mobFx * (disintegrating ? 0.22 : 0.20)), 8);
                emitRisingMotes(buf, m, ep, w * 1.8, h * 3.2, t + ent.getId() * 7.3, disintegrating ? 16 : 8, disintegrating ? IVORY_HOT : AMBER_FIRE, (float) (mobFx * 0.95));
            }
        }

        // 5) Ambient rising sacred motes
        if (globalFade > 0.01) {
            emitRisingMotes(buf, m, base, r * 1.38, DisintegrationServer.BEAM_TOP, t, 56, IVORY_HOT, (float) (smooth(18, 60, t) * globalFade * 0.88));
        }

        // 6) COLOSSAL DISINTEGRATION RAY reaching straight down to bedrock
        // Keep beam delicate when the local close-up camera is INSIDE the beam radius so mobs & dust stay crystal clear!
        if (t >= DisintegrationServer.BEAM_START && t < DisintegrationServer.CAST_TICKS) {
            double bt = t - DisintegrationServer.BEAM_START;
            double active = t < DisintegrationServer.BEAM_END
                    ? smooth(0, 3.0, bt)
                    : 1.0 - smooth(DisintegrationServer.BEAM_END, DisintegrationServer.BEAM_END + 42.0, t);
            double camDist = new Vec3(c.target.x, 0, c.target.z).distanceTo(new Vec3(cam.x, 0, cam.z));
            double insideFade = c.isLocal && cutscene()
                    ? 0.14 + 0.86 * smooth(r * 0.9, r * 1.65, camDist)
                    : 1.0;
            float beamVis = (float) (active * insideFade);
            if (beamVis > 0.01f) {
                double pulse = 0.93 + 0.07 * sin(bt * 1.6);
                double beamH = DisintegrationServer.BEAM_TOP + bedrockDrop;
                Vec3 beamBase = base.add(0, -bedrockDrop, 0);

                emitCylinder(buf, m, beamBase, r * 0.42 * active * pulse, beamH, CORE_WHITE, 0.95f * beamVis, 20);
                emitCylinder(buf, m, beamBase, r * 0.68 * active * pulse, beamH, IVORY_HOT, 0.72f * beamVis, 20);
                emitCylinder(buf, m, beamBase, r * 0.94 * active * pulse, beamH, GOLD_SOLAR, 0.48f * beamVis, 20);
                emitCylinder(buf, m, beamBase, r * 1.24 * active, beamH, CRIMSON_RED, 0.22f * beamVis, 20);

                if (bt < 55) {
                    double dk = bt / 55.0;
                    double domeR = r * (0.6 + dk * 3.8);
                    float da = (float) (pow(1.0 - dk, 1.4) * 0.55 * insideFade);
                    emitHemisphereDome(buf, m, base, domeR, AMBER_FIRE, da * 0.72f);
                    emitHemisphereDome(buf, m, base, domeR * 0.85, GOLD_SOLAR, da);
                    emitHemisphereDome(buf, m, base, domeR * 0.68, CORE_WHITE, da * 0.65f);
                }

                emitImpactSpikes(buf, m, base, r * 1.06, 20, bt, active);
            }
        }
    }

    private static void emitSpiralingChains(BufferBuilder buf, Matrix4f m, Vec3 base, double r, double topY,
                                            double t, int count, float alpha) {
        int links = 22;
        double linkLen = 2.6, linkW = 0.72;
        int colOuter = pack(CHAIN_LIGHT, alpha);
        int colCore = pack(GOLD_SOLAR, alpha * 0.9f);
        for (int k = 0; k < count; k++) {
            double dir = (k % 2 == 0 ? 1.0 : -1.0);
            double startAng = k * (PI * 2.0 / count) + t * 0.015 * dir;
            for (int i = 0; i < links; i++) {
                double frac = i / (double) links;
                double ang = startAng + frac * PI * 2.2 * dir;
                Vec3 center = base.add(cos(ang) * r, frac * topY, sin(ang) * r);
                double rad = (i % 2 == 0 ? 0.0 : 0.45);
                Vec3 tangent = new Vec3(-sin(ang) * dir, 0.28, cos(ang) * dir).normalize();
                Vec3 side = new Vec3(cos(ang), rad, sin(ang)).normalize();
                Vec3 a0 = center.subtract(tangent.scale(linkLen * 0.5)).add(side.scale(linkW));
                Vec3 a1 = center.add(tangent.scale(linkLen * 0.5)).add(side.scale(linkW));
                Vec3 a2 = center.add(tangent.scale(linkLen * 0.5)).subtract(side.scale(linkW));
                Vec3 a3 = center.subtract(tangent.scale(linkLen * 0.5)).subtract(side.scale(linkW));
                int col = i % 2 == 0 ? colOuter : colCore;
                emitThickSegment(buf, m, a0, a1, 0.28, col);
                emitThickSegment(buf, m, a1, a2, 0.28, col);
                emitThickSegment(buf, m, a2, a3, 0.28, col);
                emitThickSegment(buf, m, a3, a0, 0.28, col);
            }
        }
    }

    private static void emitThickSegment(BufferBuilder buf, Matrix4f m, Vec3 p0, Vec3 p1, double h, int col) {
        buf.addVertex(m, (float) p0.x, (float) (p0.y - h), (float) p0.z).setColor(col);
        buf.addVertex(m, (float) p1.x, (float) (p1.y - h), (float) p1.z).setColor(col);
        buf.addVertex(m, (float) p1.x, (float) (p1.y + h), (float) p1.z).setColor(col);
        buf.addVertex(m, (float) p0.x, (float) (p0.y + h), (float) p0.z).setColor(col);
    }

    private static void emitTexCircle(BufferBuilder buf, Matrix4f m, Vec3 c, double r, double spin, int rgb, float a) {
        int col = pack(rgb, a);
        double cs = cos(spin), sn = sin(spin);
        float[][] corners = {{-1, -1, 0, 0}, {1, -1, 1, 0}, {1, 1, 1, 1}, {-1, 1, 0, 1}};
        for (float[] k : corners) {
            double rx = (k[0] * cs - k[1] * sn) * r;
            double rz = (k[0] * sn + k[1] * cs) * r;
            buf.addVertex(m, (float) (c.x + rx), (float) c.y, (float) (c.z + rz)).setUv(k[2], k[3]).setColor(col);
        }
    }

    private static void emitVerticalTexCircle(BufferBuilder buf, Matrix4f m, Vec3 c, double r, double yawRad, double spin, int rgb, float a) {
        int col = pack(rgb, a);
        double cs = cos(spin), sn = sin(spin);
        Vec3 right = new Vec3(cos(yawRad), 0, sin(yawRad));
        float[][] corners = {{-1, -1, 0, 0}, {1, -1, 1, 0}, {1, 1, 1, 1}, {-1, 1, 0, 1}};
        for (float[] k : corners) {
            double rx = (k[0] * cs - k[1] * sn) * r;
            double ry = (k[0] * sn + k[1] * cs) * r;
            buf.addVertex(m, (float) (c.x + right.x * rx), (float) (c.y + ry), (float) (c.z + right.z * rx)).setUv(k[2], k[3]).setColor(col);
        }
    }

    private static void emitSkyDome(BufferBuilder buf, Matrix4f m, Vec3 center, double r, float alpha) {
        int stacks = 8, slices = 20;
        for (int i = 0; i < stacks; i++) {
            double phi0 = -0.15 + (i / (double) stacks) * (PI * 0.5 + 0.15);
            double phi1 = -0.15 + ((i + 1) / (double) stacks) * (PI * 0.5 + 0.15);
            double k0 = clamp01(i / (double) stacks), k1 = clamp01((i + 1) / (double) stacks);
            int c0 = pack(lerpColor(SKY_HORIZ, k0 < 0.5 ? SKY_MID : SKY_TOP, k0 < 0.5 ? k0 * 2 : (k0 - 0.5) * 2), alpha);
            int c1 = pack(lerpColor(SKY_HORIZ, k1 < 0.5 ? SKY_MID : SKY_TOP, k1 < 0.5 ? k1 * 2 : (k1 - 0.5) * 2), alpha);
            double y0 = sin(phi0) * r, r0 = cos(phi0) * r;
            double y1 = sin(phi1) * r, r1 = cos(phi1) * r;
            for (int j = 0; j < slices; j++) {
                double t0 = (j / (double) slices) * PI * 2.0, t1 = ((j + 1) / (double) slices) * PI * 2.0;
                buf.addVertex(m, (float) (center.x + cos(t0) * r0), (float) (center.y + y0), (float) (center.z + sin(t0) * r0)).setColor(c0);
                buf.addVertex(m, (float) (center.x + cos(t1) * r0), (float) (center.y + y0), (float) (center.z + sin(t1) * r0)).setColor(c0);
                buf.addVertex(m, (float) (center.x + cos(t1) * r1), (float) (center.y + y1), (float) (center.z + sin(t1) * r1)).setColor(c1);
                buf.addVertex(m, (float) (center.x + cos(t0) * r1), (float) (center.y + y1), (float) (center.z + sin(t0) * r1)).setColor(c1);
            }
        }
    }

    private static void emitHemisphereDome(BufferBuilder buf, Matrix4f m, Vec3 center, double r, int rgb, float alpha) {
        int stacks = 6, slices = 24;
        for (int i = 0; i < stacks; i++) {
            double phi0 = (i / (double) stacks) * (PI * 0.5), phi1 = ((i + 1) / (double) stacks) * (PI * 0.5);
            int c0 = pack(rgb, alpha * (float) (1.0 - i / (double) stacks * 0.6));
            int c1 = pack(rgb, alpha * (float) (1.0 - (i + 1) / (double) stacks * 0.6));
            double y0 = sin(phi0) * r, r0 = cos(phi0) * r;
            double y1 = sin(phi1) * r, r1 = cos(phi1) * r;
            for (int j = 0; j < slices; j++) {
                double t0 = (j / (double) slices) * PI * 2.0, t1 = ((j + 1) / (double) slices) * PI * 2.0;
                buf.addVertex(m, (float) (center.x + cos(t0) * r0), (float) (center.y + y0), (float) (center.z + sin(t0) * r0)).setColor(c0);
                buf.addVertex(m, (float) (center.x + cos(t1) * r0), (float) (center.y + y0), (float) (center.z + sin(t1) * r0)).setColor(c0);
                buf.addVertex(m, (float) (center.x + cos(t1) * r1), (float) (center.y + y1), (float) (center.z + sin(t1) * r1)).setColor(c1);
                buf.addVertex(m, (float) (center.x + cos(t0) * r1), (float) (center.y + y1), (float) (center.z + sin(t0) * r1)).setColor(c1);
            }
        }
    }

    private static void emitRisingMotes(BufferBuilder buf, Matrix4f m, Vec3 base, double radius, double height,
                                        double t, int count, int rgb, float a) {
        int col = pack(rgb, a);
        for (int i = 0; i < count; i++) {
            double seed = i * 2.399963229728653;
            double rad = radius * (0.18 + 0.82 * ((i * 7) % 13) / 12.0);
            double speed = 0.60 + (i % 5) * 0.16;
            double y = (t * speed + i * 7.1) % height;
            double ang = seed + t * (0.018 + (i % 3) * 0.008);
            double s = 0.36 + (i % 4) * 0.14;
            double x = base.x + cos(ang) * rad, z = base.z + sin(ang) * rad, yb = base.y + y;
            buf.addVertex(m, (float) (x - s), (float) yb, (float) z).setColor(col);
            buf.addVertex(m, (float) x, (float) (yb + s * 1.9), (float) z).setColor(col);
            buf.addVertex(m, (float) (x + s), (float) yb, (float) z).setColor(col);
            buf.addVertex(m, (float) x, (float) (yb - s * 1.9), (float) z).setColor(col);
        }
    }

    private static void emitImpactSpikes(BufferBuilder buf, Matrix4f m, Vec3 base, double r, int count, double bt, double active) {
        int colBase = pack(CORE_WHITE, (float) (0.94 * active * smooth(0, 7, bt)));
        int colTip = pack(AMBER_FIRE, 0f);
        for (int i = 0; i < count; i++) {
            double ang = i * (PI * 2.0 / count) + sin(bt * 0.08 + i) * 0.05;
            double h = (22.0 + (i % 3) * 14.0 + sin(bt * 0.45 + i * 1.7) * 6.0) * active;
            double w = 2.0 + (i % 2) * 1.1;
            double x = base.x + cos(ang) * r, z = base.z + sin(ang) * r;
            double tx = -sin(ang) * w, tz = cos(ang) * w;
            buf.addVertex(m, (float) (x + tx), (float) base.y, (float) (z + tz)).setColor(colBase);
            buf.addVertex(m, (float) (x - tx), (float) base.y, (float) (z - tz)).setColor(colBase);
            buf.addVertex(m, (float) (x - tx * 0.15), (float) (base.y + h), (float) (z - tz * 0.15)).setColor(colTip);
            buf.addVertex(m, (float) (x + tx * 0.15), (float) (base.y + h), (float) (z + tz * 0.15)).setColor(colTip);
        }
    }

    private static void emitCylinder(BufferBuilder buf, Matrix4f m, Vec3 base, double r, double height, int rgb, float a, int segs) {
        int col = pack(rgb, a);
        double step = PI * 2.0 / segs;
        float y0 = (float) base.y, y1 = (float) (base.y + height);
        for (int i = 0; i < segs; i++) {
            double a0 = i * step, a1 = (i + 1) * step;
            float x0 = (float) (base.x + cos(a0) * r), z0 = (float) (base.z + sin(a0) * r);
            float x1 = (float) (base.x + cos(a1) * r), z1 = (float) (base.z + sin(a1) * r);
            buf.addVertex(m, x0, y0, z0).setColor(col);
            buf.addVertex(m, x1, y0, z1).setColor(col);
            buf.addVertex(m, x1, y1, z1).setColor(col);
            buf.addVertex(m, x0, y1, z0).setColor(col);
        }
    }

    private static void flushBuffer(BufferBuilder buf, boolean draw) {
        MeshData mesh = buf.build();
        if (mesh != null) {
            if (draw) BufferUploader.drawWithShader(mesh);
            else mesh.close();
        }
    }

    public static void drawIcon(GuiGraphics g, int x, int y, int row) {
        g.blit(WHEEL_ICON, x, y, 0f, row * 40f, 40, 40, 40, 120);
    }

    private static int pack(int rgb, float alpha) {
        return (Mth.clamp((int) (alpha * 255f), 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int lerpColor(int a, int b, double t) {
        t = clamp01(t);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    private static double clamp01(double x) { return Mth.clamp(x, 0.0, 1.0); }

    private static double smooth(double edge0, double edge1, double x) {
        double k = clamp01((x - edge0) / max(1e-6, edge1 - edge0));
        return k * k * (3.0 - 2.0 * k);
    }

    private static double ease(double a, double b, double t) { return smooth(a, b, t); }

    private static Vec3 lerpVec(Vec3 a, Vec3 b, double t) {
        return new Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
    }
}
