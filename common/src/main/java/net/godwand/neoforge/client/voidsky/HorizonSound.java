package net.godwand.neoforge.client.voidsky;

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

final class HorizonSound extends AbstractTickableSoundInstance {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final Map<Integer,HorizonSound> openings = new HashMap<>();
    private static HorizonSound bed, wave;
    private final Object world = mc.level;
    private final Vec3 source;
    private final float gain;
    private boolean ending;

    private HorizonSound(String cue, Vec3 source, float gain, boolean loop) {
        super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand","horizon."+cue)),
                SoundSource.PLAYERS, RandomSource.create());
        this.source = source;
        this.gain = gain;
        looping = loop;
        relative = true;
        attenuation = Attenuation.NONE;
        volume = loop ? .001f : target();
        if (Boolean.getBoolean("godwand.traceHorizon")) {
            System.out.println("HORIZON STEM " + System.nanoTime() + " " + cue + " " + volume);
        }
        if (volume > 0) mc.getSoundManager().play(this);
    }

    private float target() {
        if (mc.player == null) return 0;
        double distance = source == null ? 0 : mc.player.position().distanceTo(source);
        return (float)(gain * GodWandConfig.CLIENT.soundVolume * Math.clamp((64-distance)/32,0,1));
    }

    static void open(int owner, Vec3 center) {
        cancel(owner);
        if (mc.player != null && mc.player.position().distanceToSqr(center)<4096)
            openings.put(owner,new HorizonSound("open",center,.93f,false));
    }

    static void cancel(int owner) {
        var old = openings.remove(owner);
        if (old != null) old.ending = true;
    }

    static void arrive(boolean reveal) {
        if (bed != null) return;
        if (reveal) wave = new HorizonSound("arrival",null,.92f,false);
        bed = new HorizonSound("loop",null,.34f,true);
    }

    static void shatter(Vec3 center) {
        if (mc.player != null && mc.player.position().distanceToSqr(center)<4096)
            new HorizonSound("close",center,.69f,false);
    }

    static void reset() {
        openings.values().forEach(s -> s.ending = true);
        openings.clear();
        if (bed != null) bed.ending = true;
        if (wave != null) wave.ending = true;
        bed = wave = null;
    }

    @Override public void tick() {
        if (world != mc.level || mc.player == null) { stop(); return; }
        if (ending) {
            volume -= .12f;
            if (volume <= 0) stop();
        } else {
            float step = looping ? .02f : .15f;
            volume += Math.clamp(target()-volume,-step,step);
        }
    }
}

