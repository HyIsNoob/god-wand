package net.godwand.qa;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.godwand.GodWandMod;
import net.godwand.client.SwordRainRenderer;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.skill.SwordRainManager;
import net.godwand.skill.SwordRainSequence;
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
import net.minecraft.world.level.levelgen.Heightmap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Development-only: one complete Sword Rain cast (click, build, wait, aim, click, rain, 開天, end), captured from the real render target.
 *  Frames: screenshots/sword-RUN/b-NNN (build ticks), w-NNN (wait), c-NNN (ticks after the command), two aftermath views, then e-NNN (the
 *  blades crumbling, from the oblique view). */
public final class SwordRainProbe implements ClientModInitializer {
    private static final int OX = 5000, OZ = 5000;
    private int ticks, stage, since, clickAt, ground, total, solidBefore, lastTick = -1, lastWait = -1, fpsMin = Integer.MAX_VALUE;
    private long fpsSum, fpsN;
    private boolean moved, aimed, clicked2, sawFrame;
    private UUID ravager;
    private final List<UUID> targets = new ArrayList<>();
    private final String run = Long.toString(System.currentTimeMillis());

    public void onInitializeClient() {
        if (!Boolean.getBoolean("godwand.fuga.qa")) throw new IllegalStateException("QA flag required");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private boolean shots(Minecraft c) { return !Files.exists(c.gameDirectory.toPath().getParent().resolve("noshots")); }
    private void grab(Minecraft c, String name) { if (shots(c)) Screenshot.grab(c.gameDirectory, "sword-" + run + "/" + name + ".png", c.getMainRenderTarget(), m -> {}); }

    private int solid(net.minecraft.server.level.ServerLevel level, BlockPos centre) {
        int n = 0;
        for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) for (int y = ground - 16; y < ground; y++)
            if (!level.getBlockState(centre.offset(x, y - centre.getY(), z)).isAir()) n++;
        return n;
    }

    private void hills(net.minecraft.server.level.ServerLevel level) {
        net.minecraft.world.level.block.state.BlockState stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        net.minecraft.world.level.block.state.BlockState log = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState();
        var rnd = new Random(11);
        for (int x = -140; x <= 140; x++) for (int z = -90; z <= 230; z++) {
            double near = Math.min(1, Math.hypot(x, z) / 14);  // the caster's own spot stays level
            double h = near * (9 * Math.sin(x / 15.0) * Math.cos(z / 19.0) + 6 * Math.sin((x + z) / 27.0) + 4 * Math.cos((x - 2 * z) / 11.0) + 9);
            int top = (int) Math.max(0, h);
            for (int y = 0; y < top; y++) level.setBlock(new BlockPos(OX + x, ground + y, OZ + z), y == top - 1 ? grass : stone, 2);
            if (top > 3 && rnd.nextInt(260) == 0) {
                int by = ground + top;
                for (int y = 0; y < 5; y++) level.setBlock(new BlockPos(OX + x, by + y, OZ + z), log, 2);
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 3; y <= 6; y++)
                    if (Math.abs(dx) + Math.abs(dz) + Math.max(0, y - 5) * 2 < 4 && level.getBlockState(new BlockPos(OX + x + dx, by + y, OZ + z + dz)).isAir())
                        level.setBlock(new BlockPos(OX + x + dx, by + y, OZ + z + dz), leaves, 2);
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
        if (stage == 0 && !moved && ticks > 80 && c.screen == null) {
            moved = true; since = ticks;
            server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                p.setGameMode(GameType.CREATIVE);
                p.connection.teleport(OX + .5, 100, OZ + .5, 0, 0);
            }).join();
        }
        if (stage == 0 && moved && ticks - since > 200) {
            c.getWindow().setWindowed(1280, 720);
            c.options.framerateLimit().set(60);
            c.options.renderDistance().set(Files.exists(c.gameDirectory.toPath().getParent().resolve("rd8")) ? 8 : 16);
            c.options.guiScale().set(2); c.options.setCameraType(CameraType.FIRST_PERSON); c.options.broadcastOptions();
            GodWandConfig.CLIENT.swordCutscene = true;
            server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                var level = p.serverLevel();
                p.setGameMode(GameType.CREATIVE);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.setDayTime(6000); level.setWeatherParameters(60000, 0, false, false);
                ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, OX, OZ);
                // build/fuga-qa/hills: rolling hills, ridges and a few trees over the whole field, like a real world (owner, 2026-11-26: swords stopping in mid-air).
                if (Files.exists(c.gameDirectory.toPath().getParent().resolve("hills"))) hills(level);
                var rnd = new Random(7);
                for (int i = 0; i < 30; i++) {
                    // 1 ravager (the target 開天 is aimed at), 25 zombies and 4 skeletons, 12-120 blocks ahead (+Z), spread to the sides.
                    double z = 12 + rnd.nextDouble() * 108, x = (rnd.nextDouble() * 2 - 1) * (8 + z * .7);
                    if (i == 0) { x = 6; z = 40; }
                    x += OX; z += OZ;
                    // build/fuga-qa/boss: a Wither hovering over the target spot instead of the ravager (a boss for the close shot and 開天).
                    boolean boss = i == 0 && Files.exists(c.gameDirectory.toPath().getParent().resolve("boss"));
                    Mob m = (Mob) (boss ? EntityType.WITHER : i == 0 ? EntityType.RAVAGER : i < 26 ? EntityType.ZOMBIE : EntityType.SKELETON).create(level);
                    int gy = level.getHeight(Heightmap.Types.WORLD_SURFACE, (int) Math.floor(x), (int) Math.floor(z));
                    m.setPos(x, gy + (boss ? 6 : 0), z); m.setNoAi(true); m.setPersistenceRequired();
                    level.addFreshEntity(m); targets.add(m.getUUID());
                    if (i == 0) ravager = m.getUUID();
                }
                total = targets.size();
                solidBefore = solid(level, new BlockPos(OX + 6, ground, OZ + 40));
                var wand = new ItemStack(GodWandMod.GOD_WAND_ITEM); GodWandItem.setSkillMode(wand, GodWandItem.MODE_SWORD_RAIN);
                p.getInventory().setItem(0, wand); p.getInventory().selected = 0;
                p.getInventory().setItem(40, ItemStack.EMPTY);
                p.connection.teleport(OX + .5, ground, OZ + .5, 0, 0); p.inventoryMenu.broadcastChanges();
            }).join();
            c.player.getInventory().selected = 0; c.player.connection.send(new ServerboundSetCarriedItemPacket(0));
            try { Files.createDirectories(c.gameDirectory.toPath().resolve("screenshots/sword-" + run)); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            stage = 1; since = ticks;
            System.out.println("SWORD_QA SETUP run=" + run + " ground=" + ground + " targets=" + total + " solidBefore=" + solidBefore);
        }
        if (stage == 1 && ticks - since > 80 && GodWandItem.getSkillMode(c.player.getMainHandItem()) == GodWandItem.MODE_SWORD_RAIN) {
            stage = 2; since = ticks; clickAt = ticks;
            c.player.setYRot(0); c.player.setXRot(0);
            c.gameMode.useItem(c.player, InteractionHand.MAIN_HAND);
            System.out.println("SWORD_QA CLICK1");
        }
        if (stage == 3) { aftermath(c, server); return; }
        if (stage != 2) return;
        int age = ticks - clickAt;
        if (age > 1400) throw new AssertionError("Sword QA timeout");
        var f = SwordRainRenderer.localFrame(0);
        // The cast is over once its end has passed (the giant blades stay on for a minute after, drawn by the same frame).
        if (f != null && f.attackAge() >= net.godwand.skill.SwordRainSequence.FINISH_TO + net.godwand.skill.SwordRainSequence.END_TICKS) f = null;
        if (f != null) sawFrame = true;
        if (f == null) {
            if (sawFrame && clicked2) { stage = 3; since = ticks; System.out.printf(Locale.ROOT, "SWORD_QA FPS avg=%.0f min=%d%n", fpsN == 0 ? 0 : fpsSum / (double) fpsN, fpsMin); }
            return;
        }
        int fps = c.getFps();
        if (ticks % 5 == 0 && fps > 0) { fpsSum += fps; fpsN++; fpsMin = Math.min(fpsMin, fps); }
        if (f.phase() == 0) {
            int t = (int) f.age();
            if (t != lastTick) { lastTick = t; grab(c, String.format(Locale.ROOT, "b-%03d", t)); }
            if (t == 150) server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                if (!SwordRainManager.movementLocked(p) || !SwordRainManager.invulnerable(p)) throw new AssertionError("Sword Rain lock/invulnerability missing");
                System.out.printf(Locale.ROOT, "SWORD_QA HOVER y=%.2f (anchor %d)%n", p.getY(), ground);
            }).join();
        } else if (f.phase() == 1) {
            int w = (int) (f.age() - SwordRainSequence.BUILD_TICKS);
            if (w != lastWait) { lastWait = w; grab(c, String.format(Locale.ROOT, "w-%03d", w)); }
            // Aim the crosshair at the ravager, let the look reach the server, then click 2.
            var r = c.level.getEntities(null, c.player.getBoundingBox().inflate(200)).stream().filter(e -> e.getUUID().equals(ravager)).findFirst();
            if (!aimed && w >= 20 && r.isPresent()) {
                var d = r.get().getBoundingBox().getCenter().subtract(c.player.getEyePosition());
                c.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
                c.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
                aimed = true;
            }
            if (aimed && !clicked2 && w >= 30) { clicked2 = true; c.gameMode.useItem(c.player, InteractionHand.MAIN_HAND); System.out.println("SWORD_QA CLICK2 yaw=" + c.player.getYRot() + " pitch=" + c.player.getXRot()); }
        } else {
            int t = (int) f.attackAge();
            if (t != lastTick) { lastTick = t; grab(c, String.format(Locale.ROOT, "c-%03d", t)); }
            if (t == SwordRainSequence.F1) System.out.printf(Locale.ROOT, "SWORD_QA FINISHER at %.1f %.1f %.1f featured=%d%n", f.finisher().x - OX, f.finisher().y, f.finisher().z - OZ, f.featured());
        }
    }

    private void aftermath(Minecraft c, net.minecraft.server.MinecraftServer server) {
        int t = ticks - since;
        if (t == 5) {
            // Every sword left standing must be in the land: the block just past its point is solid (none hangs in the air on hills).
            try {
                var fld = net.godwand.client.SwordRainRenderer.class.getDeclaredField("PLANTED");
                fld.setAccessible(true);
                int n = 0, air = 0;
                for (Object o : (java.util.Collection<?>) fld.get(null)) {
                    var p = (net.godwand.client.SwordRainRenderer.Planted) o;
                    var in = p.at().add(p.dir().scale(.6));
                    n++;
                    if (c.level.getBlockState(BlockPos.containing(in)).isAir() && c.level.getBlockState(BlockPos.containing(in.add(0, -1, 0))).isAir()) {
                        air++;
                        int gy = c.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(in.x), (int) Math.floor(in.z));
                        if (air <= 25) System.out.println("SWORD_QA FLOAT at=" + p.at() + " from=" + Math.hypot(in.x - OX - 6, in.z - OZ - 40) + " groundNow=" + gy + " tick=" + p.tick());
                    }
                }
                System.out.println("SWORD_QA PLANTED n=" + n + " floating=" + air);
            } catch (ReflectiveOperationException e) { System.out.println("SWORD_QA PLANTED unreadable " + e); }
        }
        if (t == 5) server.submit(() -> {
            var level = server.getPlayerList().getPlayer(c.player.getUUID()).serverLevel();
            int dead = 0;
            for (UUID u : targets) { var e = level.getEntity(u); if (e == null || !e.isAlive()) dead++; }
            var rv = level.getEntity(ravager);
            System.out.println("SWORD_QA RESULT killed=" + dead + "/" + total + " ravagerDead=" + (rv == null || !rv.isAlive())
                    + " blocksRemoved=" + (solidBefore - solid(level, new BlockPos(OX + 6, ground, OZ + 40))));
        }).join();
        if (t == 10 || t == 50) {
            boolean top = t == 10;
            server.submit(() -> {
                var p = server.getPlayerList().getPlayer(c.player.getUUID());
                p.setGameMode(GameType.SPECTATOR);
                p.connection.teleport(OX + (top ? 6 : -50), ground + (top ? 90 : 40), OZ + (top ? 40 : 0), top ? 0 : -50, top ? 90 : 30);
            }).join();
        }
        if (t == 40) grab(c, "aftermath-top");
        if (t == 80) grab(c, "aftermath-oblique");
        // The blades standing, then going: every other tick from the oblique view while they burn down and break up.
        if (t >= 140 && t <= 380 && t % 2 == 0) grab(c, String.format(Locale.ROOT, "e-%03d", t));
        if (t > 385) { System.out.println("SWORD_QA DONE"); c.stop(); }
    }
}
