package net.godwand.skill;

import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class BlockDominionCutsceneEscapeTest {
    @Test void releasedCutsceneUnlocksWingsWhilePreservingInvulnerability() {
        ServerPlayer player = mock(ServerPlayer.class);
        try (MockedStatic<AtomicManager> atomic = mockStatic(AtomicManager.class);
             MockedStatic<FugaManager> fuga = mockStatic(FugaManager.class);
             MockedStatic<SilentGateManager> gate = mockStatic(SilentGateManager.class);
             MockedStatic<SwordRainManager> sword = mockStatic(SwordRainManager.class);
             MockedStatic<BlueRedManager> blueRed = mockStatic(BlueRedManager.class)) {
            blueRed.when(() -> BlueRedManager.movementLocked(player)).thenReturn(true);
            blueRed.when(() -> BlueRedManager.invulnerable(player)).thenReturn(true);
            assertTrue(BlockDominionManager.inCutscene(player));
            assertTrue(BlockDominionManager.isSkillInvulnerable(player));

            blueRed.when(() -> BlueRedManager.movementLocked(player)).thenReturn(false);
            assertFalse(BlockDominionManager.inCutscene(player),
                    "once cutscene movement is released early, Block Dominion wings must not remain hidden");
            assertTrue(BlockDominionManager.isSkillInvulnerable(player),
                    "skill invulnerability must stay intact so shield charges are not wasted");
        }
    }
}
