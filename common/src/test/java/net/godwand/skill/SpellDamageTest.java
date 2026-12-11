package net.godwand.skill;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SpellDamageTest {
    /** Owner, 2026-11-20: spells must never hurt what the server spared (pets, villagers, named mobs, other players with PvP off). */
    @Test void targetFilterSparesWhatTheServerProtects() {
        var cfg = net.godwand.config.GodWandConfig.SERVER;
        String mode = cfg.spellTargets; boolean pvp = cfg.pvp;
        try {
            var caster = mock(Player.class);
            var pet = mock(net.minecraft.world.entity.animal.Wolf.class);
            when(pet.getOwnerUUID()).thenReturn(java.util.UUID.randomUUID());
            var leashed = mock(net.minecraft.world.entity.animal.Cow.class);
            when(leashed.isLeashed()).thenReturn(true);
            var named = mock(net.minecraft.world.entity.animal.Cow.class);
            when(named.hasCustomName()).thenReturn(true);
            var cow = mock(net.minecraft.world.entity.animal.Cow.class);
            var villager = mock(net.minecraft.world.entity.npc.Villager.class);
            var zombie = mock(net.minecraft.world.entity.monster.Zombie.class);
            var friend = mock(Player.class);

            cfg.spellTargets = "no_pets";
            assertFalse(SpellDamage.affects(pet, caster), "a tamed pet");
            assertFalse(SpellDamage.affects(leashed, caster), "a leashed mob");
            assertTrue(SpellDamage.affects(named, caster), "named mobs (including modded elites/bosses) take damage");
            assertTrue(SpellDamage.affects(villager, caster), "owner, 2026-11-20: villagers are fair game");
            assertTrue(SpellDamage.affects(cow, caster), "a wild animal");
            assertTrue(SpellDamage.affects(zombie, caster), "a monster");

            cfg.spellTargets = "hostile";
            assertFalse(SpellDamage.affects(cow, caster), "hostile only: no animals");
            assertTrue(SpellDamage.affects(zombie, caster));

            cfg.spellTargets = "all";
            assertTrue(SpellDamage.affects(pet, caster));

            cfg.pvp = false;
            assertFalse(SpellDamage.affects(friend, caster), "PvP off");
            assertFalse(SpellDamage.affects(caster, caster), "never the caster");
        } finally { cfg.spellTargets = mode; cfg.pvp = pvp; }
    }

    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
    }
    @Test void zeroAndInvalidDamageNeverTriggersBossMechanics() {
        var mob=mock(Mob.class);var source=mock(DamageSource.class);
        assertFalse(SpellDamage.hurt(mob,source,0));
        assertFalse(SpellDamage.hurt(mob,source,-1));
        assertFalse(SpellDamage.hurt(mob,source,Float.NaN));
        assertFalse(SpellDamage.hurt(mob,source,Float.POSITIVE_INFINITY));
        verifyNoInteractions(mob,source);
    }
    @Test void playerDamageStillUsesTheOriginalProtectionAndDamageRules() {
        var player=mock(Player.class);var source=mock(DamageSource.class);
        when(player.hurt(source,25)).thenReturn(false);
        assertFalse(SpellDamage.hurt(player,source,25));
        verify(player).hurt(source,25);
    }

    @SuppressWarnings("unchecked")
    private static net.minecraft.core.Holder.Reference<net.minecraft.world.damagesource.DamageType> installType(ServerLevel world) {
        var access=mock(net.minecraft.core.RegistryAccess.class);
        net.minecraft.core.Registry<net.minecraft.world.damagesource.DamageType> registry=mock(net.minecraft.core.Registry.class);
        net.minecraft.core.Holder.Reference<net.minecraft.world.damagesource.DamageType> type=mock(net.minecraft.core.Holder.Reference.class);
        when(world.registryAccess()).thenReturn(access);
        when(access.registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)).thenReturn(registry);
        when(registry.getHolderOrThrow(SpellDamage.TYPE)).thenReturn(type);
        when(type.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)).thenReturn(true);
        return type;
    }
    @Test void bossGetsTheConfiguredAmountWithBypassTagAndPlayerAttribution() {
        var world=mock(ServerLevel.class);var boss=mock(Mob.class);
        var caster=mock(Player.class);var original=mock(DamageSource.class);var type=installType(world);
        when(boss.level()).thenReturn(world);when(original.getDirectEntity()).thenReturn(caster);when(original.getEntity()).thenReturn(caster);
        when(boss.hurt(any(),anyFloat())).thenAnswer(call -> {
            var source=call.getArgument(0,DamageSource.class);
            assertSame(type,source.typeHolder());assertSame(caster,source.getEntity());assertSame(caster,source.getDirectEntity());
            assertEquals(9999f,call.getArgument(1,Float.class));
            return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
        });
        assertTrue(SpellDamage.hurt(boss,original,9999));
        assertFalse(SpellDamage.hurt(boss,original,0));
        verify(boss,times(1)).hurt(any(),anyFloat());
    }
    @Test void enderDragonIsDamagedThroughItsPartInsteadOfItsRejectingParentHook() {
        var world=mock(ServerLevel.class);installType(world);
        var dragon=mock(net.minecraft.world.entity.boss.enderdragon.EnderDragon.class);when(dragon.level()).thenReturn(world);
        when(dragon.hurt(isNull(net.minecraft.world.entity.boss.EnderDragonPart.class),any(),eq(70f))).thenReturn(true);
        assertTrue(SpellDamage.hurt(dragon,mock(DamageSource.class),70));
        verify(dragon,never()).hurt(any(DamageSource.class),anyFloat());
    }
    public abstract static class AmountWorm extends net.minecraft.world.entity.Entity {
        protected AmountWorm(){super(null,null);}
        public abstract void blastHit(int amount);
    }
    public abstract static class LegacyWorm extends net.minecraft.world.entity.Entity {
        protected LegacyWorm(){super(null,null);}
        public abstract void blastHit();
    }
    @Test void nonLivingSandwormUsesEitherPublicBlastApiAndDeduplicatesBodySegments() {
        var world=mock(ServerLevel.class);var source=mock(DamageSource.class);
        var modern=mock(AmountWorm.class);when(modern.getUUID()).thenReturn(java.util.UUID.randomUUID());
        var first=mock(net.jelly.sandworm_mod.entity.IK.worm.WormSegment.class);
        var second=mock(net.jelly.sandworm_mod.entity.IK.worm.WormSegment.class);
        when(first.getOwner()).thenReturn(modern);when(second.getOwner()).thenReturn(modern);
        when(world.getEntities(isNull(net.minecraft.world.entity.Entity.class),any(net.minecraft.world.phys.AABB.class),any())).thenReturn(java.util.List.of(first,second));
        SpellDamage.hurtExtras(world,new net.minecraft.world.phys.AABB(0,0,0,10,10,10),source,e -> 9999);
        verify(modern,times(1)).blastHit(9999);
        var legacy=mock(LegacyWorm.class);when(first.getOwner()).thenReturn(legacy);
        assertTrue(SpellDamage.hurt(first,source,50));verify(legacy).blastHit();
        clearInvocations(legacy);assertFalse(SpellDamage.hurt(first,source,0));verifyNoInteractions(legacy);
    }
    @Test void releasePortsKeepTheBossDamageTypeAndTagsButDoNotRemoveVanillaHitCooldown() throws Exception {
        var root=java.nio.file.Path.of("..").toAbsolutePath().normalize();
        var common=root.resolve("common/src/main/resources/data");
        for(String port:new String[]{"fabric-1.20.1","forge-1.20.1"}) {
            var resources=root.resolve("build/shared/"+port+"/src/main/resources/data");
            for(String path:new String[]{"godwand/damage_type/spell.json","minecraft/tags/damage_type/bypasses_invulnerability.json","cataclysm/tags/damage_type/block_self_regen.json"})
                assertEquals(java.nio.file.Files.readString(common.resolve(path)),java.nio.file.Files.readString(resources.resolve(path)),port+path);
            assertFalse(java.nio.file.Files.exists(resources.resolve("minecraft/tags/damage_type/bypasses_cooldown.json")));
        }
        var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(common.resolve("godwand/damage_type/spell.json")));
        assertNotNull(net.minecraft.world.damagesource.DamageType.DIRECT_CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,json).getOrThrow());
    }

    @Test void atomicRetriesARejectedHitAndCountsOnlyAnAcceptedHit() throws Exception {
        var world=mock(ServerLevel.class);installType(world);
        var caster=mock(net.minecraft.server.level.ServerPlayer.class);
        var wand=mock(net.minecraft.world.item.ItemStack.class);
        var boss=mock(Mob.class);var original=mock(DamageSource.class);
        when(caster.getUUID()).thenReturn(java.util.UUID.randomUUID());when(boss.getUUID()).thenReturn(java.util.UUID.randomUUID());
        when(caster.serverLevel()).thenReturn(world);when(caster.isAlive()).thenReturn(true);when(caster.isUsingItem()).thenReturn(true);
        when(caster.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND)).thenReturn(wand);
        when(caster.position()).thenReturn(net.minecraft.world.phys.Vec3.ZERO);
        when(boss.level()).thenReturn(world);when(boss.position()).thenReturn(net.minecraft.world.phys.Vec3.ZERO);when(boss.isAlive()).thenReturn(true);
        var sources=mock(net.minecraft.world.damagesource.DamageSources.class);when(world.damageSources()).thenReturn(sources);
        when(sources.indirectMagic(caster,caster)).thenReturn(original);
        when(world.getEntitiesOfClass(eq(net.minecraft.world.entity.LivingEntity.class),any(net.minecraft.world.phys.AABB.class),any())).thenReturn(java.util.List.of(boss));
        when(boss.hurt(any(),anyFloat())).thenReturn(false,true);
        var type=Class.forName("net.godwand.skill.AtomicManager$Task");
        var ctor=type.getDeclaredConstructor(net.minecraft.server.level.ServerPlayer.class,net.minecraft.world.InteractionHand.class);ctor.setAccessible(true);
        Object task=ctor.newInstance(caster,net.minecraft.world.InteractionHand.MAIN_HAND);
        for(String name:new String[]{"armed","exploded","movementReleased"}) {var field=type.getDeclaredField(name);field.setAccessible(true);field.setBoolean(task,true);}
        var release=type.getDeclaredField("releasedAt");release.setAccessible(true);release.setLong(task,0);
        var crater=type.getDeclaredField("crater");crater.setAccessible(true);crater.set(task,mock(AtomicCrater.class));
        var field=AtomicManager.class.getDeclaredField("TASKS");field.setAccessible(true);
        @SuppressWarnings("unchecked") var tasks=(java.util.Map<java.util.UUID,Object>)field.get(null);tasks.put(caster.getUUID(),task);
        try(var modes=mockStatic(net.godwand.item.GodWandItem.class)) {
            modes.when(() -> net.godwand.item.GodWandItem.getSkillMode(wand)).thenReturn(net.godwand.item.GodWandItem.MODE_ATOMIC);
            for(long tick:new long[]{14,15,16}) {when(world.getGameTime()).thenReturn(tick);AtomicManager.tick(world);}
            verify(boss,times(2)).hurt(any(),anyFloat());
        } finally {tasks.clear();}
    }

    public abstract static class MultipartBoss extends Mob {
        protected MultipartBoss() { super(null, null); }
        public abstract net.minecraft.world.entity.Entity[] getParts();
    }

    public abstract static class SubPartEntity extends net.minecraft.world.entity.Entity {
        protected SubPartEntity() { super(null, null); }
        public abstract net.minecraft.world.entity.Entity getParent();
    }

    @Test void hostileClassificationAndMultipartResolutionCatchModdedBosses() {
        var cfg = net.godwand.config.GodWandConfig.SERVER;
        String prevMode = cfg.spellTargets;
        try {
            cfg.spellTargets = "hostile";
            var caster = mock(Player.class);
            var moddedMob = mock(Mob.class);
            var giantBeast = mock(net.minecraft.world.entity.animal.Animal.class);
            when(giantBeast.getMaxHealth()).thenReturn(200f);
            var pig = mock(net.minecraft.world.entity.animal.Pig.class);
            when(pig.getMaxHealth()).thenReturn(10f);
            var golem = mock(net.minecraft.world.entity.animal.IronGolem.class);

            assertTrue(SpellDamage.affects(moddedMob, caster), "custom non-Enemy Mob bosses must be targeted");
            assertTrue(SpellDamage.affects(giantBeast, caster), "untamed high-HP boss animals must be targeted");
            assertFalse(SpellDamage.affects(pig, caster), "ordinary farm animals stay spared");
            assertFalse(SpellDamage.affects(golem, caster), "peaceful golems stay spared unless aggressive");
            when(golem.isAngry()).thenReturn(true);
            assertTrue(SpellDamage.affects(golem, caster), "aggressive golems take damage");

            var world = mock(ServerLevel.class);
            var type = installType(world);
            assertNotNull(type);
            var boss = mock(MultipartBoss.class);
            var headPart = mock(SubPartEntity.class);
            when(boss.level()).thenReturn(world);
            when(boss.isAlive()).thenReturn(true);
            when(boss.getParts()).thenReturn(new net.minecraft.world.entity.Entity[]{headPart});
            when(headPart.isAlive()).thenReturn(true);
            when(headPart.getParent()).thenReturn(boss);

            when(world.getEntitiesOfClass(eq(net.minecraft.world.entity.LivingEntity.class), any(), any()))
                    .thenReturn(java.util.List.of());
            when(world.getEntities(isNull(net.minecraft.world.entity.Entity.class), any(), any()))
                    .thenReturn(java.util.List.of(headPart));
            var found = SpellDamage.collectLivingTargets(world, new net.minecraft.world.phys.AABB(-5, -5, -5, 5, 5, 5), e -> true);
            assertEquals(java.util.List.of(boss), found);

            when(boss.hurt(any(), eq(500f))).thenReturn(false);
            when(headPart.hurt(any(), eq(500f))).thenReturn(true);
            assertTrue(SpellDamage.hurt(boss, mock(DamageSource.class), 500f),
                    "falls back to multipart getParts() when parent entity rejects direct hurt");

            when(boss.getBoundingBox()).thenReturn(new net.minecraft.world.phys.AABB(0, 0, 0, 10, 10, 10));
            when(boss.position()).thenReturn(new net.minecraft.world.phys.Vec3(5, 0, 5));
            assertEquals(0.0, SpellDamage.distanceToBox(boss, new net.minecraft.world.phys.Vec3(1, 5, 9)), 1e-6);
        } finally {
            cfg.spellTargets = prevMode;
        }
    }
}
