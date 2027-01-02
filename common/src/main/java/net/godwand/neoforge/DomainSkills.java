package net.godwand.neoforge;

import net.godwand.item.GodWandItem;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.server.level.ServerPlayer;

public final class DomainSkills {
    @FunctionalInterface public interface BreakCheck {
        boolean allow(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos,
                      net.minecraft.world.level.block.state.BlockState state, ServerPlayer player);
    }
    public static BreakCheck breakCheck;
    public static java.util.function.Function<net.minecraft.world.entity.Entity, net.minecraft.nbt.CompoundTag> data;
    public static void tick(net.minecraft.server.MinecraftServer server) {
        CrimsonServer.post();
        net.godwand.skill.KiServer.tick(server);
        net.godwand.skill.DisintegrationServer.tick(server);
        VoidDomain.tick();
        net.godwand.neoforge.voidsky.HorizonRoom.recover(server);
    }
    public static void logout(ServerPlayer player) {
        CrimsonServer.logout(player);
        net.godwand.skill.KiServer.logout(player);
        net.godwand.skill.DisintegrationServer.logout(player);
        VoidDomain.leave(player);
    }
    public static void stop() {
        CrimsonServer.stopped();
        net.godwand.skill.KiServer.stopped();
        net.godwand.skill.DisintegrationServer.stopped();
        VoidDomain.stop();
    }
    private DomainSkills() {}
    public static final int SHRINE=(1<<GodWandItem.MODE_CRIMSON_SHRINE)|(1<<GodWandItem.MODE_FUGA);
    public static final int HORIZON=1<<GodWandItem.MODE_BLUE_RED;
    // The closed sphere takes priority inside an overlapping open field.
    public static int mask(ServerPlayer p){
        if(VoidDomain.locked(p))return 0;
        if(VoidDomain.contains(p))return HORIZON;
        return CrimsonServer.contains(p)?SHRINE:-1;
    }
}
