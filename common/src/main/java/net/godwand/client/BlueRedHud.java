package net.godwand.client;

import net.godwand.config.GodWandConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Blue/Red around the crosshair (owner, 2026-11-20): Red's charge as a thin ring that fills clockwise and flashes red-white once full; the
 * caster's Blue as a small inner ring, dashed and turning while it charges, solid and bright cyan once it is ready.
 */
public final class BlueRedHud {
    private BlueRedHud() {}

    public static void render(GuiGraphics g, float partial) {
        var mc = Minecraft.getInstance();
        var me = mc.player;
        if (me == null || !net.godwand.config.GodWandConfig.CLIENT.skillHud || mc.options.hideGui || mc.screen != null || PurpleCinematic.active() || !BlueRedHand.holds(me)) return;
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        double now = BlueRedRenderer.now(partial);
        double red = BlueRedRenderer.redChargeAge(me.getId(), partial);
        if (red >= net.godwand.skill.BlueRedRules.INPUT_GRACE) {
            double full = Math.max(1, GodWandConfig.SERVER.redChargeTicks), k = Math.min(1, red / full);
            boolean done = k >= 1;
            int lit = done ? (Math.sin(now * .9) > 0 ? 0xFFFFE6E8 : 0xFFFF2A3A) : 0xFFFF3A4A;
            ring(g, cx, cy, 10, 48, k, lit, 0x40FF3A4A, 0);
            if (done) ring(g, cx, cy, 13, 56, 1, 0x80FF2A3A, 0, 0);
        }
        double shot = BlueRedRenderer.shotChargeAge(me.getId(), partial);
        if (shot >= 0) {
            int merge = net.godwand.skill.BlueRedRules.SHOT_MERGE, form = net.godwand.skill.BlueRedRules.SHOT_FORM;
            if (shot < merge) {
                int r = 14 - (int) Math.round(4.0 * (shot / merge));
                ring(g, cx, cy, r, 40, 1, 0xB83AE8FF, 0, now * .16);
                ring(g, cx, cy, Math.max(7, r - 2), 36, 1, 0xB8FF3855, 0, -now * .16);
            } else {
                double k = Math.min(1.0, (shot - merge) / (double) (form - merge));
                boolean ready = shot >= form;
                ring(g, cx, cy, 7, 36, 1, ready ? 0xFFE8B0FF : 0xB8C060FF, 0, 0);
                int lit = ready ? (Math.sin(now * 1.1) > 0 ? 0xFFFFFFFF : 0xFFE866FF) : 0xFFE058FF;
                ring(g, cx, cy, 11, 52, k, lit, 0x44A040E0, 0);
                if (ready) {
                    ring(g, cx, cy, 14, 64, 1, 0xB0B040FF, 0, 0);
                    g.fill(cx, cy - 17, cx + 1, cy - 14, 0xFFFFFFFF);
                    g.fill(cx, cy + 15, cx + 1, cy + 18, 0xFFFFFFFF);
                    g.fill(cx - 17, cy, cx - 14, cy + 1, 0xFFFFFFFF);
                    g.fill(cx + 15, cy, cx + 18, cy + 1, 0xFFFFFFFF);
                }
            }
        }
        int blue = BlueRedRenderer.blueState(me.getId());
        if (blue >= 0 && BlueRedRenderer.blueAge(me.getId(), partial) >= net.godwand.skill.BlueRedRules.INPUT_GRACE) {
            if (blue == 1) ring(g, cx, cy, 6, 32, 1, 0xFF8EEBFF, 0, 0);
            else ring(g, cx, cy, 6, 32, 1, 0x903A8CFF, 0, now * .08);
        }
        if (GodWandConfig.CLIENT.dominionGuide
                && !AtomicCinematic.active() && !FugaCinematic.active()
                && !SilentGateCinematic.active() && !SwordRainCinematic.active() && !SwordRainCinematic.quietHud()) {
            BlockDominionHud.drawGuideBox(g, mc, guideRows(blue));
        }
    }

    private static String[][] guideRows(int blueState) {
        boolean ready = blueState == 1;
        String nukeKey = (ready ? "\u00A7e\u00A7l" : "\u00A7d\u00A7l")
                + net.minecraft.network.chat.Component.translatable("hud.godwand.purple.nuke_key").getString();
        String nukeDesc = (ready ? "\u00A7e\u00A7l" : "\u00A7f")
                + net.minecraft.network.chat.Component.translatable(
                        ready ? "hud.godwand.purple.nuke_ready" : "hud.godwand.purple.nuke_desc").getString();
        return new String[][]{
                {"\u00A7b" + net.minecraft.network.chat.Component.translatable("hud.godwand.purple.blue_key").getString(),
                        net.minecraft.network.chat.Component.translatable("hud.godwand.purple.blue_desc").getString()},
                {"\u00A7c" + net.minecraft.network.chat.Component.translatable("hud.godwand.purple.red_key").getString(),
                        net.minecraft.network.chat.Component.translatable("hud.godwand.purple.red_desc").getString()},
                {"\u00A7d" + net.minecraft.network.chat.Component.translatable("hud.godwand.purple.shot_key").getString(),
                        net.minecraft.network.chat.Component.translatable("hud.godwand.purple.shot_desc").getString()},
                {nukeKey, nukeDesc}
        };
    }

    /** A ring of 1-pixel dots, {@code fill} of it (from the top, clockwise) in {@code on}, the rest in {@code off} (0: not drawn). A non-zero
     *  {@code spin} makes it dashed and turning. */
    private static void ring(GuiGraphics g, int cx, int cy, int r, int n, double fill, int on, int off, double spin) {
        for (int i = 0; i < n; i++) {
            if (spin != 0 && (i / 4) % 2 == 1) continue;
            double a = (double) i / n * Math.PI * 2 + spin;
            int x = cx + (int) Math.round(Math.sin(a) * r), y = cy - (int) Math.round(Math.cos(a) * r);
            int color = (double) i / n < fill ? on : off;
            if (color != 0) g.fill(x, y, x + 1, y + 1, color);
        }
    }
}
