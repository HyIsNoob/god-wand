package net.godwand.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Separate sprite strip keeps the original 12-column wheel atlas intact. */
final class EnumaIcon {
    private static final ResourceLocation ART =
            ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/ea_wheel.png");

    static void draw(GuiGraphics context, int x, int y, int row) {
        context.blit(ART, x, y, 0f, row * 40f, 40, 40, 40, 120);
    }

    private EnumaIcon() {}
}
