package net.godwand.neoforge.client.crimson;

import java.util.HashMap;
import java.util.Map;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Sounds of the ki kit. They are stereo mixes that the game cannot place in the world, so the distance to the caster is worked out here.
 * Casters hear their own at full strength wherever the cutscene camera flies.
 */
final class KiSound extends AbstractTickableSoundInstance {
    private static final Minecraft mc = Minecraft.getInstance();
    /** The latest of each cue for each caster. */
    private static final Map<String, KiSound> voices = new HashMap<>();
    private final Object world = mc.level;
    private final int owner;
    private final double reach;
    /** Where it stays. Null follows the caster. */
    private final Vec3 place;
    private float gain;
    /** Ticks since a loop was last asked for. */
    private int idle;
    private boolean ending;

    private KiSound(String cue, int owner, Vec3 place, double reach, float gain, boolean loop) { this(cue, owner, place, reach, gain, loop, 1); }

    private KiSound(String cue, int owner, Vec3 place, double reach, float gain, boolean loop, float pace) {
        super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand", "ki." + cue)), SoundSource.PLAYERS, RandomSource.create());
        this.owner = owner;
        this.place = place;
        this.reach = reach;
        this.gain = gain;
        looping = loop;
        pitch = pace;
        relative = true;
        attenuation = Attenuation.NONE;
        float target = target();
        // The engine never starts a silent sound.
        volume = loop ? Math.min(target, .001f) : target;
        if (target <= 0) return;
        voices.put(cue + owner, this);
        mc.getSoundManager().play(this);
    }

    static void play(String cue, int owner, Vec3 place, double reach, double gain) { new KiSound(cue, owner, place, reach, (float) gain, false); }

    static void play(String cue, int owner, double reach, double gain) { play(cue, owner, null, reach, gain); }

    /** Starts a timed track at another pace, for a scene that is shorter than the one it was made for. */
    static void pace(String cue, int owner, double reach, double gain, double pace) { new KiSound(cue, owner, null, reach, (float) gain, false, (float) pace); }

    /** Keeps a loop going for this tick. It fades by itself once nobody asks for it. */
    static void hold(String cue, int owner, double reach, double gain, double pitch) {
        KiSound loop = voices.get(cue + owner);
        if (loop == null || loop.ending || loop.world != mc.level || !mc.getSoundManager().isActive(loop)) loop = new KiSound(cue, owner, null, reach, (float) gain, true);
        loop.gain = (float) gain;
        loop.pitch = (float) pitch;
        loop.idle = 0;
    }

    static void cut(String cue, int owner) {
        KiSound voice = voices.remove(cue + owner);
        if (voice != null) voice.ending = true;
    }

    private float target() {
        if (mc.player == null || mc.level == null) return 0;
        float full = gain * GodWandConfig.CLIENT.soundVolume;
        if (owner == mc.player.getId()) return full;
        var caster = mc.level.getEntity(owner);
        Vec3 at = place != null ? place : caster == null ? null : caster.position();
        return at == null ? 0 : full * carry(mc.player.position().distanceTo(at), reach);
    }

    /** Whole up to a third of the way, gone at the end of it. */
    static float carry(double distance, double reach) { return (float) Math.clamp(1.5 * (1 - distance / reach), 0, 1); }

    @Override public void tick() {
        if (world != mc.level || mc.player == null) { stop(); return; }
        var caster = mc.level.getEntity(owner);
        if (looping && ++idle > 2 || place == null && caster != null && !caster.isAlive()) ending = true;
        float target = ending ? 0 : target();
        volume += Math.clamp(target - volume, -.07f, .07f);
        if (ending && volume <= 0) stop();
    }
}
