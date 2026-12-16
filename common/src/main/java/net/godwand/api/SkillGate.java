package net.godwand.api;

import net.minecraft.server.level.ServerPlayer;

/**
 * A server-only veto on a player's use of a skill. Called for every skill and
 * player each tick, and at input time. Use a cheap, side-effect-free lookup
 * in memory. Do not perform I/O or recursively query isSkillAllowed here.
 * A failing registration is logged once and abstains on each failed call.
 */
@FunctionalInterface
public interface SkillGate {
    boolean allows(ServerPlayer player, GodWandSkill skill);
}
