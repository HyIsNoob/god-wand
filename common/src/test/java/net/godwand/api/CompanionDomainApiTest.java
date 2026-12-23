package net.godwand.api;

import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.DomainSkills;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.network.BlueRedPayload;
import net.godwand.network.IceDomainPayload;
import net.godwand.skill.EntitySkillRunner;
import net.godwand.test.TestNetworkHelper;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CompanionDomainApiTest {

    private GodWandConfig.Server previousConfig;
    private java.util.function.Function<Entity, CompoundTag> previousDataFn;
    private final Map<UUID, CompoundTag> entityData = new HashMap<>();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        previousConfig = GodWandConfig.SERVER;
        previousDataFn = DomainSkills.data;
        GodWandConfig.SERVER = new GodWandConfig.Server();
        GodWandConfig.SERVER.pvp = true;
        GodWandConfig.SERVER.spellTargets = "no_pets";
        GodWandConfig.SERVER.terrainDamage = true;
        EntitySkillRunner.clearAllTasks();
        CrimsonServer.stopped();
        VoidDomain.stop();
        TestNetworkHelper.clear();
        entityData.clear();
        DomainSkills.data = e -> entityData.computeIfAbsent(e.getUUID(), k -> new CompoundTag());
    }

    @AfterEach
    void tearDown() {
        EntitySkillRunner.clearAllTasks();
        CrimsonServer.stopped();
        VoidDomain.stop();
        TestNetworkHelper.clear();
        GodWandConfig.SERVER = previousConfig;
        DomainSkills.data = previousDataFn;
    }

    private static final class WorldRig {
        final MinecraftServer server = mock(MinecraftServer.class);
        final ServerLevel home = mock(ServerLevel.class);
        final ServerLevel horizon = mock(ServerLevel.class);
        final AtomicLong clock = new AtomicLong(100);
        final List<LivingEntity> homeEntities = new ArrayList<>();
        final List<LivingEntity> horizonEntities = new ArrayList<>();
        final List<ServerPlayer> homePlayers = new ArrayList<>();
        final List<ServerPlayer> horizonPlayers = new ArrayList<>();
        final DamageSource mobDamage = mock(DamageSource.class);
        final DamageSource magicDamage = mock(DamageSource.class);
        final Map<UUID, Entity> homeById = new HashMap<>();
        final Map<UUID, Entity> horizonById = new HashMap<>();
        boolean horizonAvailable = true;

        WorldRig() {
            when(server.isPvpAllowed()).thenReturn(true);
            when(server.getTickCount()).thenAnswer(inv -> (int) clock.get());
            when(server.getLevel(Level.OVERWORLD)).thenReturn(home);
            when(server.getLevel(HorizonRoom.KEY)).thenAnswer(inv -> horizonAvailable ? horizon : null);

            setupLevel(home, Level.OVERWORLD, homeEntities, homePlayers, homeById);
            setupLevel(horizon, HorizonRoom.KEY, horizonEntities, horizonPlayers, horizonById);
        }

        private void setupLevel(ServerLevel lvl, net.minecraft.resources.ResourceKey<Level> key,
                                List<LivingEntity> entities, List<ServerPlayer> players, Map<UUID, Entity> byId) {
            WorldBorder border = mock(WorldBorder.class);
            when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
            ServerChunkCache chunkSource = mock(ServerChunkCache.class);
            LevelChunk fakeChunk = mock(LevelChunk.class);
            when(chunkSource.getChunkNow(anyInt(), anyInt())).thenReturn(fakeChunk);
            DamageSources sources = mock(DamageSources.class);
            when(sources.mobAttack(any())).thenAnswer(inv -> {
                DamageSource ds = mock(DamageSource.class);
                Entity a = inv.getArgument(0);
                when(ds.getEntity()).thenReturn(a);
                when(ds.getDirectEntity()).thenReturn(a);
                return ds;
            });
            when(sources.indirectMagic(any(), any())).thenAnswer(inv -> {
                DamageSource ds = mock(DamageSource.class);
                Entity direct = inv.getArgument(0);
                Entity owner = inv.getArgument(1);
                when(ds.getDirectEntity()).thenReturn(direct);
                when(ds.getEntity()).thenReturn(owner);
                return ds;
            });
            when(sources.playerAttack(any())).thenAnswer(inv -> {
                DamageSource ds = mock(DamageSource.class);
                Entity a = inv.getArgument(0);
                when(ds.getEntity()).thenReturn(a);
                when(ds.getDirectEntity()).thenReturn(a);
                return ds;
            });

            @SuppressWarnings("unchecked")
            net.minecraft.core.Registry<net.minecraft.world.damagesource.DamageType> dmgReg =
                    mock(net.minecraft.core.Registry.class);
            @SuppressWarnings("unchecked")
            net.minecraft.core.Holder.Reference<net.minecraft.world.damagesource.DamageType> dmgHolder =
                    mock(net.minecraft.core.Holder.Reference.class);
            when(dmgReg.getHolderOrThrow(any())).thenReturn(dmgHolder);
            net.minecraft.core.RegistryAccess.Frozen regAccess = mock(net.minecraft.core.RegistryAccess.Frozen.class);
            when(regAccess.registryOrThrow(eq(net.minecraft.core.registries.Registries.DAMAGE_TYPE))).thenReturn(dmgReg);

            when(lvl.dimension()).thenReturn(key);
            when(lvl.registryAccess()).thenReturn(regAccess);
            when(lvl.getServer()).thenReturn(server);
            when(lvl.getGameTime()).thenAnswer(inv -> clock.get());
            when(lvl.getWorldBorder()).thenReturn(border);
            when(lvl.getChunkSource()).thenReturn(chunkSource);
            when(lvl.damageSources()).thenReturn(sources);
            when(lvl.players()).thenReturn(players);
            when(lvl.getRandom()).thenReturn(RandomSource.create(42L));
            when(lvl.noCollision(any(Entity.class), any(AABB.class))).thenReturn(true);
            when(lvl.clip(any(ClipContext.class))).thenAnswer(inv -> {
                ClipContext ctx = inv.getArgument(0);
                return BlockHitResult.miss(ctx.getTo(), Direction.UP, BlockPos.containing(ctx.getTo()));
            });
            when(lvl.getEntity(any(UUID.class))).thenAnswer(inv -> byId.get(inv.getArgument(0)));
            when(lvl.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class), any())).thenAnswer(inv -> {
                AABB box = inv.getArgument(1);
                Predicate<LivingEntity> pred = inv.getArgument(2);
                List<LivingEntity> out = new ArrayList<>();
                for (LivingEntity e : List.copyOf(entities)) {
                    if (e.isAlive() && !e.isRemoved() && box.intersects(e.getBoundingBox()) && pred.test(e)) {
                        out.add(e);
                    }
                }
                return out;
            });
            when(lvl.getEntities(isNull(Entity.class), any(AABB.class), any())).thenAnswer(inv -> {
                AABB box = inv.getArgument(1);
                Predicate<Entity> pred = inv.getArgument(2);
                List<Entity> out = new ArrayList<>();
                for (LivingEntity e : List.copyOf(entities)) {
                    if (e.isAlive() && !e.isRemoved() && box.intersects(e.getBoundingBox()) && pred.test(e)) {
                        out.add(e);
                    }
                }
                return out;
            });
        }

        void addHome(LivingEntity e) {
            homeEntities.add(e);
            homeById.put(e.getUUID(), e);
            if (e instanceof ServerPlayer sp) homePlayers.add(sp);
        }

        void tickBoth(int steps) {
            for (int i = 0; i < steps; i++) {
                clock.incrementAndGet();
                EntitySkillRunner.tick(home);
                EntitySkillRunner.tick(horizon);
                VoidDomain.tick();
            }
        }
    }

    private static Object getField(Object target, Class<?> cls, String name) {
        try {
            var f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException ex) {
            throw new RuntimeException("Failed to read " + cls.getSimpleName() + "." + name, ex);
        }
    }

    private static void setField(Object target, Class<?> cls, String name, Object value) {
        try {
            var f = cls.getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException ex) {
            throw new RuntimeException("Failed to set " + cls.getSimpleName() + "." + name, ex);
        }
    }

    private static void applyPos(LivingEntity e, Vec3 pos) {
        setField(e, Entity.class, "position", pos);
        setField(e, Entity.class, "blockPosition", BlockPos.containing(pos));
        setField(e, Entity.class, "bb", new AABB(
                pos.x - 0.3, pos.y, pos.z - 0.3,
                pos.x + 0.3, pos.y + 1.8, pos.z + 0.3));
    }

    private static <T extends LivingEntity> T mockLiving(Class<T> cls, ServerLevel level, Vec3 pos, int id) {
        T e = mock(cls);
        UUID uuid = UUID.randomUUID();
        boolean[] alive = {true};
        setField(e, Entity.class, "uuid", uuid);
        setField(e, Entity.class, "id", id);
        setField(e, Entity.class, "level", level);
        net.minecraft.world.entity.EntityType<?> entityType = cls == Zombie.class
                ? net.minecraft.world.entity.EntityType.ZOMBIE
                : (cls == Wolf.class ? net.minecraft.world.entity.EntityType.WOLF : net.minecraft.world.entity.EntityType.PLAYER);
        setField(e, Entity.class, "type", entityType);
        setField(e, Entity.class, "dimensions", net.minecraft.world.entity.EntityDimensions.fixed(0.6f, 1.8f));
        setField(e, Entity.class, "eyeHeight", 1.5f);
        applyPos(e, pos);

        when(e.getUUID()).thenReturn(uuid);
        when(e.getId()).thenReturn(id);
        when(e.getType()).thenReturn((net.minecraft.world.entity.EntityType) entityType);
        when(e.isAlive()).thenAnswer(inv -> alive[0]);
        if (!(e instanceof net.minecraft.world.entity.TamableAnimal)) {
            when(e.level()).thenAnswer(inv -> (Level) getField(e, Entity.class, "level"));
        }
        when(e.position()).thenAnswer(inv -> getField(e, Entity.class, "position"));
        when(e.getBoundingBox()).thenAnswer(inv -> getField(e, Entity.class, "bb"));
        when(e.getEyePosition()).thenAnswer(inv -> ((Vec3) getField(e, Entity.class, "position")).add(0, 1.5, 0));
        when(e.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
        when(e.getServer()).thenAnswer(inv -> ((ServerLevel) e.level()).getServer());
        when(e.hasLineOfSight(any())).thenReturn(true);
        when(e.canChangeDimensions(any(), any())).thenReturn(true);
        when(e.hurt(any(DamageSource.class), anyFloat())).thenReturn(true);
        when(e.getHealth()).thenReturn(20f);
        when(e.getMaxHealth()).thenReturn(20f);
        doAnswer(inv -> {
            applyPos(e, new Vec3(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)));
            return null;
        }).when(e).teleportTo(anyDouble(), anyDouble(), anyDouble());
        if (e instanceof Mob m) {
            PathNavigation nav = mock(PathNavigation.class);
            when(nav.isDone()).thenReturn(true);
            when(m.getNavigation()).thenReturn(nav);
        }
        return e;
    }

    private static void wireTransfer(LivingEntity entity, WorldRig rig, boolean allowEnter) {
        when(entity.changeDimension(any(DimensionTransition.class))).thenAnswer(inv -> {
            DimensionTransition tr = inv.getArgument(0);
            ServerLevel dest = tr.newLevel();
            if (dest == rig.horizon && !allowEnter) return null; // Simulates Touhou Little Maid returning null
            Vec3 nextPos = tr.pos();
            setField(entity, Entity.class, "level", dest);
            applyPos(entity, nextPos);
            if (dest == rig.horizon) {
                rig.homeEntities.remove(entity);
                rig.homeById.remove(entity.getUUID());
                if (!rig.horizonEntities.contains(entity)) rig.horizonEntities.add(entity);
                rig.horizonById.put(entity.getUUID(), entity);
            } else if (dest == rig.home) {
                rig.horizonEntities.remove(entity);
                rig.horizonById.remove(entity.getUUID());
                if (!rig.homeEntities.contains(entity)) rig.homeEntities.add(entity);
                rig.homeById.put(entity.getUUID(), entity);
            }
            return entity;
        });
    }

    @Test
    void crimsonShrineFullLifecycleSubActionsDuplicateGuardAndTerrainOff() {
        WorldRig rig = new WorldRig();
        ServerPlayer observer = mockLiving(ServerPlayer.class, rig.home, new Vec3(0, 64, 0), 1);
        ServerPlayer owner = mockLiving(ServerPlayer.class, rig.home, new Vec3(2, 64, 2), 2);
        UUID ownerId = owner.getUUID();
        Wolf companion = mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 10);
        when(companion.getOwner()).thenReturn(owner);
        when(companion.getOwnerUUID()).thenReturn(ownerId);

        Wolf allyPet = mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 4), 11);
        when(allyPet.getOwner()).thenReturn(owner);
        when(allyPet.getOwnerUUID()).thenReturn(ownerId);

        Zombie enemy = mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 6), 20);
        rig.addHome(observer);
        rig.addHome(owner);
        rig.addHome(companion);
        rig.addHome(allyPet);
        rig.addHome(enemy);

        AtomicInteger listenerCount = new AtomicInteger();
        GodWandApi.SkillCastListener listener = (lvl, c, skill, pos) -> listenerCount.incrementAndGet();
        GodWandApi.registerCastListener(listener);
        try {
            // 1. Rend outside Shrine (allowTerrainDamage = false)
            CastOptions rendOpts = CastOptions.safeDefaults().withSubAction(CastOptions.CRIMSON_REND);
            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, rendOpts));
            assertEquals(1, listenerCount.get());
            assertTrue(GodWandApi.isEntityCasting(companion));
            rig.tickBoth(10);
            assertFalse(GodWandApi.isEntityCasting(companion));
            verify(enemy, atLeastOnce()).hurt(any(), anyFloat());
            verify(owner, never()).hurt(any(), anyFloat());
            verify(allyPet, never()).hurt(any(), anyFloat());

            // 2. Cleave outside Shrine with dash collision guard
            clearInvocations(enemy);
            CastOptions cleaveOpts = CastOptions.safeDefaults().withSubAction(CastOptions.CRIMSON_CLEAVE);
            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, cleaveOpts));
            assertEquals(2, listenerCount.get());
            rig.tickBoth(30);
            assertFalse(GodWandApi.isEntityCasting(companion));
            verify(enemy, atLeastOnce()).hurt(any(), anyFloat());

            // 3. World Slash outside Shrine (self-charge -> release)
            clearInvocations(enemy);
            CastOptions worldOpts = CastOptions.safeDefaults().withSubAction(CastOptions.CRIMSON_WORLD_SLASH);
            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, worldOpts));
            assertEquals(3, listenerCount.get());
            assertTrue(GodWandApi.isEntityCasting(companion));
            rig.tickBoth(CrimsonNet.worldCharge(false) + 15);
            assertFalse(GodWandApi.isEntityCasting(companion));
            verify(enemy, atLeastOnce()).hurt(any(), anyFloat());

            // 4. Open Crimson Shrine domain
            assertFalse(GodWandApi.hasActiveCrimsonShrine(companion));
            CastOptions openOpts = CastOptions.safeDefaults().withSubAction(CastOptions.CRIMSON_DOMAIN_CAST);
            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy.position(), openOpts));
            assertEquals(4, listenerCount.get());
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));
            assertTrue(GodWandApi.isEntityCasting(companion));

            // Duplicate domain open while opening must fail and NOT fire listener
            assertFalse(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy.position(), openOpts));
            assertEquals(4, listenerCount.get());

            // Advance past opening phase -> isEntityCasting becomes false, hasActiveCrimsonShrine remains true!
            rig.tickBoth(CrimsonNet.ACTIVE + 2);
            assertFalse(GodWandApi.isEntityCasting(companion));
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));

            // Duplicate domain open while active must fail and NOT close or fire listener
            assertFalse(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy.position(), openOpts));
            assertEquals(4, listenerCount.get());
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));

            // Follow-up Rend, Cleave, and World Slash while Shrine stays open!
            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, rendOpts));
            rig.tickBoth(10);
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));

            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, cleaveOpts));
            rig.tickBoth(25);
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));

            assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.CRIMSON_SHRINE, enemy, worldOpts));
            rig.tickBoth(CrimsonNet.worldCharge(true) + 15);
            assertTrue(GodWandApi.hasActiveCrimsonShrine(companion));

            // Owner and ally pet remain completely unharmed throughout barrage & sub-moves
            verify(owner, never()).hurt(any(), anyFloat());
            verify(allyPet, never()).hurt(any(), anyFloat());
            // allowTerrainDamage = false touched zero blocks
            verify(rig.home, never()).setBlock(any(), any(), anyInt());
            verify(rig.home, never()).destroyBlock(any(), anyBoolean());

            // Nearby observer received CrimsonNet.Fx packets
            assertTrue(TestNetworkHelper.SENT.stream().anyMatch(s -> s.payload() instanceof CrimsonNet.Fx));

            // Active close API closes Shrine cleanly
            assertTrue(GodWandApi.closeCrimsonShrine(companion));
            assertFalse(GodWandApi.hasActiveCrimsonShrine(companion));
        } finally {
            GodWandApi.unregisterCastListener(listener);
        }
    }

    @Test
    void eventHorizonMaidNullChangeDimensionOutsideRoomRoutingProtectionAndRestore() {
        WorldRig rig = new WorldRig();
        ServerPlayer observer = mockLiving(ServerPlayer.class, rig.home, new Vec3(0, 64, 0), 1);
        ServerPlayer owner = mockLiving(ServerPlayer.class, rig.home, new Vec3(2, 64, 2), 2);
        UUID ownerId = owner.getUUID();

        // Maid companion whose changeDimension returns null (simulating Touhou Little Maid)
        Wolf maid = mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 30);
        when(maid.getOwner()).thenReturn(owner);
        when(maid.getOwnerUUID()).thenReturn(ownerId);
        wireTransfer(maid, rig, false); // changeDimension returns null!

        Wolf allyPet = mockLiving(Wolf.class, rig.home, new Vec3(1, 64, 3), 31);
        when(allyPet.getOwner()).thenReturn(owner);
        when(allyPet.getOwnerUUID()).thenReturn(ownerId);
        wireTransfer(allyPet, rig, true);

        Zombie blockedEnemy = mockLiving(Zombie.class, rig.home, new Vec3(2, 64, 5), 32);
        wireTransfer(blockedEnemy, rig, true);

        Zombie validEnemy = mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 6), 33);
        wireTransfer(validEnemy, rig, true);

        Zombie randomOutsider = mockLiving(Zombie.class, rig.home, new Vec3(80, 64, 80), 34);
        rig.addHome(observer);
        rig.addHome(owner);
        rig.addHome(maid);
        rig.addHome(allyPet);
        rig.addHome(blockedEnemy);
        rig.addHome(validEnemy);
        rig.addHome(randomOutsider);

        GodWandApi.DamageFilter filter = (target, caster) -> target != blockedEnemy;
        AtomicInteger listenerCount = new AtomicInteger();
        GodWandApi.SkillCastListener listener = (lvl, c, skill, pos) -> listenerCount.incrementAndGet();
        GodWandApi.registerDamageFilter(filter);
        GodWandApi.registerCastListener(listener);
        try {
            CastOptions ehOpts = CastOptions.safeDefaults().withSubAction(CastOptions.PURPLE_EVENT_HORIZON);
            assertTrue(GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, validEnemy.position(), ehOpts));
            assertEquals(1, listenerCount.get());
            assertTrue(GodWandApi.hasActiveEventHorizon(maid));
            assertTrue(GodWandApi.isEntityCasting(maid));

            // Duplicate open rejected, no listener fired
            assertFalse(GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, validEnemy.position(), ehOpts));
            assertEquals(1, listenerCount.get());

            // Advance through opening (OPEN = 112 ticks)
            rig.tickBoth(VoidDomain.OPEN + 2);
            assertFalse(GodWandApi.isEntityCasting(maid));
            assertTrue(GodWandApi.hasActiveEventHorizon(maid));

            // Maid stayed safely in home (changeDimension returned null), validEnemy moved to HorizonRoom,
            // owner / allyPet / DamageFilter-blocked enemy were NEVER transferred!
            assertSame(rig.home, maid.level());
            assertSame(rig.horizon, validEnemy.level());
            assertSame(rig.home, owner.level());
            assertSame(rig.home, allyPet.level());
            assertSame(rig.home, blockedEnemy.level());

            // API exposes targets held inside the room
            List<LivingEntity> held = GodWandApi.getEventHorizonTargets(maid);
            assertEquals(1, held.size());
            assertSame(validEnemy, held.get(0));

            // VoidDomain.attack allows the outside maid to damage its own room target, while blocking outsiders
            DamageSource maidSrc = mock(DamageSource.class);
            when(maidSrc.getEntity()).thenReturn(maid);
            assertFalse(VoidDomain.attack(validEnemy, maidSrc), "owner outside room must be allowed to damage own room targets");

            DamageSource outsiderSrc = mock(DamageSource.class);
            when(outsiderSrc.getEntity()).thenReturn(randomOutsider);
            assertTrue(VoidDomain.attack(validEnemy, outsiderSrc), "unrelated outsider must stay blocked from room targets");

            // Route Purple follow-up (PURPLE_SHOT) from outside maid directly into room onto trapped target!
            clearInvocations(validEnemy);
            TestNetworkHelper.clear();
            CastOptions shotOpts = CastOptions.safeDefaults().withSubAction(CastOptions.PURPLE_SHOT);
            assertTrue(GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, validEnemy, shotOpts));
            rig.tickBoth(net.godwand.skill.BlueRedRules.SHOT_FORM + 65);
            assertFalse(GodWandApi.isEntityCasting(maid));
            verify(validEnemy, atLeastOnce()).hurt(any(), anyFloat());
            assertTrue(TestNetworkHelper.SENT.stream().anyMatch(
                    s -> s.level() == rig.horizon && s.payload() instanceof BlueRedPayload),
                    "routed Purple Shot must broadcast VFX inside HorizonRoom");

            // Route Purple Small burst by targetEntity as well
            clearInvocations(validEnemy);
            CastOptions smallOpts = CastOptions.safeDefaults().withSubAction(CastOptions.PURPLE_SMALL);
            assertTrue(GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, validEnemy, smallOpts));
            rig.tickBoth(net.godwand.skill.BlueRedRules.SMALL_END + 2);
            verify(validEnemy, atLeastOnce()).hurt(any(), anyFloat());

            // Zero terrain edits with allowTerrainDamage = false
            verify(rig.home, never()).setBlock(any(), any(), anyInt());
            verify(rig.horizon, never()).setBlock(any(), any(), anyInt());

            // Closing Event Horizon returns validEnemy safely back to home!
            assertTrue(GodWandApi.closeEventHorizon(maid));
            assertFalse(GodWandApi.hasActiveEventHorizon(maid));
            assertSame(rig.home, validEnemy.level());
            assertTrue(GodWandApi.getEventHorizonTargets(maid).isEmpty());
        } finally {
            GodWandApi.unregisterDamageFilter(filter);
            GodWandApi.unregisterCastListener(listener);
        }
    }

    @Test
    void eventHorizonRejectsWhenRoomDimensionMissingAndLeavesNoPartialState() {
        WorldRig rig = new WorldRig();
        rig.horizonAvailable = false;
        Wolf maid = mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 40);
        rig.addHome(maid);

        AtomicInteger listenerCount = new AtomicInteger();
        GodWandApi.SkillCastListener listener = (lvl, c, skill, pos) -> listenerCount.incrementAndGet();
        GodWandApi.registerCastListener(listener);
        try {
            CastOptions ehOpts = CastOptions.safeDefaults().withSubAction(CastOptions.PURPLE_EVENT_HORIZON);
            assertFalse(GodWandApi.castAsEntity(maid, GodWandSkill.PURPLE, new Vec3(5, 64, 5), ehOpts));
            assertEquals(0, listenerCount.get());
            assertFalse(GodWandApi.hasActiveEventHorizon(maid));
            assertFalse(GodWandApi.isEntityCasting(maid));
        } finally {
            GodWandApi.unregisterCastListener(listener);
        }
    }

    @Test
    void iceDomainAndLegacyPurpleSubActionsRemainIntact() {
        WorldRig rig = new WorldRig();
        Wolf companion = mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 50);
        Zombie enemy = mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 6), 51);
        rig.addHome(companion);
        rig.addHome(enemy);

        // Ice Domain open + follow-up Lance
        assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.ICE_DOMAIN, enemy.position(),
                CastOptions.safeDefaults().withSubAction(CastOptions.ICE_DOMAIN_CAST)));
        assertTrue(GodWandApi.hasActiveIceDomain(companion));
        assertTrue(TestNetworkHelper.SENT.stream().anyMatch(s -> s.payload() instanceof IceDomainPayload));
        GodWandApi.cancelEntityCast(companion);
        assertFalse(GodWandApi.isEntityCasting(companion));

        // Legacy Purple sub-action (PURPLE_SMALL = 3)
        TestNetworkHelper.clear();
        assertTrue(GodWandApi.castAsEntity(companion, GodWandSkill.PURPLE, enemy.position(),
                CastOptions.safeDefaults().withSubAction(CastOptions.PURPLE_SMALL)));
        assertTrue(TestNetworkHelper.SENT.stream().anyMatch(s -> s.payload() instanceof BlueRedPayload));
        assertTrue(GodWandApi.cancelEntityCast(companion));
    }

    /** Lets a mock be lifted, pushed and checked like a real entity. */
    private static <T extends LivingEntity> T mobile(T e) {
        doAnswer(inv -> {
            applyPos(e, new Vec3(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)));
            return null;
        }).when(e).setPos(anyDouble(), anyDouble(), anyDouble());
        when(e.getX()).thenAnswer(inv -> e.position().x);
        when(e.getY()).thenAnswer(inv -> e.position().y);
        when(e.getZ()).thenAnswer(inv -> e.position().z);
        when(e.isPushable()).thenReturn(true);
        when(e.getDeltaMovement()).thenReturn(Vec3.ZERO);
        return e;
    }

    private static WorldRig enumaRig() {
        WorldRig rig = new WorldRig();
        when(rig.home.getWorldBorder().isWithinBounds(any(AABB.class))).thenReturn(true);
        return rig;
    }

    private static net.godwand.network.EaFramePayload lastFrame(int id) {
        net.godwand.network.EaFramePayload last = null;
        for (var sent : TestNetworkHelper.SENT)
            if (sent.payload() instanceof net.godwand.network.EaFramePayload f && f.owner() == id) last = f;
        return last;
    }

    @Test
    void enumaRunsTheWholeSpellForACompanionAndSparesItsSide() {
        WorldRig rig = enumaRig();
        ServerPlayer owner = mobile(mockLiving(ServerPlayer.class, rig.home, new Vec3(2, 64, 9), 2));
        Wolf maid = mobile(mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 10));
        Wolf pet = mobile(mockLiving(Wolf.class, rig.home, new Vec3(-2, 64, 9), 11));
        for (Wolf w : List.of(maid, pet)) {
            UUID id = owner.getUUID();
            when(w.getOwner()).thenReturn(owner);
            when(w.getOwnerUUID()).thenReturn(id);
        }
        Zombie enemy = mobile(mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 12), 20));
        Zombie spared = mobile(mockLiving(Zombie.class, rig.home, new Vec3(1, 64, 12), 21));
        for (LivingEntity e : List.of(owner, maid, pet, enemy, spared)) rig.addHome(e);

        GodWandApi.DamageFilter filter = (target, caster) -> target != spared;
        GodWandApi.registerDamageFilter(filter);
        AtomicInteger casts = new AtomicInteger();
        GodWandApi.SkillCastListener listener = (lvl, c, skill, pos) -> casts.incrementAndGet();
        GodWandApi.registerCastListener(listener);
        try {
            assertTrue(GodWandApi.castAsEntity(maid, GodWandSkill.ENUMA_ELISH, enemy, CastOptions.safeDefaults()));
            assertFalse(GodWandApi.castAsEntity(maid, GodWandSkill.ENUMA_ELISH, enemy, CastOptions.safeDefaults()));
            assertEquals(1, casts.get());

            rig.tickBoth(net.godwand.enuma.EaEntityCast.FIRE - 1);
            assertTrue(GodWandApi.isEntityCasting(maid));
            assertTrue(lastFrame(10).release() < 0);
            assertEquals(69, maid.position().y, .01, "lifted while charging");
            assertTrue(maid.fallDistance <= -4.9f, "the lift must never cost health");
            verify(enemy, atLeastOnce()).setDeltaMovement(any(Vec3.class));
            verify(enemy, never()).hurt(any(), anyFloat());

            // The aim follows the target up to the release and stays put after it.
            applyPos(enemy, new Vec3(12, 64, 12));
            rig.tickBoth(1);
            var fired = lastFrame(10);
            assertEquals(0, fired.release());
            assertTrue(fired.dx() > .5);
            applyPos(enemy, new Vec3(11, 64, 11));
            rig.tickBoth(40);
            assertEquals(fired.dx(), lastFrame(10).dx());
            var source = org.mockito.ArgumentCaptor.forClass(DamageSource.class);
            verify(enemy, atLeastOnce()).hurt(source.capture(), anyFloat());
            assertSame(maid, source.getValue().getEntity());

            int left = net.godwand.enuma.EaEntityCast.DURATION - net.godwand.enuma.EaEntityCast.FIRE - 40;
            rig.tickBoth(left - 1);
            assertTrue(GodWandApi.isEntityCasting(maid));
            rig.tickBoth(1);
            assertFalse(GodWandApi.isEntityCasting(maid));
            assertEquals(-1, lastFrame(10).age());
            assertEquals(64, maid.position().y, .01);
            for (LivingEntity friend : List.of(owner, pet, spared)) {
                verify(friend, never()).hurt(any(), anyFloat());
                verify(friend, never()).setDeltaMovement(any(Vec3.class));
            }
        } finally {
            GodWandApi.unregisterCastListener(listener);
            GodWandApi.unregisterDamageFilter(filter);
        }
    }

    @Test
    void enumaEndsCleanlyAtAnyStage() {
        for (int at : new int[]{1, 200, 359, 361, 400, 560}) for (String how : new String[]{"cancel", "death", "dimension", "disabled"}) {
            WorldRig rig = enumaRig();
            ServerPlayer viewer = mobile(mockLiving(ServerPlayer.class, rig.home, new Vec3(5, 64, -5), 1));
            Zombie mob = mobile(mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 0), 10));
            Zombie target = mobile(mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 12), 20));
            for (LivingEntity e : List.of(viewer, mob, target)) rig.addHome(e);
            assertTrue(GodWandApi.castAsEntity(mob, GodWandSkill.ENUMA_ELISH, target, CastOptions.safeDefaults()));
            // A target that vanishes leaves its last position behind.
            when(target.isAlive()).thenReturn(false);
            rig.tickBoth(at);
            assertTrue(GodWandApi.isEntityCasting(mob), how + at);
            switch (how) {
                case "cancel" -> GodWandApi.cancelEntityCast(mob);
                case "death" -> when(mob.isAlive()).thenReturn(false);
                case "dimension" -> setField(mob, Entity.class, "level", rig.horizon);
                default -> GodWandConfig.SERVER.disabledSkills = List.of("enuma_elish");
            }
            if (!how.equals("cancel")) rig.tickBoth(1);
            assertFalse(GodWandApi.isEntityCasting(mob), how + at);
            assertEquals(-1, lastFrame(10).age(), how + at);
            assertTrue(mob.fallDistance <= 0);
            verify(mob, never()).setNoGravity(anyBoolean());
            GodWandConfig.SERVER = new GodWandConfig.Server();
            TestNetworkHelper.clear();
        }
    }

    @Test
    void enumaDigsOnlyWithBothSwitchesAndAnOwnerToAsk() {
        for (String how : new String[]{"allowed", "option", "config", "nobody"}) {
            WorldRig rig = enumaRig();
            var chunk = rig.home.getChunkSource().getChunkNow(0, 0);
            when(chunk.getBlockState(any())).thenReturn(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            when(rig.home.mayInteract(any(), any())).thenReturn(true);
            ServerPlayer owner = mobile(mockLiving(ServerPlayer.class, rig.home, new Vec3(5, 64, -5), 1));
            when(owner.mayBuild()).thenReturn(true);
            Wolf maid = mobile(mockLiving(Wolf.class, rig.home, new Vec3(0, 64, 0), 10));
            if (!how.equals("nobody")) when(maid.getOwner()).thenReturn(owner);
            Zombie target = mobile(mockLiving(Zombie.class, rig.home, new Vec3(0, 64, 12), 20));
            for (LivingEntity e : List.of(owner, maid, target)) rig.addHome(e);
            GodWandConfig.SERVER.enumaTerrain = !how.equals("config");
            Set<ServerPlayer> asked = new HashSet<>();
            net.godwand.enuma.EaTerrain.setBreakHook((lvl, player, pos, state) -> { asked.add(player); return false; });
            try {
                assertTrue(GodWandApi.castAsEntity(maid, GodWandSkill.ENUMA_ELISH, target,
                        how.equals("option") ? CastOptions.safeDefaults() : CastOptions.defaults()));
                rig.tickBoth(net.godwand.enuma.EaEntityCast.FIRE + 60);
                assertEquals(how.equals("allowed") ? Set.of(owner) : Set.of(), asked, how);
                verify(rig.home, never()).setBlock(any(), any(), anyInt());
            } finally {
                net.godwand.enuma.EaTerrain.setBreakHook(null);
                EntitySkillRunner.clearAllTasks();
                GodWandConfig.SERVER.enumaTerrain = true;
            }
        }
    }
}
