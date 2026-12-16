package net.godwand.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** A restriction travels with the stack when traded, copied or saved. */
public final class WandSkillLock {
    private WandSkillLock() {}
    public static boolean isLocked(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains("GodWandLocked");
    }
    public static void lock(ItemStack stack, int mode) {
        if (!(stack.getItem() instanceof GodWandItem) || mode < 0 || mode >= GodWandItem.TOTAL_MODES)
            throw new IllegalArgumentException("Expected a wand and a valid skill");
        unlock(stack);
        GodWandItem.setSkillMode(stack, mode);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("GodWandLocked", 1));
    }
    public static void unlock(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove("GodWandLocked"));
    }

    private static int mask(ItemStack stack, String key) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(key) ? 0 : data.copyTag().getInt(key);
    }

    public static int disabledMask(ItemStack stack) {
        return mask(stack, "GodWandDisabled") | gatedMask(stack) | mask(stack, "GodWandDomainBlocked");
    }
    public static int gatedMask(ItemStack stack) { return mask(stack, "GodWandGated"); }

    private static void update(ItemStack stack, String key, int mask) {
        if (mask(stack, key) != mask) {
            if (mask == 0) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(key));
            else CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(key, mask));
        }
    }

    public static void stampDisabled(ItemStack stack, int mask) {
        stamp(stack, new net.godwand.network.SkillAccessPayload(mask, -1, 0));
    }

    public static void stamp(ItemStack stack, net.godwand.network.SkillAccessPayload access) {
        if (!(stack.getItem() instanceof GodWandItem)) return;
        update(stack, "GodWandDisabled", access.config());
        update(stack, "GodWandGated", access.gated());
        update(stack, "GodWandDomainBlocked", ~access.domains());
        // Only permanent server disables force a selection change. Keep a gated
        // selection so unlocking restores it and attempted use can explain why.
        if (isLocked(stack)) return;
        int mask = access.blocked();
        int mode = GodWandItem.getSkillMode(stack);
        if (mode >= 0 && (access.config() >> mode & 1) != 0 && !isLocked(stack))
            for (int m = 0; m < GodWandItem.TOTAL_MODES; m++) if ((mask >> m & 1) == 0) { GodWandItem.setSkillMode(stack, m); break; }
    }

    public static void stampHeld(net.minecraft.server.level.ServerLevel level) {
        int config = net.godwand.config.GodWandConfig.SERVER.disabledMask();
        for (var player : level.players()) net.godwand.skill.SkillAccess.sync(player, config);
    }
}
