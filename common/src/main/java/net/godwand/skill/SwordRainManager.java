package net.godwand.skill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

/** Server owns the Sword Rain lifecycle (BUILD, WAIT, ATTACK, END), targeting, damage and the fissure. */
public final class SwordRainManager {
    private SwordRainManager() {}

    public static boolean click(ServerPlayer player, InteractionHand hand) { return false; }
}
