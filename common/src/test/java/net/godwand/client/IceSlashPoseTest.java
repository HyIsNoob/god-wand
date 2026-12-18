package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceSlashPoseTest {
    @org.junit.jupiter.api.Test void glideReturnsAfterSheathing() {
        var pose=net.godwand.api.client.GodWandClientApi.CastPose.ICE_DOMAIN_SLASH;
        for(int age:new int[]{10,25,48,68}){
            var attack=new net.godwand.api.client.GodWandClientApi.EntityCastState(null,pose,age<20?0:age<46?1:2,age,true,false);
            org.junit.jupiter.api.Assertions.assertEquals(age==68?1f:0f,BlockDominionPose.flightWeight(attack),.001f);
        }
    }

    @Test
    void theBladeIsSheathedThenCrossesTheFrontAtTheCutThenClicksHome() {
        var ready = IceSlashPose.rig(10);
        assertEquals(1.0, ready.blade().dot(IceSlashPose.SHEATH), 1e-6, "readied: in the sheath");
        var cut = IceSlashPose.rig(IceDomainSequence.SLASH_CUT);
        assertTrue(cut.blade().z > 0.95, "at the cut it points straight ahead: " + cut.blade());
        var after = IceSlashPose.rig(IceDomainSequence.SLASH_CUT + 4);
        assertTrue(after.blade().x > 0.7, "followed through to the right: " + after.blade());
        var home = IceSlashPose.rig(IceDomainSequence.SLASH_CLICK + 1);
        assertEquals(1.0, home.blade().dot(IceSlashPose.SHEATH), 1e-6, "clicked home");
        assertEquals(ready.hand().x, home.hand().x, 0.02);
    }

    @Test
    void handsStayAtArmsLengthAndTheSwingNeverJumps() {
        Vec3 prevHand = null, prevBlade = null;
        for (double t = 0; t <= IceDomainSequence.SLASH_CLICK + 30; t += 0.05) {
            var r = IceSlashPose.rig(t);
            assertEquals(IceSlashPose.ARM, r.hand().distanceTo(IceSlashPose.shoulder(true)), 1e-6);
            assertEquals(IceSlashPose.ARM, r.left().distanceTo(IceSlashPose.shoulder(false)), 1e-6);
            if (prevHand != null) {
                assertTrue(r.hand().distanceTo(prevHand) < 0.2, "hand jumped at t=" + t);
                assertTrue(r.blade().distanceTo(prevBlade) < 0.6, "blade jumped at t=" + t);
            }
            prevHand = r.hand();
            prevBlade = r.blade();
        }
    }

    @Test
    void anArmPointedStraightAheadIsRaisedLevel() {
        var arm = new net.minecraft.client.model.geom.ModelPart(java.util.List.of(), java.util.Map.of());
        IceSlashPose.point(arm, new Vec3(0, 0, 1), 1f);
        assertEquals(-Math.PI / 2, arm.xRot, 1e-5);
        assertEquals(0, arm.yRot, 1e-5);
    }
}
