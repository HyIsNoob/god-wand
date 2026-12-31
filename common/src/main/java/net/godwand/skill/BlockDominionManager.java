package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.godwand.entity.DominionBlockProjectileEntity;
import net.godwand.item.GodWandItem;
import net.godwand.network.BlockDominionInputPayload;
import net.godwand.network.BlockDominionStatePayload;
import net.godwand.network.CannonPressurePayload;
import net.godwand.network.CinematicFxPayload;
import net.godwand.platform.Services;
import net.godwand.spatial.DisplacedBlockRecord;
import net.godwand.spatial.DisplacementPersistentState;
import net.godwand.spatial.SpatialDisplacementManager;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Server authority for Block Dominion (mode 9). */
public final class BlockDominionManager {
    private static final double PICKUP_REACH = 7.5;
    private static final double SYNC_RADIUS = 96.0;
    private static final SoundEvent IMPACT_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_impact"));
    private static final SoundEvent FIRE_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_fire"));
    private static final SoundEvent PICKUP_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_pickup"));
    private static final SoundEvent UNFOLD_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_unfold"));
    private static final SoundEvent CAGE_FORGE_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_cage_forge"));
    private static final SoundEvent METEOR_IGNITE_SFX = SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath("godwand", "dominion_meteor_ignite"));

    private record DroppedBlock(BlockPos pos, BlockState state) {}
    private record RecallSnapshot(ResourceKey<Level> dimension, long deactivatedAtTick, boolean died, List<DroppedBlock> blocks) {}
    private record QueuedShot(BlockState state, double sideOffset, double upOffset, double fwdOffset, int delayTicks) {}

    private static final class PlayerState {
        BlockDominionRules.Mode mode = BlockDominionRules.Mode.OFF;
        final List<BlockState> reserve = new ArrayList<>();
        boolean conjuredReserve;
        boolean stowed;
        boolean hiddenInCutscene;
        boolean resumeFlightAfterCutscene;
        int pausedWingFlightTicks;
        boolean volleyCharging;
        int volleyChargeTicks;
        boolean volleyAerial;
        boolean rapidFiring;
        int rapidShotsFired;
        int nextRapidFireTick;
        long postParryInvulnUntil = -1;
        float postParryBlockedAmount = 0.0f;
        long lastHeartbeatTick = -1;
        int volleySilenceLeft;
        BlockDominionBrain.FormationKind formation = BlockDominionBrain.FormationKind.IDLE;
        Vec3 threatPrimary = new Vec3(0, 0, 1);
        Vec3 threatSecondary = Vec3.ZERO;
        boolean wingFlying;
        boolean wingBoosting;
        boolean wingGlideMode;
        boolean airStairsActive;
        boolean stairAscending;
        boolean rainingOverhead;
        boolean liquidStrideActive;
        boolean sovereignPerchActive;
        boolean meteorDiveActive;
        int wingFlightTicks;
        int hoverIdleTicks;
        int meteorDiveTicks;
        int meteorDiveTier;
        double meteorDiveStartY = Double.NaN;
        long stairAscendUntil = -1000;
        int flightForward;
        int flightStrafe;
        int flightVertical;
        boolean flightBoostInput;
        boolean boostHeldBack;
        long lastFlightPacketTick = -1000;
        long lastStepEventTick = -1000;
        long lastPickupTick = -1000;
        long lastSurgeTick = -1000;
        long lastCageTick = -1000;
        long lastPillarTick = -1000;
        long lastParryFxTick = -100;
        long safeFallUntil = -1;
        Vec3 flightVel = Vec3.ZERO;
        ActivePillar activePillar;
        final List<ActiveCage> activeCages = new ArrayList<>();
        final List<SeismicWave> seismicWaves = new ArrayList<>();
        final ArrayDeque<QueuedShot> volleyQueue = new ArrayDeque<>();
        final Map<Integer, Long> wingSlashCooldowns = new HashMap<>();
        RecallSnapshot recall;
    }

    /** Temporary rising Sky Pillar (2x Shift, up to 48 blocks) for escaping mobs or launching straight into Block Wings! */
    private static final class ActivePillar {
        final List<BlockState> blocks = new ArrayList<>();
        final ResourceKey<Level> dimension;
        final double baseX, baseY, baseZ;
        final int maxBlocks;
        final long startTick;
        double height;
        boolean rising = true;
        long stoppedAtTick = -1;
        int awayTicks;

        ActivePillar(ResourceKey<Level> dimension, double baseX, double baseY, double baseZ, int maxBlocks, long startTick) {
            this.dimension = dimension;
            this.baseX = baseX;
            this.baseY = baseY;
            this.baseZ = baseZ;
            this.maxBlocks = maxBlocks;
            this.startTick = startTick;
            this.height = 0.0;
        }
    }

    /** Rolling real-terrain aftershock wave that rips actual ground blocks & trees skyward via SpatialDisplacementManager. */
    private static final class SeismicWave {
        final ResourceKey<Level> dimension;
        final Vec3 center;
        final double minRadius;
        final double maxRadius;
        final double waveSpeed;
        final double strength;
        final int maxBlocks;
        final Set<Long> visitedCols = new HashSet<>();
        double currentRadius;
        int displacedCount;

        SeismicWave(ResourceKey<Level> dimension, Vec3 center, double minRadius, double maxRadius,
                    double waveSpeed, double strength, int maxBlocks) {
            this.dimension = dimension;
            this.center = center;
            this.minRadius = minRadius;
            this.maxRadius = maxRadius;
            this.waveSpeed = waveSpeed;
            this.strength = strength;
            this.maxBlocks = maxBlocks;
            this.currentRadius = minRadius;
        }
    }

    private static final class ActiveCage {
        final int targetId;
        final List<BlockState> blocks;
        final Vec3 anchor;
        final long startTick;
        long endTick;
        final ResourceKey<Level> dimension;
        boolean impaled;
        long impaleTick = -1;
        boolean victimKilled;

        ActiveCage(int targetId, List<BlockState> blocks, Vec3 anchor, long startTick, long endTick, ResourceKey<Level> dimension) {
            this.targetId = targetId;
            this.blocks = blocks;
            this.anchor = anchor;
            this.startTick = startTick;
            this.endTick = endTick;
            this.dimension = dimension;
        }
    }

    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> AUTO_DEFENSE_PREF = new ConcurrentHashMap<>();
    private static final Map<Projectile, Boolean> DEFLECTED_PROJECTILES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final ThreadLocal<UUID> SELF_DAMAGE_CASTER = new ThreadLocal<>();
    private static final ThreadLocal<UUID> SHIELD_BREAK_BYPASS = new ThreadLocal<>();
    private static final BlockState[] SAFE_CONJURE_PALETTE = {
            Blocks.STONE.defaultBlockState(),
            Blocks.DEEPSLATE.defaultBlockState(),
            Blocks.COBBLESTONE.defaultBlockState(),
            Blocks.ANDESITE.defaultBlockState(),
            Blocks.SMOOTH_BASALT.defaultBlockState(),
            Blocks.TUFF.defaultBlockState()
    };

    private BlockDominionManager() {}

    /** True when Block Dominion is allowed to break, lift, steal, or place real world blocks. */
    static boolean canModifyTerrain() {
        var cfg = GodWandConfig.SERVER;
        return cfg.terrain(cfg.blockDominionTerrainDamage);
    }

    private static boolean isCopyableVisualBlock(ServerLevel world, BlockPos pos) {
        if (pos == null || !world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) return false;
        BlockState state = world.getBlockState(pos);
        return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                && state.isCollisionShapeFullBlock(world, pos);
    }

    private static BlockState conjurePaletteBlock(ServerLevel world, BlockPos near, int index) {
        if (world != null && near != null) {
            for (int dy = 0; dy >= -4; dy--) {
                BlockPos p = near.offset(0, dy, 0);
                if (isCopyableVisualBlock(world, p)) return world.getBlockState(p);
            }
        }
        return SAFE_CONJURE_PALETTE[Math.floorMod(index, SAFE_CONJURE_PALETTE.length)];
    }

    private static PlayerState stateOf(UUID id) {
        return STATES.computeIfAbsent(id, k -> new PlayerState());
    }

    public static BlockDominionRules.Mode getMode(Player player) {
        if (player == null) return BlockDominionRules.Mode.OFF;
        PlayerState state = STATES.get(player.getUUID());
        return state == null ? BlockDominionRules.Mode.OFF : state.mode;
    }

    public static boolean isActive(Player player) {
        return getMode(player) != BlockDominionRules.Mode.OFF;
    }

    /** True when Block Dominion Auto-Defense is enabled in player preferences (used while Block Wings flight is active). */
    public static boolean isAutoDefenseEnabled(Player player) {
        if (player == null) return true;
        return AUTO_DEFENSE_PREF.getOrDefault(player.getUUID(), Boolean.TRUE);
    }

    /** True when auto-defense should actively defend {@code player}: always on foot, or while flying if enabled. */
    static boolean isAutoDefenseActive(Player player, PlayerState st) {
        return BlockDominionRules.isAutoDefenseActive(st != null && st.wingFlying, isAutoDefenseEnabled(player));
    }

    /** Updates the player's Block Dominion Auto-Defense preference and immediately syncs formation state. */
    public static void setAutoDefense(ServerPlayer player, boolean enabled) {
        if (player == null) return;
        AUTO_DEFENSE_PREF.put(player.getUUID(), enabled);
        PlayerState st = STATES.get(player.getUUID());
        if (st != null && st.mode != BlockDominionRules.Mode.OFF) {
            if (!enabled && st.wingFlying && st.formation.isShield()) {
                st.formation = st.wingBoosting
                        ? BlockDominionBrain.FormationKind.WINGS_BOOST
                        : BlockDominionBrain.FormationKind.WINGS_HOVER;
                st.threatSecondary = Vec3.ZERO;
            }
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
        }
    }

    public static int reserveCount(Player player) {
        if (player == null) return 0;
        PlayerState state = STATES.get(player.getUUID());
        return state == null ? 0 : state.reserve.size();
    }

    public static boolean isWingFlying(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.wingFlying;
    }

    public static boolean isMeteorDiving(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.wingFlying && state.meteorDiveActive;
    }

    public static int meteorDiveTier(Player player) {
        if (player == null) return 0;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.wingFlying ? state.meteorDiveTier : 0;
    }

    public static boolean isAirStairsActive(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.airStairsActive;
    }

    public static boolean isGlideMode(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.wingGlideMode;
    }

    public static boolean isUmbrellaActive(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.formation == BlockDominionBrain.FormationKind.RAIN_UMBRELLA;
    }

    public static boolean isLiquidStrideActive(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.liquidStrideActive;
    }

    private static volatile int clientPerchedPillarEntityId = -1;
    private static volatile int clientElytraSuppressedEntityId = -1;
    private static volatile int clientWingFlyingEntityId = -1;

    public static void setClientPerchedOnPillar(int entityId) { clientPerchedPillarEntityId = entityId; }
    public static boolean isClientPerchedOnPillar(int entityId) { return entityId >= 0 && clientPerchedPillarEntityId == entityId; }
    public static void setClientElytraSuppressed(int entityId) { clientElytraSuppressedEntityId = entityId; }
    public static boolean isClientElytraSuppressed(int entityId) { return entityId >= 0 && clientElytraSuppressedEntityId == entityId; }
    public static void setClientWingFlying(int entityId) { clientWingFlyingEntityId = entityId; }
    public static boolean isClientWingFlying(int entityId) { return entityId >= 0 && clientWingFlyingEntityId == entityId; }

    public static boolean isSovereignPerchActive(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && state.formation == BlockDominionBrain.FormationKind.SOVEREIGN_PERCH;
    }

    public static boolean hasActivePillar(ServerPlayer player) {
        if (player == null) return false;
        PlayerState st = STATES.get(player.getUUID());
        return st != null && st.activePillar != null;
    }

    public static boolean isPerchedOnPillar(ServerPlayer player) {
        if (player == null) return false;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.activePillar == null || st.activePillar.rising || st.wingFlying) return false;
        double dx = player.getX() - st.activePillar.baseX;
        double dz = player.getZ() - st.activePillar.baseZ;
        double topY = st.activePillar.baseY + st.activePillar.height;
        return dx * dx + dz * dz <= 1.25 * 1.25 && player.getY() >= topY - 1.15 && player.getY() <= topY + 0.65;
    }

    public static boolean shouldSuppressElytraServer(ServerPlayer player) {
        if (player == null) return false;
        return isWingFlying(player) || hasActivePillar(player)
                || AtomicManager.movementLocked(player)
                || FugaManager.movementLocked(player)
                || SilentGateManager.movementLocked(player)
                || SwordRainManager.movementLocked(player)
                || BlueRedManager.movementLocked(player);
    }

    public static boolean hasActiveCage(Player player) {
        if (player == null) return false;
        PlayerState state = STATES.get(player.getUUID());
        return state != null && !state.activeCages.isEmpty();
    }

    public static int activeCageCount(Player player) {
        if (player == null) return 0;
        PlayerState state = STATES.get(player.getUUID());
        return state == null ? 0 : state.activeCages.size();
    }

    /** Switches Block Wings between Hover (free 3D levitation) and Glide (Elytra aerodynamic gliding + rocket boost). */
    public static void setFlightStyle(ServerPlayer player, boolean glide) {
        if (player == null) return;
        PlayerState st = stateOf(player.getUUID());
        st.wingGlideMode = glide;
        if (st.wingFlying && glide && st.flightVel.lengthSqr() < 0.25) {
            st.flightVel = player.getViewVector(1.0f).normalize().scale(0.65);
            player.setDeltaMovement(st.flightVel);
            player.hurtMarked = true;
        }
        if (st.mode != BlockDominionRules.Mode.OFF) {
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.25, player.getZ(), 0);
        }
    }

    static boolean gliding(Player player) { return isWingFlying(player) && isGlideMode(player); }

    static boolean boosting(Player player) {
        PlayerState st = STATES.get(player.getUUID());
        return st != null && st.wingFlying && st.wingBoosting;
    }

    /** Back to Hover, as the player would switch. The wings stay open. */
    static boolean stopGlide(ServerPlayer player) {
        if (!gliding(player)) return false;
        setFlightStyle(player, false);
        return true;
    }

    /** Ends the boost. The key the player still holds does not bring it back; the client learns that from the sync. */
    static boolean stopBoost(ServerPlayer player) {
        if (!boosting(player)) return false;
        PlayerState st = stateOf(player.getUUID());
        st.boostHeldBack = true;
        st.wingBoosting = false;
        sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.25, player.getZ(), 0);
        return true;
    }

    public static void toggleFlightStyle(ServerPlayer player) {
        if (player == null) return;
        setFlightStyle(player, !isGlideMode(player));
    }

    /** Programmatically engages or disengages Block Wings free flight (also used by double-tap Space and QA). */
    public static boolean setWingFlight(ServerPlayer player, boolean enable) {
        return setWingFlight(player, enable, true);
    }

    /** @param ask false when the take-off is already paid for: after a cutscene, or asked before the pillar was recalled */
    private static boolean setWingFlight(ServerPlayer player, boolean enable, boolean ask) {
        if (player == null) return false;
        PlayerState st = stateOf(player.getUUID());
        if (enable) {
            if (st.mode != BlockDominionRules.Mode.MANUAL
                    || st.reserve.size() < BlockDominionRules.MIN_FLIGHT_BLOCKS
                    || st.hiddenInCutscene || !player.isAlive() || player.isSpectator()) {
                return false;
            }
            if (st.wingFlying) return true;
            if (!SkillCooldowns.ready(player, GodWandItem.MODE_BLOCK_DOMINION)) return false;
            if (ask && !SpellCasts.allow(player, net.godwand.api.SpellMove.BLOCK_WINGS)) return false;
            st.wingFlying = true;
            st.wingFlightTicks = 0;
            st.wingBoosting = false;
            st.airStairsActive = false;
            Vec3 cur = player.getDeltaMovement();
            st.flightVel = new Vec3(cur.x, Math.max(0.32, cur.y + 0.22), cur.z);
            if (player.getAbilities().flying) {
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
            player.setNoGravity(true);
            if (player.isFallFlying()) player.stopFallFlying();
            if (player.isSwimming()) player.setSwimming(false);
            player.fallDistance = 0.0f;
            player.setDeltaMovement(st.flightVel);
            player.hurtMarked = true;
            Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.06f, 6));
            st.formation = BlockDominionBrain.FormationKind.WINGS_HOVER;
            sync(player, st, BlockDominionRules.EVENT_FLIGHT_START, player.getX(), player.getY() + 1.25, player.getZ(), 0);
            return true;
        } else {
            if (!st.wingFlying) return false;
            stopWingFlightInternal(player, st, true);
            return true;
        }
    }

    /** Updates desired 3D wing-flight control axes (used by client input packets and automated QA). */
    public static void setFlightControls(ServerPlayer player, int forward, int strafe, int vertical, boolean boost, boolean fromClientPacket) {
        if (player == null) return;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || !st.wingFlying) return;
        st.flightForward = Mth.clamp(forward, -1, 1);
        st.flightStrafe = Mth.clamp(strafe, -1, 1);
        st.flightVertical = Mth.clamp(vertical, -1, 1);
        st.flightBoostInput = boost;
        if (st.boostHeldBack && !boost && !(st.wingGlideMode && vertical > 0)) {
            st.boostHeldBack = false;
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.25, player.getZ(), 0);
        }
        if (fromClientPacket) {
            st.lastFlightPacketTick = player.serverLevel().getGameTime();
        }
    }

    /**
     * Multi-Tier Meteor Strike Dive Impact (Tier I -> Tier II Inferno Comet -> Tier III CATACLYSM):
     * Slams down like an extinction asteroid with zero fall damage, unleashing tier-scaled seismic AoE devastation,
     * fiery radial launch, and (when terrain damage is enabled) a scorched, smoldering volcanic impact crater!
     */
    private static void detonateMeteorStrike(ServerLevel world, ServerPlayer player, PlayerState st,
                                             Vec3 landVel, int tier, float charge) {
        int t = Mth.clamp(tier, 1, 3);
        player.setDeltaMovement(landVel.x * 0.12, 0.0, landVel.z * 0.12);
        player.fallDistance = 0.0f;
        player.hurtMarked = true;

        Vec3 impactPos = player.position();
        // Consume orbiting blocks scaled by Meteor Tier (Tier I ~25%, Tier II ~55%, Tier III CATACLYSM = 100% ALL blocks!)
        int reserveBefore = st.reserve.size();
        int blockCost = BlockDominionRules.meteorBlockCost(t, reserveBefore);
        boolean wasConjured = st.conjuredReserve;
        BlockState primaryMat = st.reserve.isEmpty() ? Blocks.DEEPSLATE.defaultBlockState() : st.reserve.get(st.reserve.size() - 1);
        List<BlockState> spentBlocks = new ArrayList<>(blockCost);
        for (int c = 0; c < blockCost && !st.reserve.isEmpty(); c++) {
            spentBlocks.add(st.reserve.remove(st.reserve.size() - 1));
        }
        if (st.reserve.isEmpty()) st.conjuredReserve = false;

        double radius = switch (t) {
            case 3 -> Mth.lerp(charge, 16.5, BlockDominionRules.METEOR_STRIKE_MAX_RADIUS);
            case 2 -> Mth.lerp(charge, 11.2, 13.8);
            default -> Mth.lerp(charge, BlockDominionRules.METEOR_STRIKE_MIN_RADIUS, 8.2);
        };
        var cfg = GodWandConfig.SERVER;
        float baseDmg = BlockDominionRules.meteorStrikeBaseDamage(
                t, charge, reserveBefore, cfg.blockDominionDamage, cfg.damageMultiplier);
        int igniteSecs = t == 3 ? 6 : (t == 2 ? 4 : 3);

        UUID previousSelf = SELF_DAMAGE_CASTER.get();
        SELF_DAMAGE_CASTER.set(player.getUUID());
        try {
            AABB aoe = new AABB(impactPos, impactPos).inflate(radius, 4.5 + t * 1.5, radius);
            SpellDamage.hurtExtras(world, aoe, world.damageSources().fallingBlock(player),
                    e -> {
                        double d = SpellDamage.distanceToBox(e, impactPos);
                        return d <= radius ? 2.0 * Math.max(baseDmg * 0.35, (1.0 - d / radius) * baseDmg) : 0.0;
                    });
            for (LivingEntity entity : SpellDamage.collectLivingTargets(world, aoe,
                    e -> e.isAlive() && !SpellDamage.isCaster(e, player) && SpellDamage.affects(e, player))) {
                double dist = SpellDamage.distanceToBox(entity, impactPos);
                if (dist <= radius) {
                    double falloff = Math.max(t == 3 ? 0.45 : 0.35, 1.0 - dist / radius);
                    float dmg = (float) (baseDmg * falloff) * (entity instanceof Mob ? 1.5f : 1.0f);
                    SpellDamage.hurt(entity, world.damageSources().fallingBlock(player), dmg);
                    entity.igniteForSeconds(igniteSecs);
                    Vec3 out = entity.position().subtract(impactPos);
                    Vec3 horiz = new Vec3(out.x, 0, out.z);
                    Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
                    double push = (1.05 + t * 0.55) * falloff;
                    if (!KiServer.unmoved(entity, player)) {
                    entity.setDeltaMovement(entity.getDeltaMovement().add(dir.scale(push)).add(0, 0.55 + t * 0.28, 0));
                    entity.hurtMarked = true;
                    }
                }
            }
        } finally {
            if (previousSelf == null) SELF_DAMAGE_CASTER.remove();
            else SELF_DAMAGE_CASTER.set(previousSelf);
        }

        // Tier-scaled volcanic crater + rim block scatter (no seismic ground-heave blocks so landing never traps/noclips)
        double craterR = t == 3 ? (8.4 + charge * 1.0) : (t == 2 ? (4.8 + charge * 0.8) : 2.9);
        if (canModifyTerrain()) {
            carveVolcanicCrater(world, impactPos, craterR, t, player);
            if (!wasConjured && !spentBlocks.isEmpty()) {
                scatterMeteorWingBlocks(world, impactPos, craterR, t, spentBlocks);
            }
        } else if (!spentBlocks.isEmpty()) {
            int bursts = Math.min(spentBlocks.size(), t >= 3 ? 16 : (t == 2 ? 10 : 5));
            for (int b = 0; b < bursts; b++) {
                double ang = (Math.PI * 2.0 * b) / bursts;
                double dist = craterR + 1.2 + (b % 3) * 0.9;
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, spentBlocks.get(b)),
                        impactPos.x + Math.cos(ang) * dist, impactPos.y + 0.5, impactPos.z + Math.sin(ang) * dist,
                        6, 0.25, 0.2, 0.25, 0.14);
            }
        }

        BlockState groundState = world.getBlockState(player.blockPosition().below());
        if (groundState.isAir()) {
            groundState = primaryMat;
        }
        // Clean radial debris & fiery ember ring (zero boxy multi-square vanilla explosion clouds!)
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                impactPos.x, impactPos.y + 0.3, impactPos.z, 40 * t, 1.4 * t, 0.45 * t, 1.4 * t, 0.36 + t * 0.08);
        world.sendParticles(ParticleTypes.FLAME, impactPos.x, impactPos.y + 0.3, impactPos.z,
                34 * t, 1.3 * t, 0.4 * t, 1.3 * t, 0.22 + t * 0.08);
        world.sendParticles(ParticleTypes.LAVA, impactPos.x, impactPos.y + 0.4, impactPos.z,
                16 * t, 1.2 * t, 0.35 * t, 1.2 * t, 0.12);
        world.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, impactPos.x, impactPos.y + 0.4, impactPos.z,
                18 * t, 1.4 * t, 0.45 * t, 1.4 * t, 0.08 + t * 0.03);

        Services.NETWORK.sendToNearby(world, impactPos, SYNC_RADIUS,
                new CannonPressurePayload(impactPos.add(0, 0.2, 0), new Vec3(0, -1, 0), t >= 2 ? 3 : 2, new Vec3(0, 1, 0)));
        Services.NETWORK.sendToNearby(world, impactPos, 64.0, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, impactPos.x, impactPos.y, impactPos.z,
                t == 3 ? 0.96f : (t == 2 ? 0.78f : 0.58f), t == 3 ? 24 : (t == 2 ? 18 : 14)));
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_FOV_PUNCH, impactPos.x, impactPos.y, impactPos.z,
                t == 3 ? 1.18f : (t == 2 ? 1.12f : 1.07f), t == 3 ? 12 : 9));

        // Thunderous earth-shattering ground detonation layered with client Cataclysm explosion!
        world.playSound(null, impactPos.x, impactPos.y, impactPos.z,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.45f + t * 0.50f, 0.68f - t * 0.06f);
        if (t >= 2) {
            world.playSound(null, impactPos.x, impactPos.y, impactPos.z,
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.55f + t * 0.45f, 0.72f - t * 0.06f);
        }
    }

    /**
     * Carves a clean, perfectly circular hemispherical volcanic asteroid crater (no blocky jagged corners!),
     * scorching exposed crater floor blocks into magma/basalt and scattering embers/fire on Tier II & Tier III!
     */
    private static void carveVolcanicCrater(ServerLevel world, Vec3 center, double radius, int tier, Entity owner) {
        int r = Mth.ceil(radius);
        int maxDepth = Mth.ceil(radius * 0.68);
        BlockPos origin = BlockPos.containing(center.x, center.y - 0.35, center.z);
        boolean removedDisplacement = false;
        java.util.Random rng = new java.util.Random(world.getGameTime() * 31L + origin.asLong());

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double hDist = Math.sqrt(dx * dx + dz * dz);
                if (hDist > radius + 0.8) continue;
                for (int dy = 2; dy >= -maxDepth; dy--) {
                    // Clean true ellipsoid bowl (strictly circular in XZ, smoothly rounded bowl bottom!)
                    double ny = dy < 0 ? (dy / 0.68) : (dy * 0.90);
                    double dist = Math.sqrt(dx * dx + ny * ny + dz * dz);
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) continue;
                    BlockState st = world.getBlockState(pos);
                    if (st.isAir() || st.getDestroySpeed(world, pos) < 0 || st.is(Blocks.DRAGON_EGG) || world.getBlockEntity(pos) != null) continue;
                    if (dist <= radius) {
                        if (SpatialDisplacementManager.getActiveRecord(world.dimension(), pos) != null) {
                            SpatialDisplacementManager.removeActiveRecord(world.dimension(), pos);
                            removedDisplacement = true;
                        }
                        // Use silent setBlock instead of destroyBlock so 2,000+ block-break levelEvents NEVER saturate OpenAL & mute the explosion!
                        world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                    } else if (tier >= 2 && dist <= radius + 1.15 && dy <= 0 && st.getFluidState().isEmpty()) {
                        // Scorch the circular crater bowl crust into glowing Magma / Basalt on Tier II & Tier III!
                        if (SpatialDisplacementManager.getActiveRecord(world.dimension(), pos) == null) {
                            double roll = rng.nextDouble();
                            if (roll < (tier == 3 ? 0.26 : 0.15)) {
                                world.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                            } else if (roll < (tier == 3 ? 0.46 : 0.28)) {
                                world.setBlock(pos, Blocks.BASALT.defaultBlockState(), Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
                // Scatter burning fire pockets strictly inside the circular crater rim on Tier II & Tier III!
                if (tier >= 2 && hDist <= radius - 0.5 && rng.nextDouble() < (tier == 3 ? 0.22 : 0.11)) {
                    for (int dy = 2; dy >= -maxDepth - 1; dy--) {
                        BlockPos firePos = origin.offset(dx, dy, dz);
                        BlockPos below = firePos.below();
                        if (!world.isInWorldBounds(firePos) || !world.isInWorldBounds(below) || !world.hasChunkAt(firePos)) continue;
                        if (world.getBlockState(firePos).isAir() && world.getBlockState(below).isSolidRender(world, below)) {
                            world.setBlock(firePos, Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
                            break;
                        }
                    }
                }
            }
        }
        if (removedDisplacement) DisplacementPersistentState.getServerState(world).setDirty();
    }

    /**
     * Scatters a subset of spent wing/reserve blocks onto exposed solid ground around the Meteor Dive crater rim.
     * Strictly gated by {@link #canModifyTerrain()}, protects BlockEntities and {@link Blocks#DRAGON_EGG},
     * and never force-loads unloaded chunks.
     */
    static int scatterMeteorWingBlocks(ServerLevel world, Vec3 impactPos, double craterR, int tier, List<BlockState> spentBlocks) {
        if (!canModifyTerrain() || world == null || impactPos == null || spentBlocks == null || spentBlocks.isEmpty()) {
            return 0;
        }
        int targetCount = BlockDominionRules.meteorScatterCount(tier, spentBlocks.size());
        if (targetCount <= 0) return 0;

        Random rng = new Random(world.getGameTime() * 31L + BlockPos.containing(impactPos).asLong());
        double minRim = Math.max(1.5, craterR - 0.5);
        double maxRim = craterR + 3.6 + tier * 1.0;
        double baseAngle = rng.nextDouble() * Math.PI * 2.0;
        int attempts = targetCount * 3;
        int placed = 0;
        int blockCursor = 0;
        List<BlockPos> placedPositions = new ArrayList<>(targetCount);

        for (int a = 0; a < attempts && placed < targetCount && blockCursor < spentBlocks.size(); a++) {
            double angle = baseAngle + (Math.PI * 2.0 * a) / attempts + (rng.nextDouble() - 0.5) * 0.35;
            double dist = Mth.lerp(rng.nextDouble(), minRim, maxRim);
            int tx = Mth.floor(impactPos.x + Math.cos(angle) * dist);
            int tz = Mth.floor(impactPos.z + Math.sin(angle) * dist);
            if (!world.getChunkSource().hasChunk(tx >> 4, tz >> 4)) continue;

            int groundY = findLocalSurfaceY(world, tx, tz, Mth.floor(impactPos.y), 6, 9);
            if (groundY == Integer.MIN_VALUE) continue;

            BlockPos placePos = new BlockPos(tx, groundY + 1, tz);
            if (!world.isInWorldBounds(placePos) || !world.hasChunkAt(placePos)) continue;
            if (SpatialDisplacementManager.isPositionDisplaced(world.dimension(), placePos)
                    || SpatialDisplacementManager.isPositionDisplaced(world.dimension(), placePos.below())) {
                continue;
            }
            boolean tooClose = false;
            for (BlockPos prev : placedPositions) {
                if (prev.distSqr(placePos) < 2.25) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;

            BlockState atPlace = world.getBlockState(placePos);
            boolean replaceable = atPlace.isAir() || (atPlace.canBeReplaced() && atPlace.getFluidState().isEmpty());
            if (!replaceable || atPlace.hasBlockEntity() || world.getBlockEntity(placePos) != null || atPlace.is(Blocks.DRAGON_EGG)) {
                continue;
            }

            BlockState mat = null;
            while (blockCursor < spentBlocks.size()) {
                BlockState candidate = spentBlocks.get(blockCursor++);
                if (candidate != null && !candidate.isAir() && candidate.getFluidState().isEmpty()
                        && !candidate.hasBlockEntity() && !candidate.is(Blocks.DRAGON_EGG)) {
                    mat = candidate;
                    break;
                }
            }
            if (mat == null) break;

            if (world.setBlock(placePos, mat, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                placedPositions.add(placePos);
                placed++;
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, mat),
                        placePos.getX() + 0.5, placePos.getY() + 0.45, placePos.getZ() + 0.5,
                        6, 0.28, 0.22, 0.28, 0.10);
                if (tier >= 2) {
                    world.sendParticles(ParticleTypes.FLAME,
                            placePos.getX() + 0.5, placePos.getY() + 0.65, placePos.getZ() + 0.5,
                            3, 0.20, 0.15, 0.20, 0.03);
                }
            }
        }
        return placed;
    }

    /** Queues a rolling real-terrain aftershock wave that temporarily lifts actual ground & trees into the air. */
    private static void startSeismicWave(PlayerState st, ServerLevel world, Vec3 center,
                                         double minRadius, double maxRadius, double waveSpeed, double strength, int maxBlocks) {
        if (st.seismicWaves.size() >= 3) st.seismicWaves.remove(0);
        SeismicWave wave = new SeismicWave(world.dimension(), center, minRadius, maxRadius, waveSpeed, strength, maxBlocks);
        st.seismicWaves.add(wave);
        // Kick off the innermost ring immediately on touchdown tick so there is zero frame delay!
        advanceSeismicWave(world, wave, null);
    }

    private static void tickSeismicWaves(ServerPlayer player, PlayerState st, ServerLevel world) {
        if (!canModifyTerrain()) {
            st.seismicWaves.clear();
            return;
        }
        Iterator<SeismicWave> it = st.seismicWaves.iterator();
        while (it.hasNext()) {
            SeismicWave wave = it.next();
            if (!world.dimension().equals(wave.dimension)) {
                it.remove();
                continue;
            }
            if (advanceSeismicWave(world, wave, player.getUUID())) {
                it.remove();
            }
        }
    }

    /** Advances one tick of a rolling seismic wave; returns true when the wave finishes. */
    private static boolean advanceSeismicWave(ServerLevel world, SeismicWave wave, UUID ownerUuid) {
        double prevR = wave.currentRadius;
        double nextR = Math.min(wave.maxRadius, prevR + wave.waveSpeed);
        wave.currentRadius = nextR;

        int cx = Mth.floor(wave.center.x);
        int cz = Mth.floor(wave.center.z);
        int scanR = Mth.ceil(nextR) + 1;
        int minY = world.getMinBuildHeight() + 1;
        int maxY = world.getMaxBuildHeight() - 1;

        for (int dx = -scanR; dx <= scanR && wave.displacedCount < wave.maxBlocks; dx++) {
            for (int dz = -scanR; dz <= scanR && wave.displacedCount < wave.maxBlocks; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist < wave.minRadius || dist < prevR - 0.15 || dist > nextR) continue;
                int bx = cx + dx;
                int bz = cz + dz;
                long colKey = (((long) bx) << 32) | (bz & 0xffffffffL);
                if (!wave.visitedCols.add(colKey)) continue;
                if (!world.getChunkSource().hasChunk(bx >> 4, bz >> 4)) continue;

                int groundY = findLocalSurfaceY(world, bx, bz, Mth.floor(wave.center.y), 5, 7);
                if (groundY == Integer.MIN_VALUE) continue;

                int topY = groundY;
                int maxTreeY = Math.min(maxY, groundY + 6);
                for (int y = groundY + 1; y <= maxTreeY; y++) {
                    BlockState aboveSt = world.getBlockState(new BlockPos(bx, y, bz));
                    if (aboveSt.isAir() || !aboveSt.getFluidState().isEmpty()) break;
                    topY = y;
                }
                int botY = Math.max(minY, groundY - 1);
                if (topY < botY) continue;

                double radialFrac = Mth.clamp((dist - wave.minRadius) / Math.max(1.0, wave.maxRadius - wave.minRadius), 0.0, 1.0);
                double ang = Math.atan2(dz, dx);
                Vec3 radial = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
                // Cohesive tectonic slab variation so adjacent blocks rise in natural fractured plates!
                double plate = 0.82 + 0.34 * Math.sin(ang * 5.0 + wave.center.x * 0.25) * Math.cos(dist * 0.65);
                float liftY = (float) (Mth.lerp(radialFrac, 3.25, 0.95) * wave.strength * plate);
                float outDist = (float) (Mth.lerp(radialFrac, 0.48, 0.16) * wave.strength);
                Vector3f disp = new Vector3f((float) (radial.x * outDist), liftY, (float) (radial.z * outDist));

                int colHeight = topY - botY + 1;
                float tiltDeg = (float) Mth.lerp(radialFrac, colHeight > 2 ? 12.0 : 28.0, colHeight > 2 ? 5.0 : 10.0);
                Vector3f tiltAxis = new Vector3f((float) -radial.z, 0.0f, (float) radial.x);
                if (tiltAxis.lengthSquared() < 1e-4f) tiltAxis.set(1f, 0f, 0f);
                else tiltAxis.normalize();
                Quaternionf rot = new Quaternionf().rotationAxis((float) Math.toRadians(tiltDeg), tiltAxis);
                int lifetime = (int) Mth.lerp(radialFrac, 22.0, 15.0);

                // Displace TOP-DOWN so attached grass/flowers/leaves/logs lift safely BEFORE the earth block beneath!
                boolean liftedAny = false;
                BlockState sampleForDust = null;
                for (int y = topY; y >= botY && wave.displacedCount < wave.maxBlocks; y--) {
                    BlockPos pos = new BlockPos(bx, y, bz);
                    BlockState st = world.getBlockState(pos);
                    if (st.isAir() || !st.getFluidState().isEmpty() || world.getBlockEntity(pos) != null) continue;
                    if (!SpatialDisplacementManager.canDisplace(world, pos, st)) continue;
                    SpatialDisplacementManager.displaceBlock(world, pos, new Vector3f(disp), new Quaternionf(rot),
                            new Vector3f(1.0f, 1.0f, 1.0f), lifetime, -1, true,
                            DisplacedBlockRecord.DisplacementMode.TIMED_LIFECYCLE, ownerUuid, null, 0.0);
                    wave.displacedCount++;
                    liftedAny = true;
                    if (sampleForDust == null) sampleForDust = st;
                }
                if (liftedAny && sampleForDust != null && ((bx + bz) & 3) == 0) {
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, sampleForDust),
                            bx + 0.5, botY + 0.85, bz + 0.5, 4, 0.30, 0.18, 0.30, 0.14);
                }
            }
        }
        return nextR >= wave.maxRadius - 1e-4 || wave.displacedCount >= wave.maxBlocks;
    }

    /**
     * Finds the local solid ground block Y near {@code refY} (works in the Nether, End, and caves where Heightmap hits the roof).
     * Returns {@code Integer.MIN_VALUE} if no exposed solid floor exists in {@code [refY - down, refY + up]}.
     */
    private static int findLocalSurfaceY(ServerLevel world, int bx, int bz, int refY, int up, int down) {
        int lo = Math.max(world.getMinBuildHeight() + 1, refY - down);
        int hi = Math.min(world.getMaxBuildHeight() - 2, refY + up);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = hi; y >= lo; y--) {
            cursor.set(bx, y, bz);
            BlockState st = world.getBlockState(cursor);
            if (st.isAir() || !st.getFluidState().isEmpty() || !st.isCollisionShapeFullBlock(world, cursor)) continue;
            cursor.set(bx, y + 1, bz);
            BlockState above = world.getBlockState(cursor);
            if (above.isAir() || !above.isCollisionShapeFullBlock(world, cursor)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isExposedBlock(ServerLevel world, BlockPos pos) {
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            BlockPos adj = pos.relative(dir);
            if (!world.isInWorldBounds(adj)) return true;
            if (!world.hasChunkAt(adj)) continue;
            BlockState adjState = world.getBlockState(adj);
            if (adjState.isAir() || !adjState.isCollisionShapeFullBlock(world, adj)) {
                return true;
            }
        }
        return false;
    }

    private static void startWingCooldown(ServerPlayer player, net.godwand.api.SpellMove move) {
        int cd = GodWandConfig.skillCooldownTicks(GodWandItem.MODE_BLOCK_DOMINION, 1);
        if (cd > 0) {
            SkillCooldowns.start(player, GodWandItem.MODE_BLOCK_DOMINION, SpellCasts.cooldown(player, move, cd));
        }
    }

    private static void stopWingFlightInternal(ServerPlayer player, PlayerState st, boolean broadcast) {
        if (!st.wingFlying) return;
        st.wingFlying = false;
        st.wingFlightTicks = 0;
        st.wingBoosting = false;
        st.meteorDiveActive = false;
        st.meteorDiveTicks = 0;
        st.meteorDiveTier = 0;
        st.meteorDiveStartY = Double.NaN;
        st.flightForward = 0;
        st.flightStrafe = 0;
        st.flightVertical = 0;
        st.flightBoostInput = false;
        st.boostHeldBack = false;
        st.flightVel = Vec3.ZERO;
        player.setNoGravity(false);
        player.fallDistance = 0.0f;
        if (broadcast) {
            st.formation = st.stowed ? BlockDominionBrain.FormationKind.STOWED : BlockDominionBrain.FormationKind.IDLE;
            sync(player, st, BlockDominionRules.EVENT_FLIGHT_END, player.getX(), player.getY() + 1.25, player.getZ(), 0);
        }
    }

    public static boolean isSelfDamage(ServerPlayer player) {
        UUID caster = SELF_DAMAGE_CASTER.get();
        return caster != null && player != null && caster.equals(player.getUUID());
    }

    public static boolean holdsBlockDominion(Player player) {
        if (player == null) return false;
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(main) == GodWandItem.MODE_BLOCK_DOMINION) {
            return true;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof GodWandItem && GodWandItem.getSkillMode(off) == GodWandItem.MODE_BLOCK_DOMINION;
    }

    static boolean inCutscene(ServerPlayer player) {
        return AtomicManager.movementLocked(player)
                || FugaManager.movementLocked(player)
                || SilentGateManager.movementLocked(player)
                || SwordRainManager.movementLocked(player)
                || BlueRedManager.movementLocked(player);
    }

    static boolean isSkillInvulnerable(ServerPlayer player) {
        return AtomicManager.invulnerable(player)
                || FugaManager.invulnerable(player)
                || SilentGateManager.invulnerable(player)
                || SwordRainManager.invulnerable(player)
                || BlueRedManager.invulnerable(player)
                || KiServer.invulnerable(player)
                || net.godwand.enuma.EaServer.invulnerable(player);
    }

    private static void handleReleaseCutscene(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return;
        BlueRedManager.releaseCutscene(player);
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        boolean newHidden = inCutscene(player);
        if (st.hiddenInCutscene && !newHidden) {
            st.hiddenInCutscene = false;
            if (st.resumeFlightAfterCutscene) {
                st.resumeFlightAfterCutscene = false;
                int resumedTicks = st.pausedWingFlightTicks;
                st.pausedWingFlightTicks = 0;
                if (st.mode == BlockDominionRules.Mode.MANUAL
                        && st.reserve.size() >= BlockDominionRules.MIN_FLIGHT_BLOCKS
                        && !player.onGround()) {
                    if (setWingFlight(player, true, false)) {
                        st.wingFlightTicks = resumedTicks;
                    }
                    st.safeFallUntil = Math.max(st.safeFallUntil, st.lastHeartbeatTick + 25);
                }
            }
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.25, player.getZ(), 0);
        }
    }

    /** Handles client input packets (Shift+LMB cycle mode, LMB pickup, double-tap Space wing flight, 3D flight controls). */
    public static void handleInput(ServerPlayer player, BlockDominionInputPayload payload) {
        if (player != null && payload.action() == BlockDominionInputPayload.ACTION_RELEASE_CUTSCENE) {
            handleReleaseCutscene(player);
            return;
        }
        // The client sends its Auto-Defense preference on every join; that is a setting, not a cast, so no lock check or message.
        if (player != null && payload.action() == BlockDominionInputPayload.ACTION_SET_AUTO_DEFENSE) {
            setAutoDefense(player, payload.autoDefenseEnabled());
            return;
        }
        if (!SkillAccess.request(player, GodWandItem.MODE_BLOCK_DOMINION)) return;
        if (player == null || !player.isAlive() || player.isSpectator()) return;
        ServerLevel world = player.serverLevel();
        if (!GodWandConfig.SERVER.isDimensionAllowed(world.dimension().location().toString())) {
            player.displayClientMessage(Component.translatable("message.godwand.dimension_blocked"), true);
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_TOGGLE_FLIGHT) {
            PlayerState st = STATES.get(player.getUUID());
            if (st != null && st.wingFlying) {
                setWingFlight(player, false);
            } else if (holdsBlockDominion(player) || (st != null && st.mode == BlockDominionRules.Mode.MANUAL)) {
                // Launching into Block Wings from a Sky Pillar recalls the pillar's blocks straight into your wings
                // only when Block Dominion is off cooldown (don't drop the player off their pillar while cooling down).
                if (st != null && st.activePillar != null) {
                    if (!SkillCooldowns.ready(player, GodWandItem.MODE_BLOCK_DOMINION)) return;
                    // Asked before the recall: a refused take-off leaves the player standing on the pillar.
                    boolean takesOff = st.mode == BlockDominionRules.Mode.MANUAL && !st.hiddenInCutscene && !st.wingFlying
                            && st.reserve.size() + st.activePillar.blocks.size() >= BlockDominionRules.MIN_FLIGHT_BLOCKS;
                    if (takesOff && !SpellCasts.allow(player, net.godwand.api.SpellMove.BLOCK_WINGS)) return;
                    recallActivePillar(world, player, st, true);
                    setWingFlight(player, true, !takesOff);
                    return;
                }
                setWingFlight(player, true);
            }
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_FLIGHT_CONTROL) {
            setFlightControls(player, payload.flightForward(), payload.flightStrafe(),
                    payload.flightVertical(), payload.flightBoost(), true);
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_TOGGLE_FLIGHT_STYLE) {
            toggleFlightStyle(player);
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_STAIR_INTENT) {
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_PILLAR_JUMP) {
            jumpOffSkyPillar(player);
            return;
        }
        if (!holdsBlockDominion(player)) {
            if (payload.action() == BlockDominionInputPayload.ACTION_TOGGLE_PILLAR) {
                PlayerState st = STATES.get(player.getUUID());
                if (st != null && st.activePillar != null) {
                    toggleSkyPillar(player);
                }
            }
            return;
        }
        if (payload.action() == BlockDominionInputPayload.ACTION_CYCLE_MODE) {
            cycleMode(player);
        } else if (payload.action() == BlockDominionInputPayload.ACTION_PICKUP) {
            tryPickUpBlock(player, payload.targetPos());
        } else if (payload.action() == BlockDominionInputPayload.ACTION_EARTHEN_SURGE) {
            triggerEarthenSurge(player);
        } else if (payload.action() == BlockDominionInputPayload.ACTION_CAGE_ENTITY) {
            triggerMonolithCage(player, payload.cageEntityId());
        } else if (payload.action() == BlockDominionInputPayload.ACTION_TOGGLE_PILLAR) {
            toggleSkyPillar(player);
        }
    }

    /**
     * Sky Pillar (2x Shift): raises a temporary stone column beneath the player (up to 48 blocks) for quick escapes
     * or as a springboard straight into Block Wings!
     * - Press 2x Shift while rising to stop at any height and perch on top.
     * - Press 2x Shift while perched to recall the pillar blocks back to your orbiting reserve.
     * - Press Space to vault off the pillar, or 2x Space to recall all pillar blocks straight into Block Wings!
     */
    public static boolean toggleSkyPillar(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.mode != BlockDominionRules.Mode.MANUAL) return false;
        if (st.stowed || st.hiddenInCutscene) return false;
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();

        if (st.activePillar != null) {
            if (st.activePillar.rising) {
                stopSkyPillar(world, player, st, now, false);
            } else {
                recallActivePillar(world, player, st, true);
            }
            return true;
        }
        if (st.wingFlying || st.volleyCharging || !st.volleyQueue.isEmpty()) return false;
        if (now - st.lastPillarTick < BlockDominionRules.PILLAR_COOLDOWN_TICKS) return false;
        int maxH = BlockDominionRules.pillarMaxHeight(st.reserve.size());
        if (maxH <= 0) return false;
        if (!SpellCasts.allow(player, net.godwand.api.SpellMove.SKY_PILLAR)) return false;

        ActivePillar pillar = new ActivePillar(world.dimension(), player.getX(), player.getY(), player.getZ(), maxH, now);
        pillar.blocks.add(st.reserve.remove(st.reserve.size() - 1));
        if (st.reserve.isEmpty()) st.conjuredReserve = false;
        st.activePillar = pillar;
        st.lastPillarTick = now;
        st.safeFallUntil = now + 40;

        player.setNoGravity(true);
        player.fallDistance = 0.0f;
        player.setDeltaMovement(0.0, BlockDominionRules.PILLAR_RISE_SPEED, 0.0);
        player.hurtMarked = true;

        world.playSound(null, pillar.baseX, pillar.baseY, pillar.baseZ,
                SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 1.05f, 0.72f);
        world.playSound(null, pillar.baseX, pillar.baseY, pillar.baseZ,
                IMPACT_SFX, SoundSource.PLAYERS, 0.52f, 0.90f);
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, pillar.blocks.get(0)),
                pillar.baseX, pillar.baseY + 0.25, pillar.baseZ, 20, 0.55, 0.2, 0.55, 0.14);
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, pillar.baseX, pillar.baseY, pillar.baseZ, 0.18f, 5));
        sync(player, st, BlockDominionRules.EVENT_PILLAR_START, pillar.baseX, pillar.baseY, pillar.baseZ, maxH);
        return true;
    }

    /** Stops a rising Sky Pillar (if rising) and launches the player cleanly upward off the pillar top! */
    public static boolean jumpOffSkyPillar(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.activePillar == null) return false;
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();
        ActivePillar pillar = st.activePillar;
        if (!world.dimension().equals(pillar.dimension)) {
            st.activePillar = null;
            player.setNoGravity(false);
            return false;
        }
        if (pillar.rising) {
            stopSkyPillar(world, player, st, now, false);
        }
        player.setNoGravity(false);
        player.fallDistance = 0.0f;
        st.safeFallUntil = Math.max(st.safeFallUntil, now + 45);
        Vec3 cur = player.getDeltaMovement();
        player.setDeltaMovement(cur.x, Math.max(0.66, cur.y), cur.z);
        player.hurtMarked = true;
        pillar.awayTicks = Math.max(pillar.awayTicks, 4);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                UNFOLD_SFX, SoundSource.PLAYERS, 0.55f, 1.24f);
        return true;
    }

    private static void stopSkyPillar(ServerLevel world, ServerPlayer player, PlayerState st, long now, boolean completed) {
        ActivePillar pillar = st.activePillar;
        if (pillar == null || !pillar.rising) return;
        pillar.rising = false;
        pillar.stoppedAtTick = now;
        st.lastPillarTick = now;
        if (!completed && player.getY() > pillar.baseY + 0.25) {
            pillar.height = Mth.clamp(player.getY() - pillar.baseY, 0.5, Math.max(0.5, pillar.height));
        }
        double topY = pillar.baseY + pillar.height;
        if (Math.abs(player.getY() - topY) < 2.2) {
            player.setDeltaMovement(player.getDeltaMovement().x * 0.4, 0.0, player.getDeltaMovement().z * 0.4);
            player.hurtMarked = true;
        }
        world.playSound(null, pillar.baseX, topY, pillar.baseZ,
                SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 0.92f, 1.08f);
        sync(player, st, BlockDominionRules.EVENT_PILLAR_STOP, pillar.baseX, pillar.height, pillar.baseZ, pillar.blocks.size());
    }

    private static void recallActivePillar(ServerLevel world, ServerPlayer player, PlayerState st, boolean broadcast) {
        ActivePillar pillar = st.activePillar;
        if (pillar == null) return;
        st.activePillar = null;
        if (!st.wingFlying) {
            player.setNoGravity(false);
        }
        int cap = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        for (BlockState bs : pillar.blocks) {
            if (st.reserve.size() >= cap) break;
            st.reserve.add(bs);
        }
        if (broadcast) {
            double topY = pillar.baseY + pillar.height;
            world.playSound(null, pillar.baseX, topY, pillar.baseZ,
                    UNFOLD_SFX, SoundSource.PLAYERS, 0.65f, 1.18f);
            sync(player, st, BlockDominionRules.EVENT_PILLAR_END, pillar.baseX, topY, pillar.baseZ, pillar.blocks.size());
        }
    }

    private static void tickActivePillar(ServerLevel world, ServerPlayer player, PlayerState st, long now) {
        ActivePillar pillar = st.activePillar;
        if (pillar == null) return;
        if (!world.dimension().equals(pillar.dimension)) {
            st.activePillar = null;
            if (!st.wingFlying) player.setNoGravity(false);
            return;
        }
        if (st.wingFlying || st.stowed || st.hiddenInCutscene) {
            recallActivePillar(world, player, st, true);
            return;
        }

        double dx0 = player.getX() - pillar.baseX;
        double dz0 = player.getZ() - pillar.baseZ;
        double horizSq = dx0 * dx0 + dz0 * dz0;

        if (pillar.rising) {
            // Stop cleanly if a solid ceiling blocks the player's head or if they left the pillar column
            BlockPos head1 = BlockPos.containing(pillar.baseX, player.getY() + 2.05, pillar.baseZ);
            BlockPos head2 = BlockPos.containing(pillar.baseX, player.getY() + 2.75, pillar.baseZ);
            boolean ceilingHit = isPillarCeiling(world, head1) || isPillarCeiling(world, head2);
            if (ceilingHit || horizSq > 2.2 * 2.2) {
                stopSkyPillar(world, player, st, now, false);
                return;
            }

            double nextHeight = Math.min(pillar.maxBlocks, pillar.height + BlockDominionRules.PILLAR_RISE_SPEED);
            int targetBlocks = Mth.ceil(nextHeight);
            boolean outOfReserve = false;
            while (pillar.blocks.size() < targetBlocks) {
                if (st.reserve.isEmpty()) {
                    outOfReserve = true;
                    break;
                }
                pillar.blocks.add(st.reserve.remove(st.reserve.size() - 1));
                if (pillar.blocks.size() % 3 == 0) {
                    float pitch = 0.76f + Math.min(0.55f, pillar.blocks.size() * 0.012f);
                    world.playSound(null, pillar.baseX, pillar.baseY + pillar.height, pillar.baseZ,
                            SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 0.58f, pitch);
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, pillar.blocks.get(pillar.blocks.size() - 1)),
                            pillar.baseX, pillar.baseY + pillar.height, pillar.baseZ, 5, 0.45, 0.15, 0.45, 0.08);
                }
            }
            if (st.reserve.isEmpty()) st.conjuredReserve = false;
            pillar.height = Math.min(nextHeight, pillar.blocks.size());
            if (outOfReserve || pillar.height >= pillar.maxBlocks - 1e-4) {
                stopSkyPillar(world, player, st, now, true);
                return;
            }

            double targetY = pillar.baseY + pillar.height;
            double pullX = (pillar.baseX - player.getX()) * 0.22;
            double pullZ = (pillar.baseZ - player.getZ()) * 0.22;
            player.setNoGravity(true);
            if (player.isFallFlying()) player.stopFallFlying();
            player.fallDistance = 0.0f;
            double maxTopY = pillar.baseY + pillar.maxBlocks;
            player.setDeltaMovement(pullX, BlockDominionRules.pillarLiftVelocity(player.getY(), maxTopY), pullZ);
            if (now % 3 == 0) {
                sync(player, st, BlockDominionRules.EVENT_SYNC, pillar.baseX, targetY, pillar.baseZ, pillar.blocks.size());
            }

            return;
        }

        // Perched / stopped state: hold player steadily atop the pillar until they leave, recall (2x Shift), or open wings
        double topY = pillar.baseY + pillar.height;
        boolean onTop = horizSq <= 1.25 * 1.25 && player.getY() >= topY - 1.15 && player.getY() <= topY + 0.65;
        if (onTop) {
            pillar.awayTicks = 0;
            player.fallDistance = 0.0f;
            if (player.getY() <= topY + 0.08) {
                player.setNoGravity(true);
                if (player.isFallFlying()) player.stopFallFlying();
                player.setOnGround(true);
                Vec3 cur = player.getDeltaMovement();
                double vy = player.getY() < topY - 0.04 ? Math.min(0.32, (topY - player.getY()) * 0.70) : Math.max(0.0, cur.y);
                if (player.hurtTime > 0) {
                    // Resist Phantom / mob knockback so perched players cannot be booted off their own Sky Pillar.
                    double pullX = (pillar.baseX - player.getX()) * 0.25;
                    double pullZ = (pillar.baseZ - player.getZ()) * 0.25;
                    player.setDeltaMovement(cur.x * 0.15 + pullX, vy, cur.z * 0.15 + pullZ);
                    player.hurtMarked = true;
                } else {
                    player.setDeltaMovement(cur.x, vy, cur.z);
                }
            } else {
                player.setNoGravity(false);
            }
        } else {
            player.setNoGravity(false);
            pillar.awayTicks++;
            if (pillar.awayTicks >= 10) {
                recallActivePillar(world, player, st, true);
                return;
            }
        }
    }

    private static boolean isPillarCeiling(ServerLevel world, BlockPos pos) {
        if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) return false;
        BlockState bs = world.getBlockState(pos);
        return !bs.isAir() && bs.getFluidState().isEmpty() && !bs.getCollisionShape(world, pos).isEmpty();
    }

    /**
     * Monolith Cage ("Lồng Đá Phong Ấn + Mũi Giáo Xuyên Tâm"):
     * - Permanently consumes 8 orbiting blocks per cast; up to 3 active cages simultaneously!
     * - Phase 1: Slams 8 reserve blocks into an architectural hexagonal stone prison lifting the target midair.
     * - Phase 2: Forges 4 converging sculpted stone lances aimed straight through the victim's core.
     * - Phase 3: Impales straight through the victim (auto at tick 38, or IMMEDIATELY on demand if Left-Clicked again!).
     * - If the victim is slain by the impale, crossed stone lances remain skewered into the ground at the death site!
     */
    public static boolean triggerMonolithCage(ServerPlayer player, int targetEntityId) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.mode != BlockDominionRules.Mode.MANUAL || st.stowed || st.hiddenInCutscene) return false;
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();

        // Re-clicking an already-caged target triggers immediate manual Stone Lance Impale execution!
        for (ActiveCage existingCage : st.activeCages) {
            if (existingCage.targetId == targetEntityId) {
                if (!existingCage.impaled && now - existingCage.startTick >= 8
                        && world.dimension().equals(existingCage.dimension)) {
                    Entity existing = world.getEntity(targetEntityId);
                    if (existing instanceof LivingEntity cagedTarget && cagedTarget.isAlive()) {
                        executeCageImpale(world, player, st, existingCage, cagedTarget, now);
                        return true;
                    }
                }
                return false;
            }
        }

        if (st.activeCages.size() >= BlockDominionRules.CAGE_MAX_ACTIVE) {
            return false;
        }
        if (now - st.lastCageTick < BlockDominionRules.CAGE_COOLDOWN_TICKS) return false;
        int cost = BlockDominionRules.CAGE_BLOCK_COST;
        if (st.reserve.size() < cost) {
            return false;
        }
        Entity raw = world.getEntity(targetEntityId);
        if (!(raw instanceof LivingEntity target) || !target.isAlive()
                || SpellDamage.isCaster(target, player) || !SpellDamage.affects(target, player)) {
            return false;
        }
        if (target.distanceToSqr(player) > BlockDominionRules.CAGE_RANGE * BlockDominionRules.CAGE_RANGE) {
            return false;
        }
        if (!SpellCasts.allow(player, net.godwand.api.SpellMove.MONOLITH_CAGE)) return false;

        List<BlockState> cageBlocks = new ArrayList<>(cost);
        for (int i = 0; i < cost; i++) {
            cageBlocks.add(st.reserve.remove(st.reserve.size() - 1));
        }
        if (st.reserve.isEmpty()) st.conjuredReserve = false;
        if (target instanceof ServerPlayer spTarget && isWingFlying(spTarget) && !KiServer.unmoved(target, player)) {
            setWingFlight(spTarget, false);
        }
        double liftY = Math.max(1.45, target.getBbHeight() * 0.55 + 0.45);
        Vec3 anchor = target.position().add(0, liftY, 0);
        st.activeCages.add(new ActiveCage(target.getId(), cageBlocks, anchor,
                now, now + BlockDominionRules.CAGE_DURATION_TICKS, world.dimension()));
        st.lastCageTick = now;

        if (!KiServer.unmoved(target, player)) {
        holdUp(target);
        target.setDeltaMovement(0, 0.34, 0);
        target.hurtMarked = true;
        }

        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_FOV_PUNCH, anchor.x, anchor.y, anchor.z, 1.04f, 6));
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, anchor.x, anchor.y, anchor.z, 0.14f, 5));
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, cageBlocks.get(0)),
                anchor.x, anchor.y, anchor.z, 24, 0.65, 0.85, 0.65, 0.14);
        sync(player, st, BlockDominionRules.EVENT_CAGE_START, anchor.x, anchor.y, anchor.z, target.getId());
        return true;
    }

    /** Executes Phase 3 of Monolith Cage: drives 6 sculpted stone lances violently through the sealed target + shockwave AoE! */
    private static void executeCageImpale(ServerLevel world, ServerPlayer player, PlayerState st,
                                          ActiveCage cage, LivingEntity target, long now) {
        if (cage == null || cage.impaled) return;
        cage.impaled = true;
        cage.impaleTick = now;

        Vec3 hitPos = target.position().add(0, target.getBbHeight() * 0.52, 0);
        var cfg = GodWandConfig.SERVER;
        float dmg = cfg.blockDominionDamage * 2.75f * cfg.damageMultiplier * (target instanceof Mob ? 1.5f : 1.0f);

        UUID previousSelf = SELF_DAMAGE_CASTER.get();
        SELF_DAMAGE_CASTER.set(player.getUUID());
        try {
            if (SpellDamage.affects(target, player)) {
                SpellDamage.hurt(target, world.damageSources().fallingBlock(player), dmg);
                // Clean execution finisher: if a non-boss mob barely survived below 22% HP, skewer it cleanly!
                if (target.isAlive() && target instanceof Mob && target.getMaxHealth() <= 120.0f
                        && target.getHealth() <= target.getMaxHealth() * 0.22f) {
                    SpellDamage.hurt(target, world.damageSources().fallingBlock(player), target.getHealth() + 4.0f);
                }
            }
            // Radial execution shockwave chips & blasts nearby enemies around the skewered victim!
            double shockR = 4.2;
            AABB shockBox = new AABB(hitPos, hitPos).inflate(shockR);
            for (LivingEntity nearby : world.getEntitiesOfClass(LivingEntity.class, shockBox,
                    e -> e.isAlive() && e != target && !SpellDamage.isCaster(e, player))) {
                double d = nearby.position().distanceTo(hitPos);
                if (d <= shockR && SpellDamage.affects(nearby, player)) {
                    double falloff = Math.max(0.35, 1.0 - d / shockR);
                    SpellDamage.hurt(nearby, world.damageSources().fallingBlock(player), (float) (dmg * 0.42 * falloff));
                    Vec3 out = nearby.position().subtract(hitPos);
                    Vec3 dir = out.lengthSqr() > 1e-4 ? out.normalize() : new Vec3(1, 0, 0);
                    if (!KiServer.unmoved(nearby, player)) {
                    nearby.setDeltaMovement(nearby.getDeltaMovement().add(dir.scale(0.85 * falloff)).add(0, 0.32, 0));
                    nearby.hurtMarked = true;
                    }
                }
            }
        } finally {
            if (previousSelf == null) SELF_DAMAGE_CASTER.remove();
            else SELF_DAMAGE_CASTER.set(previousSelf);
        }

        boolean killed = !target.isAlive() || target.isDeadOrDying();
        cage.victimKilled = killed;
        if (killed) {
            // Let the slain target collapse onto the 6 crossed impaling lances while the monument lingers!
            target.setNoGravity(false);
            target.setDeltaMovement(0, -0.40, 0);
            target.hurtMarked = true;
            cage.endTick = Math.min(cage.endTick, now + 14);
        } else {
            if (!KiServer.unmoved(target, player)) {
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
            }
            cage.endTick = Math.min(cage.endTick, now + 22);
        }

        BlockState spearMat = cage.blocks.isEmpty() ? Blocks.DEEPSLATE.defaultBlockState() : cage.blocks.get(0);
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, spearMat),
                hitPos.x, hitPos.y, hitPos.z, 46, 0.85, 0.85, 0.85, 0.32);
        world.sendParticles(ParticleTypes.CRIT, hitPos.x, hitPos.y, hitPos.z, 32, 0.65, 0.65, 0.65, 0.28);
        world.sendParticles(ParticleTypes.SWEEP_ATTACK, hitPos.x, hitPos.y, hitPos.z, 4, 0.55, 0.55, 0.55, 0.0);

        Services.NETWORK.sendToNearby(world, hitPos, SYNC_RADIUS,
                new CannonPressurePayload(hitPos, new Vec3(0, -1, 0), 2, new Vec3(0, 1, 0)));
        world.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.25f, 0.72f);
        world.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.68f, 0.82f);

        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_FOV_PUNCH, hitPos.x, hitPos.y, hitPos.z, 1.09f, 9));
        Services.NETWORK.sendToNearby(world, hitPos, 32.0, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, hitPos.x, hitPos.y, hitPos.z, 0.58f, 12));

        int packed = (target.getId() << 1) | (killed ? 1 : 0);
        sync(player, st, BlockDominionRules.EVENT_CAGE_IMPALE, hitPos.x, hitPos.y, hitPos.z, packed);
    }

    /** Saved on a cage's victim, so one left in another dimension or caught by a shutdown gets its weight back. */
    static final String CAGED_TAG = "godwand_caged";

    static void holdUp(LivingEntity target) {
        if (target.isNoGravity()) return;
        target.addTag(CAGED_TAG);
        target.setNoGravity(true);
    }

    /** Leaves a creature that never had gravity as it was. */
    static void letDown(LivingEntity target) {
        if (target.removeTag(CAGED_TAG)) target.setNoGravity(false);
    }

    /** Every server tick of a living entity: lets down a victim no running cage holds any more. */
    public static void recoverGravity(LivingEntity target) {
        if (target.isNoGravity() && !caged(target)) letDown(target);
    }

    private static boolean caged(LivingEntity target) {
        for (PlayerState st : STATES.values())
            for (ActiveCage cage : st.activeCages)
                if (cage.targetId == target.getId() && cage.dimension.equals(target.level().dimension())) return true;
        return false;
    }

    /** Releases a single Monolith Cage (the 8 consumed blocks are spent and NOT refunded!). */
    private static void releaseCage(ServerPlayer player, PlayerState st, ActiveCage cage, boolean broadcast) {
        if (cage == null) return;
        st.activeCages.remove(cage);
        ServerLevel world = player.serverLevel();
        if (world.dimension().equals(cage.dimension)) {
            Entity raw = world.getEntity(cage.targetId);
            if (raw instanceof LivingEntity target) {
                letDown(target);
                target.fallDistance = 0.0f;
            }
        }
        if (broadcast) {
            sync(player, st, BlockDominionRules.EVENT_CAGE_END, cage.anchor.x, cage.anchor.y, cage.anchor.z, cage.targetId);
        }
    }

    private static void releaseAllCages(ServerPlayer player, PlayerState st, boolean broadcast) {
        if (st.activeCages.isEmpty()) return;
        for (ActiveCage cage : new ArrayList<>(st.activeCages)) {
            releaseCage(player, st, cage, broadcast);
        }
    }

    /**
     * Earthen Surge ("Hút Lốc Địa Hình"): rips up to 24 surface blocks in an 8-block radius spiral
     * around the player straight into the orbiting armada in one seismic tectonic pulse!
     */
    public static int triggerEarthenSurge(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return 0;
        PlayerState st = stateOf(player.getUUID());
        if (st.mode == BlockDominionRules.Mode.OFF) {
            return 0;
        }
        if (st.mode != BlockDominionRules.Mode.MANUAL || st.volleyCharging || !st.volleyQueue.isEmpty()) {
            return 0;
        }
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();
        if (now - st.lastSurgeTick < BlockDominionRules.SURGE_COOLDOWN_TICKS) {
            return 0;
        }
        int capacity = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        int room = capacity - st.reserve.size();
        if (room <= 0) {
            return 0;
        }

        int wanted = Math.min(room, BlockDominionRules.SURGE_MAX_BLOCKS);
        BlockPos feet = player.blockPosition();
        BlockPos under1 = feet.below();
        BlockPos under2 = under1.below();
        boolean airborne = st.wingFlying || !player.onGround();
        int r = BlockDominionRules.SURGE_RADIUS;
        int minY = Math.max(world.getMinBuildHeight(), feet.getY() - 6);
        int maxY = Math.min(world.getMaxBuildHeight() - 1, feet.getY() + 6);

        // Safe Mode (terrainDamage or blockDominionTerrainDamage is OFF):
        // Never remove real world blocks — conjure virtual blocks matching nearby terrain (or stone palette)!
        if (!canModifyTerrain()) {
            List<BlockState> sampledPalette = new ArrayList<>();
            for (int dx = -r; dx <= r && sampledPalette.size() < wanted; dx += 2) {
                for (int dz = -r; dz <= r && sampledPalette.size() < wanted; dz += 2) {
                    int h2 = dx * dx + dz * dz;
                    if (h2 > r * r) continue;
                    int bx = feet.getX() + dx;
                    int bz = feet.getZ() + dz;
                    if (!world.getChunkSource().hasChunk(bx >> 4, bz >> 4)) continue;
                    for (int y = maxY; y >= minY && sampledPalette.size() < wanted; y--) {
                        BlockPos pos = new BlockPos(bx, y, bz);
                        if (isCopyableVisualBlock(world, pos) && isExposedBlock(world, pos)) {
                            sampledPalette.add(world.getBlockState(pos));
                            break;
                        }
                    }
                }
            }
            if (!SpellCasts.allow(player, net.godwand.api.SpellMove.EARTHEN_SURGE)) return 0;
            BlockState lastState = Blocks.STONE.defaultBlockState();
            for (int i = 0; i < wanted; i++) {
                BlockState bs = sampledPalette.isEmpty()
                        ? conjurePaletteBlock(world, feet.below(), st.reserve.size() + i)
                        : sampledPalette.get(i % sampledPalette.size());
                st.reserve.add(bs);
                lastState = bs;
                if (i % 2 == 0) {
                    double ang = (Math.PI * 2.0 * i) / Math.max(1, wanted);
                    double rad = 2.0 + (i % 4) * 0.85;
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bs),
                            player.getX() + Math.cos(ang) * rad, player.getY() + 0.4, player.getZ() + Math.sin(ang) * rad,
                            5, 0.25, 0.25, 0.25, 0.14);
                }
            }
            st.conjuredReserve = true;
            st.lastSurgeTick = now;
            GodWandAdvancements.award(player, "use_9");
            SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
            Services.NETWORK.sendToNearby(world, player.position(), 24.0, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.48f, 11));
            Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.07f, 8));
            sync(player, st, BlockDominionRules.EVENT_SURGE, player.getX(), player.getY(), player.getZ(), Block.getId(lastState));
            return wanted;
        }

        List<BlockPos> candidates = new ArrayList<>();
        double maxDistSq = (r + 1.5) * (r + 1.5);

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int h2 = dx * dx + dz * dz;
                if (h2 > r * r) continue;
                int bx = feet.getX() + dx;
                int bz = feet.getZ() + dz;
                if (!world.getChunkSource().hasChunk(bx >> 4, bz >> 4)) continue;
                int colFound = 0;
                for (int y = maxY; y >= minY && colFound < 3; y--) {
                    // When grounded, keep a 2-block safe footing island beneath feet (still allow pulling vertical walls above!)
                    if (!airborne && h2 < 4 && y <= feet.getY()) continue;
                    BlockPos pos = new BlockPos(bx, y, bz);
                    if (pos.equals(under1) || pos.equals(under2)) continue;
                    if (pos.distSqr(feet) > maxDistSq) continue;
                    if (!canPickUpWorldBlock(world, pos)) continue;
                    if (isExposedBlock(world, pos)) {
                        candidates.add(pos);
                        colFound++;
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return 0;
        }
        if (!SpellCasts.allow(player, net.godwand.api.SpellMove.EARTHEN_SURGE)) return 0;

        // Sort outward in a dramatic spiral wave (near -> far)
        candidates.sort(Comparator.comparingDouble(p -> p.distSqr(feet)));
        int lifted = 0;
        BlockState lastState = Blocks.STONE.defaultBlockState();
        for (BlockPos pos : candidates) {
            if (lifted >= wanted) break;
            BlockState bs = world.getBlockState(pos);
            if (world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                st.reserve.add(bs);
                lastState = bs;
                lifted++;
                if (lifted % 2 == 0) {
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bs),
                            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.25, 0.25, 0.25, 0.14);
                }
            }
        }
        if (lifted == 0) return 0;

        st.lastSurgeTick = now;
        GodWandAdvancements.award(player, "use_9");
        SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
        Services.NETWORK.sendToNearby(world, player.position(), 24.0, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.48f, 11));
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.07f, 8));
        sync(player, st, BlockDominionRules.EVENT_SURGE, player.getX(), player.getY(), player.getZ(), Block.getId(lastState));
        return lifted;
    }

    /** Shift + Left Click: cleanly toggles Block Dominion OFF <-> ON (no Auto mode, no auto-recall of old blocks). */
    public static void cycleMode(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        PlayerState st = stateOf(player.getUUID());
        BlockDominionRules.Mode previous = st.mode;
        BlockDominionRules.Mode next = previous.next();
        if (next != BlockDominionRules.Mode.OFF && !SkillAccess.allows(player, GodWandItem.MODE_BLOCK_DOMINION)) {
            return;
        }
        if (next == BlockDominionRules.Mode.MANUAL && !SpellCasts.allow(player, net.godwand.api.SpellMove.DOMINION_ON)) return;

        cancelVolleyInternal(player, st, false);
        stopWingFlightInternal(player, st, false);
        releaseAllCages(player, st, true);
        recallActivePillar(world, player, st, true);
        st.airStairsActive = false;
        st.liquidStrideActive = false;
        st.sovereignPerchActive = false;
        st.hoverIdleTicks = 0;
        st.rapidFiring = false;
        st.volleyQueue.clear();
        st.recall = null;

        if (previous == BlockDominionRules.Mode.MANUAL && next != BlockDominionRules.Mode.MANUAL) {
            dropReserveSpiral(player, st, false);
        }

        st.mode = next;
        st.stowed = !holdsBlockDominion(player);
        st.hiddenInCutscene = inCutscene(player);

        if (next == BlockDominionRules.Mode.MANUAL) {
            GodWandAdvancements.award(player, "use_9");
            SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
        } else {
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    UNFOLD_SFX, SoundSource.PLAYERS, 0.58f, 0.68f);
        }
        sync(player, st, next == BlockDominionRules.Mode.MANUAL ? BlockDominionRules.EVENT_UNFOLD : BlockDominionRules.EVENT_SYNC,
                player.getX(), player.getY() + 1.2, player.getZ(), 0);
    }

    private static boolean canPickUpWorldBlock(ServerLevel world, BlockPos pos) {
        if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) return false;
        BlockState state = world.getBlockState(pos);
        boolean isAir = state.isAir();
        boolean isFluid = !state.getFluidState().isEmpty();
        boolean hasBe = state.hasBlockEntity();
        float speed = state.getDestroySpeed(world, pos);
        boolean spatial = SpatialDisplacementManager.isPositionDisplaced(world.dimension(), pos);
        boolean protectedBlock = state.is(Blocks.BEDROCK) || state.is(Blocks.BARRIER) || state.is(Blocks.DRAGON_EGG)
                || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.NETHER_PORTAL);
        boolean fullBlock = state.isCollisionShapeFullBlock(world, pos);
        return BlockDominionRules.canPickUp(isAir, isFluid, hasBe, speed, spatial, protectedBlock, fullBlock,
                GodWandConfig.SERVER.blockDominionAllowUnbreakable);
    }

    /** Left click (or hold) on a block in MANUAL mode lifts it into the orbiting reserve. */
    public static boolean tryPickUpBlock(ServerPlayer player, BlockPos pos) {
        if (!SkillAccess.request(player, GodWandItem.MODE_BLOCK_DOMINION)) return false;
        PlayerState st = stateOf(player.getUUID());
        if (st.mode == BlockDominionRules.Mode.OFF) {
            return false;
        }
        if (st.mode != BlockDominionRules.Mode.MANUAL) {
            return false;
        }
        if (st.volleyCharging || !st.volleyQueue.isEmpty()) return false;

        int capacity = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        if (st.reserve.size() >= capacity) {
            return false;
        }

        ServerLevel world = player.serverLevel();
        if (pos == null || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > PICKUP_REACH * PICKUP_REACH) {
            return false;
        }

        long now = world.getGameTime();
        boolean continuousHold = (now - st.lastPickupTick) <= 6;

        // Safe Mode: conjure matching block copies without touching or removing any real block from the world!
        if (!canModifyTerrain()) {
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) return false;
            BlockState clicked = world.getBlockState(pos);
            if (clicked.isAir()) return false;
            if (!SpellCasts.allow(player, net.godwand.api.SpellMove.BLOCK_LIFT)) return false;
            BlockState state = isCopyableVisualBlock(world, pos)
                    ? clicked
                    : conjurePaletteBlock(world, pos, st.reserve.size());
            st.reserve.add(state);
            st.conjuredReserve = true;
            st.lastPickupTick = now;

            if (continuousHold && st.reserve.size() < capacity) {
                int extra = 0;
                BlockPos[] neighbors = {
                        pos.north(), pos.south(), pos.east(), pos.west(),
                        pos.above(), pos.north().east(), pos.south().west(), pos.below()
                };
                for (BlockPos nb : neighbors) {
                    if (extra >= 2 || st.reserve.size() >= capacity) break;
                    if (!isCopyableVisualBlock(world, nb)) continue;
                    BlockState ns = world.getBlockState(nb);
                    st.reserve.add(ns);
                    extra++;
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ns),
                            nb.getX() + 0.5, nb.getY() + 0.5, nb.getZ() + 0.5, 5, 0.2, 0.2, 0.2, 0.1);
                }
                while (extra < 2 && st.reserve.size() < capacity) {
                    st.reserve.add(state);
                    extra++;
                }
            }
            GodWandAdvancements.award(player, "use_9");
            SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
            double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), cx, cy, cz, 10, 0.25, 0.25, 0.25, 0.12);
            sync(player, st, BlockDominionRules.EVENT_PICKUP, cx, cy, cz, Block.getId(state));
            return true;
        }

        if (!canPickUpWorldBlock(world, pos)) return false;
        if (!SpellCasts.allow(player, net.godwand.api.SpellMove.BLOCK_LIFT)) return false;

        BlockState state = world.getBlockState(pos);
        if (!world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
            return false;
        }
        st.reserve.add(state);
        st.lastPickupTick = now;

        // Holding left-click rips a cluster of up to 2 extra adjacent blocks so players summon a massive swarm rapidly
        if (continuousHold && st.reserve.size() < capacity) {
            int extra = 0;
            BlockPos[] neighbors = {
                    pos.north(), pos.south(), pos.east(), pos.west(),
                    pos.above(), pos.north().east(), pos.south().west(), pos.below()
            };
            for (BlockPos nb : neighbors) {
                if (extra >= 2 || st.reserve.size() >= capacity) break;
                if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(nb)) > (PICKUP_REACH + 1.0) * (PICKUP_REACH + 1.0)) continue;
                if (!canPickUpWorldBlock(world, nb)) continue;
                BlockState ns = world.getBlockState(nb);
                if (world.setBlock(nb, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                    st.reserve.add(ns);
                    extra++;
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ns),
                            nb.getX() + 0.5, nb.getY() + 0.5, nb.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0.1);
                }
            }
        }
        GodWandAdvancements.award(player, "use_9");
        SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);

        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), cx, cy, cz, 12, 0.25, 0.25, 0.25, 0.12);

        sync(player, st, BlockDominionRules.EVENT_PICKUP, cx, cy, cz, Block.getId(state));
        return true;
    }

    /** Right-click handler from GodWandItem.use. Returns true if the wand should enter continuous use (rapid fire or volley). */
    public static boolean beginRightClick(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_BLOCK_DOMINION)) return false;
        PlayerState st = stateOf(player.getUUID());
        if (st.mode == BlockDominionRules.Mode.OFF) {
            return false;
        }
        if (st.mode == BlockDominionRules.Mode.AUTO) {
            // Auto mode: tap right-click grabs nearest terrain block and fires 1 shot (no rapid fire, no volley)
            fireAutoSingle(player, st);
            return false;
        }
        // MANUAL mode
        if (st.reserve.isEmpty()) {
            // Instant Earthen Surge when right-clicking with an empty reserve!
            triggerEarthenSurge(player);
            return false;
        }
        if (player.isShiftKeyDown()) {
            if (!SkillCooldowns.ready(player, GodWandItem.MODE_BLOCK_DOMINION)) return false;
            st.volleyCharging = true;
            st.volleyChargeTicks = 0;
            st.volleyAerial = st.wingFlying;
            st.rapidFiring = false;
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
            return true;
        }
        // Normal right-click: fire 1 block immediately, and enter rapid-fire hold (raises Floating Railgun Ring!)
        if (!SpellCasts.allow(player, net.godwand.api.SpellMove.SINGLE_SHOT)) return false;
        st.volleyCharging = false;
        st.rapidFiring = true;
        st.rapidShotsFired = 0;
        fireManualShot(player, st, 0);
        st.rapidShotsFired = 1;
        st.nextRapidFireTick = BlockDominionRules.rapidFireInterval(1);
        return !st.reserve.isEmpty();
    }

    /** Called every use tick while right-click is held on Block Dominion. */
    public static void useTick(ServerPlayer player, int usedTicks) {
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.mode != BlockDominionRules.Mode.MANUAL) {
            player.stopUsingItem();
            return;
        }
        if (st.volleyCharging) {
            if (st.reserve.isEmpty()) {
                cancelVolleyInternal(player, st, true);
                player.stopUsingItem();
                return;
            }
            st.volleyChargeTicks = usedTicks;
            ServerLevel world = player.serverLevel();
            if (usedTicks == BlockDominionRules.VOLLEY_MIN_CHARGE_TICKS) {
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        PICKUP_SFX, SoundSource.PLAYERS, 0.55f, 1.22f);
            } else if (usedTicks == BlockDominionRules.VOLLEY_CHARGE_TICKS) {
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        PICKUP_SFX, SoundSource.PLAYERS, 0.75f, 1.48f);
            }
            if (usedTicks % 6 == 0 && usedTicks <= BlockDominionRules.VOLLEY_CHARGE_TICKS) {
                Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                        CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(),
                        0.08f + Math.min(1f, usedTicks / 20f) * 0.14f, 6));
            }
            if (usedTicks % 2 == 0) {
                sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
            }
            return;
        }
        if (st.rapidFiring) {
            if (st.reserve.isEmpty()) {
                st.rapidFiring = false;
                player.stopUsingItem();
                return;
            }
            if (usedTicks >= st.nextRapidFireTick) {
                if (!SpellCasts.allow(player, net.godwand.api.SpellMove.SINGLE_SHOT)) {
                    st.rapidFiring = false;
                    player.stopUsingItem();
                    sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
                    return;
                }
                fireManualShot(player, st, st.rapidShotsFired);
                st.rapidShotsFired++;
                st.nextRapidFireTick = usedTicks + BlockDominionRules.rapidFireInterval(st.rapidShotsFired);
            }
        }
    }

    /** Called when right-click is released on Block Dominion. */
    public static void releaseRightClick(ServerPlayer player) {
        if (!SkillAccess.request(player, GodWandItem.MODE_BLOCK_DOMINION)) return;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        boolean wasRapid = st.rapidFiring;
        st.rapidFiring = false;
        if (!st.volleyCharging) {
            if (wasRapid) {
                sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
            }
            return;
        }

        int charged = st.volleyChargeTicks;
        boolean aerial = st.volleyAerial || st.wingFlying;
        st.volleyCharging = false;
        st.volleyChargeTicks = 0;
        st.volleyAerial = false;

        int fireCount = BlockDominionRules.volleyShotCount(charged, st.reserve.size());
        float chargeFrac = Mth.clamp(charged / (float) BlockDominionRules.VOLLEY_CHARGE_TICKS, 0.25f, 1.0f);
        if (fireCount <= 0 || !SpellCasts.allow(player, net.godwand.api.SpellMove.VOLLEY, 0, chargeFrac, false)) {
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
            return;
        }

        // Launch proportional Myriad Volley / Orbital Barrage: partial charge only fires part of the reserve!
        int count = fireCount;
        int[] order = BlockDominionRules.volleyReleaseOrder(count);
        List<BlockState> snapshot = new ArrayList<>(count);
        for (int i = 0; i < count && !st.reserve.isEmpty(); i++) {
            snapshot.add(st.reserve.remove(st.reserve.size() - 1));
        }
        if (st.reserve.isEmpty()) st.conjuredReserve = false;
        st.volleyQueue.clear();
        st.volleySilenceLeft = BlockDominionRules.VOLLEY_SILENCE_TICKS;

        if (aerial) {
            for (int i = 0; i < order.length; i++) {
                int slot = order[i];
                int ring = slot % 3;
                int ringIdx = slot / 3;
                int ringCount = Math.max(1, (count + 2 - ring) / 3);
                double ang = (Math.PI * 2.0 * ringIdx / ringCount);
                double r = 2.15 + ring * 1.45;
                double sideOff = Math.cos(ang) * r;
                double fwdOff = Math.sin(ang) * r * 0.72 + 0.55;
                double upOff = 2.6 + ring * 0.85;
                st.volleyQueue.add(new QueuedShot(snapshot.get(slot), sideOff, upOff, fwdOff, i / 2));
            }
            if (st.reserve.size() < BlockDominionRules.MIN_FLIGHT_BLOCKS) {
                // Safe landing cushion for 4 seconds if Orbital Barrage emptied wings
                st.safeFallUntil = player.serverLevel().getGameTime() + 80;
            }
        } else {
            int rows = count > 16 ? 2 : 1;
            for (int i = 0; i < order.length; i++) {
                int slot = order[i];
                int row = rows == 2 ? (slot % 2) : 0;
                int col = rows == 2 ? (slot / 2) : slot;
                int colCount = rows == 2 ? (row == 0 ? (count + 1) / 2 : count / 2) : count;
                double u = colCount <= 1 ? 0.0 : (col / (double) (colCount - 1)) * 2.0 - 1.0;
                double theta = u * (Math.PI * 0.39);
                double r = row == 0 ? 2.6 : 3.4;
                st.volleyQueue.add(new QueuedShot(snapshot.get(slot), Math.sin(theta) * r, Math.cos(theta) * r * 0.7 + 0.35, 0.8, i / 2));
            }
        }

        SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
        SkillCooldowns.start(player, GodWandItem.MODE_BLOCK_DOMINION,
                Math.max(10, Math.round(SpellCasts.cooldown(player, net.godwand.api.SpellMove.VOLLEY,
                        GodWandConfig.skillCooldownTicks(GodWandItem.MODE_BLOCK_DOMINION, 1)) * chargeFrac)));
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(),
                1.0f + (aerial ? 0.14f : 0.10f) * chargeFrac, 10));
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(),
                (aerial ? 0.58f : 0.48f) * chargeFrac, 14));
        sync(player, st, aerial ? BlockDominionRules.EVENT_ORBITAL_BARRAGE : BlockDominionRules.EVENT_VOLLEY,
                player.getX(), player.getY() + 1.2, player.getZ(), 0);
    }

    public static void cancelCharge(ServerPlayer player) {
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        st.rapidFiring = false;
        cancelVolleyInternal(player, st, true);
    }

    private static void cancelVolleyInternal(ServerPlayer player, PlayerState st, boolean broadcast) {
        if (!st.volleyCharging) return;
        st.volleyCharging = false;
        st.volleyChargeTicks = 0;
        if (broadcast) {
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
        }
    }

    private static void fireManualShot(ServerPlayer player, PlayerState st, int burstIndex) {
        if (st.reserve.isEmpty()) return;
        BlockState block = st.reserve.remove(st.reserve.size() - 1);
        if (st.reserve.isEmpty()) st.conjuredReserve = false;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();
        Vec3 right = look.cross(Math.abs(look.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = right.cross(look).normalize();
        // Launch smoothly from wand-side offset converging onto the crosshair aim point (clean 1st-person sightline!)
        Vec3 spawnPos = eye.add(look.scale(1.85)).add(right.scale(0.38)).add(up.scale(-0.20));
        Vec3 aimTarget = eye.add(look.scale(28.0));
        Vec3 shotDir = aimTarget.subtract(spawnPos).normalize();
        launchProjectile(player, block, spawnPos, shotDir, false);
        if (burstIndex == 0) SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);

        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.08f, 3));
        sync(player, st, BlockDominionRules.EVENT_FIRE, spawnPos.x, spawnPos.y, spawnPos.z, Block.getId(block));
    }

    private static void fireAutoSingle(ServerPlayer player, PlayerState st) {
        ServerLevel world = player.serverLevel();
        BlockState block;
        double fx, fy, fz;
        if (!canModifyTerrain()) {
            if (!SpellCasts.allow(player, net.godwand.api.SpellMove.SINGLE_SHOT)) return;
            block = conjurePaletteBlock(world, player.blockPosition().below(), (int) (world.getGameTime() & 31));
            fx = player.getX();
            fy = player.getY() + 1.2;
            fz = player.getZ();
        } else {
            BlockPos found = findNearestAutoBlock(world, player, BlockDominionRules.AUTO_SCAN_RADIUS);
            if (found == null || !SpellCasts.allow(player, net.godwand.api.SpellMove.SINGLE_SHOT)) {
                return;
            }
            block = world.getBlockState(found);
            if (!world.setBlock(found, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                return;
            }
            fx = found.getX() + 0.5;
            fy = found.getY() + 0.5;
            fz = found.getZ() + 0.5;
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block), fx, fy, fz, 10, 0.2, 0.2, 0.2, 0.1);
        }
        Vec3 look = player.getViewVector(1.0f).normalize();
        Vec3 spawnPos = player.getEyePosition().add(look.scale(1.45));
        launchProjectile(player, block, spawnPos, look, false);
        SkillAccess.cast(player, GodWandItem.MODE_BLOCK_DOMINION);
        sync(player, st, BlockDominionRules.EVENT_FIRE, spawnPos.x, spawnPos.y, spawnPos.z, Block.getId(block));
    }

    private static void launchProjectile(ServerPlayer player, BlockState state, Vec3 origin, Vec3 direction, boolean volley) {
        double speed = GodWandConfig.SERVER.blockDominionProjectileSpeed;
        DominionBlockProjectileEntity proj = new DominionBlockProjectileEntity(player.level(), player, state, volley);
        proj.setPos(origin.x, origin.y, origin.z);
        proj.setDeltaMovement(direction.normalize().scale(speed));
        player.level().addFreshEntity(proj);
    }

    /** Damage defense called from LivingEntityMixin on LivingEntity.hurt(DamageSource, float). */
    public static boolean tryAbsorbDamage(ServerPlayer player, DamageSource source, float amount) {
        if (player == null || amount <= 0 || !player.isAlive()) return false;
        if (player.getUUID().equals(SHIELD_BREAK_BYPASS.get())) return false;

        boolean bypasses = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        boolean effectImmune = (source.is(DamageTypeTags.IS_FIRE) && (player.hasEffect(MobEffects.FIRE_RESISTANCE) || player.fireImmune()))
                || (source.is(DamageTypeTags.IS_DROWNING) && player.hasEffect(MobEffects.WATER_BREATHING))
                || (source.is(DamageTypeTags.IS_FALL) && player.hasEffect(MobEffects.SLOW_FALLING))
                || (source.is(DamageTypeTags.IS_FREEZING) && !player.canFreeze());
        boolean alreadyInvuln = player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable
                || isSkillInvulnerable(player) || effectImmune;
        boolean ownDamage = isSelfDamage(player)
                || (source.getDirectEntity() instanceof DominionBlockProjectileEntity proj && SpellDamage.isCaster(proj.getOwner(), player));

        PlayerState st = STATES.get(player.getUUID());
        BlockDominionRules.Mode mode = st == null ? BlockDominionRules.Mode.OFF : st.mode;
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();
        boolean inPostParry = st != null && st.postParryInvulnUntil >= now
                && amount <= Math.max(BlockDominionRules.PARRY_DAMAGE_PER_BLOCK, st.postParryBlockedAmount);

        BlockPos autoPos = null;
        if (mode == BlockDominionRules.Mode.AUTO && !bypasses && !alreadyInvuln && !ownDamage && !inPostParry) {
            autoPos = findNearestAutoBlock(world, player, BlockDominionRules.AUTO_SCAN_RADIUS);
        }

        BlockDominionRules.AbsorbResult decision = BlockDominionRules.decideAbsorb(
                mode,
                st == null ? 0 : st.reserve.size(),
                autoPos != null || !canModifyTerrain(),
                bypasses,
                alreadyInvuln,
                ownDamage,
                inPostParry,
                isAutoDefenseActive(player, st)
        );

        if (decision == BlockDominionRules.AbsorbResult.NONE) return false;
        if (decision == BlockDominionRules.AbsorbResult.FREE_INVULN) {
            mitigateStatusEffects(player, source);
            // Shatter spam projectiles during i-frames so Vanilla AbstractArrow never bounces them back onto the player!
            if (source.getDirectEntity() instanceof Projectile incoming && !(incoming instanceof DominionBlockProjectileEntity)) {
                incoming.discard();
            }
            if (inPostParry && st != null && !st.reserve.isEmpty() && now - st.lastParryFxTick >= 3) {
                st.lastParryFxTick = now;
                Vec3 center = player.position().add(0, 1.15, 0);
                Vec3 threatDir = player.getViewVector(1.0f).normalize();
                if (source.getSourcePosition() != null) {
                    Vec3 delta = source.getSourcePosition().subtract(center);
                    if (delta.lengthSqr() > 1e-4) threatDir = delta.normalize();
                } else if (source.getEntity() != null) {
                    Vec3 delta = source.getEntity().position().add(0, source.getEntity().getBbHeight() * 0.5, 0).subtract(center);
                    if (delta.lengthSqr() > 1e-4) threatDir = delta.normalize();
                }
                Vec3 parryPoint = center.add(threatDir.scale(1.35));
                BlockState shieldBlock = st.reserve.get(st.reserve.size() - 1);
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, shieldBlock),
                        parryPoint.x, parryPoint.y, parryPoint.z, 10, 0.30, 0.30, 0.30, 0.16);
                world.sendParticles(ParticleTypes.CRIT, parryPoint.x, parryPoint.y, parryPoint.z, 6, 0.25, 0.25, 0.25, 0.14);
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.55f, 1.25f);
                sync(player, st, BlockDominionRules.EVENT_PARRY, threatDir.x, threatDir.y, threatDir.z, Block.getId(shieldBlock));
            }
            return true;
        }

        // Determine threat direction for shield flash & shatter bursts
        Vec3 playerCenter = player.position().add(0, 1.15, 0);
        Vec3 threatDir = player.getViewVector(1.0f).normalize();
        if (source.getSourcePosition() != null) {
            Vec3 delta = source.getSourcePosition().subtract(playerCenter);
            if (delta.lengthSqr() > 1e-4) threatDir = delta.normalize();
        } else if (source.getEntity() != null) {
            Vec3 delta = source.getEntity().position().add(0, source.getEntity().getBbHeight() * 0.5, 0).subtract(playerCenter);
            if (delta.lengthSqr() > 1e-4) threatDir = delta.normalize();
        }

        BlockState parriedState;
        int consumedCount = 1;
        float bleedThrough = 0.0f;
        if (decision == BlockDominionRules.AbsorbResult.CONSUME_RESERVE) {
            int available = st.reserve.size();
            int needed = BlockDominionRules.parryBlockCost(amount);
            consumedCount = Math.min(available, needed);
            bleedThrough = BlockDominionRules.parryBleedThroughDamage(amount, available);
            parriedState = st.reserve.get(st.reserve.size() - 1);
            for (int i = 0; i < consumedCount; i++) {
                parriedState = st.reserve.remove(st.reserve.size() - 1);
            }
            if (st.reserve.isEmpty()) st.conjuredReserve = false;
        } else {
            // CONSUME_AUTO_BLOCK
            if (!canModifyTerrain()) {
                parriedState = conjurePaletteBlock(world, player.blockPosition().below(), (int) (now & 31));
            } else {
                parriedState = world.getBlockState(autoPos);
                if (!world.setBlock(autoPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                    return false;
                }
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, parriedState),
                        autoPos.getX() + 0.5, autoPos.getY() + 0.5, autoPos.getZ() + 0.5, 10, 0.25, 0.25, 0.25, 0.1);
            }
        }

        // Discard direct projectile reaching hurt() so Vanilla AbstractArrow's else-branch (vel * -0.1) never leaves hovering arrows!
        if (source.getDirectEntity() instanceof Projectile incoming && !(incoming instanceof DominionBlockProjectileEntity)) {
            incoming.discard();
        }

        Vec3 parryPoint = playerCenter.add(threatDir.scale(1.35));
        int burstParticles = Math.min(48, 14 + consumedCount * 4);
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, parriedState),
                parryPoint.x, parryPoint.y, parryPoint.z, burstParticles, 0.35, 0.35, 0.35, 0.20);
        world.sendParticles(ParticleTypes.CRIT, parryPoint.x, parryPoint.y, parryPoint.z,
                Math.min(24, 6 + consumedCount * 2), 0.25, 0.25, 0.25, 0.14);

        // Guard Break: incoming hit exceeded total reserve capacity — shatter all blocks and bleed residual damage through!
        if (bleedThrough > 0.0f) {
            st.postParryInvulnUntil = -1;
            st.postParryBlockedAmount = 0.0f;
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 1.15f, 0.78f);
            Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.45f, 9));
            sync(player, st, BlockDominionRules.EVENT_PARRY, threatDir.x, threatDir.y, threatDir.z, Block.getId(parriedState));
            UUID prevBypass = SHIELD_BREAK_BYPASS.get();
            SHIELD_BREAK_BYPASS.set(player.getUUID());
            try {
                SpellDamage.hurt(player, source, bleedThrough);
            } finally {
                if (prevBypass == null) SHIELD_BREAK_BYPASS.remove();
                else SHIELD_BREAK_BYPASS.set(prevBypass);
            }
            return true;
        }

        st.postParryInvulnUntil = now + BlockDominionRules.PARRY_INVULN_TICKS;
        st.postParryBlockedAmount = amount;
        mitigateStatusEffects(player, source);

        // Auto mode: counter-launch the parried block straight back at the attacker!
        if (decision == BlockDominionRules.AbsorbResult.CONSUME_AUTO_BLOCK
                && source.getEntity() instanceof LivingEntity attacker
                && !SpellDamage.isCaster(attacker, player)
                && SpellDamage.affects(attacker, player)
                && attacker.isAlive()) {
            Vec3 target = attacker.position().add(0, attacker.getBbHeight() * 0.5, 0);
            Vec3 spawn = playerCenter.add(threatDir.scale(1.5));
            Vec3 dir = target.subtract(spawn);
            if (dir.lengthSqr() > 1e-4) {
                launchProjectile(player, parriedState, spawn, dir.normalize(), false);
            }
        }

        float shake = Math.min(0.42f, 0.22f + consumedCount * 0.03f);
        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), shake, 6));
        sync(player, st, BlockDominionRules.EVENT_PARRY, threatDir.x, threatDir.y, threatDir.z, Block.getId(parriedState));
        return true;
    }

    private static void mitigateStatusEffects(ServerPlayer player, DamageSource source) {
        if (source.is(DamageTypeTags.IS_FIRE)) player.clearFire();
        if (source.is(DamageTypeTags.IS_FALL)) player.fallDistance = 0.0f;
        if (source.is(DamageTypeTags.IS_DROWNING)) player.setAirSupply(Math.min(player.getMaxAirSupply(), player.getAirSupply() + 40));
    }

    /** Impact handler for DominionBlockProjectileEntity. */
    public static void onProjectileImpact(DominionBlockProjectileEntity projectile, HitResult hit) {
        if (!(projectile.level() instanceof ServerLevel world)) return;
        Vec3 hitPos = hit.getLocation();
        Vec3 dir = projectile.getDeltaMovement().lengthSqr() > 1e-6 ? projectile.getDeltaMovement().normalize() : new Vec3(0, -1, 0);
        Vec3 surfaceNormal = hit instanceof BlockHitResult bhr
                ? Vec3.atLowerCornerOf(bhr.getDirection().getNormal())
                : dir.reverse();
        Entity owner = projectile.getOwner();
        BlockState state = projectile.getBlockState();
        var cfg = GodWandConfig.SERVER;

        float baseDamage = cfg.blockDominionDamage * cfg.damageMultiplier;
        double blastRadius = cfg.blockDominionBlastRadius;
        double craterRadius = cfg.blockDominionCraterRadius;

        UUID previousSelf = SELF_DAMAGE_CASTER.get();
        if (owner != null) SELF_DAMAGE_CASTER.set(owner.getUUID());
        try {
            if (hit instanceof EntityHitResult ehr) {
                Entity hitEnt = ehr.getEntity();
                if (hitEnt instanceof LivingEntity victim
                        && !SpellDamage.isCaster(victim, owner) && SpellDamage.affects(victim, owner) && projectile.markHit(victim)) {
                    float dmg = baseDamage * (victim instanceof Mob ? 2.0f : 1.0f);
                    SpellDamage.hurt(victim, world.damageSources().fallingBlock(owner), dmg);
                } else if (hitEnt instanceof EndCrystal crystal && crystal.isAlive() && projectile.markHit(crystal)) {
                    SpellDamage.hurt(crystal, world.damageSources().fallingBlock(owner), baseDamage);
                }
            }

            AABB aoe = new AABB(hitPos, hitPos).inflate(blastRadius);
            SpellDamage.hurtExtras(world, aoe, world.damageSources().fallingBlock(owner),
                    e -> e.position().distanceTo(hitPos) <= blastRadius
                            ? 2.0 * Math.max(baseDamage * 0.35, (1.0 - e.position().distanceTo(hitPos) / blastRadius) * baseDamage)
                            : 0.0);

            for (EndCrystal crystal : world.getEntitiesOfClass(EndCrystal.class, aoe, Entity::isAlive)) {
                if (crystal.position().distanceTo(hitPos) <= blastRadius && projectile.markHit(crystal)) {
                    SpellDamage.hurt(crystal, world.damageSources().fallingBlock(owner), baseDamage);
                }
            }

            for (LivingEntity entity : world.getEntitiesOfClass(LivingEntity.class, aoe,
                    e -> e.isAlive() && !SpellDamage.isCaster(e, owner))) {
                double dist = entity.position().distanceTo(hitPos);
                if (dist <= blastRadius && SpellDamage.affects(entity, owner) && projectile.markHit(entity)) {
                    double falloff = Math.max(0.35, 1.0 - dist / blastRadius);
                    float splashDmg = (float) (baseDamage * falloff) * (entity instanceof Mob ? 2.0f : 1.0f);
                    SpellDamage.hurt(entity, world.damageSources().fallingBlock(owner), splashDmg);
                    Vec3 out = entity.position().subtract(hitPos);
                    Vec3 push = out.lengthSqr() > 1e-4 ? out.normalize().scale(0.95).add(0, 0.35, 0) : new Vec3(0, 0.5, 0);
                    if (KiServer.unmoved(entity, owner)) continue;
                    entity.setDeltaMovement(entity.getDeltaMovement().add(push));
                    entity.hurtMarked = true;
                }
            }
        } finally {
            if (previousSelf == null) SELF_DAMAGE_CASTER.remove();
            else SELF_DAMAGE_CASTER.set(previousSelf);
        }

        // Small terrain crater (gated by server config, per-cast allowTerrainDamage, & protected-block rules)
        if (craterRadius > 0.1 && projectile.allowsTerrainDamage() && cfg.terrain(cfg.blockDominionTerrainDamage)) {
            carveSmallCrater(world, hitPos, craterRadius, owner);
        }

        // Reused pressure wave & debris VFX + crisp CC0 impact audio
        Services.NETWORK.sendToNearby(world, hitPos, SYNC_RADIUS,
                new CannonPressurePayload(hitPos, dir, projectile.isVolley() ? 2 : 1, surfaceNormal));
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                hitPos.x, hitPos.y, hitPos.z, 22, 0.45, 0.45, 0.45, 0.22);
        world.sendParticles(ParticleTypes.EXPLOSION, hitPos.x, hitPos.y, hitPos.z, 1, 0.1, 0.1, 0.1, 0.0);
        world.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                IMPACT_SFX, SoundSource.PLAYERS, projectile.isVolley() ? 1.15f : 0.92f,
                0.92f + (float) (Math.random() * 0.16));
    }

    private static void carveSmallCrater(ServerLevel world, Vec3 center, double radius, Entity owner) {
        int r = Mth.ceil(radius);
        double r2 = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        boolean removedDisplacement = false;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)) continue;
                    BlockState st = world.getBlockState(pos);
                    if (st.isAir() || st.getDestroySpeed(world, pos) < 0 || st.is(Blocks.DRAGON_EGG)) continue;
                    if (SpatialDisplacementManager.getActiveRecord(world.dimension(), pos) != null) {
                        SpatialDisplacementManager.removeActiveRecord(world.dimension(), pos);
                        removedDisplacement = true;
                    }
                    world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        if (removedDisplacement) DisplacementPersistentState.getServerState(world).setDirty();
    }

    /** Per-player server tick: handles stow/unfold transitions, cutscene hiding, volley release queue and heartbeat sync. */
    public static void tickPlayer(ServerPlayer player) {
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        ServerLevel world = player.serverLevel();
        long now = world.getGameTime();

        // Advance any active rolling real-terrain aftershock waves even after mode toggles
        if (!st.seismicWaves.isEmpty()) {
            tickSeismicWaves(player, st, world);
        }

        // Expire old recall snapshots quietly
        if (st.recall != null && !BlockDominionRules.canRecall(now, st.recall.deactivatedAtTick(), st.recall.died())) {
            st.recall = null;
        }

        if (st.mode == BlockDominionRules.Mode.OFF && st.volleyQueue.isEmpty()) {
            if (st.recall == null && st.seismicWaves.isEmpty()) STATES.remove(player.getUUID());
            return;
        }

        // Validate player still has wand & allowed dimension & skill enabled
        if (!player.isAlive() || player.isSpectator()
                || !SkillAccess.allows(player, GodWandItem.MODE_BLOCK_DOMINION)
                || !GodWandConfig.SERVER.isDimensionAllowed(world.dimension().location().toString())
                || !SpatialPathWalker.hasGodWand(player)) {
            deactivate(player, !player.isAlive());
            return;
        }

        // Process staggered center-out volley release queue
        if (!st.volleyQueue.isEmpty()) {
            if (st.volleySilenceLeft > 0) {
                st.volleySilenceLeft--;
            } else {
                Vec3 aimDir = player.getViewVector(1.0f).normalize();
                HitResult targetHit = player.pick(64.0, 0.0f, false);
                Vec3 convergeTarget = targetHit.getType() == HitResult.Type.MISS
                        ? player.getEyePosition().add(aimDir.scale(48.0))
                        : targetHit.getLocation();
                Vec3 side = aimDir.cross(Math.abs(aimDir.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
                Vec3 camUp = side.cross(aimDir).normalize();
                Vec3 chest = player.position().add(0, 1.25, 0);

                // Launch up to 3 shots per tick for a sweeping meteor-storm feel
                for (int launched = 0; launched < 3 && !st.volleyQueue.isEmpty(); launched++) {
                    QueuedShot shot = st.volleyQueue.poll();
                    Vec3 origin = chest.add(side.scale(shot.sideOffset())).add(camUp.scale(shot.upOffset())).add(aimDir.scale(shot.fwdOffset()));
                    Vec3 dir = convergeTarget.subtract(origin);
                    if (dir.lengthSqr() < 1e-4) dir = aimDir;
                    launchProjectile(player, shot.state(), origin, dir.normalize(), true);
                }
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        FIRE_SFX, SoundSource.PLAYERS, 0.58f, 1.05f + (float) (Math.random() * 0.30));
            }
        }

        boolean newStowed = !holdsBlockDominion(player);
        boolean newHidden = inCutscene(player);
        boolean stateChanged = newStowed != st.stowed || newHidden != st.hiddenInCutscene;
        boolean unfolded = st.stowed && !newStowed;
        boolean stowedNow = !st.stowed && newStowed;
        st.stowed = newStowed;
        st.hiddenInCutscene = newHidden;

        if (stowedNow) {
            cancelVolleyInternal(player, st, false);
            st.rapidFiring = false;
            if (!st.reserve.isEmpty()) {
                world.playSound(null, player.getX(), player.getY(), player.getZ(),
                        UNFOLD_SFX, SoundSource.PLAYERS, 0.42f, 1.32f);
            }
        }

        // Wing Flight & Air-Step Stairs mobility controllers
        int mobilityEvent = BlockDominionRules.EVENT_SYNC;
        int mobEventBlockId = 0;
        double mobEx = player.getX(), mobEy = player.getY() + 1.2, mobEz = player.getZ();
        boolean mobilityChanged = false;

        if (st.wingFlying) {
            boolean grounded = player.onGround() || (st.meteorDiveActive && player.verticalCollisionBelow);
            boolean landingFromFlight = grounded && !st.volleyCharging
                    && (st.meteorDiveActive || (st.wingGlideMode && st.flightVel.y <= 0.08)
                    || (st.flightVertical < 0 && st.flightVel.y <= 0.02));
            boolean wingExpired = BlockDominionRules.wingFlightExpired(st.wingFlightTicks, GodWandConfig.SERVER.blockDominionWingMaxTicks);
            if (st.hiddenInCutscene) {
                // Pause flight safely during cutscenes and auto-resume once the cutscene ends!
                st.resumeFlightAfterCutscene = true;
                st.pausedWingFlightTicks = st.wingFlightTicks;
                stopWingFlightInternal(player, st, false);
                st.formation = BlockDominionBrain.FormationKind.WINGS_HOVER;
                st.sovereignPerchActive = false;
                st.safeFallUntil = now + 40;
                mobilityEvent = BlockDominionRules.EVENT_FLIGHT_END;
                mobilityChanged = true;
            } else if (st.mode != BlockDominionRules.Mode.MANUAL
                    || st.reserve.size() < BlockDominionRules.MIN_FLIGHT_BLOCKS
                    || landingFromFlight
                    || wingExpired) {
                // Only trigger Meteor Strike if Tier I+ actually ignited during a deliberate steep plunge!
                boolean meteorImpact = landingFromFlight && st.meteorDiveActive && st.meteorDiveTier >= 1;
                double dropBlocks = Double.isNaN(st.meteorDiveStartY) ? 0.0 : Math.max(0.0, st.meteorDiveStartY - player.getY());
                int impactTier = Math.max(1, st.meteorDiveTier);
                float impactCharge = BlockDominionRules.meteorDiveCharge(st.meteorDiveTicks, dropBlocks, st.reserve.size());
                // Asked here because the tier still grows during the dive. Refused: a plain, safe landing.
                boolean meteorRefused = meteorImpact && !SpellCasts.allow(player,
                        net.godwand.api.SpellMove.METEOR_DIVE, impactTier, impactCharge, false);
                boolean heroLand = landingFromFlight && !meteorImpact
                        && (st.flightVel.lengthSqr() > 0.28 * 0.28 || st.flightVel.y < -0.09);
                Vec3 landVel = st.flightVel;
                stopWingFlightInternal(player, st, false);
                if (meteorRefused) {
                    st.safeFallUntil = now + 20;
                    player.setDeltaMovement(Vec3.ZERO);
                    player.hurtMarked = true;
                    mobilityEvent = BlockDominionRules.EVENT_FLIGHT_END;
                } else if (meteorImpact) {
                    // Multi-tier Meteor Strike detonation: blazing volcanic crater + apocalyptic AoE + zero fall damage!
                    st.safeFallUntil = now + 20;
                    detonateMeteorStrike(world, player, st, landVel, impactTier, impactCharge);
                    if (BlockDominionRules.shouldStartLandingCooldown(GodWandConfig.SERVER.blockDominionLandingCooldown, true, false)) {
                        startWingCooldown(player, net.godwand.api.SpellMove.METEOR_DIVE);
                    }
                    mobilityEvent = BlockDominionRules.EVENT_METEOR_STRIKE;
                    mobEventBlockId = impactTier;
                    mobEy = player.getY() + 0.15;
                } else if (heroLand) {
                    // Superhero Seismic Upheaval touchdown: damp slide, zero fall damage, radial pressure & mob pop-up!
                    st.safeFallUntil = now + 14;
                    player.setDeltaMovement(landVel.x * 0.22, 0.0, landVel.z * 0.22);
                    player.hurtMarked = true;
                    Vec3 landPos = player.position();
                    AABB shockBox = new AABB(landPos, landPos).inflate(5.8, 2.5, 5.8);
                    for (LivingEntity nearby : SpellDamage.collectLivingTargets(world, shockBox,
                            e -> e.isAlive() && !SpellDamage.isCaster(e, player) && SpellDamage.affects(e, player))) {
                        double d = SpellDamage.distanceToBox(nearby, landPos);
                        if (d <= 5.8) {
                            double falloff = Math.max(0.30, 1.0 - d / 5.8);
                            Vec3 out = nearby.position().subtract(landPos);
                            Vec3 horiz = new Vec3(out.x, 0, out.z);
                            Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
                            if (KiServer.unmoved(nearby, player)) continue;
                            nearby.setDeltaMovement(nearby.getDeltaMovement().add(dir.scale(0.55 * falloff)).add(0, 0.42 * falloff, 0));
                            nearby.hurtMarked = true;
                        }
                    }
                    Services.NETWORK.sendToNearby(world, landPos, SYNC_RADIUS,
                            new CannonPressurePayload(landPos.add(0, 0.15, 0), new Vec3(0, -1, 0), 2, new Vec3(0, 1, 0)));
                    Services.NETWORK.sendToNearby(world, landPos, 48.0, new CinematicFxPayload(
                            CinematicFxPayload.EVENT_TRAUMA_SHAKE, landPos.x, landPos.y, landPos.z, 0.56f, 14));
                    Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                            CinematicFxPayload.EVENT_FOV_PUNCH, landPos.x, landPos.y, landPos.z, 1.09f, 8));
                    world.playSound(null, landPos.x, landPos.y, landPos.z,
                            SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 1.15f, 0.65f);
                    if (BlockDominionRules.shouldStartLandingCooldown(GodWandConfig.SERVER.blockDominionLandingCooldown, false, true)) {
                        startWingCooldown(player, net.godwand.api.SpellMove.BLOCK_WINGS);
                    }
                    mobilityEvent = BlockDominionRules.EVENT_HERO_LAND;
                    mobEy = player.getY() + 0.1;
                } else if (wingExpired) {
                    st.safeFallUntil = Math.max(st.safeFallUntil, now + 40);
                    startWingCooldown(player, net.godwand.api.SpellMove.BLOCK_WINGS);
                    mobilityEvent = BlockDominionRules.EVENT_FLIGHT_END;
                } else {
                    mobilityEvent = BlockDominionRules.EVENT_FLIGHT_END;
                }
                mobilityChanged = true;
            } else {
                st.wingFlightTicks++;
                if (player.getAbilities().flying) {
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
                player.setNoGravity(true);
                if (player.isFallFlying()) player.stopFallFlying();
                if (player.isSwimming()) player.setSwimming(false);
                player.fallDistance = 0.0f;
                boolean wasBoosting = st.wingBoosting;
                boolean boostKey = st.flightBoostInput && !st.boostHeldBack;
                int prevMeteorTier = st.meteorDiveTier;
                int blockCount = st.reserve.size();
                float yawRad = (float) Math.toRadians(player.getYRot());
                Vec3 yawFwd = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
                if (st.volleyCharging) {
                    // Lock into regal midair hover while charging Aerial Orbital Meteor Barrage
                    st.flightVel = BlockDominionRules.stepFlightVelocity(
                            st.flightVel, player.getViewVector(1.0f), yawFwd, 0, 0, Math.max(0, st.flightVertical), false, blockCount);
                    st.wingBoosting = false;
                } else if (st.wingGlideMode) {
                    boolean glideBoost = boostKey || st.flightVertical > 0 && !st.boostHeldBack;
                    st.flightVel = BlockDominionRules.stepGlideVelocity(
                            st.flightVel, player.getViewVector(1.0f), yawFwd, st.flightStrafe, glideBoost, blockCount);
                    st.wingBoosting = glideBoost && st.flightVel.lengthSqr() > 0.65 * 0.65;
                } else {
                    st.flightVel = BlockDominionRules.stepFlightVelocity(
                            st.flightVel, player.getViewVector(1.0f), yawFwd,
                            st.flightForward, st.flightStrafe, st.flightVertical, boostKey, blockCount);
                    st.wingBoosting = boostKey && st.flightVel.lengthSqr() > 0.55 * 0.55;
                }
                player.setDeltaMovement(st.flightVel);

                // Multi-Tier Meteor Dive Escalation (Tier I -> Tier II Inferno Comet -> Tier III CATACLYSM!)
                boolean divingNow = !st.volleyCharging
                        && BlockDominionRules.isSteepMeteorDive(player.getViewVector(1.0f), st.flightVel, st.wingGlideMode);
                st.meteorDiveTicks = BlockDominionRules.stepMeteorDiveTicks(st.meteorDiveTicks, divingNow, st.flightVel);
                if (divingNow && st.meteorDiveTicks > 0) {
                    if (Double.isNaN(st.meteorDiveStartY) || player.getY() > st.meteorDiveStartY) {
                        st.meteorDiveStartY = player.getY();
                    }
                } else if (st.meteorDiveTicks == 0) {
                    st.meteorDiveStartY = Double.NaN;
                }
                double dropBlocks = Double.isNaN(st.meteorDiveStartY) ? 0.0 : Math.max(0.0, st.meteorDiveStartY - player.getY());
                int nextTier = BlockDominionRules.meteorDiveTier(st.meteorDiveTicks, dropBlocks, blockCount, -st.flightVel.y);
                st.meteorDiveTier = nextTier;
                st.meteorDiveActive = nextTier >= 1;
                if (nextTier != prevMeteorTier) {
                    mobilityChanged = true;
                    if (nextTier == 1 && prevMeteorTier == 0) {
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.05f, 6));
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.28f, 6));
                        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                                METEOR_IGNITE_SFX, SoundSource.PLAYERS, 0.36f, 1.15f);
                    } else if (nextTier == 2 && prevMeteorTier < 2) {
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.07f, 7));
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.40f, 8));
                        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                                METEOR_IGNITE_SFX, SoundSource.PLAYERS, 0.48f, 0.96f);
                    } else if (nextTier == 3 && prevMeteorTier < 3) {
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.10f, 9));
                        Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                                CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.54f, 10));
                        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                                METEOR_IGNITE_SFX, SoundSource.PLAYERS, 0.60f, 0.80f);
                    }
                }
                // Subtle rhythmic atmospheric fire-crackle pops while plunging (kept comfortable; big boom saved for impact!)
                if (nextTier >= 1) {
                    int boomInterval = nextTier == 3 ? 5 : (nextTier == 2 ? 7 : 9);
                    if (now % boomInterval == 0) {
                        float pitchJitter = (float) ((now * 17 % 7) * 0.04);
                        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS,
                                0.24f + nextTier * 0.08f, 0.85f - nextTier * 0.06f + pitchJitter);
                    }
                }
                // Keep camera rock-steady during plunge (zero jerky periodic camera shake, zero lens-blocking sprites!)
                if (nextTier >= 2 && (now % 3 == 0)) {
                    world.sendParticles(ParticleTypes.LAVA, player.getX(), player.getY() - 0.65, player.getZ(),
                            nextTier == 3 ? 3 : 2, 0.45, 0.15, 0.45, 0.03);
                }

                // High-speed Wing-Blade Flyby: swooping fast slices any target clipped by the wingspan!
                if (!st.volleyCharging) {
                    applyWingBladeSlash(world, player, st, now, yawFwd);
                }

                // Sovereign Perch: calm idle Hover for ~1.7s -> materialize floating stone pedestal & fold guardian wings!
                boolean idleHover = !st.wingGlideMode && !st.volleyCharging && !st.wingBoosting && !st.meteorDiveActive
                        && st.flightForward == 0 && st.flightStrafe == 0 && st.flightVertical == 0
                        && st.flightVel.lengthSqr() < 0.015;
                if (idleHover) {
                    st.hoverIdleTicks = Math.min(200, st.hoverIdleTicks + 1);
                } else {
                    st.hoverIdleTicks = 0;
                }
                boolean perchNow = st.hoverIdleTicks >= BlockDominionRules.PERCH_IDLE_TICKS;
                if (perchNow != st.sovereignPerchActive) {
                    st.sovereignPerchActive = perchNow;
                    mobilityChanged = true;
                }
                // Only force-push velocity to client when not driven by client's own synchronized prediction
                if (now - st.lastFlightPacketTick > 4) {
                    player.hurtMarked = true;
                }
                if (st.wingBoosting && !wasBoosting) {
                    mobilityChanged = true;
                    mobilityEvent = BlockDominionRules.EVENT_FLIGHT_BOOST;
                    Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                            CinematicFxPayload.EVENT_FOV_PUNCH, player.getX(), player.getY(), player.getZ(), 1.13f, 10));
                    Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                            CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.34f, 7));
                } else if (!st.wingBoosting && wasBoosting) {
                    mobilityChanged = true;
                }
            }
        } else {
            if (st.resumeFlightAfterCutscene && !st.hiddenInCutscene) {
                st.resumeFlightAfterCutscene = false;
                int resumedTicks = st.pausedWingFlightTicks;
                st.pausedWingFlightTicks = 0;
                if (st.mode == BlockDominionRules.Mode.MANUAL
                        && st.reserve.size() >= BlockDominionRules.MIN_FLIGHT_BLOCKS
                        && !player.onGround() && player.isAlive() && !player.isSpectator()) {
                    if (setWingFlight(player, true, false)) {
                        st.wingFlightTicks = resumedTicks;
                    }
                    st.safeFallUntil = now + 20;
                    mobilityChanged = true;
                }
            }
            st.hoverIdleTicks = 0;
            st.meteorDiveTicks = 0;
            st.meteorDiveStartY = Double.NaN;
            if (st.sovereignPerchActive || st.meteorDiveActive || st.meteorDiveTier != 0) {
                st.sovereignPerchActive = false;
                st.meteorDiveActive = false;
                st.meteorDiveTier = 0;
                mobilityChanged = true;
            }
        }

        // Tick active Sky Pillar lift / perch support
        if (st.activePillar != null) {
            tickActivePillar(world, player, st, now);
        }

        // Tick up to 3 simultaneous active Monolith Cages: Phase 1 seal -> Phase 2 spear forging -> Phase 3 impale execution!
        if (!st.activeCages.isEmpty()) {
            for (ActiveCage cage : new ArrayList<>(st.activeCages)) {
                Entity raw = world.dimension().equals(cage.dimension) ? world.getEntity(cage.targetId) : null;
                if (!(raw instanceof LivingEntity target) || now >= cage.endTick
                        || (!target.isAlive() && !cage.impaled)) {
                    releaseCage(player, st, cage, true);
                    mobilityChanged = true;
                } else {
                    // The hold lets go of a player whose Instinct is up.
                    if (KiServer.unmoved(target, player)) {
                        releaseCage(player, st, cage, true);
                        mobilityChanged = true;
                        continue;
                    }
                    long cageAge = now - cage.startTick;
                    if (!cage.impaled && cageAge == 7) {
                        // Heavy iron-maiden prison slam crunch right as the 6 pillars lock shut!
                        world.playSound(null, cage.anchor.x, cage.anchor.y, cage.anchor.z,
                                SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 0.95f, 0.56f);
                        world.playSound(null, cage.anchor.x, cage.anchor.y, cage.anchor.z,
                                IMPACT_SFX, SoundSource.PLAYERS, 0.55f, 0.72f);
                    }
                    if (!cage.impaled && cageAge == BlockDominionRules.CAGE_SPEAR_FORM_TICK) {
                        world.playSound(null, cage.anchor.x, cage.anchor.y, cage.anchor.z,
                                CAGE_FORGE_SFX, SoundSource.PLAYERS, 0.98f, 1.00f);
                    }
                    if (!cage.impaled && cageAge >= BlockDominionRules.CAGE_IMPALE_TICK) {
                        executeCageImpale(world, player, st, cage, target, now);
                    } else if (target.isAlive()) {
                        Vec3 pull = cage.anchor.subtract(target.position()).scale(0.32);
                        holdUp(target);
                        target.setDeltaMovement(pull);
                        target.fallDistance = 0.0f;
                        target.hurtMarked = true;
                    }
                }
            }
        }

        // Liquid Stride and Air-Step Stairs disabled — focus strictly on Defense, Offense, and Wing Flight
        st.liquidStrideActive = false;
        st.airStairsActive = false;
        st.stairAscending = false;

        // QoL Rain Umbrella check every 4 ticks (shelters player when standing under open rain/snow!)
        if ((now + player.getId()) % 4 == 0) {
            BlockPos headAbove = player.blockPosition().above(2);
            boolean rainNow = world.isRaining() && world.canSeeSky(headAbove);
            if (rainNow != st.rainingOverhead) {
                st.rainingOverhead = rainNow;
                mobilityChanged = true;
            }
        }

        if (st.safeFallUntil >= now) {
            player.fallDistance = 0.0f;
        }

        // Prevent dedicated Survival servers (allow-flight=false) from kicking players using Block Wings, Sky Pillar, Stairs or Liquid Stride!
        if ((st.wingFlying || st.activePillar != null || st.airStairsActive || st.liquidStrideActive || st.safeFallUntil >= now) && player.connection != null) {
            ((net.godwand.mixin.ServerGamePacketListenerAccessor) player.connection).godwand$setAboveGroundTickCount(0);
        }

        boolean autoDefense = isAutoDefenseActive(player, st);

        // Kinetic Deflect: when a shield formation is raised, proactively catch & reflect (or shatter) incoming hostile projectiles!
        if (autoDefense && st.mode == BlockDominionRules.Mode.MANUAL && st.formation.isShield()
                && !st.hiddenInCutscene && !st.reserve.isEmpty()) {
            if (tryProactiveKineticDeflect(world, player, st, now)) {
                stateChanged = true;
            }
        }

        // Milestone 2+3+4+5 Block Brain: scan threats every 2 ticks and update defensive/mobility/offensive/QoL formation
        boolean brainChanged = false;
        if (st.mode == BlockDominionRules.Mode.MANUAL && !st.hiddenInCutscene
                && ((now + player.getId()) % 2 == 0 || stateChanged || mobilityChanged)) {
            List<BlockDominionBrain.ThreatSample> threats = (!autoDefense || st.reserve.isEmpty() || st.volleyCharging)
                    ? List.of() : scanThreats(world, player);
            BlockDominionBrain.BrainPlan plan = BlockDominionBrain.plan(
                    threats, st.reserve.size(), st.stowed, st.volleyCharging,
                    st.wingFlying, st.wingBoosting, st.airStairsActive, st.rapidFiring, st.rainingOverhead,
                    st.liquidStrideActive, st.sovereignPerchActive, st.meteorDiveActive);
            if (plan.kind() != st.formation
                    || (plan.kind().isShield() && (BlockDominionBrain.directionChangedSignificantly(plan.primaryDir(), st.threatPrimary)
                    || BlockDominionBrain.directionChangedSignificantly(plan.secondaryDir(), st.threatSecondary)))) {
                st.formation = plan.kind();
                st.threatPrimary = plan.primaryDir();
                st.threatSecondary = plan.secondaryDir();
                brainChanged = true;
            }
        } else if (st.mode != BlockDominionRules.Mode.MANUAL) {
            st.formation = BlockDominionBrain.FormationKind.IDLE;
        }

        if (stateChanged || brainChanged || mobilityChanged) {
            int evt = stowedNow ? BlockDominionRules.EVENT_STOW
                    : unfolded ? BlockDominionRules.EVENT_UNFOLD
                    : mobilityEvent != BlockDominionRules.EVENT_SYNC ? mobilityEvent
                    : BlockDominionRules.EVENT_SYNC;
            sync(player, st, evt, mobEx, mobEy, mobEz, mobEventBlockId);
            return;
        }

        if (now - st.lastHeartbeatTick >= 40) {
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
        }
    }

    /**
     * Checks if the player is walking directly atop or skimming a water or lava surface (within 0.65 blocks).
     * Returns the target standing Y atop the fluid surface, or {@code Double.NaN} if not over liquid.
     */
    private static double findLiquidStrideSurface(ServerLevel world, ServerPlayer player) {
        BlockPos feet = player.blockPosition();
        BlockPos[] probe = {feet, feet.below()};
        for (BlockPos p : probe) {
            if (!world.hasChunkAt(p) || !world.isInWorldBounds(p)) continue;
            if (!world.getFluidState(p).isEmpty() && world.getFluidState(p.above()).isEmpty()) {
                double surface = p.getY() + 0.96;
                if (player.getY() <= surface + 0.55 && player.getY() >= p.getY() - 0.15) {
                    return surface;
                }
            }
        }
        return Double.NaN;
    }

    /**
     * Kinetic Deflect: proactively catches incoming hostile projectiles hitting the raised Block Shield
     * and fires them straight back toward their shooter!
     */
    /** Slices mobs/enemies clipped by the Block Wings during high-speed flybys without altering wing geometry. */
    private static void applyWingBladeSlash(ServerLevel world, ServerPlayer player, PlayerState st, long now, Vec3 yawFwd) {
        int blockCount = st.reserve.size();
        double halfSpan = BlockDominionRules.wingSlashHalfSpan(blockCount);
        if (halfSpan <= 0.0) return;

        double speed = Math.max(st.flightVel.length(), player.getDeltaMovement().length());
        if (speed < BlockDominionRules.WING_SLASH_MIN_SPEED) {
            if (!st.wingSlashCooldowns.isEmpty() && (now % 20 == 0)) {
                st.wingSlashCooldowns.values().removeIf(until -> until <= now);
            }
            return;
        }

        if (!st.wingSlashCooldowns.isEmpty()) {
            st.wingSlashCooldowns.values().removeIf(until -> until <= now);
        }

        Vec3 fwd = yawFwd.lengthSqr() > 1e-4 ? yawFwd.normalize() : new Vec3(0, 0, 1);
        Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
        Vec3 wingCenter = player.position().add(0.0, 1.05, 0.0);
        double minFwd = -2.2;
        double maxFwd = 1.6 + speed * 0.85;
        AABB scan = player.getBoundingBox().inflate(halfSpan + 0.8, 1.85, halfSpan + 0.8);

        var cfg = GodWandConfig.SERVER;
        BlockState wingMat = st.reserve.get(blockCount - 1);
        boolean slicedAny = false;

        UUID previousSelf = SELF_DAMAGE_CASTER.get();
        SELF_DAMAGE_CASTER.set(player.getUUID());
        try {
            for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class, scan,
                    e -> e.isAlive() && !SpellDamage.isCaster(e, player) && SpellDamage.affects(e, player))) {
                Long readyAt = st.wingSlashCooldowns.get(target.getId());
                if (readyAt != null && readyAt > now) continue;

                Vec3 rel = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0).subtract(wingCenter);
                double lateral = rel.dot(right);
                if (Math.abs(lateral) > halfSpan) continue;
                double along = rel.dot(fwd);
                if (along < minFwd || along > maxFwd) continue;
                if (Math.abs(rel.y) > 1.75) continue;

                float dmg = BlockDominionRules.wingSlashDamage(speed, cfg.blockDominionDamage, cfg.damageMultiplier, target instanceof Mob);
                if (dmg <= 0.0f) continue;
                if (!SpellCasts.allow(player, net.godwand.api.SpellMove.WING_SLASH)) continue;

                SpellDamage.hurt(target, world.damageSources().fallingBlock(player), dmg);
                st.wingSlashCooldowns.put(target.getId(), now + BlockDominionRules.WING_SLASH_HIT_COOLDOWN_TICKS);

                // Clean outward slice knockback (cross-version safe via Entity.push)
                double sideSign = lateral >= 0.0 ? 1.0 : -1.0;
                Vec3 kick = right.scale(sideSign * 0.55).add(fwd.scale(0.35)).add(0.0, 0.28, 0.0);
                if (!KiServer.unmoved(target, player))
                target.push(kick.x, kick.y, kick.z);

                Vec3 hitPos = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
                world.sendParticles(ParticleTypes.SWEEP_ATTACK, hitPos.x, hitPos.y, hitPos.z, 1, 0.0, 0.0, 0.0, 0.0);
                world.sendParticles(ParticleTypes.CRIT, hitPos.x, hitPos.y, hitPos.z, 6, 0.35, 0.35, 0.35, 0.16);
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wingMat),
                        hitPos.x, hitPos.y, hitPos.z, 6, 0.30, 0.30, 0.30, 0.14);
                slicedAny = true;
            }
        } finally {
            if (previousSelf == null) SELF_DAMAGE_CASTER.remove();
            else SELF_DAMAGE_CASTER.set(previousSelf);
        }

        if (slicedAny) {
            float pitch = 1.05f + Mth.clamp((float) ((speed - 0.85) * 0.18), 0.0f, 0.30f);
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95f, pitch);
            Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.22f, 4));
        }
    }

    private static boolean tryProactiveKineticDeflect(ServerLevel world, ServerPlayer player, PlayerState st, long now) {
        Vec3 center = player.position().add(0, 1.15, 0);
        AABB box = player.getBoundingBox().inflate(3.1);
        boolean interceptedAny = false;
        BlockState lastParriedState = null;
        Vec3 lastThreatDir = null;

        for (Entity entity : world.getEntities(player, box, Entity::isAlive)) {
            if (st.reserve.isEmpty()) break;
            if (!(entity instanceof Projectile proj)) continue;
            if (proj instanceof DominionBlockProjectileEntity) continue;
            if (proj.onGround()) continue;
            if (SpellDamage.isCaster(proj.getOwner(), player)) continue;
            Vec3 vel = proj.getDeltaMovement();
            if (vel.lengthSqr() < 0.04) continue;
            Vec3 toPlayer = center.subtract(proj.position());
            if (toPlayer.dot(vel) <= 0.0) continue; // Moving away already!
            // Require projectile to be within close intercept distance now or on its next tick
            double distNowSq = toPlayer.lengthSqr();
            double distNextSq = center.subtract(proj.position().add(vel)).lengthSqr();
            if (distNowSq > 2.85 * 2.85 && distNextSq > 2.65 * 2.65) continue;

            float estDamage = estimateProjectileDamage(proj);
            int cost = BlockDominionRules.parryBlockCost(estDamage);
            boolean free = st.postParryInvulnUntil >= now
                    && estDamage <= Math.max(BlockDominionRules.PARRY_DAMAGE_PER_BLOCK, st.postParryBlockedAmount);
            if (!free && st.reserve.size() < cost) {
                continue; // Let tryAbsorbDamage handle heavy Guard Break bleed-through cleanly
            }

            BlockState parriedState = st.reserve.get(st.reserve.size() - 1);
            if (!free) {
                for (int i = 0; i < cost && !st.reserve.isEmpty(); i++) {
                    parriedState = st.reserve.remove(st.reserve.size() - 1);
                }
                if (st.reserve.isEmpty()) st.conjuredReserve = false;
                st.postParryInvulnUntil = now + BlockDominionRules.PARRY_INVULN_TICKS;
                st.postParryBlockedAmount = estDamage;
            }

            Vec3 threatDir = proj.position().subtract(center);
            threatDir = threatDir.lengthSqr() > 1e-4 ? threatDir.normalize() : player.getViewVector(1.0f);

            // Prevent infinite 2-player PvP ping-pong: reflect at most once; shatter already-deflected projectiles cleanly!
            if (DEFLECTED_PROJECTILES.containsKey(proj)) {
                proj.discard();
            } else {
                DEFLECTED_PROJECTILES.put(proj, Boolean.TRUE);
                deflectProjectile(world, player, proj);
            }

            Vec3 parryPoint = center.add(threatDir.scale(1.35));
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, parriedState),
                    parryPoint.x, parryPoint.y, parryPoint.z, 12, 0.25, 0.25, 0.25, 0.16);
            world.sendParticles(ParticleTypes.CRIT, parryPoint.x, parryPoint.y, parryPoint.z, 6, 0.2, 0.2, 0.2, 0.14);
            lastParriedState = parriedState;
            lastThreatDir = threatDir;
            interceptedAny = true;
        }
        if (interceptedAny && lastParriedState != null && lastThreatDir != null) {
            Services.NETWORK.sendToPlayer(player, new CinematicFxPayload(
                    CinematicFxPayload.EVENT_TRAUMA_SHAKE, player.getX(), player.getY(), player.getZ(), 0.20f, 5));
            sync(player, st, BlockDominionRules.EVENT_PARRY, lastThreatDir.x, lastThreatDir.y, lastThreatDir.z, Block.getId(lastParriedState));
        }
        return interceptedAny;
    }

    private static float estimateProjectileDamage(Projectile proj) {
        double speed = proj.getDeltaMovement().length();
        return (float) Math.max(4.0, Math.ceil(speed * 3.0));
    }

    private static void deflectProjectile(ServerLevel world, ServerPlayer defender, Projectile proj) {
        Entity origOwner = proj.getOwner();
        Vec3 shooterPos = (origOwner instanceof LivingEntity l && l.isAlive() && !SpellDamage.isCaster(l, defender))
                ? l.position().add(0, l.getBbHeight() * 0.65, 0) : null;
        Vec3 deflected = BlockDominionRules.deflectVelocity(proj.getDeltaMovement(), proj.position(), shooterPos, 1.85);
        proj.setOwner(defender);
        proj.setDeltaMovement(deflected);
        proj.hasImpulse = true;
        proj.hurtMarked = true;
    }

    /** Scans within 16 blocks for incoming projectiles, imminent explosions and hostile mobs targeting the player. */
    private static List<BlockDominionBrain.ThreatSample> scanThreats(ServerLevel world, ServerPlayer player) {
        List<BlockDominionBrain.ThreatSample> threats = new ArrayList<>();
        Vec3 center = player.position().add(0, 1.15, 0);
        AABB box = player.getBoundingBox().inflate(BlockDominionBrain.THREAT_SCAN_RADIUS);

        for (Entity entity : world.getEntities(player, box, Entity::isAlive)) {
            if (entity.isSpectator()) continue;
            if (entity instanceof Projectile proj) {
                if (proj.onGround()) continue;
                if (proj instanceof DominionBlockProjectileEntity && SpellDamage.isCaster(proj.getOwner(), player)) continue;
                if (SpellDamage.isCaster(proj.getOwner(), player)) continue;
                if (BlockDominionBrain.isIncomingProjectile(center, proj.position(), proj.getDeltaMovement())) {
                    Vec3 dir = proj.position().subtract(center);
                    double dist = dir.length();
                    if (dist > 0.05) {
                        threats.add(new BlockDominionBrain.ThreatSample(dir, 14.0 + (16.0 - dist), false));
                    }
                }
            } else if (entity instanceof PrimedTnt tnt) {
                Vec3 dir = tnt.position().add(0, 0.5, 0).subtract(center);
                double dist = dir.length();
                if (dist <= 9.0 && dist > 0.05) {
                    threats.add(new BlockDominionBrain.ThreatSample(dir, 22.0 + (9.0 - dist), true));
                }
            } else if (entity instanceof Creeper creeper) {
                Vec3 dir = creeper.position().add(0, 0.9, 0).subtract(center);
                double dist = dir.length();
                boolean fusing = creeper.isIgnited() || creeper.getSwellDir() > 0;
                if ((fusing && dist <= 7.0) || (creeper.getTarget() == player && dist <= 5.5)) {
                    if (dist > 0.05) {
                        threats.add(new BlockDominionBrain.ThreatSample(dir, fusing ? 24.0 : 9.0, fusing));
                    }
                }
            } else if (entity instanceof Mob mob && mob.getTarget() == player) {
                Vec3 dir = mob.position().add(0, mob.getBbHeight() * 0.5, 0).subtract(center);
                double dist = dir.length();
                boolean ranged = mob instanceof RangedAttackMob;
                double maxRange = ranged ? 15.0 : 6.5;
                if (dist <= maxRange && dist > 0.05) {
                    threats.add(new BlockDominionBrain.ThreatSample(dir, (ranged ? 5.0 : 8.5) + (maxRange - dist) * 0.4, false));
                }
            }
        }
        return threats;
    }

    /** True when there is at least ~1.2 blocks of open air directly beneath the player's feet (stepping off a ledge). */
    private static boolean hasDropBelow(ServerLevel world, ServerPlayer player) {
        BlockPos feet = BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ());
        BlockPos below1 = feet.below();
        if (!world.isInWorldBounds(below1) || !world.hasChunkAt(below1)) return false;
        return world.getBlockState(feet).getCollisionShape(world, feet).isEmpty()
                && world.getBlockState(below1).getCollisionShape(world, below1).isEmpty();
    }

    /** Deactivates Block Dominion, dropping all reserve blocks in a spiral around the player. */
    public static void deactivate(ServerPlayer player, boolean died) {
        if (player == null) return;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        cancelVolleyInternal(player, st, false);
        stopWingFlightInternal(player, st, false);
        releaseAllCages(player, st, true);
        if (st.activePillar != null) {
            if (!died) {
                recallActivePillar(player.serverLevel(), player, st, true);
            } else {
                st.activePillar = null;
                player.setNoGravity(false);
            }
        }
        st.airStairsActive = false;
        st.liquidStrideActive = false;
        st.sovereignPerchActive = false;
        st.hoverIdleTicks = 0;
        st.rapidFiring = false;
        st.volleyQueue.clear();
        if (!st.reserve.isEmpty()) {
            dropReserveSpiral(player, st, died);
        }
        st.mode = BlockDominionRules.Mode.OFF;
        st.stowed = false;
        sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY(), player.getZ(), 0);
        if (died || st.recall == null) {
            STATES.remove(player.getUUID());
        }
    }

    public record SavedState(BlockDominionRules.Mode mode, List<String> blockIds, boolean conjured) {}

    /** Snapshots active Block Dominion mode + reserve (including active Sky Pillar blocks) for world persistence. */
    public static SavedState snapshotForPersistence(ServerPlayer player) {
        if (player == null) return null;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null || st.mode == BlockDominionRules.Mode.OFF) return null;
        int cap = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        List<String> ids = new ArrayList<>(Math.min(cap, st.reserve.size() + (st.activePillar == null ? 0 : st.activePillar.blocks.size())));
        for (BlockState bs : st.reserve) {
            if (ids.size() >= cap) break;
            if (bs != null && !bs.isAir()) {
                ids.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bs.getBlock()).toString());
            }
        }
        if (st.activePillar != null) {
            for (BlockState bs : st.activePillar.blocks) {
                if (ids.size() >= cap) break;
                if (bs != null && !bs.isAir()) {
                    ids.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bs.getBlock()).toString());
                }
            }
        }
        return new SavedState(st.mode, ids, st.conjuredReserve);
    }

    /** Restores Block Dominion mode & saved orbiting reserve when a player rejoins the world. */
    public static void restoreFromPersistence(ServerPlayer player, BlockDominionRules.Mode mode, List<BlockState> blocks, boolean conjured) {
        if (player == null || mode == null || mode == BlockDominionRules.Mode.OFF) return;
        int cap = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        PlayerState st = stateOf(player.getUUID());
        st.mode = mode;
        st.reserve.clear();
        if (blocks != null) {
            for (BlockState bs : blocks) {
                if (st.reserve.size() >= cap) break;
                if (bs != null && !bs.isAir()) st.reserve.add(bs);
            }
        }
        st.conjuredReserve = conjured && !st.reserve.isEmpty();
        st.stowed = !holdsBlockDominion(player);
        st.hiddenInCutscene = inCutscene(player);
        st.lastHeartbeatTick = -100;
        sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
        // Trigger a rapid follow-up heartbeat so the client receives the full state even if ClientLevel finishes loading a few ticks after join.
        st.lastHeartbeatTick = -100;
    }

    /** Clears runtime Block Dominion state on disconnect WITHOUT dropping saved reserve blocks onto the ground. */
    public static void onDisconnectPreservingState(ServerPlayer player) {
        if (player == null) return;
        AUTO_DEFENSE_PREF.remove(player.getUUID());
        PlayerState st = STATES.remove(player.getUUID());
        if (st == null) return;
        cancelVolleyInternal(player, st, false);
        stopWingFlightInternal(player, st, false);
        releaseAllCages(player, st, true);
        if (st.activePillar != null) {
            st.activePillar = null;
            player.setNoGravity(false);
        }
        st.reserve.clear();
        st.volleyQueue.clear();
        st.mode = BlockDominionRules.Mode.OFF;
    }

    public static void onLeave(ServerPlayer player, boolean died) {
        deactivate(player, died);
        if (died) STATES.remove(player.getUUID());
    }

    /**
     * Cleanly transitions Block Dominion across Nether/End portals without losing reserve or leaving stale gameTime timers.
     * Deactivates cleanly only if the destination dimension is blacklisted.
     */
    public static void onDimensionChange(ServerPlayer player) {
        if (player == null) return;
        PlayerState st = STATES.get(player.getUUID());
        if (st == null) return;
        ServerLevel world = player.serverLevel();
        if (!GodWandConfig.SERVER.isDimensionAllowed(world.dimension().location().toString())) {
            deactivate(player, false);
            return;
        }
        cancelVolleyInternal(player, st, false);
        stopWingFlightInternal(player, st, false);
        releaseAllCages(player, st, false);
        if (st.activePillar != null) {
            recallActivePillar(world, player, st, false);
        }
        st.seismicWaves.clear();
        st.volleyQueue.clear();
        st.wingSlashCooldowns.clear();
        st.resumeFlightAfterCutscene = false;
        st.rapidFiring = false;
        st.recall = null;
        // Reset all per-dimension gameTime timestamps so cooldowns/heartbeats never freeze on a dimension with a different clock
        st.lastHeartbeatTick = -1;
        st.lastFlightPacketTick = -1000;
        st.lastStepEventTick = -1000;
        st.lastPickupTick = -1000;
        st.lastSurgeTick = -1000;
        st.lastCageTick = -1000;
        st.lastPillarTick = -1000;
        st.postParryInvulnUntil = -1;
        st.postParryBlockedAmount = 0.0f;
        st.safeFallUntil = world.getGameTime() + 20;
        if (st.mode != BlockDominionRules.Mode.OFF) {
            st.stowed = !holdsBlockDominion(player);
            st.hiddenInCutscene = inCutscene(player);
            sync(player, st, BlockDominionRules.EVENT_SYNC, player.getX(), player.getY() + 1.2, player.getZ(), 0);
            // Force a rapid follow-up heartbeat 8 ticks later in case client finished loading destination ClientLevel after portal packet
            st.lastHeartbeatTick = world.getGameTime() - 32;
        }
    }

    public static void clearAll() {
        STATES.clear();
        AUTO_DEFENSE_PREF.clear();
        DEFLECTED_PROJECTILES.clear();
        SELF_DAMAGE_CASTER.remove();
        SHIELD_BREAK_BYPASS.remove();
        clientPerchedPillarEntityId = -1;
        clientElytraSuppressedEntityId = -1;
    }

    private static void dropReserveSpiral(ServerPlayer player, PlayerState st, boolean died) {
        ServerLevel world = player.serverLevel();
        int count = st.reserve.size();
        if (count == 0) {
            st.conjuredReserve = false;
            return;
        }

        // Safe Mode or conjured reserve: dissolve cleanly into particles (never place/dupe blocks in world!)
        if (!canModifyTerrain() || st.conjuredReserve) {
            int bursts = Math.min(count, 12);
            for (int i = 0; i < bursts; i++) {
                BlockState bs = st.reserve.get((i * count) / bursts);
                double ang = (Math.PI * 2.0 * i) / bursts;
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bs),
                        player.getX() + Math.cos(ang) * 1.4, player.getY() + 1.1, player.getZ() + Math.sin(ang) * 1.4,
                        5, 0.25, 0.25, 0.25, 0.12);
            }
            st.reserve.clear();
            st.conjuredReserve = false;
            st.recall = null;
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    UNFOLD_SFX, SoundSource.PLAYERS, 0.72f, 0.78f);
            return;
        }

        int[][] offsets = BlockDominionRules.spiralDropOffsets(count);
        BlockPos origin = player.blockPosition();
        List<DroppedBlock> dropped = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            BlockState blockState = st.reserve.get(i);
            int tx = origin.getX() + offsets[i][0];
            int tz = origin.getZ() + offsets[i][1];
            if (!world.getChunkSource().hasChunk(tx >> 4, tz >> 4)) {
                continue; // Unloaded chunk: do not force-load (§1.2)
            }
            BlockPos landingPos = findDropLandingPos(world, tx, tz, origin.getY());
            if (landingPos == null) continue;
            BlockState below = world.getBlockState(landingPos.below());
            BlockState atLanding = world.getBlockState(landingPos);

            // If column is water/lava, spawn falling block with dropItem=true so it drops cleanly instead of replacing liquid
            boolean liquidColumn = !below.getFluidState().isEmpty() || !atLanding.getFluidState().isEmpty();
            int dropHeight = 1 + (i % 3);
            int spawnY = landingPos.getY();
            for (int h = 1; h <= dropHeight; h++) {
                BlockPos candidate = landingPos.above(h);
                if (world.isInWorldBounds(candidate) && world.getBlockState(candidate).isAir()) {
                    spawnY = candidate.getY();
                } else {
                    break;
                }
            }
            BlockPos spawnPos = new BlockPos(tx, spawnY, tz);
            if (!world.isInWorldBounds(spawnPos) || !world.getBlockState(spawnPos).isAir()) {
                if (!liquidColumn && world.isInWorldBounds(landingPos) && world.getBlockState(landingPos).isAir()) {
                    world.setBlock(landingPos, blockState, Block.UPDATE_ALL);
                    dropped.add(new DroppedBlock(landingPos, blockState));
                }
                continue;
            }
            FallingBlockEntity falling = FallingBlockEntity.fall(world, spawnPos, blockState);
            falling.dropItem = liquidColumn;
            if (!liquidColumn) {
                dropped.add(new DroppedBlock(landingPos, blockState));
            }
        }
        st.reserve.clear();
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                UNFOLD_SFX, SoundSource.PLAYERS, 0.72f, 0.78f);

        if (!died && !dropped.isEmpty()) {
            st.recall = new RecallSnapshot(world.dimension(), world.getGameTime(), false, dropped);
        } else {
            st.recall = null;
        }
    }

    /** Finds a safe landing BlockPos near refY (works both outdoors and inside caves/buildings without forcing chunks). */
    private static BlockPos findDropLandingPos(ServerLevel world, int x, int z, int refY) {
        int minY = Math.max(world.getMinBuildHeight() + 1, refY - 16);
        int maxY = Math.min(world.getMaxBuildHeight() - 2, refY + 6);
        int startY = Mth.clamp(refY + 2, minY, maxY);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, startY, z);
        if (!world.getBlockState(cursor).isAir()) {
            boolean foundAir = false;
            for (int y = startY + 1; y <= maxY; y++) {
                cursor.set(x, y, z);
                if (world.getBlockState(cursor).isAir()) {
                    startY = y;
                    foundAir = true;
                    break;
                }
            }
            if (!foundAir) return null;
        }
        for (int y = startY; y >= minY; y--) {
            cursor.set(x, y - 1, z);
            BlockState below = world.getBlockState(cursor);
            if (!below.isAir()) {
                return new BlockPos(x, y, z);
            }
        }
        return new BlockPos(x, minY, z);
    }

    private static int tryRecallBlocks(ServerPlayer player, PlayerState st) {
        RecallSnapshot snap = st.recall;
        st.recall = null;
        if (snap == null || !canModifyTerrain()) return 0;
        ServerLevel world = player.serverLevel();
        if (!snap.dimension().equals(world.dimension())) return 0;
        if (!BlockDominionRules.canRecall(world.getGameTime(), snap.deactivatedAtTick(), snap.died())) return 0;

        int capacity = BlockDominionRules.clampCapacity(GodWandConfig.SERVER.blockDominionCapacity);
        int recalled = 0;
        for (DroppedBlock entry : snap.blocks()) {
            if (st.reserve.size() >= capacity) break;
            BlockPos pos = entry.pos();
            if (!world.hasChunkAt(pos) || !world.isInWorldBounds(pos)) continue;
            BlockState current = world.getBlockState(pos);
            if (current.equals(entry.state()) && canPickUpWorldBlock(world, pos)) {
                if (world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                    st.reserve.add(current);
                    recalled++;
                    world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, current),
                            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0.08);
                }
            }
        }
        return recalled;
    }

    /** Finds the nearest eligible solid block within {@code radius} blocks for Auto mode, avoiding the block right under feet. */
    private static BlockPos findNearestAutoBlock(ServerLevel world, ServerPlayer player, int radius) {
        BlockPos feet = player.blockPosition();
        BlockPos underFeet = feet.below();
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        int minY = Math.max(world.getMinBuildHeight(), feet.getY() - 3);
        int maxY = Math.min(world.getMaxBuildHeight() - 1, feet.getY() + 4);

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int horizSq = dx * dx + dz * dz;
                if (horizSq > radius * radius) continue;
                int x = feet.getX() + dx;
                int z = feet.getZ() + dz;
                if (!world.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
                for (int y = maxY; y >= minY; y--) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (pos.equals(underFeet) || pos.equals(underFeet.below())) continue;
                    double d2 = pos.distSqr(feet);
                    if (d2 >= bestDistSq) continue;
                    if (!canPickUpWorldBlock(world, pos)) continue;
                    // Prefer exposed blocks (air above or beside) so Auto pulls visible surface stones!
                    BlockState above = world.getBlockState(pos.above());
                    if (!above.isAir() && d2 > 4.0) continue;
                    best = pos;
                    bestDistSq = d2;
                }
            }
        }
        return best;
    }

    private static void sync(ServerPlayer player, PlayerState st, int eventKind, double ex, double ey, double ez, int eventBlockId) {
        ServerLevel world = player.serverLevel();
        st.lastHeartbeatTick = world.getGameTime();
        int flags = (st.stowed ? BlockDominionRules.FLAG_STOWED : 0)
                | (st.volleyCharging ? BlockDominionRules.FLAG_VOLLEY_CHARGING : 0)
                | (st.hiddenInCutscene ? BlockDominionRules.FLAG_HIDDEN : 0)
                | (st.wingFlying ? BlockDominionRules.FLAG_FLYING : 0)
                | (st.wingBoosting ? BlockDominionRules.FLAG_BOOSTING : 0)
                | (st.airStairsActive ? BlockDominionRules.FLAG_AIR_STAIRS : 0)
                | (st.rapidFiring ? BlockDominionRules.FLAG_RAPID_FIRING : 0)
                | (st.rainingOverhead ? BlockDominionRules.FLAG_UMBRELLA : 0)
                | (st.wingGlideMode ? BlockDominionRules.FLAG_GLIDE_MODE : 0)
                | (st.stairAscending ? BlockDominionRules.FLAG_STAIR_ASCEND : 0)
                | (st.liquidStrideActive ? BlockDominionRules.FLAG_LIQUID_STRIDE : 0)
                | (st.sovereignPerchActive ? BlockDominionRules.FLAG_PERCH : 0)
                | (st.meteorDiveActive ? BlockDominionRules.FLAG_METEOR_DIVE : 0)
                | (st.meteorDiveTier >= 2 ? BlockDominionRules.FLAG_METEOR_TIER2 : 0)
                | (st.meteorDiveTier >= 3 ? BlockDominionRules.FLAG_METEOR_TIER3 : 0)
                | (!isAutoDefenseEnabled(player) ? BlockDominionRules.FLAG_AUTO_DEFENSE_OFF : 0)
                | (st.boostHeldBack ? BlockDominionRules.FLAG_BOOST_HELD_BACK : 0);
        int[] ids = new int[st.reserve.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = Block.getId(st.reserve.get(i));
        BlockDominionBrain.FormationKind form = st.volleyCharging && !st.stowed
                ? (st.wingFlying ? BlockDominionBrain.FormationKind.ORBITAL_METEOR : BlockDominionBrain.FormationKind.VOLLEY_FAN)
                : (st.mode == BlockDominionRules.Mode.MANUAL ? st.formation : BlockDominionBrain.FormationKind.IDLE);
        BlockDominionStatePayload payload = new BlockDominionStatePayload(
                player.getId(), st.mode.ordinal(), flags, st.volleyChargeTicks,
                form.ordinal(),
                (float) st.threatPrimary.x, (float) st.threatPrimary.y, (float) st.threatPrimary.z,
                (float) st.threatSecondary.x, (float) st.threatSecondary.y, (float) st.threatSecondary.z,
                ids, eventKind, ex, ey, ez, eventBlockId);
        Services.NETWORK.sendToNearby(world, player.position(), SYNC_RADIUS, payload);
    }

    /** Fires Block Dominion block projectiles from any {@link LivingEntity} without modifying source world blocks. */
    public static boolean castAsEntity(ServerLevel world, LivingEntity caster, Vec3 targetPos, int subAction) {
        return castAsEntity(world, caster, targetPos, subAction, true);
    }

    /** Fires Block Dominion block projectiles from any {@link LivingEntity}, optionally disabling crater terrain damage. */
    public static boolean castAsEntity(ServerLevel world, LivingEntity caster, Vec3 targetPos, int subAction, boolean allowTerrainDamage) {
        if (world == null || caster == null || targetPos == null) return false;
        Vec3 eye = caster.getEyePosition();
        Vec3 delta = targetPos.subtract(eye);
        Vec3 dir = delta.lengthSqr() < 1e-4 ? caster.getLookAngle().normalize() : delta.normalize();
        Vec3 right = dir.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();

        BlockState sampled = world.getBlockState(caster.blockPosition().below());
        if (sampled.isAir() || !sampled.getFluidState().isEmpty()) sampled = Blocks.DEEPSLATE.defaultBlockState();
        BlockState[] palette = { sampled, Blocks.STONE.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(), Blocks.OBSIDIAN.defaultBlockState() };

        boolean single = subAction == net.godwand.api.CastOptions.DOMINION_SINGLE;
        int count = single ? 1 : 5;
        double speed = single ? 3.2 : 3.6;
        for (int i = 0; i < count; i++) {
            double spread = count == 1 ? 0.0 : (i - (count - 1) * 0.5) * 0.9;
            double lift = count == 1 ? 0.2 : 0.4 + Math.abs(i - 2) * 0.25;
            Vec3 spawn = eye.add(dir.scale(1.6)).add(right.scale(spread)).add(0, lift, 0);
            Vec3 aim = targetPos.subtract(spawn);
            Vec3 shotDir = aim.lengthSqr() < 1e-4 ? dir : aim.normalize();
            DominionBlockProjectileEntity proj = new DominionBlockProjectileEntity(world, caster, palette[i % palette.length], !single);
            proj.setAllowTerrainDamage(allowTerrainDamage);
            proj.setPos(spawn.x, spawn.y, spawn.z);
            proj.setDeltaMovement(shotDir.scale(speed));
            world.addFreshEntity(proj);
        }
        world.playSound(null, caster.getX(), caster.getY(), caster.getZ(), FIRE_SFX, SoundSource.PLAYERS, 1.0f, single ? 1.15f : 0.9f);
        return true;
    }
}
