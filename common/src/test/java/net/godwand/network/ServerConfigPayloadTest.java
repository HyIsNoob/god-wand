package net.godwand.network;

import io.netty.buffer.Unpooled;
import net.godwand.config.GodWandConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerConfigPayloadTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static <T> T roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, value);
        return codec.decode(buf);
    }

    @Test
    void roundTripsSyncAndUpdatePayloadsAndConfigSerialization() {
        var sync = new ServerConfigSyncPayload(true, "{\"pvp\":false}");
        assertEquals(sync, roundTrip(ServerConfigSyncPayload.CODEC, sync));

        var update = new ServerConfigUpdatePayload("{\"terrainDamage\":false}");
        assertEquals(update, roundTrip(ServerConfigUpdatePayload.CODEC, update));

        String oversized = "a".repeat(ServerConfigSyncPayload.MAX_JSON_LENGTH + 1);
        assertThrows(IllegalArgumentException.class, () -> new ServerConfigSyncPayload(false, oversized));
        assertThrows(IllegalArgumentException.class, () -> new ServerConfigUpdatePayload(oversized));

        var cfg = new GodWandConfig.Server();
        cfg.pvp = false;
        cfg.blockDominionCapacity = 64;
        cfg.blockDominionTerrainDamage = false;
        cfg.disabledSkills = List.of("supernova", "fuga");
        String serialized = GodWandConfig.serializeServerForSync(cfg);
        var parsed = GodWandConfig.parseServerFromSync(serialized);
        assertNotNull(parsed);
        assertFalse(parsed.pvp);
        assertEquals(64, parsed.blockDominionCapacity);
        assertFalse(parsed.blockDominionTerrainDamage);
        assertTrue(parsed.skillDisabled(3));
        assertTrue(parsed.skillDisabled(6));
        assertFalse(parsed.skillDisabled(9));

        var copy = GodWandConfig.copyServer(parsed);
        copy.pvp = true;
        assertFalse(parsed.pvp);

        var client = new GodWandConfig.Client();
        assertTrue(client.dominionAutoDefense);
        client.dominionAutoDefense = false;
        client.validate();
        assertFalse(client.dominionAutoDefense);
    }
}
