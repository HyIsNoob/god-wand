package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IceDomainCinematicTest {
    private static final Vec3 SITE = new Vec3(0, 64, 0);

    private static IceDomainCinematic.CastState state() {
        return new IceDomainCinematic.CastState(1, 100L, SITE, SITE, 0f, 48, 1200, 300, -1L);
    }

    private static Vec3 forward(AtomicCinematic.Pose pose) {
        double yaw = Math.toRadians(pose.yaw());
        double pitch = Math.toRadians(pose.pitch());
        double cp = Math.cos(pitch);
        return new Vec3(-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp).normalize();
    }

    @Test
    void shotsTileCutsceneTimeline() {
        var cuts = IceDomainCinematic.CUTS;
        assertEquals(10, cuts.size());
        assertEquals(0, cuts.get(0).t0());
        assertEquals(IceDomainSequence.CUTSCENE_TICKS, cuts.get(cuts.size() - 1).t1());
        for (int i = 1; i < cuts.size(); i++) {
            assertEquals(cuts.get(i - 1).t1(), cuts.get(i).t0(), cuts.get(i).name());
        }
    }

    @Test
    void cameraIsFiniteAndAboveGroundEverywhere() {
        var s = state();
        Vec3 mob = new Vec3(6, 64, 12);
        Vec3 eye = SITE.add(0, 1.62, 0);
        Vec3 look = new Vec3(0, 0, 1);
        for (double t = 0; t < IceDomainSequence.CUTSCENE_TICKS; t += 0.5) {
            var pose = IceDomainCinematic.cameraFor(s, t, mob, eye, look);
            assertNotNull(pose, "directed pose at t=" + t);
            assertTrue(Double.isFinite(pose.position().x + pose.position().y + pose.position().z)
                    && Float.isFinite(pose.yaw()) && Float.isFinite(pose.pitch()), "finite at t=" + t);
            assertTrue(pose.position().y >= SITE.y + 0.5, "camera above ground at t=" + t + ": " + pose.position().y);
        }
    }

    @Test
    void shotZeroAndShotOneKeepCasterInFrame() {
        var s = state();
        Vec3 casterMid = SITE.add(0, 1.1, 0);
        Vec3 eye = SITE.add(0, 1.62, 0);
        Vec3 look = new Vec3(0, 0, 1);

        // Shot 0 (wand planted): camera looks toward caster
        var p0 = IceDomainCinematic.cameraFor(s, 10.0, null, eye, look);
        assertNotNull(p0);
        Vec3 toCaster0 = casterMid.subtract(p0.position()).normalize();
        assertTrue(forward(p0).dot(toCaster0) > 0.95, "Shot 0 must frame the caster");

        // Shot 1 (the snowflake drawn, owner 2026-12-04): high overhead looking straight down at the caster
        var p1 = IceDomainCinematic.cameraFor(s, 65.0, null, eye, look);
        assertNotNull(p1);
        assertTrue(p1.position().y > SITE.y + 25.0, "Shot 1 must be high top-down");
        Vec3 toCaster1 = SITE.subtract(p1.position()).normalize();
        assertTrue(forward(p1).dot(toCaster1) > 0.95, "Shot 1 must keep caster centered");
        // Shot 2 (the stem shoots up): low beside the stem, looking up it
        var p2 = IceDomainCinematic.cameraFor(s, 140.0, null, eye, look);
        assertNotNull(p2);
        assertTrue(p2.position().y < SITE.y + 12.0, "Shot 2 must be low");
        assertTrue(forward(p2).y > 0.2, "Shot 2 must look up the stem");
    }

    @Test
    void bloomShotFacesTheFlower() {
        var s = state();
        double t = IceDomainSequence.CROWN_BURST + 6;
        var p = IceDomainCinematic.cameraFor(s, t, null, SITE.add(0, 1.62, 0), new Vec3(0, 0, 1));
        assertNotNull(p);
        Vec3 nod = IceDomainDraw.nodDir(s.yaw());
        double H = IceDomainDraw.COLUMN_HEIGHT;
        Vec3 core = IceDomainDraw.stemAt(SITE, nod, H, H);
        assertTrue(forward(p).dot(core.subtract(p.position()).normalize()) > 0.95, "the bloom shot must frame the flower");
        // and it is thrown back: farther a second later
        var later = IceDomainCinematic.cameraFor(s, t + 20, null, SITE.add(0, 1.62, 0), new Vec3(0, 0, 1));
        assertTrue(later.position().distanceTo(core) > p.position().distanceTo(core));
    }

    @Test
    void auraShotFramesTheCasterFromInFrontAndBlendsBothWays() {
        Vec3 feet = new Vec3(10, 64, -5);
        for (float yaw : new float[]{0f, 90f, -135f}) {
            var shot = IceDomainCinematic.auraShot(feet, yaw, 0);
            Vec3 forward = new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
            assertTrue(shot.position().subtract(feet).dot(forward) > 2.0, "in front of the caster at yaw " + yaw);
            Vec3 view = new Vec3(-Math.sin(Math.toRadians(shot.yaw())), 0, Math.cos(Math.toRadians(shot.yaw())));
            assertTrue(view.dot(forward) < -0.5, "looking back at the caster at yaw " + yaw);
        }
        assertTrue(IceDomainCinematic.auraShot(feet, 0f, 80).position().distanceTo(feet) > IceDomainCinematic.auraShot(feet, 0f, 0).position().distanceTo(feet));
        double w = 0;
        for (int i = 0; i < 10; i++) w = IceDomainCinematic.auraBlend(w, true, 1.0);
        assertEquals(1.0, w, 1e-9);
        for (int i = 0; i < 8; i++) w = IceDomainCinematic.auraBlend(w, false, 1.0);
        assertEquals(0.0, w, 1e-9);
    }

    @Test
    void cameraSlowsThroughTheQuietBeforeTheBloom() {
        assertEquals(150.0, IceDomainCinematic.hushTime(150.0), 1e-9);
        double quiet = IceDomainCinematic.hushTime(IceDomainSequence.CROWN_BURST) - IceDomainCinematic.hushTime(IceDomainSequence.CROWN_BURST - 4);
        assertEquals(1.0, quiet, 1e-6, "a quarter speed in the quiet");
        double prev = IceDomainCinematic.hushTime(100);
        for (double t = 100.5; t <= IceDomainSequence.CROWN_BURST; t += 0.5) {
            double h = IceDomainCinematic.hushTime(t);
            assertTrue(h > prev && h - prev <= 0.5 + 1e-9, "smooth and never backwards at t=" + t);
            prev = h;
        }
    }

    @Test
    void afterCutsceneGivesCameraBack() {
        var s = state();
        assertNull(IceDomainCinematic.cameraFor(s, IceDomainSequence.CUTSCENE_TICKS, null, SITE.add(0, 1.62, 0), new Vec3(0, 0, 1)));
        assertNull(IceDomainCinematic.cameraFor(s, IceDomainSequence.CUTSCENE_TICKS + 200, null, SITE.add(0, 1.62, 0), new Vec3(0, 0, 1)));
    }

    @Test
    void nightHoldsThroughCutsceneAndDomainThenEasesOut() {
        assertTrue(IceDomainSequence.nightDepth(0, -1) < 0.01);
        assertEquals(1.0, IceDomainSequence.nightDepth(60, -1), 1e-4);
        assertEquals(1.0, IceDomainSequence.nightDepth(800, -1), 1e-4);
        int half = IceDomainSequence.NIGHT_FADE_OUT / 2;
        assertTrue(IceDomainSequence.nightDepth(1460, half) > 0.1 && IceDomainSequence.nightDepth(1460, half) < 0.9);
        assertEquals(0.0, IceDomainSequence.nightDepth(1560, IceDomainSequence.NIGHT_FADE_OUT + 10), 1e-4);
    }

    @Test
    void barsStayBoundedAndFadeOutAtEnd() {
        for (int t = 0; t <= IceDomainSequence.CUTSCENE_TICKS + 10; t++) {
            double b = IceDomainCinematic.bars(t);
            assertTrue(b >= 0.0 && b <= 0.22, "bar at t=" + t + ": " + b);
        }
        assertTrue(IceDomainCinematic.bars(100) >= 0.08);
        assertEquals(0.0, IceDomainCinematic.bars(IceDomainSequence.CUTSCENE_TICKS), 1e-4);
    }
}
