package net.godwand.client;

import net.godwand.config.GodWandConfig;
import net.godwand.enuma.EaClient;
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
                || SilentGateRenderer.hidesClouds() || enumaSky(mc)
                || (GodWandConfig.CLIENT.postEffects && SupernovaAccretionRenderer.hidesClouds());
    }

    /** The storm shader paints only empty depth, so a cloud would punch a hole through it. */
    private static boolean enumaSky(Minecraft mc) {
        if (!GodWandConfig.CLIENT.postEffects || !GodWandConfig.CLIENT.skyBlackout) return false;
        for (var cast : EaClient.casts()) {
            // A witness loses the storm sky 150 blocks from its caster.
            if (cast.coversSky() && (cast.ownerId() == mc.player.getId()
                    || cast.origin().distanceToSqr(mc.player.position()) < 150 * 150)) return true;
        }
        return false;
    }
}
