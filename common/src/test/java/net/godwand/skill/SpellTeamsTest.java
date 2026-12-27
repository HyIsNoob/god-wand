package net.godwand.skill;

import net.godwand.config.GodWandConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SpellTeamsTest {
    @Test void friendlyFireAndLiveTeamChanges() {
        var cfg = GodWandConfig.SERVER;
        boolean old = cfg.protectTeammates, pvp = cfg.pvp;
        try {
            assertTrue(new GodWandConfig.Server().protectTeammates);
            var caster = mock(ServerPlayer.class);
            var victim = mock(ServerPlayer.class);
            var team = mock(PlayerTeam.class);
            when(caster.getUUID()).thenReturn(java.util.UUID.randomUUID());
            when(victim.getUUID()).thenReturn(java.util.UUID.randomUUID());
            when(victim.isAlive()).thenReturn(true);
            cfg.pvp = cfg.protectTeammates = true;
            assertTrue(SpellDamage.affects(victim, caster));
            when(caster.getTeam()).thenReturn(team);
            when(victim.getTeam()).thenReturn(team);
            when(team.isAllowFriendlyFire()).thenReturn(true);
            assertFalse(SpellDamage.affects(victim, caster));
            assertFalse(SilentGateTargets.eligible(victim, caster, "all"));
            assertFalse(IceDomainManager.eligible(victim, caster));
            cfg.protectTeammates = false;
            assertTrue(SpellDamage.affects(victim, caster));
            assertTrue(SilentGateTargets.eligible(victim, caster, "all"));
            when(team.isAllowFriendlyFire()).thenReturn(false);
            assertFalse(SpellDamage.affects(victim, caster));
            cfg.protectTeammates = true;
            when(victim.getTeam()).thenReturn(mock(PlayerTeam.class));
            assertTrue(SpellDamage.affects(victim, caster));
            cfg.pvp = false;
            assertFalse(SpellDamage.affects(victim, caster));
            assertFalse(SilentGateTargets.eligible(victim, caster, "all"));
        } finally {
            cfg.protectTeammates = old;
            cfg.pvp = pvp;
        }
    }
}
