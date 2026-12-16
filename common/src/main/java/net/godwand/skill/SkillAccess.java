package net.godwand.skill;

import net.godwand.api.*;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.item.WandSkillLock;
import net.godwand.network.SkillAccessPayload;
import net.godwand.platform.Services;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToIntFunction;

/** Server decisions are live. The client snapshot is for prediction only. */
public final class SkillAccess {
    private SkillAccess() {}
    private static final System.Logger LOG = System.getLogger("godwand");
    private static final class Registration {
        final SkillGate gate;
        boolean warned;
        Registration(SkillGate gate) { this.gate = gate; }
        boolean allows(ServerPlayer player, GodWandSkill skill) {
            try {
                return gate.allows(player, skill);
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) throw fatal;
                if (!warned) {
                    warned = true;
                    LOG.log(System.Logger.Level.WARNING, "Ignoring failing skill gate " + gate.getClass().getName(), failure);
                }
                return true;
            }
        }
    }
    private static final CopyOnWriteArrayList<Registration> GATES = new CopyOnWriteArrayList<>();
    private record Sent(java.lang.ref.WeakReference<ServerPlayer> owner, SkillAccessPayload mask) {}
    private static final WeakHashMap<ServerPlayer, Sent> LAST = new WeakHashMap<>();
    private static volatile ToIntFunction<ServerPlayer> domains = p -> -1;
    private static volatile SkillAccessPayload client;

    public static synchronized void register(SkillGate gate) {
        if (gate != null && GATES.stream().noneMatch(r -> r.gate == gate)) GATES.add(new Registration(gate));
    }
    public static synchronized void unregister(SkillGate gate) {
        GATES.removeIf(r -> r.gate == gate);
    }
    /** Internal loader hook. Domain bits are an allow-list. */
    public static void domainSource(ToIntFunction<ServerPlayer> source) { domains = source; }
    public static void receive(SkillAccessPayload update) { client = update; }
    public static int clientGated() {
        var mask = client;
        return mask == null ? 0 : mask.gated() & ~mask.config();
    }
    public static int clientDomain() { return client == null ? -1 : client.domains(); }

    private static boolean gated(ServerPlayer player, int mode) {
        if (GATES.isEmpty()) return false;
        GodWandSkill skill = GodWandSkill.fromMode(mode);
        for (Registration registration : GATES)
            if (!registration.allows(player, skill)) return true;
        return false;
    }

    public static boolean allows(Player player, int mode) { return check(player, mode, false); }
    public static boolean request(Player player, int mode) { return check(player, mode, true); }

    private static boolean check(Player player, int mode, boolean explain) {
        if (player == null || mode < 0 || mode >= GodWandItem.TOTAL_MODES) return false;
        int bit = 1 << mode;
        if (!(player instanceof ServerPlayer server)) {
            var snapshot = client;
            if (snapshot != null) {
                if (explain && (clientGated() & bit) != 0) GodWandItem.explainLock(player, mode, true);
                return (snapshot.blocked() & bit) == 0;
            }
            var stack = player.getMainHandItem().getItem() instanceof GodWandItem
                    ? player.getMainHandItem() : player.getOffhandItem();
            return (WandSkillLock.disabledMask(stack) & bit) == 0;
        }
        boolean disabled = GodWandConfig.SERVER.skillDisabled(mode);
        boolean locked = !disabled && gated(server, mode);
        if (explain && (disabled || locked)) GodWandItem.explainLock(server, mode, locked);
        return !disabled && !locked && (domains.applyAsInt(server) & bit) != 0;
    }

    static SkillAccessPayload snapshot(ServerPlayer player, int config) {
        int locked = 0;
        if (!GATES.isEmpty()) {
            for (int mode = 0; mode < GodWandItem.TOTAL_MODES; mode++)
                if (gated(player, mode)) locked |= 1 << mode;
        }
        return new SkillAccessPayload(config, domains.applyAsInt(player), locked);
    }
    public static void sync(ServerPlayer player, int config) {
        var next = snapshot(player, config);
        var last = LAST.get(player);
        var previous = last != null && last.owner.get() == player ? last.mask : null;
        if (!next.equals(previous)) {
            if (previous == null) LAST.remove(player);
            LAST.put(player, new Sent(new java.lang.ref.WeakReference<>(player), next));
            int newlyBlocked = next.blocked() & ~(previous == null ? 0 : previous.blocked());
            if (newlyBlocked != 0) interrupt(player, newlyBlocked);
            Services.NETWORK.sendToPlayer(player, next);
        }
        WandSkillLock.stamp(player.getMainHandItem(), next);
        WandSkillLock.stamp(player.getOffhandItem(), next);
    }
    /** Invoke once at commitment, never for a cooldown update, hit or charge tick. */
    public static void cast(Player player, int mode) {
        if (player instanceof ServerPlayer server) GodWandApi.notifyPlayerCast(server, GodWandSkill.fromMode(mode));
    }

    private static boolean has(int bits, int mode) { return (bits & (1 << mode)) != 0; }
    private static void interrupt(ServerPlayer p, int mask) {
        if (has(mask, GodWandItem.MODE_BLUE_RED)) BlueRedManager.cancelDomainHolds(p);
        if (has(mask, GodWandItem.MODE_FUGA)) FugaManager.cancelCharge(p);
        if (has(mask, GodWandItem.MODE_ATOMIC)) AtomicManager.cancelCharge(p);
        if (has(mask, GodWandItem.MODE_SUPERNOVA)) SupernovaManager.cancelCharge(p);
        if (has(mask, GodWandItem.MODE_BLOCK_DOMINION)) BlockDominionManager.cancelCharge(p);
        if (has(mask, GodWandItem.MODE_SWORD_RAIN)) SwordRainManager.interrupt(p);
        if (has(mask, GodWandItem.MODE_SILENT_GATE)) SilentGateManager.interrupt(p);
        if (has(mask, GodWandItem.MODE_ICE_DOMAIN)) IceDomainManager.releaseAura(p);
        if (has(mask, GodWandItem.MODE_SPATIAL_PATH) && SpatialPathWalker.isActive(p)) SpatialPathWalker.deactivate(p);
        if (p.getUseItem().getItem() instanceof GodWandItem && has(mask, GodWandItem.getSkillMode(p.getUseItem())))
            p.stopUsingItem();
    }
}
