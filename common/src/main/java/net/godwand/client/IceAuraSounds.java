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
import net.minecraft.world.phys.Vec3;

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
    private static final Map<Integer, Charge> CHARGES = new HashMap<>();
    /**
     * (owner, 2026-12-10: aura then slash at once played the aura's charge out over the slash, "hơi ồn") the inhale waits this many ticks,
     * so a tap straight into the slash is silent, and fades out within a few ticks if the aura is let go before it bursts.
     */
    private static final int CHARGE_DELAY = 3;

    /** Each tick of a held aura, {@code held} ticks after it began. */
    static void held(Minecraft client, Entity caster, long held) {
        if (held == CHARGE_DELAY) {
            Charge ch = new Charge(caster);
            CHARGES.put(caster.getId(), ch);
            client.getSoundManager().play(ch);
        }
        Charge ch = CHARGES.get(caster.getId());
        if (ch != null) ch.seen = caster.level().getGameTime();
        if (held >= IceDomainSequence.AURA_CHARGE) CHARGES.remove(caster.getId());   // it burst: the inhale plays out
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

    /**
     * (owner, 2026-12-10: the owner's own sounds for the domain, the lance and the slash, "chạy từ lúc bấm đến hết") each played once from
     * the moment it is cast: for its caster heard as their own (their camera flies far off in the cutscene), for others from where it was cast.
     * Not when only learned of later (joining while it runs).
     */
    static void cast(Minecraft client, String name, int casterId, long startedAt, Vec3 at, float reach) {
        if (client.level == null || client.level.getGameTime() - startedAt > 10) return;
        boolean own = client.player != null && client.player.getId() == casterId;
        Cue cue = new Cue(event(name), own, own ? 1f : reach, at);
        client.getSoundManager().play(cue);
        if (name.equals("ice_domain_cast")) {
            Cue old = DOMAINS.put(casterId, cue);
            if (old != null) old.cut = true;
        }
    }

    /** (owner, 2026-12-10: "dừng tiếng khi hủy") the domain's sound fades out over a few ticks when the domain is ended early. */
    static void domainEnded(int casterId) {
        Cue cue = DOMAINS.remove(casterId);
        if (cue != null) cue.cut = true;
    }

    private static final Map<Integer, Cue> DOMAINS = new HashMap<>();

    /** How loud the domain's ambience sits (it is quiet by design: under the moves, not over them). */
    private static final float AMBIENCE = 0.5f;
    private static Ambience ambience;

    /** Each client tick: the ambience fades in (two seconds) while the player is under a live domain and out (three) when not. */
    static void ambience(Minecraft client, boolean under) {
        if (under && (ambience == null || ambience.isStopped())) {
            ambience = new Ambience();
            client.getSoundManager().play(ambience);
        }
        if (ambience != null) ambience.under = under;
    }

    private static final class Ambience extends AbstractTickableSoundInstance {
        boolean under = true;

        Ambience() {
            super(event("ice_domain_ambience"), SoundSource.AMBIENT, RandomSource.create());
            looping = true; delay = 0; volume = 0.001f;
            relative = true; attenuation = Attenuation.NONE; x = 0; y = 0; z = 0;
        }

        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            volume = under ? Math.min(AMBIENCE, volume + AMBIENCE / 40f) : volume - AMBIENCE / 60f;
            if (volume <= 0f) { volume = 0f; stop(); }
        }
    }

    /** A cast's sound, played through to its end unless cut (then faded out in five ticks). */
    private static final class Cue extends AbstractTickableSoundInstance {
        boolean cut;

        Cue(SoundEvent e, boolean own, float volume, Vec3 at) {
            super(e, SoundSource.PLAYERS, RandomSource.create());
            this.volume = volume; delay = 0;
            if (own) { relative = true; attenuation = Attenuation.NONE; x = 0; y = 0; z = 0; }
            else { x = at.x; y = at.y + 1.0; z = at.z; }
        }

        @Override
        public void tick() {
            if (cut) volume = Math.min(volume, 1f) - 1f / 5f;
            if (volume <= 0f) { volume = 0f; stop(); }
        }
    }

    static void reset() {
        for (Hum h : HUMS.values()) h.releasing = true;
        HUMS.clear();
        for (Charge c : CHARGES.values()) c.cut = true;
        CHARGES.clear();
        for (Cue c : DOMAINS.values()) c.cut = true;
        DOMAINS.clear();
        if (ambience != null) ambience.under = false;
        ambience = null;
    }

    private static SoundEvent event(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand", name));
    }

    private static void play(Minecraft client, String name, Entity at) {
        client.getSoundManager().play(new SimpleSoundInstance(event(name), SoundSource.PLAYERS, REACH, 1f, RandomSource.create(),
                at.getX(), at.getY() + 1.0, at.getZ()));
    }

    /** The inhale over the charge: cut off softly if the aura is let go before it bursts (straight into a slash, say). */
    private static final class Charge extends AbstractTickableSoundInstance {
        final Entity caster;
        long seen;
        boolean cut;

        Charge(Entity caster) {
            super(event("ice_aura_charge"), SoundSource.PLAYERS, RandomSource.create());
            this.caster = caster;
            this.seen = caster.level().getGameTime();
            delay = 0; volume = REACH;
            x = caster.getX(); y = caster.getY() + 1.0; z = caster.getZ();
        }

        @Override
        public void tick() {
            if (!cut && CHARGES.get(caster.getId()) == this && (caster.isRemoved() || caster.level().getGameTime() - seen > 1)) {
                cut = true;
                CHARGES.remove(caster.getId());
            }
            if (cut) volume = Math.min(volume, 1f) - 1f / 4f;
            if (volume <= 0f) { volume = 0f; stop(); }
        }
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
