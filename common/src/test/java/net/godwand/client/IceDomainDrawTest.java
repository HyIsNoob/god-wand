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
    void diveCurvePlungesOntoItsTargetWithAHitStop() {
        var d = new IceDomainCinematic.Dive(1, 0L, new Vec3(-20, 120, -26), new Vec3(4, 64, 30));
        assertTrue(IceDomainDraw.divePoint(d, 0).distanceTo(d.from()) < 1e-6, "starts where it forms");
        assertTrue(IceDomainDraw.divePoint(d, 1).distanceTo(d.target()) < 1e-6, "ends on the strike");
        assertTrue(IceDomainDraw.divePoint(d, -0.3).y > d.from().y, "the body trails back up into the sky");
        // Still while forming, faster and faster while diving, held for the hit-stop, then pouring on into the ground.
        assertEquals(0.0, IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM - 1), 1e-9);
        double early = IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM + 4) - IceDomainDraw.diveS(IceDomainSequence.DIVE_FORM);
        double late = IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT) - IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT - 4);
        assertTrue(late > early * 2, "ease-in: " + early + " vs " + late);
        assertEquals(1.0, IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT + 2), 1e-9);
        assertTrue(IceDomainDraw.diveS(IceDomainSequence.DIVE_HIT + 10) > 1.0);
    }

    @Test
    void liteVfxDefaultsOffAndReducesQuadCount() {
        assertFalse(new net.godwand.config.GodWandConfig.Client().liteVfx, "VFX Quality must default to Full (liteVfx=false)");
        IceDomainDraw.Ground flat = (x, z) -> 64.0;
        Vec3 site = new Vec3(0, 64, 0);
        Vec3 eye = new Vec3(0, 74, 24);
        var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, 96, 1200, 300, -1L);
        boolean prev = net.godwand.config.GodWandConfig.CLIENT.liteVfx;
        try {
            net.godwand.config.GodWandConfig.CLIENT.liteVfx = false;
            GateDraw.Ctx fullCtx = testCtx(eye);
            IceDomainDraw.emitScene(fullCtx, state, 550.0, -1.0, List.of(), List.of(), flat);
            int fullQuads = fullCtx.rec.quads[0] + fullCtx.rec.quads[1] + fullCtx.rec.quads[2];

            net.godwand.config.GodWandConfig.CLIENT.liteVfx = true;
            GateDraw.Ctx liteCtx = testCtx(eye);
            IceDomainDraw.emitScene(liteCtx, state, 550.0, -1.0, List.of(), List.of(), flat);
            int liteQuads = liteCtx.rec.quads[0] + liteCtx.rec.quads[1] + liteCtx.rec.quads[2];

            assertTrue(liteQuads > 0 && liteQuads < fullQuads,
                    "Expected Lite VFX (" + liteQuads + ") to emit fewer quads than Full (" + fullQuads + ")");
        } finally {
            net.godwand.config.GodWandConfig.CLIENT.liteVfx = prev;
        }
    }

    @Test
    void slashEmitsSwordAndSheathEvenWhenStaticFxSkipped() {
        IceDomainDraw.Ground flat = (x, z) -> 64.0;
        Vec3 site = new Vec3(0, 64, 0);
        var sl = new IceDomainCinematic.Slash(1, 0L, site, 0.0, 1.0);
        IceFx fx = new IceFx();
        IceFx prevFx = IceDomainDraw.FX;
        boolean prevSkip = IceDomainDraw.skipStaticFx;
        try {
            IceDomainDraw.skipStaticFx = true;
            IceDomainDraw.FX = null;
            GateDraw.Ctx noFxCtx = testCtx(new Vec3(0, 66, -4));
            IceDomainDraw.emitSlash(noFxCtx, sl, IceDomainSequence.SLASH_CUT, flat);
            int withoutSwordBody = noFxCtx.rec.quads[0];

            fx.begin(new Vec3(0, 66, -4));
            IceDomainDraw.FX = fx;
            GateDraw.Ctx ctx = testCtx(new Vec3(0, 66, -4));
            IceDomainDraw.emitSlash(ctx, sl, IceDomainSequence.SLASH_CUT, flat);
            int withSwordBody = ctx.rec.quads[0] + fx.rec.quads[0];
            assertTrue(withSwordBody > withoutSwordBody,
                    "Slash must emit katana/sheath body quads inside active domain (" + withSwordBody + " vs " + withoutSwordBody + ")");
        } finally {
            IceDomainDraw.FX = prevFx;
            IceDomainDraw.skipStaticFx = prevSkip;
        }
    }

    @Test
    void iceSheetCoversSteepMountainOnAllSidesWithoutCuttingOff() {
        IceDomainDraw.Ground mountain = (x, z) -> 64.0 + Math.floor(Math.abs(x) * 0.6 + Math.abs(z) * 0.4);
        Vec3 site = new Vec3(0, 64, 0);
        Vec3 buildEye = new Vec3(0, 664, 0);
        var state = new IceDomainCinematic.CastState(1, 100L, site, site, 0f, 160, 1200, 300, -1L);
        GateDraw.Ctx ctx = testCtx(buildEye);
        IceDomainDraw.emitIceSheet(ctx, state, 400.0, 160.0, mountain, new Vec3(0, 66, 0));

        int bodyQuads = ctx.rec.quads[0];
        assertTrue(bodyQuads > SilentGateRenderer.QUAD_BUDGET,
                "Steep 160-block mountain needs more than the 48k dynamic budget (" + bodyQuads + ")");
        assertTrue(bodyQuads <= IceDomainDraw.SHEET_QUAD_BUDGET,
                "Mountain sheet must stay within SHEET_QUAD_BUDGET (" + bodyQuads + ")");

        boolean posX = false, negX = false, posZ = false, negZ = false;
        float[] d = ctx.rec.data[0];
        for (int i = 0; i < ctx.rec.size[0]; i += 6) {
            float wx = d[i];
            float wz = d[i + 2];
            if (wx > 100f) posX = true;
            if (wx < -100f) negX = true;
            if (wz > 100f) posZ = true;
            if (wz < -100f) negZ = true;
        }
        assertTrue(posX && negX && posZ && negZ,
                "Expected mountain sheet across all four far quadrants (+X=" + posX + ", -X=" + negX + ", +Z=" + posZ + ", -Z=" + negZ + ")");
    }
}
