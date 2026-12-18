package net.godwand.client;

import net.godwand.item.GodWandItem;
import net.godwand.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Optional keys that stand in for left/right click while a God Wand is held. Every skill reads vanilla
 * Attack/Use, so feeding those covers all of them, and holding both keys is the same as both buttons.
 */
public final class WandKeys {
    private static boolean primary, secondary;

    private WandKeys() {}

    /** Called at the head of Minecraft.handleKeybinds, before vanilla reads Attack/Use. */
    public static void mirror(Minecraft mc) {
        // No screen check: keys are released and ignored while a screen is open, like vanilla's own.
        boolean wand = mc.player != null
                && (mc.player.getMainHandItem().getItem() instanceof GodWandItem
                    || mc.player.getOffhandItem().getItem() instanceof GodWandItem);
        primary = feed(SkillWheelScreen.PRIMARY, mc.options.keyAttack, wand, primary);
        secondary = feed(SkillWheelScreen.SECONDARY, mc.options.keyUse, wand, secondary);
    }

    private static boolean feed(KeyMapping from, KeyMapping to, boolean wand, boolean was) {
        int clicks = 0;
        while (from.consumeClick()) clicks++;
        boolean down = wand && from.isDown();
        if (wand && clicks > 0) {
            KeyMappingAccessor a = (KeyMappingAccessor) to;
            a.godwand$setClickCount(a.godwand$getClickCount() + clicks);
        }
        if (down) to.setDown(true);
        else if (was) to.setDown(false); // only release what this key pressed
        return down;
    }
}
