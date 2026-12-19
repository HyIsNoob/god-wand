package net.godwand.skill;

import net.godwand.item.GodWandItem;
import net.godwand.network.BlueRedPayload;
import net.godwand.skill.BlueRedRules.BlueState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BlueRedManagerTest {
    @BeforeAll static void bootstrap() { net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap(); }

    final List<BlueRedPayload> sent = new ArrayList<>();
    final List<Entity> nearby = new ArrayList<>();
    final List<Entity> hurt = new ArrayList<>();
    final Map<Entity, float[]> health = new HashMap<>();
    boolean pvp = true;
    ServerLevel world;
    MockedStatic<GodWandItem> modes;
    MockedStatic<SkillCooldowns> cooldowns;

    net.godwand.config.GodWandConfig.Server previousConfig;

    @BeforeEach void setUp() {
        previousConfig = net.godwand.config.GodWandConfig.SERVER;
        net.godwand.config.GodWandConfig.SERVER = new net.godwand.config.GodWandConfig.Server();
        net.godwand.config.GodWandConfig.SERVER.blueTerrainDamage = false; // terrain is BlueEaterTest's job
        // No Purple crater unless a test asks: the mocked world records every call, and a radius-48 one runs the suite out of memory.
        net.godwand.config.GodWandConfig.SERVER.purpleTerrainDamage = false;
        BlueRedManager.clearAll();
        BlueRedManager.sender = (level, pos, payload) -> sent.add((BlueRedPayload) payload);
        BlueRedManager.finder = (level, box) -> new ArrayList<>(nearby);
        BlueRedManager.hurter = (target, caster, amount) -> {
            hurt.add(target);
            if (target instanceof ServerPlayer && !pvp) return false;
            float[] h = health.get(target);
            if (h != null) h[0] = Math.max(0, h[0] - amount * 10);
            return true;
        };
        world = level();
        net.godwand.config.GodWandConfig.SERVER.redTerrainDamage = false;
        modes = mockStatic(GodWandItem.class);
        modes.when(() -> GodWandItem.getSkillMode(any())).thenReturn(GodWandItem.MODE_BLUE_RED);
        cooldowns = mockStatic(SkillCooldowns.class);
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(true);
    }
    @AfterEach void tearDown() { modes.close(); cooldowns.close(); BlueRedManager.clearAll(); net.godwand.config.GodWandConfig.SERVER = previousConfig; }

    final Set<Long> unloaded = new HashSet<>();
    net.minecraft.world.level.chunk.LevelChunk lastChunk;
    ServerLevel level() {
        var w = mock(ServerLevel.class);
        when(w.dimension()).thenReturn(Level.OVERWORLD);
        var chunks = mock(net.minecraft.server.level.ServerChunkCache.class);
        when(w.getChunkSource()).thenReturn(chunks);
        var chunk = mock(net.minecraft.world.level.chunk.LevelChunk.class);
        lastChunk = chunk;
        when(chunks.getChunkNow(anyInt(), anyInt())).thenAnswer(i -> unloaded.contains(net.minecraft.world.level.ChunkPos.asLong((int) i.getArgument(0), (int) i.getArgument(1))) ? null : chunk);
        return w;
    }
    ServerPlayer player() { return player(7, world, new Vec3(0, 65, 0), new Vec3(0, 0, 1)); }
    ServerPlayer player(int id, ServerLevel in, Vec3 eye, Vec3 look) {
        var p = mock(ServerPlayer.class);
        var wand = mock(ItemStack.class);
        when(wand.getItem()).thenReturn(mock(GodWandItem.class));
        when(p.getUUID()).thenReturn(UUID.randomUUID());
        when(p.getId()).thenReturn(id);
        when(p.serverLevel()).thenReturn(in);
        when(p.level()).thenReturn(in);
        when(p.isAlive()).thenReturn(true);
        when(p.getMainHandItem()).thenReturn(wand);
        when(p.getEyePosition()).thenReturn(eye);
        when(p.getLookAngle()).thenReturn(look);
        when(p.position()).thenReturn(eye.subtract(0, 1, 0));
        when(p.getDeltaMovement()).thenReturn(Vec3.ZERO);
        return p;
    }
    /** A 20-health mob standing in Blue's core (Blue sits at 0,65,8). */
    LivingEntity zombie() { return zombie(new Vec3(0, 64.5, 8)); }
    LivingEntity zombie(Vec3 at) {
        var z = mock(LivingEntity.class);
        float[] h = {20};
        health.put(z, h);
        when(z.getHealth()).thenAnswer(i -> h[0]);
        when(z.isAlive()).thenAnswer(i -> h[0] > 0);
        when(z.position()).thenReturn(at);
        when(z.getBbWidth()).thenReturn(0.6f);
        when(z.getBbHeight()).thenReturn(1.9f);
        when(z.getDeltaMovement()).thenReturn(Vec3.ZERO);
        when(z.getUUID()).thenReturn(UUID.randomUUID());
        nearby.add(z);
        return z;
    }
    void ticks(int n) { for (int i = 0; i < n; i++) BlueRedManager.tick(world); }
    /** Ticks until a fresh Blue's first core hit: the first core period at or past the input grace. */
    static int firstCore() { int p = BlueRedRules.CORE_PERIOD; return (BlueRedRules.INPUT_GRACE + p - 1) / p * p; }
    BlueRedPayload last() { return sent.get(sent.size() - 1); }
    BlueRedManager.Blue only() { var b = BlueRedManager.blues(world); assertEquals(1, b.size()); return b.get(0); }

    @Test void createsOnPressWhenReady() {
        BlueRedManager.input(player(), true);
        assertEquals(BlueState.CHARGING, only().state);
        assertEquals(BlueRedPayload.BLUE, last().kind());
    }

    @Test void refusedOnCooldownOrWrongMode() {
        var p = player();
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(false);
        BlueRedManager.input(p, true);
        assertTrue(BlueRedManager.blues(world).isEmpty());
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(true);
        modes.when(() -> GodWandItem.getSkillMode(any())).thenReturn(GodWandItem.MODE_FUGA);
        BlueRedManager.input(p, true);
        assertTrue(BlueRedManager.blues(world).isEmpty());
    }

    /** Owner, 2026-11-18: a held Blue follows the aim with inertia: it lags behind a turn, then settles on the aim point. */
    @Test void heldBlueFollowsAimWithInertia() {
        var p = player();
        BlueRedManager.input(p, true);
        when(p.getLookAngle()).thenReturn(new Vec3(1, 0, 0));
        ticks(1);
        Vec3 aim = new Vec3(8, 65, 0);
        double first = only().pos.distanceTo(aim);
        assertTrue(first > 1, "it does not snap to a new aim at once: " + first);
        ticks(40);
        assertTrue(only().pos.distanceTo(aim) < .05, "it settles on the aim: " + only().pos);
    }

    @Test void unreadyReleaseVanishesAndStartsCooldown() {
        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.input(p, false);
        assertTrue(BlueRedManager.blues(world).isEmpty());
        assertEquals(BlueRedPayload.BLUE_GONE, last().kind());
        cooldowns.verify(() -> SkillCooldowns.start(p, GodWandItem.MODE_BLUE_RED, 60));
    }

    @Test void chargingVanishesAfter8s() {
        BlueRedManager.input(player(), true);
        ticks(159);
        assertEquals(1, BlueRedManager.blues(world).size());
        ticks(1);
        assertTrue(BlueRedManager.blues(world).isEmpty());
    }

    @Test void thresholdFromThreeZombies() {
        zombie(); zombie();
        BlueRedManager.input(player(), true);
        ticks(BlueRedRules.CORE_PERIOD * 4);
        assertEquals(BlueState.CHARGING, only().state, "two zombies (40) are not enough");
        zombie();
        ticks(BlueRedRules.CORE_PERIOD * 2);
        assertEquals(BlueState.READY, only().state);
        assertEquals(60, only().credited, 1e-6);
        assertTrue(sent.stream().anyMatch(s -> s.kind() == BlueRedPayload.BLUE && s.state() == BlueState.READY.ordinal()));
    }

    @Test void readyAfterThreeKillsHoweverWeak() {
        // Owner, 2026-11-19: three kills make it ready even when the damage dealt is tiny (three one-heart chickens).
        for (int i = 0; i < 3; i++) health.get(zombie())[0] = .1f;
        BlueRedManager.input(player(), true);
        ticks(BlueRedRules.CORE_PERIOD * 2);
        assertTrue(only().credited < 1, "barely any damage: " + only().credited);
        assertEquals(3, only().kills);
        assertEquals(BlueState.READY, only().state);
    }

    @Test void readyReleaseAnchorsFor300Ticks() {
        zombie(); zombie(); zombie();
        var p = player();
        BlueRedManager.input(p, true);
        ticks(firstCore());
        BlueRedManager.input(p, false);
        assertEquals(BlueState.ANCHORED, only().state);
        Vec3 at = only().pos;
        when(p.getLookAngle()).thenReturn(new Vec3(1, 0, 0));
        ticks(net.godwand.config.GodWandConfig.SERVER.blueAnchorTicks - 1);
        assertEquals(at, only().pos, "an anchored Blue stays where it was released");
        ticks(1);
        assertTrue(BlueRedManager.blues(world).isEmpty());
    }

    @Test void noBlueWhileAnchoredExists() {
        zombie(); zombie(); zombie();
        var p = player();
        BlueRedManager.input(p, true);
        ticks(firstCore());
        BlueRedManager.input(p, false);
        var anchored = only();
        BlueRedManager.input(p, true);
        assertSame(anchored, only());
        assertEquals(BlueState.ANCHORED, anchored.state);
    }

    @Test void pvpOffPlayerNotCounted() {
        pvp = false;
        var victim = player();
        when(victim.position()).thenReturn(new Vec3(0, 64.5, 8));
        when(victim.getBbWidth()).thenReturn(0.6f);
        when(victim.getBbHeight()).thenReturn(1.8f);
        when(victim.getHealth()).thenReturn(20f);
        nearby.add(victim);
        BlueRedManager.input(player(), true);
        ticks(BlueRedRules.CORE_PERIOD * 3);
        assertEquals(0, only().credited, 1e-6);
        assertEquals(BlueState.CHARGING, only().state);
    }

    @Test void ownerLeaveRemovesBlue() {
        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.onLeave(p);
        assertTrue(BlueRedManager.blues(world).isEmpty());
        assertDoesNotThrow(() -> ticks(5));
    }

    @Test void ownerNeverHurt() {
        var p = player();
        when(p.getEyePosition()).thenReturn(new Vec3(0, 65, 0));
        when(p.position()).thenReturn(new Vec3(0, 64.5, 8));
        when(p.getBbWidth()).thenReturn(0.6f);
        when(p.getBbHeight()).thenReturn(1.8f);
        nearby.add(p);
        BlueRedManager.input(p, true);
        ticks(BlueRedRules.CORE_PERIOD * 2);
        assertFalse(hurt.contains(p));
        verify(p, never()).setDeltaMovement(any(Vec3.class));
    }

    @Test void heldBlueReleasedWhenOwnerSwitchesAway() {
        var p = player();
        BlueRedManager.input(p, true);
        modes.when(() -> GodWandItem.getSkillMode(any())).thenReturn(GodWandItem.MODE_FUGA);
        ticks(1);
        assertTrue(BlueRedManager.blues(world).isEmpty());
    }

    // ---- Red ----
    long count(int kind) { return sent.stream().filter(x -> x.kind() == kind).count(); }
    /** Player B's Blue at (0,65,22) facing back towards A, on Red's path from A at the origin looking +z. */
    ServerPlayer blueOwner(boolean ready) {
        var b = player(9, world, new Vec3(0, 65, 30), new Vec3(0, 0, -1));
        if (ready) { zombie(new Vec3(0, 64.5, 22)); zombie(new Vec3(0, 64.5, 22)); zombie(new Vec3(0, 64.5, 22)); }
        BlueRedManager.input(b, true);
        if (ready) { ticks(firstCore()); assertEquals(BlueState.READY, only().state); nearby.clear(); }
        return b;
    }
    void fire(ServerPlayer p) {
        assertTrue(BlueRedManager.beginRed(p));
        BlueRedManager.chargeTick(p, net.godwand.config.GodWandConfig.SERVER.redChargeTicks);
        BlueRedManager.releaseRed(p);
    }
    int firedPower() { return sent.stream().filter(s -> s.kind() == BlueRedPayload.RED_FIRE).reduce((a, b) -> b).orElseThrow().state(); }

    @Test void heldAsLongAsYouLikeThenFiredOnRelease() {
        // Owner, 2026-11-19: no auto-fire; letting go fires with the power built, full from redChargeTicks on.
        var p = player();
        assertTrue(BlueRedManager.beginRed(p));
        assertEquals(1, count(BlueRedPayload.RED_CHARGE));
        BlueRedManager.chargeTick(p, 50);
        BlueRedManager.chargeTick(p, 400);
        assertEquals(0, count(BlueRedPayload.RED_FIRE), "never fires by itself");
        BlueRedManager.releaseRed(p);
        assertEquals(1, count(BlueRedPayload.RED_FIRE));
        assertEquals(100, firedPower());
        cooldowns.verify(() -> SkillCooldowns.start(p, net.godwand.skill.SkillCooldownState.RED_SLOT, 80));
        BlueRedManager.releaseRed(p);
        assertEquals(0, count(BlueRedPayload.RED_CANCEL), "letting go after the shot changes nothing");
    }

    @Test void anEarlyShotIsWeaker() {
        var p = player();
        BlueRedManager.beginRed(p);
        BlueRedManager.chargeTick(p, 10);
        BlueRedManager.releaseRed(p);
        assertEquals(36, firedPower(), "a fifth at once, rising to full over the charge");
    }

    @Test void tapOrSneakCallsItOffWithoutCooldown() {
        var p = player();
        BlueRedManager.beginRed(p);
        BlueRedManager.chargeTick(p, 3);
        BlueRedManager.releaseRed(p);
        assertEquals(1, count(BlueRedPayload.RED_CANCEL), "a tap is not a shot");
        BlueRedManager.beginRed(p);
        when(p.isShiftKeyDown()).thenReturn(true);
        BlueRedManager.chargeTick(p, 30);
        assertEquals(2, count(BlueRedPayload.RED_CANCEL), "sneaking calls it off");
        BlueRedManager.releaseRed(p);
        assertEquals(0, count(BlueRedPayload.RED_FIRE));
        cooldowns.verify(() -> SkillCooldowns.start(eq(p), eq(net.godwand.skill.SkillCooldownState.RED_SLOT), anyInt()), never());
    }

    @Test void holdingBothButtonsGathersThePurpleShot() {
        var p = player();
        BlueRedManager.input(p, true);
        assertTrue(BlueRedManager.beginRed(p), "owner, 2026-11-20: right click while holding Blue starts the Purple shot");
        assertEquals(1, count(BlueRedPayload.SHOT_START));
        assertTrue(BlueRedManager.blues(world).isEmpty(), "its Blue is taken into it");
        assertEquals(0, count(BlueRedPayload.RED_CHARGE));
    }

    @Test void thePurpleShotFiresWhenLetGoOnceFormedAndFliesToItsRange() {
        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.beginRed(p);
        ticks(BlueRedRules.SHOT_FORM);
        BlueRedManager.releaseRed(p);
        assertEquals(1, count(BlueRedPayload.SHOT_FIRE));
        ticks((int) Math.ceil(BlueRedRules.SHOT_RANGE / BlueRedRules.SHOT_SPEED) + 2);
        assertEquals(1, count(BlueRedPayload.SHOT_END));
        assertEquals(0, sent.stream().filter(x -> x.kind() == BlueRedPayload.SHOT_END).findFirst().orElseThrow().state(), "it ran out its range");
    }

    @Test void thePurpleShotLetGoTooSoonIsCalledOff() {
        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.beginRed(p);
        ticks(10);
        BlueRedManager.input(p, false);
        assertEquals(0, count(BlueRedPayload.SHOT_FIRE));
        assertEquals(1, sent.stream().filter(x -> x.kind() == BlueRedPayload.SHOT_END).findFirst().orElseThrow().state(), "called off");
    }

    @Test void thePurpleShotEarlyReleaseAfterMergeFiresScaledShot() {
        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.beginRed(p);
        int hold = BlueRedRules.SHOT_MERGE + 8;
        ticks(hold);
        BlueRedManager.releaseRed(p);
        assertEquals(1, count(BlueRedPayload.SHOT_FIRE));
        var fire = sent.stream().filter(x -> x.kind() == BlueRedPayload.SHOT_FIRE).findFirst().orElseThrow();
        assertTrue(fire.state() > 40 && fire.state() < 100, "scaled early fire state: " + fire.state());
        double expectedRange = BlueRedRules.shotRange(BlueRedRules.shotPower(hold));
        ticks((int) Math.ceil(expectedRange / BlueRedRules.SHOT_SPEED) + 2);
        assertEquals(1, count(BlueRedPayload.SHOT_END));
        assertEquals(0, sent.stream().filter(x -> x.kind() == BlueRedPayload.SHOT_END).findFirst().orElseThrow().state());
    }

    @Test void hollowPurpleZeroCooldownDoesNotForceDelay() {
        var cfg = net.godwand.config.GodWandConfig.SERVER;
        int prevCooldown = cfg.purpleCooldownTicks;
        try {
            cfg.purpleCooldownTicks = 0;
            var p = player();
            BlueRedManager.input(p, true);
            BlueRedManager.beginRed(p);
            ticks(BlueRedRules.SHOT_MERGE + 2);
            BlueRedManager.releaseRed(p);
            assertEquals(1, count(BlueRedPayload.SHOT_FIRE));
            cooldowns.verify(() -> SkillCooldowns.start(p, GodWandItem.MODE_BLUE_RED, 0));
            cooldowns.verify(() -> SkillCooldowns.start(p, SkillCooldownState.RED_SLOT, 0));
        } finally {
            cfg.purpleCooldownTicks = prevCooldown;
        }
    }

    @Test void purpleShotRespectsTerrainGuards() {
        var cfg = net.godwand.config.GodWandConfig.SERVER;
        when(lastChunk.getBlockState(any(net.minecraft.core.BlockPos.class))).thenReturn(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        int[] writes = {0};
        when(world.setBlock(any(net.minecraft.core.BlockPos.class), any(net.minecraft.world.level.block.state.BlockState.class), anyInt()))
                .thenAnswer(i -> { writes[0]++; return true; });
        when(world.getMinBuildHeight()).thenReturn(-64);
        when(world.getMaxBuildHeight()).thenReturn(320);
        try (var displacement = mockStatic(net.godwand.spatial.SpatialDisplacementManager.class)) {
            displacement.when(() -> net.godwand.spatial.SpatialDisplacementManager.canDisplace(any(), any(), any())).thenReturn(true);

            cfg.terrainDamage = true;
            cfg.purpleTerrainDamage = false;
            var p1 = player();
            BlueRedManager.input(p1, true);
            BlueRedManager.beginRed(p1);
            ticks(BlueRedRules.SHOT_MERGE + 2);
            BlueRedManager.releaseRed(p1);
            ticks(3);
            assertEquals(0, writes[0], "zero writes when purpleTerrainDamage=false");

            cfg.terrainDamage = false;
            cfg.purpleTerrainDamage = true;
            var p2 = player();
            BlueRedManager.input(p2, true);
            BlueRedManager.beginRed(p2);
            ticks(BlueRedRules.SHOT_MERGE + 2);
            BlueRedManager.releaseRed(p2);
            ticks(3);
            assertEquals(0, writes[0], "zero writes when terrainDamage=false");

            cfg.terrainDamage = true;
            cfg.purpleTerrainDamage = true;
            var p3 = player();
            BlueRedManager.input(p3, true);
            BlueRedManager.beginRed(p3);
            ticks(BlueRedRules.SHOT_MERGE + 2);
            BlueRedManager.releaseRed(p3);
            ticks(3);
            assertTrue(writes[0] > 0, "carves tunnel when both terrainDamage and purpleTerrainDamage are true");
        } finally {
            cfg.terrainDamage = true;
            cfg.purpleTerrainDamage = false;
        }
    }

    @Test void purpleShotHurtsEndCrystal() {
        var crystal = mock(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class);
        when(crystal.isAlive()).thenReturn(true);
        when(crystal.position()).thenReturn(new Vec3(0, 64.5, 8));
        when(crystal.getBbWidth()).thenReturn(2.0f);
        when(crystal.getBbHeight()).thenReturn(2.0f);
        when(crystal.getDeltaMovement()).thenReturn(Vec3.ZERO);
        when(crystal.getUUID()).thenReturn(UUID.randomUUID());
        nearby.add(crystal);

        var p = player();
        BlueRedManager.input(p, true);
        BlueRedManager.beginRed(p);
        ticks(BlueRedRules.SHOT_MERGE);
        BlueRedManager.releaseRed(p);
        ticks(5);
        assertTrue(hurt.contains(crystal), "Hollow Purple shot must hurt EndCrystal entities");
    }

    @Test void purpleCutsceneReleaseUnlocksMovementButKeepsInvulnerability() {
        var pair = purple();
        assertTrue(BlueRedManager.movementLocked(pair[0]));
        assertTrue(BlueRedManager.invulnerable(pair[0]));
        assertTrue(BlueRedManager.releaseCutscene(pair[0]));
        assertFalse(BlueRedManager.movementLocked(pair[0]), "movement unlocks immediately on cutscene release");
        assertTrue(BlueRedManager.invulnerable(pair[0]), "invulnerability remains active during blast");
        assertTrue(BlueRedManager.movementLocked(pair[1]), "other participant remains locked until they release");
    }

    @Test void redFirstThenBlueAlsoGathersTheShot() {
        var p = player();
        assertTrue(BlueRedManager.beginRed(p));
        BlueRedManager.input(p, true);
        assertEquals(1, count(BlueRedPayload.SHOT_START));
    }

    @Test void hitsEachEntityOnce() {
        var z = zombie(new Vec3(0, 64.5, 10));
        fire(player());
        ticks(12);
        assertEquals(1, hurt.stream().filter(e -> e == z).count());
    }

    @Test void shooterNeverHurt() {
        var p = player();
        nearby.add(p);
        fire(p);
        ticks(40);
        assertFalse(hurt.contains(p));
    }

    @Test void reachesItsRangeAndEnds() {
        fire(player());
        ticks(40);
        assertEquals(1, count(BlueRedPayload.RED_END));
        var end = sent.stream().filter(x -> x.kind() == BlueRedPayload.RED_END).findFirst().orElseThrow();
        assertEquals(101.5, end.z(), 1e-6, "ends exactly at its 100-block range");
    }

    @Test void unreadyBlueMakesASmallPurple() {
        blueOwner(false);
        fire(player());
        ticks(8);
        assertEquals(1, count(BlueRedPayload.PURPLE_SMALL), "owner, 2026-11-20: a small Purple, no cutscene");
        assertEquals(0, count(BlueRedPayload.PURPLE), "never the full Purple");
        assertTrue(BlueRedManager.blues(world).isEmpty());
        var small = sent.stream().filter(x -> x.kind() == BlueRedPayload.PURPLE_SMALL).findFirst().orElseThrow();
        assertEquals(40, small.state(), "an untouched Blue makes the weakest one");
        ticks(40);
        assertEquals(0, count(BlueRedPayload.RED_END), "Red ends in it");
    }

    @Test void anEarlyRedIntoAReadyBlueMakesTheSmallPurple() {
        blueOwner(true);
        var a = player();
        assertTrue(BlueRedManager.beginRed(a));
        BlueRedManager.chargeTick(a, net.godwand.config.GodWandConfig.SERVER.redChargeTicks / 2);
        BlueRedManager.releaseRed(a);
        ticks(8);
        assertEquals(0, count(BlueRedPayload.PURPLE), "owner, 2026-11-20: the cutscene Purple needs a fully charged Red");
        assertEquals(1, count(BlueRedPayload.PURPLE_SMALL));
    }

    /** Owner, 2026-11-20 (keep it): fire Red and call Blue at once; Red runs into the fresh Blue and makes the small Purple straight away. */
    @Test void redThenBlueAtOnceMakesTheSmallPurple() {
        var p = player();
        fire(p);
        BlueRedManager.input(p, true);
        ticks(8);
        assertEquals(1, count(BlueRedPayload.PURPLE_SMALL));
        assertEquals(0, count(BlueRedPayload.PURPLE));
    }

    @Test void smallPurpleGrowsWithTheBluesCharge() {
        assertEquals(.4, BlueRedRules.smallPower(0, 50, 0, 3), 1e-9);
        assertEquals(.6, BlueRedRules.smallPower(25, 50, 0, 3), 1e-9);
        assertEquals(.8, BlueRedRules.smallPower(0, 50, 5, 3), 1e-9, "capped below a ready Blue's full Purple");
    }

    @Test void readyBlueStartsPurple() {
        var b = blueOwner(true);
        var a = player();
        fire(a);
        ticks(8);
        assertEquals(1, count(BlueRedPayload.PURPLE));
        var purple = sent.stream().filter(x -> x.kind() == BlueRedPayload.PURPLE).findFirst().orElseThrow();
        assertEquals(9, purple.ownerId());
        assertEquals(7, purple.otherId());
        assertEquals(22, purple.z(), 1e-6);
        assertEquals(65 + BlueRedRules.PURPLE_LIFT, purple.y(), 1e-6, "Purple bursts in the sky above the Blue");
        assertTrue(BlueRedManager.blues(world).isEmpty());
        ticks(40);
        assertEquals(0, count(BlueRedPayload.RED_END), "Red ends in Purple");
    }

    @Test void otherDimensionBlueIgnored() {
        var nether = level();
        var b = player(9, nether, new Vec3(0, 65, 30), new Vec3(0, 0, -1));
        BlueRedManager.input(b, true);
        fire(player());
        ticks(40);
        BlueRedManager.tick(nether);
        assertEquals(0, count(BlueRedPayload.BLUE_SHATTER));
        assertEquals(1, BlueRedManager.blues(nether).size());
    }

    @Test void stopsAtUnloadedChunk() {
        for (int x = -2; x <= 2; x++) for (int z = 1; z <= 8; z++) unloaded.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        blueOwner(true); // at z=22, inside the unloaded chunks
        fire(player());
        ticks(40);
        assertEquals(0, count(BlueRedPayload.PURPLE));
        var end = sent.stream().filter(x -> x.kind() == BlueRedPayload.RED_END).findFirst().orElseThrow();
        assertTrue(end.z() < 16, "stops at the edge of loaded terrain, z=" + end.z());
    }

    // ---- Purple ----
    /** B's ready Blue at z=22, A fires into it: Purple at (0,65,22) with B as owner and A as shooter. */
    ServerPlayer[] purple() {
        var b = blueOwner(true);
        var a = player();
        fire(a);
        ticks(8);
        assertEquals(1, count(BlueRedPayload.PURPLE));
        return new ServerPlayer[]{a, b};
    }

    void untilPurpleAge(int age) {
        while (BlueRedManager.purples(world).get(0).age() < age) ticks(1);
        assertEquals(age, BlueRedManager.purples(world).get(0).age());
    }

    @Test void damageAtDetonationSparesParticipants() {
        var pair = purple();
        var z = zombie(new Vec3(4, 64.5, 22));
        nearby.add(pair[0]); nearby.add(pair[1]);
        hurt.clear();
        untilPurpleAge(BlueRedRules.PURPLE_DETONATE - 1);
        assertFalse(hurt.contains(z), "nothing is hurt before the detonation");
        ticks(1);
        assertTrue(hurt.contains(z));
        assertFalse(hurt.contains(pair[0]));
        assertFalse(hurt.contains(pair[1]));
    }

    @Test void bothParticipantsLocked1200() {
        var pair = purple();
        int slot = net.godwand.skill.SkillCooldownState.RED_SLOT;
        for (var p : pair) {
            cooldowns.verify(() -> SkillCooldowns.start(p, GodWandItem.MODE_BLUE_RED, 1200));
            cooldowns.verify(() -> SkillCooldowns.start(p, slot, 1200));
        }
    }

    @Test void soloPurpleLocksOnce() {
        zombie(); zombie(); zombie();
        var a = player();
        BlueRedManager.input(a, true);
        ticks(firstCore());
        BlueRedManager.input(a, false);
        nearby.clear();
        fire(a);
        ticks(4);
        assertEquals(1, count(BlueRedPayload.PURPLE));
        var purple = sent.stream().filter(x -> x.kind() == BlueRedPayload.PURPLE).findFirst().orElseThrow();
        assertEquals(purple.ownerId(), purple.otherId());
        cooldowns.verify(() -> SkillCooldowns.start(a, GodWandItem.MODE_BLUE_RED, 1200), times(1));
    }

    @Test void bystanderGetsPayloadButIsNotParticipant() {
        var pair = purple();
        var bystander = player(11, world, new Vec3(30, 65, 22), new Vec3(-1, 0, 0));
        assertTrue(BlueRedManager.invulnerable(pair[0]));
        assertTrue(BlueRedManager.movementLocked(pair[1]));
        assertFalse(BlueRedManager.invulnerable(bystander));
        assertFalse(BlueRedManager.movementLocked(bystander));
        ticks(BlueRedRules.PURPLE_CINEMATIC);
        assertFalse(BlueRedManager.invulnerable(pair[0]), "free again once the cutscene ends");
    }

    @Test void participantLogoutDoesNotCrash() {
        var pair = purple();
        BlueRedManager.onLeave(pair[1]);
        assertDoesNotThrow(() -> ticks(BlueRedRules.PURPLE_TERRAIN_END + 5));
        assertTrue(BlueRedManager.purples(world).isEmpty());
    }

    @Test void terrainOnlyBetweenDetonationAndEnd() {
        var pair = purple();
        net.godwand.config.GodWandConfig.SERVER.purpleTerrainDamage = true;
        net.godwand.config.GodWandConfig.SERVER.purpleRadius = 8;
        when(lastChunk.getBlockState(any(net.minecraft.core.BlockPos.class))).thenReturn(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        int[] writes = {0};
        when(world.setBlock(any(net.minecraft.core.BlockPos.class), any(net.minecraft.world.level.block.state.BlockState.class), anyInt())).thenAnswer(i -> { writes[0]++; return true; });
        when(world.getMinBuildHeight()).thenReturn(-64);
        when(world.getMaxBuildHeight()).thenReturn(320);
        try (var displacement = mockStatic(net.godwand.spatial.SpatialDisplacementManager.class)) {
            displacement.when(() -> net.godwand.spatial.SpatialDisplacementManager.canDisplace(any(), any(), any())).thenReturn(true);
            untilPurpleAge(BlueRedRules.PURPLE_MERGE);
            assertEquals(0, writes[0], "the ground holds through the convergence");
            // Owner, 2026-11-18: from MERGE on, Purple's lightning strikes blow pits in the ground before the detonation.
            untilPurpleAge(BlueRedRules.strikeTick(0) + 1);
            assertTrue(writes[0] > 0, "a lightning strike blows out a pit");
            ticks(10);
            assertTrue(writes[0] > 0);
            ticks(BlueRedRules.PURPLE_TERRAIN_END);
            int done = writes[0];
            ticks(10);
            assertEquals(done, writes[0], "no catch-up after the window");
        }
    }

    @Test void shotEndDeliveredDirectlyToOwnerWhenFarOrOtherDimension() {
        net.godwand.test.TestNetworkHelper.clear();
        try {
            // Case 1: owner nearby in same level -> broadcast only (no duplicate direct send).
            var near = player(10, world, new Vec3(0, 65, 0), new Vec3(0, 0, 1));
            near.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
            assertTrue(BlueRedManager.startShot(near));
            ticks(BlueRedRules.SHOT_MERGE);
            BlueRedManager.releaseShot(near);
            sent.clear(); net.godwand.test.TestNetworkHelper.clear();
            unloaded.add(net.minecraft.world.level.ChunkPos.asLong(0, 0));
            ticks(1);
            assertEquals(1, sent.stream().filter(p -> p.kind() == BlueRedPayload.SHOT_END).count());
            assertTrue(net.godwand.test.TestNetworkHelper.SENT.isEmpty(), "Nearby owner already gets SHOT_END from broadcast");
            unloaded.clear();

            // Case 2: owner far away (> 250 blocks) -> also sent directly to owner.
            var far = player(11, world, new Vec3(0, 65, 0), new Vec3(0, 0, 1));
            far.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
            assertTrue(BlueRedManager.startShot(far));
            ticks(BlueRedRules.SHOT_MERGE);
            BlueRedManager.releaseShot(far);
            when(far.position()).thenReturn(new Vec3(400, 64, 0));
            sent.clear(); net.godwand.test.TestNetworkHelper.clear();
            unloaded.add(net.minecraft.world.level.ChunkPos.asLong(0, 0));
            ticks(1);
            assertEquals(1, sent.stream().filter(p -> p.kind() == BlueRedPayload.SHOT_END).count());
            assertEquals(1, net.godwand.test.TestNetworkHelper.SENT.stream()
                    .filter(s -> s.player() == far && s.payload() instanceof BlueRedPayload p && p.kind() == BlueRedPayload.SHOT_END).count(),
                    "Distant owner must receive SHOT_END directly");
            unloaded.clear();

            // Case 3: owner in another dimension -> also sent directly to owner.
            var moved = player(12, world, new Vec3(0, 65, 0), new Vec3(0, 0, 1));
            var otherWorld = level();
            moved.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
            assertTrue(BlueRedManager.startShot(moved));
            ticks(BlueRedRules.SHOT_MERGE);
            BlueRedManager.releaseShot(moved);
            when(moved.level()).thenReturn(otherWorld);
            sent.clear(); net.godwand.test.TestNetworkHelper.clear();
            unloaded.add(net.minecraft.world.level.ChunkPos.asLong(0, 0));
            ticks(1);
            assertEquals(1, sent.stream().filter(p -> p.kind() == BlueRedPayload.SHOT_END).count());
            assertEquals(1, net.godwand.test.TestNetworkHelper.SENT.stream()
                    .filter(s -> s.player() == moved && s.payload() instanceof BlueRedPayload p && p.kind() == BlueRedPayload.SHOT_END).count(),
                    "Owner in another dimension must receive SHOT_END directly");
        } finally {
            unloaded.clear();
            net.godwand.test.TestNetworkHelper.clear();
        }
    }
}
