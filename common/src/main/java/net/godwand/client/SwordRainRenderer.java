package net.godwand.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.godwand.network.SwordRainPayload;
import net.godwand.skill.SwordRainSequence;
import net.godwand.skill.SwordRainSequence.Phase;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.godwand.skill.SwordRainSequence.*;

/** Client state and world pass of Sword Rain: casts as the server announced them, the swords aimed at creatures, the swords left standing in the ground. */
public final class SwordRainRenderer {
    private SwordRainRenderer() {}

    /** One cast at one moment: {@code age} ticks since click 1, {@code attackAge} since the command (-1 before). */
    public record Frame(int casterId, long startedAt, int phase, double age, double attackAge, Vec3 anchor, float yaw, long seed, int skySwords, double radius,
            Vec3 finisher, int featured) {}
    /** A sword the server aimed at a creature: where it lands and the tick it was announced. */
    public record Hit(Vec3 at, long tick, int entity) {}
    /** A sword stuck in a creature: the creature, where the sword's point sits relative to its feet, its direction, when it struck. */
    public record Stuck(int entity, Vec3 offset, Vec3 dir, long tick) {}
    /** A sword left standing: where its blade meets the ground, its direction (pommel to tip), length and the tick it landed. */
    public record Planted(Vec3 at, Vec3 dir, double length, long tick) {}

    private static final net.minecraft.resources.ResourceLocation ATLAS = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand", "textures/misc/sword_rain.png");
    /** Quads one pass may draw; the swords pass gets more (the wall and its far portals, each a portal and a sword). */
    static int budget(int layer) { return layer == 2 || layer < 0 ? SWORD_BUDGET : QUAD_BUDGET; }
    static final int SWORD_BUDGET = 150000;
    static final int QUAD_BUDGET = 80000, PLANTED_MAX = 1500, PLANTED_FADE = 200, HIT_MEMORY = 40, STUCK_MAX = 400;  // owner: ten seconds each, but more of them standing at the end

    private static final class Cast {
        long startedAt, attackAt = -1;
        int phase;
        Vec3 anchor = Vec3.ZERO, finisher = Vec3.ZERO;
        float yaw; long seed; int sky = 4000, featured = -1; double radius = 160;
        final List<Hit> hits = new ArrayList<>();
        /** Per sky sword: the client tick it reaches the ground (planted then), or 0 before it falls. */
        long[] lands;
    }
    private static final Map<Integer, Cast> CASTS = new LinkedHashMap<>();
    private record Clock(long startedAt, double offset) {}
    private static final Map<Integer, Clock> CLOCKS = new LinkedHashMap<>();
    private static long clientTicks;
    private static final Deque<Planted> PLANTED = new ArrayDeque<>();
    private static final Deque<Stuck> STUCK = new ArrayDeque<>();
    private static net.minecraft.client.multiplayer.ClientLevel world;

    public static void receive(SwordRainPayload p) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != world) reset();
        world = client.level;
        if (world != null) accept(p, world.getGameTime());
    }

    static void accept(SwordRainPayload p, long now) {
        if (p.phase() == SwordRainPayload.CANCEL) {
            Cast c = CASTS.get(p.casterId());
            if (c != null && c.startedAt == p.startedAt()) {
                CASTS.remove(p.casterId());
                SwordRainDraw.forgetSkyCache(p.casterId());
            }
            return;
        }
        Cast c = CASTS.get(p.casterId());
        if (c == null || c.startedAt != p.startedAt()) { c = new Cast(); CASTS.put(p.casterId(), c); }
        c.startedAt = p.startedAt(); c.phase = p.phase(); c.anchor = new Vec3(p.x(), p.y(), p.z()); c.yaw = p.yaw(); c.seed = p.seed();
        c.sky = p.skySwords(); c.radius = p.radius(); c.finisher = new Vec3(p.fx(), p.fy(), p.fz()); c.featured = p.featured();
        if (p.phase() == Phase.ATTACK.ordinal() && c.attackAt < 0) c.attackAt = p.phaseAt();
        if (p.phase() == Phase.END.ordinal() && c.attackAt < 0) c.attackAt = p.phaseAt() - FINISH_TO;
        for (int i = 0; i < p.hitIds().length; i++) c.hits.add(new Hit(new Vec3(p.hits()[3 * i], p.hits()[3 * i + 1], p.hits()[3 * i + 2]), now, p.hitIds()[i]));
    }

    /** The creature the close shot is on, as {x, y, z (its feet), height, width}: the featured creature itself while this client has it (a boss
     *  is framed and struck all over its own body), else a creature-sized spot at the finisher point. */
    static double[] subject(Frame f) {
        if (world != null && f.featured() >= 0 && world.getEntity(f.featured()) instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive())
            return new double[]{l.getX(), l.getY(), l.getZ(), l.getBbHeight(), Math.max(1, l.getBbWidth())};
        Vec3 p = f.finisher();
        return new double[]{p.x, p.y, p.z, 2, 1};
    }
    static Frame frameOf(int id, Cast c, double now) {
        double attack = c.attackAt < 0 ? -1 : now - c.attackAt, held = attack < 0 ? 0 : attack - SwordRainDraw.hitStop(attack);
        return new Frame(id, c.startedAt, c.phase, now - c.startedAt - held, attack - held, c.anchor, c.yaw, c.seed, c.sky, c.radius,
                c.finisher, c.featured);
    }
    static double steadyNow(int casterId, long startedAt, double gameNow, float partial) {
        double local = clientTicks + partial;
        double serverOffset = gameNow - local;
        Clock prev = CLOCKS.get(casterId);
        double offset = prev != null && prev.startedAt() == startedAt ? Math.max(prev.offset(), serverOffset) : serverOffset;
        CLOCKS.put(casterId, new Clock(startedAt, offset));
        return local + offset;
    }

    public static List<Frame> frames(float partial) {
        if (world == null) return List.of();
        double raw = world.getGameTime() + partial;
        var out = new ArrayList<Frame>(CASTS.size());
        CASTS.forEach((id, c) -> out.add(frameOf(id, c, steadyNow(id, c.startedAt, raw, partial))));
        return out;
    }
    public static Frame frame(int casterId, float partial) {
        if (world == null) return null;
        Cast c = CASTS.get(casterId);
        return c == null ? null : frameOf(casterId, c, steadyNow(casterId, c.startedAt, world.getGameTime() + partial, partial));
    }
    public static Frame localFrame(float partial) {
        var player = Minecraft.getInstance().player;
        if (player == null || world == null) return null;
        Cast c = CASTS.get(player.getId());
        return c == null ? null : frameOf(player.getId(), c, steadyNow(player.getId(), c.startedAt, world.getGameTime() + partial, partial));
    }

    /** Also mask third-party clouds for exactly the lifetime of the vanilla cloud override. */
    public static boolean hidesClouds() {
        return savedClouds != null;
    }
    public static boolean active() { return !CASTS.isEmpty() || !PLANTED.isEmpty() || !STUCK.isEmpty(); }

    /** Keeps at most {@link #PLANTED_MAX} standing swords, dropping the oldest. */
    static void plant(Deque<Planted> planted, Planted p) {
        planted.addLast(p);
        while (planted.size() > PLANTED_MAX) planted.removeFirst();
    }
    static void expire(Deque<Planted> planted, long now) { planted.removeIf(p -> now - p.tick() > PLANTED_FADE + 24); }  // the last motes of its crumbling go out

    private static double groundY(double x, double z, double fallback) {
        if (world == null) return fallback;
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        return y <= world.getMinBuildHeight() || y < fallback - 96 ? fallback : y;
    }

    public static void tick(Minecraft client) {
        if (!client.isPaused()) clientTicks++;
        if (client.level != world || client.player == null) { reset(); return; }
        long now = world.getGameTime();
        for (var it = CASTS.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Cast c = entry.getValue();
            double age = now - c.startedAt, attack = c.attackAt < 0 ? -1 : now - c.attackAt;
            // Kept past the end while 開天's blades stand and crumble (drawn only by them; everything else is gone with out()).
            if (attack > FINISH_TO + SwordRainDraw.CRUMBLE_FROM + SwordRainDraw.CRUMBLE_TICKS + 30 || attack < 0 && age > BUILD_TICKS + 1400) {
                SwordRainDraw.forgetSkyCache(entry.getKey());
                it.remove();
                continue;
            }
            if (attack >= 0) plantRain(c, (long) attack, now);
            if (attack >= FINALE && attack <= FINALE + FALL_LEAD + WAVE_TICKS + FINALE_FALL + 4 && c.finisher != null) plantFinale(c, (long) attack, now);
            c.hits.removeIf(h -> {
                double T = fallTicks(c.anchor.y + WALL_UP - h.at().y);
                if (now - h.tick() == (long) Math.ceil(T)) {
                    Vec3 dir = SwordRainDraw.hitDir(h.at(), h.tick(), c.yaw);
                    // It stays in the creature it struck while that lives (owner: creatures bristling with swords), else in the ground.
                    if (world.getEntity(h.entity()) instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive()) {
                        // Anywhere on the body, not all in one spot (owner, 2026-11-23): a point over its width and height picked from the hit.
                        double hx = Math.sin(h.tick() * 12.9898 + h.entity() * 78.233) * 43758.5453, hy = Math.sin(h.tick() * 39.346 + h.entity() * 11.135) * 43758.5453,
                                hz = Math.sin(h.tick() * 73.156 + h.entity() * 52.235) * 43758.5453;
                        hx -= Math.floor(hx); hy -= Math.floor(hy); hz -= Math.floor(hz);
                        double bw = l.getBbWidth() * .8, bh = l.getBbHeight();
                        STUCK.addLast(new Stuck(h.entity(), new Vec3((hx - .5) * bw, bh * (.15 + .75 * hy), (hz - .5) * bw), dir, now));
                        while (STUCK.size() > STUCK_MAX) STUCK.removeFirst();
                    } else plant(PLANTED, new Planted(h.at(), dir, SwordRainDraw.SKY_SWORD * .8, now));
                }
                return now - h.tick() > HIT_MEMORY;
            });
        }
        expire(PLANTED, now);
        if (now % 4 == 0) settle(now);
        STUCK.removeIf(s -> world.getEntity(s.entity()) == null || now - s.tick() > PLANTED_FADE);
        SwordRainSoundscape.tick(client, frames(0));
        GateNight.tick(world, Math.max(Math.max(SilentGateRenderer.night(client, 0), night(client, 0)), IceDomainCinematic.night(client, 0)));
        vanillaClouds(client, CASTS.values().stream().anyMatch(c -> c.anchor.distanceToSqr(client.player.position()) < 600 * 600
                && (c.attackAt < 0 || world.getGameTime() - c.attackAt < FINISH_TO + END_TICKS)));  // not while only the blades remain
    }

    /** Swords whose land was blown away under them (開天's fissure, the blasts) drop to the ground now there instead of hanging in the air
     *  (owner, 2026-11-26). */
    private static void settle(long now) {
        boolean moved = false;
        var next = new ArrayDeque<Planted>(PLANTED.size());
        for (Planted p : PLANTED) {
            Vec3 in = p.at().add(p.dir().scale(.6));
            if (!world.getBlockState(net.minecraft.core.BlockPos.containing(in)).isAir() || !world.getBlockState(net.minecraft.core.BlockPos.containing(in.add(0, -1, 0))).isAir()) { next.add(p); continue; }
            double g = groundY(in.x, in.z, Double.NaN);
            if (!Double.isFinite(g) || g >= p.at().y) { next.add(p); continue; }
            next.add(new Planted(new Vec3(p.at().x, g, p.at().z), p.dir(), p.length(), p.tick()));
            moved = true;
        }
        if (moved) { PLANTED.clear(); PLANTED.addAll(next); }
    }

    /** Shots that start to fly this tick get their landing tick; shots that land this tick stand in the ground. */
    private static void plantRain(Cast c, long attack, long now) {
        int shots = c.sky * SHOTS;
        int[] starts = SwordRainDraw.fallStarts(shots);
        if (c.lands == null) c.lands = new long[shots];
        for (int j = 0; j < shots; j++) {
            if (c.lands[j] != 0 && c.lands[j] != now) continue;
            if (c.lands[j] == 0 && starts[j] > attack) continue;
            Vec3 home = skySword(c.anchor, c.yaw, c.seed, shooter(j, c.sky), c.sky, c.radius), dir = SwordRainDraw.shotDir(home, c.finisher, j, c.yaw);
            double land = SwordRainDraw.landing(home, dir, (x, z) -> groundY(x, z, Double.NaN), c.anchor.y), path = (home.y - land) / -dir.y;
            if (c.lands[j] == 0) c.lands[j] = c.attackAt + starts[j] + fallTicks(path);
            if (c.lands[j] == now && land != c.anchor.y - SwordRainDraw.UNSEEN_DROP) plant(PLANTED, new Planted(home.add(dir.scale(path)), dir, SwordRainDraw.SKY_SWORD, now));
        }
    }

    /** One in five swords of the second rain stays standing where it struck. */
    private static void plantFinale(Cast c, long attack, long now) {
        var f = new Frame(0, c.startedAt, 2, now - c.startedAt, attack, c.anchor, c.yaw, c.seed, c.sky, c.radius, c.finisher, -1);
        SwordRainDraw.Ground ground = (x, z) -> groundY(x, z, Double.NaN);
        for (int j = 0; j < FINALE_SWORDS; j += 2) {
            double[] s = SwordRainDraw.finaleSword(f, j, ground);
            if ((long) Math.ceil(s[6] + s[7]) != attack || s[4] == c.finisher.y - SwordRainDraw.UNSEEN_DROP) continue;
            Vec3 from = new Vec3(s[0], s[1], s[2]), to = new Vec3(s[3], s[4], s[5]);
            plant(PLANTED, new Planted(to, to.subtract(from).normalize(), SwordRainDraw.FINALE_SWORD, now));
        }
    }

    /** How deep the night is for this viewer: the deepest of any cast within 600 blocks. */
    static double night(Minecraft client, float partial) {
        if (client.player == null) return 0;
        double k = 0;
        for (Frame f : frames(partial)) if (f.anchor().distanceToSqr(client.player.position()) < 600 * 600) k = Math.max(k, SwordRainDraw.night(f));
        return k;
    }

    /** While a cast is near this viewer the game's own blocky clouds are put away (the storm is our own), and put back after. */
    private static net.minecraft.client.CloudStatus savedClouds;
    private static void vanillaClouds(Minecraft client, boolean cast) {
        var option = client.options.cloudStatus();
        if (cast && savedClouds == null) { savedClouds = option.get(); option.set(net.minecraft.client.CloudStatus.OFF); }
        else if (!cast && savedClouds != null) { option.set(savedClouds); savedClouds = null; }
    }

    public static void reset() {
        SwordRainDraw.clearSkyCache();
        CASTS.clear(); CLOCKS.clear(); PLANTED.clear(); STUCK.clear(); world = null; bloom = null; deferred = null; SwordRainSoundscape.reset();
        if (savedClouds != null) vanillaClouds(Minecraft.getInstance(), false);
    }

    // ---- world pass ----

    public static void render(PoseStack pose, Camera camera, float partial) {
        if (world == null || !active()) return;
        List<Frame> frames = frames(partial);
        double now = world.getGameTime() + partial;
        GateDraw.farPlane = Minecraft.getInstance().gameRenderer.getDepthFar();
        // While the caster aims 開天, where their aim meets the ground.
        Frame mine = localFrame(partial);
        var player = Minecraft.getInstance().player;
        SwordRainDraw.aim = null;
        if (mine != null && player != null && mine.phase() == 1) {
            var hit = player.pick(mine.radius(), partial, true);
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) SwordRainDraw.aim = hit.getLocation();
        }
        planBloom(pose, camera, frames, partial);
        Vec3 eye = camera.getPosition();
        SwordRainDraw.view = new Vec3(camera.getLookVector());
        SwordRainDraw.Ground ground = (x, z) -> groundY(x, z, Double.NaN);
        RenderSystem.enableBlend(); RenderSystem.enableDepthTest(); RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        Frame local = localFrame(partial);
        boolean censor = SwordRainCinematic.censor(local);
        try {
            if (censor) { double[] s = subject(local); censorBackdrop(pose.last().pose(), camera, eye, new Vec3(s[0], s[1], s[2]), ground); }
            // The solid giant swords first, writing depth, so light behind them does not show through.
            RenderSystem.depthMask(true); RenderSystem.defaultBlendFunc(); GateAtlas.bind();
            for (Frame f : frames) {
                BufferBuilder b = begin();
                SwordRainDraw.emitScene(b, pose.last().pose(), f, eye, 0, ground, null, now);
                draw(b);
            }
            // The storm and the dust: soft dark puffs from the Sword Rain atlas blended over the world, writing no depth (they overlap softly).
            RenderSystem.depthMask(false);
            Minecraft.getInstance().getTextureManager().getTexture(ATLAS).setFilter(true, false);
            RenderSystem.setShaderTexture(0, ATLAS);
            for (Frame f : frames) {
                if (censor) break;  // the censor shot keeps nothing but silhouettes: no cloud, no light
                BufferBuilder b = begin();
                SwordRainDraw.emitScene(b, pose.last().pose(), f, eye, 3, ground, null, now);
                draw(b);
            }
            GateAtlas.bindGlow();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            for (Frame f : frames) {
                if (censor) break;
                Cast c = CASTS.get(f.casterId());
                BufferBuilder b = begin();
                SwordRainDraw.emitScene(b, pose.last().pose(), f, eye, 1, ground, c == null ? null : c.hits, now);
                draw(b);
            }
            // The portals: light added over the world, from the Sword Rain atlas.
            Minecraft.getInstance().getTextureManager().getTexture(ATLAS).setFilter(true, false);
            RenderSystem.setShaderTexture(0, ATLAS);
            for (Frame f : frames) {
                if (censor) break;
                BufferBuilder b = begin();
                SwordRainDraw.emitScene(b, pose.last().pose(), f, eye, 4, ground, null, now);
                draw(b);
            }
            // The pixel swords and the portals, on their own atlas.
            // Smooth swords of light: sampled with linear filtering (the atlas is drawn soft, nearest sampling would step its edges).
            Minecraft.getInstance().getTextureManager().getTexture(ATLAS).setFilter(true, false);
            RenderSystem.setShaderTexture(0, ATLAS);
            // Blended over (premultiplied), not added: the swords of cosmic crystal show their dark sky as well as their light (owner, 2026-11-23).
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            for (Frame f : frames) {
                Cast c = CASTS.get(f.casterId());
                BufferBuilder b = begin();
                SwordRainDraw.emitScene(b, pose.last().pose(), f, eye, 2, ground, c == null ? null : c.hits, now);
                draw(b);
            }
            if (!PLANTED.isEmpty() && !censor) {
                BufferBuilder b = begin();
                SwordRainDraw.emitPlanted(b, pose.last().pose(), eye, new ArrayList<>(PLANTED), now);
                draw(b);
            }
            if (!STUCK.isEmpty()) {
                BufferBuilder b = begin();
                SwordRainDraw.emitStuck(b, pose.last().pose(), eye, new ArrayList<>(STUCK), id -> world.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity l
                        ? l.getPosition(partial) : null, now);
                draw(b);
            }
            if (local != null) kaitianCard(pose.last().pose(), camera, local);
        } finally {
            RenderSystem.depthMask(true); RenderSystem.enableCull(); RenderSystem.defaultBlendFunc(); RenderSystem.disableBlend();
        }
    }
    /** 開天 behind the blade (owner, 2026-11-27: let the sword come down over the characters): once the stamp has landed it is a card in the world,
     *  facing the lens past 開天 and sized to fill the same 90% of the frame the stamp did, so the swap does not show - and the blade, nearer,
     *  is drawn over it. */
    private static void kaitianCard(org.joml.Matrix4f m, net.minecraft.client.Camera camera, Frame f) {
        double k = SwordRainCinematic.kaitian(f, true, net.godwand.config.GodWandConfig.CLIENT.impactFrames);
        if (k <= 0 || f.attackAge() - SwordRainCinematic.KAITIAN_FROM < SwordRainCinematic.KAITIAN_SETTLED || f.finisher() == null) return;
        Vec3 eye = camera.getPosition(), fw = new Vec3(camera.getLookVector()), up = new Vec3(camera.getUpVector()), right = fw.cross(up).normalize();
        double d = eye.distanceTo(SwordRainDraw.giantTip(f)) + 30, m00 = RenderSystem.getProjectionMatrix().m00(), m11 = RenderSystem.getProjectionMatrix().m11();
        double hw = .9 * d / m00, hh = hw * SwordRainCinematic.KAITIAN_H / SwordRainCinematic.KAITIAN_W;
        if (!(hw > 0) || !Double.isFinite(hw) || m11 <= 0) return;
        Vec3 c = fw.scale(d), r = right.scale(hw), u = up.scale(hh);
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int a = (int) (255 * k);
        Vec3[] q = {c.subtract(r).add(u), c.subtract(r).subtract(u), c.add(r).subtract(u), c.add(r).add(u)};
        float[][] uv = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int i = 0; i < 4; i++) b.addVertex(m, (float) q[i].x, (float) q[i].y, (float) q[i].z).setUv(uv[i][0], uv[i][1]).setColor(255, 255, 255, a);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, SwordRainCinematic.KAITIAN);
        draw(b);
    }
    /** The censor shot's ground (see SwordRainCinematic.censor): the world behind the creature and the land under it covered in a flat key colour,
     *  which the ink pass turns to the plain ground of the two-tone frame; whatever is left in front - the creature, the swords - is the figure. */
    private static void censorBackdrop(org.joml.Matrix4f m, net.minecraft.client.Camera camera, Vec3 eye, Vec3 mob, SwordRainDraw.Ground ground) {
        Vec3 fw = new Vec3(camera.getLookVector()), up = new Vec3(camera.getUpVector()), right = fw.cross(up);
        double d = eye.distanceTo(mob.add(0, 1, 0)) + 4, s = d * 6;
        double gy = ground == null ? mob.y : ground.y(mob.x, mob.z);
        if (!Double.isFinite(gy)) gy = mob.y;
        Vec3 c = eye.add(fw.scale(d));
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Vec3[] wall = {c.add(right.scale(-s)).add(up.scale(-s)), c.add(right.scale(s)).add(up.scale(-s)), c.add(right.scale(s)).add(up.scale(s)), c.add(right.scale(-s)).add(up.scale(s))};
        for (Vec3 v : wall) b.addVertex(m, (float) (v.x - eye.x), (float) (v.y - eye.y), (float) (v.z - eye.z)).setColor(255, 0, 255, 255);
        double r = d + 30, y = gy + .04;
        double[][] floor = {{-r, -r}, {r, -r}, {r, r}, {-r, r}};
        for (double[] q : floor) b.addVertex(m, (float) (mob.x + q[0] - eye.x), (float) (y - eye.y), (float) (mob.z + q[1] - eye.z)).setColor(255, 0, 255, 255);
        RenderSystem.disableBlend(); RenderSystem.depthMask(true);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        draw(b);
        RenderSystem.enableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
    }
    private static BufferBuilder begin() { return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR); }
    private static void draw(BufferBuilder buffer) { var mesh = buffer.build(); if (mesh != null) BufferUploader.drawWithShader(mesh); }

    // ---- post chain (bloom, ink) ----

    private static float[] bloom;
    /** Ink of this frame for the post chain: 0 none, 1 white on black, 2 black on white (set by the cinematic for 開天). */
    static float ink;
    /** The letterbox this frame (share of the height per bar), kept black through the inked frames. */
    static float bar;
    static boolean bloomPending() { return bloom != null; }

    private static void planBloom(PoseStack pose, Camera camera, List<Frame> frames, float partial) {
        Frame f = localFrame(partial);
        if (f == null) {
            Frame near = null;
            for (Frame g : frames) if (near == null || g.anchor().distanceToSqr(camera.getPosition()) < near.anchor().distanceToSqr(camera.getPosition())) near = g;
            f = near;
        }
        if (f == null) return;
        double on = SwordRainDraw.night(f), c = f.attackAge(), burst = 0, warp = 0, radius = 0;
        Vec3 at = c >= F1 ? SwordRainDraw.giantTip(f) : f.anchor().add(0, SwordRainDraw.DIAL_HEIGHT, 0);
        // Each blade of 開天 that lands bursts the bloom and sends a ripple of bent light out over the frame (the shader's warp, as Purple's).
        for (int k = 0; k < IMPACTS.length; k++) {
            double t = c - IMPACTS[k], s = k == 0 ? 1 : .7;
            if (t < 0 || t >= 24) continue;
            burst = Math.max(burst, s * Math.max(0, 1 - t / 20));
            // Owner, 2026-11-24: thrown out harder and faster - a strong ring racing off the frame in well under a second.
            if (t < 14) { warp = 1.7 * s * Math.pow(1 - t / 14, 1.5); radius = .06 + t * .085; }
            at = SwordRainDraw.bladeGround(f, k, null);
        }
        // The light spreading over the held wall before the rise (owner, 2026-11-24): a flash of bloom and a quick ring from the wall's heart.
        double hf = c - SwordRainDraw.HUSH_FLARE;
        if (hf >= 0 && hf < 14) {
            double y = Math.toRadians(f.yaw());
            at = f.anchor().add(Math.sin(y) * WALL_BACK, WALL_UP, -Math.cos(y) * WALL_BACK);
            burst = Math.max(burst, .45 * (1 - hf / 14));
            warp = .8 * (1 - hf / 10); radius = .05 + hf * .06;
            if (hf >= 10) warp = 0;
        }
        // The summon's burst ripples out from the caster, and the sword into the lens bends the whole frame (owner: used where it makes sense).
        double sb = f.age() - BANG;
        if (c < 0 && sb >= 0 && sb < 18) { warp = .55 * (1 - sb / 18); radius = .05 + sb * .03; at = SwordRainDraw.caster(f).add(0, 1, 0); }
        double lh = c - SwordRainDraw.LENS_HIT;
        if (lh >= 0 && lh < 12) {
            warp = .7 * (1 - lh / 12); radius = .04 + lh * .04;
            at = camera.getPosition().add(new Vec3(camera.getLookVector()).scale(8));
        }
        // Colours torn apart for a few frames after each blow of 開天.
        double ab = 0;
        for (int k = 0; k < IMPACTS.length; k++) { double t = c - IMPACTS[k]; if (t >= 0 && t < 10) ab = Math.max(ab, (k == 0 ? .012 : .008) * (1 - t / 10)); }
        if (lh >= 0 && lh < 5) ab = Math.max(ab, .008 * (1 - lh / 5));
        if (lh >= 0 && lh < 7) GatePostFx.glitch = (float) (.55 * (1 - lh / 7));  // the broken glass tearing as it goes
        // The caster glitching out of the frame as they vanish from the ground.
        double gl = f.attackAge() < 0 ? f.age() - (JUMP - GLITCH) : -1;
        if (gl >= 0 && gl < GLITCH + 3) {
            double g = gl < GLITCH ? Math.pow(gl / GLITCH, 1.5) * (.6 + .4 * Math.abs(Math.sin(gl * 2.3))) : .35 * (1 - (gl - GLITCH) / 3);
            GatePostFx.glitch = (float) g;
            ab = Math.max(ab, .018 * g);
        }
        GatePostFx.aberration = (float) ab;
        GatePostFx.grade = (float) (.85 * on);  // the world cooled and dimmed while the spell holds the sky
        Vec3 src = at.subtract(camera.getPosition());
        var clip = new org.joml.Vector4f((float) src.x, (float) src.y, (float) src.z, 1)
                .mul(pose.last().pose()).mul(RenderSystem.getModelViewMatrix()).mul(RenderSystem.getProjectionMatrix());
        boolean seen = clip.w > .001f;
        bloom = new float[]{(float) (net.godwand.config.GodWandConfig.CLIENT.bloomStrength * (f.attackAge() >= 0 ? 1.6 : 1.05) * on), (float) (seen ? burst : 0),
                seen ? clip.x / clip.w * .5f + .5f : .5f, seen ? clip.y / clip.w * .5f + .5f : .5f, partial, seen ? (float) warp : 0, (float) radius, (float) (f.age() / 20)};
    }

    private record Deferred(Matrix4f pose, Matrix4f modelView, Matrix4f projection, Camera camera, float partial) {}
    private static Deferred deferred;
    /** As the Gate: with a shaderpack the level pass repaints immediate geometry, so draw after it in {@link #flushPostFx}. */
    public static boolean deferForShaderPack(PoseStack pose, Camera camera, float partial) {
        if (!FugaRenderer.shaderPackDefers()) return false;
        if (CASTS.isEmpty() && PLANTED.isEmpty() && STUCK.isEmpty()) { deferred = null; return true; }
        deferred = new Deferred(new Matrix4f(pose.last().pose()), new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), camera, partial);
        return true;
    }
    /** After the level pass (see AtomicPostFx): the deferred world pass, then bloom and the 開天 ink. */
    public static void flushPostFx() {
        var d = deferred; deferred = null;
        if (d != null) {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            var stack = RenderSystem.getModelViewStack();
            stack.pushMatrix(); stack.set(d.modelView()); RenderSystem.applyModelViewMatrix();
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(d.projection(), com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
            var pose = new PoseStack(); pose.last().pose().set(d.pose());
            try { render(pose, d.camera(), d.partial()); }
            finally { RenderSystem.restoreProjectionMatrix(); stack.popMatrix(); RenderSystem.applyModelViewMatrix(); }
        }
        float[] b = bloom; bloom = null;
        if (b != null) GatePostFx.process(b[0], b[1], b[2], b[3], b[4], ink, bar, b[5], b[6], b[7]);
    }
}
