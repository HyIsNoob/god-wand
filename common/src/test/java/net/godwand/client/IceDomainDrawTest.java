package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IceDomainDrawTest {

    private static GateDraw.Ctx testCtx(Vec3 eye) {
        GateDraw.Ctx ctx = new GateDraw.Ctx();
        ctx.eye = eye;
        ctx.rec = new GateDraw.Record();
        return ctx;
    }

    @Test
    void quadBudgetHoldsAtEveryAgeForThreeAndEightChunkRadii() {
        IceDomainDraw.Ground flat = (x, z) -> 64.0;
        Vec3 site = new Vec3(0, 64, 0);
        Vec3 eye = new Vec3(0, 74, 24);
        int[] ages = {5, 25, 65, 115, 155, 180, 195, 225, 250, 400, 1200};
        var shell = List.of(new IceDomainDraw.ShellBox(new Vec3(5, 64, 5), 0.6, 1.95, 0.25));
        var shatter = List.of(new IceDomainDraw.ShatterState(new Vec3(-4, 65, 4), 6.0));

        for (int radius : new int[]{48, 128}) {
            var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, radius, 1200, 300, -1L);
            for (int age : ages) {
                GateDraw.Ctx ctx = testCtx(eye);
                IceDomainDraw.emitScene(ctx, state, age, -1.0, shell, shatter, flat);
                int total = ctx.rec.quads[0] + ctx.rec.quads[1] + ctx.rec.quads[2];
                assertTrue(total > 0, "Expected geometry at radius=" + radius + " age=" + age);
                assertTrue(ctx.rec.quads[0] <= IceDomainRenderer.QUAD_BUDGET, "Body budget exceeded at r=" + radius + " age=" + age + ": " + ctx.rec.quads[0]);
                assertTrue(ctx.rec.quads[1] <= IceDomainRenderer.QUAD_BUDGET, "Glow budget exceeded at r=" + radius + " age=" + age + ": " + ctx.rec.quads[1]);
                assertTrue(total <= IceDomainRenderer.QUAD_BUDGET * 2, "Total budget exceeded at r=" + radius + " age=" + age + ": " + total);
            }
        }
    }

    @Test
    void glazeNeverDrawsPastNearCameraRange() {
        IceDomainDraw.Ground flat = (x, z) -> 64.0;
        Vec3 site = new Vec3(0, 64, 0);
        Vec3 eye = new Vec3(10, 68, -10);
        var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, 128, 1200, 300, -1L);
        GateDraw.Ctx ctx = testCtx(eye);

        IceDomainDraw.emitNearGlaze(ctx, state, 320.0, 128.0, flat);
        int total = ctx.rec.quads[0] + ctx.rec.quads[1];
        assertTrue(total > 0, "Near glaze should emit crystal sheen and sparkles near camera");

        double maxAllowed = IceDomainDraw.NEAR_GLAZE_RANGE + 3.0;
        for (int layer = 0; layer < 2; layer++) {
            float[] data = ctx.rec.data[layer];
            int size = ctx.rec.size[layer];
            for (int i = 0; i < size; i += 6) {
                // Recorded coordinates are camera-relative (qx, qy, qz)
                double horiz = Math.hypot(data[i], data[i + 2]);
                assertTrue(horiz <= maxAllowed, "Glaze vertex drew past near camera range: " + horiz);
            }
        }
    }

    @Test
    void snowflakeColumnAndShellsEmitGeometry() {
        Vec3 site = new Vec3(0, 64, 0);
        Vec3 eye = new Vec3(0, 90, 0.2);

        GateDraw.Ctx snowCtx = testCtx(eye);
        IceDomainDraw.emitSnowflake(snowCtx, site, 65.0, 1.0);
        assertTrue(snowCtx.rec.quads[0] + snowCtx.rec.quads[1] > 40, "Snowflake must emit rich 6-fold crystal geometry");

        GateDraw.Ctx colCtx = testCtx(new Vec3(0, 67, 20));
        IceDomainDraw.emitColumnAndCrown(colCtx, site, 195.0, 1.0);
        assertTrue(colCtx.rec.quads[0] + colCtx.rec.quads[1] > 60, "Ice column and crown must emit dramatic burst geometry");

        GateDraw.Ctx shellCtx = testCtx(new Vec3(0, 66, 6));
        IceDomainDraw.emitShell(shellCtx, new IceDomainDraw.ShellBox(new Vec3(0, 64, 0), 0.7, 2.0, 0.5), 150.0);
        assertTrue(shellCtx.rec.quads[0] + shellCtx.rec.quads[1] >= 12, "Frozen entity shell must emit faceted hull");

        GateDraw.Ctx shatterCtx = testCtx(new Vec3(0, 66, 6));
        IceDomainDraw.emitShatter(shatterCtx, new IceDomainDraw.ShatterState(new Vec3(0, 65, 0), 5.0));
        assertTrue(shatterCtx.rec.quads[0] + shatterCtx.rec.quads[1] >= 16, "Shatter burst must emit shards and glitter");
    }

    @Test
    void iceSheetCoversTheDomainWithinBudget() {
        IceDomainDraw.Ground flat = (x, z) -> 64.0;
        Vec3 site = new Vec3(0, 64, 0);
        for (int radius : new int[]{96, 160}) {
            var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, radius, 1200, 300, -1L);
            GateDraw.Ctx ctx = testCtx(new Vec3(0, 664, 0));
            IceDomainDraw.emitIceSheet(ctx, state, 400.0, radius, flat, new Vec3(10, 66, 10));
            assertTrue(ctx.rec.quads[0] > 1000, "sheet body at r=" + radius + ": " + ctx.rec.quads[0]);
            assertTrue(ctx.rec.quads[0] <= IceDomainRenderer.QUAD_BUDGET && ctx.rec.quads[1] <= IceDomainRenderer.QUAD_BUDGET,
                    "sheet budget at r=" + radius + ": " + ctx.rec.quads[0] + "/" + ctx.rec.quads[1]);
        }
        // Before the wave nothing is frozen.
        var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, 96, 1200, 300, -1L);
        GateDraw.Ctx ctx = testCtx(new Vec3(0, 664, 0));
        IceDomainDraw.emitIceSheet(ctx, state, 10.0, 96, flat, new Vec3(10, 66, 10));
        assertEquals(0, ctx.rec.quads[0] + ctx.rec.quads[1]);
    }

    @Test
    void sheenPeaksAtTheMirrorPointAndStaysSoft() {
        Vec3 eye = new Vec3(0, 66, 0), light = new Vec3(20, 110, 0);
        // The mirror point of the light seen from the eye on the plane y = 64 is at x = 20 * 2 / (2 + 46) ~ 0.83.
        double atMirror = IceDomainDraw.sheen(eye, light, new Vec3(0.83, 64, 0));
        double aside = IceDomainDraw.sheen(eye, light, new Vec3(0.83, 64, 6));
        assertTrue(atMirror > aside, atMirror + " vs " + aside);
        for (int x = -30; x <= 30; x++) {
            double k = IceDomainDraw.sheen(eye, light, new Vec3(x, 64, 3));
            assertTrue(k >= 0 && k <= 0.6, "sheen out of range at x=" + x + ": " + k);
        }
    }

    @Test
    void diveCurvePlungesOntoItsTargetWithAHitStop() {
        var d = new IceDomainCinematic.Dive(1, 0L, new Vec3(-20, 120, -26), new Vec3(4, 64, 30));
        assertTrue(IceDomainDraw.divePoint(d, 0).distanceTo(d.from()) < 1e-6, "starts where it forms");
        assertTrue(IceDomainDraw.divePoint(d, 1).distanceTo(d.target()) < 1e-6, "ends on the strike");
        assertTrue(IceDomainDraw.divePoint(d, -0.3).y > d.from().y, "the body trails back up into the sky");
        // Still while forming, faster and faster while diving, held for the hit-stop, then pouring on into the ground.
        assertEquals(0.0, IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM - 1), 1e-9);
        double early = IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM + 4) - IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM);
        double late = IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT) - IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT - 4);
        assertTrue(late > early * 3, "ease-in: " + early + " vs " + late);
        assertEquals(1.0, IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT + 2), 1e-9);
        assertTrue(IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT + 10) > 1.0);
    }
}
