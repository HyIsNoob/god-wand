package net.godwand.neoforge.client.crimson;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Normal, selected and hovered rows, shared by both wheels. */
public final class CrimsonIcon {
    private static final ResourceLocation ART = ResourceLocation.fromNamespaceAndPath(
            "godwand", "textures/gui/crimson_shrine_wheel.png");

    private static final ResourceLocation KI = ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/ki_wheel.png");
    public static void drawKi(GuiGraphics g, int x, int y, int row) {
        g.blit(KI, x, y, 0f, row * 40f, 40, 40, 40, 120);
    }
    public static void draw(GuiGraphics g, int x, int y, int row) {
        g.blit(ART, x, y, 0f, row * 40f, 40, 40, 40, 120);
    }
}
