package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.item.GodWandItem;
import net.godwand.test.TestNetworkHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** One player with a wand in an empty world, and an addon that logs, denies or changes cooldowns on demand. */
public abstract class SpellMoveFixture {
    protected static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    protected final List<SpellCast> asked = new ArrayList<>(), events = new ArrayList<>();
    protected final List<GodWandSkill> old = new ArrayList<>();
    protected final long[] now = {1000};
    protected boolean deny;
    protected ServerLevel world;
    protected ServerPlayer player;
    protected ItemStack wand;
    protected MockedStatic<GodWandItem> modes;
    protected MockedStatic<SkillCooldowns> cooldowns;
    private final CastCheck check = (who, cast) -> {
        asked.add(cast);
        return deny ? CastCheck.Result.deny() : CastCheck.Result.allow();
    };
    private final SpellCastListener listener = (who, cast) -> events.add(cast);
    private final GodWandApi.SkillCastListener oldListener = (level, caster, skill, target) -> old.add(skill);
    private CooldownModifier modifier;

    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @BeforeEach void addon() {
        TestNetworkHelper.clear();
        world = mock(ServerLevel.class);
        when(world.getGameTime()).thenAnswer(i -> now[0]);
        when(world.dimension()).thenReturn(Level.OVERWORLD);
        when(world.getRandom()).thenReturn(RandomSource.create(1));
        when(world.addFreshEntity(any())).thenReturn(true);
        var chunks = mock(net.minecraft.server.level.ServerChunkCache.class);
        when(world.getChunkSource()).thenReturn(chunks);
        var dimension = mock(net.minecraft.world.level.dimension.DimensionType.class);
        when(world.dimensionType()).thenReturn(dimension);
        wand = mock(ItemStack.class);
        when(wand.getItem()).thenReturn(mock(GodWandItem.class));
        player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(player.level()).thenReturn(world);
        when(player.serverLevel()).thenReturn(world);
        when(player.isAlive()).thenReturn(true);
        when(player.position()).thenReturn(Vec3.ZERO);
        when(player.getEyePosition()).thenReturn(new Vec3(0, 1.6, 0));
        when(player.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
        when(player.getViewVector(anyFloat())).thenReturn(new Vec3(0, 0, 1));
        when(player.getDeltaMovement()).thenReturn(Vec3.ZERO);
        when(player.getBoundingBox()).thenReturn(new AABB(-.3, 0, -.3, .3, 1.8, .3));
        when(player.blockPosition()).thenReturn(net.minecraft.core.BlockPos.ZERO);
        when(player.getItemInHand(any())).thenReturn(wand);
        when(player.getMainHandItem()).thenReturn(wand);
        when(player.getOffhandItem()).thenReturn(ItemStack.EMPTY);
        when(player.getAbilities()).thenReturn(new Abilities());
        modes = mockStatic(GodWandItem.class);
        cooldowns = mockStatic(SkillCooldowns.class);
        cooldowns.when(() -> SkillCooldowns.ready(any(), anyInt())).thenReturn(true);
        GodWandApi.registerCastCheck(check);
        GodWandApi.registerSpellCastListener(listener);
        GodWandApi.registerCastListener(oldListener);
    }

    @AfterEach void noAddon() {
        GodWandApi.unregisterCastCheck(check);
        GodWandApi.unregisterSpellCastListener(listener);
        GodWandApi.unregisterCastListener(oldListener);
        GodWandApi.unregisterCooldownModifier(modifier);
        modes.close();
        cooldowns.close();
    }

    protected void selected(int mode) { modes.when(() -> GodWandItem.getSkillMode(any())).thenReturn(mode); }
    protected void cooldownsBecome(int ticks) {
        GodWandApi.registerCooldownModifier(modifier = (who, move, configured) -> ticks);
    }
    /** Asked once and announced once, with the same cast. */
    protected SpellCast committed(SpellMove move) {
        assertEquals(1, asked.size(), () -> "asked: " + asked);
        assertEquals(asked, events);
        assertEquals(move, events.get(0).move());
        assertEquals(move.skill(), events.get(0).skill());
        return events.get(0);
    }
    protected void refused(SpellMove move) {
        assertEquals(List.of(move), asked.stream().map(SpellCast::move).toList());
        assertEquals(List.of(), events);
        assertEquals(List.of(), old);
        noCooldown();
    }
    protected void noCooldown() { cooldowns.verify(() -> SkillCooldowns.start(any(), anyInt(), anyInt()), never()); }
    protected void cooldown(int slot, int ticks) { cooldowns.verify(() -> SkillCooldowns.start(player, slot, ticks)); }
    protected <T> List<T> sent(Class<T> payload) {
        return TestNetworkHelper.SENT.stream().map(TestNetworkHelper.Sent::payload).filter(payload::isInstance).map(payload::cast).toList();
    }
}
