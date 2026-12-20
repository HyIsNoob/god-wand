package net.godwand.neoforge.client.crimson;

import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.godwand.neoforge.crimson.CrimsonNet.Kind;
import net.godwand.skill.KiServer;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KiClientTest {
    private static KiClient.Cue sphere(int age) {
        return new KiClient.Cue(new Fx(Kind.KI_BOMB, 42, new Vec3(2, 30, -3),
                new Vec3(2, 0, 80), 0, 20, KiServer.BOMB_IMPACT, age, KiServer.BOMB_THROW));
    }

    @Test void joiningMidFlightKeepsTheClockAndSeed() {
        var live = sphere(0);
        var replay = sphere(207);
        assertEquals(live.seed, replay.seed);
        assertEquals(207.5, replay.age(.5f));
        assertEquals(KiClient.bombAt(live, 207.5), KiClient.bombAt(replay, replay.age(.5f)));
    }

    @Test void sphereGrowsThenReachesTheMarkedTargetWithoutOvershoot() {
        var c = sphere(0);
        for (int t = 1; t <= KiServer.BOMB_THROW; t++) {
            assertTrue(KiClient.bombRadius(t) >= KiClient.bombRadius(t - 1));
        }
        assertEquals(KiServer.BOMB_SPHERE, KiClient.bombRadius(KiServer.BOMB_THROW), 1e-6);
        assertEquals(c.f.pos(), KiClient.bombAt(c, KiServer.BOMB_THROW));
        assertTrue(KiClient.bombAt(c, KiServer.BOMB_THROW - .01).distanceTo(c.f.pos()) < .001);
        double last = c.f.pos().distanceTo(c.f.look());
        for (int t = KiServer.BOMB_THROW + 1; t <= KiServer.BOMB_IMPACT; t++) {
            double distance = KiClient.bombAt(c, t).distanceTo(c.f.look());
            assertTrue(distance < last);
            last = distance;
        }
        assertEquals(0, last, 1e-6);
        assertEquals(c.f.look(), KiClient.bombAt(c, KiServer.BOMB_IMPACT + 10));
    }

    @Test void wakeLagsThenSettlesAndResetsOnTeleport() {
        var trail = new KiClient.Trail();
        trail.advance(Vec3.ZERO, true);
        Vec3 step = new Vec3(.25, 0, 0);
        trail.advance(step, true);
        assertEquals(Vec3.ZERO, trail.offset(0));
        assertTrue(trail.offset(.5f).x < 0);
        var moving = trail.offset(1);
        trail.advance(step, true);
        assertEquals(moving, trail.offset(0));
        assertTrue(trail.offset(1).x > moving.x);
        for (int tick = 0; tick < 20; tick++) trail.advance(step, true);
        assertTrue(trail.offset(1).length() < .001);
        trail.advance(new Vec3(40, 10, 0), true);
        assertEquals(Vec3.ZERO, trail.offset(.5f));
    }

    @Test void landingPulseRequiresDescentAndDecays() {
        var trail = new KiClient.Trail();
        trail.advance(Vec3.ZERO, true);
        trail.advance(new Vec3(0, .4, 0), false);
        assertTrue(trail.offset(1).y < 0);
        trail.advance(new Vec3(0, .2, 0), false);
        assertEquals(0, trail.landing);
        trail.advance(Vec3.ZERO, true);
        assertEquals(1, trail.landing);
        trail.advance(Vec3.ZERO, true);
        assertTrue(trail.landing > 0 && trail.landing < 1);
    }
}
