package net.godwand.skill;

import net.godwand.api.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Asks and tells addons about each move. Player casts only: entity casts never come through here. */
public final class SpellCasts {
    private SpellCasts() {}
    private static final System.Logger LOG = System.getLogger("godwand");
    /** A denial of the same move is repeated in the action bar at most this often. */
    private static final int NOTICE_TICKS = 20;

    private static final class Hook<T> {
        final T addon;
        boolean warned;
        Hook(T addon) { this.addon = addon; }
        /** The addon's answer, or {@code fallback} if it failed or gave none. */
        <R> R ask(Function<T, R> call, R fallback) {
            Throwable failure = null;
            try {
                R answer = call.apply(addon);
                if (answer != null) return answer;
            } catch (Throwable thrown) {
                if (thrown instanceof VirtualMachineError fatal) throw fatal;
                failure = thrown;
            }
            if (!warned) {
                warned = true;
                LOG.log(System.Logger.Level.WARNING, "Ignoring failing addon " + addon.getClass().getName(), failure);
            }
            return fallback;
        }
    }
    private static final CopyOnWriteArrayList<Hook<CastCheck>> CHECKS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Hook<SpellCastListener>> LISTENERS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Hook<CooldownModifier>> MODIFIERS = new CopyOnWriteArrayList<>();
    private record Notice(java.lang.ref.WeakReference<ServerPlayer> owner, SpellMove move, int tick) {}
    private static final Map<ServerPlayer, Notice> NOTICES = new WeakHashMap<>();

    private static synchronized <T> void add(CopyOnWriteArrayList<Hook<T>> hooks, T addon) {
        if (addon != null && hooks.stream().noneMatch(h -> h.addon == addon)) hooks.add(new Hook<>(addon));
    }
    private static synchronized <T> void remove(CopyOnWriteArrayList<Hook<T>> hooks, T addon) {
        hooks.removeIf(h -> h.addon == addon);
    }
    public static void register(CastCheck check) { add(CHECKS, check); }
    public static void unregister(CastCheck check) { remove(CHECKS, check); }
    public static void register(SpellCastListener listener) { add(LISTENERS, listener); }
    public static void unregister(SpellCastListener listener) { remove(LISTENERS, listener); }
    public static void register(CooldownModifier modifier) { add(MODIFIERS, modifier); }
    public static void unregister(CooldownModifier modifier) { remove(MODIFIERS, modifier); }

    public static boolean allow(Player player, SpellMove move) { return allow(player, move, 0, 0, false); }

    /**
     * The last condition of a cast, before it changes anything. True: the cast has been announced and must happen now.
     * False: end it as if the player had cancelled it, without a cooldown.
     */
    public static boolean allow(Player player, SpellMove move, int level, double charge, boolean boosted) {
        if (!(player instanceof ServerPlayer server) || CHECKS.isEmpty() && LISTENERS.isEmpty()) return true;
        var cast = new SpellCast(move, level, (float) Math.max(0, Math.min(1, charge)), boosted);
        for (var hook : CHECKS) {
            var answer = hook.ask(check -> check.check(server, cast), CastCheck.Result.allow());
            if (answer.allowed()) continue;
            if (answer.message() != null) explain(server, move, answer.message());
            return false;
        }
        for (var hook : LISTENERS) hook.ask(listener -> { listener.onSpellCast(server, cast); return true; }, true);
        return true;
    }

    /** The cooldown to use where the configuration asks for {@code ticks}. Animation locks are the caller's to keep. */
    public static int cooldown(Player player, SpellMove move, int ticks) {
        if (!(player instanceof ServerPlayer server)) return ticks;
        for (var hook : MODIFIERS) {
            int before = ticks;
            ticks = Math.max(0, Math.min(SkillCooldownState.MAX_TICKS, hook.ask(m -> m.modify(server, move, before), before)));
        }
        return ticks;
    }

    private static void explain(ServerPlayer player, SpellMove move, Component message) {
        var last = NOTICES.get(player);
        int now = player.tickCount;
        if (last != null && last.owner.get() == player && last.move == move && now >= last.tick && now - last.tick < NOTICE_TICKS) return;
        // Equal network ids can belong to two entities (respawn): replace the key as well as the value.
        NOTICES.remove(player);
        NOTICES.put(player, new Notice(new java.lang.ref.WeakReference<>(player), move, now));
        player.displayClientMessage(message, true);
    }
}
