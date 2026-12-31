package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.entity.DominionBlockProjectileEntity;
import net.godwand.item.GodWandItem;
import net.godwand.network.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Block Dominion on conjured blocks: every move, and leaving glide and boost. */
class DominionSpellMoveTest extends SpellMoveFixture {
    private static final int SLOT = GodWandItem.MODE_BLOCK_DOMINION;
    private final Vec3[] at = {Vec3.ZERO}, motion = {Vec3.ZERO}, look = {new Vec3(0, 0, 1)};
    private MockedStatic<SpatialPathWalker> path;
    private MockedStatic<SpellDamage> damage;
    private MockedConstruction<DominionBlockProjectileEntity> shots;
    private boolean terrain;

    @BeforeEach void dominion() {
        terrain = GodWandConfig.SERVER.terrainDamage;
        GodWandConfig.SERVER.terrainDamage = false;
        selected(SLOT);
        path = mockStatic(SpatialPathWalker.class);
        path.when(() -> SpatialPathWalker.hasGodWand(any())).thenReturn(true);
        damage = mockStatic(SpellDamage.class);
        damage.when(() -> SpellDamage.affects(any(), any())).thenReturn(true);
        shots = mockConstruction(DominionBlockProjectileEntity.class);
        when(world.isInWorldBounds(any())).thenReturn(true);
        when(world.hasChunkAt(any(BlockPos.class))).thenReturn(true);
        when(world.getBlockState(any())).thenReturn(Blocks.STONE.defaultBlockState());
        when(world.damageSources()).thenReturn(mock(DamageSources.class));
        when(player.position()).thenAnswer(i -> at[0]);
        when(player.getY()).thenAnswer(i -> at[0].y);
        when(player.getViewVector(anyFloat())).thenAnswer(i -> look[0]);
        when(player.getDeltaMovement()).thenAnswer(i -> motion[0]);
        doAnswer(i -> motion[0] = i.getArgument(0)).when(player).setDeltaMovement(any(Vec3.class));
    }

    @AfterEach void clear() {
        BlockDominionManager.clearAll();
        GodWandConfig.SERVER.terrainDamage = terrain;
        path.close();
        damage.close();
        shots.close();
    }

    private void forget() {
        asked.clear();
        events.clear();
        old.clear();
        cooldowns.clearInvocations();
        net.godwand.test.TestNetworkHelper.clear();
    }

    /** Dominion on, with 24 conjured blocks. */
    private void armed() {
        BlockDominionManager.cycleMode(player);
        assertEquals(24, BlockDominionManager.triggerEarthenSurge(player));
        forget();
    }

    private void flying() {
        armed();
        assertTrue(BlockDominionManager.setWingFlight(player, true));
        forget();
    }

    private void tick() {
        now[0]++;
        at[0] = at[0].add(motion[0]);
        BlockDominionManager.tickPlayer(player);
    }

    private int blocks() { return BlockDominionManager.reserveCount(player); }

    private int lastEvent() {
        var states = sent(BlockDominionStatePayload.class);
        return states.get(states.size() - 1).eventKind();
    }

    @Test void onAsksAndOffDoesNot() {
        BlockDominionManager.cycleMode(player);
        assertEquals(new SpellCast(SpellMove.DOMINION_ON, 0, 0, false), committed(SpellMove.DOMINION_ON));
        assertEquals(List.of(GodWandSkill.BLOCK_DOMINION), old);
        deny = true;
        BlockDominionManager.cycleMode(player);
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionManager.getMode(player));
        assertEquals(1, asked.size());
    }

    @Test void deniedDominionStaysOff() {
        deny = true;
        BlockDominionManager.cycleMode(player);
        refused(SpellMove.DOMINION_ON);
        assertEquals(BlockDominionRules.Mode.OFF, BlockDominionManager.getMode(player));
        assertTrue(sent(BlockDominionStatePayload.class).isEmpty());
    }

    @Test void liftingABlock() {
        armed();
        assertTrue(BlockDominionManager.tryPickUpBlock(player, BlockPos.ZERO));
        committed(SpellMove.BLOCK_LIFT);
        assertEquals(List.of(GodWandSkill.BLOCK_DOMINION), old);
        int had = blocks();
        forget();
        deny = true;
        assertFalse(BlockDominionManager.tryPickUpBlock(player, BlockPos.ZERO));
        refused(SpellMove.BLOCK_LIFT);
        assertEquals(had, blocks());
    }

    @Test void deniedLiftLeavesTheRealBlock() {
        armed();
        GodWandConfig.SERVER.terrainDamage = true;
        deny = true;
        BlockDominionManager.tryPickUpBlock(player, BlockPos.ZERO);
        refused(SpellMove.BLOCK_LIFT);
        verify(world, never()).setBlock(any(), any(), anyInt());
    }

    @Test void surge() {
        BlockDominionManager.cycleMode(player);
        forget();
        deny = true;
        assertEquals(0, BlockDominionManager.triggerEarthenSurge(player));
        refused(SpellMove.EARTHEN_SURGE);
        assertEquals(0, blocks());
        forget();
        deny = false;
        assertEquals(24, BlockDominionManager.triggerEarthenSurge(player));
        committed(SpellMove.EARTHEN_SURGE);
        assertEquals(1, old.size());
    }

    @Test void everyShotIsAskedButTheOldEventComesOncePerBurst() {
        armed();
        assertTrue(BlockDominionManager.beginRightClick(player));
        committed(SpellMove.SINGLE_SHOT);
        for (int t = 1; t <= 40; t++) BlockDominionManager.useTick(player, t);
        int fired = 24 - blocks();
        assertTrue(fired > 2);
        assertEquals(fired, events.size());
        assertEquals(asked, events);
        assertEquals(1, old.size());
        assertEquals(fired, shots.constructed().size());
    }

    @Test void deniedShotEndsTheBurst() {
        armed();
        BlockDominionManager.beginRightClick(player);
        deny = true;
        for (int t = 1; t <= 40; t++) BlockDominionManager.useTick(player, t);
        assertEquals(23, blocks());
        assertEquals(2, asked.size(), "a refused burst is over");
        verify(player).stopUsingItem();
        forget();
        assertFalse(BlockDominionManager.beginRightClick(player));
        refused(SpellMove.SINGLE_SHOT);
        assertEquals(23, blocks());
    }

    private void volley(int ticks) {
        when(player.isShiftKeyDown()).thenReturn(true);
        assertTrue(BlockDominionManager.beginRightClick(player));
        assertTrue(asked.isEmpty(), "charging is free");
        BlockDominionManager.useTick(player, ticks);
        BlockDominionManager.releaseRightClick(player);
    }

    @Test void volleyCarriesItsChargeAndKeepsItsMinimum() {
        armed();
        cooldownsBecome(0);
        volley(BlockDominionRules.VOLLEY_CHARGE_TICKS / 2);
        assertEquals(new SpellCast(SpellMove.VOLLEY, 0, .5f, false), committed(SpellMove.VOLLEY));
        assertEquals(1, old.size());
        cooldown(SLOT, 10);
    }

    @Test void volleyScalesTheModifiedCooldown() {
        armed();
        cooldownsBecome(300);
        volley(BlockDominionRules.VOLLEY_CHARGE_TICKS / 2);
        cooldown(SLOT, 150);
    }

    @Test void deniedVolleyKeepsItsBlocks() {
        armed();
        deny = true;
        volley(BlockDominionRules.VOLLEY_CHARGE_TICKS);
        refused(SpellMove.VOLLEY);
        assertEquals(24, blocks());
        var states = sent(BlockDominionStatePayload.class);
        assertEquals(0, states.get(states.size() - 1).flags() & BlockDominionRules.FLAG_VOLLEY_CHARGING);
        assertEquals(BlockDominionRules.EVENT_SYNC, lastEvent());
    }

    private LivingEntity mob() {
        LivingEntity mob = mock(LivingEntity.class);
        when(mob.getId()).thenReturn(77);
        when(mob.isAlive()).thenReturn(true);
        when(mob.position()).thenReturn(new Vec3(1, 0, .5));
        when(mob.getBbHeight()).thenReturn(1.8f);
        when(mob.getDeltaMovement()).thenReturn(Vec3.ZERO);
        when(world.getEntity(77)).thenReturn(mob);
        return mob;
    }

    @Test void cage() {
        armed();
        mob();
        deny = true;
        assertFalse(BlockDominionManager.triggerMonolithCage(player, 77));
        refused(SpellMove.MONOLITH_CAGE);
        assertEquals(24, blocks());
        forget();
        deny = false;
        assertTrue(BlockDominionManager.triggerMonolithCage(player, 77));
        committed(SpellMove.MONOLITH_CAGE);
        assertEquals(List.of(), old, "the cage never had the old event");
        assertFalse(BlockDominionManager.triggerMonolithCage(player, 77));
        assertEquals(1, asked.size(), "a second click on the cage is no new cast");
    }

    @Test void pillar() {
        armed();
        deny = true;
        assertFalse(BlockDominionManager.toggleSkyPillar(player));
        refused(SpellMove.SKY_PILLAR);
        assertEquals(24, blocks());
        verify(player, never()).setNoGravity(true);
        forget();
        deny = false;
        assertTrue(BlockDominionManager.toggleSkyPillar(player));
        committed(SpellMove.SKY_PILLAR);
        assertEquals(List.of(), old);
        deny = true;
        assertTrue(BlockDominionManager.toggleSkyPillar(player));
        assertEquals(1, asked.size(), "stopping it needs no check");
    }

    private static final BlockDominionInputPayload WINGS =
            new BlockDominionInputPayload(BlockDominionInputPayload.ACTION_TOGGLE_FLIGHT, BlockPos.ZERO);

    @Test void wings() {
        armed();
        deny = true;
        BlockDominionManager.handleInput(player, WINGS);
        refused(SpellMove.BLOCK_WINGS);
        assertFalse(BlockDominionManager.isWingFlying(player));
        forget();
        deny = false;
        BlockDominionManager.handleInput(player, WINGS);
        committed(SpellMove.BLOCK_WINGS);
        assertEquals(List.of(), old);
        assertTrue(BlockDominionManager.isWingFlying(player));
        BlockDominionManager.handleInput(player, WINGS);
        assertFalse(BlockDominionManager.isWingFlying(player));
        assertEquals(1, asked.size(), "landing needs no check");
    }

    @Test void deniedWingsLeaveThePlayerOnThePillar() {
        armed();
        BlockDominionManager.toggleSkyPillar(player);
        forget();
        deny = true;
        BlockDominionManager.handleInput(player, WINGS);
        refused(SpellMove.BLOCK_WINGS);
        verify(player, never()).setNoGravity(false);
        deny = false;
        forget();
        BlockDominionManager.handleInput(player, WINGS);
        committed(SpellMove.BLOCK_WINGS);
        assertTrue(BlockDominionManager.isWingFlying(player));
    }

    @Test void wingsComeBackAfterACutsceneWithoutPayingAgain() {
        flying();
        try (var atomic = mockStatic(AtomicManager.class)) {
            atomic.when(() -> AtomicManager.movementLocked(player)).thenReturn(true);
            tick();
            assertFalse(BlockDominionManager.isWingFlying(player));
        }
        deny = true;
        tick();
        assertTrue(BlockDominionManager.isWingFlying(player));
        assertTrue(asked.isEmpty());
    }

    /** Falls until the wings report {@code tier}, then lands. */
    private void dive(int tier, boolean refused) {
        flying();
        at[0] = new Vec3(0, 300, 0);
        look[0] = new Vec3(0, -1, 0);
        BlockDominionManager.setFlightStyle(player, true);
        BlockDominionManager.setFlightControls(player, 1, 0, 0, true, false);
        for (int t = 0; t < 100 && BlockDominionManager.meteorDiveTier(player) < tier; t++) tick();
        assertEquals(tier, BlockDominionManager.meteorDiveTier(player));
        assertTrue(asked.isEmpty(), "the dive is paid at the impact");
        when(player.onGround()).thenReturn(true);
        forget();
        deny = refused;
        tick();
    }

    @Test void meteorCarriesTheTierItReached() {
        GodWandConfig.SERVER.blockDominionLandingCooldown = true;
        cooldownsBecome(0);
        dive(2, false);
        SpellCast cast = committed(SpellMove.METEOR_DIVE);
        assertEquals(2, cast.level());
        assertTrue(cast.charge() > 0 && cast.charge() <= 1);
        assertEquals(List.of(), old);
        assertEquals(BlockDominionRules.EVENT_METEOR_STRIKE, lastEvent());
        cooldown(SLOT, 0);
        assertTrue(blocks() < 24);
    }

    @Test void deniedMeteorIsASafeLanding() {
        GodWandConfig.SERVER.blockDominionLandingCooldown = true;
        dive(1, true);
        refused(SpellMove.METEOR_DIVE);
        assertEquals(24, blocks());
        assertFalse(BlockDominionManager.isWingFlying(player));
        assertEquals(BlockDominionRules.EVENT_FLIGHT_END, lastEvent());
        assertEquals(0f, player.fallDistance);
        verify(player, atLeastOnce()).setNoGravity(false);
        damage.verify(() -> SpellDamage.hurtExtras(any(), any(), any(), any()), never());
    }

    private void fast() {
        flying();
        BlockDominionManager.setFlightControls(player, 1, 0, 0, true, false);
        for (int t = 0; t < 30; t++) tick();
        assertTrue(BlockDominionManager.boosting(player));
        forget();
    }

    @Test void wingSlashIsAskedOncePerHit() {
        fast();
        LivingEntity mob = mob();
        when(mob.position()).thenAnswer(i -> at[0].add(1, 0, 0));
        when(world.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class), any())).thenReturn(List.of(mob));
        deny = true;
        tick();
        refused(SpellMove.WING_SLASH);
        damage.verify(() -> SpellDamage.hurt(any(), any(), anyFloat()), never());
        forget();
        deny = false;
        for (int t = 0; t < 5; t++) tick();
        committed(SpellMove.WING_SLASH);
        damage.verify(() -> SpellDamage.hurt(eq(mob), any(), anyFloat()), times(1));
        assertEquals(List.of(), old);
    }

    @Test void stoppingGlideKeepsTheWingsOpen() {
        flying();
        assertFalse(GodWandApi.isActive(player, SustainedMove.WING_GLIDE));
        assertFalse(GodWandApi.stop(player, SustainedMove.WING_GLIDE));
        BlockDominionManager.setFlightStyle(player, true);
        assertTrue(GodWandApi.isActive(player, SustainedMove.WING_GLIDE));
        assertTrue(GodWandApi.stop(player, SustainedMove.WING_GLIDE));
        assertFalse(GodWandApi.isActive(player, SustainedMove.WING_GLIDE));
        assertTrue(BlockDominionManager.isWingFlying(player));
        verify(player, never()).setNoGravity(false);
    }

    @Test void stoppingBoostHoldsUntilTheKeyIsLetGo() {
        fast();
        assertTrue(GodWandApi.isActive(player, SustainedMove.WING_BOOST));
        assertTrue(GodWandApi.stop(player, SustainedMove.WING_BOOST));
        assertFalse(GodWandApi.stop(player, SustainedMove.WING_BOOST));
        assertNotEquals(0, lastFlags() & BlockDominionRules.FLAG_BOOST_HELD_BACK, "the client flies its own prediction");
        BlockDominionManager.setFlightControls(player, 1, 0, 0, true, true);
        for (int t = 0; t < 5; t++) tick();
        assertFalse(GodWandApi.isActive(player, SustainedMove.WING_BOOST), "the held key does not bring it back");
        assertTrue(BlockDominionManager.isWingFlying(player));
        verify(player, never()).setNoGravity(false);

        BlockDominionManager.setFlightControls(player, 1, 0, 0, false, true);
        assertEquals(0, lastFlags() & BlockDominionRules.FLAG_BOOST_HELD_BACK);
        BlockDominionManager.setFlightControls(player, 1, 0, 0, true, true);
        for (int t = 0; t < 30; t++) tick();
        assertTrue(GodWandApi.isActive(player, SustainedMove.WING_BOOST));
    }

    @Test void climbingWithSpaceIsAGlideBoostToo() {
        flying();
        BlockDominionManager.setFlightStyle(player, true);
        BlockDominionManager.setFlightControls(player, 0, 0, 1, false, true);
        for (int t = 0; t < 30; t++) tick();
        assertTrue(GodWandApi.stop(player, SustainedMove.WING_BOOST));
        BlockDominionManager.setFlightControls(player, 0, 0, 1, false, true);
        for (int t = 0; t < 5; t++) tick();
        assertFalse(GodWandApi.isActive(player, SustainedMove.WING_BOOST));
    }

    private int lastFlags() {
        var states = sent(BlockDominionStatePayload.class);
        return states.get(states.size() - 1).flags();
    }

    @Test void entitiesNeverAsk() {
        LivingEntity maid = mock(LivingEntity.class);
        when(maid.getEyePosition()).thenReturn(Vec3.ZERO);
        when(maid.level()).thenReturn(world);
        when(maid.blockPosition()).thenReturn(BlockPos.ZERO);
        when(maid.position()).thenReturn(Vec3.ZERO);
        BlockDominionManager.castAsEntity(world, maid, new Vec3(0, 0, 9), 0);
        assertTrue(asked.isEmpty());
        assertTrue(events.isEmpty());
    }
}
