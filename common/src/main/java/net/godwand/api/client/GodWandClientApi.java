package net.godwand.api.client;

import net.godwand.api.GodWandApi;
import net.godwand.api.GodWandSkill;
import net.godwand.client.AtomicCinematic;
import net.godwand.client.AtomicRenderer;
import net.godwand.client.BlockDominionRenderer;
import net.godwand.client.BlueRedRenderer;
import net.godwand.client.FugaCinematic;
import net.godwand.client.FugaRenderer;
import net.godwand.client.IceDomainCinematic;
import net.godwand.client.PurpleCinematic;
import net.godwand.client.SilentGateCinematic;
import net.godwand.client.SilentGateRenderer;
import net.godwand.client.SwordRainCinematic;
import net.godwand.client.SwordRainRenderer;
import net.godwand.skill.AtomicSequence;
import net.godwand.skill.SilentGateSequence;
import net.godwand.skill.SwordRainSequence;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client-only public API for animation, model, and camera compatibility addons
 * (Epic Fight, Yes Steve Model, Better Third Person, Shoulder Surfing Reloaded, First-Person Model, PlayerAnimator).
 * <p>
 * Only load this class on the client side.
 */
public final class GodWandClientApi {
    /** What keeps an entity in the air. A new flying skill adds its value here. */
    public enum FlightSource {
        NONE,
        BLOCK_WINGS,
        RADIANT_KI
    }

    /** How an entity is flying. */
    public enum FlightMode {
        /** Not flying, or no trustworthy synchronized state. */
        INACTIVE,
        /** Free-flight hovering. */
        HOVER,
        /** Fast flight, the body laid flat. */
        GLIDE_MACH
    }

    /** Immutable snapshot of an entity's God Wand flight. */
    public record FlightState(FlightSource source, FlightMode mode) {
        public static final FlightState NONE = new FlightState(FlightSource.NONE, FlightMode.INACTIVE);

        public boolean flying() {
            return source != FlightSource.NONE;
        }
    }

    /** High-level animation/pose state of any entity wielding or casting God Wand skills. */
    public enum CastPose {
        NONE,
        HOLDING_WAND,
        CHARGING_GENERIC,
        ATOMIC_CHARGE,
        ATOMIC_RELEASE,
        FUGA_DRAW,
        FUGA_FIRE,
        SILENT_GATE_BUILD,
        SILENT_GATE_COMMAND,
        SWORD_RAIN_BUILD,
        SWORD_RAIN_COMMAND,
        BLUE_HOLD,
        RED_CHARGE,
        PURPLE_SHOT,
        BLOCK_DOMINION_IDLE,
        BLOCK_DOMINION_VOLLEY,
        BLOCK_DOMINION_FLYING,
        ICE_DOMAIN_CAST,
        ICE_DOMAIN_DIVE,
        ICE_DOMAIN_AURA,
        ICE_DOMAIN_SLASH,
        CRIMSON_SHRINE_OPEN,
        CRIMSON_SHRINE_ATTACK,
        EVENT_HORIZON_OPEN,
        /** Phase 0 draw and charge, 1 ready and aiming, 2 fired. Not casting while a cancelled sword dissolves. */
        ENUMA_ELISH,
        /** Phase 0 teleport, 1 beam charge, 2 beam, 3 Silver Sense awakening, 4 dodge, 5 World Sphere, 6 flight. Never casting while Silver Sense only glows. */
        KI
    }

    /** Immutable snapshot of an entity's current God Wand cast & animation state. */
    public record EntityCastState(
            GodWandSkill skill,
            CastPose pose,
            int phase,
            float ageTicks,
            boolean casting,
            boolean cutsceneForLocalPlayer
    ) {
        public static final EntityCastState IDLE = new EntityCastState(null, CastPose.NONE, 0, 0f, false, false);
    }

    /** Camera pose currently directed by a God Wand cutscene. */
    public record CameraPose(Vec3 position, float yaw, float pitch) {}

    @FunctionalInterface
    public interface PoseSuppressionPredicate {
        /**
         * Return {@code true} to suppress God Wand's built-in vanilla {@code PlayerModel} pose lock
         * ({@code CastPoseLastMixin}) for {@code entity} so an external animation mod (Epic Fight,
         * PlayerAnimator, Yes Steve Model, etc.) can drive the character's animation cleanly.
         */
        boolean shouldSuppressVanillaPose(LivingEntity entity, EntityCastState state);
    }

    private static final List<PoseSuppressionPredicate> POSE_SUPPRESSORS = new CopyOnWriteArrayList<>();

    private GodWandClientApi() {}

    /**
     * Returns how {@code entity} is flying on a God Wand skill, for the local player, other players and other casters.
     * {@link FlightState#NONE} for {@code null}, a dead or grounded entity, or without a recent synchronized state.
     * Radiant Ki stays reported while its caster beams or dodges in the air. Its mode is updated once per client tick.
     */
    public static FlightState getFlightState(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.onGround()) return FlightState.NONE;
        int id = entity.getId();
        FlightMode wings = BlockDominionRenderer.wingFlightMode(id);
        if (wings != FlightMode.INACTIVE) return new FlightState(FlightSource.BLOCK_WINGS, wings);
        if (!net.godwand.neoforge.client.crimson.KiClient.flies(entity)) return FlightState.NONE;
        return new FlightState(FlightSource.RADIANT_KI, net.godwand.neoforge.client.crimson.KiClient.fliesFlat(entity)
                ? FlightMode.GLIDE_MACH : FlightMode.HOVER);
    }

    /** True when any God Wand directed cutscene currently owns the local camera. */
    public static boolean isCutsceneActive() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return AtomicCinematic.active()
                || FugaCinematic.active()
                || SilentGateCinematic.active()
                || SwordRainCinematic.active()
                || IceDomainCinematic.active()
                || PurpleCinematic.active()
                || net.godwand.enuma.EaClient.rotationLocked()
                || net.godwand.neoforge.client.crimson.KiClient.cutscene()
                || net.godwand.neoforge.client.crimson.CrimsonClient.isOpeningCameraActive()
                || net.godwand.neoforge.client.voidsky.VoidClient.isCameraHijacked();
    }

    /** True when any God Wand cutscene or directed shoulder/skill camera currently controls the local camera; camera mods should yield control while true. */
    public static boolean isCameraHijacked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return isCutsceneActive()
                || IceDomainCinematic.hidesHand()
                || net.godwand.neoforge.client.crimson.CrimsonClient.isCameraHijacked()
                || net.godwand.neoforge.client.voidsky.VoidClient.isCameraHijacked();
    }

    /** True when the local player's movement input is locked by an active God Wand cast/cutscene. */
    public static boolean isMovementLocked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return AtomicCinematic.movementLocked()
                || FugaCinematic.movementLocked()
                || SilentGateCinematic.movementLocked()
                || SwordRainCinematic.movementLocked()
                || IceDomainCinematic.movementLocked()
                || PurpleCinematic.movementLocked()
                || net.godwand.enuma.EaClient.rooted()
                || net.godwand.neoforge.client.crimson.KiClient.frozen()
                || net.godwand.neoforge.client.crimson.CrimsonClient.isMovementLocked()
                || net.godwand.neoforge.client.voidsky.VoidClient.isMovementLocked();
    }

    /** True when the local player's look rotation is locked by an active God Wand cutscene. */
    public static boolean isRotationLocked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return FugaCinematic.rotationLocked()
                || SilentGateCinematic.rotationLocked()
                || SwordRainCinematic.rotationLocked()
                || IceDomainCinematic.rotationLocked()
                || PurpleCinematic.active()
                || net.godwand.enuma.EaClient.rotationLocked()
                || net.godwand.neoforge.client.crimson.KiClient.cutscene()
                || net.godwand.neoforge.client.crimson.CrimsonClient.isRotationLocked()
                || net.godwand.neoforge.client.voidsky.VoidClient.isRotationLocked();
    }

    /**
     * True when first-person body mods (e.g. First-Person Model) should suppress rendering the local body
     * so shoulders/arms do not clip into a God Wand cutscene or shoulder-blended camera.
     */
    public static boolean shouldHideFirstPersonBody() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return isCameraHijacked()
                || net.godwand.client.BlueRedHand.isLocalFirstPersonClaspActive()
                || net.godwand.neoforge.client.crimson.CrimsonClient.shouldHideFirstPersonBody()
                || net.godwand.neoforge.client.voidsky.VoidClient.shouldHideFirstPersonBody();
    }

    /** True when God Wand is hiding the local first-person held hand/item. */
    public static boolean shouldHideFirstPersonHand() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        return isCutsceneActive()
                || IceDomainCinematic.hidesHand()
                || FugaRenderer.localFrame(0) != null
                || AtomicRenderer.localFrame(0) != null
                || net.godwand.enuma.EaClient.locked()
                || net.godwand.neoforge.client.crimson.CrimsonClient.hidesFirstPersonHand()
                || net.godwand.neoforge.client.voidsky.VoidClient.hidesFirstPersonHand();
    }

    /** True when third-person held item rendering should be hidden on {@code entity} (e.g. Ice Slash katana, Ea or bare-hand domain seals). */
    public static boolean shouldHideHeldItem(LivingEntity entity) {
        if (entity == null) return false;
        int id = entity.getId();
        return enumaCast(id) != null
                || net.godwand.neoforge.client.crimson.KiClient.cast(id, 0f) != null
                || IceDomainCinematic.isHoldingIceSword(id)
                || net.godwand.neoforge.client.crimson.CrimsonClient.isHandSealActive(id)
                || net.godwand.neoforge.client.voidsky.VoidClient.isHandSealActive(id);
    }

    /**
     * True when the local player is actively aiming or charging a God Wand skill outside a hijacked camera.
     * Useful for third-person camera mods (Better Third Person, Shoulder Surfing) to enable crosshair-aligned aiming.
     */
    public static boolean isThirdPersonAimActive() {
        if (isCameraHijacked()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return false;
        EntityCastState state = getEntityCastState(mc.player, 0f);
        return state.casting() || state.pose() == CastPose.HOLDING_WAND;
    }

    /**
     * Returns the directed camera pose currently active for the local player, or {@code null} when no cutscene owns the camera.
     * Enuma Elish and Radiant Ki report the pose of the latest frame, whatever {@code partialTick} is.
     */
    public static CameraPose getActiveCutsceneCamera(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return null;
        CameraPose ea = net.godwand.client.EaPortable.cameraPose();
        if (ea != null) return ea;
        Vec3 pos = mc.player.getEyePosition(partialTick);
        float yaw = mc.player.getViewYRot(partialTick);
        float pitch = mc.player.getViewXRot(partialTick);
        AtomicCinematic.Pose pose = AtomicCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose == null) pose = FugaCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose == null) pose = SilentGateCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose == null) pose = SwordRainCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose == null) pose = IceDomainCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose == null) pose = PurpleCinematic.camera(partialTick, pos, yaw, pitch);
        if (pose != null) return new CameraPose(pose.position(), pose.yaw(), pose.pitch());
        CameraPose crimson = net.godwand.neoforge.client.crimson.CrimsonClient.activeCameraPose(partialTick);
        if (crimson != null) return crimson;
        return net.godwand.neoforge.client.voidsky.VoidClient.activeCameraPose(partialTick);
    }

    /** True if {@code entity} currently has Block Dominion active on the client. */
    public static boolean isBlockDominionActive(LivingEntity entity) {
        return entity != null && BlockDominionRenderer.isEntityActive(entity.getId());
    }

    /** Convenience helper returning {@link #getEntityCastState} for the local player. */
    public static EntityCastState getLocalPlayerCastState(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.player == null ? EntityCastState.IDLE : getEntityCastState(mc.player, partialTick);
    }

    public static EntityCastState attackPose(int id, float partial, boolean local) {
        var crimson = net.godwand.neoforge.client.crimson.CrimsonClient.entityCastState(id, partial, local);
        if (crimson != null && crimson.pose() == CastPose.CRIMSON_SHRINE_ATTACK) return crimson;
        var ice = IceDomainCinematic.entityCastState(id, partial, local);
        return ice != null && ice.pose() == CastPose.ICE_DOMAIN_SLASH
                && ice.ageTicks() < net.godwand.skill.IceDomainSequence.SLASH_CLICK + 22 ? ice : null;
    }

    /**
     * Queries the current God Wand cast & animation state for any {@link LivingEntity} on the client
     * (works for the local player, multiplayer players, and NPC/companion casters such as Touhou Little Maids).
     */
    public static EntityCastState getEntityCastState(LivingEntity entity, float partialTick) {
        if (entity == null || !entity.isAlive()) return EntityCastState.IDLE;
        int id = entity.getId();
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc != null && mc.player != null && mc.player.getId() == id;

        EntityCastState cast = activeSkillPose(entity, partialTick, isLocal);
        if (cast != null) return cast;
        // Kept out of activeSkillPose, which would stop the flight pose itself and hide the wand.
        if (net.godwand.neoforge.client.crimson.KiClient.flying(entity, partialTick))
            return new EntityCastState(GodWandSkill.KI, CastPose.KI, 6, 0f, true, false);

        // Flight is a fallback. Camera ownership does not end a cast.
        if (net.godwand.client.BlockDominionPose.shouldOverrideCutscenePose(id)) {
            CastPose pose = BlockDominionRenderer.isEntityVolleyCharging(id)
                    ? CastPose.BLOCK_DOMINION_VOLLEY : CastPose.BLOCK_DOMINION_FLYING;
            return new EntityCastState(GodWandSkill.BLOCK_DOMINION, pose, 1, 0f, true, false);
        }

        // Preserve the full Ice VFX timeline for grounded addon consumers.
        EntityCastState tail = IceDomainCinematic.entityCastState(id, partialTick, isLocal);
        if (tail != null) return tail;

        // 3. Block Dominion active formation / volley / wings
        if (BlockDominionRenderer.isEntityActive(id)) {
            CastPose pose = BlockDominionRenderer.isEntityVolleyCharging(id)
                    ? CastPose.BLOCK_DOMINION_VOLLEY
                    : (BlockDominionRenderer.isEntityWingFlying(id) ? CastPose.BLOCK_DOMINION_FLYING : CastPose.BLOCK_DOMINION_IDLE);
            boolean activeCast = pose != CastPose.BLOCK_DOMINION_IDLE;
            return new EntityCastState(GodWandSkill.BLOCK_DOMINION, pose, activeCast ? 1 : 0, 0f, activeCast, false);
        }

        // 4. Generic wand hold or right-click charge (Singularity, Earth Drill, Supernova, Stone Cannon)
        ItemStack held = entity.getMainHandItem();
        if (!GodWandApi.isGodWand(held)) held = entity.getOffhandItem();
        if (GodWandApi.isGodWand(held)) {
            GodWandSkill skill = GodWandApi.getSkill(held);
            boolean charging = entity.isUsingItem() && GodWandApi.isGodWand(entity.getUseItem());
            float useTicks = charging ? (float) entity.getTicksUsingItem() + partialTick : 0f;
            return new EntityCastState(skill, charging ? CastPose.CHARGING_GENERIC : CastPose.HOLDING_WAND,
                    charging ? 1 : 0, useTicks, charging, false);
        }

        return EntityCastState.IDLE;
    }

    // The view outlives the cast so the sky can settle. By then the sword is gone.
    private static net.godwand.enuma.EaView enumaCast(int id) {
        var view = net.godwand.enuma.EaClient.cast(id);
        return view == null || view.releaseAge() >= net.godwand.enuma.EaView.END_TICKS ? null : view;
    }

    /** Per-caster animation before applying travel or idle poses. Never queries wing state. */
    public static EntityCastState activeSkillPose(LivingEntity entity, float partialTick, boolean isLocal) {
        int id = entity.getId();
        EntityCastState attack = attackPose(id, partialTick, isLocal);
        if (attack != null) return attack;

        // Ea stays in hand after the caster changes slot, so never read the held item here.
        var ea = enumaCast(id);
        if (ea != null) {
            int phase = ea.releaseAge() >= 0 ? 2 : ea.age() >= net.godwand.enuma.EaView.READY_TICKS ? 1 : 0;
            return new EntityCastState(GodWandSkill.ENUMA_ELISH, CastPose.ENUMA_ELISH, phase, ea.age() + partialTick,
                    ea.cancelAge() < 0, isLocal && net.godwand.client.EaPortable.cameraPose() != null);
        }

        var ki = net.godwand.neoforge.client.crimson.KiClient.cast(id, partialTick);
        if (ki != null) return ki;

        // 1. Channeled / staged cinematic skills (highest priority)
        AtomicRenderer.Frame atomic = AtomicRenderer.frameFor(id, partialTick);
        if (atomic != null) {
            boolean released = atomic.age() >= AtomicSequence.WAIT_TICK;
            return new EntityCastState(GodWandSkill.ATOMIC, released ? CastPose.ATOMIC_RELEASE : CastPose.ATOMIC_CHARGE,
                    released ? 1 : 0, atomic.age(), true, isLocal && AtomicCinematic.active());
        }

        FugaRenderer.Frame fuga = FugaRenderer.frameFor(id, partialTick);
        if (fuga != null) {
            CastPose pose = fuga.phase() == 0 ? CastPose.FUGA_DRAW : CastPose.FUGA_FIRE;
            return new EntityCastState(GodWandSkill.FUGA, pose, fuga.phase(), (float) fuga.age(), true, isLocal && FugaCinematic.active());
        }

        SilentGateRenderer.Frame gate = SilentGateRenderer.frame(id, partialTick);
        if (gate != null) {
            CastPose pose = gate.phase() <= SilentGateSequence.Phase.WAIT.ordinal()
                    ? CastPose.SILENT_GATE_BUILD : CastPose.SILENT_GATE_COMMAND;
            return new EntityCastState(GodWandSkill.SILENT_GATE, pose, gate.phase(), (float) gate.age(), true, isLocal && SilentGateCinematic.active());
        }

        SwordRainRenderer.Frame sword = SwordRainRenderer.frame(id, partialTick);
        if (sword != null) {
            CastPose pose = sword.phase() <= SwordRainSequence.Phase.WAIT.ordinal()
                    ? CastPose.SWORD_RAIN_BUILD : CastPose.SWORD_RAIN_COMMAND;
            return new EntityCastState(GodWandSkill.SWORD_RAIN, pose, sword.phase(), (float) sword.age(), true, isLocal && SwordRainCinematic.active());
        }

        EntityCastState ice = IceDomainCinematic.entityCastState(id, partialTick, isLocal);
        // Ice ribbons linger well after the sword has been sheathed.
        if (ice != null && ice.pose() != CastPose.ICE_DOMAIN_SLASH) return ice;

        EntityCastState crimson = net.godwand.neoforge.client.crimson.CrimsonClient.entityCastState(id, partialTick, isLocal);
        if (crimson != null) return crimson;

        EntityCastState horizon = net.godwand.neoforge.client.voidsky.VoidClient.entityCastState(id, partialTick, isLocal);
        if (horizon != null) return horizon;

        // 2. Blue / Red / Hollow Purple state
        if (BlueRedRenderer.isChargingShot(id)) {
            return new EntityCastState(GodWandSkill.PURPLE, CastPose.PURPLE_SHOT, 2,
                    (float) Math.max(0.0, BlueRedRenderer.shotChargeAge(id, partialTick)), true, isLocal && PurpleCinematic.active());
        }
        if (BlueRedRenderer.isChargingRed(id)) {
            return new EntityCastState(GodWandSkill.PURPLE, CastPose.RED_CHARGE, 1, 0f, true, isLocal && PurpleCinematic.active());
        }
        if (BlueRedRenderer.hasActiveBlue(id)) {
            return new EntityCastState(GodWandSkill.PURPLE, CastPose.BLUE_HOLD, 0, 0f, true, isLocal && PurpleCinematic.active());
        }

        if (entity.isUsingItem() && GodWandApi.isGodWand(entity.getUseItem())) {
            GodWandSkill skill = GodWandApi.getSkill(entity.getUseItem());
            if (skill != GodWandSkill.BLOCK_DOMINION)
                return new EntityCastState(skill, CastPose.CHARGING_GENERIC, 1,
                        entity.getTicksUsingItem() + partialTick, true, false);
        }
        return null;
    }

    /** Registers a predicate that can suppress God Wand's built-in vanilla {@code PlayerModel} pose lock. */
    public static void registerPoseSuppressor(PoseSuppressionPredicate predicate) {
        if (predicate != null && !POSE_SUPPRESSORS.contains(predicate)) POSE_SUPPRESSORS.add(predicate);
    }

    public static void unregisterPoseSuppressor(PoseSuppressionPredicate predicate) {
        if (predicate != null) POSE_SUPPRESSORS.remove(predicate);
    }

    /** Internal query invoked by {@code CastPoseLastMixin}. */
    public static boolean shouldSuppressVanillaPose(LivingEntity entity) {
        if (POSE_SUPPRESSORS.isEmpty() || entity == null) return false;
        EntityCastState state = getEntityCastState(entity, 0f);
        for (PoseSuppressionPredicate predicate : POSE_SUPPRESSORS) {
            if (predicate.shouldSuppressVanillaPose(entity, state)) return true;
        }
        return false;
    }

    /** Internal query by entity ID for pose hooks that only hold an entity ID or render state. */
    public static boolean shouldSuppressVanillaPoseById(int entityId) {
        if (POSE_SUPPRESSORS.isEmpty() || entityId < 0) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return false;
        var entity = mc.level.getEntity(entityId);
        return entity instanceof LivingEntity living && shouldSuppressVanillaPose(living);
    }
}
