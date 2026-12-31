package net.godwand.client;

import net.godwand.item.GodWandItem;
import net.godwand.network.BlockDominionInputPayload;
import net.godwand.platform.Services;
import net.godwand.skill.BlockDominionManager;
import net.godwand.skill.BlockDominionRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side input & synchronized local movement prediction for Block Dominion (mode 9):
 * - Shift+LMB cycles mode; LMB/hold lifts blocks; LMB on open air triggers Earthen Surge
 * - Double-tap Space toggles Block Wings flight; Shift+Space while flying switches Hover <-> Elytra Glide mode
 * - Synchronized local prediction for Hover, Elytra Glide + Rocket Boost, and Ascending/Descending Block Stairs.
 */
public final class BlockDominionInput {
    private static boolean suppressHoldUntilRelease;
    private static int holdCooldown;
    private static boolean prevAttackDown;
    private static boolean attackHandledThisTick;

    private static boolean prevJumpDown;
    private static int jumpTapWindow;
    private static boolean prevShiftDown;
    private static int shiftTapWindow;
    private static int flightPacketCooldown;
    private static int stairPacketCooldown;
    private static int lastSentFwd, lastSentStrafe, lastSentVert;
    private static boolean lastSentBoost;
    private static boolean lastSentAscend;
    private static Vec3 localFlightVel = Vec3.ZERO;
    private static boolean wasLocalFlying;
    private static boolean wasLocalOnPillar;
    private static boolean syncedAutoDefense;
    private static int cutsceneReleaseCooldown;
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;

    static {
        GodWandItem.clientCanUseBlockDominion = () ->
                BlockDominionRenderer.isLocalManualActive() && BlockDominionRenderer.localReserveCount() > 0;
    }

    private BlockDominionInput() {}

    /** True when main hand holds God Wand on Block Dominion; suppresses block breaking in both Survival and Creative. */
    public static boolean eligible(Player player) {
        return player != null && !player.isSpectator()
                && player.getMainHandItem().getItem() instanceof GodWandItem
                && GodWandItem.getSkillMode(player.getMainHandItem()) == GodWandItem.MODE_BLOCK_DOMINION;
    }

    /** True when either main hand or offhand holds God Wand on Block Dominion (for non-combat mobility like Sky Pillar). */
    public static boolean holdsDominionWand(Player player) {
        if (player == null || player.isSpectator()) return false;
        if (player.getMainHandItem().getItem() instanceof GodWandItem
                && GodWandItem.getSkillMode(player.getMainHandItem()) == GodWandItem.MODE_BLOCK_DOMINION) {
            return true;
        }
        return player.getOffhandItem().getItem() instanceof GodWandItem
                && GodWandItem.getSkillMode(player.getOffhandItem()) == GodWandItem.MODE_BLOCK_DOMINION;
    }

    private static boolean inputJump(LocalPlayer player) { return player.input != null && player.input.jumping; }
    private static boolean inputShift(LocalPlayer player) { return player.input != null && player.input.shiftKeyDown; }
    private static float inputForward(LocalPlayer player) { return player.input == null ? 0f : player.input.forwardImpulse; }
    private static float inputLeft(LocalPlayer player) { return player.input == null ? 0f : player.input.leftImpulse; }

    /** Called from Minecraft.startAttack when eligible; always consumes left-click so blocks are never broken. */
    public static void onStartAttack(Minecraft client) {
        if (client == null || client.player == null || client.getConnection() == null) return;
        attackHandledThisTick = true;
        boolean sneaking = client.player.isShiftKeyDown() || client.player.isCrouching()
                || client.options.keyShift.isDown() || inputShift(client.player);
        if (sneaking) {
            suppressHoldUntilRelease = true;
            holdCooldown = BlockDominionRules.HOLD_PICKUP_INTERVAL;
            Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                    BlockDominionInputPayload.ACTION_CYCLE_MODE, BlockPos.ZERO));
            return;
        }
        suppressHoldUntilRelease = false;
        if (BlockDominionRenderer.isLocalManualActive()
                && (BlockDominionRenderer.localReserveCount() >= BlockDominionRules.CAGE_MIN_BLOCKS
                || BlockDominionRenderer.hasLocalActiveCage())) {
            net.minecraft.world.entity.LivingEntity target = findCrosshairLivingTarget(client, 20.0);
            if (target != null) {
                suppressHoldUntilRelease = true;
                Services.NETWORK.sendToServer(BlockDominionInputPayload.cageEntity(target.getId()));
                return;
            }
        }
        HitResult blockCheck = client.hitResult;
        if (!(blockCheck instanceof BlockHitResult bhr0 && bhr0.getType() == HitResult.Type.BLOCK)) {
            blockCheck = client.player.pick(7.0, 1.0f, false);
        }
        if (blockCheck instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            holdCooldown = BlockDominionRules.HOLD_PICKUP_INTERVAL;
            Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                    BlockDominionInputPayload.ACTION_PICKUP, bhr.getBlockPos()));
        } else if (BlockDominionRenderer.isLocalManualActive()) {
            suppressHoldUntilRelease = true;
            Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                    BlockDominionInputPayload.ACTION_EARTHEN_SURGE, BlockPos.ZERO));
        }
    }

    /** Finds a hostile/living target under the player's crosshair up to {@code range} blocks for Monolith Cage. */
    private static net.minecraft.world.entity.LivingEntity findCrosshairLivingTarget(Minecraft client, double range) {
        if (client.hitResult instanceof net.minecraft.world.phys.EntityHitResult ehr
                && ehr.getEntity() instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive()) {
            return l;
        }
        if (client.level == null || client.player == null) return null;
        if (client.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) return null;
        Vec3 eye = client.player.getEyePosition(1.0f);
        Vec3 look = client.player.getViewVector(1.0f).normalize();
        Vec3 end = eye.add(look.scale(range));
        var box = client.player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.2);
        net.minecraft.world.entity.LivingEntity best = null;
        double bestDistSq = range * range;
        for (var entity : client.level.getEntities(client.player, box,
                e -> e instanceof net.minecraft.world.entity.LivingEntity l && l.isAlive() && !l.isSpectator())) {
            var hit = entity.getBoundingBox().inflate(0.65).clip(eye, end);
            if (hit.isPresent()) {
                double d2 = eye.distanceToSqr(hit.get());
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    best = (net.minecraft.world.entity.LivingEntity) entity;
                }
            }
        }
        return best;
    }

    /** Per-client-tick handler for continuous pickup, double-tap Space wing toggle, Hover/Glide flight & Air-Step stairs. */
    public static void tick(Minecraft client) {
        if (client == null || client.player == null || client.getConnection() == null || client.level == null) {
            lastLevel = null;
            if (client == null || client.getConnection() == null) {
                ClientServerConfig.reset();
            }
            reset();
            return;
        }
        if (client.level != lastLevel) {
            lastLevel = client.level;
            reset();
        }
        if (!syncedAutoDefense) {
            syncedAutoDefense = true;
            Services.NETWORK.sendToServer(BlockDominionInputPayload.setAutoDefense(
                    net.godwand.config.GodWandConfig.CLIENT.dominionAutoDefense));
        }
        LocalPlayer player = client.player;
        boolean inGui = client.screen != null;

        tickMobility(client, player, inGui);

        boolean attackDown = client.options.keyAttack.isDown() || BlueRedInput.attackHeld;
        boolean freshAttack = attackDown && !prevAttackDown;
        prevAttackDown = attackDown;
        boolean handledStartAttack = attackHandledThisTick;
        attackHandledThisTick = false;

        if (!attackDown || inGui || !eligible(player)) {
            suppressHoldUntilRelease = false;
            holdCooldown = 0;
            return;
        }
        if (freshAttack && !handledStartAttack) {
            onStartAttack(client);
            attackHandledThisTick = false;
            return;
        }
        boolean sneaking = player.isShiftKeyDown() || player.isCrouching()
                || client.options.keyShift.isDown() || inputShift(player);
        if (suppressHoldUntilRelease || sneaking) return;
        if (holdCooldown > 0) {
            holdCooldown--;
            return;
        }
        if (client.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            holdCooldown = BlockDominionRules.HOLD_PICKUP_INTERVAL;
            Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                    BlockDominionInputPayload.ACTION_PICKUP, bhr.getBlockPos()));
        }
    }

    private static void tickMobility(Minecraft client, LocalPlayer player, boolean inGui) {
        boolean inCutsceneLock = AtomicCinematic.movementLocked()
                || FugaCinematic.movementLocked()
                || SilentGateCinematic.movementLocked()
                || SwordRainCinematic.movementLocked()
                || PurpleCinematic.movementLocked();
        boolean localCutscene = AtomicCinematic.active()
                || FugaCinematic.active()
                || SilentGateCinematic.active()
                || SwordRainCinematic.active()
                || PurpleCinematic.active();
        if (BlockDominionRenderer.isLocalHiddenInCutscene() && !inCutsceneLock && !localCutscene) {
            if (cutsceneReleaseCooldown <= 0) {
                Services.NETWORK.sendToServer(BlockDominionInputPayload.releaseCutscene());
                cutsceneReleaseCooldown = 10;
            } else {
                cutsceneReleaseCooldown--;
            }
        } else {
            cutsceneReleaseCooldown = 0;
        }

        boolean jumpDown = !inGui && (client.options.keyJump.isDown() || inputJump(player));
        boolean shiftDown = !inGui && (client.options.keyShift.isDown() || inputShift(player) || player.isShiftKeyDown());
        boolean freshJump = jumpDown && !prevJumpDown;
        boolean freshShift = shiftDown && !prevShiftDown;
        prevJumpDown = jumpDown;
        prevShiftDown = shiftDown;
        if (jumpTapWindow > 0) jumpTapWindow--;
        if (shiftTapWindow > 0) shiftTapWindow--;

        boolean localManual = BlockDominionRenderer.isLocalManualActive();
        int localBlocks = BlockDominionRenderer.localReserveCount();
        boolean localFlying = BlockDominionRenderer.isLocalWingFlying();
        boolean localGlide = BlockDominionRenderer.isLocalGlideMode();
        boolean localStairs = BlockDominionRenderer.isLocalAirStairs();
        double[] pillar = BlockDominionRenderer.localPillarState();
        boolean hasPillar = pillar != null;
        int pillarBlocks = BlockDominionRenderer.localPillarBlockCount();

        // Double-tap Shift raises, stops, or recalls the temporary Sky Pillar (works in main hand OR offhand)!
        if (freshShift && !localFlying && localManual && (holdsDominionWand(player) || hasPillar)
                && !BlockDominionRenderer.isLocalVolleyCharging()
                && (hasPillar || localBlocks >= BlockDominionRules.PILLAR_MIN_BLOCKS)) {
            if (shiftTapWindow > 0) {
                shiftTapWindow = 0;
                Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                        BlockDominionInputPayload.ACTION_TOGGLE_PILLAR, BlockPos.ZERO));
            } else {
                shiftTapWindow = 10;
            }
        }

        // While flying, Shift + Space cleanly toggles between Hover Mode and Elytra Glide Mode!
        if (localFlying && freshJump && shiftDown) {
            jumpTapWindow = 0;
            Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                    BlockDominionInputPayload.ACTION_TOGGLE_FLIGHT_STYLE, BlockPos.ZERO));
            return;
        }

        // Space on Sky Pillar vaults cleanly off; Double-tap Space recalls pillar blocks straight into Block Wings!
        boolean vaultedFromPillar = false;
        boolean canToggleWings = localFlying
                || ((localBlocks + pillarBlocks) >= BlockDominionRules.MIN_FLIGHT_BLOCKS
                && (!player.onGround() || hasPillar));
        if (freshJump && !shiftDown && localManual) {
            if (jumpTapWindow > 0 && canToggleWings) {
                jumpTapWindow = 0;
                wasLocalOnPillar = false;
                Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                        BlockDominionInputPayload.ACTION_TOGGLE_FLIGHT, BlockPos.ZERO));
                if (!localFlying) {
                    if (player.getAbilities().flying) player.getAbilities().flying = false;
                    if (player.isFallFlying()) player.stopFallFlying();
                    if (player.isSwimming()) player.setSwimming(false);
                    BlockDominionManager.setClientElytraSuppressed(player.getId());
                    BlockDominionManager.setClientWingFlying(player.getId());
                }
            } else if (hasPillar && !localFlying) {
                double dx = player.getX() - pillar[0];
                double dz = player.getZ() - pillar[2];
                double topY = pillar[1] + pillar[3];
                if (dx * dx + dz * dz <= 1.85 * 1.85 && Math.abs(player.getY() - topY) <= 2.4) {
                    Services.NETWORK.sendToServer(new BlockDominionInputPayload(
                            BlockDominionInputPayload.ACTION_PILLAR_JUMP, BlockPos.ZERO));
                    player.setNoGravity(false);
                    player.fallDistance = 0.0f;
                    Vec3 cur = player.getDeltaMovement();
                    player.setDeltaMovement(cur.x, Math.max(0.66, cur.y), cur.z);
                    vaultedFromPillar = true;
                    wasLocalOnPillar = false;
                    jumpTapWindow = 10;
                } else if (canToggleWings) {
                    jumpTapWindow = 10;
                }
            } else if (canToggleWings) {
                jumpTapWindow = 10;
            }
        }

        if (localFlying) {
            if (!wasLocalFlying) {
                localFlightVel = player.getDeltaMovement();
                wasLocalFlying = true;
            }
            if (player.getAbilities().flying) {
                player.getAbilities().flying = false;
            }
            BlockDominionManager.setClientPerchedOnPillar(-1);
            BlockDominionManager.setClientElytraSuppressed(player.getId());
            BlockDominionManager.setClientWingFlying(player.getId());
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
            if (player.isSwimming()) {
                player.setSwimming(false);
            }
            int keyFwd = (client.options.keyUp.isDown() ? 1 : 0) - (client.options.keyDown.isDown() ? 1 : 0);
            float stickFwd = inputForward(player);
            int fwd = inGui ? 0 : (keyFwd != 0 ? keyFwd : (stickFwd > 0.2f ? 1 : (stickFwd < -0.2f ? -1 : 0)));
            int keyStrafe = (client.options.keyRight.isDown() ? 1 : 0) - (client.options.keyLeft.isDown() ? 1 : 0);
            float stickLeft = inputLeft(player);
            int strafe = inGui ? 0 : (keyStrafe != 0 ? keyStrafe : (stickLeft < -0.2f ? 1 : (stickLeft > 0.2f ? -1 : 0)));
            boolean useDown = !inGui && (client.options.keyUse.isDown() || player.isUsingItem());
            boolean chargingOrbital = BlockDominionRenderer.isLocalVolleyCharging()
                    || (!inGui && shiftDown && useDown && eligible(player));
            int vert = inGui ? 0 : (jumpDown ? 1 : 0) - (shiftDown && !chargingOrbital ? 1 : 0);
            boolean sprintDown = !inGui && (client.options.keySprint.isDown() || player.isSprinting());
            boolean boost = !chargingOrbital && (localGlide
                    ? (sprintDown || jumpDown)
                    : (sprintDown && (fwd != 0 || strafe != 0 || vert != 0)));

            // The server is still told about the key, so it knows when the player lets go of it.
            boolean boosting = boost && !BlockDominionRenderer.isLocalBoostHeldBack();

            float yawRad = (float) Math.toRadians(player.getYRot());
            Vec3 yawFwd = new Vec3(-net.minecraft.util.Mth.sin(yawRad), 0.0, net.minecraft.util.Mth.cos(yawRad));
            if (chargingOrbital) {
                // Hold regal midair hover while charging Shift+RMB Orbital Meteor Barrage!
                localFlightVel = BlockDominionRules.stepFlightVelocity(
                        localFlightVel, player.getViewVector(1.0f), yawFwd, 0, 0, Math.max(0, vert), false, localBlocks);
            } else if (localGlide) {
                localFlightVel = BlockDominionRules.stepGlideVelocity(
                        localFlightVel, player.getViewVector(1.0f), yawFwd, strafe, boosting, localBlocks);
            } else {
                localFlightVel = BlockDominionRules.stepFlightVelocity(
                        localFlightVel, player.getViewVector(1.0f), yawFwd, fwd, strafe, vert, boosting, localBlocks);
            }
            player.setNoGravity(true);
            player.fallDistance = 0.0f;
            player.setDeltaMovement(localFlightVel);

            boolean changed = fwd != lastSentFwd || strafe != lastSentStrafe || vert != lastSentVert || boost != lastSentBoost;
            if (changed || flightPacketCooldown <= 0) {
                Services.NETWORK.sendToServer(BlockDominionInputPayload.flightControl(fwd, strafe, vert, boost));
                lastSentFwd = fwd;
                lastSentStrafe = strafe;
                lastSentVert = vert;
                lastSentBoost = boost;
                flightPacketCooldown = 2;
            } else {
                flightPacketCooldown--;
            }
            return;
        }

        if (wasLocalFlying) {
            wasLocalFlying = false;
            localFlightVel = Vec3.ZERO;
            player.setNoGravity(false);
        }

        boolean perchedOnPillar = false;
        boolean onPillar = false;

        if (hasPillar && !vaultedFromPillar) {
            double bx = pillar[0], by = pillar[1], bz = pillar[2], h = pillar[3];
            boolean rising = pillar[4] > 0.5;
            double topY = by + h;
            double dx = player.getX() - bx;
            double dz = player.getZ() - bz;
            double horizSq = dx * dx + dz * dz;
            if (rising && horizSq <= 2.2 * 2.2) {
                BlockPos head1 = BlockPos.containing(bx, topY + 1.95, bz);
                BlockPos head2 = BlockPos.containing(bx, topY + 2.45, bz);
                boolean blocked = !client.level.getBlockState(head1).getCollisionShape(client.level, head1).isEmpty()
                        || !client.level.getBlockState(head2).getCollisionShape(client.level, head2).isEmpty();
                double pullX = (bx - player.getX()) * 0.25;
                double pullZ = (bz - player.getZ()) * 0.25;
                player.setNoGravity(true);
                player.fallDistance = 0.0f;
                if (!blocked && player.getY() < topY) {
                    player.setPos(player.getX(), topY, player.getZ());
                }
                double maxTopY = by + pillar[5];
                double lift = blocked ? 0.0 : BlockDominionRules.pillarLiftVelocity(player.getY(), maxTopY);
                player.setDeltaMovement(pullX, lift, pullZ);
                wasLocalOnPillar = true;
                onPillar = true;
            } else if (!rising && horizSq <= 1.25 * 1.25 && player.getY() >= topY - 1.15 && player.getY() <= topY + 0.65) {
                player.fallDistance = 0.0f;
                if (player.getY() <= topY + 0.08) {
                    double targetX = player.getX();
                    double targetZ = player.getZ();
                    if (shiftDown && horizSq > 0.72 * 0.72) {
                        double scale = 0.72 / Math.sqrt(horizSq);
                        targetX = bx + dx * scale;
                        targetZ = bz + dz * scale;
                    }
                    if (player.getY() < topY || targetX != player.getX() || targetZ != player.getZ()) {
                        player.setPos(targetX, Math.max(topY, player.getY()), targetZ);
                    }
                    player.setNoGravity(true);
                    player.setOnGround(true);
                    Vec3 cur = player.getDeltaMovement();
                    if (player.hurtTime > 0) {
                        player.setDeltaMovement(cur.x * 0.15 + (bx - player.getX()) * 0.25, Math.max(0.0, cur.y), cur.z * 0.15 + (bz - player.getZ()) * 0.25);
                    } else {
                        player.setDeltaMovement(cur.x, Math.max(0.0, cur.y), cur.z);
                    }
                    wasLocalOnPillar = true;
                    perchedOnPillar = true;
                    onPillar = true;
                } else if (wasLocalOnPillar) {
                    wasLocalOnPillar = false;
                    player.setNoGravity(false);
                }
            } else if (wasLocalOnPillar) {
                wasLocalOnPillar = false;
                player.setNoGravity(false);
            }
        } else if (wasLocalOnPillar) {
            wasLocalOnPillar = false;
            player.setNoGravity(false);
        }

        BlockDominionManager.setClientPerchedOnPillar(perchedOnPillar ? player.getId() : -1);
        BlockDominionManager.setClientWingFlying(-1);
        boolean suppressElytra = onPillar || inCutsceneLock;
        BlockDominionManager.setClientElytraSuppressed(suppressElytra ? player.getId() : -1);
        if (suppressElytra && player.isFallFlying()) {
            player.stopFallFlying();
        }
    }

    public static void reset() {
        suppressHoldUntilRelease = false;
        holdCooldown = 0;
        prevAttackDown = false;
        attackHandledThisTick = false;
        prevJumpDown = false;
        jumpTapWindow = 0;
        prevShiftDown = false;
        shiftTapWindow = 0;
        flightPacketCooldown = 0;
        stairPacketCooldown = 0;
        lastSentFwd = lastSentStrafe = lastSentVert = 0;
        lastSentBoost = false;
        lastSentAscend = false;
        localFlightVel = Vec3.ZERO;
        wasLocalFlying = false;
        wasLocalOnPillar = false;
        syncedAutoDefense = false;
        cutsceneReleaseCooldown = 0;
        BlockDominionManager.setClientPerchedOnPillar(-1);
        BlockDominionManager.setClientElytraSuppressed(-1);
        BlockDominionManager.setClientWingFlying(-1);
    }
}
