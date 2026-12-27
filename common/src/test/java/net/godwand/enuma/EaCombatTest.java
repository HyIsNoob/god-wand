package net.godwand.enuma;

import net.godwand.config.GodWandConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EaCombatTest {
    private final EaGeometry geo = new EaGeometry(Vec3.ZERO,new Vec3(0,0,1),200,80,1);
    private ServerLevel world;
    private ServerPlayer caster, victim;
    private GodWandConfig.Server old;
    private final List<Entity> entities = new ArrayList<>();
    private final List<Float> hits = new ArrayList<>();
    private final List<Vec3> velocities = new ArrayList<>();

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @BeforeEach void setup() {
        old = GodWandConfig.SERVER;
        GodWandConfig.SERVER = new GodWandConfig.Server();
        // Explicit overrides must survive default tuning.
        GodWandConfig.SERVER.enumaDamage = 64;
        GodWandConfig.SERVER.enumaFinalDamage = 240;
        world = mock(ServerLevel.class);
        caster = player();
        victim = player();
        entities.add(victim);
        var server = mock(MinecraftServer.class);
        when(world.getServer()).thenReturn(server);
        when(server.isPvpAllowed()).thenReturn(true);
        when(caster.canHarmPlayer(victim)).thenReturn(true);
        when(caster.getEyePosition()).thenReturn(Vec3.ZERO);
        when(caster.position()).thenReturn(Vec3.ZERO);
        var sources = mock(DamageSources.class);
        var source = mock(DamageSource.class);
        when(world.damageSources()).thenReturn(sources);
        when(sources.indirectMagic(caster,caster)).thenReturn(source);
        when(source.getEntity()).thenReturn(caster);
        when(victim.hurt(eq(source),anyFloat())).thenAnswer(call -> hits.add(call.getArgument(1)));
        doAnswer(call -> velocities.add(call.getArgument(0))).when(victim).setDeltaMovement(any(Vec3.class));
        when(world.getEntitiesOfClass(eq(LivingEntity.class),any(AABB.class),any())).thenAnswer(call -> {
            Predicate<LivingEntity> filter = call.getArgument(2);
            AABB bounds = call.getArgument(1);
            return entities.stream().filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast)
                    .filter(e -> bounds.intersects(e.getBoundingBox())).filter(filter).toList();
        });
        when(world.getEntities(nullable(Entity.class),any(AABB.class),any())).thenAnswer(call -> {
            Predicate<Entity> filter = call.getArgument(2);
            AABB bounds = call.getArgument(1);
            return entities.stream().filter(e -> bounds.intersects(e.getBoundingBox())).filter(filter).toList();
        });
    }

    private ServerPlayer player() {
        var p = mock(ServerPlayer.class);
        when(p.level()).thenReturn(world);
        when(p.getUUID()).thenReturn(UUID.randomUUID());
        when(p.isAlive()).thenReturn(true);
        when(p.isPushable()).thenReturn(true);
        when(p.getBoundingBox()).thenReturn(new AABB(1,0,16,2,1,17));
        when(p.getDeltaMovement()).thenReturn(Vec3.ZERO);
        return p;
    }

    @AfterEach void restore() {
        GodWandConfig.SERVER = old;
        EaCombat.setTargetHook((p,t) -> true);
    }

    @Test void firstHitTenTickCadenceAndOneBurst() {
        var attack = new EaCombat();
        attack.tick(world,caster,geo,4);
        assertTrue(hits.isEmpty());
        // The first hit lands on the tick the travelling front reaches the victim.
        int first = 5;
        for (; hits.isEmpty(); first++) {
            assertTrue(first <= 3 + EaGeometry.TRAVEL);
            attack.tick(world,caster,geo,first);
        }
        first--;
        assertEquals(List.of(64f), hits);
        int last = EaClock.COLLAPSE-1;
        for (int age=first+1; age<=last; age++) attack.tick(world,caster,geo,age);
        assertEquals(1 + (last-first)/10, hits.size());
        assertEquals(last+1-first, velocities.size());
        assertTrue(velocities.get(0).x < 0 && velocities.get(0).z > 0);
        int b = EaClock.BURST;
        for (int age : new int[]{last+1,b-1,b,b,b+1,EaClock.FINISH}) attack.tick(world,caster,geo,age);
        assertEquals(2 + (last-first)/10, hits.size());
        assertEquals(240f,hits.get(hits.size()-1));
        assertTrue(velocities.get(last+1-first).x > 0);
    }

    @Test void chargeIsFiniteAndDoesNotHurt() {
        when(victim.getBoundingBox()).thenReturn(new AABB(3,0,1,4,1,2));
        for (int age : new int[]{60,100,293,294,353,354,360,10000}) EaCombat.charge(world,caster,age);
        assertEquals(2,velocities.size());
        assertTrue(velocities.get(0).x < 0);
        assertTrue(hits.isEmpty());
    }

    @Test void playerProtectionAndRoomVetoPreventDamageAndForces() {
        var attack = new EaCombat();
        GodWandConfig.SERVER.pvp = false;
        attack.tick(world,caster,geo,10);
        GodWandConfig.SERVER.pvp = true;
        when(victim.isCreative()).thenReturn(true);
        attack.tick(world,caster,geo,21);
        when(victim.isCreative()).thenReturn(false);
        when(victim.isSpectator()).thenReturn(true);
        attack.tick(world,caster,geo,31);
        when(victim.isSpectator()).thenReturn(false);
        EaCombat.setTargetHook((p,t) -> false);
        attack.tick(world,caster,geo,41);
        EaCombat.setTargetHook((p,t) -> true);
        when(victim.isInvulnerable()).thenReturn(true);
        attack.tick(world,caster,geo,51);
        assertTrue(hits.isEmpty());
        assertTrue(velocities.isEmpty());
    }

    @Test void rejectedDamageDoesNotLeakMotionAndBurstRechecksPosition() {
        var attack = new EaCombat();
        doReturn(false).when(victim).hurt(any(),anyFloat());
        attack.tick(world,caster,geo,8);
        attack.tick(world,caster,geo,9);
        when(victim.getBoundingBox()).thenReturn(new AABB(-1,0,201,1,2,202));
        attack.tick(world,caster,geo,86);
        verify(victim,times(1)).hurt(any(),anyFloat());
        assertTrue(velocities.isEmpty());
    }

    public abstract static class Part extends Entity {
        protected Part() { super(null,null); }
        public abstract LivingEntity getParent();
    }

    @Test void crossingPartsOutsideRootBoxCountOnlyOnce() {
        when(victim.getBoundingBox()).thenReturn(new AABB(-1,0,201,1,2,202));
        for (int i=0;i<2;i++) {
            Part part = mock(Part.class);
            when(part.getParent()).thenReturn(victim);
            when(part.isAlive()).thenReturn(true);
            when(part.getBoundingBox()).thenReturn(new AABB(-1,0,199,1,1,200));
            entities.add(part);
        }
        new EaCombat().tick(world,caster,geo,63);
        assertEquals(List.of(64f),hits);
    }
}
