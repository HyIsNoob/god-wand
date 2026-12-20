package net.godwand.config;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WandCosmeticTest {
    @Test void namesAreExactAndIndependentOfSelectedSkin() {
        var names = WandSkin.COSMETIC_NAMES;
        var models = java.util.EnumSet.allOf(WandSkin.class);
        models.remove(WandSkin.FIST);
        models.remove(WandSkin.AUTO);
        for (var name : names) assertTrue(models.remove(WandSkin.cosmeticName(name)));
        assertTrue(models.isEmpty());
        assertEquals(WandSkin.EA, WandSkin.cosmeticName("  eA  "));
        assertEquals(WandSkin.ALASTOR_WAND, WandSkin.cosmeticName("Alastor"));
        for (var name : new String[]{"", "Fist", "Auto", "Ea blade", "Netherite Sword"})
            assertNull(WandSkin.cosmeticName(name));
    }

    @Test void autoAndExplicitChoices() {
        var client = new GodWandConfig.Client();
        assertEquals(WandSkin.FIST, client.getActiveSkin(13));
        client.wandSkin = WandSkin.fromId("ea");
        assertEquals(WandSkin.EA, client.getActiveSkin(13));
        assertEquals(WandSkin.EA, client.getActiveSkin(2));
        client.wandSkin = WandSkin.SHADOW_BLADE;
        assertEquals(WandSkin.SHADOW_BLADE, client.getActiveSkin(13));
    }
}
