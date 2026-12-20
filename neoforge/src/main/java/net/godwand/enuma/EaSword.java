package net.godwand.enuma;

import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;

/** Preserve the registry id for existing preview saves. New cosmetics use vanilla swords. */
public final class EaSword extends SwordItem {
    public EaSword() {
        super(Tiers.NETHERITE, new Properties().fireResistant()
                .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 3, -2.4f)));
    }
}
