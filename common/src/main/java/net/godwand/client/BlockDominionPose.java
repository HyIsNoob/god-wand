package net.godwand.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.skill.BlockDominionBrain;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Third-person & multiplayer 3D body and limb animation controller for Block Dominion:
 * - Glide / Jet / Mach flight: full horizontal aerodynamic Superman/Elytra body pitch along 3D velocity + turn bank roll,
 *   arms swept cleanly back, legs extended together with subtle wind flutter (zero walking swing!).
 * - Hover flight: regal midair levitation pose (slight forward poise, weightless vertical bob, asymmetric bent-knee hover stance).
 * - Volley / Orbital Meteor charge: dramatic summoning pose raising arms to command the floating stone armada.
 */
public final class BlockDominionPose {
    private static final class PoseState {
        float pitchDeg, prevPitchDeg;
        float travel = 1f, prevTravel = 1f;
        float rollDeg, prevRollDeg;
        float glideWeight, prevGlideWeight;
        float hoverWeight, prevHoverWeight;
        float perchWeight, prevPerchWeight;
        float landWeight, prevLandWeight;
        long landStartTick = -1000;
        float lastYaw = Float.NaN;
        long lastTick;
    }

    private static final Map<Integer, PoseState> STATES = new HashMap<>();

    private BlockDominionPose() {}

    public static void reset() {
        STATES.clear();
    }

    /** Triggers a crisp 3-point superhero touchdown crouch pose lasting ~24 ticks on Hero Land / Meteor Strike. */
    public static void triggerHeroLanding(int entityId, long nowTick) {
        PoseState st = STATES.computeIfAbsent(entityId, k -> new PoseState());
        st.landStartTick = nowTick;
        st.lastTick = nowTick;
    }

    /** Out of a flight straight onto the feet. A dive ends head down, and unwinding that on the ground looked like a fall. */
    public static void touchDown(int entityId, long nowTick) {
        triggerHeroLanding(entityId, nowTick);
        PoseState st = STATES.get(entityId);
        st.pitchDeg = st.rollDeg = st.glideWeight = st.hoverWeight = 0;
    }

    /** Called once per client tick from BlockDominionRenderer for every visible player using Block Dominion. */
    public static void tickEntity(LivingEntity entity, boolean flying, boolean glideMode, boolean boosting,
                                  boolean volleyCharging, long nowTick) {
        tickEntity(entity, flying, glideMode, boosting, volleyCharging, false, nowTick);
    }

    public static void tickEntity(LivingEntity entity, boolean flying, boolean glideMode, boolean boosting,
                                  boolean volleyCharging, boolean meteorDive, long nowTick) {
        if (entity == null) return;
        PoseState st = STATES.computeIfAbsent(entity.getId(), k -> new PoseState());
        st.prevTravel = st.travel;
        var cast = flying || volleyCharging
                ? net.godwand.api.client.GodWandClientApi.activeSkillPose(entity, 0f, false) : null;
        st.travel = approachTravel(st.travel, flightWeight(cast));
        st.prevPitchDeg = st.pitchDeg;
        st.prevRollDeg = st.rollDeg;
        st.prevGlideWeight = st.glideWeight;
        st.prevHoverWeight = st.hoverWeight;
        st.prevPerchWeight = st.perchWeight;
        st.prevLandWeight = st.landWeight;
        st.lastTick = nowTick;

        Vec3 vel = entity.getDeltaMovement();
        double speed = vel.length();
        double horizSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);

        float targetPitch = 0f;
        float targetRoll = 0f;
        float targetGlide = 0f;
        float targetHover = 0f;
        float targetPerch = 0f;

        if (flying && !volleyCharging) {
            float yaw = entity.getYRot();
            float yawDelta = Float.isNaN(st.lastYaw) ? 0f : Mth.wrapDegrees(yaw - st.lastYaw);
            st.lastYaw = yaw;

            if (BlockDominionRenderer.isSovereignPerchVisual(entity.getId())) {
                // Standing regally upright atop the floating stone pedestal (smoothly blended from Hover / Glide!)
                targetPerch = 1.0f;
                targetHover = 0f;
                targetGlide = 0f;
                targetPitch = 0f;
                targetRoll = 0f;
            } else if (meteorDive) {
                // Head-first Meteor Strike plunge along 3D dive vector (128..166 deg nose-down comet silhouette!)
                targetGlide = 1.0f;
                Vec3 dir = speed > 0.14 ? vel.normalize() : entity.getViewVector(1.0f);
                double dh = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
                float divePitchDeg = (float) Math.toDegrees(Math.atan2(-dir.y, Math.max(0.01, dh)));
                targetPitch = Mth.clamp(86.0f + divePitchDeg * 0.86f, 128.0f, 166.0f);
                targetRoll = Mth.clamp(yawDelta * 1.2f, -16.0f, 16.0f);
            } else if (glideMode || (boosting && speed > 0.65)) {
                // Full-range 3D aerodynamic flight along velocity/look:
                // 10 deg (straight-up rocket climb) <-> 82 deg (flat horizontal glide) <-> 160 deg (steep dive)!
                targetGlide = 1.0f;
                Vec3 dir = speed > 0.14 ? vel.normalize() : entity.getViewVector(1.0f);
                double dh = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
                float flightPitchDeg = (float) Math.toDegrees(Math.atan2(-dir.y, Math.max(0.02, dh)));
                targetPitch = Mth.clamp(82.0f + flightPitchDeg * 0.86f, 10.0f, 160.0f);
                // Natural fighter-jet bank roll into horizontal turns, suppressed during near-vertical climbs/dives
                float horizFactor = Mth.clamp((float) Math.sin(Math.toRadians(targetPitch)), 0.15f, 1.0f);
                targetRoll = Mth.clamp(yawDelta * 2.1f * horizFactor, -24.0f, 24.0f);
            } else {
                // Regal midair hover: leans gracefully with horizontal velocity, stays upright when hovering still
                targetHover = 1.0f;
                float speedLean = Mth.clamp((float) (horizSpeed / 0.72), 0f, 1f);
                targetPitch = 6.0f + speedLean * 28.0f;
                targetRoll = Mth.clamp(yawDelta * 0.95f, -12.0f, 12.0f);
            }
        } else {
            st.lastYaw = entity.getYRot();
        }

        st.pitchDeg = Mth.lerp(0.22f, st.pitchDeg, targetPitch);
        st.rollDeg = Mth.lerp(0.22f, st.rollDeg, targetRoll);
        st.glideWeight = Mth.lerp(0.22f, st.glideWeight, targetGlide);
        st.hoverWeight = Mth.lerp(0.22f, st.hoverWeight, targetHover);
        st.perchWeight = Mth.lerp(0.16f, st.perchWeight, targetPerch);

        long landAge = nowTick - st.landStartTick;
        float targetLand = (!flying && landAge >= 0 && landAge < 22)
                ? (landAge < 12 ? 1.0f : Mth.clamp(1.0f - (landAge - 12) / 10.0f, 0f, 1f))
                : 0f;
        st.landWeight = Mth.lerp(targetLand > st.landWeight ? 0.55f : 0.28f, st.landWeight, targetLand);
    }

    public static void prune(long nowTick) {
        STATES.entrySet().removeIf(e -> nowTick - e.getValue().lastTick > 40);
    }

    static boolean shouldOverrideCutscenePose(boolean wingFlying, boolean volleyCharging, boolean isLocal,
                                              boolean cutsceneActive, boolean movementLocked) {
        if (!wingFlying && !volleyCharging) return false;
        return !isLocal || (!cutsceneActive && !movementLocked);
    }

    /**
     * True when active Block Dominion flight or volley summoning should take over arm/body pose,
     * model facing, and {@code GodWandClientApi.getEntityCastState()} from a still-running
     * post-cutscene skill timeline (e.g. after pressing Esc and taking flight).
     * Leaves in-cutscene and standing-on-ground poses untouched.
     */
    public static boolean shouldOverrideCutscenePose(int entityId) {
        boolean wingFlying = BlockDominionRenderer.isEntityWingFlying(entityId);
        boolean volleyCharging = BlockDominionRenderer.isEntityVolleyCharging(entityId);
        if (!wingFlying && !volleyCharging) return false;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.level.getEntity(entityId) instanceof LivingEntity caster
                && net.godwand.api.client.GodWandClientApi.activeSkillPose(caster, 0f, false) != null) return false;
        boolean isLocal = mc != null && mc.player != null && mc.player.getId() == entityId;
        return shouldOverrideCutscenePose(wingFlying, volleyCharging, isLocal,
                net.godwand.api.client.GodWandClientApi.isCutsceneActive(),
                net.godwand.api.client.GodWandClientApi.isMovementLocked());
    }

    // Ease the whole rig and wing attachment points together, independently of FPS.
    static float approachTravel(float current, float target) {
        return current + Mth.clamp(target - current, -.34f, .20f);
    }

    private static float flightWeight(int id, float partial) {
        PoseState st = STATES.get(id);
        return st == null ? 1f : Mth.lerp(partial, st.prevTravel, st.travel);
    }

    static float flightWeight(net.godwand.api.client.GodWandClientApi.EntityCastState attack) {
        if (attack == null) return 1f;
        float t = attack.ageTicks();
        if (attack.pose() == net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_SLASH)
            return 1f - (float) IceSlashPose.rig(t).weight();
        if (attack.pose() != net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK)
            return 0f;
        return switch (attack.phase()) {
            case 2 -> 1f - Mth.clamp(t / 6f, 0f, 1f);
            case 3 -> Mth.clamp((t - 8.6f) / 7f, 0f, 1f);
            default -> 0f;
        };
    }

    static float effectiveBodyPitch(float pitchDeg, float swimAmount) {
        return pitchDeg * (1.0f - Mth.clamp(swimAmount, 0.0f, 1.0f));
    }

    /** Returns the smooth interpolated forward body pitch in degrees (10 rocket climb -> 82 horizontal Glide -> 162 Meteor Dive). */
    public static float bodyPitchDegrees(int entityId, float partialTick) {
        PoseState st = STATES.get(entityId);
        return st == null ? 0f : Mth.lerp(partialTick, st.prevPitchDeg, st.pitchDeg) * flightWeight(entityId, partialTick);
    }

    /** Returns the smooth interpolated turn bank roll in degrees for syncing horizontal wings with the player body. */
    public static float bodyRollDegrees(int entityId, float partialTick) {
        PoseState st = STATES.get(entityId);
        return st == null ? 0f : Mth.lerp(partialTick, st.prevRollDeg, st.rollDeg) * flightWeight(entityId, partialTick);
    }

    /** Returns smooth aerodynamic Glide/Climb/Dive blend (0 = upright Hover arch, 1 = sleek aerodynamic swept wings). */
    public static float glideWeight(int entityId, float partialTick) {
        PoseState st = STATES.get(entityId);
        return st == null ? 0f : Mth.clamp(Mth.lerp(partialTick, st.prevGlideWeight, st.glideWeight), 0f, 1f) * flightWeight(entityId, partialTick);
    }

    /** Returns smooth Sovereign Idle Hover Perch blend (0 = active flight/hover, 1 = perched upright atop floating pedestal). */
    public static float perchWeight(int entityId, float partialTick) {
        PoseState st = STATES.get(entityId);
        return st == null ? 0f : Mth.clamp(Mth.lerp(partialTick, st.prevPerchWeight, st.perchWeight), 0f, 1f);
    }

    /** Returns smooth Hover pose blend (0..1). */
    public static float hoverWeight(int entityId, float partialTick) {
        PoseState st = STATES.get(entityId);
        return st == null ? 0f : Mth.clamp(Mth.lerp(partialTick, st.prevHoverWeight, st.hoverWeight), 0f, 1f);
    }

    /**
     * Rotates the entire player body in LivingEntityRenderer.setupRotations (smoothly horizontal during Glide/Jet/Mach,
     * with subtle aerodynamic turn banking and weightless hover bob).
     */
    public static void applyBodyRotations(LivingEntity entity, PoseStack matrices, float partialTick) {
        if (entity == null || entity.isFallFlying() || entity.isAutoSpinAttack()) return;
        PoseState st = STATES.get(entity.getId());
        if (st == null) return;

        float glide = glideWeight(entity.getId(), partialTick);
        float hover = Mth.lerp(partialTick, st.prevHoverWeight, st.hoverWeight) * flightWeight(entity.getId(), partialTick);
        float perch = Mth.lerp(partialTick, st.prevPerchWeight, st.perchWeight) * flightWeight(entity.getId(), partialTick);
        float land = Mth.lerp(partialTick, st.prevLandWeight, st.landWeight) * flightWeight(entity.getId(), partialTick);
        float total = Math.max(Math.max(glide, hover), Math.max(perch, land));
        if (total < 0.01f) return;

        if (land > 0.02f && glide < 0.15f && hover < 0.15f && perch < 0.15f) {
            // Superhero 3-point impact crouch: drops torso sharply into a grounded knee-bend & leans forward!
            matrices.translate(0.0, -0.26 * land, 0.0);
            matrices.translate(0.0, 0.85, 0.0);
            matrices.mulPose(Axis.XP.rotationDegrees(-24.0f * land));
            matrices.translate(0.0, -0.85, 0.0);
            return;
        }

        float pitch = effectiveBodyPitch(bodyPitchDegrees(entity.getId(), partialTick), entity.getSwimAmount(partialTick));
        float roll = bodyRollDegrees(entity.getId(), partialTick);

        // Weightless vertical hover float (synchronized with active wingbeats when Idle Hover Perch is OFF)
        boolean activeBeats = BlockDominionRenderer.isActiveHoverBeatsVisual(entity.getId());
        if (activeBeats && hover > 0.02f) {
            double beatTime = (entity.level() != null ? entity.level().getGameTime() : entity.tickCount) + partialTick;
            double beatBob = BlockDominionBrain.activeBeatBodyBob(beatTime) * hover;
            double fallbackBob = perch > 0.02f ? Math.sin((entity.tickCount + partialTick) * 0.14) * 0.065 * perch * 0.55 : 0.0;
            matrices.translate(0.0, beatBob + fallbackBob, 0.0);
        } else {
            float bobWeight = Math.max(hover, perch * 0.55f);
            if (bobWeight > 0.02f) {
                float t = (entity.tickCount + partialTick) * 0.14f;
                matrices.translate(0.0, Math.sin(t) * 0.065 * bobWeight, 0.0);
            }
        }

        // Pivot around torso center (y = 0.95) so horizontal body pitch aligns naturally with the Block Wings!
        matrices.translate(0.0, 0.95, 0.0);
        if (Math.abs(roll) > 0.05f) {
            matrices.mulPose(Axis.ZP.rotationDegrees(roll));
        }
        if (Math.abs(pitch) > 0.05f) {
            // In LivingEntityRenderer after YP(180 - bodyYaw), +X pitch leans the character's head FORWARD in their facing direction!
            matrices.mulPose(Axis.XP.rotationDegrees(-pitch));
        }
        matrices.translate(0.0, -0.95, 0.0);
    }

    /**
     * Overrides vanilla walking swing on HumanoidModel during Block Wings flight (Glide / Hover)
     * and Volley / Orbital Meteor summoning. Works for local and multiplayer players alike.
     */
    public static void applyLimbPose(LivingEntity entity, float partialTick,
                                     ModelPart head, ModelPart body,
                                     ModelPart rightArm, ModelPart leftArm,
                                     ModelPart rightLeg, ModelPart leftLeg,
                                     ModelPart hat) {
        if (entity == null || net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(entity)) return;
        if (net.godwand.api.client.GodWandClientApi.activeSkillPose(entity, partialTick, false) != null) return;

        BlockDominionBrain.FormationKind form = BlockDominionRenderer.formationOf(entity.getId());
        if (form == BlockDominionBrain.FormationKind.VOLLEY_FAN
                || form == BlockDominionBrain.FormationKind.ORBITAL_METEOR) {
            boolean orbital = form == BlockDominionBrain.FormationKind.ORBITAL_METEOR;
            float t = (entity.tickCount + partialTick) * 0.25f;
            float tremor = (float) Math.sin(t * 2.2f) * 0.035f;
            // Dramatic sovereign summoning pose: arms raised commanding the floating stone armada
            rightArm.xRot = (orbital ? -2.28f : -1.55f) + tremor;
            rightArm.zRot = 0.34f;
            leftArm.xRot = (orbital ? -2.18f : -1.35f) - tremor;
            leftArm.zRot = -0.34f;
            if (orbital) {
                rightLeg.xRot = 0.14f;
                leftLeg.xRot = -0.30f;
            }
            CastPoseLock.capture(head, rightArm, leftArm, rightLeg, leftLeg);
            hat.copyFrom(head);
            return;
        }

        PoseState st = STATES.get(entity.getId());
        if (st == null) return;

        float glide = glideWeight(entity.getId(), partialTick);
        float hover = Mth.lerp(partialTick, st.prevHoverWeight, st.hoverWeight) * flightWeight(entity.getId(), partialTick);
        float perch = Mth.lerp(partialTick, st.prevPerchWeight, st.perchWeight) * flightWeight(entity.getId(), partialTick);
        float land = Mth.lerp(partialTick, st.prevLandWeight, st.landWeight) * flightWeight(entity.getId(), partialTick);
        if (glide < 0.02f && hover < 0.02f && perch < 0.02f && land < 0.02f) return;

        float t = entity.tickCount + partialTick;

        if (land > 0.02f && glide < 0.25f && hover < 0.25f && perch < 0.25f) {
            float w = Mth.clamp(land, 0f, 1f);
            // 3-point hero landing: right fist slammed down toward earth, left arm swept back, heroic bent-knee crouch!
            head.xRot = Mth.lerp(w, head.xRot, 0.22f);
            rightArm.xRot = Mth.lerp(w, rightArm.xRot, -1.05f);
            rightArm.zRot = Mth.lerp(w, rightArm.zRot, -0.18f);
            leftArm.xRot = Mth.lerp(w, leftArm.xRot, 0.85f);
            leftArm.zRot = Mth.lerp(w, leftArm.zRot, -0.45f);
            rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, -0.78f);
            rightLeg.zRot = Mth.lerp(w, rightLeg.zRot, 0.14f);
            leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, 0.62f);
            leftLeg.zRot = Mth.lerp(w, leftLeg.zRot, -0.14f);
            CastPoseLock.capture(head, rightArm, leftArm, rightLeg, leftLeg);
            hat.copyFrom(head);
            return;
        }

        float sum = glide + hover + perch;
        if (sum < 0.001f) return;
        float w = Mth.clamp(sum, 0f, 1f);
        float fg = glide / sum;
        float fh = hover / sum;
        float fp = perch / sum;

        float flutter = (float) Math.sin(t * 0.45f) * 0.035f;
        float pitch = Mth.lerp(partialTick, st.prevPitchDeg, st.pitchDeg);
        boolean diving = form == BlockDominionBrain.FormationKind.METEOR_DIVE;
        float targetHead = diving ? -0.82f : Mth.lerp(Mth.clamp((pitch - 12f) / 68f, 0f, 1f), -0.42f, -0.78f);
        float armBack = diving ? 0.74f : 0.56f;
        float armSpread = diving ? 0.16f : 0.32f;

        double worldTime = (entity.level() != null ? entity.level().getGameTime() : entity.tickCount) + partialTick;
        boolean activeBeats = BlockDominionRenderer.isActiveHoverBeatsVisual(entity.getId());
        float sway = activeBeats
                ? (float) Math.sin(worldTime * BlockDominionBrain.ACTIVE_BEAT_OMEGA - 1.35) * 0.14f
                : (float) Math.sin(t * 0.11f) * 0.05f;
        float perchSway = (float) Math.sin(t * 0.08f) * 0.025f;

        if (fg > 0.001f) {
            head.xRot = Mth.lerp(w * fg, head.xRot, targetHead);
        }

        float rArmX = fg * (armBack + flutter) + fh * (-0.42f + sway * 0.6f) + fp * (-0.74f - perchSway);
        float rArmY = fg * -0.18f + fp * -0.38f;
        float rArmZ = fg * armSpread + fh * 0.18f + fp * 0.16f;
        float lArmX = fg * (armBack - flutter) + fh * (-0.14f - sway * 0.6f) + fp * (-0.82f + perchSway);
        float lArmY = fg * 0.18f + fp * 0.55f;
        float lArmZ = fg * -armSpread + fh * -0.24f + fp * -0.18f;
        float rLegX = fg * (0.16f + flutter * 0.6f) + fh * (0.18f + sway * 0.4f) + fp * 0.04f;
        float rLegZ = fg * 0.05f + fh * 0.06f + fp * 0.05f;
        float lLegX = fg * (0.22f - flutter * 0.6f) + fh * (-0.34f - sway * 0.4f) + fp * -0.04f;
        float lLegZ = fg * -0.05f + fh * -0.06f + fp * -0.05f;

        rightArm.xRot = Mth.lerp(w, rightArm.xRot, rArmX);
        rightArm.yRot = Mth.lerp(w, rightArm.yRot, rArmY);
        rightArm.zRot = Mth.lerp(w, rightArm.zRot, rArmZ);
        leftArm.xRot = Mth.lerp(w, leftArm.xRot, lArmX);
        leftArm.yRot = Mth.lerp(w, leftArm.yRot, lArmY);
        leftArm.zRot = Mth.lerp(w, leftArm.zRot, lArmZ);
        rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, rLegX);
        rightLeg.zRot = Mth.lerp(w, rightLeg.zRot, rLegZ);
        leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, lLegX);
        leftLeg.zRot = Mth.lerp(w, leftLeg.zRot, lLegZ);
        CastPoseLock.capture(head, rightArm, leftArm, rightLeg, leftLeg);
        hat.copyFrom(head);
    }
}
