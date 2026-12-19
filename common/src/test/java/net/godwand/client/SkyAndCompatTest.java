package net.godwand.client;

import java.nio.file.Files;
import java.nio.file.Path;
import net.godwand.skill.IceTimeDome;
import net.godwand.skill.SupernovaSequence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkyAndCompatTest {
    @Test void skyMaskIncludesChargeReleaseAndCollapseButEndsWithTheRift() {
        assertFalse(SupernovaAccretionRenderer.skyVisible(-1));
        assertTrue(SupernovaAccretionRenderer.skyVisible(0));
        assertTrue(SupernovaAccretionRenderer.skyVisible(SupernovaSequence.SKY_RELEASE));
        assertTrue(SupernovaAccretionRenderer.skyVisible(SupernovaSequence.SKY_CLOSE_START + 12));
        assertFalse(SupernovaAccretionRenderer.skyVisible(SupernovaSequence.SKY_CLOSE_END));
    }

    @Test void slowingPreservesOtherGravityModifiers() {
        assertEquals(.08f, IceTimeDome.throwableGravity(.08f, 1));
        assertEquals(.02f, IceTimeDome.throwableGravity(.08f, .5));
        assertEquals(0f, IceTimeDome.throwableGravity(0f, .25));
        assertEquals(-.02f, IceTimeDome.throwableGravity(-.08f, .5));
    }

    @Test void loaderHooksUseOneCloudPolicyAndComposableGravity() throws Exception {
        for (String loader : new String[]{"fabric", "neoforge", "fabric-1.20.1", "forge-1.20.1"}) {
            Path dir = Path.of("..", loader, "src/main/java/net/godwand/mixin");
            assertTrue(Files.readString(dir.resolve("DomainCloudPassMixin.java")).contains("SkyCloudPolicy.hidden()"), loader);
            if (loader.endsWith("1.20.1")) {
                String source = Files.readString(dir.resolve("IceTimeThrowableMixin.java"));
                assertTrue(source.contains("@ModifyExpressionValue"), loader);
                assertFalse(source.contains("@Redirect"), loader);
            }
        }
    }
}
