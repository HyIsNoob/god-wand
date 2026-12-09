package net.godwand.client;

import net.godwand.skill.IceDomainSequence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;

/**
 * The frost aura's sounds (owner, 2026-12-09: "âm thanh aura thì bạn tự làm"; built by tools/ice-sfx/aura.py): an inhale over the charge,
 * the burst, a hum held while it lasts with a thump at each surge, and the release when let go. All placed at the caster.
 */
final class IceAuraSounds {
    private IceAuraSounds() {}

    /** Volume past 1 only widens how far a sound carries (16 blocks a unit): heard from 48 blocks. */
    private static final float REACH = 3f;
    private static final Map<Integer, Hum> HUMS = new HashMap<>();

    /** Each tick of a held aura, {@code held} ticks after it began. */
    static void held(Minecraft client, Entity caster, long held) {
        if (held == 1) play(client, "ice_aura_charge", caster);
        if (held == IceDomainSequence.AURA_CHARGE) play(client, "ice_aura_burst", caster);
        else if (held > IceDomainSequence.AURA_CHARGE && held % IceDomainSequence.AURA_PULSE == 0) play(client, "ice_aura_pulse", caster);
        if (held < IceDomainSequence.AURA_CHARGE) return;
        Hum h = HUMS.get(caster.getId());
        if (h == null || h.isStopped() || h.releasing) {
            h = new Hum(caster);
            HUMS.put(caster.getId(), h);
            client.getSoundManager().play(h);
        }
        h.seen = caster.level().getGameTime();
    }

    static void reset() {
        for (Hum h : HUMS.values()) h.releasing = true;
        HUMS.clear();
    }

    private static SoundEvent event(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand", name));
    }

    private static void play(Minecraft client, String name, Entity at) {
        client.getSoundManager().play(new SimpleSoundInstance(event(name), SoundSource.PLAYERS, REACH, 1f, RandomSource.create(),
                at.getX(), at.getY() + 1.0, at.getZ()));
    }

    /** The hum: follows the caster, in under the burst; the tick after the aura stops being held it sounds the release and dies away. */
    private static final class Hum extends AbstractTickableSoundInstance {
        final Entity caster;
        long seen;
        boolean releasing;

        Hum(Entity caster) {
            super(event("ice_aura_hum"), SoundSource.PLAYERS, RandomSource.create());
            this.caster = caster;
            this.seen = caster.level().getGameTime();
            looping = true; delay = 0; volume = REACH;   // its reach is set from the volume it starts at
            x = caster.getX(); y = caster.getY() + 1.0; z = caster.getZ();
        }

        @Override
        public void tick() {
            if (!releasing && (caster.isRemoved() || caster.level().getGameTime() - seen > 1)) {
                releasing = true;
                if (!caster.isRemoved()) play(Minecraft.getInstance(), "ice_aura_release", caster);
            }
            if (!caster.isRemoved()) { x = caster.getX(); y = caster.getY() + 1.0; z = caster.getZ(); }
            if (releasing) volume = Math.min(volume, 1f) - 1f / 6f;
            if (volume <= 0f) { volume = 0f; stop(); }
        }
    }
}
