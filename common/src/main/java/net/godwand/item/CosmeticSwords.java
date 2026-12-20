package net.godwand.item;

import net.godwand.config.WandSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;

public final class CosmeticSwords {
    private CosmeticSwords() {}
    public static WandSkin skin(ItemStack sword) {
        if (!sword.is(Items.NETHERITE_SWORD)) return null;
        Component name = sword.get(DataComponents.CUSTOM_NAME);
        return name == null ? null : WandSkin.cosmeticName(name.getString());
    }
    public static void presets(java.util.function.Consumer<ItemStack> add) {
        for (String name : WandSkin.COSMETIC_NAMES) {
            ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            add.accept(sword);
        }
    }
}
