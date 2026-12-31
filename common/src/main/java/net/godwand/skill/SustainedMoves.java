package net.godwand.skill;

import net.godwand.api.SustainedMove;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.server.level.ServerPlayer;

/** Where each {@link SustainedMove} lives, and how it normally ends. */
public final class SustainedMoves {
    private SustainedMoves() {}

    public static boolean isActive(ServerPlayer player, SustainedMove move) {
        return switch (move) {
            case SPATIAL_PATH -> SpatialPathWalker.isActive(player);
            case SPATIAL_BRIDGE -> SpatialBridge.isActive(player);
            case WING_GLIDE -> BlockDominionManager.gliding(player);
            case WING_BOOST -> BlockDominionManager.boosting(player);
            case FROST_AURA -> IceDomainManager.auraActive(player);
            case TIME_DOME -> IceDomainManager.domeActive(player);
            case SILVER_SENSE -> KiServer.evading(player);
            case CRIMSON_SHRINE -> CrimsonServer.hasActiveDomain(player.getUUID());
            case EVENT_HORIZON -> VoidDomain.hasActiveDomain(player.getUUID());
        };
    }

    public static boolean stop(ServerPlayer player, SustainedMove move) {
        return switch (move) {
            case SPATIAL_PATH -> SpatialPathWalker.stop(player);
            case SPATIAL_BRIDGE -> SpatialBridge.stop(player);
            case WING_GLIDE -> BlockDominionManager.stopGlide(player);
            case WING_BOOST -> BlockDominionManager.stopBoost(player);
            case FROST_AURA -> endAura(player);
            case TIME_DOME -> IceDomainManager.endDomain(player);
            case SILVER_SENSE -> KiServer.endInstinct(player);
            case CRIMSON_SHRINE -> CrimsonServer.closeDomain(player.getUUID());
            case EVENT_HORIZON -> VoidDomain.closeByUuid(player.getUUID());
        };
    }

    private static boolean endAura(ServerPlayer player) {
        IceDomainManager.releaseAura(player);
        return true;
    }
}
