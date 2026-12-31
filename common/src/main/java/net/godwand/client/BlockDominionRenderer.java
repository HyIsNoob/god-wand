package net.godwand.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.godwand.config.GodWandConfig;
import net.godwand.network.BlockDominionStatePayload;
import net.godwand.skill.BlockDominionBrain;
import net.godwand.skill.BlockDominionPalette;
import net.godwand.skill.BlockDominionRules;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/**
 * Milestone 4 Block Dominion renderer — Purple-grade volumetric visual standard:
 * - Two-pass custom GLSL rendering (BODY alpha-blend + GLOW additive)
 * - Material Resonance: live color adaptation across aura, wing feather plumes, smoke, lightning, impact frame & HUD
 * - Sculpted multi-scale anatomical Block Wings + Low-Altitude Ground Wash
 * - Earthen Surge vortex pickup, Floating Railgun Ring, Aerial Orbital Meteor Barrage, and 130+ stone swarm
 * - Compact resonant BlockDominionHud beside hotbar + crosshair volley arc.
 */
public final class BlockDominionRenderer {
    private static final int WING_TRAIL_LEN = 18;

    private static final class VisualBlock {
        BlockState state;
        Vec3 pos;
        Vec3 prevPos;
        Vec3 vel = Vec3.ZERO;
        Vec3 scale;
        Vec3 prevScale;
        float spinPhase;
        final Quaternionf rot = new Quaternionf();
        final Quaternionf prevRot = new Quaternionf();
        boolean rotInit;
        Vec3 pickupOrigin;
        long pickupStartTick = -1000;
        int pickupDelay = 0;
        int pickupDuration = 11;
        boolean surgeTech = false;
        boolean lockSparked = false;
        Vec3 morphOrigin;
        long morphStartTick = -1000;
        int morphDuration = 8;
        int morphDelay = 0;
        double morphArcLift = 0.0;

        VisualBlock(BlockState state, Vec3 startPos, float startScale, float spinPhase) {
            this.state = state;
            this.pos = startPos;
            this.prevPos = startPos;
            this.scale = new Vec3(startScale, startScale, startScale);
            this.prevScale = this.scale;
            this.spinPhase = spinPhase;
        }
    }

    private static final class ParryBurst {
        final int playerId;
        final Vec3 direction;
        final BlockState state;
        final long startTick;

        ParryBurst(int playerId, Vec3 direction, BlockState state, long startTick) {
            this.playerId = playerId;
            this.direction = direction.lengthSqr() > 1e-4 ? direction.normalize() : new Vec3(0, 0, 1);
            this.state = state;
            this.startTick = startTick;
        }
    }

    private static final class WaveBurst {
        final int playerId;
        final Vec3 axis;
        final double maxRadius;
        final int duration;
        final long startTick;
        final long seed;
        final int pR, pG, pB;
        final int dR, dG, dB;

        WaveBurst(int playerId, Vec3 axis, double maxRadius, int duration, long startTick, BlockDominionPalette pal) {
            this.playerId = playerId;
            this.axis = axis.lengthSqr() > 1e-4 ? axis.normalize() : new Vec3(0, 1, 0);
            this.maxRadius = maxRadius;
            this.duration = duration;
            this.startTick = startTick;
            this.seed = startTick * 37L + playerId * 13L;
            this.pR = pal.primaryR;
            this.pG = pal.primaryG;
            this.pB = pal.primaryB;
            this.dR = pal.darkR;
            this.dG = pal.darkG;
            this.dB = pal.darkB;
        }
    }

    private static final class StepFlash {
        final Vec3 pos;
        final long startTick;
        final int pR, pG, pB;
        final int dR, dG, dB;

        StepFlash(Vec3 pos, long startTick, BlockDominionPalette pal) {
            this.pos = pos;
            this.startTick = startTick;
            this.pR = pal.primaryR;
            this.pG = pal.primaryG;
            this.pB = pal.primaryB;
            this.dR = pal.darkR;
            this.dG = pal.darkG;
            this.dB = pal.darkB;
        }
    }

    private static final class ClientFormation {
        BlockDominionRules.Mode mode = BlockDominionRules.Mode.OFF;
        BlockDominionBrain.FormationKind formation = BlockDominionBrain.FormationKind.IDLE;
        BlockDominionPalette palette = BlockDominionPalette.SOVEREIGN_GOLD;
        // Smoothly interpolated RGB channels so resonance shifts look fluid and organic
        float pR = 248, pG = 206, pB = 84;
        float hR = 255, hG = 240, hB = 174;
        float dR = 30, dG = 22, dB = 14;
        float mR = 148, mG = 108, mB = 38;

        Vec3 threatPrimary = new Vec3(0, 0, 1);
        Vec3 threatSecondary = Vec3.ZERO;
        boolean stowed;
        boolean volleyCharging;
        boolean hiddenInCutscene;
        boolean flying;
        boolean boosting;
        boolean boostHeldBack;
        boolean glideMode;
        boolean airStairs;
        boolean stairAscending;
        boolean umbrella;
        boolean rapidFiring;
        boolean liquidStride;
        boolean sovereignPerch;
        boolean meteorDiving;
        int meteorTier;
        float meteorFold;
        float prevMeteorFold;
        int volleyTicks;
        long unfoldStartTick = -1000;
        long shieldStartTick = -1000;
        long lastFlapSoundTick = -1000;
        long edgeSpreadStartTick = -1000;
        Vec3 edgeSpreadOriginOffset = Vec3.ZERO;
        double edgeSpreadMaxDist = 5.8;
        double edgeSpreadDuration = 16.0;
        float edgeSpreadIntensity = 1.0f;
        boolean fullWingArmed = true;
        long lastUpdateTick;
        Vec3 lastOwnerChest;
        final List<VisualBlock> blocks = new ArrayList<>();
        final ArrayDeque<Vec3> leftWingTrail = new ArrayDeque<>(WING_TRAIL_LEN);
        final ArrayDeque<Vec3> rightWingTrail = new ArrayDeque<>(WING_TRAIL_LEN);
        // Fixed 7-slot ring buffer for world-anchored stepping stones so ONLY the oldest tail block recycles forward
        // while the other 6 steps stay 100% motionless under the player's boots (zero block-shifting jitter!).
        final Vec3[] stepSlots = new Vec3[7];
        int stepCount;
        int stepCursor;
        Vec3 lastStepAnchor;

        int pr() { return Mth.clamp(Math.round(pR), 0, 255); }
        int pg() { return Mth.clamp(Math.round(pG), 0, 255); }
        int pb() { return Mth.clamp(Math.round(pB), 0, 255); }
        int hr() { return Mth.clamp(Math.round(hR), 0, 255); }
        int hg() { return Mth.clamp(Math.round(hG), 0, 255); }
        int hb() { return Mth.clamp(Math.round(hB), 0, 255); }
        int dr() { return Mth.clamp(Math.round(dR), 0, 255); }
        int dg() { return Mth.clamp(Math.round(dG), 0, 255); }
        int db() { return Mth.clamp(Math.round(dB), 0, 255); }
        int mr() { return Mth.clamp(Math.round(mR), 0, 255); }
        int mg() { return Mth.clamp(Math.round(mG), 0, 255); }
        int mb() { return Mth.clamp(Math.round(mB), 0, 255); }

        void stepPalette() {
            float rate = 0.14f;
            pR = Mth.lerp(rate, pR, palette.primaryR);
            pG = Mth.lerp(rate, pG, palette.primaryG);
            pB = Mth.lerp(rate, pB, palette.primaryB);
            hR = Mth.lerp(rate, hR, palette.hotR);
            hG = Mth.lerp(rate, hG, palette.hotG);
            hB = Mth.lerp(rate, hB, palette.hotB);
            dR = Mth.lerp(rate, dR, palette.darkR);
            dG = Mth.lerp(rate, dG, palette.darkG);
            dB = Mth.lerp(rate, dB, palette.darkB);
            mR = Mth.lerp(rate, mR, palette.midR);
            mG = Mth.lerp(rate, mG, palette.midG);
            mB = Mth.lerp(rate, mB, palette.midB);
        }
    }

    private static final class ClientCage {
        final int casterId;
        final int targetId;
        final Vec3 anchor;
        final List<BlockState> blocks;
        final List<Vec3> launchOrigins;
        final long startTick;
        final BlockDominionPalette palette;
        final double yawOffset;
        boolean impaled;
        long impaleTick = -1;
        boolean victimKilled;
        Vec3 impalePos;
        Vec3[] impaleDirs;
        float bbWidth = 0.7f;
        float bbHeight = 1.8f;

        ClientCage(int casterId, int targetId, Vec3 anchor, List<BlockState> blocks,
                   List<Vec3> launchOrigins, long startTick, BlockDominionPalette palette, double yawOffset) {
            this.casterId = casterId;
            this.targetId = targetId;
            this.anchor = anchor;
            this.blocks = blocks;
            this.launchOrigins = launchOrigins;
            this.startTick = startTick;
            this.palette = palette;
            this.yawOffset = yawOffset;
        }
    }

    /** Temporary rising Sky Pillar (2x Shift, up to 48 blocks) for escaping mobs or launching straight into Block Wings! */
    private static final class ClientPillar {
        final int casterId;
        final double baseX, baseY, baseZ;
        final int maxBlocks;
        final long startTick;
        final BlockDominionPalette palette;
        final List<BlockState> blocks = new ArrayList<>();
        final List<Vec3> blockOrigins = new ArrayList<>();
        final List<Double> blockBornTicks = new ArrayList<>();
        double height = 0.0;
        double prevHeight = 0.0;
        boolean rising = true;
        long stoppedAtTick = -1;
        long spreadStartTick;

        ClientPillar(int casterId, double baseX, double baseY, double baseZ, int maxBlocks,
                     long startTick, BlockDominionPalette palette) {
            this.casterId = casterId;
            this.baseX = baseX;
            this.baseY = baseY;
            this.baseZ = baseZ;
            this.maxBlocks = Math.max(1, maxBlocks);
            this.startTick = startTick;
            this.palette = palette;
            this.spreadStartTick = startTick;
        }

        void addSegment(BlockState state, Vec3 origin, double bornTick) {
            blocks.add(state);
            blockOrigins.add(origin);
            blockBornTicks.add(bornTick);
        }

        double renderedHeight(Entity caster, float tickDelta) {
            double h = Math.max(0.18, Mth.lerp(tickDelta, prevHeight, height));
            if (caster != null) {
                Vec3 cPos = caster.getPosition(tickDelta);
                double dx = cPos.x - baseX;
                double dz = cPos.z - baseZ;
                if (dx * dx + dz * dz <= 1.65 * 1.65 && (rising || cPos.y < baseY + h)) {
                    h = Math.min(h, Math.max(0.18, cPos.y - baseY));
                }
            }
            return h;
        }
    }

    /** Plants the lingering crossed Stone Lance monument at the kill spot; snaps to ground only for ground-level kills so aerial kills never teleport or duplicate onto the floor. */
    private static void spawnImpaledMonument(ClientLevel world, Vec3 hitPos, List<BlockState> mats,
                                             Vec3[] dirs, long now, BlockDominionPalette pal) {
        double pinY = hitPos.y;
        int gx = Mth.floor(hitPos.x), gz = Mth.floor(hitPos.z);
        if (world != null && world.getChunkSource().hasChunk(gx >> 4, gz >> 4)) {
            int groundY = findLocalGroundY(world, gx, gz, Mth.floor(hitPos.y), 4, 7);
            if (groundY != Integer.MIN_VALUE && Math.abs(hitPos.y - (groundY + 1.44)) <= 2.4) {
                pinY = groundY + 1.44;
            }
        }
        if (IMPALED_MONUMENTS.size() >= 10) IMPALED_MONUMENTS.remove(0);
        IMPALED_MONUMENTS.add(new ImpaledMonument(new Vec3(hitPos.x, pinY, hitPos.z), mats, dirs, now, pal));
    }

    /** Lingering crossed Stone Lance monument pinned through a slain victim's death spot into the ground (~4.8s). */
    private record ImpaledMonument(Vec3 pinPos, List<BlockState> blocks, Vec3[] spearDirs,
                                   long startTick, BlockDominionPalette palette) {}

    /** Crisp 7-tick Railgun muzzle flash & electromagnetic tracer beam on rapid-fire shot. */
    private record MuzzleTracer(Vec3 origin, Vec3 dir, long startTick, BlockDominionPalette palette) {}

    /** Multi-tier Meteor Strike impact blast dome, rising thermal fire pillar & molten volcanic ground scorch! */
    private record MeteorBlast(Vec3 pos, int tier, long startTick) {}

    /** Bright radial seismic ground shockwave flash under upheaved real terrain on Hero Landing / Meteor Strike. */
    private record LandingFlash(Vec3 pos, double maxRadius, long startTick, BlockDominionPalette palette, boolean meteor, int tier) {}

    /** Deferred projectile Mach cone & wake queued by DominionBlockEntityRenderer under Iris/Oculus shaders. */
    private record ProjectileWake(Vec3 worldPos, Vec3 dir, boolean volley, int entityId, BlockDominionPalette palette) {}

    /** Captured world matrices for drawing volumetric GLSL VFX after Iris/Oculus finishes the level pass. */
    private record DeferredVolumetric(Matrix4f pose, Matrix4f modelView, Matrix4f projection, Camera camera, float tickDelta) {}

    private static final Map<Integer, ClientFormation> FORMATIONS = new HashMap<>();
    private static final Map<Long, ClientCage> ACTIVE_CAGES = new HashMap<>();
    private static final Map<Integer, ClientPillar> ACTIVE_PILLARS = new HashMap<>();
    private static final List<ImpaledMonument> IMPALED_MONUMENTS = new ArrayList<>();
    private static final List<MuzzleTracer> MUZZLE_TRACERS = new ArrayList<>();
    private static final List<MeteorBlast> METEOR_BLASTS = new ArrayList<>();
    private static final List<LandingFlash> LANDING_FLASHES = new ArrayList<>();
    private static final List<ProjectileWake> PROJECTILE_WAKES = new ArrayList<>();
    private static DeferredVolumetric deferredVolumetric;
    private static final List<ParryBurst> PARRIES = new ArrayList<>();
    private static final List<WaveBurst> WAVES = new ArrayList<>();
    private static final List<StepFlash> STEP_FLASHES = new ArrayList<>();
    private static ClientLevel world;

    private static int impactFrameTicks;
    private static int impactFrameMax = 3;
    private static int impactFrameSeed;
    private static float impactFrameIntensity = 1.0f;
    private static int impactR = 255, impactG = 218, impactB = 108;

    // Cinematic flight camera banking & smooth speed/charge FOV
    private static float camRollDeg, prevCamRollDeg;
    private static float camFovMul = 1.0f, prevCamFovMul = 1.0f;
    private static float lastPlayerYaw = Float.NaN;

    private BlockDominionRenderer() {}

    public static void reset() {
        FORMATIONS.clear();
        ACTIVE_CAGES.clear();
        ACTIVE_PILLARS.clear();
        IMPALED_MONUMENTS.clear();
        MUZZLE_TRACERS.clear();
        METEOR_BLASTS.clear();
        LANDING_FLASHES.clear();
        PROJECTILE_WAKES.clear();
        deferredVolumetric = null;
        PARRIES.clear();
        WAVES.clear();
        STEP_FLASHES.clear();
        DominionParticles.clear();
        DominionPostFx.reset();
        BlockDominionPose.reset();
        impactFrameTicks = 0;
        camRollDeg = prevCamRollDeg = 0f;
        camFovMul = prevCamFovMul = 1.0f;
        lastPlayerYaw = Float.NaN;
        world = null;
        BlockDominionSounds.reset();
    }

    /** Smooth aerodynamic camera banking roll in degrees during Block Wings flight (read by GameRendererMixin). */
    public static float cameraRollDegrees(float tickDelta) {
        return Mth.lerp(tickDelta, prevCamRollDeg, camRollDeg);
    }

    /** Smooth dynamic FOV multiplier for Block Wings Mach/Jet flight and Volley/Meteor charge. */
    public static double fovMultiplier(float tickDelta) {
        return Mth.lerp(tickDelta, prevCamFovMul, camFovMul);
    }

    public static boolean isLocalManualActive() {
        ClientFormation f = localFormation();
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && !f.hiddenInCutscene;
    }

    public static int localReserveCount() {
        ClientFormation f = localFormation();
        return f == null ? 0 : f.blocks.size();
    }

    private static long cageKey(int casterId, int targetId) {
        return (((long) casterId) << 32) | (targetId & 0xffffffffL);
    }

    public static boolean hasLocalActiveCage() {
        return localActiveCageCount() > 0;
    }

    public static boolean hasLocalPillar() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && ACTIVE_PILLARS.containsKey(mc.player.getId());
    }

    public static boolean isLocalPillarRising() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        ClientPillar p = ACTIVE_PILLARS.get(mc.player.getId());
        return p != null && p.rising;
    }

    public static int localPillarBlockCount() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return 0;
        ClientPillar p = ACTIVE_PILLARS.get(mc.player.getId());
        return p == null ? 0 : Math.max(p.blocks.size(), Mth.ceil(p.height));
    }

    /** Returns {baseX, baseY, baseZ, height, risingFlag} for the local player's Sky Pillar, or null if none. */
    public static double[] localPillarState() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return null;
        ClientPillar p = ACTIVE_PILLARS.get(mc.player.getId());
        if (p == null) return null;
        return new double[]{p.baseX, p.baseY, p.baseZ, p.height, p.rising ? 1.0 : 0.0, p.maxBlocks};
    }

    private static void triggerEdgeSpread(ClientFormation f, long startTick, Vec3 originOffset,
                                          double maxDist, double duration, float intensity) {
        if (f == null) return;
        f.edgeSpreadStartTick = startTick;
        f.edgeSpreadOriginOffset = originOffset == null ? Vec3.ZERO : originOffset;
        f.edgeSpreadMaxDist = maxDist;
        f.edgeSpreadDuration = duration;
        f.edgeSpreadIntensity = intensity;
    }

    public static int localActiveCageCount() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return 0;
        int myId = mc.player.getId();
        int n = 0;
        for (ClientCage c : ACTIVE_CAGES.values()) {
            if (c.casterId == myId) n++;
        }
        return n;
    }

    public static boolean isLocalWingFlying() {
        ClientFormation f = localFormation();
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && f.flying && !f.hiddenInCutscene;
    }

    public static boolean isLocalAirStairs() {
        ClientFormation f = localFormation();
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && f.airStairs && !f.flying && !f.hiddenInCutscene;
    }

    /** An addon stopped the boost and the key has not been let go of since. */
    public static boolean isLocalBoostHeldBack() {
        ClientFormation f = localFormation();
        return f != null && f.boostHeldBack;
    }

    public static boolean isLocalGlideMode() {
        ClientFormation f = localFormation();
        return f != null && f.glideMode;
    }

    /** Client API backing query; returns only a recent synchronized flight mode. */
    public static net.godwand.api.client.GodWandClientApi.FlightMode wingFlightMode(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        Minecraft mc = Minecraft.getInstance();
        if (f == null || mc == null || mc.level == null || f.mode != BlockDominionRules.Mode.MANUAL
                || !f.flying || f.hiddenInCutscene || mc.level.getGameTime() - f.lastUpdateTick > 100L) {
            return net.godwand.api.client.GodWandClientApi.FlightMode.INACTIVE;
        }
        return (f.glideMode || f.boosting)
                ? net.godwand.api.client.GodWandClientApi.FlightMode.GLIDE_MACH
                : net.godwand.api.client.GodWandClientApi.FlightMode.HOVER;
    }

    public static boolean isLocalStowed() {
        ClientFormation f = localFormation();
        return f != null && f.stowed;
    }

    public static boolean isLocalHiddenInCutscene() {
        var me = Minecraft.getInstance().player;
        if (me == null) return false;
        ClientFormation f = FORMATIONS.get(me.getId());
        return f != null && f.hiddenInCutscene;
    }

    public static boolean isLocalVolleyCharging() {
        ClientFormation f = localFormation();
        return f != null && f.volleyCharging;
    }

    public static boolean isEntityActive(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        return f != null && f.mode != BlockDominionRules.Mode.OFF && !f.hiddenInCutscene;
    }

    public static boolean isEntityWingFlying(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && f.flying && !f.hiddenInCutscene;
    }

    public static boolean isEntityVolleyCharging(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        return f != null && f.volleyCharging;
    }

    public static BlockDominionPalette localPalette() {
        ClientFormation f = localFormation();
        return f == null ? BlockDominionPalette.SOVEREIGN_GOLD : f.palette;
    }

    private static boolean useSovereignPerch(ClientFormation f) {
        return f.formation == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH
                && GodWandConfig.CLIENT.dominionWingPerch;
    }

    public static boolean isSovereignPerchVisual(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && !f.hiddenInCutscene && useSovereignPerch(f);
    }

    private static boolean useActiveHoverBeats(ClientFormation f) {
        return f.formation == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH
                && !GodWandConfig.CLIENT.dominionWingPerch;
    }

    public static boolean isActiveHoverBeatsVisual(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        return f != null && f.mode == BlockDominionRules.Mode.MANUAL && !f.hiddenInCutscene && useActiveHoverBeats(f);
    }

    public static BlockDominionBrain.FormationKind formationOf(int entityId) {
        ClientFormation f = FORMATIONS.get(entityId);
        if (f == null || f.mode != BlockDominionRules.Mode.MANUAL || f.hiddenInCutscene) {
            return BlockDominionBrain.FormationKind.IDLE;
        }
        if (f.formation == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH && !GodWandConfig.CLIENT.dominionWingPerch) {
            return BlockDominionBrain.FormationKind.WINGS_HOVER;
        }
        return f.formation;
    }

    private static ClientFormation localFormation() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return null;
        return FORMATIONS.get(mc.player.getId());
    }

    private static void triggerImpactFrame(int ticks, float intensity, int seed, BlockDominionPalette pal) {
        if (DominionPostFx.ready()) {
            DominionPostFx.triggerImpact(ticks, pal);
            return;
        }
        impactFrameTicks = Math.max(impactFrameTicks, ticks);
        impactFrameMax = Math.max(1, ticks);
        impactFrameIntensity = intensity;
        impactFrameSeed = seed;
        impactR = pal.primaryR;
        impactG = pal.primaryG;
        impactB = pal.primaryB;
    }

    private static BlockState decodeState(int id) {
        if (id <= 0) return Blocks.STONE.defaultBlockState();
        BlockState state = Block.stateById(id);
        return state == null || state.isAir() ? Blocks.STONE.defaultBlockState() : state;
    }

    public static void receive(BlockDominionStatePayload payload) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != world) {
            reset();
            world = current;
        }
        if (world == null) return;
        long now = world.getGameTime();

        BlockDominionRules.Mode mode = BlockDominionRules.Mode.byOrdinal(payload.mode());
        if (mode == BlockDominionRules.Mode.OFF && payload.blockStateIds().length == 0) {
            FORMATIONS.remove(payload.playerId());
            ACTIVE_PILLARS.remove(payload.playerId());
            BlockDominionSounds.stopLoop(payload.playerId());
            BlockDominionSounds.stopVolleyCharge(payload.playerId());
            return;
        }

        ClientFormation f = FORMATIONS.computeIfAbsent(payload.playerId(), k -> new ClientFormation());
        boolean wasStowed = f.stowed;
        boolean wasVolley = f.volleyCharging;
        BlockDominionBrain.FormationKind prevFormation = f.formation;

        f.mode = mode;
        f.stowed = (payload.flags() & BlockDominionRules.FLAG_STOWED) != 0;
        f.volleyCharging = (payload.flags() & BlockDominionRules.FLAG_VOLLEY_CHARGING) != 0;
        f.hiddenInCutscene = (payload.flags() & BlockDominionRules.FLAG_HIDDEN) != 0;
        f.flying = (payload.flags() & BlockDominionRules.FLAG_FLYING) != 0;
        f.boosting = (payload.flags() & BlockDominionRules.FLAG_BOOSTING) != 0;
        f.boostHeldBack = (payload.flags() & BlockDominionRules.FLAG_BOOST_HELD_BACK) != 0;
        f.glideMode = (payload.flags() & BlockDominionRules.FLAG_GLIDE_MODE) != 0;
        f.airStairs = (payload.flags() & BlockDominionRules.FLAG_AIR_STAIRS) != 0;
        f.stairAscending = (payload.flags() & BlockDominionRules.FLAG_STAIR_ASCEND) != 0;
        f.umbrella = (payload.flags() & BlockDominionRules.FLAG_UMBRELLA) != 0;
        f.rapidFiring = (payload.flags() & BlockDominionRules.FLAG_RAPID_FIRING) != 0;
        f.liquidStride = (payload.flags() & BlockDominionRules.FLAG_LIQUID_STRIDE) != 0;
        f.sovereignPerch = (payload.flags() & BlockDominionRules.FLAG_PERCH) != 0;
        f.meteorDiving = (payload.flags() & BlockDominionRules.FLAG_METEOR_DIVE) != 0;
        f.meteorTier = (payload.flags() & BlockDominionRules.FLAG_METEOR_TIER3) != 0 ? 3
                : (payload.flags() & BlockDominionRules.FLAG_METEOR_TIER2) != 0 ? 2
                : (f.meteorDiving ? 1 : 0);
        f.volleyTicks = payload.volleyTicks();
        f.formation = BlockDominionBrain.FormationKind.byOrdinal(payload.formationKind());
        f.threatPrimary = new Vec3(payload.threat1X(), payload.threat1Y(), payload.threat1Z());
        f.threatSecondary = new Vec3(payload.threat2X(), payload.threat2Y(), payload.threat2Z());
        f.lastUpdateTick = now;

        Entity owner = world.getEntity(payload.playerId());
        Vec3 ownerPos = owner != null ? owner.position().add(0, 1.25, 0)
                : new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc.player != null && mc.player.getId() == payload.playerId();
        int[] ids = payload.blockStateIds();
        int oldSize = f.blocks.size();

        // State-preserving multiset sync: keeps existing VisualBlocks in their EXACT physical slots & textures
        // even after reassignNearestSlots() reorders f.blocks (eliminates block swapping & material flicker!).
        Map<Integer, Integer> targetCounts = new HashMap<>();
        for (int id : ids) targetCounts.merge(id, 1, Integer::sum);

        Map<Integer, Integer> keptCounts = new HashMap<>();
        List<VisualBlock> removedBlocks = new ArrayList<>();
        for (int i = f.blocks.size() - 1; i >= 0; i--) {
            int curId = Block.getId(f.blocks.get(i).state);
            int want = targetCounts.getOrDefault(curId, 0);
            int have = keptCounts.getOrDefault(curId, 0);
            if (have < want) {
                keptCounts.put(curId, have + 1);
            } else {
                removedBlocks.add(f.blocks.remove(i));
            }
        }

        List<BlockState> toAdd = new ArrayList<>();
        Map<Integer, Integer> addedSoFar = new HashMap<>(keptCounts);
        for (int id : ids) {
            int have = addedSoFar.getOrDefault(id, 0);
            int want = targetCounts.getOrDefault(id, 0);
            if (have < want) {
                addedSoFar.put(id, have + 1);
                toAdd.add(decodeState(id));
            }
        }

        boolean isSurgeEvent = payload.eventKind() == BlockDominionRules.EVENT_SURGE;
        int addedCount = Math.max(1, toAdd.size());
        for (int idx = 0; idx < toAdd.size(); idx++) {
            BlockState st = toAdd.get(idx);
            boolean isPickup = (payload.eventKind() == BlockDominionRules.EVENT_PICKUP || isSurgeEvent);
            Vec3 spawnPos;
            if (isSurgeEvent) {
                // Concentric expanding spiral ring so blocks erupt sequentially like modular armor plates
                double frac = addedCount <= 1 ? 0.0 : (double) idx / (addedCount - 1);
                double ang = (idx * 2.3999632) + (now * 0.17);
                double rad = 2.2 + frac * 3.4 + ((idx % 2) * 0.45);
                spawnPos = new Vec3(payload.eventX() + Math.cos(ang) * rad, payload.eventY() - 0.18, payload.eventZ() + Math.sin(ang) * rad);
            } else {
                spawnPos = isPickup ? new Vec3(payload.eventX(), payload.eventY(), payload.eventZ()) : ownerPos;
            }
            float startScale = isSurgeEvent ? 0.0f : (isPickup ? 0.94f : 0.25f);
            VisualBlock vb = new VisualBlock(st, spawnPos, startScale, ((f.blocks.size() + idx) * 1.37f) % 6.283f);
            if (isPickup) {
                vb.pickupOrigin = spawnPos;
                vb.pickupStartTick = now;
                vb.lockSparked = false;
                if (isSurgeEvent) {
                    vb.surgeTech = true;
                    vb.pickupDelay = addedCount <= 1 ? 0 : (idx * 15) / (addedCount - 1);
                    vb.pickupDuration = 10;
                } else {
                    vb.surgeTech = false;
                    vb.pickupDelay = 0;
                    vb.pickupDuration = 11;
                }
            }
            f.blocks.add(vb);
        }

        // Update Material Resonance palette dynamically from the live reserve!
        // Keep the previous resonant palette when a Volley/Orbital Barrage empties the reserve so its
        // impact frame and release shockwaves glow in the exact material color of the launched blocks.
        if (!f.blocks.isEmpty()) {
            List<BlockState> states = new ArrayList<>(f.blocks.size());
            for (VisualBlock vb : f.blocks) states.add(vb.state);
            f.palette = BlockDominionPalette.resolveStates(states);
        } else if (payload.eventKind() != BlockDominionRules.EVENT_VOLLEY
                && payload.eventKind() != BlockDominionRules.EVENT_ORBITAL_BARRAGE
                && payload.eventKind() != BlockDominionRules.EVENT_METEOR_STRIKE
                && oldSize == 0) {
            f.palette = BlockDominionPalette.SOVEREIGN_GOLD;
        }
        BlockDominionPalette pal = f.palette;

        if (prevFormation != f.formation && f.blocks.size() > 1 && owner != null) {
            reassignNearestSlots(f, owner, now);
            triggerFormationAssemblyWave(f, prevFormation, now);
        }

        switch (payload.eventKind()) {
            case BlockDominionRules.EVENT_PICKUP -> {
                Vec3 origin = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                DominionParticles.spawnRingBurst(origin, new Vec3(0, 1, 0), 0.55, 8, 0.14,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                BlockDominionSounds.play(origin, SoundEvents.DEEPSLATE_BREAK, 0.42f, 0.90f + Math.min(ids.length, 48) * 0.008f);
                BlockDominionSounds.play(origin, BlockDominionSounds.PICKUP, 0.50f, 0.94f + Math.min(ids.length, 48) * 0.008f);
            }
            case BlockDominionRules.EVENT_SURGE -> {
                Vec3 base = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                addWave(payload.playerId(), new Vec3(0, 1, 0), 7.8, 16, now, pal);
                DominionParticles.spawnRingBurst(base.add(0, 0.35, 0), new Vec3(0, 1, 0), 3.6, 42, 0.30,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                for (int s = 0; s < 10; s++) {
                    double a = (Math.PI * 2.0 * s) / 10.0;
                    Vec3 p = base.add(Math.cos(a) * 2.6, 0.25, Math.sin(a) * 2.6);
                    DominionParticles.spawnSmoke(p, new Vec3(Math.cos(a) * 0.08, 0.09, Math.sin(a) * 0.08),
                            0.72f, 18, pal.midR, pal.midG, pal.midB, 110);
                }
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.88f, 14, pal);
                }
                triggerEdgeSpread(f, now + 12, Vec3.ZERO, 4.8, 14.0, 0.78f);
                BlockDominionSounds.play(base, BlockDominionSounds.SURGE, 1.05f, 0.96f);
            }
            case BlockDominionRules.EVENT_FIRE -> {
                Vec3 muzzle = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                Vec3 aim = owner != null ? owner.getViewVector(1.0f).normalize() : new Vec3(0, 0, 1);
                if (MUZZLE_TRACERS.size() >= 16) MUZZLE_TRACERS.remove(0);
                MUZZLE_TRACERS.add(new MuzzleTracer(muzzle, aim, now, pal));
                BlockDominionSounds.play(muzzle, BlockDominionSounds.FIRE, 0.84f, 0.94f + (float) ((now % 5) * 0.04));
            }
            case BlockDominionRules.EVENT_UNFOLD -> {
                f.unfoldStartTick = now;
                addWave(payload.playerId(), new Vec3(0, 1, 0), 3.4, 14, now, pal);
                DominionParticles.spawnRingBurst(ownerPos, new Vec3(0, 1, 0), 1.4, 16, 0.18,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.36f, 9, pal);
                }
                triggerEdgeSpread(f, now + 4, Vec3.ZERO, 4.4, 13.0, 0.72f);
                BlockDominionSounds.play(ownerPos, BlockDominionSounds.UNFOLD, 0.7f, 1.05f);
            }
            case BlockDominionRules.EVENT_VOLLEY, BlockDominionRules.EVENT_ORBITAL_BARRAGE -> {
                boolean orbital = payload.eventKind() == BlockDominionRules.EVENT_ORBITAL_BARRAGE;
                BlockDominionSounds.stopVolleyCharge(payload.playerId());
                BlockDominionSounds.play(ownerPos, BlockDominionSounds.VOLLEY_RELEASE, 1.1f, orbital ? 0.88f : 1.0f);
                Vec3 aim = owner != null ? owner.getViewVector(1.0f) : new Vec3(0, 0, 1);
                addWave(payload.playerId(), orbital ? new Vec3(0, 1, 0) : aim, orbital ? 6.4 : 5.2, 14, now, pal);
                DominionParticles.spawnRingBurst(ownerPos.add(orbital ? new Vec3(0, 2.2, 0) : aim.scale(1.5)),
                        orbital ? new Vec3(0, 1, 0) : aim, orbital ? 2.4 : 1.8, 34, 0.34,
                        pal.hotR, pal.hotG, pal.hotB, DominionParticles.STYLE_SHARD);
                if (isLocal) {
                    DominionPostFx.triggerShockwave(orbital ? 1.0f : 0.78f, orbital ? 16 : 12, pal);
                    triggerImpactFrame(orbital ? 4 : 3, 1.0f, (int) (now & 63), pal);
                }
            }
            case BlockDominionRules.EVENT_PARRY -> {
                Vec3 threatDir = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                if (PARRIES.size() >= 16) PARRIES.remove(0);
                PARRIES.add(new ParryBurst(payload.playerId(), threatDir, decodeState(payload.eventBlockId()), now));
                Vec3 impactPt = ownerPos.add(threatDir.normalize().scale(1.35));
                DominionParticles.spawnRingBurst(impactPt, threatDir, 0.90, 22, 0.28,
                        pal.hotR, pal.hotG, pal.hotB, DominionParticles.STYLE_SHARD);
                BlockDominionSounds.play(ownerPos, BlockDominionSounds.PARRY, 0.90f, 1.02f);
                BlockDominionSounds.play(ownerPos, SoundEvents.SHIELD_BLOCK, 0.58f, 1.12f);
                // No sakuga impact frame on shields (owner preference: clean defense without screen flash!)
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.42f, 8, pal);
                }
                triggerEdgeSpread(f, now, threatDir.normalize().scale(1.35), 4.6, 13.0, 1.0f);
            }
            case BlockDominionRules.EVENT_HERO_LAND -> {
                f.leftWingTrail.clear();
                f.rightWingTrail.clear();
                Vec3 landPos = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                BlockDominionPose.triggerHeroLanding(payload.playerId(), now);
                spawnSeismicUpheaval(landPos, now, pal, false, 0);
                // Radially kick orbiting blocks slightly outward on touchdown for dramatic anime weight!
                for (VisualBlock vb : f.blocks) {
                    Vec3 out = vb.pos.subtract(landPos);
                    Vec3 horiz = new Vec3(out.x, 0, out.z);
                    Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
                    vb.vel = dir.scale(0.45).add(0, 0.18, 0);
                }
                addWave(payload.playerId(), new Vec3(0, 1, 0), 6.8, 16, now, pal);
                DominionParticles.spawnRingBurst(landPos.add(0, 0.18, 0), new Vec3(0, 1, 0), 2.8, 44, 0.34,
                        pal.hotR, pal.hotG, pal.hotB, DominionParticles.STYLE_SHARD);
                for (int s = 0; s < 10; s++) {
                    double ang = (Math.PI * 2.0 * s) / 10.0;
                    DominionParticles.spawnSmoke(
                            landPos.add(Math.cos(ang) * 2.1, 0.28, Math.sin(ang) * 2.1),
                            new Vec3(Math.cos(ang) * 0.14, 0.08, Math.sin(ang) * 0.14),
                            0.68f, 18, pal.midR, pal.midG, pal.midB, 115);
                }
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.68f, 12, pal);
                }
                BlockDominionSounds.play(landPos, BlockDominionSounds.WING_FLAP, 0.95f, 0.66f);
                BlockDominionSounds.play(landPos, BlockDominionSounds.IMPACT, 0.88f, 0.80f);
            }
            case BlockDominionRules.EVENT_METEOR_STRIKE -> {
                f.leftWingTrail.clear();
                f.rightWingTrail.clear();
                Vec3 impactPos = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                int tier = Mth.clamp(payload.eventBlockId(), 1, 3);
                BlockDominionPose.triggerHeroLanding(payload.playerId(), now);
                spawnSeismicUpheaval(impactPos, now, BlockDominionPalette.INFERNO_OBSIDIAN, true, tier);
                // Radially kick orbiting stone blocks outward in a dramatic seismic ground-slam burst!
                double kickScale = 0.65 + tier * 0.28;
                for (VisualBlock vb : f.blocks) {
                    Vec3 out = vb.pos.subtract(impactPos);
                    Vec3 horiz = new Vec3(out.x, 0, out.z);
                    Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
                    vb.vel = dir.scale(kickScale).add(0, 0.24 + tier * 0.14, 0);
                }
                if (METEOR_BLASTS.size() >= 8) METEOR_BLASTS.remove(0);
                METEOR_BLASTS.add(new MeteorBlast(impactPos, tier, now));
                addWave(payload.playerId(), new Vec3(0, 1, 0), 7.5 + tier * 4.2, 18 + tier * 4, now, BlockDominionPalette.INFERNO_OBSIDIAN);
                addWave(payload.playerId(), new Vec3(0, 1, 0), 4.5 + tier * 2.4, 14 + tier * 2, now, pal);
                DominionParticles.spawnRingBurst(impactPos.add(0, 0.25, 0), new Vec3(0, 1, 0),
                        2.8 + tier * 1.6, 36 * tier, 0.38 + tier * 0.12,
                        255, tier == 3 ? 82 : 128, tier == 3 ? 20 : 32, DominionParticles.STYLE_EMBER);
                DominionParticles.spawnRingBurst(impactPos.add(0, 0.20, 0), new Vec3(0, 1, 0),
                        2.2 + tier * 1.1, 24 * tier, 0.34 + tier * 0.08,
                        255, 238, 165, DominionParticles.STYLE_SHARD);
                for (int s = 0; s < 8 * tier; s++) {
                    double ang = (Math.PI * 2.0 * s) / (8.0 * tier);
                    double r = 1.6 + tier * 1.3;
                    DominionParticles.spawnSmoke(
                            impactPos.add(Math.cos(ang) * r, 0.35, Math.sin(ang) * r),
                            new Vec3(Math.cos(ang) * (0.14 + tier * 0.06), 0.12 + tier * 0.06, Math.sin(ang) * (0.14 + tier * 0.06)),
                            0.75f + tier * 0.32f, 22 + tier * 5,
                            255, tier == 3 ? 76 : 118, 24, 145);
                }
                if (isLocal) {
                    DominionPostFx.triggerShockwave(1.0f, 16 + tier * 4, BlockDominionPalette.INFERNO_OBSIDIAN);
                    triggerImpactFrame(2 + tier, 1.0f, (int) (now & 63), BlockDominionPalette.INFERNO_OBSIDIAN);
                    BlockDominionSounds.playLocalFull(BlockDominionSounds.METEOR_CATACLYSM,
                            1.15f + tier * 0.25f, 1.04f - tier * 0.10f);
                    BlockDominionSounds.playLocalFull(BlockDominionSounds.IMPACT,
                            0.95f + tier * 0.20f, 0.72f - tier * 0.05f);
                } else {
                    BlockDominionSounds.play(impactPos, BlockDominionSounds.METEOR_CATACLYSM,
                            1.50f + tier * 0.45f, 1.04f - tier * 0.10f);
                    BlockDominionSounds.play(impactPos, BlockDominionSounds.IMPACT,
                            1.20f + tier * 0.25f, 0.72f - tier * 0.05f);
                }
            }
            case BlockDominionRules.EVENT_CAGE_START -> {
                Vec3 anchor = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                int targetId = payload.eventBlockId();
                List<BlockState> cageBlocks = new ArrayList<>(BlockDominionRules.CAGE_BLOCK_COUNT);
                List<Vec3> launchOrigins = new ArrayList<>(BlockDominionRules.CAGE_BLOCK_COUNT);
                for (int i = 0; i < BlockDominionRules.CAGE_BLOCK_COUNT; i++) {
                    if (i < removedBlocks.size()) {
                        VisualBlock src = removedBlocks.get(i);
                        cageBlocks.add(src.state);
                        launchOrigins.add(src.pos);
                    } else {
                        BlockState bs = f.blocks.isEmpty()
                                ? Blocks.DEEPSLATE_BRICKS.defaultBlockState()
                                : f.blocks.get(i % f.blocks.size()).state;
                        cageBlocks.add(bs);
                        double ang = (Math.PI * 2.0 * i) / BlockDominionRules.CAGE_BLOCK_COUNT;
                        launchOrigins.add(ownerPos.add(Math.cos(ang) * 1.8, 0.25, Math.sin(ang) * 1.8));
                    }
                }
                double yawOff = owner != null ? Math.toRadians(owner.getYRot()) : 0.35;
                ACTIVE_CAGES.put(cageKey(payload.playerId(), targetId),
                        new ClientCage(payload.playerId(), targetId, anchor, cageBlocks, launchOrigins, now, pal, yawOff));
                DominionParticles.spawnRingBurst(anchor, new Vec3(0, 1, 0), 1.65, 28, 0.26,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.42f, 9, pal);
                }
                BlockDominionSounds.play(anchor, BlockDominionSounds.SHIELD_LOCK, 0.98f, 0.88f);
            }
            case BlockDominionRules.EVENT_CAGE_IMPALE -> {
                Vec3 hitPos = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                int packed = payload.eventBlockId();
                int targetId = packed >>> 1;
                boolean killed = (packed & 1) != 0;
                ClientCage cage = ACTIVE_CAGES.get(cageKey(payload.playerId(), targetId));
                Vec3[] dirs = BlockDominionBrain.cageSpearDirections(
                        BlockDominionRules.CAGE_SPEAR_COUNT, cage != null ? cage.yawOffset : 0.35);
                if (cage != null) {
                    cage.impaled = true;
                    cage.impaleTick = now;
                    cage.victimKilled = killed;
                    cage.impalePos = hitPos;
                    cage.impaleDirs = dirs;
                }
                for (Vec3 d : dirs) {
                    DominionParticles.spawnRingBurst(hitPos.add(d.scale(1.10)), d, 0.92, 12, 0.36,
                            pal.hotR, pal.hotG, pal.hotB, DominionParticles.STYLE_SHARD);
                    DominionParticles.spawn(hitPos.add(d.scale(0.55)), d.scale(0.42), 0.24f, 14, 0.90, 0.0,
                            pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_EMBER);
                }
                // Only plant the monument immediately if the cage was never tracked on this client;
                // otherwise EVENT_CAGE_END hands off smoothly so two sets of lances never overlap/duplicate.
                if (killed && cage == null) {
                    spawnImpaledMonument(world, hitPos, List.of(Blocks.DEEPSLATE_BRICKS.defaultBlockState()), dirs, now, pal);
                }
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.86f, 15, pal);
                    triggerImpactFrame(2, 0.95f, (int) (now & 63), pal);
                    BlockDominionSounds.playLocalFull(BlockDominionSounds.CAGE_IMPALE, 1.15f, 0.94f);
                } else {
                    BlockDominionSounds.play(hitPos, BlockDominionSounds.CAGE_IMPALE, 1.25f, 0.94f);
                }
            }
            case BlockDominionRules.EVENT_CAGE_END -> {
                int targetId = payload.eventBlockId();
                ClientCage old = ACTIVE_CAGES.remove(cageKey(payload.playerId(), targetId));
                if (old != null) {
                    Vec3 endPos = old.impalePos != null ? old.impalePos : old.anchor;
                    if (old.impaled && old.victimKilled) {
                        Vec3[] dirs = old.impaleDirs != null
                                ? old.impaleDirs
                                : BlockDominionBrain.cageSpearDirections(BlockDominionRules.CAGE_SPEAR_COUNT, old.yawOffset);
                        spawnImpaledMonument(world, endPos, old.blocks, dirs, now, old.palette);
                    }
                    DominionParticles.spawnRingBurst(endPos, new Vec3(0, 1, 0), 1.35, 18, 0.20,
                            old.palette.primaryR, old.palette.primaryG, old.palette.primaryB, DominionParticles.STYLE_SHARD);
                }
            }
            case BlockDominionRules.EVENT_FLIGHT_START -> {
                f.leftWingTrail.clear();
                f.rightWingTrail.clear();
                f.lastFlapSoundTick = now;
                addWave(payload.playerId(), new Vec3(0, 1, 0), 3.8, 12, now, pal);
                DominionParticles.spawnRingBurst(ownerPos, new Vec3(0, 1, 0), 1.6, 22, 0.24,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.42f, 10, pal);
                }
                BlockDominionSounds.play(ownerPos, BlockDominionSounds.WING_FLAP, 0.78f, 0.98f);
                BlockDominionSounds.play(ownerPos, SoundEvents.WIND_CHARGE_BURST.value(), 0.52f, 1.05f);
            }
            case BlockDominionRules.EVENT_FLIGHT_END -> {
                f.leftWingTrail.clear();
                f.rightWingTrail.clear();
                if (!f.hiddenInCutscene) {
                    BlockDominionSounds.play(ownerPos, BlockDominionSounds.UNFOLD, 0.45f, 0.82f);
                }
            }
            case BlockDominionRules.EVENT_FLIGHT_BOOST -> {
                Vec3 aim = owner != null ? owner.getViewVector(1.0f) : new Vec3(0, 0, 1);
                addWave(payload.playerId(), aim, 4.2, 12, now, pal);
                DominionParticles.spawnRingBurst(ownerPos, aim, 1.5, 16, 0.30,
                        pal.hotR, pal.hotG, pal.hotB, DominionParticles.STYLE_EMBER);
                BlockDominionSounds.play(ownerPos, BlockDominionSounds.FLIGHT_BOOST, 0.88f, 1.04f);
                if (isLocal) {
                    DominionPostFx.triggerShockwave(0.54f, 10, pal);
                }
            }
            case BlockDominionRules.EVENT_AIR_STEP -> {
                Vec3 stepPos = new Vec3(payload.eventX(), payload.eventY(), payload.eventZ());
                if (STEP_FLASHES.size() >= 18) STEP_FLASHES.remove(0);
                STEP_FLASHES.add(new StepFlash(stepPos, now, pal));
                BlockDominionSounds.play(stepPos, SoundEvents.DEEPSLATE_STEP, 0.58f, 0.96f + (float) ((now % 4) * 0.04));
                BlockDominionSounds.play(stepPos, BlockDominionSounds.STEP, 0.34f, 0.98f + (float) ((now % 4) * 0.04));
            }
            case BlockDominionRules.EVENT_WING_REBALANCE -> {
                // One wing clipped terrain & shattered: the intact wing splits half its blocks across the back to rebalance!
                int brokenSide = payload.eventBlockId() < 0 ? -1 : 1; // -1 = left shattered, +1 = right shattered
                int count = f.blocks.size();
                if (owner != null && count > 0) {
                    Vec3 yawFwd = yawForward(owner);
                    float wPitch = BlockDominionPose.bodyPitchDegrees(owner.getId(), 1.0f);
                    float wRoll = BlockDominionPose.bodyRollDegrees(owner.getId(), 1.0f);
                    float wAero = BlockDominionPose.glideWeight(owner.getId(), 1.0f);
                    Vec3 wingAnchor = owner.position().add(0, Mth.lerp(wAero, 1.25, 0.95), 0);
                    boolean boosted = f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST;
                    int spineCount = count >= 12 ? 2 : 0;
                    int transferred = 0;
                    int totalTransfer = Math.max(1, (count - spineCount) / 2);
                    for (int i = 0; i < count; i++) {
                        VisualBlock vb = f.blocks.get(i);
                        int targetSide = (i < spineCount) ? 0 : (((i - spineCount) & 1) == 0 ? -1 : 1);
                        if (targetSide == brokenSide) {
                            // Originate from the opposite (intact) wing's matching feather slot and arc smoothly across!
                            int mirrorIdx = (i - spineCount) % 2 == 0 ? Math.min(count - 1, i + 1) : Math.max(spineCount, i - 1);
                            BlockDominionBrain.WingPose intactWp = BlockDominionBrain.wingPose(
                                    mirrorIdx, Math.max(count, mirrorIdx + 1), now, yawFwd, boosted, wPitch, wRoll, wAero);
                            Vec3 srcPos = wingAnchor.add(intactWp.offset());
                            vb.pos = srcPos;
                            vb.prevPos = srcPos;
                            vb.morphOrigin = srcPos;
                            vb.morphStartTick = now;
                            vb.morphDelay = Math.min(6, (transferred * 6) / totalTransfer);
                            vb.morphDuration = 8;
                            vb.morphArcLift = 0.62;
                            vb.lockSparked = false;
                            transferred++;
                        } else {
                            vb.morphOrigin = vb.pos;
                            vb.morphStartTick = now;
                            vb.morphDelay = 0;
                            vb.morphDuration = 6;
                            vb.morphArcLift = 0.14;
                            vb.lockSparked = true;
                        }
                    }
                    // Radiant edge-outline wave sweeps outward right as the transferred wing blocks snap into balance!
                    triggerEdgeSpread(f, now + 9, Vec3.ZERO, 5.6, 16.0, 0.92f);
                    BlockDominionSounds.play(ownerPos, BlockDominionSounds.SHIELD_LOCK, 0.56f, 1.26f);
                }
            }
            case BlockDominionRules.EVENT_PILLAR_START -> {
                int maxH = Math.max(1, payload.eventBlockId());
                ClientPillar pillar = new ClientPillar(
                        payload.playerId(), payload.eventX(), payload.eventY(), payload.eventZ(), maxH, now, pal);
                if (!removedBlocks.isEmpty()) {
                    for (VisualBlock src : removedBlocks) {
                        pillar.addSegment(src.state, src.pos, now);
                    }
                } else {
                    BlockState bs = f.blocks.isEmpty()
                            ? Blocks.DEEPSLATE_BRICKS.defaultBlockState()
                            : f.blocks.get(f.blocks.size() - 1).state;
                    pillar.addSegment(bs, ownerPos, now);
                }
                ACTIVE_PILLARS.put(payload.playerId(), pillar);
                Vec3 base = new Vec3(pillar.baseX, pillar.baseY + 0.15, pillar.baseZ);
                DominionParticles.spawnRingBurst(base, new Vec3(0, 1, 0), 1.55, 22, 0.22,
                        pal.primaryR, pal.primaryG, pal.primaryB, DominionParticles.STYLE_SHARD);
                BlockDominionSounds.play(base, BlockDominionSounds.SHIELD_LOCK, 0.80f, 0.86f);
            }
            case BlockDominionRules.EVENT_PILLAR_STOP -> {
                ClientPillar pillar = ACTIVE_PILLARS.get(payload.playerId());
                if (pillar != null) {
                    for (VisualBlock src : removedBlocks) {
                        pillar.addSegment(src.state, src.pos, now);
                    }
                    pillar.rising = false;
                    pillar.height = Math.max(0.5, payload.eventY());
                    pillar.prevHeight = pillar.height;
                    pillar.stoppedAtTick = now;
                    pillar.spreadStartTick = now;
                    Vec3 top = new Vec3(pillar.baseX, pillar.baseY + pillar.height, pillar.baseZ);
                    DominionParticles.spawnRingBurst(top, new Vec3(0, 1, 0), 1.35, 18, 0.20,
                            pillar.palette.hotR, pillar.palette.hotG, pillar.palette.hotB, DominionParticles.STYLE_SHARD);
                    BlockDominionSounds.play(top, BlockDominionSounds.SHIELD_LOCK, 0.68f, 1.18f);
                }
            }
            case BlockDominionRules.EVENT_PILLAR_END -> {
                ClientPillar old = ACTIVE_PILLARS.remove(payload.playerId());
                double baseX = old != null ? old.baseX : payload.eventX();
                double baseY = old != null ? old.baseY : (payload.eventY() - 2.0);
                double baseZ = old != null ? old.baseZ : payload.eventZ();
                double h = old != null ? old.height : 2.0;
                int startIdx = Math.max(0, f.blocks.size() - toAdd.size());
                int returned = Math.max(1, f.blocks.size() - startIdx);
                for (int i = startIdx; i < f.blocks.size(); i++) {
                    VisualBlock vb = f.blocks.get(i);
                    double frac = (i - startIdx + 0.5) / (double) returned;
                    Vec3 segPos = new Vec3(baseX, baseY + frac * h, baseZ);
                    vb.pos = segPos;
                    vb.prevPos = segPos;
                    vb.pickupOrigin = segPos;
                    vb.pickupStartTick = now;
                    vb.pickupDelay = 0;
                    vb.pickupDuration = 8;
                    vb.surgeTech = false;
                }
                triggerEdgeSpread(f, now + 6, Vec3.ZERO, 5.2, 14.0, 0.82f);
            }
            default -> {
                ClientPillar pillar = ACTIVE_PILLARS.get(payload.playerId());
                if (pillar != null && pillar.rising) {
                    for (int ri = 0; ri < removedBlocks.size(); ri++) {
                        VisualBlock src = removedBlocks.get(ri);
                        pillar.addSegment(src.state, src.pos, now + ri * 0.35);
                    }
                    if (payload.eventBlockId() > 0) {
                        double serverH = Mth.clamp(payload.eventY() - pillar.baseY, 0.0, pillar.maxBlocks);
                        pillar.height = Math.max(pillar.height, serverH);
                    }
                }
                if (wasStowed && !f.stowed) {
                    f.unfoldStartTick = now;
                    addWave(payload.playerId(), new Vec3(0, 1, 0), 3.3, 14, now, pal);
                    BlockDominionSounds.play(ownerPos, BlockDominionSounds.UNFOLD, 0.7f, 1.05f);
                }
            }
        }

        if (!prevFormation.isShield() && f.formation.isShield() && !f.blocks.isEmpty()) {
            f.shieldStartTick = now;
            triggerEdgeSpread(f, now + 4, f.threatPrimary.normalize().scale(1.4), 4.6, 15.0, 0.92f);
            BlockDominionSounds.play(ownerPos, BlockDominionSounds.SHIELD_LOCK, 0.72f,
                    f.formation == BlockDominionBrain.FormationKind.SHIELD_DOME ? 0.85f : 1.08f);
        }

        if (!wasVolley && f.volleyCharging) {
            triggerEdgeSpread(f, now + 4, Vec3.ZERO, 5.2, 15.0, 0.82f);
            int pid = payload.playerId();
            BlockDominionSounds.startVolleyCharge(pid,
                    () -> {
                        if (world == null) return null;
                        Entity e = world.getEntity(pid);
                        return e == null ? null : e.position().add(0, 1.3, 0);
                    },
                    () -> {
                        ClientFormation cf = FORMATIONS.get(pid);
                        return cf != null && cf.volleyCharging && !cf.hiddenInCutscene;
                    });
        } else if (wasVolley && !f.volleyCharging) {
            BlockDominionSounds.stopVolleyCharge(payload.playerId());
        }

        updateAmbientLoop(payload.playerId(), mode, f);
    }

    private static void addWave(int playerId, Vec3 axis, double maxRadius, int duration, long now, BlockDominionPalette pal) {
        if (WAVES.size() >= 16) WAVES.remove(0);
        WAVES.add(new WaveBurst(playerId, axis, maxRadius, duration, now, pal));
    }

    /** Queues the crisp bright radial ground shockwave flash beneath the server-side real-terrain aftershock wave. */
    private static void spawnSeismicUpheaval(Vec3 center, long now, BlockDominionPalette pal, boolean meteor, int tier) {
        if (world == null) return;
        double maxR = meteor ? (6.4 + tier * 2.2) : 8.4;
        if (LANDING_FLASHES.size() >= 8) LANDING_FLASHES.remove(0);
        LANDING_FLASHES.add(new LandingFlash(center, maxR * 1.15, now, pal, meteor, tier));
    }

    private static void updateAmbientLoop(int pid, BlockDominionRules.Mode mode, ClientFormation f) {
        // Only play clean vanilla Elytra flight wind while airborne (ZERO constant humming drone while orbiting!)
        if (mode == BlockDominionRules.Mode.MANUAL && f.flying && !f.blocks.isEmpty()) {
            BlockDominionSounds.ensureLoop(pid, BlockDominionSounds.FLIGHT_LOOP,
                    () -> {
                        if (world == null) return null;
                        Entity e = world.getEntity(pid);
                        return e == null ? null : e.position().add(0, 1.25, 0);
                    },
                    () -> {
                        ClientFormation cf = FORMATIONS.get(pid);
                        return cf != null && cf.mode == BlockDominionRules.Mode.MANUAL && cf.flying && !cf.hiddenInCutscene;
                    },
                    () -> {
                        ClientFormation cf = FORMATIONS.get(pid);
                        if (cf == null || !cf.flying || cf.hiddenInCutscene) return 0.0;
                        Entity e = world == null ? null : world.getEntity(pid);
                        double spd = e == null ? 0.0 : e.getDeltaMovement().length();
                        return Mth.clamp(spd * 0.44 + (cf.boosting ? 0.20 : 0.0), 0.04, 0.90);
                    },
                    () -> {
                        ClientFormation cf = FORMATIONS.get(pid);
                        if (cf == null) return 1.0;
                        Entity e = world == null ? null : world.getEntity(pid);
                        double spd = e == null ? 0.0 : e.getDeltaMovement().length();
                        return Mth.clamp(0.84 + spd * 0.24 + (cf.boosting ? 0.14 : 0.0), 0.82, 1.38);
                    });
        } else {
            BlockDominionSounds.stopLoop(pid);
        }
    }

    /** Gimbal-lock-free horizontal facing vector matching the entity's rendered 3D torso yaw (yBodyRot for LivingEntity). */
    private static Vec3 yawForward(Entity owner) {
        float yaw = owner instanceof net.minecraft.world.entity.LivingEntity living ? living.yBodyRot : owner.getYRot();
        float yawRad = (float) Math.toRadians(yaw);
        return new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
    }

    /** Sub-frame interpolated horizontal torso facing vector so wings stay locked frame-for-frame to the player's back! */
    private static Vec3 liveBodyYawForward(Entity owner, float tickDelta) {
        float yaw = owner instanceof net.minecraft.world.entity.LivingEntity living
                ? Mth.rotLerp(tickDelta, living.yBodyRotO, living.yBodyRot)
                : Mth.rotLerp(tickDelta, owner.yRotO, owner.getYRot());
        float yawRad = (float) Math.toRadians(yaw);
        return new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
    }

    private static void reassignNearestSlots(ClientFormation f, Entity owner, long now) {
        int n = f.blocks.size();
        Vec3 chest = owner.position().add(0, 1.25, 0);
        Vec3 look = owner.getViewVector(1.0f);
        Vec3 yawFwd = yawForward(owner);
        float unfold = Mth.clamp((now - f.unfoldStartTick) / (float) BlockDominionRules.UNFOLD_TICKS, 0f, 1f);
        float volley = Mth.clamp(f.volleyTicks / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0f, 1f);

        float wingPitchDeg = f.formation.isWings() ? BlockDominionPose.bodyPitchDegrees(owner.getId(), 1.0f) : 0f;
        float wingRollDeg = f.formation.isWings() ? BlockDominionPose.bodyRollDegrees(owner.getId(), 1.0f) : 0f;
        float wingAeroFrac = f.formation.isWings() ? BlockDominionPose.glideWeight(owner.getId(), 1.0f) : 0f;
        Vec3 wingAnchor = owner.position().add(0, Mth.lerp(wingAeroFrac, 1.25, 0.95), 0);

        List<Vec3> current = new ArrayList<>(n);
        List<Vec3> targets = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            current.add(f.blocks.get(i).pos);
            if (f.formation == BlockDominionBrain.FormationKind.METEOR_DIVE) {
                targets.add(wingAnchor.add(BlockDominionBrain.meteorDivePose(
                        i, n, now, yawFwd, wingPitchDeg, wingRollDeg).offset()));
            } else if (useActiveHoverBeats(f)) {
                targets.add(wingAnchor.add(BlockDominionBrain.activeHoverWingPose(
                        i, n, now, yawFwd, wingPitchDeg, wingRollDeg).offset()));
            } else if (f.formation.isWings() && !useSovereignPerch(f)) {
                targets.add(wingAnchor.add(BlockDominionBrain.wingPose(
                        i, n, now, yawFwd, f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST,
                        wingPitchDeg, wingRollDeg, wingAeroFrac).offset()));
            } else {
                targets.add(chest.add(BlockDominionBrain.slotOffset(
                        f.formation, i, n, now, look, f.threatPrimary, f.threatSecondary, unfold, volley)));
            }
        }
        int[] perm = BlockDominionBrain.assignNearestSlots(current, targets);
        List<VisualBlock> reordered = new ArrayList<>(n);
        for (int slot = 0; slot < n; slot++) {
            int src = perm[slot];
            reordered.add(src >= 0 && src < n ? f.blocks.get(src) : f.blocks.get(slot));
        }
        f.blocks.clear();
        f.blocks.addAll(reordered);
    }

    /**
     * Triggers a tactile telekinetic push-out & interlocking wave whenever blocks re-assemble into
     * Wings, Shields, Railgun Ring, Volley Fan, or Stepping Stones.
     */
    private static void triggerFormationAssemblyWave(ClientFormation f, BlockDominionBrain.FormationKind prev, long now) {
        boolean perchShift = GodWandConfig.CLIENT.dominionWingPerch
                && ((prev == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH)
                != (f.formation == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH));
        if (prev.isWings() && f.formation.isWings() && !perchShift) return; // Keep Hover <-> Boost <-> Meteor seamless!
        if (prev.isStepping() && f.formation.isStepping()) return;
        int n = f.blocks.size();
        for (int i = 0; i < n; i++) {
            VisualBlock vb = f.blocks.get(i);
            vb.morphOrigin = vb.pos;
            vb.morphStartTick = now;
            vb.lockSparked = false;
            if (prev.isWings() && f.formation.isWings() && perchShift) {
                // Smooth glide when furling/unfurling between Hover and Sovereign Perch (zero 1-frame snap!)
                vb.morphDelay = 0;
                vb.morphDuration = 9;
                vb.morphArcLift = 0.14;
                vb.lockSparked = true;
            } else if (f.formation.isWings()) {
                // Inner spine -> shoulder -> outer wingtip mechanical suit-up cascade
                vb.morphDelay = Math.min(10, (i * 11) / Math.max(1, n));
                vb.morphDuration = 7;
                vb.morphArcLift = 0.64;
            } else if (f.formation.isVolley()) {
                vb.morphDelay = Math.min(6, (i * 7) / Math.max(1, n));
                vb.morphDuration = 7;
                vb.morphArcLift = 0.72;
            } else if (f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING) {
                vb.morphDelay = i < 5 ? (i / 2) : 2;
                vb.morphDuration = 6;
                vb.morphArcLift = 0.36;
            } else if (f.formation.isShield()) {
                vb.morphDelay = i % 2;
                vb.morphDuration = 5;
                vb.morphArcLift = 0.24;
            } else if (f.formation.isStepping()) {
                vb.morphDelay = i < 7 ? (i / 2) : 1;
                vb.morphDuration = 6;
                vb.morphArcLift = 0.30;
            } else {
                vb.morphDelay = Math.min(4, (i * 5) / Math.max(1, n));
                vb.morphDuration = 7;
                vb.morphArcLift = 0.34;
            }
        }
    }

    /** Samples the exact water/lava top surface beneath the entity so Liquid Stride slabs sit dead-flush under boots. */
    private static double sampleLiquidSurface(Entity owner) {
        if (world == null || owner == null) return Double.NaN;
        BlockPos feet = owner.blockPosition();
        for (BlockPos p : new BlockPos[]{feet, feet.below()}) {
            if (!world.getFluidState(p).isEmpty() && world.getFluidState(p.above()).isEmpty()) {
                double surf = p.getY() + 0.96;
                if (owner.getY() <= surf + 0.65 && owner.getY() >= p.getY() - 0.25) {
                    return surf;
                }
            }
        }
        return Double.NaN;
    }

    public static void tick(Minecraft client) {
        if (client == null || client.level == null) {
            reset();
            return;
        }
        if (client.level != world) {
            reset();
            world = client.level;
        }
        if (client.isPaused()) return;
        long now = world.getGameTime();
        if (impactFrameTicks > 0) impactFrameTicks--;
        DominionPostFx.tick();
        DominionParticles.tick();
        updateLocalCinematicCameraAndPostFx(client);

        FORMATIONS.entrySet().removeIf(entry -> {
            boolean stale = now - entry.getValue().lastUpdateTick > 100;
            if (stale) {
                BlockDominionSounds.stopLoop(entry.getKey());
                BlockDominionSounds.stopVolleyCharge(entry.getKey());
            }
            return stale;
        });
        PARRIES.removeIf(p -> now - p.startTick > 14);
        WAVES.removeIf(w -> now - w.startTick > w.duration);
        STEP_FLASHES.removeIf(s -> now - s.startTick > 16);
        MUZZLE_TRACERS.removeIf(m -> now - m.startTick > 7);
        METEOR_BLASTS.removeIf(b -> now - b.startTick > 38);
        LANDING_FLASHES.removeIf(lf -> now - lf.startTick > (lf.meteor ? 18 : 14));
        ACTIVE_CAGES.entrySet().removeIf(e -> now - e.getValue().startTick > BlockDominionRules.CAGE_DURATION_TICKS + 6);
        ACTIVE_PILLARS.entrySet().removeIf(e -> {
            ClientPillar p = e.getValue();
            p.prevHeight = p.height;
            if (p.rising) {
                p.height = Math.min(p.maxBlocks, p.height + BlockDominionRules.PILLAR_RISE_SPEED);
                return now - p.startTick > 140;
            }
            return world.getEntity(e.getKey()) == null || !FORMATIONS.containsKey(e.getKey());
        });
        IMPALED_MONUMENTS.removeIf(m -> now - m.startTick > BlockDominionRules.CAGE_MONUMENT_TICKS);
        if (now % 3 == 0 && !IMPALED_MONUMENTS.isEmpty()) {
            for (ImpaledMonument mon : IMPALED_MONUMENTS) {
                DominionParticles.spawnSmoke(
                        mon.pinPos.add((Math.random() - 0.5) * 0.85, 0.25 + Math.random() * 0.4, (Math.random() - 0.5) * 0.85),
                        new Vec3(0, 0.045, 0), 0.52f, 22,
                        mon.palette.darkR, mon.palette.darkG, mon.palette.darkB, 115);
                DominionParticles.spawn(
                        mon.pinPos.add((Math.random() - 0.5) * 0.9, 0.15, (Math.random() - 0.5) * 0.9),
                        new Vec3((Math.random() - 0.5) * 0.03, 0.065, (Math.random() - 0.5) * 0.03),
                        0.16f, 18, 0.92, 0.0,
                        mon.palette.primaryR, mon.palette.primaryG, mon.palette.primaryB, DominionParticles.STYLE_EMBER);
            }
        }

        for (var entry : FORMATIONS.entrySet()) {
            Entity owner = world.getEntity(entry.getKey());
            if (owner == null) continue;
            ClientFormation f = entry.getValue();
            f.stepPalette();
            if (f.volleyCharging) f.volleyTicks++;
            Vec3 chest = owner.position().add(0, 1.25, 0);
            Vec3 ownerDelta = (f.lastOwnerChest != null && f.lastOwnerChest.distanceToSqr(chest) < 25.0 * 25.0)
                    ? chest.subtract(f.lastOwnerChest) : Vec3.ZERO;
            f.lastOwnerChest = chest;
            Vec3 look = owner.getViewVector(1.0f);
            float unfoldProgress = Mth.clamp((now - f.unfoldStartTick) / (float) BlockDominionRules.UNFOLD_TICKS, 0f, 1f);
            float volleyProgress = Mth.clamp(f.volleyTicks / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0f, 1f);

            // Clean architectural stepping stones for Air-Step Stairs AND Liquid Bridge:
            // - Liquid Stride: snaps cleanly to the 1x1 Minecraft block grid (crisp floating walkway over water/lava!)
            // - Air-Stairs: evenly spaced half-slab treads (>= 0.94m apart) with zero awkward overlap or pancake distortion!
            if (f.formation.isStepping()) {
                Vec3 feet = owner.position();
                Vec3 yawFwdStep = yawForward(owner);
                Vec3 moveVec = new Vec3(ownerDelta.x, 0.0, ownerDelta.z);
                if (moveVec.lengthSqr() < 0.0004) {
                    Vec3 dm = owner.getDeltaMovement();
                    moveVec = new Vec3(dm.x, 0.0, dm.z);
                }
                Vec3 moveDir = moveVec.lengthSqr() > 0.0004 ? moveVec.normalize() : yawFwdStep;
                boolean liquid = f.formation == BlockDominionBrain.FormationKind.LIQUID_STRIDE;
                double liquidSurf = liquid ? sampleLiquidSurface(owner) : Double.NaN;
                double soleY = liquid
                        ? ((Double.isNaN(liquidSurf) ? feet.y : Math.min(feet.y, liquidSurf)) - 0.21)
                        : (feet.y - 0.18);
                Vec3 underFoot = liquid
                        ? new Vec3(Mth.floor(feet.x) + 0.5, soleY, Mth.floor(feet.z) + 0.5)
                        : new Vec3(feet.x, soleY, feet.z);
                double nextStepY = liquid ? soleY : (soleY + (f.stairAscending ? 0.34 : -0.28));
                Vec3 aheadPreview;
                if (liquid) {
                    int ax = Mth.floor(feet.x + moveDir.x * 1.0);
                    int az = Mth.floor(feet.z + moveDir.z * 1.0);
                    if (ax == Mth.floor(feet.x) && az == Mth.floor(feet.z)) {
                        ax += Math.abs(moveDir.x) >= Math.abs(moveDir.z) ? (moveDir.x >= 0 ? 1 : -1) : 0;
                        az += Math.abs(moveDir.z) > Math.abs(moveDir.x) ? (moveDir.z >= 0 ? 1 : -1) : 0;
                    }
                    aheadPreview = new Vec3(ax + 0.5, soleY, az + 0.5);
                } else {
                    aheadPreview = new Vec3(feet.x + moveDir.x * 0.96, nextStepY, feet.z + moveDir.z * 0.96);
                }

                f.stepSlots[0] = underFoot;
                f.stepSlots[1] = aheadPreview;
                if (f.stepCount < 2 || f.lastStepAnchor == null) {
                    double backY = liquid ? soleY : (soleY + (f.stairAscending ? -0.34 : 0.28));
                    f.stepSlots[2] = liquid
                            ? new Vec3(Mth.floor(feet.x - moveDir.x * 1.0) + 0.5, soleY, Mth.floor(feet.z - moveDir.z * 1.0) + 0.5)
                            : new Vec3(feet.x - moveDir.x * 0.94, backY, feet.z - moveDir.z * 0.94);
                    f.stepCount = 3;
                    f.stepCursor = 3;
                    f.lastStepAnchor = underFoot;
                } else {
                    double dx = underFoot.x - f.lastStepAnchor.x, dz = underFoot.z - f.lastStepAnchor.z;
                    double horizDist = Math.sqrt(dx * dx + dz * dz);
                    double dy = Math.abs(underFoot.y - f.lastStepAnchor.y);
                    boolean advance = liquid ? (horizDist >= 0.95) : (horizDist >= 0.92 || dy >= 0.34);
                    if (advance) {
                        int slotIdx = f.stepCursor;
                        f.stepSlots[slotIdx] = f.lastStepAnchor;
                        f.stepCursor = 2 + ((slotIdx - 2 + 1) % 5);
                        if (f.stepCount < 7) f.stepCount++;
                        f.lastStepAnchor = underFoot;
                        if (slotIdx < f.blocks.size()) {
                            VisualBlock rec = f.blocks.get(slotIdx);
                            rec.morphOrigin = rec.pos;
                            rec.morphStartTick = now;
                            rec.morphDelay = 0;
                            rec.morphDuration = 4;
                            rec.morphArcLift = 0.16;
                        }
                    }
                }
            } else {
                f.stepCount = 0;
                f.stepCursor = 2;
                f.lastStepAnchor = null;
            }

            // Tick character pose FIRST so wing pitch, bank roll & aerodynamic glide weight stay locked to the body!
            if (owner instanceof net.minecraft.world.entity.LivingEntity living) {
                BlockDominionPose.tickEntity(living, f.flying, f.glideMode, f.boosting, f.volleyCharging,
                        f.meteorDiving || f.formation.isMeteorDive(), now);
            }
            f.prevMeteorFold = f.meteorFold;
            float targetFold = f.formation.isMeteorDive()
                    ? (f.meteorTier >= 3 ? 1.0f : (f.meteorTier == 2 ? 0.66f : 0.34f))
                    : 0.0f;
            f.meteorFold = Mth.lerp(0.20f, f.meteorFold, targetFold);

            Vec3 yawFwd = yawForward(owner);
            boolean perch = useSovereignPerch(f);
            boolean activeBeats = useActiveHoverBeats(f);
            float perchScale = 1.0f - BlockDominionPose.perchWeight(owner.getId(), 1.0f);
            float wingPitchDeg = BlockDominionPose.bodyPitchDegrees(owner.getId(), 1.0f) * perchScale;
            float wingRollDeg = BlockDominionPose.bodyRollDegrees(owner.getId(), 1.0f) * perchScale;
            float wingAeroFrac = activeBeats ? 0f : BlockDominionPose.glideWeight(owner.getId(), 1.0f) * perchScale;
            Vec3 wingAnchor = owner.position().add(0, Mth.lerp(wingAeroFrac, 1.25, 0.95), 0);

            int count = f.blocks.size();
            for (int i = 0; i < count; i++) {
                VisualBlock vb = f.blocks.get(i);
                vb.prevPos = vb.pos;
                vb.prevScale = vb.scale;
                vb.prevRot.set(vb.rot);

                Vec3 target;
                Vec3 targetScale;
                BlockDominionBrain.WingPose cachedWingPose = null;
                boolean isAnchoredStep = f.formation.isStepping() && i < f.stepCount && f.stepSlots[i] != null;
                boolean isLiveFootStep = f.formation.isStepping() && i == 0 && f.stepSlots[0] != null;
                boolean isAheadStep = f.formation.isStepping() && i == 1 && f.stepSlots[1] != null;
                if (isAnchoredStep) {
                    target = f.stepSlots[i];
                    targetScale = f.formation == BlockDominionBrain.FormationKind.LIQUID_STRIDE
                            ? new Vec3(0.96, 0.42, 0.96)
                            : new Vec3(0.90, 0.36, 0.90);
                } else if (f.hiddenInCutscene && f.formation.isWings()) {
                    cachedWingPose = BlockDominionBrain.wingPose(i, count, now, yawFwd, false, 0f, 0f, 0f);
                    target = chest.add(cachedWingPose.offset());
                    targetScale = cachedWingPose.scale();
                } else if (perch) {
                    cachedWingPose = BlockDominionBrain.sovereignPerchPose(i, count, now, yawFwd);
                    target = chest.add(cachedWingPose.offset());
                    targetScale = cachedWingPose.scale();
                } else if (activeBeats) {
                    cachedWingPose = BlockDominionBrain.activeHoverWingPose(i, count, now, yawFwd, wingPitchDeg, wingRollDeg);
                    target = wingAnchor.add(cachedWingPose.offset());
                    targetScale = cachedWingPose.scale();
                } else if (f.formation.isMeteorDive()) {
                    cachedWingPose = BlockDominionBrain.meteorDivePose(
                            i, count, now, yawFwd, wingPitchDeg, wingRollDeg, f.meteorFold);
                    target = wingAnchor.add(cachedWingPose.offset());
                    targetScale = cachedWingPose.scale();
                } else if (f.formation.isWings()) {
                    cachedWingPose = BlockDominionBrain.wingPose(
                            i, count, now, yawFwd, f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST,
                            wingPitchDeg, wingRollDeg, wingAeroFrac);
                    target = wingAnchor.add(cachedWingPose.offset());
                    targetScale = cachedWingPose.scale();
                } else {
                    Vec3 offset = BlockDominionBrain.slotOffset(
                            f.formation, i, count, now, look, f.threatPrimary, f.threatSecondary, unfoldProgress, volleyProgress);
                    target = chest.add(offset);
                    targetScale = targetBlockScaleVec(f, i, unfoldProgress, volleyProgress);
                }

                long pickupAge = now - vb.pickupStartTick;
                long morphAge = now - vb.morphStartTick;
                boolean surgeQueued = false;
                boolean surgeStage1 = false;
                boolean surgeStage2 = false;
                if (vb.pickupOrigin != null && pickupAge >= 0 && pickupAge < vb.pickupDelay + vb.pickupDuration) {
                    if (vb.surgeTech) {
                        long localAge = pickupAge - vb.pickupDelay;
                        if (localAge < 0) {
                            // Queued in ground: stays hidden until its sequential launch tick
                            surgeQueued = true;
                            vb.pos = vb.pickupOrigin;
                            vb.prevPos = vb.pickupOrigin;
                            vb.vel = Vec3.ZERO;
                            vb.scale = Vec3.ZERO;
                            vb.prevScale = Vec3.ZERO;
                        } else {
                            Vec3 radialOut = target.subtract(chest);
                            Vec3 outDir = radialOut.lengthSqr() > 0.04 ? radialOut.normalize() : new Vec3(0, 1, 0);
                            Vec3 stagePos = target.add(outDir.scale(1.18)).add(0.0, 0.36, 0.0);
                            int stage1Ticks = Math.max(1, vb.pickupDuration - 4);
                            if (localAge == 0) {
                                // Crisp emergence flash from ground
                                vb.pos = vb.pickupOrigin;
                                vb.prevPos = vb.pickupOrigin;
                                vb.scale = targetScale.scale(0.45);
                                vb.prevScale = Vec3.ZERO;
                                DominionParticles.spawn(vb.pickupOrigin.add(0, 0.25, 0),
                                        new Vec3(0, 0.14, 0), 0.16f, 8, 0.85, 0.0,
                                        f.pr(), f.pg(), f.pb(), DominionParticles.STYLE_SHARD);
                                if (i % 3 == 0) {
                                    float frac = count <= 1 ? 0.0f : (float) i / (count - 1);
                                    BlockDominionSounds.play(vb.pickupOrigin, SoundEvents.STONE_BUTTON_CLICK_ON,
                                            0.18f, 0.92f + frac * 0.55f);
                                }
                            }
                            if (localAge < stage1Ticks) {
                                // Stage 1: vertical launch & rapid alignment hover outside target slot
                                surgeStage1 = true;
                                double u = (localAge + 1.0) / stage1Ticks;
                                double ease = 1.0 - (1.0 - u) * (1.0 - u) * (1.0 - u);
                                Vec3 mid = vb.pickupOrigin.lerp(stagePos, 0.5).add(outDir.scale(0.65)).add(0.0, 1.15, 0.0);
                                Vec3 a = vb.pickupOrigin.lerp(mid, ease);
                                Vec3 b = mid.lerp(stagePos, ease);
                                Vec3 nextPos = a.lerp(b, ease);
                                vb.vel = nextPos.subtract(vb.pos);
                                vb.pos = nextPos;
                            } else {
                                // Stage 2: high-speed magnetic snap-lock straight into the exact slot!
                                surgeStage2 = true;
                                int stage2Ticks = Math.max(1, vb.pickupDuration - stage1Ticks);
                                double v = Mth.clamp((localAge - stage1Ticks + 1.0) / stage2Ticks, 0.0, 1.0);
                                double snap = Math.pow(v, 1.65);
                                Vec3 nextPos = stagePos.lerp(target, snap);
                                vb.vel = nextPos.subtract(vb.pos);
                                vb.pos = nextPos;
                                if (localAge == vb.pickupDuration - 1 && !vb.lockSparked) {
                                    vb.lockSparked = true;
                                    vb.scale = targetScale.scale(1.18);
                                    for (int sp = 0; sp < 3; sp++) {
                                        double sa = (Math.PI * 2.0 * sp) / 3.0 + i * 0.7;
                                        Vec3 spVel = outDir.scale(0.08).add(Math.cos(sa) * 0.07, 0.05, Math.sin(sa) * 0.07);
                                        DominionParticles.spawn(target, spVel, 0.14f, 8, 0.84, 0.0,
                                                f.hr(), f.hg(), f.hb(), DominionParticles.STYLE_STAR);
                                    }
                                    float frac = count <= 1 ? 1.0f : (float) i / (count - 1);
                                    if (i % 2 == 0 || i == count - 1) {
                                        BlockDominionSounds.play(target, SoundEvents.IRON_TRAPDOOR_CLOSE,
                                                0.20f, 1.15f + frac * 0.65f);
                                    }
                                    if (i == count - 1) {
                                        BlockDominionSounds.play(chest, BlockDominionSounds.SHIELD_LOCK, 0.42f, 1.38f);
                                        DominionParticles.spawnRingBurst(chest, new Vec3(0, 1, 0), 1.65, 18, 0.20,
                                                f.hr(), f.hg(), f.hb(), DominionParticles.STYLE_STAR);
                                        if (f.formation.isWings() && count >= BlockDominionRules.DEFAULT_CAPACITY && f.fullWingArmed) {
                                            triggerFullWingLockFlash(client, f, owner, chest, now);
                                        }
                                    }
                                }
                            }
                        }
                    } else if (pickupAge < 2) {
                        double j = (pickupAge == 0 ? 0.05 : -0.05);
                        vb.pos = vb.pickupOrigin.add(j, 0.06 * pickupAge, -j);
                        vb.vel = Vec3.ZERO;
                    } else {
                        double t = (pickupAge - 2) / 9.0;
                        double ease = 1.0 - (1.0 - t) * (1.0 - t);
                        Vec3 mid = vb.pickupOrigin.lerp(target, 0.5).add(0, 1.45, 0);
                        Vec3 a = vb.pickupOrigin.lerp(mid, ease);
                        Vec3 b = mid.lerp(target, ease);
                        Vec3 nextPos = a.lerp(b, ease);
                        vb.vel = nextPos.subtract(vb.pos);
                        vb.pos = nextPos;
                    }
                } else if (vb.morphOrigin != null && !isLiveFootStep
                        && morphAge >= 0 && morphAge < vb.morphDelay + vb.morphDuration) {
                    vb.pickupOrigin = null;
                    vb.surgeTech = false;
                    vb.morphOrigin = vb.morphOrigin.add(ownerDelta);
                    if (morphAge < vb.morphDelay) {
                        vb.pos = vb.pos.add(ownerDelta);
                    } else {
                        long localMorph = morphAge - vb.morphDelay;
                        double u = Mth.clamp((localMorph + 1.0) / Math.max(1.0, vb.morphDuration), 0.0, 1.0);
                        boolean techSnap = f.formation.isWings() || f.formation.isVolley();
                        double ease = techSnap
                                ? (u < 0.65 ? (1.0 - Math.pow(1.0 - u / 0.65, 2.2)) * 0.72 : 0.72 + Math.pow((u - 0.65) / 0.35, 1.5) * 0.28)
                                : (1.0 - (1.0 - u) * (1.0 - u) * (1.0 - u));
                        Vec3 startPos = vb.morphOrigin;
                        Vec3 radial = startPos.subtract(chest);
                        Vec3 pushDir = radial.lengthSqr() > 0.04 ? radial.normalize() : new Vec3(0, 1, 0);
                        Vec3 mid = startPos.lerp(target, 0.48).add(pushDir.scale(vb.morphArcLift)).add(0, vb.morphArcLift * 0.28, 0);
                        Vec3 headPos = chest.add(0, 0.37, 0);
                        Vec3 fromHead = mid.subtract(headPos);
                        double headDistSq = fromHead.lengthSqr();
                        if (headDistSq < 1.30 * 1.30) {
                            Vec3 out = headDistSq > 1e-4 ? fromHead.normalize() : pushDir;
                            mid = headPos.add(out.scale(1.30));
                        }
                        Vec3 a = startPos.lerp(mid, ease);
                        Vec3 b = mid.lerp(target, ease);
                        Vec3 nextPos = a.lerp(b, ease);
                        vb.vel = nextPos.subtract(vb.pos);
                        vb.pos = nextPos;
                        if (techSnap && localMorph == vb.morphDuration - 1 && !vb.lockSparked) {
                            vb.lockSparked = true;
                            vb.scale = targetScale.scale(1.14);
                            DominionParticles.spawn(target, pushDir.scale(0.08), 0.13f, 7, 0.84, 0.0,
                                    f.hr(), f.hg(), f.hb(), DominionParticles.STYLE_STAR);
                            if (i % 3 == 0 || i == count - 1) {
                                float frac = count <= 1 ? 1.0f : (float) i / (count - 1);
                                BlockDominionSounds.play(target, SoundEvents.IRON_TRAPDOOR_CLOSE,
                                        0.16f, 1.22f + frac * 0.58f);
                            }
                            if (i == count - 1 && f.formation.isWings() && count >= BlockDominionRules.DEFAULT_CAPACITY && f.fullWingArmed) {
                                triggerFullWingLockFlash(client, f, owner, chest, now);
                            }
                        }
                    }
                } else {
                    vb.pickupOrigin = null;
                    vb.surgeTech = false;
                    vb.morphOrigin = null;
                    if (isLiveFootStep || f.formation.isWings()) {
                        // Lock wings directly to target so leaving flight launches cleanly from the exact live wing position!
                        vb.vel = target.subtract(vb.pos);
                        vb.pos = target;
                    } else if (vb.pos.distanceToSqr(target) > 48.0 * 48.0) {
                        vb.pos = target;
                        vb.prevPos = target;
                        vb.vel = Vec3.ZERO;
                    } else {
                        // Critically-damped smooth exponential follow (silky glide, ZERO bouncy spring overshoot!)
                        double carry = isAheadStep ? 0.90
                                : isAnchoredStep ? 0.0
                                : f.formation.isShield() ? (f.flying ? 1.0 : 0.94)
                                : f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING ? 0.90 : 0.76;
                        vb.pos = vb.pos.add(ownerDelta.scale(carry));

                        double follow = isAheadStep ? 0.68
                                : isAnchoredStep ? 0.48
                                : f.formation.isShield() ? (f.flying ? 0.54 : 0.44)
                                : f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING ? 0.46
                                : f.volleyCharging ? 0.30
                                : f.stowed ? 0.34 : 0.24;
                        Vec3 desiredVel = target.subtract(vb.pos).scale(follow);
                        vb.vel = vb.vel.lerp(desiredVel, 0.62);
                        vb.pos = vb.pos.add(vb.vel);
                    }
                }
                if (!surgeQueued) {
                    vb.scale = vb.scale.lerp(targetScale, f.formation.isWings() ? 0.36 : 0.26);
                }
                vb.spinPhase += f.stowed ? 0.06f : (f.volleyCharging ? 0.11f : 0.036f);

                // Smooth quaternion slerp for every block so formation changes never snap rotation in 1 frame!
                Quaternionf targetRot = cachedWingPose != null
                        ? new Quaternionf().setFromNormalized(new Matrix3f(
                                (float) cachedWingPose.axisX().x, (float) cachedWingPose.axisX().y, (float) cachedWingPose.axisX().z,
                                (float) cachedWingPose.axisY().x, (float) cachedWingPose.axisY().y, (float) cachedWingPose.axisY().z,
                                (float) cachedWingPose.axisZ().x, (float) cachedWingPose.axisZ().y, (float) cachedWingPose.axisZ().z))
                        : computeTargetOrientation(f, i, count, vb.pos, chest, look, yawFwd, now,
                                vb.spinPhase, wingPitchDeg, wingRollDeg, wingAeroFrac);
                if (!vb.rotInit) {
                    vb.rot.set(targetRot);
                    vb.prevRot.set(targetRot);
                    vb.rotInit = true;
                } else if (surgeStage1) {
                    // Rapid mechanical armor-plate tumble while flying to staging point
                    vb.rot.rotateY(0.46f).rotateX(0.28f);
                } else if (surgeStage2) {
                    // Crisp magnetic rotation snap into exact target orientation
                    vb.rot.slerp(targetRot, 0.62f);
                } else if (f.formation.isWings() && vb.morphOrigin == null && vb.pickupOrigin == null) {
                    vb.rot.set(targetRot);
                } else {
                    float rotRate = f.formation.isWings() || f.formation.isShield() ? 0.36f : 0.24f;
                    vb.rot.slerp(targetRot, rotRate);
                }
            }

            if (!f.formation.isWings() || count < BlockDominionRules.DEFAULT_CAPACITY) {
                f.fullWingArmed = true;
            } else if (f.fullWingArmed) {
                boolean anyAssembling = false;
                for (int i = 0; i < count; i++) {
                    VisualBlock vb = f.blocks.get(i);
                    if (vb.pickupOrigin != null || vb.morphOrigin != null) {
                        anyAssembling = true;
                        break;
                    }
                }
                if (!anyAssembling) {
                    triggerFullWingLockFlash(client, f, owner, chest, now);
                }
            }

            emitTickParticles(f, owner, wingAnchor, yawFwd, now, wingPitchDeg, wingRollDeg, wingAeroFrac);
        }
        BlockDominionPose.prune(now);
    }

    /** Fires the iconic radiant edge-outline spread wave when a full 48+ block Block Wings set snaps completely into place! */
    private static void triggerFullWingLockFlash(Minecraft client, ClientFormation f, Entity owner, Vec3 chest, long now) {
        f.fullWingArmed = false;
        triggerEdgeSpread(f, now, Vec3.ZERO, 5.8, 18.0, 1.12f);
        int n = f.blocks.size();
        for (int i = 0; i < n; i++) {
            VisualBlock vb = f.blocks.get(i);
            vb.scale = vb.scale.scale(1.12);
            if (i % 2 == 0) {
                Vec3 out = vb.pos.subtract(chest);
                Vec3 dir = out.lengthSqr() > 1e-4 ? out.normalize() : new Vec3(0, 1, 0);
                DominionParticles.spawn(vb.pos, dir.scale(0.11).add(0, 0.04, 0), 0.19f, 12, 0.86, 0.0,
                        255, 246, 212, DominionParticles.STYLE_STAR);
            }
        }
        DominionParticles.spawnRingBurst(chest, new Vec3(0, 1, 0), 2.35, 26, 0.26,
                f.hr(), f.hg(), f.hb(), DominionParticles.STYLE_STAR);
        BlockDominionSounds.play(chest, BlockDominionSounds.SHIELD_LOCK, 0.58f, 1.48f);
        BlockDominionSounds.play(chest, SoundEvents.AMETHYST_BLOCK_CHIME, 0.72f, 1.24f);
        if (client != null && client.player != null && owner.getId() == client.player.getId()) {
            DominionPostFx.triggerShockwave(0.30f, 10, f.palette);
        }
    }

    /** Drives smooth aerodynamic camera roll (Glide/Hover banking), dynamic speed/charge FOV, and DominionPostFx uniforms. */
    private static void updateLocalCinematicCameraAndPostFx(Minecraft client) {
        prevCamRollDeg = camRollDeg;
        prevCamFovMul = camFovMul;

        ClientFormation local = localFormation();
        var player = client.player;
        if (local == null || player == null || local.mode == BlockDominionRules.Mode.OFF || local.hiddenInCutscene) {
            camRollDeg = Mth.lerp(0.24f, camRollDeg, 0f);
            camFovMul = Mth.lerp(0.22f, camFovMul, 1.0f);
            lastPlayerYaw = player != null ? player.getYRot() : Float.NaN;
            DominionPostFx.setAmbientState(0f, 0f, null);
            return;
        }

        double speed = player.getDeltaMovement().length();
        float targetRoll = 0f;
        float targetFov = 1.0f;
        float targetBlur = 0f;
        // Performance: 0% PostChain overhead when standing/walking normally; only activate for cinematic bursts/flight!
        float targetBloom = 0.0f;

        if (local.flying) {
            float yaw = player.getYRot();
            float yawDelta = Float.isNaN(lastPlayerYaw) ? 0f : Mth.wrapDegrees(yaw - lastPlayerYaw);
            lastPlayerYaw = yaw;
            int strafe = (client.options.keyRight.isDown() ? 1 : 0) - (client.options.keyLeft.isDown() ? 1 : 0);
            float bankGain = local.glideMode ? 1.0f : 0.65f;
            float speedScale = Mth.clamp((float) (speed / 0.85), 0.35f, 1.25f);
            targetRoll = Mth.clamp((strafe * 4.2f + yawDelta * 0.42f) * bankGain * speedScale, -6.5f, 6.5f);

            float speedFrac = Mth.clamp((float) ((speed - 0.65) / 1.55), 0f, 1f);
            boolean meteor = local.meteorDiving || local.formation.isMeteorDive();
            int mTier = meteor ? Math.max(1, local.meteorTier) : 0;
            // Comfortable cinema FOV (never fisheye-stretched!) and refined radial blur that keeps terrain crisp
            targetBlur = meteor ? (0.20f + mTier * 0.10f)
                    : (local.boosting ? Math.max(0.32f, speedFrac * 0.56f) : speedFrac * 0.28f);
            targetFov = 1.0f + speedFrac * (meteor ? (0.055f + mTier * 0.015f) : (local.boosting ? 0.085f : 0.045f));
            targetBloom = meteor ? (0.28f + mTier * 0.10f) : (local.boosting ? 0.30f : (speedFrac > 0.25f ? 0.12f : 0.0f));

            // Tactile local-only flight rumble (zero extra packets in multiplayer; scales with client cameraShake setting)
            if (meteor) {
                float diveFloor = (mTier >= 3 ? 0.58f : (mTier == 2 ? 0.46f : 0.32f)) + local.meteorFold * 0.08f;
                GodWandCinematicEngine.holdTrauma(diveFloor);
            } else if (local.boosting) {
                GodWandCinematicEngine.holdTrauma(0.18f + speedFrac * 0.12f);
            }
        } else {
            lastPlayerYaw = player.getYRot();
        }

        if (local.volleyCharging) {
            float vp = Mth.clamp(local.volleyTicks / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0f, 1f);
            targetFov = 1.0f - vp * 0.045f;
            targetBloom = Math.max(targetBloom, 0.16f + vp * 0.28f);
            GodWandCinematicEngine.holdTrauma(0.14f + vp * 0.22f);
        } else if (local.formation == BlockDominionBrain.FormationKind.RAILGUN_RING) {
            targetBloom = Math.max(targetBloom, 0.20f);
        }

        camRollDeg = Mth.lerp(0.22f, camRollDeg, targetRoll);
        camFovMul = Mth.lerp(0.18f, camFovMul, targetFov);
        DominionPostFx.setAmbientState(targetBlur, targetBloom, local.palette);
    }

    private static void emitTickParticles(ClientFormation f, Entity owner, Vec3 wingAnchor, Vec3 yawFwd, long now,
                                          float wingPitchDeg, float wingRollDeg, float wingAeroFrac) {
        if (f.hiddenInCutscene) return;
        int count = f.blocks.size();
        int pr = f.pr(), pg = f.pg(), pb = f.pb();
        int hr = f.hr(), hg = f.hg(), hb = f.hb();
        int dr = f.dr(), dg = f.dg(), db = f.db();
        int mr = f.mr(), mg = f.mg(), mb = f.mb();

        if (f.mode == BlockDominionRules.Mode.MANUAL && count > 0) {
            if (f.formation.isWings() && !useSovereignPerch(f)) {
                boolean meteor = f.formation.isMeteorDive();
                boolean boosted = f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST || meteor;
                double speedSq = owner.getDeltaMovement().lengthSqr();
                boolean movingFast = boosted || meteor || speedSq > 0.22 * 0.22;
                Vec3 lTip = meteor
                        ? wingAnchor.add(BlockDominionBrain.meteorWingTipOffset(true, now, yawFwd, wingPitchDeg, wingRollDeg, f.meteorFold))
                        : wingAnchor.add(BlockDominionBrain.wingTipOffset(true, now, yawFwd, boosted, wingPitchDeg, wingRollDeg, wingAeroFrac));
                Vec3 rTip = meteor
                        ? wingAnchor.add(BlockDominionBrain.meteorWingTipOffset(false, now, yawFwd, wingPitchDeg, wingRollDeg, f.meteorFold))
                        : wingAnchor.add(BlockDominionBrain.wingTipOffset(false, now, yawFwd, boosted, wingPitchDeg, wingRollDeg, wingAeroFrac));
                // Only emit wingtip slipstream trails while moving; when hovering idle, smoothly drain existing points
                // so we never stack dozens of expensive overlapping FBM plasma quads on one spot!
                if (movingFast) {
                    Vec3 prevL = f.leftWingTrail.peekLast();
                    if (prevL == null || prevL.distanceToSqr(lTip) > 0.14 * 0.14) pushTrail(f.leftWingTrail, lTip);
                    Vec3 prevR = f.rightWingTrail.peekLast();
                    if (prevR == null || prevR.distanceToSqr(rTip) > 0.14 * 0.14) pushTrail(f.rightWingTrail, rTip);
                } else {
                    if (!f.leftWingTrail.isEmpty()) f.leftWingTrail.pollFirst();
                    if (!f.rightWingTrail.isEmpty()) f.rightWingTrail.pollFirst();
                }

                Vec3 wake = owner.getDeltaMovement().scale(-0.32);
                if (!meteor) {
                    if (boosted || (speedSq > 0.04 && now % 2 == 0)) {
                        DominionParticles.spawn(lTip, wake.add((Math.random() - 0.5) * 0.04, (Math.random() - 0.5) * 0.04, (Math.random() - 0.5) * 0.04),
                                boosted ? 0.16f : 0.11f, boosted ? 10 : 12, 0.88, 0.0,
                                boosted ? hr : pr, boosted ? hg : pg, boosted ? hb : pb, DominionParticles.STYLE_STAR);
                        DominionParticles.spawn(rTip, wake.add((Math.random() - 0.5) * 0.04, (Math.random() - 0.5) * 0.04, (Math.random() - 0.5) * 0.04),
                                boosted ? 0.16f : 0.11f, boosted ? 10 : 12, 0.88, 0.0,
                                boosted ? hr : pr, boosted ? hg : pg, boosted ? hb : pb, DominionParticles.STYLE_STAR);
                    }
                } else {
                    int mTier = Math.max(1, f.meteorTier);
                    int sparkCount = mTier == 3 ? 8 : (mTier == 2 ? 5 : 3);
                    double spread = 0.65 + mTier * 0.22;
                    // Sleek tight fiery ember sparks hugging the diving comet (never flying through the 3rd-person camera!)
                    for (int k = 0; k < sparkCount; k++) {
                        Vec3 sparkPos = wingAnchor.add((Math.random() - 0.5) * spread, (Math.random() - 0.5) * 0.50, (Math.random() - 0.5) * spread);
                        int eg = k < (mTier + 1) ? 236 : (mTier == 3 && k % 2 == 0 ? 78 : 128);
                        int eb = k < (mTier + 1) ? 158 : 22;
                        DominionParticles.spawn(sparkPos, wake.scale(0.38).add((Math.random() - 0.5) * 0.08, 0.04, (Math.random() - 0.5) * 0.08),
                                (0.11f + mTier * 0.025f) + (float) Math.random() * 0.04f, 6 + mTier, 0.84, 0.0,
                                255, eg, eb, DominionParticles.STYLE_EMBER);
                    }
                }

                // Low-Altitude Ground Wash: throttle gently while hovering idle to prevent dense FBM smoke overdraw right under the player!
                boolean idleHover = !boosted && speedSq < 0.30 * 0.30;
                if (!idleHover || now % 4 == 0) {
                    double alt = altitudeAboveTerrain(owner);
                    if (alt >= 0.2 && alt <= 6.5) {
                        double kWash = (1.0 - alt / 6.5) * (boosted ? 1.4 : 1.0);
                        Vec3 groundPt = new Vec3(owner.getX(), owner.getY() - alt + 0.15, owner.getZ());
                        int puffs = boosted ? 4 : (idleHover ? 1 : 2);
                        for (int p = 0; p < puffs; p++) {
                            double ang = Math.random() * Math.PI * 2.0;
                            double rOut = 0.8 + Math.random() * 1.6;
                            double spd = (0.14 + Math.random() * 0.18) * kWash;
                            Vec3 dir = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
                            float puffSize = idleHover ? (float) (0.42 + 0.24 * kWash) : (float) (0.52 + 0.35 * kWash);
                            DominionParticles.spawnSmoke(groundPt.add(dir.scale(rOut)), dir.scale(spd).add(0, 0.04, 0),
                                    puffSize, idleHover ? 12 : 16, (p & 1) == 0 ? mr : dr, (p & 1) == 0 ? mg : dg, (p & 1) == 0 ? mb : db,
                                    Mth.clamp((int) ((idleHover ? 95 : 135) * kWash), 35, 170));
                            if (p == 0 && !idleHover) {
                                DominionParticles.spawn(groundPt.add(dir.scale(rOut)), dir.scale(spd * 1.4).add(0, 0.08, 0),
                                        0.15f, 12, 0.88, 0.004, pr, pg, pb, DominionParticles.STYLE_SHARD);
                            }
                        }
                    }
                }

                if (!boosted && now - f.lastFlapSoundTick >= 29) {
                    f.lastFlapSoundTick = now;
                    BlockDominionSounds.play(wingAnchor, BlockDominionSounds.WING_FLAP, 0.32f, 0.88f + (float) (Math.random() * 0.12));
                }
            } else {
                f.leftWingTrail.clear();
                f.rightWingTrail.clear();
                if (!f.stowed && now % 3 == 0) {
                    VisualBlock sample = f.blocks.get((int) (now % count));
                    DominionParticles.spawnAmbient(sample.pos, 0.24, 0.024, pr, pg, pb, DominionParticles.STYLE_STAR);
                }
                if (f.formation == BlockDominionBrain.FormationKind.RAIN_UMBRELLA) {
                    // Subtle raindrop splash mist rebounding off the overhead stone umbrella canopy!
                    Vec3 roof = owner.position().add((Math.random() - 0.5) * 1.9, 2.95, (Math.random() - 0.5) * 1.9);
                    DominionParticles.spawn(roof, new Vec3((Math.random() - 0.5) * 0.06, 0.05, (Math.random() - 0.5) * 0.06),
                            0.11f, 10, 0.86, 0.008, 185, 224, 255, DominionParticles.STYLE_STAR);
                }
            }
        } else if (f.mode == BlockDominionRules.Mode.AUTO && now % 2 == 0) {
            double ang = (now * 0.52) % (Math.PI * 2.0);
            double rad = 1.6 + (now % 8) * 1.05;
            Vec3 p = owner.position().add(Math.cos(ang) * rad, 0.25, Math.sin(ang) * rad);
            DominionParticles.spawnAmbient(p, 0.35, 0.045, pr, pg, pb, DominionParticles.STYLE_EMBER);
        }
    }

    private static double altitudeAboveTerrain(Entity owner) {
        if (world == null || owner == null) return 99.0;
        int bx = Mth.floor(owner.getX()), bz = Mth.floor(owner.getZ());
        if (!world.getChunkSource().hasChunk(bx >> 4, bz >> 4)) return 99.0;
        int groundY = findLocalGroundY(world, bx, bz, Mth.floor(owner.getY()), 0, 8);
        if (groundY == Integer.MIN_VALUE) return 99.0;
        return owner.getY() - (groundY + 1);
    }

    /** Finds the top Y of the nearest local solid floor block near {@code refY} (Nether & cave safe!). */
    private static int findLocalGroundY(ClientLevel level, int bx, int bz, int refY, int up, int down) {
        int lo = Math.max(level.getMinBuildHeight(), refY - down);
        int hi = Math.min(level.getMaxBuildHeight() - 2, refY + up);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = hi; y >= lo; y--) {
            cursor.set(bx, y, bz);
            BlockState st = level.getBlockState(cursor);
            if (st.isAir() || !st.getFluidState().isEmpty() || !st.isCollisionShapeFullBlock(level, cursor)) continue;
            cursor.set(bx, y + 1, bz);
            BlockState above = level.getBlockState(cursor);
            if (above.isAir() || !above.isCollisionShapeFullBlock(level, cursor)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static void pushTrail(ArrayDeque<Vec3> trail, Vec3 pt) {
        if (trail.size() >= WING_TRAIL_LEN) trail.removeFirst();
        trail.addLast(pt);
    }

    private static Vec3 targetBlockScaleVec(ClientFormation f, int index, float unfoldProgress, float volleyProgress) {
        if (f.formation.isShield()) return new Vec3(0.74, 0.74, 0.74);
        if (f.formation == BlockDominionBrain.FormationKind.AIR_STAIRS) {
            return index < 7 ? new Vec3(0.86, 0.28, 0.86) : new Vec3(0.46, 0.46, 0.46);
        }
        if (f.formation == BlockDominionBrain.FormationKind.RAIN_UMBRELLA && index < 7) {
            return new Vec3(0.78, 0.22, 0.78);
        }
        if (f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING && index < 5) {
            return new Vec3(0.32, 0.32, 0.78);
        }
        float s = BlockDominionRules.blockScale(f.stowed, unfoldProgress, f.volleyCharging, volleyProgress);
        return new Vec3(s, s, s);
    }

    /** Renders both the resonant BlockDominionHud badge/arc and anime ink-and-resonance Impact Frame overlay. */
    public static void renderHud(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        ClientFormation local = localFormation();
        if (local != null && mc != null && mc.player != null) {
            int cap = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
            float vp = Mth.clamp(local.volleyTicks / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0f, 1f);
            BlockDominionHud.render(graphics, local.mode, local.formation, local.blocks.size(), cap,
                    local.flying, local.glideMode, local.boosting, local.stairAscending,
                    local.volleyCharging, vp, local.palette,
                    mc.player.getDeltaMovement().length(), local.meteorTier, localActiveCageCount());
        }
        boolean manualActive = local != null && local.mode == BlockDominionRules.Mode.MANUAL && !local.hiddenInCutscene;
        BlockDominionHud.renderGuide(graphics, manualActive, manualActive && local.flying,
                local != null ? local.palette : BlockDominionPalette.SOVEREIGN_GOLD);

        if (impactFrameTicks <= 0 || !GodWandConfig.CLIENT.impactFrames || DominionPostFx.ready()) return;
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        float frac = Mth.clamp(impactFrameTicks / (float) Math.max(1, impactFrameMax), 0f, 1f);
        float alpha = Mth.clamp(frac * impactFrameIntensity, 0f, 1f);
        int alphaByte = Mth.clamp((int) (alpha * 228f), 0, 255);
        if (alphaByte <= 3) return;

        float seconds = world != null ? (world.getGameTime() / 20.0f) : 0f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        DominionShader.bind(seconds);
        try {
            Matrix4f mat = graphics.pose().last().pose();
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float u0 = impactFrameSeed + 0.002f, u1 = impactFrameSeed + 0.998f;
            float v0 = (DominionShader.FX_IMPACT_FRAME + 2) + 0.002f, v1 = (DominionShader.FX_IMPACT_FRAME + 2) + 0.998f;
            buf.addVertex(mat, 0, h, 0).setUv(u0, v1).setColor(impactR, impactG, impactB, alphaByte);
            buf.addVertex(mat, w, h, 0).setUv(u1, v1).setColor(impactR, impactG, impactB, alphaByte);
            buf.addVertex(mat, w, 0, 0).setUv(u1, v0).setColor(impactR, impactG, impactB, alphaByte);
            buf.addVertex(mat, 0, 0, 0).setUv(u0, v0).setColor(impactR, impactG, impactB, alphaByte);
            var mesh = buf.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    /** Queues a DominionBlockProjectileEntity's Mach cone & wake for the deferred volumetric pass under Iris/Oculus shaders. */
    public static void queueProjectileWake(Vec3 worldPos, Vec3 dir, boolean volley, int entityId, BlockDominionPalette palette) {
        if (AtomicPostFx.inShadowPass()) return;
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            if (world == null) {
                world = client.level;
            } else if (client.level != world) {
                reset();
                world = client.level;
            }
        }
        ProjectileWake next = new ProjectileWake(worldPos, dir, volley, entityId, palette);
        for (int i = 0; i < PROJECTILE_WAKES.size(); i++) {
            if (PROJECTILE_WAKES.get(i).entityId == entityId) {
                PROJECTILE_WAKES.set(i, next);
                return;
            }
        }
        if (PROJECTILE_WAKES.size() >= 64) PROJECTILE_WAKES.remove(0);
        PROJECTILE_WAKES.add(next);
    }

    /** Legacy combined entry point (renders opaque blocks + flushes + volumetric pass). */
    public static void render(PoseStack matrices, Camera camera, float tickDelta) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) return;
        MultiBufferSource.BufferSource bufferSource = client.renderBuffers().bufferSource();
        renderBlocks(matrices, camera, bufferSource, tickDelta);
        bufferSource.endBatch();
        renderVolumetric(matrices, camera, tickDelta);
    }

    /**
     * Renders all solid 3D blocks (orbiting reserve, body-locked Block Wings, shields, parry blocks,
     * Monolith Cages, and stone lances) during AFTER_ENTITIES so Iris/Oculus shaderpacks shade them in the
     * native opaque gbuffer pass with full lighting, shadows, and depth (ZERO see-through blocks!).
     */
    public static void renderBlocks(PoseStack matrices, Camera camera, MultiBufferSource consumers, float tickDelta) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) return;
        if (client.level != world) {
            reset();
            world = client.level;
        }
        if (FORMATIONS.isEmpty() && ACTIVE_CAGES.isEmpty() && ACTIVE_PILLARS.isEmpty() && IMPALED_MONUMENTS.isEmpty() && PARRIES.isEmpty()) return;

        Vec3 camPos = camera.getPosition();
        double time = world.getGameTime() + tickDelta;
        boolean localCutscene = AtomicCinematic.active() || FugaCinematic.active()
                || SilentGateCinematic.active() || SwordRainCinematic.active() || PurpleCinematic.active();
        BlockRenderDispatcher blockRenderer = client.getBlockRenderer();
        MultiBufferSource bufferSource = consumers != null ? consumers : client.renderBuffers().bufferSource();

        // 1. Render solid reserve blocks + subtle idle satellite stone swarm!
        for (var entry : FORMATIONS.entrySet()) {
            Entity owner = world.getEntity(entry.getKey());
            if (owner == null || owner.distanceToSqr(camPos) > 96.0 * 96.0) continue;
            ClientFormation f = entry.getValue();
            boolean isLocal = client.player != null && owner.getId() == client.player.getId();
            boolean inCutsceneVisual = f.hiddenInCutscene || (isLocal && localCutscene);
            if (!shouldShowInCutscene(f.hiddenInCutscene, isLocal && localCutscene, f.mode, f.formation,
                    GodWandConfig.CLIENT.dominionCutsceneWings)) {
                continue;
            }
            boolean firstPerson = isLocal && !camera.isDetached();
            Vec3 interpPos = owner.getPosition(tickDelta);
            Vec3 chest = interpPos.add(0, 1.25, 0);

            if (f.mode == BlockDominionRules.Mode.MANUAL) {
                int count = f.blocks.size();
                Vec3 camLook = new Vec3(camera.getLookVector().x(), camera.getLookVector().y(), camera.getLookVector().z());
                boolean isWings = f.formation.isWings();
                boolean perch = !inCutsceneVisual && useSovereignPerch(f);
                boolean activeBeats = !inCutsceneVisual && useActiveHoverBeats(f);
                Vec3 liveYawFwd = isWings ? liveBodyYawForward(owner, tickDelta) : Vec3.ZERO;
                float perchScale = isWings ? (1.0f - BlockDominionPose.perchWeight(owner.getId(), tickDelta)) : 1.0f;
                float livePitch = (isWings && !inCutsceneVisual) ? BlockDominionPose.bodyPitchDegrees(owner.getId(), tickDelta) * perchScale : 0f;
                float liveRoll = (isWings && !inCutsceneVisual) ? BlockDominionPose.bodyRollDegrees(owner.getId(), tickDelta) * perchScale : 0f;
                float liveAero = (isWings && !inCutsceneVisual && !activeBeats) ? BlockDominionPose.glideWeight(owner.getId(), tickDelta) * perchScale : 0f;
                float liveFold = (isWings && !inCutsceneVisual) ? Mth.lerp(tickDelta, f.prevMeteorFold, f.meteorFold) : 0f;
                double activeBobY = activeBeats ? BlockDominionBrain.activeBeatBodyBob(time) * BlockDominionPose.hoverWeight(owner.getId(), tickDelta) : 0.0;
                Vec3 liveWingAnchor = inCutsceneVisual ? chest : interpPos.add(0, Mth.lerp(liveAero, 1.25, 0.95) + activeBobY, 0);

                for (int i = 0; i < count; i++) {
                    VisualBlock vb = f.blocks.get(i);
                    Vec3 renderWorld;
                    Quaternionf renderRot;
                    Vec3 sc = vb.prevScale.lerp(vb.scale, tickDelta);
                    if (sc.x < 0.04 && sc.y < 0.04 && sc.z < 0.04) continue;

                    if (isWings && vb.pickupOrigin == null && vb.morphOrigin == null) {
                        // Frame-exact body-locked wing pose so wings NEVER detach or lag behind sharp turns / Mach dives!
                        BlockDominionBrain.WingPose wp;
                        if (inCutsceneVisual) {
                            wp = BlockDominionBrain.wingPose(i, count, time, liveYawFwd, false, 0f, 0f, 0f);
                            renderWorld = liveWingAnchor.add(wp.offset());
                        } else if (perch) {
                            wp = BlockDominionBrain.sovereignPerchPose(i, count, time, liveYawFwd);
                            renderWorld = chest.add(wp.offset());
                        } else if (activeBeats) {
                            wp = BlockDominionBrain.activeHoverWingPose(i, count, time, liveYawFwd, livePitch, liveRoll);
                            renderWorld = liveWingAnchor.add(wp.offset());
                        } else if (f.formation.isMeteorDive()) {
                            wp = BlockDominionBrain.meteorDivePose(i, count, time, liveYawFwd, livePitch, liveRoll, liveFold);
                            renderWorld = liveWingAnchor.add(wp.offset());
                        } else {
                            wp = BlockDominionBrain.wingPose(i, count, time, liveYawFwd,
                                    f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST,
                                    livePitch, liveRoll, liveAero);
                            renderWorld = liveWingAnchor.add(wp.offset());
                        }
                        Matrix3f basisMat = new Matrix3f(
                                (float) wp.axisX().x, (float) wp.axisX().y, (float) wp.axisX().z,
                                (float) wp.axisY().x, (float) wp.axisY().y, (float) wp.axisY().z,
                                (float) wp.axisZ().x, (float) wp.axisZ().y, (float) wp.axisZ().z
                        );
                        renderRot = new Quaternionf().setFromNormalized(basisMat);
                    } else {
                        renderWorld = vb.prevPos.lerp(vb.pos, tickDelta);
                        renderRot = new Quaternionf(vb.prevRot).slerp(vb.rot, tickDelta);
                    }
                    if (isCameraClipped(renderWorld, sc, camPos, firstPerson, f.formation)) continue;

                    MultiBufferSource blockDst = bufferSource;
                    if (firstPerson) {
                        float fpAlpha = firstPersonBlockAlpha(renderWorld, camPos, camLook, f.formation);
                        blockDst = TranslucentBlockBuffer.wrap(bufferSource, fpAlpha);
                    }
                    int light = sampleLight(renderWorld, owner);
                    matrices.pushPose();
                    matrices.translate(renderWorld.x - camPos.x, renderWorld.y - camPos.y, renderWorld.z - camPos.z);
                    matrices.mulPose(renderRot);
                    matrices.scale((float) sc.x, (float) sc.y, (float) sc.z);
                    matrices.translate(-0.5, -0.5, -0.5);
                    blockRenderer.renderSingleBlock(vb.state, matrices, blockDst, light, OverlayTexture.NO_OVERLAY);
                    matrices.popPose();
                }

                if (!f.stowed && count > 0) {
                    renderSatelliteStoneSwarm(matrices, bufferSource, blockRenderer, f, owner, camPos, camLook, time, tickDelta, firstPerson);
                }
            }
        }

        // 2. Render crisp snapping parry blocks
        for (ParryBurst burst : PARRIES) {
            Entity owner = world.getEntity(burst.playerId);
            if (owner == null || owner.distanceToSqr(camPos) > 96.0 * 96.0) continue;
            float age = (float) (time - burst.startTick);
            if (age < 0 || age > 10f) continue;
            float t = age / 10f;
            float scale = (1.0f - t * t) * 0.96f;
            if (scale <= 0.05f) continue;
            Vec3 chest = owner.getPosition(tickDelta).add(0, 1.15, 0);
            Vec3 pos = chest.add(burst.direction.scale(1.22 + t * 0.48));
            boolean parryFirstPerson = client.player != null && owner.getId() == client.player.getId() && !camera.isDetached();
            if (isCameraClipped(pos, new Vec3(scale, scale, scale), camPos, parryFirstPerson, BlockDominionBrain.FormationKind.SHIELD_SINGLE)) {
                continue;
            }
            MultiBufferSource parryDst = parryFirstPerson ? TranslucentBlockBuffer.wrap(bufferSource, 0.36f) : bufferSource;
            int light = sampleLight(pos, owner);
            matrices.pushPose();
            matrices.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
            matrices.mulPose(faceDirection(burst.direction));
            matrices.mulPose(Axis.ZP.rotationDegrees(age * 16f));
            matrices.scale(scale, scale, scale);
            matrices.translate(-0.5, -0.5, -0.5);
            blockRenderer.renderSingleBlock(burst.state, matrices, parryDst, light, OverlayTexture.NO_OVERLAY);
            matrices.popPose();
        }

        // 2b. Render active Monolith Cages: Steady Rock-Solid Hexagonal Jail (NO spinning!) + 6 Converging Stone Lances!
        for (ClientCage cage : ACTIVE_CAGES.values()) {
            Entity target = world.getEntity(cage.targetId);
            if (target != null) {
                cage.bbWidth = target.getBbWidth();
                cage.bbHeight = target.getBbHeight();
            }
            Vec3 center = cage.impaled && cage.impalePos != null
                    ? cage.impalePos
                    : (target != null && target.isAlive()
                            ? target.getPosition(tickDelta).add(0, target.getBbHeight() * 0.52, 0)
                            : cage.anchor);
            if (center.distanceToSqr(camPos) > 96.0 * 96.0) continue;
            double age = Math.max(0.0, time - cage.startTick);
            int n = Math.max(1, cage.blocks.size());
            int originsN = Math.max(1, cage.launchOrigins.size());
            int light = sampleLight(center, target != null ? target : client.player);

            // Prison shatter burst outward the instant the 6 lances impale through!
            double shatterT = (cage.impaled && cage.impaleTick >= 0)
                    ? Mth.clamp((time - cage.impaleTick) / 10.0, 0.0, 1.0) : 0.0;
            double shatterEase = 1.0 - (1.0 - shatterT) * (1.0 - shatterT);
            float shatterScale = (float) Math.max(0.0, 1.0 - shatterT * 0.85);

            // Dynamic mob-size scaling so Ravagers, Iron Golems, Wardens, and Ghasts fit cleanly inside the monolith prison!
            double lockRadius = Mth.clamp(cage.bbWidth * 0.85 + 0.62, 1.18, 4.6);
            double halfH = Mth.clamp(cage.bbHeight * 0.56 + 0.22, 1.14, 4.2);
            double scaleR = lockRadius / 1.22;
            double scaleH = halfH / 1.16;
            float thickScale = (float) Mth.clamp(Math.sqrt(scaleR), 1.0, 1.65);
            double baseYaw = cage.yawOffset;

            // 6 carved vertical monolith pillars + interlocking top & bottom horizontal shackle beams!
            if (shatterScale > 0.06f) {
                for (int i = 0; i < 6; i++) {
                    double ang = baseYaw + (Math.PI / 3.0) * i;
                    double barAge = Math.max(0.0, age - i * 0.42);
                    double flyT = Mth.clamp(barAge / 6.2, 0.0, 1.0);
                    double flyEase = 1.0 - (1.0 - flyT) * (1.0 - flyT) * (1.0 - flyT);
                    double lockT = Mth.clamp((barAge - 4.8) / 2.6, 0.0, 1.0);
                    double lockEase = 1.0 - (1.0 - lockT) * (1.0 - lockT);
                    double snapBounce = (lockT > 0.0 && lockT < 1.0) ? -Math.sin(lockT * Math.PI) * 0.12 * scaleR : 0.0;

                    Vec3 radialOut = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
                    Vec3 finalPos = center.add(radialOut.scale(lockRadius + snapBounce + shatterEase * 2.85 * scaleR))
                            .add(0, shatterEase * (0.65 - (i % 2) * 0.45) * scaleH, 0);
                    Vec3 origin = cage.launchOrigins.get(i % originsN);
                    Vec3 preLockPos = center.add(radialOut.scale(lockRadius * 2.0));
                    Vec3 arcMid = origin.lerp(preLockPos, 0.48).add(radialOut.scale(1.15 * scaleR)).add(0, 0.72 * scaleH, 0);
                    Vec3 flightPos = origin.lerp(arcMid, flyEase).lerp(arcMid.lerp(preLockPos, flyEase), flyEase);
                    Vec3 p = flyT < 1.0 ? flightPos : preLockPos.lerp(finalPos, lockEase);

                    float sx = (float) Mth.lerp(flyEase, 0.50, 0.25 * thickScale) * shatterScale;
                    float sy = (float) Mth.lerp(flyEase, 0.50, 2.32 * scaleH) * shatterScale;
                    float sz = (float) Mth.lerp(flyEase, 0.50, 0.23 * thickScale) * shatterScale;
                    float shatterTilt = (float) (shatterEase * 120.0 * ((i & 1) == 0 ? 1.0 : -1.0));

                    matrices.pushPose();
                    matrices.translate(p.x - camPos.x, p.y - camPos.y, p.z - camPos.z);
                    matrices.mulPose(Axis.YP.rotationDegrees((float) (-Math.toDegrees(ang) + 90.0)));
                    if (shatterT > 0.01) matrices.mulPose(Axis.XP.rotationDegrees(shatterTilt));
                    matrices.scale(sx, sy, sz);
                    matrices.translate(-0.5, -0.5, -0.5);
                    blockRenderer.renderSingleBlock(cage.blocks.get(i % n), matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
                    matrices.popPose();

                    // Interlocking horizontal shackle collar beams locking top & bottom rims between adjacent pillars!
                    if (lockT > 0.25) {
                        double nextAng = baseYaw + (Math.PI / 3.0) * ((i + 1) % 6);
                        double midAng = (ang + nextAng) * 0.5;
                        Vec3 midRad = new Vec3(Math.cos(midAng), 0.0, Math.sin(midAng));
                        double beamR = (lockRadius * 0.88) + shatterEase * 2.4 * scaleR;
                        float beamScale = (float) Mth.clamp((lockT - 0.25) / 0.75, 0.0, 1.0) * shatterScale;
                        for (int rim = 0; rim < 2; rim++) {
                            double rimY = (rim == 0 ? 0.96 : -0.92) * scaleH + (rim == 0 ? shatterEase * 0.8 : -shatterEase * 0.4);
                            Vec3 bp = center.add(midRad.scale(beamR)).add(0, rimY, 0);
                            matrices.pushPose();
                            matrices.translate(bp.x - camPos.x, bp.y - camPos.y, bp.z - camPos.z);
                            matrices.mulPose(Axis.YP.rotationDegrees((float) (-Math.toDegrees(midAng))));
                            matrices.scale(0.18f * thickScale * beamScale, 0.18f * thickScale * beamScale, (float) (lockRadius * 1.02) * beamScale);
                            matrices.translate(-0.5, -0.5, -0.5);
                            blockRenderer.renderSingleBlock(cage.blocks.get((i + rim + 1) % n), matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
                            matrices.popPose();
                        }
                    }
                }

                // Top & bottom hexagonal prison seal plates slamming shut cleanly without spinning!
                for (int cap = 0; cap < 2; cap++) {
                    double capY = (cap == 0 ? 1.18 : -1.08) * scaleH;
                    double capAge = Math.max(0.0, age - (2.4 + cap * 0.8));
                    double flyT = Mth.clamp(capAge / 5.6, 0.0, 1.0);
                    double flyEase = 1.0 - (1.0 - flyT) * (1.0 - flyT) * (1.0 - flyT);
                    double slamT = Mth.clamp((capAge - 4.4) / 2.4, 0.0, 1.0);
                    double slamEase = 1.0 - (1.0 - slamT) * (1.0 - slamT);
                    Vec3 origin = cage.launchOrigins.get((6 + cap) % originsN);
                    Vec3 preSlam = center.add(0, (cap == 0 ? 2.75 : -2.45) * scaleH, 0);
                    Vec3 finalCap = center.add(0, capY + (cap == 0 ? shatterEase * 1.8 : -shatterEase * 0.7) * scaleH, 0);
                    Vec3 arcMid = origin.lerp(preSlam, 0.5).add(0, (cap == 0 ? 1.35 : -0.65) * scaleH, 0);
                    Vec3 pos = flyT < 1.0
                            ? origin.lerp(arcMid, flyEase).lerp(arcMid.lerp(preSlam, flyEase), flyEase)
                            : preSlam.lerp(finalCap, slamEase);

                    float platW = (float) Mth.lerp(flyEase, 0.50, 1.56 * scaleR) * shatterScale;
                    float platH = (float) Mth.lerp(flyEase, 0.50, 0.17 * thickScale) * shatterScale;
                    for (int k = 0; k < 2; k++) {
                        matrices.pushPose();
                        matrices.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
                        matrices.mulPose(Axis.YP.rotationDegrees((float) (Math.toDegrees(baseYaw) + k * 45.0)));
                        matrices.scale(platW, platH, platW);
                        matrices.translate(-0.5, -0.5, -0.5);
                        blockRenderer.renderSingleBlock(cage.blocks.get((6 + cap) % n), matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
                        matrices.popPose();
                    }
                }
            }

            // Phase 2 & 3: 6 Sculpted 3-Piece Stone Lances assembling piece-by-piece -> cock-back tension -> rapid-fire supersonic IMPALE!
            if (age >= BlockDominionRules.CAGE_SPEAR_FORM_TICK || cage.impaled) {
                Vec3[] dirs = BlockDominionBrain.cageSpearDirections(BlockDominionRules.CAGE_SPEAR_COUNT, cage.yawOffset);
                double lanceDistScale = Math.max(1.0, scaleR);
                float lanceSizeScale = (float) Mth.clamp(Math.sqrt(scaleR), 1.0, 1.55);
                for (int s = 0; s < dirs.length; s++) {
                    double spearAge = Math.max(0.0, age - BlockDominionRules.CAGE_SPEAR_FORM_TICK - s * 0.85);
                    double formFrac = cage.impaled ? 1.0 : Mth.clamp(spearAge / 8.5, 0.0, 1.0);
                    double formEase = 1.0 - (1.0 - formFrac) * (1.0 - formFrac);
                    double thrustDist;
                    if (cage.impaled && cage.impaleTick >= 0) {
                        // Staggered supersonic rapid-fire piercing volley (SHING-SHING-SHING!) driving straight through the core!
                        double impAge = Math.max(0.0, (time - cage.impaleTick) - s * 0.45);
                        double slam = Mth.clamp(impAge / 2.6, 0.0, 1.0);
                        double slamEase = 1.0 - (1.0 - slam) * (1.0 - slam) * (1.0 - slam);
                        thrustDist = Mth.lerp(slamEase, 4.35 * lanceDistScale, -0.42 * lanceDistScale);
                    } else {
                        double chargeFrac = Mth.clamp((age - BlockDominionRules.CAGE_SPEAR_FORM_TICK)
                                / (double) Math.max(1, BlockDominionRules.CAGE_IMPALE_TICK - BlockDominionRules.CAGE_SPEAR_FORM_TICK), 0.0, 1.0);
                        // Unmistakable anime cock-back anticipation pull right before release!
                        double cockBack = chargeFrac > 0.66
                                ? Math.pow((chargeFrac - 0.66) / 0.34, 1.5) * 1.15 * lanceDistScale
                                : 0.0;
                        thrustDist = Mth.lerp(formEase, 4.95 * lanceDistScale, 3.35 * lanceDistScale) + cockBack;
                    }
                    Vec3 dir = dirs[s];
                    double jitter = (!cage.impaled && age > BlockDominionRules.CAGE_SPEAR_FORM_TICK + 9)
                            ? Math.sin(time * 2.8 + s * 1.9) * (age > BlockDominionRules.CAGE_IMPALE_TICK - 7 ? 0.075 : 0.035) : 0.0;
                    Vec3 lanceAnchor = center.subtract(dir.scale(thrustDist + jitter));
                    BlockState tipMat = cage.blocks.get((s * 2) % n);
                    BlockState shaftMat = cage.blocks.get((s * 2 + 1) % n);
                    renderStoneLance(matrices, bufferSource, blockRenderer, lanceAnchor, dir, camPos,
                            (float) Mth.clamp(formEase * 1.12, 0.0, 1.0) * lanceSizeScale, (float) formFrac, tipMat, shaftMat, light);
                }
            }
        }

        // 2c. Render Impaled Corpse Monuments: 4 crossed sculpted stone lances skewered into the earth at the slain spot!
        for (ImpaledMonument mon : IMPALED_MONUMENTS) {
            if (mon.pinPos.distanceToSqr(camPos) > 96.0 * 96.0) continue;
            double age = Math.max(0.0, time - mon.startTick);
            if (age < 0 || age > BlockDominionRules.CAGE_MONUMENT_TICKS) continue;
            double fade = age > BlockDominionRules.CAGE_MONUMENT_TICKS - 14
                    ? Mth.clamp((BlockDominionRules.CAGE_MONUMENT_TICKS - age) / 14.0, 0.0, 1.0)
                    : 1.0;
            double settle = Math.min(1.0, age / 4.0);
            double sink = (1.0 - fade) * 0.65;
            int n = Math.max(1, mon.blocks.size());
            int light = sampleLight(mon.pinPos, client.player);
            for (int s = 0; s < mon.spearDirs.length; s++) {
                Vec3 dir = mon.spearDirs[s];
                double shudder = age < 6.0 ? Math.sin(age * 2.8 + s) * (1.0 - age / 6.0) * 0.04 : 0.0;
                Vec3 anchor = mon.pinPos.add(0, -sink, 0).subtract(dir.scale(Mth.lerp(settle, 1.35, -0.32) + shudder));
                BlockState tipMat = mon.blocks.get((s * 2) % n);
                BlockState shaftMat = mon.blocks.get((s * 2 + 1) % n);
                renderStoneLance(matrices, bufferSource, blockRenderer, anchor, dir, camPos,
                        (float) (0.96 * fade), tipMat, shaftMat, light);
            }
        }

        // 2d. Render active Sky Pillars (2x Shift — crisp zero-overlap assembled column directly beneath the player's boots!)
        for (ClientPillar pillar : ACTIVE_PILLARS.values()) {
            Entity caster = world.getEntity(pillar.casterId);
            double h = pillar.renderedHeight(caster, tickDelta);
            Vec3 topCenter = new Vec3(pillar.baseX, pillar.baseY + h, pillar.baseZ);
            if (topCenter.distanceToSqr(camPos) > 128.0 * 128.0) continue;

            double capH = 0.22;
            double shaftTop = Math.max(0.0, h - capH);
            int segCount = shaftTop > 0.08 ? Mth.ceil(shaftTop) : 0;
            int matCount = Math.max(1, pillar.blocks.size());
            BlockState fallback = Blocks.DEEPSLATE_BRICKS.defaultBlockState();

            for (int i = 0; i < segCount; i++) {
                double segFrac = Mth.clamp(shaftTop - i, 0.0, 1.0);
                if (segFrac <= 0.08) continue;
                Vec3 slotPos = new Vec3(pillar.baseX, pillar.baseY + i + segFrac * 0.5, pillar.baseZ);
                BlockState state = pillar.blocks.isEmpty() ? fallback : pillar.blocks.get(i % matCount);

                // Smooth arc-in assembly animation as each orbiting block snaps into the rising shaft!
                double born = i < pillar.blockBornTicks.size()
                        ? pillar.blockBornTicks.get(i)
                        : (pillar.startTick + i / BlockDominionRules.PILLAR_RISE_SPEED);
                double flyT = Mth.clamp((time - born) / 4.8, 0.0, 1.0);
                double flyEase = 1.0 - (1.0 - flyT) * (1.0 - flyT) * (1.0 - flyT);
                Vec3 drawPos = slotPos;
                float scaleMul = 1.0f;
                if (flyT < 1.0) {
                    Vec3 origin;
                    if (i < pillar.blockOrigins.size()) {
                        origin = pillar.blockOrigins.get(i);
                    } else {
                        double ang = i * 2.3999632;
                        origin = slotPos.add(Math.cos(ang) * 2.1, 0.75, Math.sin(ang) * 2.1);
                    }
                    Vec3 arcMid = origin.lerp(slotPos, 0.5).add(0.0, 0.42, 0.0);
                    drawPos = origin.lerp(arcMid, flyEase).lerp(arcMid.lerp(slotPos, flyEase), flyEase);
                    scaleMul = (float) Mth.lerp(flyEase, 0.52, 1.0);
                }

                // 0.94 block pitch leaves a clean 0.06m architectural seam — ZERO z-fighting between stacked blocks!
                float sx = 0.94f * scaleMul;
                float sy = (float) (0.94 * segFrac) * scaleMul;
                float sz = 0.94f * scaleMul;
                int light = sampleLight(drawPos, caster != null ? caster : client.player);
                matrices.pushPose();
                matrices.translate(drawPos.x - camPos.x, drawPos.y - camPos.y, drawPos.z - camPos.z);
                matrices.scale(sx, sy, sz);
                matrices.translate(-0.5, -0.5, -0.5);
                blockRenderer.renderSingleBlock(state, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
                matrices.popPose();
            }

            // Crisp top standing pedestal flush directly beneath the player's boots (never overlaps shaft below!)
            BlockState capState = pillar.blocks.isEmpty() ? fallback : pillar.blocks.get(Math.max(0, segCount - 1) % matCount);
            int capLight = sampleLight(topCenter, caster != null ? caster : client.player);
            matrices.pushPose();
            matrices.translate(pillar.baseX - camPos.x, (pillar.baseY + h - capH * 0.5) - camPos.y, pillar.baseZ - camPos.z);
            matrices.scale(1.12f, (float) capH, 1.12f);
            matrices.translate(-0.5, -0.5, -0.5);
            blockRenderer.renderSingleBlock(capState, matrices, bufferSource, capLight, OverlayTexture.NO_OVERLAY);
            matrices.popPose();
        }
    }

    /**
     * Under an Iris/Oculus shaderpack, immediate custom GLSL geometry drawn during AFTER_TRANSLUCENT gets
     * swallowed or repainted by the shaderpack pipeline. Record the world matrices here and draw cleanly
     * in {@link #flushDeferred()} right after the level pass completes!
     */
    public static boolean deferForShaderPack(PoseStack matrices, Camera camera, float tickDelta) {
        if (!AtomicPostFx.shaderPackActive()) return false;
        if (FORMATIONS.isEmpty() && ACTIVE_CAGES.isEmpty() && ACTIVE_PILLARS.isEmpty() && MUZZLE_TRACERS.isEmpty()
                && METEOR_BLASTS.isEmpty() && PARRIES.isEmpty() && WAVES.isEmpty()
                && STEP_FLASHES.isEmpty() && LANDING_FLASHES.isEmpty() && PROJECTILE_WAKES.isEmpty()) {
            return true;
        }
        deferredVolumetric = new DeferredVolumetric(
                new Matrix4f(matrices.last().pose()),
                new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()),
                camera, tickDelta);
        return true;
    }

    /** Flushes deferred volumetric GLSL VFX onto the main render target after Iris/Oculus finishes the level pass. */
    public static void flushDeferred() {
        DeferredVolumetric d = deferredVolumetric;
        deferredVolumetric = null;
        if (d == null) {
            PROJECTILE_WAKES.clear();
            return;
        }
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(d.modelView());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(d.projection(), com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack pose = new PoseStack();
        pose.last().pose().set(d.pose());
        try {
            renderVolumetric(pose, d.camera(), d.tickDelta());
        } finally {
            RenderSystem.restoreProjectionMatrix();
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** Renders the two-pass custom GLSL volumetric VFX (wingtip contrails, Mach cones, Meteor fireballs, sparks, wakes). */
    public static void renderVolumetric(PoseStack matrices, Camera camera, float tickDelta) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) {
            PROJECTILE_WAKES.clear();
            return;
        }
        if (client.level != world) {
            reset();
            world = client.level;
        }
        if (FORMATIONS.isEmpty() && ACTIVE_CAGES.isEmpty() && ACTIVE_PILLARS.isEmpty() && MUZZLE_TRACERS.isEmpty()
                && METEOR_BLASTS.isEmpty() && PARRIES.isEmpty() && WAVES.isEmpty()
                && STEP_FLASHES.isEmpty() && LANDING_FLASHES.isEmpty() && PROJECTILE_WAKES.isEmpty()) {
            return;
        }
        double time = world.getGameTime() + tickDelta;
        boolean localCutscene = AtomicCinematic.active() || FugaCinematic.active()
                || SilentGateCinematic.active() || SwordRainCinematic.active() || PurpleCinematic.active();
        try {
            renderVolumetricPass(matrices, camera, time, tickDelta, client, localCutscene, true);
            renderVolumetricPass(matrices, camera, time, tickDelta, client, localCutscene, false);
        } finally {
            PROJECTILE_WAKES.clear();
        }
    }

    private static int sampleLight(Vec3 worldPos, Entity owner) {
        BlockPos lightPos = BlockPos.containing(worldPos);
        if (world.getBlockState(lightPos).isSolidRender(world, lightPos)) lightPos = owner.blockPosition().above();
        return LevelRenderer.getLightColor(world, lightPos);
    }

    /** True when a formation should be drawn during world/VFX passes (keeps active Block Wings visible in cutscenes if enabled). */
    static boolean shouldShowInCutscene(boolean hiddenInCutscene, boolean isLocalCutscene,
                                        BlockDominionRules.Mode mode, BlockDominionBrain.FormationKind formation,
                                        boolean allowCutsceneWings) {
        if (!hiddenInCutscene && !isLocalCutscene) return true;
        return allowCutsceneWings && mode == BlockDominionRules.Mode.MANUAL && formation != null && formation.isWings();
    }

    /**
     * Scale-aware camera-clipping guard for both first-person and third-person cameras so shifting,
     * shield, or parry blocks never clip across the camera lens and black out the screen.
     */
    static boolean isCameraClipped(Vec3 blockPos, Vec3 blockScale, Vec3 camPos,
                                   boolean firstPerson, BlockDominionBrain.FormationKind form) {
        double sx = blockScale == null ? 0.75 : Math.abs(blockScale.x);
        double sy = blockScale == null ? 0.75 : Math.abs(blockScale.y);
        double sz = blockScale == null ? 0.75 : Math.abs(blockScale.z);
        double halfRadius = 0.5 * Math.sqrt(sx * sx + sy * sy + sz * sz);
        double minClear;
        if (firstPerson) {
            minClear = (form != null && form.isWings())
                    ? Math.max(0.92, halfRadius + 0.34)
                    : Math.max(0.88, halfRadius + 0.30);
        } else {
            minClear = Math.max(0.68, halfRadius + 0.22);
        }
        return blockPos.distanceToSqr(camPos) < minClear * minClear;
    }

    /** First-person opacity for controlled blocks: shields turn clearly see-through while non-shield formations stay gently translucent. */
    private static float firstPersonBlockAlpha(Vec3 pos, Vec3 camPos, Vec3 camLook, BlockDominionBrain.FormationKind form) {
        Vec3 rel = pos.subtract(camPos);
        double distSq = rel.lengthSqr();
        if (form.isShield()) {
            if (distSq > 1e-4) {
                double dot = rel.normalize().dot(camLook);
                if (dot > 0.72 && distSq < 2.8 * 2.8) {
                    return 0.22f;
                }
            }
            return 0.34f;
        }
        if (distSq > 1e-4) {
            double dot = rel.normalize().dot(camLook);
            if (dot > 0.68 && distSq < 3.2 * 3.2) {
                return 0.38f;
            }
        }
        return 0.56f;
    }

    private static void renderSatelliteStoneSwarm(PoseStack matrices, MultiBufferSource bufferSource,
                                                  BlockRenderDispatcher blockRenderer, ClientFormation f,
                                                  Entity owner, Vec3 camPos, Vec3 camLook, double time, float tickDelta, boolean firstPerson) {
        // Keep sculpted silhouettes (Wings, Shields, Railgun, Perch) razor-sharp without noisy crumb clutter!
        if (f.formation != BlockDominionBrain.FormationKind.IDLE) return;
        double distSq = owner.distanceToSqr(camPos);
        if (distSq > 40.0 * 40.0) return;

        int count = f.blocks.size();
        int maxShards = Math.min(10, count / 4);
        if (maxShards <= 0) return;
        int stride = Math.max(1, count / maxShards);
        for (int i = 0; i < count; i += stride) {
            VisualBlock vb = f.blocks.get(i);
            Vec3 host = vb.prevPos.lerp(vb.pos, tickDelta);
            long sd = 3100L + i * 73L;
            double ang = DominionShader.hash(sd) * Math.PI * 2.0 + time * 0.055;
            double rad = 0.50 + 0.40 * DominionShader.hash(sd + 2);
            double vert = Math.sin(ang * 1.4 + sd) * 0.28;
            Vec3 pos = host.add(Math.cos(ang) * rad, vert, Math.sin(ang) * rad);
            if (firstPerson && pos.distanceToSqr(camPos) < 0.55 * 0.55) continue;
            float s = (float) (0.14 + 0.08 * DominionShader.hash(sd + 3));
            int light = sampleLight(pos, owner);
            matrices.pushPose();
            matrices.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
            matrices.mulPose(Axis.YP.rotationDegrees((float) (time * 3.5 + i * 41)));
            matrices.mulPose(Axis.XP.rotationDegrees((float) (time * 2.4 + i * 27)));
            matrices.scale(s, s, s);
            matrices.translate(-0.5, -0.5, -0.5);
            blockRenderer.renderSingleBlock(vb.state, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
            matrices.popPose();
        }
    }

    private static void renderAutoGravitySwarm(PoseStack matrices, MultiBufferSource.BufferSource bufferSource,
                                               BlockRenderDispatcher blockRenderer, Entity owner,
                                               Vec3 camPos, double time, float tickDelta, boolean firstPerson) {
        Vec3 base = owner.getPosition(tickDelta);
        int stoneCount = 42;
        for (int i = 0; i < stoneCount; i++) {
            long sd = 6100L + i * 53L;
            double dirSign = (i & 1) == 0 ? 1.0 : -1.0;
            double angle = (Math.PI * 2.0 * i / stoneCount) + time * (0.015 + 0.012 * DominionShader.hash(sd)) * dirSign;
            double dist = 2.0 + DominionShader.hash(sd + 1) * 7.8;
            double wx = base.x + Math.cos(angle) * dist;
            double wz = base.z + Math.sin(angle) * dist;
            int bx = Mth.floor(wx), bz = Mth.floor(wz);
            if (!world.getChunkSource().hasChunk(bx >> 4, bz >> 4)) continue;
            int groundTopY = findLocalGroundY(world, bx, bz, Mth.floor(base.y), 5, 7);
            if (groundTopY == Integer.MIN_VALUE) continue;
            BlockPos samplePos = new BlockPos(bx, groundTopY, bz);
            BlockState ground = world.getBlockState(samplePos);
            if (ground.isAir() || !ground.getFluidState().isEmpty() || !ground.isCollisionShapeFullBlock(world, samplePos)) {
                ground = Blocks.DEEPSLATE.defaultBlockState();
            }
            double hoverY = (groundTopY + 1) + 0.45 + DominionShader.hash(sd + 2) * 1.45 + Math.sin(time * 0.11 + i * 1.3) * 0.24;
            Vec3 p = new Vec3(wx, hoverY, wz);
            if (firstPerson && p.distanceToSqr(camPos) < 1.25 * 1.25) continue;

            float sx = (float) (0.20 + DominionShader.hash(sd + 3) * 0.30);
            float sy = (float) (0.18 + DominionShader.hash(sd + 4) * 0.34);
            float sz = (float) (0.20 + DominionShader.hash(sd + 5) * 0.28);
            int light = sampleLight(p, owner);
            matrices.pushPose();
            matrices.translate(p.x - camPos.x, p.y - camPos.y, p.z - camPos.z);
            matrices.mulPose(Axis.YP.rotationDegrees((float) (time * 3.8 + i * 37)));
            matrices.mulPose(Axis.XP.rotationDegrees((float) (time * 2.6 + i * 23)));
            matrices.scale(sx, sy, sz);
            matrices.translate(-0.5, -0.5, -0.5);
            blockRenderer.renderSingleBlock(ground, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
            matrices.popPose();
        }
    }

    private static Quaternionf computeTargetOrientation(ClientFormation f, int index, int count,
                                                        Vec3 blockPos, Vec3 chest, Vec3 look, Vec3 yawFwd, double time, float spinPhase,
                                                        float wingPitchDeg, float wingRollDeg, float wingAeroFrac) {
        if (f.formation == BlockDominionBrain.FormationKind.SHIELD_SINGLE) {
            return faceDirection(f.threatPrimary);
        } else if (f.formation == BlockDominionBrain.FormationKind.SHIELD_MULTI) {
            int half = (count + 1) / 2;
            return faceDirection(index < half ? f.threatPrimary : f.threatSecondary);
        } else if (f.formation == BlockDominionBrain.FormationKind.SHIELD_DOME) {
            Vec3 radial = blockPos.subtract(chest);
            return faceDirection(radial.lengthSqr() > 1e-4 ? radial : look);
        } else if (f.formation.isVolley() || (f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING && index < 5)) {
            return faceDirection(look).mul(Axis.ZP.rotationDegrees(spinPhase * 28f));
        } else if (f.formation.isStepping() && index < 7) {
            // World-axis-aligned blocks so Air-Stairs and Liquid Bridge look like genuine crisp Minecraft architecture!
            return new Quaternionf();
        } else if (f.formation == BlockDominionBrain.FormationKind.RAIN_UMBRELLA && index < 7) {
            return Axis.YP.rotationDegrees((float) (time * 1.4 + index * 60f));
        } else if (useSovereignPerch(f)) {
            BlockDominionBrain.WingPose wp = BlockDominionBrain.sovereignPerchPose(index, count, time, yawFwd);
            Matrix3f basisMat = new Matrix3f(
                    (float) wp.axisX().x, (float) wp.axisX().y, (float) wp.axisX().z,
                    (float) wp.axisY().x, (float) wp.axisY().y, (float) wp.axisY().z,
                    (float) wp.axisZ().x, (float) wp.axisZ().y, (float) wp.axisZ().z
            );
            return new Quaternionf().setFromNormalized(basisMat);
        } else if (useActiveHoverBeats(f)) {
            BlockDominionBrain.WingPose wp = BlockDominionBrain.activeHoverWingPose(index, count, time, yawFwd, wingPitchDeg, wingRollDeg);
            Matrix3f basisMat = new Matrix3f(
                    (float) wp.axisX().x, (float) wp.axisX().y, (float) wp.axisX().z,
                    (float) wp.axisY().x, (float) wp.axisY().y, (float) wp.axisY().z,
                    (float) wp.axisZ().x, (float) wp.axisZ().y, (float) wp.axisZ().z
            );
            return new Quaternionf().setFromNormalized(basisMat);
        } else if (f.formation.isMeteorDive()) {
            BlockDominionBrain.WingPose wp = BlockDominionBrain.meteorDivePose(
                    index, count, time, yawFwd, wingPitchDeg, wingRollDeg, f.meteorFold);
            Matrix3f basisMat = new Matrix3f(
                    (float) wp.axisX().x, (float) wp.axisX().y, (float) wp.axisX().z,
                    (float) wp.axisY().x, (float) wp.axisY().y, (float) wp.axisY().z,
                    (float) wp.axisZ().x, (float) wp.axisZ().y, (float) wp.axisZ().z
            );
            return new Quaternionf().setFromNormalized(basisMat);
        } else if (f.formation.isWings()) {
            BlockDominionBrain.WingPose wp = BlockDominionBrain.wingPose(
                    index, count, time, yawFwd, f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST,
                    wingPitchDeg, wingRollDeg, wingAeroFrac);
            Matrix3f basisMat = new Matrix3f(
                    (float) wp.axisX().x, (float) wp.axisX().y, (float) wp.axisX().z,
                    (float) wp.axisY().x, (float) wp.axisY().y, (float) wp.axisY().z,
                    (float) wp.axisZ().x, (float) wp.axisZ().y, (float) wp.axisZ().z
            );
            return new Quaternionf().setFromNormalized(basisMat);
        } else {
            float spin = spinPhase * (180f / (float) Math.PI);
            return Axis.YP.rotationDegrees(spin).mul(Axis.XP.rotationDegrees(spin * 0.65f + index * 19f));
        }
    }

    private static Quaternionf faceDirection(Vec3 dir) {
        Vec3 n = dir == null || dir.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : dir.normalize();
        return new Quaternionf().rotationTo(new Vector3f(0, 0, 1), new Vector3f((float) n.x, (float) n.y, (float) n.z));
    }

    /**
     * Renders a sculpted 3-piece 3D Stone Lance (diamond spearhead + carved cross-guard + elongated shaft)
     * with magnetic piece-by-piece interlocking assembly ({@code assembleT = 0..1}).
     */
    private static void renderStoneLance(PoseStack matrices, MultiBufferSource bufferSource,
                                         BlockRenderDispatcher blockRenderer, Vec3 anchor, Vec3 dir, Vec3 camPos,
                                         float scaleMul, BlockState tipMat, BlockState shaftMat, int light) {
        renderStoneLance(matrices, bufferSource, blockRenderer, anchor, dir, camPos, scaleMul, 1.0f, tipMat, shaftMat, light);
    }

    private static void renderStoneLance(PoseStack matrices, MultiBufferSource bufferSource,
                                         BlockRenderDispatcher blockRenderer, Vec3 anchor, Vec3 dir, Vec3 camPos,
                                         float scaleMul, float assembleT, BlockState tipMat, BlockState shaftMat, int light) {
        if (scaleMul <= 0.04f) return;
        float aT = Mth.clamp(assembleT, 0f, 1f);
        float aEase = 1.0f - (1.0f - aT) * (1.0f - aT) * (1.0f - aT);
        float spread = 1.0f - aEase;

        Quaternionf orient = faceDirection(dir);
        matrices.pushPose();
        matrices.translate(anchor.x - camPos.x, anchor.y - camPos.y, anchor.z - camPos.z);
        matrices.mulPose(orient);
        matrices.scale(scaleMul, scaleMul, scaleMul);

        // 1. Elongated razor diamond spearhead blade (+Z) — flies in from upper-front & clicks into collar!
        matrices.pushPose();
        matrices.translate(spread * 0.55, spread * 0.72, 0.82 + spread * 1.15);
        matrices.mulPose(Axis.ZP.rotationDegrees(45f + spread * 135f));
        matrices.scale(0.20f, 0.20f, 1.38f);
        matrices.translate(-0.5, -0.5, -0.5);
        blockRenderer.renderSingleBlock(tipMat, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
        matrices.popPose();

        // 2. Heavy carved cross-guard collar — spins inward radially to lock blade & shaft!
        matrices.pushPose();
        matrices.translate(-spread * 0.75, spread * 0.40, 0.06);
        matrices.mulPose(Axis.ZP.rotationDegrees(45f - spread * 210f));
        matrices.scale(0.42f, 0.42f, 0.16f);
        matrices.translate(-0.5, -0.5, -0.5);
        blockRenderer.renderSingleBlock(tipMat, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
        matrices.popPose();

        // 3. Long slender stone lance shaft (-Z) — thrusts forward from behind into the cross-guard socket!
        matrices.pushPose();
        matrices.translate(0.0, -spread * 0.45, -1.25 - spread * 1.65);
        matrices.mulPose(Axis.ZP.rotationDegrees(spread * 90f));
        matrices.scale(0.14f, 0.14f, 2.55f);
        matrices.translate(-0.5, -0.5, -0.5);
        blockRenderer.renderSingleBlock(shaftMat, matrices, bufferSource, light, OverlayTexture.NO_OVERLAY);
        matrices.popPose();

        matrices.popPose();
    }

    private static void renderVolumetricPass(PoseStack matrices, Camera camera, double time, float tickDelta,
                                             Minecraft client, boolean localCutscene, boolean bodyPass) {
        Vec3 camPos = camera.getPosition();
        Vector3f leftV = camera.getLeftVector();
        Vector3f upV = camera.getUpVector();
        Vec3 camRight = new Vec3(-leftV.x, -leftV.y, -leftV.z);
        Vec3 camUp = new Vec3(upV.x, upV.y, upV.z);
        float seconds = (float) ((time / 20.0) % 3600.0);

        RenderSystem.enableBlend();
        if (bodyPass) {
            RenderSystem.defaultBlendFunc();
        } else {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        DominionShader.bind(seconds);

        try {
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            Matrix4f mat = matrices.last().pose();
            boolean emitted = false;

            for (var entry : FORMATIONS.entrySet()) {
                ClientFormation f = entry.getValue();
                Entity owner = world.getEntity(entry.getKey());
                if (owner == null || owner.distanceToSqr(camPos) > 96.0 * 96.0) continue;
                boolean isLocal = client.player != null && owner.getId() == client.player.getId();
                boolean inCutsceneVisual = f.hiddenInCutscene || (isLocal && localCutscene);
                if (!shouldShowInCutscene(f.hiddenInCutscene, isLocal && localCutscene, f.mode, f.formation,
                        GodWandConfig.CLIENT.dominionCutsceneWings)) {
                    continue;
                }
                boolean firstPerson = isLocal && !camera.isDetached();
                Vec3 chest = owner.getPosition(tickDelta).add(0, 1.25, 0).subtract(camPos);
                Vec3 look = owner.getViewVector(tickDelta);
                Vec3 forward = new Vec3(look.x, 0, look.z);
                forward = forward.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : forward.normalize();

                if (f.mode == BlockDominionRules.Mode.MANUAL && !f.blocks.isEmpty()) {
                    int count = f.blocks.size();

                    // Pickup / Earthen Surge crackling lightning tethers from ground up to rising blocks
                    for (int i = 0; i < count; i++) {
                        VisualBlock vb = f.blocks.get(i);
                        if (vb.pickupOrigin != null) {
                            double age = time - vb.pickupStartTick;
                            if (age >= 0 && age < 11) {
                                int a = (int) (215 * (1.0 - age / 11.0));
                                Vec3 from = vb.pickupOrigin.subtract(camPos);
                                Vec3 to = vb.prevPos.lerp(vb.pos, tickDelta).subtract(camPos);
                                if (bodyPass) {
                                    DominionShader.emitLiveBolt(buffer, mat, from, to, 6, 0.22, 0.08, 200L + i, time, f.dr(), f.dg(), f.db(), a);
                                } else {
                                    DominionShader.emitLiveBolt(buffer, mat, from, to, 6, 0.22, 0.045, 200L + i, time, f.pr(), f.pg(), f.pb(), a);
                                }
                                emitted = true;
                            }
                        }
                    }

                    if (f.formation == BlockDominionBrain.FormationKind.IDLE) {
                        emitIdleSwarmVfx(buffer, mat, f, chest, forward, camRight, camUp, time, tickDelta, camPos, firstPerson, bodyPass);
                        emitted = true;
                    } else if (f.formation.isShield()) {
                        emitShieldVfx(buffer, mat, f, chest, forward, time, tickDelta, camPos, firstPerson, bodyPass);
                        emitted = true;
                    } else if (f.formation.isVolley()) {
                        emitVolleyVfx(buffer, mat, f, chest, look, camRight, camUp, time, tickDelta, camPos, bodyPass);
                        emitted = true;
                    } else if (f.formation == BlockDominionBrain.FormationKind.RAILGUN_RING) {
                        emitRailgunVfx(buffer, mat, f, chest, look, camRight, camUp, time, tickDelta, camPos, bodyPass);
                        emitted = true;
                    } else if (f.formation.isStepping()) {
                        emitAirStairsVfx(buffer, mat, f, camRight, camUp, time, tickDelta, camPos, bodyPass);
                        emitted = true;
                    } else if (f.formation == BlockDominionBrain.FormationKind.RAIN_UMBRELLA) {
                        emitUmbrellaVfx(buffer, mat, f, chest, time, bodyPass);
                        emitted = true;
                    } else if (f.formation.isWings() && !useSovereignPerch(f) && !inCutsceneVisual) {
                        emitWingsVfx(buffer, mat, f, owner, chest, look, forward, camRight, camUp, time, tickDelta, camPos, firstPerson, bodyPass);
                        emitted = true;
                    }
                    // Universal radiant block-edge outline spread across Wings, Shields, Parries, Volley, Rebalance, Surge & Unfold!
                    if (!bodyPass && emitFormationEdgeSpread(buffer, mat, f, owner, chest, time, tickDelta, camPos, firstPerson)) {
                        emitted = true;
                    }
                }
            }

            // Parry: crisp Minecraft-native kinetic spark burst right off the blocking stone block (zero sci-fi hex dome / murky smoke!)
            if (!bodyPass) {
                for (ParryBurst burst : PARRIES) {
                    Entity owner = world.getEntity(burst.playerId);
                    if (owner == null || owner.distanceToSqr(camPos) > 96.0 * 96.0) continue;
                    double age = time - burst.startTick;
                    if (age < 0 || age >= 7) continue;
                    double t = age / 7.0;
                    ClientFormation pf = FORMATIONS.get(burst.playerId);
                    BlockDominionPalette pal = pf != null ? pf.palette : BlockDominionPalette.SOVEREIGN_GOLD;
                    Vec3 chest = owner.getPosition(tickDelta).add(0, 1.15, 0).subtract(camPos);
                    Vec3 impact = chest.add(burst.direction.scale(1.32));
                    Vec3[] uw = DominionShader.basis(burst.direction);
                    int a = (int) (215 * (1.0 - t) * (1.0 - t));
                    for (int s = 0; s < 6; s++) {
                        double ang = s * (Math.PI * 2.0 / 6.0) + 0.35;
                        Vec3 rad = uw[0].scale(Math.cos(ang)).add(uw[1].scale(Math.sin(ang)));
                        Vec3 start = impact.add(rad.scale(0.18 + t * 0.95));
                        DominionShader.emitVelocityStreak(buffer, mat, start, rad,
                                0.55 + t * 0.45, 0.032 * (1.0 - t * 0.65),
                                50 + s, pal.hotR, pal.hotG, pal.hotB, a);
                    }
                    if (age < 3.0) {
                        double ft = age / 3.0;
                        DominionShader.emitBillboard(buffer, mat, impact, camRight, camUp,
                                0.34 + ft * 0.22, ft * 0.4,
                                DominionShader.FX_SPARK, 56, 255, 248, 220, (int) (185 * (1.0 - ft)));
                    }
                    emitted = true;
                }
            }

            // Surge / Takeoff / Volley: true 3D expanding Fresnel air-compression dome (zero flat PNG rings!)
            for (WaveBurst w : WAVES) {
                Entity owner = world.getEntity(w.playerId);
                if (owner == null || owner.distanceToSqr(camPos) > 96.0 * 96.0) continue;
                double age = time - w.startTick;
                if (age < 0 || age >= w.duration) continue;
                double t = age / w.duration;
                double ease = 1.0 - (1.0 - t) * (1.0 - t);
                Vec3 origin = owner.getPosition(tickDelta).add(0, 1.15, 0).subtract(camPos);
                int a = (int) (135 * (1.0 - t) * (1.0 - t));
                if (!bodyPass) {
                    if (Math.abs(w.axis.y) > 0.85) {
                        DominionShader.emitGroundPool(buffer, mat,
                                owner.getPosition(tickDelta).add(0, 0.08, 0).subtract(camPos),
                                1.2 + ease * w.maxRadius * 1.1, (int) (w.seed % 97), w.pR, w.pG, w.pB, (int) (a * 0.85));
                    } else {
                        DominionShader.emitFresnelCone(buffer, mat, origin.add(w.axis.scale(0.8)), w.axis,
                                1.8 + ease * 2.4, 0.75 + ease * w.maxRadius * 0.55, 18, 6,
                                (int) (w.seed % 97), w.pR, w.pG, w.pB, a);
                    }
                    emitted = true;
                }
            }

            // Monolith Cage crisp handcrafted VFX (ZERO plastic hologram dome, ZERO blurry floor blobs, ZERO giant foggy cones!):
            // - Phase 2: Razor-thin dead-straight hairline sightlines locking onto target heart during cock-back anticipation
            // - Phase 3: Crisp kinetic supersonic pierce slash-streaks shooting cleanly along each spear's exit path!
            if (!bodyPass) {
                for (ClientCage cage : ACTIVE_CAGES.values()) {
                    Entity target = world.getEntity(cage.targetId);
                    Vec3 worldCenter = target != null && target.isAlive()
                            ? target.getPosition(tickDelta).add(0, target.getBbHeight() * 0.52, 0)
                            : cage.anchor;
                    Vec3 center = worldCenter.subtract(camPos);
                    if (center.lengthSqr() > 96.0 * 96.0) continue;
                    double age = Math.max(0.0, time - cage.startTick);

                    if (age >= 6.5 && age < 21.0 && !cage.impaled) {
                        // Crisp glowing edge-outline wave racing outward across the 6 locked Monolith Cage pillars!
                        double cAge = age - 6.5;
                        float cEnv = (float) Math.max(0.0, 1.0 - cAge / 14.5);
                        double lockRadius = Mth.clamp(cage.bbWidth * 0.85 + 0.62, 1.18, 4.6);
                        double halfH = Mth.clamp(cage.bbHeight * 0.56 + 0.22, 1.14, 4.2);
                        double scaleR = lockRadius / 1.22;
                        double scaleH = halfH / 1.16;
                        float thickScale = (float) Mth.clamp(Math.sqrt(scaleR), 1.0, 1.65);
                        double waveR = (cAge / 9.5) * (lockRadius + halfH + 1.2);
                        for (int i = 0; i < 6; i++) {
                            double ang = cage.yawOffset + (Math.PI / 3.0) * i;
                            Vec3 rad = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
                            Vec3 pPos = center.add(rad.scale(lockRadius));
                            double d = pPos.distanceTo(center);
                            float band = Math.max(0f, 1.0f - (float) Math.abs(d - waveR) / 1.45f);
                            float intensity = Math.min(1.0f, band * band * 1.15f + 0.28f) * cEnv;
                            if (intensity <= 0.05f) continue;
                            Vec3 az = rad;
                            Vec3 ay = new Vec3(0, 1, 0);
                            Vec3 ax = ay.cross(az).normalize();
                            int rC = Mth.clamp((int) Mth.lerp(band, cage.palette.hotR, 255f), 0, 255);
                            int gC = Mth.clamp((int) Mth.lerp(band, cage.palette.hotG, 248f), 0, 255);
                            int bC = Mth.clamp((int) Mth.lerp(band, cage.palette.hotB, 224f), 0, 255);
                            int aC = Mth.clamp((int) (intensity * 230f), 0, 255);
                            emitBlockEdgeWireframe(buffer, mat, pPos, ax, ay, az,
                                    0.128 * thickScale, 1.17 * scaleH, 0.118 * thickScale,
                                    0.014 + band * 0.018, 170 + i, rC, gC, bC, aC);
                        }
                        emitted = true;
                    }

                    if (age >= BlockDominionRules.CAGE_SPEAR_FORM_TICK || cage.impaled) {
                        Vec3[] dirs = BlockDominionBrain.cageSpearDirections(BlockDominionRules.CAGE_SPEAR_COUNT, cage.yawOffset);
                        if (cage.impaled && cage.impaleTick >= 0) {
                            double impAge = time - cage.impaleTick;
                            if (impAge >= 0 && impAge < 6) {
                                double it = impAge / 6.0;
                                int ia = (int) (220 * (1.0 - it) * (1.0 - it));
                                for (int s = 0; s < dirs.length; s++) {
                                    Vec3 d = dirs[s];
                                    // Razor-sharp kinetic pierce slash shooting straight through the target!
                                    DominionShader.emitVelocityStreak(buffer, mat,
                                            center.add(d.scale(0.85 + it * 2.2)), d,
                                            1.45 + it * 1.1, 0.048 * (1.0 - it * 0.65),
                                            70 + s, 255, 244, 210, ia);
                                }
                                emitted = true;
                            }
                        } else {
                            double charge = Mth.clamp((age - BlockDominionRules.CAGE_SPEAR_FORM_TICK)
                                    / (double) Math.max(1, BlockDominionRules.CAGE_IMPALE_TICK - BlockDominionRules.CAGE_SPEAR_FORM_TICK), 0.0, 1.0);
                            boolean cocking = charge > 0.66;
                            if (charge > 0.25) {
                                int la = (int) (cocking ? (115 + (charge - 0.66) * 280) : (charge * 70));
                                for (int s = 0; s < dirs.length; s++) {
                                    Vec3 tipPos = center.subtract(dirs[s].scale(cocking ? 3.55 : 2.65));
                                    // Dead-straight razor-thin sightline (zero messy zig-zag lightning!)
                                    DominionShader.emitLiveBolt(buffer, mat, tipPos, center, 2, 0.0,
                                            cocking ? 0.011 : 0.007, 7100L + s * 23L, time,
                                            cocking ? 255 : cage.palette.hotR,
                                            cocking ? 242 : cage.palette.hotG,
                                            cocking ? 205 : cage.palette.hotB, Mth.clamp(la, 0, 210));
                                    if (cocking) {
                                        // Crisp glint star right on the spear tip during cock-back anticipation!
                                        DominionShader.emitBillboard(buffer, mat, tipPos, camRight, camUp,
                                                0.22 + (charge - 0.66) * 0.45, time * 0.15 + s,
                                                DominionShader.FX_SPARK, 90 + s, 255, 246, 215, 195);
                                    }
                                }
                                emitted = true;
                            }
                        }
                    }
                }

                // Sky Pillar VFX: glowing edge-outline pulse chasing the rising tip & sweeping down the shaft on stop!
                for (ClientPillar pillar : ACTIVE_PILLARS.values()) {
                    Entity caster = world.getEntity(pillar.casterId);
                    double h = pillar.renderedHeight(caster, tickDelta);
                    Vec3 topRel = new Vec3(pillar.baseX - camPos.x, pillar.baseY + h - camPos.y, pillar.baseZ - camPos.z);
                    if (topRel.lengthSqr() > 128.0 * 128.0) continue;
                    Vec3 ax = new Vec3(1, 0, 0);
                    Vec3 ay = new Vec3(0, 1, 0);
                    Vec3 az = new Vec3(0, 0, 1);
                    double capH = 0.22;
                    double shaftTop = Math.max(0.0, h - capH);
                    int segCount = shaftTop > 0.08 ? Mth.ceil(shaftTop) : 0;
                    if (pillar.rising) {
                        // Crisp bright edge-outline halo glowing across the top 5 rising pillar blocks + pedestal cap
                        int first = Math.max(0, segCount - 5);
                        for (int i = first; i < segCount; i++) {
                            double segFrac = Mth.clamp(shaftTop - i, 0.0, 1.0);
                            if (segFrac <= 0.08) continue;
                            float band = 1.0f - (float) (segCount - 1 - i) / 5.0f;
                            float intensity = 0.28f + band * band * 0.72f;
                            Vec3 p = new Vec3(pillar.baseX - camPos.x, pillar.baseY + i + segFrac * 0.5 - camPos.y, pillar.baseZ - camPos.z);
                            int rC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotR, 255f), 0, 255);
                            int gC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotG, 250f), 0, 255);
                            int bC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotB, 228f), 0, 255);
                            int aC = Mth.clamp((int) (intensity * 235f), 0, 255);
                            emitBlockEdgeWireframe(buffer, mat, p, ax, ay, az,
                                    0.476, 0.476 * segFrac, 0.476,
                                    0.013 + band * 0.016, 200 + (i & 31), rC, gC, bC, aC);
                        }
                        emitBlockEdgeWireframe(buffer, mat, topRel.add(0, -capH * 0.5, 0), ax, ay, az,
                                0.568, capH * 0.5 + 0.005, 0.568, 0.022, 232, 255, 248, 224, 240);
                        emitted = true;
                    } else {
                        double spreadAge = time - pillar.spreadStartTick;
                        if (spreadAge >= 0.0 && spreadAge < 18.0) {
                            float env = (float) Math.max(0.0, 1.0 - spreadAge / 18.0);
                            int maxShown = Math.min(segCount, 18);
                            double waveDepth = (spreadAge / 11.0) * (maxShown + 2.0);
                            for (int k = 0; k < maxShown; k++) {
                                int i = segCount - 1 - k;
                                double segFrac = Mth.clamp(shaftTop - i, 0.0, 1.0);
                                if (segFrac <= 0.08) continue;
                                float band = Math.max(0f, 1.0f - (float) Math.abs(k - waveDepth) / 2.2f);
                                float trail = k < waveDepth ? Math.max(0f, 1.0f - (float) ((waveDepth - k) / 4.0)) * 0.35f : 0f;
                                float intensity = Math.min(1.0f, band * band * 1.20f + trail) * env;
                                if (intensity <= 0.05f) continue;
                                Vec3 p = new Vec3(pillar.baseX - camPos.x, pillar.baseY + i + segFrac * 0.5 - camPos.y, pillar.baseZ - camPos.z);
                                int rC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotR, 255f), 0, 255);
                                int gC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotG, 250f), 0, 255);
                                int bC = Mth.clamp((int) Mth.lerp(band, pillar.palette.hotB, 228f), 0, 255);
                                int aC = Mth.clamp((int) (intensity * 240f), 0, 255);
                                emitBlockEdgeWireframe(buffer, mat, p, ax, ay, az,
                                        0.476, 0.476 * segFrac, 0.476,
                                        0.013 + band * 0.018, 200 + (i & 31), rC, gC, bC, aC);
                            }
                            emitted = true;
                        }
                    }
                }

                // Sleek forward rail tracer streak (starts cleanly ahead of the camera — zero ugly starburst/cone in 1st person!)
                boolean camFirstPerson = !camera.isDetached();
                for (MuzzleTracer tr : MUZZLE_TRACERS) {
                    double age = time - tr.startTick;
                    if (age < 0 || age >= 5) continue;
                    double t = age / 5.0;
                    Vec3 orig = tr.origin.subtract(camPos);
                    if (orig.lengthSqr() > 96.0 * 96.0) continue;
                    int a = (int) ((camFirstPerson ? 115 : 155) * (1.0 - t) * (1.0 - t));
                    Vec3 start = orig.add(tr.dir.scale(camFirstPerson ? (2.4 + t * 5.0) : (0.6 + t * 3.5)));
                    Vec3 end = start.add(tr.dir.scale(4.5 + t * 5.0));
                    DominionShader.emitLiveBolt(buffer, mat, start, end,
                            3, 0.02, 0.022 * (1.0 - t * 0.65), tr.startTick * 17L, time,
                            tr.palette.hotR, tr.palette.hotG, tr.palette.hotB, a);
                    emitted = true;
                }

                // Multi-Tier Meteor Strike Detonation: Smooth High-Poly Round Spherical Fireball Domes (ZERO boxy/square shapes!)
                for (MeteorBlast blast : METEOR_BLASTS) {
                    double dur = 20.0 + blast.tier * 7.0;
                    double age = time - blast.startTick;
                    if (age < 0 || age >= dur) continue;
                    Vec3 p = blast.pos.subtract(camPos);
                    if (p.lengthSqr() > 140.0 * 140.0) continue;
                    double t = age / dur;
                    double ease = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t);
                    double fade = (1.0 - t) * (1.0 - t);
                    int tier = blast.tier;
                    double outerR = (tier == 3 ? 17.5 : (tier == 2 ? 12.0 : 7.0)) * (0.22 + 0.78 * ease);

                    // 1. Silky-smooth 36x16 round outer crimson-orange fireball hemisphere
                    DominionShader.emitFresnelDome(buffer, mat, p.add(0, 0.15, 0), new Vec3(0, 1, 0),
                            outerR, Math.PI * 0.54, 36, 16, DominionShader.FX_SHELL, 91,
                            255, tier == 3 ? 64 : 110, tier == 3 ? 12 : 24, (int) (235 * fade));
                    // 2. Smooth circular molten shockwave pool hugging the round crater rim
                    DominionShader.emitGroundPool(buffer, mat, p.add(0, 0.10, 0), outerR * 0.96, 92,
                            255, tier == 3 ? 82 : 118, 22, (int) (210 * (1.0 - t * 0.72)));

                    if (tier >= 2) {
                        // 3. Smooth round mid solar-gold plasma sphere
                        DominionShader.emitFresnelDome(buffer, mat, p.add(0, 0.20, 0), new Vec3(0, 1, 0),
                                outerR * 0.68, Math.PI * 0.55, 32, 14, DominionShader.FX_SHELL, 93,
                                255, 192, 54, (int) (220 * fade));
                    }
                    if (tier == 3) {
                        // 4. Incandescent round white-gold inner core sphere + rising round fireball crown!
                        DominionShader.emitFresnelDome(buffer, mat, p.add(0, 0.25, 0), new Vec3(0, 1, 0),
                                outerR * 0.42, Math.PI * 0.58, 28, 12, DominionShader.FX_SHELL, 95,
                                255, 248, 205, (int) (240 * fade * fade));
                        DominionShader.emitFresnelDome(buffer, mat, p.add(0, outerR * 0.45 * ease, 0), new Vec3(0, 1, 0),
                                outerR * 0.48, Math.PI * 0.95, 32, 14, DominionShader.FX_SHELL, 96,
                                255, 118, 28, (int) (175 * fade));
                    }
                    emitted = true;
                }

                // Seismic Landing Ground Shockwave Flash: bright incandescent radial blast directly beneath the upheaved terrain!
                for (LandingFlash lf : LANDING_FLASHES) {
                    double dur = lf.meteor ? 16.0 : 12.0;
                    double age = time - lf.startTick;
                    if (age < 0 || age >= dur) continue;
                    Vec3 p = lf.pos.subtract(camPos);
                    if (p.lengthSqr() > 130.0 * 130.0) continue;
                    double t = age / dur;
                    double ease = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t);
                    double fade = (1.0 - t) * (1.0 - t);
                    double rad = lf.maxRadius * (0.20 + 0.85 * ease);

                    // 1. Bright white-hot impact flash right at touchdown + resonant radial ground wash
                    DominionShader.emitGroundPool(buffer, mat, p.add(0, 0.08, 0), rad * 0.55, 61,
                            255, 250, 232, (int) (235 * fade * fade));
                    DominionShader.emitGroundPool(buffer, mat, p.add(0, 0.06, 0), rad, 62,
                            lf.palette.hotR, lf.palette.hotG, lf.palette.hotB, (int) (190 * fade));
                    // 2. 12 crisp horizontal kinetic shock streaks racing outward beneath the rising earth blocks!
                    if (age < 9.0) {
                        double st = age / 9.0;
                        int sa = (int) (210 * (1.0 - st) * (1.0 - st));
                        for (int k = 0; k < 12; k++) {
                            double ang = (Math.PI * 2.0 * k / 12.0) + 0.13;
                            Vec3 dir = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
                            Vec3 sp = p.add(dir.scale(0.8 + st * lf.maxRadius * 0.88)).add(0, 0.22 + st * 0.25, 0);
                            DominionShader.emitVelocityStreak(buffer, mat, sp, dir,
                                    0.75 + st * 0.95, 0.042 * (1.0 - st * 0.6),
                                    63 + k, lf.palette.hotR, lf.palette.hotG, lf.palette.hotB, sa);
                        }
                    }
                    emitted = true;
                }
            }

            // Queued projectile Mach cones & wakes (deferred here under Iris/Oculus shaders so they stay 100% visible!)
            for (ProjectileWake wake : PROJECTILE_WAKES) {
                Vec3 rel = wake.worldPos.subtract(camPos);
                if (rel.lengthSqr() > 128.0 * 128.0) continue;
                double length = wake.volley ? 4.4 : 3.0;
                Vec3[] wakePts = new Vec3[6];
                for (int i = 0; i < 6; i++) {
                    double u = i / 5.0;
                    wakePts[i] = rel.add(wake.dir.scale(-length * (1.0 - u) + 0.15 * u));
                }
                if (bodyPass) {
                    DominionShader.emitTrail(buffer, mat, wakePts, wake.volley ? 0.42 : 0.28,
                            DominionShader.FX_BRUSH, wake.entityId & 63,
                            wake.palette.darkR, wake.palette.darkG, wake.palette.darkB, 92);
                } else {
                    DominionShader.emitFresnelCone(buffer, mat, rel.add(wake.dir.scale(0.58)), wake.dir,
                            wake.volley ? 2.8 : 2.0, wake.volley ? 0.92 : 0.68,
                            16, 6, wake.entityId & 31,
                            wake.palette.primaryR, wake.palette.primaryG, wake.palette.primaryB, 175);
                    DominionShader.emitTrail(buffer, mat, wakePts, wake.volley ? 0.28 : 0.18,
                            DominionShader.FX_PLASMA, (wake.entityId + 17) & 63,
                            wake.palette.hotR, wake.palette.hotG, wake.palette.hotB, 165);
                }
                emitted = true;
            }

            if (DominionParticles.emitPass(buffer, mat, camera, tickDelta, bodyPass)) {
                emitted = true;
            }

            if (emitted) {
                var built = buffer.build();
                if (built != null) BufferUploader.drawWithShader(built);
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void emitIdleSwarmVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 chest, Vec3 forward,
                                         Vec3 camRight, Vec3 camUp, double time, float tickDelta, Vec3 camPos,
                                         boolean firstPerson, boolean bodyPass) {
        // Keep Idle orbit razor-clean: let the real Minecraft blocks shine without hazy smoke clouds or glowing floor blobs!
    }

    /** Floating Stone Railgun Ring VFX (3rd-person only): subtle thin accelerator sparks linking the 5 spinning blocks. */
    private static void emitRailgunVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 chest, Vec3 look,
                                       Vec3 camRight, Vec3 camUp, double time, float tickDelta, Vec3 camPos, boolean bodyPass) {
        int barrelBlocks = Math.min(5, f.blocks.size());
        if (!bodyPass) {
            for (int i = 0; i < barrelBlocks; i++) {
                Vec3 p1 = f.blocks.get(i).prevPos.lerp(f.blocks.get(i).pos, tickDelta).subtract(camPos);
                Vec3 p2 = f.blocks.get((i + 1) % barrelBlocks).prevPos.lerp(f.blocks.get((i + 1) % barrelBlocks).pos, tickDelta).subtract(camPos);
                DominionShader.emitLiveBolt(v, m, p1, p2, 4, 0.04, 0.016, 4750L + i * 19L, time,
                        f.hr(), f.hg(), f.hb(), 125);
            }
        }
    }

    /**
     * Cinematic 3D Block Wings VFX (ZERO stiff paper-strip feather ribbons, ZERO MS-Paint zig-zag lines!):
     * - True 3D Volumetric Fresnel Aerodynamic Slipstream Cone wrapping the caster during Mach/Jet boost
     * - Sleek gossamer wingtip contrail ribbons + soft world-space vapor shed behind wingtips
     * - World-Space Ground Light Pool dyeing the terrain directly beneath low-flying wings!
     */
    private static void emitWingsVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Entity owner, Vec3 chest,
                                     Vec3 look, Vec3 forward, Vec3 camRight, Vec3 camUp,
                                     double time, float tickDelta, Vec3 camPos, boolean firstPerson, boolean bodyPass) {
        if (bodyPass) return; // Zero murky smoke billboards cluttering the wings!
        boolean meteor = f.formation.isMeteorDive();
        int mTier = meteor ? Math.max(1, f.meteorTier) : 0;
        boolean boosted = f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST || meteor;
        float wingPitchDeg = BlockDominionPose.bodyPitchDegrees(owner.getId(), tickDelta);
        float wingRollDeg = BlockDominionPose.bodyRollDegrees(owner.getId(), tickDelta);
        float wingAeroFrac = BlockDominionPose.glideWeight(owner.getId(), tickDelta);
        float liveFold = Mth.lerp(tickDelta, f.prevMeteorFold, f.meteorFold);
        Vec3 yawFwd = liveBodyYawForward(owner, tickDelta);
        Vec3 wingAnchor = chest.add(0, Mth.lerp(wingAeroFrac, 0.0, -0.30), 0);
        Vec3 liveLeftTip = meteor
                ? wingAnchor.add(BlockDominionBrain.meteorWingTipOffset(true, time, yawFwd, wingPitchDeg, wingRollDeg, liveFold))
                : wingAnchor.add(BlockDominionBrain.wingTipOffset(true, time, yawFwd, boosted, wingPitchDeg, wingRollDeg, wingAeroFrac));
        Vec3 liveRightTip = meteor
                ? wingAnchor.add(BlockDominionBrain.meteorWingTipOffset(false, time, yawFwd, wingPitchDeg, wingRollDeg, liveFold))
                : wingAnchor.add(BlockDominionBrain.wingTipOffset(false, time, yawFwd, boosted, wingPitchDeg, wingRollDeg, wingAeroFrac));

        // Keep 1st-person sky unobstructed: draw wingtip trails & aerodynamic cones in 3rd-person!
        if (!firstPerson) {
            double trailW = meteor ? (0.30 + mTier * 0.04) : (boosted ? 0.34 : 0.20);
            emitWingTrail(v, m, f, f.leftWingTrail, liveLeftTip, camPos, trailW, 41, boosted, meteor);
            emitWingTrail(v, m, f, f.rightWingTrail, liveRightTip, camPos, trailW, 42, boosted, meteor);

            if (meteor) {
                Vec3 bodyAxis = BlockDominionBrain.rotateWingVec(new Vec3(0, 1, 0), yawFwd, wingPitchDeg, wingRollDeg);
                Vec3 axis = bodyAxis.lengthSqr() > 1e-4 ? bodyAxis.normalize() : look.normalize();
                if (mTier == 3) {
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.65)), axis,
                            3.4, 2.20, 28, 10, 44, 255, 58, 12, 210);
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.38)), axis,
                            2.7, 1.54, 24, 8, 45, 255, 152, 24, 200);
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.12)), axis,
                            2.0, 0.98, 20, 7, 48, 255, 248, 210, 195);
                } else if (mTier == 2) {
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.45)), axis,
                            2.9, 1.84, 26, 9, 45, 255, 86, 18, 195);
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.18)), axis,
                            2.2, 1.18, 22, 7, 47, 255, 212, 92, 180);
                } else {
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.25)), axis,
                            2.5, 1.46, 24, 8, 45, 255, 118, 26, 175);
                    DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.02)), axis,
                            1.7, 0.90, 20, 6, 48, 255, 238, 168, 160);
                }
                if (mTier >= 2 && f.blocks.size() >= 6) {
                    int arcs = mTier == 3 ? 4 : 2;
                    for (int a = 0; a < arcs; a++) {
                        int i1 = (a * 5 + (int) (time / 3)) % f.blocks.size();
                        int i2 = (i1 + 3) % f.blocks.size();
                        Vec3 p1 = f.blocks.get(i1).prevPos.lerp(f.blocks.get(i1).pos, tickDelta).subtract(camPos);
                        Vec3 p2 = f.blocks.get(i2).prevPos.lerp(f.blocks.get(i2).pos, tickDelta).subtract(camPos);
                        if (p1.distanceToSqr(p2) < 9.0) {
                            DominionShader.emitLiveBolt(v, m, p1, p2, 6, 0.12, mTier == 3 ? 0.028 : 0.020,
                                    8800L + a * 23L, time, 255, mTier == 3 ? 236 : 165, mTier == 3 ? 150 : 48, 175);
                        }
                    }
                }
            } else if (boosted) {
                // Sleek subtle Mach edge in 3rd-person only (never foggy!)
                Vec3 vel = owner.getDeltaMovement();
                Vec3 axis = vel.lengthSqr() > 0.04 ? vel.normalize() : look.normalize();
                DominionShader.emitFresnelCone(v, m, wingAnchor.add(axis.scale(1.25)), axis,
                        2.8, 1.65, 20, 6, 45, f.hr(), f.hg(), f.hb(), 78);
            }
        }

        // Exact raycast-grounded Meteor Target Pool ONLY during active Meteor Dive!
        if (meteor) {
            Vec3 vel = owner.getDeltaMovement();
            Vec3 axis = vel.lengthSqr() > 0.04 ? vel.normalize() : look.normalize();
            double maxRay = 14.0 + mTier * 5.0;
            Vec3 start = owner.getPosition(tickDelta).add(0, 0.8, 0);
            var hit = world.clip(new net.minecraft.world.level.ClipContext(
                    start, start.add(axis.scale(maxRay)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, owner));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                Vec3 hitPos = hit.getLocation();
                double dist = start.distanceTo(hitPos);
                double kProx = Mth.clamp(1.0 - dist / maxRay, 0.0, 1.0);
                double poolR = 2.2 + mTier * 1.4 + kProx * (2.4 + mTier * 1.6);
                int aWash = Mth.clamp((int) (kProx * (165 + mTier * 20)), 0, 215);
                DominionShader.emitGroundPool(v, m, hitPos.add(0, 0.08, 0).subtract(camPos), poolR, 49,
                        255, mTier == 3 ? 68 : 112, mTier == 3 ? 14 : 26, aWash);
            }
        }
    }

    /** QoL Rain Umbrella Canopy: let the 7 real floating overhead blocks + raindrop splashes read cleanly (zero hologram dome!). */
    private static void emitUmbrellaVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 chest,
                                        double time, boolean bodyPass) {
        // Pure Minecraft block canopy — no sci-fi hexagon dome overlay.
    }

    /** Crisp Minecraft-native Air-Step Stairs & Liquid Bridge: zero fake glowing blobs pasted on top of slabs! */
    private static void emitAirStairsVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 camRight, Vec3 camUp,
                                         double time, float tickDelta, Vec3 camPos, boolean bodyPass) {
        // Let the real grid-aligned stone/block treads read cleanly without blurry spotlight smudges.
    }

    /** Minecraft-native Block Shield: let the actual interlocking wall/dome of real blocks shine, linked by sparse crisp telekinetic threads (zero sci-fi hex dome!). */
    private static void emitShieldVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 chest, Vec3 forward,
                                      double time, float tickDelta, Vec3 camPos, boolean firstPerson, boolean bodyPass) {
        int count = f.blocks.size();
        if (!bodyPass && count >= 4) {
            int arcs = Math.min(4, count / 6);
            for (int a = 0; a < arcs; a++) {
                int i1 = (a * 4 + (int) (time / 5)) % count;
                int i2 = (i1 + 2) % count;
                Vec3 p1 = f.blocks.get(i1).prevPos.lerp(f.blocks.get(i1).pos, tickDelta).subtract(camPos);
                Vec3 p2 = f.blocks.get(i2).prevPos.lerp(f.blocks.get(i2).pos, tickDelta).subtract(camPos);
                if (p1.distanceToSqr(p2) < 6.5) {
                    DominionShader.emitLiveBolt(v, m, p1, p2, 4, 0.04, 0.014, 2400L + a * 19L, time,
                            f.hr(), f.hg(), f.hb(), firstPerson ? 45 : 95);
                }
            }
        }
    }

    /** Volley & Aerial Orbital Meteor Charge: crisp sparse convergence glints (zero foggy glowing sphere!). */
    private static void emitVolleyVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 chest, Vec3 look,
                                      Vec3 camRight, Vec3 camUp, double time, float tickDelta, Vec3 camPos, boolean bodyPass) {
        if (bodyPass) return;
        float vp = Mth.clamp(f.volleyTicks / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0f, 1f);
        boolean orbital = f.formation == BlockDominionBrain.FormationKind.ORBITAL_METEOR;
        Vec3 focal = orbital ? chest.add(0, 3.0, 0) : chest.add(look.normalize().scale(2.15));
        int count = f.blocks.size();
        int step = Math.max(1, count / 5);
        for (int i = 0; i < count; i += step) {
            Vec3 bp = f.blocks.get(i).prevPos.lerp(f.blocks.get(i).pos, tickDelta).subtract(camPos);
            DominionShader.emitLiveBolt(v, m, bp, focal, 4, 0.05, 0.012 + vp * 0.008,
                    2900L + i * 13L, time, f.hr(), f.hg(), f.hb(), (int) (95 * vp + 25));
        }
    }

    /** Auto Mode Gravity Field: restrained expanding ground pulse (zero murky smoke clouds!). */
    private static void emitAutoFieldVfx(VertexConsumer v, Matrix4f m, ClientFormation f, Vec3 feet, Vec3 camRight, Vec3 camUp,
                                         double time, boolean bodyPass) {
        if (bodyPass) return;
        double pulseR = 1.6 + ((time * 0.22) % (BlockDominionRules.AUTO_SCAN_RADIUS - 1.6));
        int pulseA = (int) (72 * (1.0 - pulseR / BlockDominionRules.AUTO_SCAN_RADIUS));
        DominionShader.emitGroundPool(v, m, feet.add(0, 0.03, 0), pulseR, 36, f.pr(), f.pg(), f.pb(), pulseA);
    }

    private static void emitWingTrail(VertexConsumer v, Matrix4f m, ClientFormation f, ArrayDeque<Vec3> trail,
                                      Vec3 liveTipCamRel, Vec3 camPos, double width, int seed, boolean boosted, boolean meteor) {
        if (trail.size() < 2) return;
        Vec3[] pts = new Vec3[trail.size() + 1];
        int i = 0;
        for (Vec3 p : trail) pts[i++] = p.subtract(camPos);
        // Pin the leading head vertex dead-exact onto the live interpolated wingtip (ZERO detachment gap!)
        pts[i] = liveTipCamRel;
        // 1x Chaikin corner-cutting subdivision -> silky curved aerodynamic contrail at half the GPU fragment cost!
        for (int pass = 0; pass < 1 && pts.length >= 3; pass++) {
            Vec3[] next = new Vec3[(pts.length - 1) * 2];
            next[0] = pts[0];
            int w = 1;
            for (int j = 0; j < pts.length - 2; j++) {
                next[w++] = pts[j].lerp(pts[j + 1], 0.75);
                next[w++] = pts[j + 1].lerp(pts[j + 2], 0.25);
            }
            next[w] = pts[pts.length - 1];
            pts = next;
        }
        // Rich dual-layer luminous contrail: wide resonant outer slipstream aura + bright hot inner plasma core!
        int outR = meteor ? 255 : f.pr();
        int outG = meteor ? 112 : f.pg();
        int outB = meteor ? 24 : f.pb();
        int coreR = meteor ? 255 : f.hr();
        int coreG = meteor ? 236 : f.hg();
        int coreB = meteor ? 158 : f.hb();
        int outAlpha = meteor ? 195 : (boosted ? 165 : 112);
        int coreAlpha = meteor ? 245 : (boosted ? 232 : 165);
        DominionShader.emitTrail(v, m, pts, width, DominionShader.FX_PLASMA, seed, outR, outG, outB, outAlpha);
        DominionShader.emitTrail(v, m, pts, width * 0.42, DominionShader.FX_PLASMA, seed + 19, coreR, coreG, coreB, coreAlpha);
    }

    /** Universal radiant block-edge outline wave spreading across any Block Dominion formation (Wings, Shields, Parries, Volley, Rebalance, Surge). */
    private static boolean emitFormationEdgeSpread(VertexConsumer v, Matrix4f m, ClientFormation f, Entity owner, Vec3 chest,
                                                   double time, float tickDelta, Vec3 camPos, boolean firstPerson) {
        double age = time - f.edgeSpreadStartTick;
        if (age < 0.0 || age >= f.edgeSpreadDuration || f.blocks.isEmpty()) return false;
        float env = (float) Math.max(0.0, 1.0 - age / f.edgeSpreadDuration);
        double waveRadius = (age / Math.max(1.0, f.edgeSpreadDuration * 0.64)) * f.edgeSpreadMaxDist;
        int n = f.blocks.size();
        float viewScale = firstPerson ? (f.formation.isShield() ? 0.72f : 0.55f) : 1.0f;

        boolean isWings = f.formation.isWings();
        boolean perch = useSovereignPerch(f);
        boolean activeBeats = useActiveHoverBeats(f);
        boolean meteor = f.formation.isMeteorDive();
        boolean boosted = f.formation == BlockDominionBrain.FormationKind.WINGS_BOOST || meteor;
        Vec3 yawFwd = isWings ? liveBodyYawForward(owner, tickDelta) : Vec3.ZERO;
        float perchScale = isWings ? (1.0f - BlockDominionPose.perchWeight(owner.getId(), tickDelta)) : 1.0f;
        float wingPitchDeg = isWings ? BlockDominionPose.bodyPitchDegrees(owner.getId(), tickDelta) * perchScale : 0f;
        float wingRollDeg = isWings ? BlockDominionPose.bodyRollDegrees(owner.getId(), tickDelta) * perchScale : 0f;
        float wingAeroFrac = (isWings && !activeBeats) ? BlockDominionPose.glideWeight(owner.getId(), tickDelta) * perchScale : 0f;
        float liveFold = isWings ? Mth.lerp(tickDelta, f.prevMeteorFold, f.meteorFold) : 0f;
        double activeBobY = activeBeats ? BlockDominionBrain.activeBeatBodyBob(time) * BlockDominionPose.hoverWeight(owner.getId(), tickDelta) : 0.0;
        Vec3 wingAnchor = chest.add(0, Mth.lerp(wingAeroFrac, 0.0, -0.30) + activeBobY, 0);
        Vec3 waveOrigin = (isWings && !perch ? wingAnchor : chest).add(f.edgeSpreadOriginOffset);

        boolean drew = false;
        for (int i = 0; i < n; i++) {
            VisualBlock vb = f.blocks.get(i);
            Vec3 sc = vb.prevScale.lerp(vb.scale, tickDelta);
            if (sc.x < 0.04 && sc.y < 0.04 && sc.z < 0.04) continue;
            Vec3 center;
            Vec3 ax, ay, az;
            if (isWings && vb.pickupOrigin == null && vb.morphOrigin == null) {
                BlockDominionBrain.WingPose wp = perch
                        ? BlockDominionBrain.sovereignPerchPose(i, n, time, yawFwd)
                        : activeBeats ? BlockDominionBrain.activeHoverWingPose(i, n, time, yawFwd, wingPitchDeg, wingRollDeg)
                        : meteor ? BlockDominionBrain.meteorDivePose(i, n, time, yawFwd, wingPitchDeg, wingRollDeg, liveFold)
                        : BlockDominionBrain.wingPose(i, n, time, yawFwd, boosted, wingPitchDeg, wingRollDeg, wingAeroFrac);
                center = (perch ? chest : wingAnchor).add(wp.offset());
                ax = wp.axisX();
                ay = wp.axisY();
                az = wp.axisZ();
            } else {
                center = vb.prevPos.lerp(vb.pos, tickDelta).subtract(camPos);
                Quaternionf q = new Quaternionf(vb.prevRot).slerp(vb.rot, tickDelta);
                Vector3f vx = q.transform(new Vector3f(1, 0, 0));
                Vector3f vy = q.transform(new Vector3f(0, 1, 0));
                Vector3f vz = q.transform(new Vector3f(0, 0, 1));
                ax = new Vec3(vx.x, vx.y, vx.z);
                ay = new Vec3(vy.x, vy.y, vy.z);
                az = new Vec3(vz.x, vz.y, vz.z);
            }

            double d = center.distanceTo(waveOrigin);
            float frontDist = (float) Math.abs(d - waveRadius);
            float band = Math.max(0f, 1.0f - frontDist / 1.32f);
            float trail = d < waveRadius ? Math.max(0f, 1.0f - (float) ((waveRadius - d) / 2.0)) * 0.40f : 0f;
            float intensity = Math.min(1.0f, (band * band * 1.22f + trail) * f.edgeSpreadIntensity) * env * viewScale;
            if (intensity <= 0.05f) continue;

            int rCol = Mth.clamp((int) Mth.lerp(band, f.hr(), 255f), 0, 255);
            int gCol = Mth.clamp((int) Mth.lerp(band, f.hg(), 250f), 0, 255);
            int bCol = Mth.clamp((int) Mth.lerp(band, f.hb(), 228f), 0, 255);
            int alpha = Mth.clamp((int) (intensity * 245f), 0, 255);
            double edgeW = 0.014 + band * 0.020;
            emitBlockEdgeWireframe(v, m, center, ax, ay, az, sc.x * 0.506, sc.y * 0.506, sc.z * 0.506,
                    edgeW, 140 + (i & 31), rCol, gCol, bCol, alpha);
            drew = true;
        }
        return drew;
    }

    /** Draws all 12 crisp razor-sharp glowing edges of a rotated block cube (camera-relative coords) for the Full-48 Wing spread pulse. */
    private static void emitBlockEdgeWireframe(VertexConsumer v, Matrix4f m, Vec3 center,
                                               Vec3 ax, Vec3 ay, Vec3 az,
                                               double hx, double hy, double hz,
                                               double halfWidth, int seed, int r, int g, int b, int alpha) {
        if (alpha <= 3) return;
        Vec3 ex = ax.scale(hx), ey = ay.scale(hy), ez = az.scale(hz);
        Vec3 c000 = center.subtract(ex).subtract(ey).subtract(ez);
        Vec3 c100 = center.add(ex).subtract(ey).subtract(ez);
        Vec3 c010 = center.subtract(ex).add(ey).subtract(ez);
        Vec3 c110 = center.add(ex).add(ey).subtract(ez);
        Vec3 c001 = center.subtract(ex).subtract(ey).add(ez);
        Vec3 c101 = center.add(ex).subtract(ey).add(ez);
        Vec3 c011 = center.subtract(ex).add(ey).add(ez);
        Vec3 c111 = center.add(ex).add(ey).add(ez);

        double[] ws = {halfWidth, halfWidth};
        Vec3[][] edges = {
                {c000, c100}, {c010, c110}, {c001, c101}, {c011, c111},
                {c000, c010}, {c100, c110}, {c001, c011}, {c101, c111},
                {c000, c001}, {c100, c101}, {c010, c011}, {c110, c111}
        };
        for (int e = 0; e < edges.length; e++) {
            DominionShader.emitCurvedRibbon(v, m, edges[e], ws, null, DominionShader.FX_BOLT,
                    (seed + e) % 97, r, g, b, alpha);
        }
    }
}
