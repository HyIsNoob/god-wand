package net.godwand.client;

import net.godwand.platform.Services;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Printed in the skill wheel so a recording shows which build it came from. */
final class BuildTag {
    /** Same as mod_version in gradle.properties. */
    static final String VERSION = "1.11.0-dev";
    /** Raise for every JAR handed out for review. Empty in a release. */
    static final String REVISION = "r107";

    private BuildTag() {}

    static void draw(GuiGraphics context, Font font) {
        String text = (VERSION + " " + REVISION).trim() + " | " + Services.PLATFORM.getPlatformName() + " "
                + SharedConstants.getCurrentVersion().getName();
        context.drawString(font, text, 4, 4, 0xB0E0D5C8);
    }
}
