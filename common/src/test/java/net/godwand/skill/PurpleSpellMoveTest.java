package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.network.BlueRedPayload;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Blue, Red and everything they make together. */
class PurpleSpellMoveTest extends SpellMoveFixture {
    private static final int BLUE_SLOT = GodWandItem.MODE_BLUE_RED, RED_SLOT = SkillCooldownState.RED_SLOT;
    private final List<Integer> kinds = new ArrayList<>();
    private GodWandConfig.Server previous;

    @BeforeEach void setUp() {
        previous = GodWandConfig.SERVER;
        GodWandConfig.SERVER = new GodWandConfig.Server();
        GodWandConfig.SERVER.blueTerrainDamage = GodWandConfig.SERVER.purpleTerrainDamage = GodWandConfig.SERVER.redTerrainDamage = false;
        selected(GodWandItem.MODE_BLUE_RED);
        var chunks = mock(ServerChunkCache.class);
        when(world.getChunkSource()).thenReturn(chunks);
        var chunk = mock(net.minecraft.world.level.chunk.LevelChunk.class);
        when(chunks.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);
        BlueRedManager.clearAll();
        BlueRedManager.sender = (level, pos, payload) -> kinds.add(((BlueRedPayload) payload).kind());
        BlueRedManager.finder = (level, box) -> List.of();
    }
    @AfterEach void restore() { BlueRedManager.clearAll(); GodWandConfig.SERVER = previous; }

    private void ticks(int n) { for (int i = 0; i < n; i++) BlueRedManager.tick(world); }
    private long count(int kind) { return kinds.stream().filter(k -> k == kind).count(); }
    private void fireRed(int held) {
        assertTrue(BlueRedManager.beginRed(player));
        BlueRedManager.chargeTick(player, held);
        BlueRedManager.releaseRed(player);
    }
    private void forget() { asked.clear(); events.clear(); old.clear(); cooldowns.clearInvocations(); }

    @Test void blueCommitsAfterTheInputGrace() {
        BlueRedManager.input(player, true);
        ticks(BlueRedRules.INPUT_GRACE - 1);
        assertTrue(asked.isEmpty());
        ticks(20);
        committed(SpellMove.BLUE);
        assertEquals(List.of(GodWandSkill.PURPLE), old);
        cooldownsBecome(0);
        BlueRedManager.input(player, false);
        cooldown(BLUE_SLOT, 0);
    }

    @Test void deniedBlueVanishes() {
        BlueRedManager.input(player, true);
        deny = true;
        ticks(20);
        refused(SpellMove.BLUE);
        assertTrue(BlueRedManager.blues(world).isEmpty());
        assertEquals(1, count(BlueRedPayload.BLUE_GONE));
    }

    @Test void redCommitsWhenLetGo() {
        cooldownsBecome(11);
        fireRed(GodWandConfig.SERVER.redChargeTicks);
        assertEquals(1, committed(SpellMove.RED).charge(), 1e-6);
        assertEquals(1, old.size());
        cooldown(RED_SLOT, 11);
    }

    @Test void deniedRedIsCalledOff() {
        deny = true;
        fireRed(GodWandConfig.SERVER.redChargeTicks);
        refused(SpellMove.RED);
        assertEquals(1, count(BlueRedPayload.RED_CANCEL));
        assertEquals(0, count(BlueRedPayload.RED_FIRE));
        BlueRedManager.releaseRed(player);
        assertEquals(1, asked.size(), "it is gone, not still charging");
    }

    private void formShot(int ticks) {
        BlueRedManager.input(player, true);
        BlueRedManager.beginRed(player);
        ticks(ticks);
        assertTrue(asked.isEmpty(), "gathering is free");
    }

    @Test void hollowPurpleKeepsItsTenTicksWhateverTheModifierSays() {
        formShot(BlueRedRules.SHOT_FORM);
        cooldownsBecome(0);
        BlueRedManager.releaseRed(player);
        assertEquals(1, committed(SpellMove.HOLLOW_PURPLE).charge(), 1e-6);
        assertEquals(1, old.size());
        cooldown(BLUE_SLOT, 10);
        cooldown(RED_SLOT, 10);
    }

    @Test void deniedHollowPurpleCostsNotEvenItsBlue() {
        BlueRedManager.input(player, true);
        ticks(BlueRedRules.INPUT_GRACE + 2);
        BlueRedManager.beginRed(player);
        ticks(BlueRedRules.SHOT_FORM);
        forget();
        deny = true;
        BlueRedManager.releaseRed(player);
        refused(SpellMove.HOLLOW_PURPLE);
        assertEquals(1, count(BlueRedPayload.SHOT_END));
        assertNull(BlueRedManager.shotOf(player));
    }

    /** Another player's Blue, 30 blocks ahead, waiting for the player's Red. */
    private ServerPlayer blueOwner(boolean ready) {
        var owner = mock(ServerPlayer.class);
        when(owner.getUUID()).thenReturn(UUID.randomUUID());
        when(owner.getId()).thenReturn(9);
        when(owner.level()).thenReturn(world);
        when(owner.serverLevel()).thenReturn(world);
        when(owner.isAlive()).thenReturn(true);
        when(owner.getMainHandItem()).thenReturn(wand);
        when(owner.getEyePosition()).thenReturn(new Vec3(0, 1.6, 30));
        when(owner.getLookAngle()).thenReturn(new Vec3(0, 0, -1));
        when(owner.position()).thenReturn(new Vec3(0, 0, 30));
        BlueRedManager.input(owner, true);
        ticks(BlueRedRules.INPUT_GRACE);
        if (ready) BlueRedManager.blues(world).get(0).state = BlueRedRules.BlueState.READY;
        return owner;
    }

    private void collide(boolean ready, boolean denied, SpellMove move) {
        var owner = blueOwner(ready);
        var who = new ArrayList<ServerPlayer>();
        CastCheck watch = (p, cast) -> { if (cast.move() == move) who.add(p); return CastCheck.Result.allow(); };
        GodWandApi.registerCastCheck(watch);
        try {
            fireRed(GodWandConfig.SERVER.redChargeTicks);
            forget();
            deny = denied;
            cooldownsBecome(4);
            ticks(60);
            assertEquals(denied ? List.of() : List.of(owner), who, "the owner of the Blue is asked");
        } finally { GodWandApi.unregisterCastCheck(watch); }
    }

    @Test void theNukeIsCastByTheOwnerOfTheBlue() {
        collide(true, false, SpellMove.HOLLOW_NUKE);
        committed(SpellMove.HOLLOW_NUKE);
        assertEquals(List.of(), old, "the old listener never heard of it");
        assertEquals(1, count(BlueRedPayload.PURPLE));
        cooldown(BLUE_SLOT, 4);
        cooldown(RED_SLOT, 4);
    }

    @Test void aDeniedNukeLetsRedFlyOnAndAsksOnce() {
        collide(true, true, SpellMove.HOLLOW_NUKE);
        refused(SpellMove.HOLLOW_NUKE);
        assertEquals(0, count(BlueRedPayload.PURPLE));
        assertEquals(1, count(BlueRedPayload.RED_END), "Red ends at its own range");
        assertEquals(1, BlueRedManager.blues(world).size(), "the Blue stays");
    }

    @Test void theSmallPurpleIsAskedTheSameWay() {
        collide(false, false, SpellMove.SMALL_PURPLE);
        committed(SpellMove.SMALL_PURPLE);
        assertEquals(1, count(BlueRedPayload.PURPLE_SMALL));
        cooldown(BLUE_SLOT, 4);
    }

    @Test void aDeniedSmallPurpleLetsRedFlyOn() {
        collide(false, true, SpellMove.SMALL_PURPLE);
        refused(SpellMove.SMALL_PURPLE);
        assertEquals(0, count(BlueRedPayload.PURPLE_SMALL));
        assertEquals(1, count(BlueRedPayload.RED_END));
    }
}
