package net.godwand.client;

import net.godwand.client.SwordRainRenderer.Frame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sword Rain's two timed tracks, made by the owner (2026-11-29): "active" from the cast through the summon and the hold, cut the moment the swords
 *  are unleashed (by the click, or by the server when the wait runs out), and "unleash" from there to the end. Called off, both fade out. */
final class SwordRainSoundscape {
    private SwordRainSoundscape() {}
    static final float ACTIVE = 1f, UNLEASH = 1f;
    /** The whole cast fades out for a listener this far from its caster. */
    static final double REACH = 220;

    private static final class Cast { Track active, unleash; boolean started, unleashed; }
    private static final Map<Integer, Cast> CASTS = new HashMap<>();

    static void tick(Minecraft client, List<Frame> frames) {
        if (frames.isEmpty() && CASTS.isEmpty()) return;
        CASTS.entrySet().removeIf(e -> {
            for (Frame f : frames) if (f.casterId() == e.getKey()) return false;
            stop(e.getValue());  // cancelled (or gone): fade out
            return true;
        });
        if (client.player == null) return;
        for (Frame f : frames) {
            Cast c = CASTS.computeIfAbsent(f.casterId(), id -> new Cast());
            float gain = (float) Mth.clamp(1.25 - f.anchor().distanceTo(client.player.position()) / REACH, 0, 1);
            // Each track starts on its beat, or as near it as this client could; a listener who arrives well after hears nothing of it.
            if (!c.started && f.attackAge() < 0 && f.age() < 40) { c.started = true; c.active = play(client, "sword_active", ACTIVE * gain); }
            if (!c.unleashed && f.attackAge() >= 0) {
                c.unleashed = true;
                if (c.active != null) c.active.cut();
                if (f.attackAge() < 40) c.unleash = play(client, "sword_unleash", UNLEASH * gain);
            }
            if (c.active != null && !c.unleashed) c.active.target = ACTIVE * gain;
            if (c.unleash != null) c.unleash.target = UNLEASH * gain;
        }
    }

    private static Track play(Minecraft client, String sound, float volume) {
        var t = new Track(id(sound), volume);
        client.getSoundManager().play(t);
        return t;
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("godwand", path); }

    private static void stop(Cast c) { for (Track t : new Track[]{c.active, c.unleash}) if (t != null) t.target = 0; }

    static void reset() {
        if (CASTS.isEmpty()) return;
        CASTS.values().forEach(SwordRainSoundscape::stop);
        CASTS.clear();
    }

    /** A track at full level from its first sample (its opening beat must be heard); it dies away over a second at target 0, in four ticks when cut. */
    private static final class Track extends AbstractTickableSoundInstance {
        float target, fade = .03f;
        void cut() { target = 0; fade = .25f; }
        Track(ResourceLocation sound, float start) {
            super(SoundEvent.createVariableRangeEvent(sound), SoundSource.PLAYERS, RandomSource.create());
            looping = false; delay = 0; relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = Math.max(.001f, start); target = start;
        }
        public void tick() {
            if (target <= 0) { volume -= fade; if (volume <= 0) { volume = 0; stop(); } }
            else volume += Mth.clamp(target - volume, -.03f, .03f);
        }
    }
}
