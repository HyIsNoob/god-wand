package net.godwand.neoforge.voidsky;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HorizonTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap(){
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }
    @Test void stunExpiresAfterOneHundredTicks(){
        var mob=mock(net.minecraft.world.entity.Mob.class);
        var level=mock(net.minecraft.server.level.ServerLevel.class);
        when(mob.level()).thenReturn(level);
        when(level.getGameTime()).thenReturn(30L,129L,130L);
        VoidDomain.stun(mob);
        assertTrue(VoidDomain.locked(mob));
        assertFalse(VoidDomain.locked(mob));
    }

    @Test void inverseClipEyeRemovesBobbingForBothDepthConventions(){
        for(boolean reverse:new boolean[]{false,true}){
            var projection=new org.joml.Matrix4f().perspective(1.2f,1.77f,reverse?512f:.05f,reverse?.05f:512f,reverse);
            var unclip=projection.translate(.04f,-.09f,0).invert();
            var eye=unclip.getColumn(2,new org.joml.Vector4f());
            eye.div(eye.w);
            assertEquals(-.04f,eye.x,.0001f);
            assertEquals(.09f,eye.y,.0001f);
            var hit=unclip.transform(new org.joml.Vector4f(0,0,.5f,1));
            hit.div(hit.w).sub(eye);
            assertEquals(0f,hit.x,.0001f);
            assertEquals(0f,hit.y,.0001f);
            assertTrue(hit.z<0);
        }
    }

    @Test void livingNpcCanEnterButArmorStandCannot(){
        var npc=mock(net.minecraft.world.entity.LivingEntity.class);
        when(npc.isAlive()).thenReturn(true);
        assertTrue(HorizonRoom.eligible(npc));
        when(npc.isSpectator()).thenReturn(true);
        assertFalse(HorizonRoom.eligible(npc));
        var stand=mock(net.minecraft.world.entity.decoration.ArmorStand.class);
        when(stand.isAlive()).thenReturn(true);
        assertFalse(HorizonRoom.eligible(stand));
    }

    @Test void recallOnlyTridents(){
        Projectile p=mock(Projectile.class,withSettings().extraInterfaces(VoidDomain.Returnable.class));
        assertTrue(VoidDomain.recall(p));
        verify((VoidDomain.Returnable)p).godwand$recall();
        verify(p).setDeltaMovement(Vec3.ZERO);
        verify(p,never()).discard();
        assertFalse(VoidDomain.recall(mock(Projectile.class)));
    }
}
