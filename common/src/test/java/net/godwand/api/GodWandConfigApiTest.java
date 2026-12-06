package net.godwand.api;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.godwand.api.client.GodWandConfigApi;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GodWandConfigApiTest {

    @Test
    void apiVersionReflectsConfigApiAddition() {
        assertTrue(GodWandApi.API_VERSION >= 2);
    }

    @Test
    void registerReplaceAndUnregisterWorkCleanly() {
        assertFalse(GodWandConfigApi.hasProviders());

        GodWandConfigApi.AddonConfigProvider first = new GodWandConfigApi.AddonConfigProvider() {
            @Override
            public String id() {
                return "mob_caster";
            }

            @Override
            public Component title() {
                return Component.literal("Mob Caster");
            }

            @Override
            public void build(GodWandConfigApi.Builder builder, boolean canEditServer) {
            }
        };

        GodWandConfigApi.AddonConfigProvider replacement = new GodWandConfigApi.AddonConfigProvider() {
            @Override
            public String id() {
                return "mob_caster";
            }

            @Override
            public Component title() {
                return Component.literal("Mob Caster v2");
            }

            @Override
            public void build(GodWandConfigApi.Builder builder, boolean canEditServer) {
            }
        };

        try {
            GodWandConfigApi.register(first);
            assertTrue(GodWandConfigApi.hasProviders());
            assertEquals(1, GodWandConfigApi.providers().size());
            assertSame(first, GodWandConfigApi.providers().get(0));

            GodWandConfigApi.register(replacement);
            List<GodWandConfigApi.AddonConfigProvider> snapshot = GodWandConfigApi.providers();
            assertEquals(1, snapshot.size());
            assertSame(replacement, snapshot.get(0));

            assertTrue(GodWandConfigApi.unregister("mob_caster"));
            assertFalse(GodWandConfigApi.unregister("mob_caster"));
            assertFalse(GodWandConfigApi.hasProviders());
        } finally {
            GodWandConfigApi.unregister("mob_caster");
        }
        assertFalse(GodWandConfigApi.hasProviders());
    }

    @Test
    void invalidProvidersAreSafelyIgnored() {
        GodWandConfigApi.AddonConfigProvider blankId = new GodWandConfigApi.AddonConfigProvider() {
            @Override
            public String id() {
                return "   ";
            }

            @Override
            public Component title() {
                return Component.literal("Invalid");
            }

            @Override
            public void build(GodWandConfigApi.Builder builder, boolean canEditServer) {
            }
        };

        GodWandConfigApi.AddonConfigProvider nullTitle = new GodWandConfigApi.AddonConfigProvider() {
            @Override
            public String id() {
                return "null_title";
            }

            @Override
            public Component title() {
                return null;
            }

            @Override
            public void build(GodWandConfigApi.Builder builder, boolean canEditServer) {
            }
        };

        try {
            GodWandConfigApi.register(null);
            GodWandConfigApi.register(blankId);
            GodWandConfigApi.register(nullTitle);
            assertFalse(GodWandConfigApi.hasProviders());
            assertFalse(GodWandConfigApi.unregister(null));
            assertFalse(GodWandConfigApi.unregister("  "));
        } finally {
            GodWandConfigApi.unregister("null_title");
        }
    }

    @Test
    void configScreenRemainsPlainWithoutOp4OrCyanAccents() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path screenFile = root.resolve("common/src/main/java/net/godwand/client/gui/GodWandConfigScreen.java");
        String src = Files.readString(screenFile);
        assertFalse(src.contains("status.readonly"));
        assertFalse(src.contains("OP 4"));
        assertFalse(src.contains("0xFF7AD7FF"));
        assertFalse(src.contains("0xFF8BE9FD"));
        assertFalse(src.contains("0xFF9EDBFF"));
    }
}
