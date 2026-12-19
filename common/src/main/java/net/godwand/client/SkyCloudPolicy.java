package net.godwand.client;

import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.client.crimson.CrimsonClient;
import net.godwand.neoforge.client.voidsky.VoidClient;
import net.minecraft.client.Minecraft;

/** Render-only. Every sky replacement registers here, never in the saved video options. */
public final class SkyCloudPolicy {
    private SkyCloudPolicy() {}

    public static boolean hidden() {
        var mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return false;
        return VoidClient.hidesWorldClouds() || CrimsonClient.hidesWorldClouds()
                || IceDomainCinematic.hidesClouds() || SwordRainRenderer.hidesClouds()
                || SilentGateRenderer.hidesClouds()
                || (GodWandConfig.CLIENT.postEffects && SupernovaAccretionRenderer.hidesClouds());
    }
}
