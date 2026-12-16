package net.godwand;

import io.netty.buffer.Unpooled;
import java.util.function.Function;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.network.GodWandPacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DomainPacketTest {
    @Test void roundTrip() {
        var center=new Vec3(-10.125,64.75,24576.25);
        var axis=new Vec3(0,0,-1);
        verify(new CrimsonNet.Input(7,-6),CrimsonNet.Input::read);
        verify(new VoidDomain.Cast(),VoidDomain.Cast::read);
        verify(new VoidDomain.Stasis(true),VoidDomain.Stasis::read);
        verify(new VoidDomain.Sky(12345,center,axis,-2,720000),VoidDomain.Sky::read);
        for(var kind:CrimsonNet.Kind.values())
            verify(new CrimsonNet.Fx(kind,12345,center,axis,-15,1.25f,100,-1,720000),CrimsonNet.Fx::read);
    }

    private static <T extends GodWandPacket> void verify(T packet,Function<FriendlyByteBuf,T> read) {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.write(buffer);
            assertEquals(packet,read.apply(buffer));
            assertEquals(0,buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
