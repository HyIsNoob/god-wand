package net.godwand.neoforge.client;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** One local score for the listener's domain. The room takes precedence over overlapping shrines. */
public final class DomainMusic extends AbstractTickableSoundInstance {
    private static final int FADE = 30;
    private static final Minecraft mc = Minecraft.getInstance();
    private static DomainMusic current;
    private static Request wanted;
    // A room can expire locally a few ticks before the dimension change stops all channels.
    private static DomainMusic roomTail;
    private final Object world = mc.level;
    private final Request cue;
    private int remaining = FADE;
    private int age;
    private record Request(boolean gojo, int owner, int tick, int priority) {}

    public static void request(boolean gojo, int owner, int tick, boolean room) {
        int priority = room ? 3 : owner == mc.player.getId() ? 2 : 1;
        if (wanted == null || priority > wanted.priority)
            wanted = new Request(gojo, owner, Math.max(0,tick), priority);
    }

    public static void logout() {
        wanted = null;
        current = roomTail = null;
    }

    public static void update() {
        Request next = wanted;
        wanted = null;
        if (mc.level == null || mc.player == null) return;
        if (mc.isPaused()) return;
        boolean audible = mc.player.isAlive() && GodWandConfig.CLIENT.domainBgmVolume > 0;
        if (!audible) { next = null; roomTail = null; }
        if (current != null && current.world != mc.level) current = null;
        if (roomTail != null && roomTail.world != mc.level) {
            var old = roomTail;
            roomTail = null;
            if (next == null && old.remaining > 0)
                new DomainMusic(new Request(true,old.cue.owner,old.age,0),old.remaining);
        }
        if (next == null || (!next.gojo && next.tick >= 1810)) { current = null; return; }
        if (current == null || next.owner != current.cue.owner || next.gojo != current.cue.gojo
                || next.tick < 3 && current.age > 8) current = new DomainMusic(next, FADE);
        if (next.priority == 3) roomTail = current;
    }

    private DomainMusic(Request request, int fadeTicks) {
        super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand",
                request.gojo ? "bgm.gojo" : "bgm.sukuna")), SoundSource.PLAYERS, RandomSource.create());
        cue = request;
        age = request.tick;
        looping = request.gojo;
        relative = true;
        attenuation = Attenuation.NONE;
        remaining = fadeTicks;
        volume = gain();
        mc.getSoundManager().play(this);
    }

    @Override public void tick() {
        age++;
        if (this != current && --remaining <= 0) { stop(); return; }
        volume = gain();
    }

    private float gain() {
        float t = remaining / (float) FADE;
        return GodWandConfig.CLIENT.domainBgmVolume * t * t * (3 - 2 * t);
    }

    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean loop) {
        var stream = buffers.getStream(sound.getPath(), loop);
        if (cue.tick < 3) return stream;
        // Seek off the render thread. Both bundled streams are 48 kHz mono PCM after decoding.
        long frames = cue.tick * 2400L;
        long offset = loop ? frames % 3071232L : frames;
        return stream.thenApplyAsync(audio -> {
            try {
                long bytes = offset * audio.getFormat().getFrameSize();
                while (bytes > 0) {
                    int n = audio.read((int)Math.min(65536,bytes)).remaining();
                    if (n == 0) break;
                    bytes -= n;
                }
                return audio;
            } catch (IOException e) {
                try { audio.close(); } catch (IOException suppressed) { e.addSuppressed(suppressed); }
                throw new CompletionException(e);
            }
        }, net.minecraft.Util.nonCriticalIoPool());
    }
}

