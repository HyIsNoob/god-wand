package net.godwand.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Ice Domain lifecycle and entity-freeze events sent to the caster and nearby viewers.
 * Phases: START (entityIds optionally {radiusBlocks, domainTicks, freezeTicks}),
 * FREEZE (entity IDs frozen this tick), SHATTER (single shattered entity ID + center position),
 * THAW (entity IDs released), END, CANCEL.
 */
public record IceDomainPayload(int phase, int casterId, long startedAt, double x, double y, double z, int[] entityIds)
        implements CustomPacketPayload {
    public static final int START = 0;
    public static final int FREEZE = 1;
    public static final int SHATTER = 2;
    public static final int THAW = 3;
    public static final int END = 4;
    public static final int CANCEL = 5;
    /** The dragon dive: x, y, z the strike point, entityIds {from x, y, z} where it forms, startedAt its start tick. */
    public static final int DIVE = 6;
    /** The frost aura of a caster holding right click in their domain: entityIds {1} while held, {0} when let go. */
    public static final int AURA = 7;
    /** The world slash: pos is where the cut starts, ids {heading x * 10000, heading z * 10000}. */
    public static final int SLASH = 8;
    public static final int MAX_IDS = 256;

    public IceDomainPayload {
        if (phase < START || phase > SLASH || casterId < 0 || entityIds == null || entityIds.length > MAX_IDS) {
            throw new IllegalArgumentException("Invalid Ice Domain payload");
        }
        for (double c : new double[]{x, y, z}) {
            if (!Double.isFinite(c) || Math.abs(c) > 30_000_000) {
                throw new IllegalArgumentException("Invalid Ice Domain coordinate");
            }
        }
    }

    public static final Type<IceDomainPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath("godwand", "ice_domain"));

    public static final StreamCodec<RegistryFriendlyByteBuf, IceDomainPayload> CODEC = new StreamCodec<>() {
        @Override
        public IceDomainPayload decode(RegistryFriendlyByteBuf buf) {
            int phase = buf.readVarInt();
            int casterId = buf.readVarInt();
            long startedAt = buf.readLong();
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            int n = buf.readVarInt();
            if (n < 0 || n > MAX_IDS) {
                throw new IllegalArgumentException("Invalid Ice Domain entity count");
            }
            int[] ids = new int[n];
            for (int i = 0; i < n; i++) {
                ids[i] = buf.readVarInt();
            }
            return new IceDomainPayload(phase, casterId, startedAt, x, y, z, ids);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, IceDomainPayload v) {
            buf.writeVarInt(v.phase);
            buf.writeVarInt(v.casterId);
            buf.writeLong(v.startedAt);
            buf.writeDouble(v.x);
            buf.writeDouble(v.y);
            buf.writeDouble(v.z);
            buf.writeVarInt(v.entityIds.length);
            for (int id : v.entityIds) {
                buf.writeVarInt(id);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
