package net.godwand.qa;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.godwand.GodWandMod;
import net.godwand.client.IceDomainRenderer;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.skill.IceDomainManager;
import net.godwand.skill.IceDomainSequence;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Development-only QA probe for Ice Domain:
 * selects mode 11, spawns zombies + cow + target dummy + small pond & trees,
 * right-clicks to cast, captures stills across all 7 cutscene shots (a-NNN) and domain play (d-NNN),
 * hits a frozen zombie to verify instant shatter, cancels with sneak + right-click,
 * and logs FPS per phase and max/avg quads per frame.
 */
public final class IceDomainProbe implements ClientModInitializer {
    private static final int OX = 5000, OZ = 5000;
    /** Where the moves are tried (owner, 2026-12-07: out away from the middle, so the lily and its clutter stay out of the shots). */
    private static final int MX = OX + 72, MZ = OZ;
    private static final int[] CUTSCENE_SHOTS = {8, 24, 42, 50, 60, 75, 88, 105, 125, 135, 140, 145, 152, 160, 165, 175, 185, 195, 204, 207, 209, 211, 213, 214, 215, 216, 218, 228, 250, 262, 272, 286, 298, 310, 325, 345, 370, 395, 410, 435, 455, 475, 500, 525};
    // The lily nods toward yaw 0 + 0.6 rad (IceDomainDraw.nodDir): stand out on that side, above, to see its face.
    private static final double NX = -Math.sin(0.6), NZ = Math.cos(0.6);
    private static final double[] LILY_CAM = {OX + 0.5 + NX * 52, 46, OZ + 0.5 + NZ * 52};
    private static final double[] LILY_HEAD = {OX + 0.5 + NX * 10, 66, OZ + 0.5 + NZ * 10};
    private static final float LILY_YAW = (float) Math.toDegrees(Math.atan2(-(LILY_HEAD[0] - LILY_CAM[0]), LILY_HEAD[2] - LILY_CAM[2]));
    private static final float LILY_PITCH = (float) -Math.toDegrees(Math.atan2(LILY_HEAD[1] - LILY_CAM[1],
            Math.hypot(LILY_HEAD[0] - LILY_CAM[0], LILY_HEAD[2] - LILY_CAM[2])));
    private static final int[] DOMAIN_SHOTS = {10, 30, 55, 85, 160, 175, 200, 220};

    private static final int VIDEO_RATE = 5;
    private int ticks, stage, since, clickAt, ground;
    private long cutFpsSum, cutFpsN, domFpsSum, domFpsN;
    private int cutFpsMin = Integer.MAX_VALUE, domFpsMin = Integer.MAX_VALUE;
    private long quadSum, quadN;
    private int quadMax;
    private boolean moved, shatteredTested, cancelledTested;
    private long profF, profT, profA, profS, profC, profD, profM;
    private UUID shatterZombie;
    private UUID timeItem, timeArrow, edgeArrow;
    private net.minecraft.world.phys.Vec3 edgeSite;
    private final List<UUID> targets = new ArrayList<>();
    private final Set<Integer> capturedCut = new HashSet<>();
    private final Set<Integer> capturedDom = new HashSet<>();
    private final String run = Long.toString(System.currentTimeMillis());

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean("godwand.fuga.qa")) throw new IllegalStateException("QA flag required");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void grab(Minecraft c, String name) {
        if (!Files.exists(c.gameDirectory.toPath().getParent().resolve("noshots"))) {
            Screenshot.grab(c.gameDirectory, "ice-" + run + "/" + name + ".png", c.getMainRenderTarget(), m -> {});
        }
    }

    private void buildScenicTestStage(net.minecraft.server.level.ServerLevel level) {
        // Small reflective pond to the right-front so frozen water shows clearly in shots
        for (int dx = 8; dx <= 20; dx++) {
            for (int dz = 6; dz <= 18; dz++) {
                if (Math.hypot(dx - 14, dz - 12) <= 6.2) {
                    for (int dy = 1; dy <= 3; dy++) {
                        level.setBlock(new BlockPos(OX + dx, ground - dy, OZ + dz), Blocks.WATER.defaultBlockState(), 2);
                    }
                }
            }
        }
        // A few oak trees around the domain perimeter for crystal glazing & silhouette depth
        int[][] treePos = {{-12, 14}, {18, 26}, {-18, 28}, {6, 32}};
        var log = Blocks.OAK_LOG.defaultBlockState();
        var leaves = Blocks.OAK_LEAVES.defaultBlockState();
        for (int[] tp : treePos) {
            int tx = OX + tp[0], tz = OZ + tp[1];
            int ty = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
            for (int y = 0; y < 5; y++) level.setBlock(new BlockPos(tx, ty + y, tz), log, 2);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int y = 3; y <= 6; y++) {
                        if (Math.abs(dx) + Math.abs(dz) + Math.max(0, y - 5) * 2 < 4) {
                            BlockPos lp = new BlockPos(tx + dx, ty + y, tz + dz);
                            if (level.getBlockState(lp).isAir()) level.setBlock(lp, leaves, 2);
                        }
                    }
                }
            }
        }
    }

    private void tick(Minecraft c) {
        var server = c.getSingleplayerServer();
        if (c.player == null || c.level == null || server == null
                || !c.gameDirectory.toPath().toAbsolutePath().normalize().endsWith(Path.of("build", "fuga-qa", "run"))) return;
        c.options.pauseOnLostFocus = false;
        if (Files.exists(c.gameDirectory.toPath().getParent().resolve("stop"))) { c.stop(); return; }
        ticks++;

        if (stage == 0 && !moved && ticks > 60 && c.screen == null) {
            moved = true;
            since = ticks;
            server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                p.setGameMode(GameType.CREATIVE);
                p.connection.teleport(OX + 0.5, 100, OZ + 0.5, 0, 0);
            }).join();
        }

        if (stage == 0 && moved && ticks - since > 160) {
            c.getWindow().setWindowed(1280, 720);
            c.options.framerateLimit().set(60);
            c.options.renderDistance().set(8);
            c.options.guiScale().set(2);
            c.options.setCameraType(CameraType.FIRST_PERSON);
            c.options.broadcastOptions();
            GodWandConfig.CLIENT.iceCutscene = true;

            server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                var level = p.serverLevel();
                p.setGameMode(GameType.CREATIVE);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.setDayTime(18000);
                level.setWeatherParameters(60000, 0, false, false);
                ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, OX, OZ);
                buildScenicTestStage(level);

                // Spawn zombies, a cow, and an iron golem target dummy in front of caster
                double[][] spawns = {
                        {0, 8}, {-5, 12}, {5, 14}, {-2, 20}, {7, 22}, {-8, 18}
                };
                for (int i = 0; i < spawns.length; i++) {
                    double sx = OX + spawns[i][0] + 0.5, sz = OZ + spawns[i][1] + 0.5;
                    int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(sx), (int) Math.floor(sz));
                    Mob m = (Mob) (i < 4 ? EntityType.ZOMBIE : i == 4 ? EntityType.COW : EntityType.SNIFFER).create(level);
                    m.setPos(sx, gy, sz);
                    m.setPersistenceRequired();
                    level.addFreshEntity(m);
                    targets.add(m.getUUID());
                    if (i == 0) shatterZombie = m.getUUID();
                }

                var wand = new ItemStack(GodWandMod.GOD_WAND_ITEM);
                GodWandItem.setSkillMode(wand, GodWandItem.MODE_ICE_DOMAIN);
                p.getInventory().setItem(0, wand);
                p.getInventory().selected = 0;
                p.getInventory().setItem(40, ItemStack.EMPTY);
                p.connection.teleport(OX + 0.5, ground, OZ + 0.5, 0, 0);
                p.inventoryMenu.broadcastChanges();
            }).join();

            c.player.getInventory().selected = 0;
            c.player.connection.send(new ServerboundSetCarriedItemPacket(0));
            try {
                Files.createDirectories(c.gameDirectory.toPath().resolve("screenshots/ice-" + run));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            stage = 1;
            since = ticks;
            System.out.println("ICE_QA SETUP run=" + run + " ground=" + ground + " targets=" + targets.size());
        }

        if (stage == 1 && ticks - since > 60 && GodWandItem.getSkillMode(c.player.getMainHandItem()) == GodWandItem.MODE_ICE_DOMAIN) {
            stage = 2;
            clickAt = ticks;
            c.player.setYRot(0);
            c.player.setXRot(0);
            c.gameMode.useItem(c.player, InteractionHand.MAIN_HAND);
            System.out.println("ICE_QA CAST");
        }

        if (stage != 2) return;
        int age = ticks - clickAt;
        if (age > IceDomainSequence.CUTSCENE_TICKS + 410) {   // backstop; the run ends itself at domain tick 275
            finish(c);
            return;
        }

        // Video mode (build/fuga-qa/video exists): every tick of the cutscene and the first 10 s of play (the slash ends near domain
        // tick 160; owner, 2026-12-05: the video lost its end), for tools/ice-qa/video.ps1.
        // The game runs at a quarter speed while it films, so every tick gets a frame of its own even on a busy machine (at 20 ticks a
        // second a frame rate under 20 left ticks sharing a frame: the video stuttered though the game did not; owner, 2026-12-06).
        boolean video = Files.exists(c.gameDirectory.toPath().getParent().resolve("video"));
        if (video && (age == 0 || age == IceDomainSequence.CUTSCENE_TICKS + 285)) {
            String rate = age == 0 ? "tick rate " + VIDEO_RATE : "tick rate 20";
            server.submit(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), rate)).join();
        }
        if (video && age < IceDomainSequence.CUTSCENE_TICKS + 285) {
            grab(c, String.format(Locale.ROOT, "v-%04d", age));
        }
        int fps = c.getFps();
        int quads = IceDomainRenderer.lastQuads();
        if (quads > 0) {
            quadSum += quads;
            quadN++;
            quadMax = Math.max(quadMax, quads);
        }

        if (age < IceDomainSequence.CUTSCENE_TICKS) {
            if (ticks % 4 == 0 && fps > 0) {
                cutFpsSum += fps;
                cutFpsN++;
                cutFpsMin = Math.min(cutFpsMin, fps);
            }
            for (int shot : CUTSCENE_SHOTS) {
                if (age >= shot && capturedCut.add(shot)) {
                    grab(c, String.format(Locale.ROOT, "a-%03d", shot));
                    System.out.printf(Locale.ROOT, "ICE_QA SHOT a-%03d fps=%d quads=%d%n", shot, fps, quads);
                }
            }
            if (age == IceDomainSequence.WAVE_END + 3) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    var lvl = p.serverLevel();
                    int frozenCount = 0;
                    for (UUID u : targets) {
                        var e = lvl.getEntity(u);
                        if (e instanceof net.minecraft.world.entity.LivingEntity l && IceDomainManager.frozen(l)) frozenCount++;
                    }
                    System.out.println("ICE_QA WAVE_FROZEN count=" + frozenCount + "/" + targets.size()
                            + " locked=" + IceDomainManager.movementLocked(p) + " invuln=" + IceDomainManager.invulnerable(p));
                }).join();
            }
        } else {
            int domAge = age - IceDomainSequence.CUTSCENE_TICKS;
            if (ticks % 4 == 0 && fps > 0) {
                domFpsSum += fps;
                domFpsN++;
                domFpsMin = Math.min(domFpsMin, fps);
            }
            // Look slightly down at the frozen field & mobs during domain stills
            if (domAge == 5) {
                c.player.setYRot(0);
                c.player.setXRot(12);
            }
            // The lily, close: from 55 blocks out and 30 up, looking at the flower (the same framing every round, to compare with the ref).
            if (domAge == 14) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    p.connection.teleport(LILY_CAM[0], ground + LILY_CAM[1], LILY_CAM[2], LILY_YAW, LILY_PITCH);
                }).join();
            }
            if (domAge >= 16 && domAge <= 24) { c.player.setYRot(LILY_YAW); c.player.setXRot(LILY_PITCH); c.player.setDeltaMovement(0, 0, 0); }
            if (domAge == 24) grab(c, "d-024-lily");
            if (domAge == 26) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.getAbilities().flying = false;
                    p.onUpdateAbilities();
                    p.connection.teleport(MX + 0.5, ground + 1, MZ + 0.5, 0f, 12f);
                }).join();
                c.player.setYRot(0f);
                c.player.setXRot(12f);
            }
            if (domAge == 109) {
                c.player.setYRot(-100);
                c.player.setXRot(40);
                System.out.println("ICE_QA STEPS n=" + net.godwand.client.IceDomainCinematic.stepCount(c.player.getId()));
            }
            if (domAge == 150) {
                int chilled = 0, lit = 0;
                for (var e : c.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.LivingEntity) { if (net.godwand.client.IceDomainCinematic.chilled(e)) chilled++; else lit++; }
                System.out.println("ICE_QA CHILL d=150 chilled=" + chilled + " free=" + lit + " playerChilled=" + net.godwand.client.IceDomainCinematic.chilled(c.player));
            }
            if (domAge == 150) {
                c.player.setYRot(0);
                c.player.setXRot(18);
            }
            // The dragon dive: left click at domain tick 30 (aimed ahead at the zombies), stills through its beats.
            if (domAge == 29) { c.player.setYRot(0f); c.player.setXRot(4f); }
            if (domAge == 30) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.setXRot(4f);
                    p.setYRot(0f);
                    System.out.println("ICE_QA DIVE ok=" + IceDomainManager.onLeftClick(p));
                }).join();
            }
            // Watch it from the side, out past the target with the lily off to the left (from behind the lily its giant petals hid it): 62 out, 22 up, looking a little up the dive line.
            if (domAge == 31) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    p.connection.teleport(MX + 0.5 + 62, ground + 22, MZ + 0.5 + 24, 90f, -14f);
                }).join();
            }
            if (domAge >= 32 && domAge <= 98) {
                // held there from the client too (r81: with the game slowed for the video the client fell back to the ground)
                c.player.getAbilities().flying = true;
                c.player.setPos(MX + 0.5 + 62, ground + 22, MZ + 0.5 + 24);
                c.player.setYRot(90f); c.player.setXRot(-14f); c.player.setDeltaMovement(0, 0, 0);
                if (domAge == 40) System.out.println("ICE_QA DIVEVIEW client=" + c.player.position() + " ground=" + ground + " server="
                        + server.getPlayerList().getPlayer(c.player.getUUID()).position());
            }
            if (domAge == 100) {
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.getAbilities().flying = false;
                    p.onUpdateAbilities();
                    p.connection.teleport(MX + 0.5, ground + 1, MZ + 0.5 - 24, 0f, 12f);   // back from the dive's crater, for the aura
                }).join();
            }
            for (int k : new int[]{36, 46, 56, 63, 67, 70, 72, 76, 84}) {
                if (domAge == k) grab(c, String.format(Locale.ROOT, "e-dive-%02d", k - 30));
            }
            // The frost aura: right click held from domain tick 93 to 137 (owner, 2026-12-07: "aura nhanh quá chưa thấy": the release and a
            // surge), seen from behind the caster.
            // The game slowed to a fifth through the aura so the stills land on their ticks (QA frame rates can be very low).
            if (domAge == 99 || domAge == 151) {
                String rate = domAge == 99 ? "tick rate 4" : "tick rate " + (video ? VIDEO_RATE : 20);
                server.submit(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), rate)).join();
            }
            if (domAge == 105) {
                c.player.setYRot(0f); c.player.setXRot(10f); c.player.setDeltaMovement(0, 0, 0);
                // As a player does it: the use key held down, right click through the normal path.
                net.minecraft.client.KeyMapping.set(c.options.keyUse.getDefaultKey(), true);
                c.gameMode.useItem(c.player, InteractionHand.MAIN_HAND);
                System.out.println("ICE_QA AURA clientUsing=" + c.player.isUsingItem());
            }
            if (domAge == 107 || domAge == 110 || domAge == 114) {
                try {
                    var k = net.godwand.client.IceDomainCinematic.class;
                    var fc = k.getDeclaredField("auraCam"); fc.setAccessible(true);
                    var fw = k.getDeclaredField("auraWeight"); fw.setAccessible(true);
                    var fp = k.getDeclaredField("auraPending"); fp.setAccessible(true);
                    var pose = net.godwand.client.IceDomainCinematic.camera(1f, c.player.getEyePosition(), c.player.getYRot(), c.player.getXRot());
                    System.out.println("ICE_QA AURACAM2 t=" + domAge + " pending=" + fp.get(null) + " pose=" + (pose == null ? null : pose.position()));
                    System.out.println("ICE_QA AURACAM t=" + domAge + " cam=" + fc.get(null) + " w=" + fw.get(null)
                            + " cfg=" + net.godwand.config.GodWandConfig.CLIENT.iceMoveCameras + " v=" + c.player.getDeltaMovement()
                            + " camPos=" + c.gameRenderer.getMainCamera().getPosition() + " eye=" + c.player.getEyePosition());
                    StringBuilder sb = new StringBuilder("ICE_QA AURABLOCKS t=" + domAge);
                    var cp = c.gameRenderer.getMainCamera().getPosition();
                    for (int dy = -2; dy <= 3; dy++) {
                        var bp = net.minecraft.core.BlockPos.containing(cp.x, cp.y + dy, cp.z);
                        sb.append(" ").append(dy).append(":").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(c.level.getBlockState(bp).getBlock()).getPath());
                    }
                    var fp2 = c.player.blockPosition();
                    sb.append(" feet:").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(c.level.getBlockState(fp2.below()).getBlock()).getPath())
                      .append(" top=").append(c.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, fp2.getX(), fp2.getZ()));
                    System.out.println(sb);
                } catch (ReflectiveOperationException e) { System.out.println("ICE_QA AURACAM " + e); }
            }
            if (domAge == 107) server.submit(() -> System.out.println("ICE_QA AURA serverUsing="
                    + server.getPlayerList().getPlayer(c.player.getUUID()).isUsingItem())).join();
            if (domAge >= 106 && domAge <= 150) { c.player.setYRot(0f); c.player.setXRot(10f); }
            // A step mid-hold: the aura shot glides back to the player's own view.
            if (domAge == 116) c.player.setPos(c.player.getX() + 0.6, c.player.getY(), c.player.getZ());
            for (int k : new int[]{108, 111, 115, 117, 119, 130, 140, 148}) {
                if (domAge == k) grab(c, String.format(Locale.ROOT, "f-aura-%02d", k - 105));
            }
            if (domAge == 149) {
                net.minecraft.client.KeyMapping.set(c.options.keyUse.getDefaultKey(), false);
            }
            if (domAge == 150) server.submit(() -> System.out.println("ICE_QA AURA released cooldownOk="
                    + !IceDomainManager.beginAura(server.getPlayerList().getPlayer(c.player.getUUID())))).join();
            if (domAge == 151) grab(c, "f-aura-off");
            // The world slash: left click while the aura is held (domain tick 136), the cut run ahead through the zombies; stills through it.
            // Aimed away from the lily (yaw 180), out across the domain and past its edge, as a player clear of the tree would.
            if (domAge == 148) server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                p.setYRot(180f); p.setYHeadRot(180f); p.setXRot(10f);   // the look follows the head
                System.out.println("ICE_QA SLASH gt=" + p.level().getGameTime() + " look=" + p.getViewVector(1f) + " ok=" + IceDomainManager.onLeftClick(p));
            }).join();
            if (domAge >= 148 && domAge <= 222) { c.player.setYRot(180f); c.player.setXRot(10f); c.player.setYHeadRot(180f); c.player.yBodyRot = 180f; c.player.yBodyRotO = 180f; }
            for (int k : new int[]{150, 154, 158, 162, 165, 166, 167, 168, 170, 174, 178, 184, 188, 192, 194, 195, 198, 206}) {
                if (domAge == k) {
                    grab(c, String.format(Locale.ROOT, "g-slash-%02d", k - 148));
                    var cam = c.gameRenderer.getMainCamera();
                    System.out.println("ICE_QA SLASHCAM " + (k - 148) + " rel=" + cam.getPosition().subtract(c.player.position())
                            + " yaw=" + cam.getYRot() + " pitch=" + cam.getXRot() + " gt=" + c.level.getGameTime() + " body=" + c.player.yBodyRot);
                }
            }
            // Held time (owner, 2026-12-09): an item and an arrow thrown in under the closed dome should hang where they are.
            // (owner, 2026-12-10: arrows and mobs pushed in from outside stopped short of the dome) one shot in from outside, its distance
            // from the cast site logged as it comes; it must keep flying until it is inside (dist < R).
            // (only with a small domain: the far edge of a wide one is past the simulation distance, where nothing ticks)
            if (domAge >= 20 && domAge <= 56 && domAge % 4 == 0 && net.godwand.config.GodWandConfig.SERVER.iceDomainRadiusBlocks <= 96) server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                var lvl = p.serverLevel();
                double R = net.godwand.config.GodWandConfig.SERVER.iceDomainRadiusBlocks;
                if (domAge == 20) {
                    edgeSite = new net.minecraft.world.phys.Vec3(OX + 0.5, ground, OZ + 0.5);   // the cast site (the caster is elsewhere by now)
                    var arrow = new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW, lvl);
                    arrow.setPos(edgeSite.x + R + 12, edgeSite.y + 3, edgeSite.z + 3); arrow.setDeltaMovement(-1.2, 0.12, 0); arrow.setNoGravity(true);
                    lvl.addFreshEntity(arrow); edgeArrow = arrow.getUUID();
                }
                var ar = lvl.getEntity(edgeArrow);
                if (ar != null) System.out.printf(java.util.Locale.ROOT, "ICE_QA EDGE d=%d f=%.2f dist=%.1f R=%.0f y=%.1f v=%.2f%n", domAge, net.godwand.skill.IceTimeDome.factor(ar),
                        Math.sqrt(Math.pow(ar.getX() - edgeSite.x, 2) + Math.pow(Math.max(0, ar.getY() - edgeSite.y), 2) + Math.pow(ar.getZ() - edgeSite.z, 2)), R, ar.getY() - edgeSite.y, ar.getDeltaMovement().length());
            }).join();
            if (domAge == 30) server.submit(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "weather rain")).join();
            if (domAge >= 30 && domAge <= 200 && domAge % 20 == 10) {
                var sl = server.overworld();
                float srv = server.submit(() -> sl.getRainLevel(1f)).join();
                boolean rs = server.submit(() -> sl.isRaining()).join();
                float cli = c.level == null ? -1f : c.level.getRainLevel(1f);
                System.out.printf(java.util.Locale.ROOT, "ICE_QA RAIN d=%d srvRaining=%b srv=%.2f cli=%.2f gt=%d%n", domAge, rs, srv, cli, sl.getGameTime());
            }
            if (domAge == 60 || domAge == 120) server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                var lvl = p.serverLevel();
                if (domAge == 60) {
                    var item = new net.minecraft.world.entity.item.ItemEntity(lvl, MX + 0.5, ground + 6, MZ + 6.5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
                    lvl.addFreshEntity(item); timeItem = item.getUUID();
                    var arrow = new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW, lvl);
                    arrow.setPos(MX + 2.5, ground + 4, MZ + 6.5); arrow.setDeltaMovement(0.8, 0.3, 0); lvl.addFreshEntity(arrow); timeArrow = arrow.getUUID();
                }
                var i = lvl.getEntity(timeItem); var ar = lvl.getEntity(timeArrow);
                System.out.println("ICE_QA TIME d=" + domAge + " scale=" + net.godwand.skill.IceTimeDome.scale() + " item=" + (i == null ? null : i.position()) + " arrow=" + (ar == null ? null : ar.position()));
            }).join();
            // Test instant shatter on the first frozen zombie at domain tick 45
            if (!shatteredTested && domAge >= 45) {
                shatteredTested = true;
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    var lvl = p.serverLevel();
                    var z = lvl.getEntity(shatterZombie);
                    if (z instanceof net.minecraft.world.entity.LivingEntity living) {
                        boolean wasFrozen = IceDomainManager.frozen(living);
                        living.hurt(lvl.damageSources().playerAttack(p), 1.0f);
                        System.out.println("ICE_QA SHATTER wasFrozen=" + wasFrozen + " deadAfter1Dmg=" + !living.isAlive());
                    }
                }).join();
                grab(c, "d-048-shatter");
            }
            for (int shot : DOMAIN_SHOTS) {
                if (domAge >= shot && capturedDom.add(shot)) {
                    grab(c, String.format(Locale.ROOT, "d-%03d", shot));
                    System.out.printf(Locale.ROOT, "ICE_QA SHOT d-%03d fps=%d quads=%d%n", shot, fps, quads);
                }
            }
            // How much ground the slash tore up: columns ahead in its arc lower than the ground round the start.
            if (domAge == 182) server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                var lvl = p.serverLevel();
                int dug = 0, seen = 0, deepest = 0, base = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(p.getX()) + 2, (int) Math.floor(p.getZ()) + 2);
                for (int r = 6; r <= 60; r += 2) for (int a = -6; a <= 6; a++) {
                    double th = a * 0.2;
                    int x = (int) Math.floor(p.getX() + Math.sin(th) * r), z = (int) Math.floor(p.getZ() - Math.cos(th) * r);
                    int h = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    seen++;
                    if (h < base) { dug++; deepest = Math.max(deepest, base - h); }
                }
                System.out.println("ICE_QA SLASHDIG dug=" + dug + "/" + seen + " deepest=" + deepest + " base=" + base);
            }).join();
            // Test sneak + right-click cancel at domain tick 225 (after the slash)
            if (!cancelledTested && domAge >= 237) {
                cancelledTested = true;
                server.submit(() -> {
                    var p = server.getPlayerList().getPlayer(c.player.getUUID());
                    p.setShiftKeyDown(true);
                    boolean ok = IceDomainManager.click(p, InteractionHand.MAIN_HAND);
                    p.setShiftKeyDown(false);
                    System.out.println("ICE_QA CANCEL ok=" + ok);
                }).join();
            }
            if (domAge == 0 || domAge == 236 || domAge == 404) {
                long f = net.godwand.client.IceDomainRenderer.profFrames, st = net.godwand.skill.IceDomainManager.profTicks;
                double fr = Math.max(1, f - profF), tk = Math.max(1, st - profT);
                System.out.printf(Locale.ROOT, "ICE_QA PROF d=%d frames=%d all=%.2fms sheet=%.2fms scene=%.2fms draw=%.2fms | server=%.2fms/tick%n", domAge, f - profF,
                        (net.godwand.client.IceDomainRenderer.profAll - profA) / fr / 1e6, (net.godwand.client.IceDomainRenderer.profSheet - profS) / fr / 1e6,
                        (net.godwand.client.IceDomainRenderer.profScene - profC) / fr / 1e6, (net.godwand.client.IceDomainRenderer.profDraw - profD) / fr / 1e6,
                        (net.godwand.skill.IceDomainManager.profTick - profM) / tk / 1e6);
                profF = f; profT = st; profA = net.godwand.client.IceDomainRenderer.profAll; profS = net.godwand.client.IceDomainRenderer.profSheet;
                profC = net.godwand.client.IceDomainRenderer.profScene; profD = net.godwand.client.IceDomainRenderer.profDraw; profM = net.godwand.skill.IceDomainManager.profTick;
            }
            if (domAge >= 200 && domAge % 5 == 0) System.out.printf(Locale.ROOT, "ICE_QA FPS d=%d fps=%d quads=%d%n", domAge, fps, quads);
            if (domAge == 405) server.submit(() -> {
                var sl = server.overworld();
                int R = (int) net.godwand.config.GodWandConfig.SERVER.iceDomainRadiusBlocks, left = 0, cols = 0;
                for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
                    int x = OX + dx, z = OZ + dz;
                    if (sl.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                    cols++;
                    int top = sl.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    for (int y = top - 4; y <= top; y++) {
                        var s = sl.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                        if (s.is(net.minecraft.world.level.block.Blocks.SNOW) || s.is(net.minecraft.world.level.block.Blocks.ICE)) { if (left++ < 6) System.out.println("ICE_QA THAWLEFT " + s + " d=" + (int) Math.hypot(dx, dz) + " y=" + y + " top=" + top); }
                    }
                }
                System.out.println("ICE_QA THAW left=" + left + " cols=" + cols);
            }).join();
            if (domAge >= 480) {
                finish(c);
            }
        }
    }

    private void finish(Minecraft c) {
        System.out.printf(Locale.ROOT, "ICE_QA SUMMARY cutFpsAvg=%.1f cutFpsMin=%d domFpsAvg=%.1f domFpsMin=%d quadsAvg=%.0f quadsMax=%d run=%s%n",
                cutFpsN == 0 ? 0 : cutFpsSum / (double) cutFpsN, cutFpsMin == Integer.MAX_VALUE ? 0 : cutFpsMin,
                domFpsN == 0 ? 0 : domFpsSum / (double) domFpsN, domFpsMin == Integer.MAX_VALUE ? 0 : domFpsMin,
                quadN == 0 ? 0 : quadSum / (double) quadN, quadMax, run);
        System.out.println("ICE_QA DONE");
        c.stop();
    }
}
