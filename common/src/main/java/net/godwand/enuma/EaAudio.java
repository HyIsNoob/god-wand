package net.godwand.enuma;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** One audio voice per cast. Late observers enter the bed without replaying earlier transients. */
final class EaAudio {
    private int cue = -1;
    private Voice current;
    private static class Voice extends AbstractTickableSoundInstance {
        Voice(String id, Vec3 at, boolean loop, boolean caster, boolean fadeIn) {
            super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("godwand","enuma."+id)),
                    SoundSource.PLAYERS,RandomSource.create());
            looping = loop;
            delay = 0;
            // The cinematic camera can travel far beyond the positional sound radius.
            if (caster) {
                relative = true;
                attenuation = Attenuation.NONE;
            }
            volume = fadeIn ? .35f : 1f;
            place(at);
        }
        void place(Vec3 at) {
            if (!relative) { x = at.x; y = at.y; z = at.z; }
        }
        private boolean leaving;
        /** The next cue needs a tick or two to load. Fade under it, a hard stop left 50-90 ms of silence. */
        void leave() { leaving = true; }
        @Override public void tick() {
            if (leaving) {
                volume -= .25f;
                if (volume <= 0) stop();
            } else if (looping && !isStopped()) volume = Math.min(1f, volume + .22f);
        }
        void cut() {
            volume = 0;
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }
    }
    /** The blast rings on after the cast has ended. Anything earlier stops with it. */
    void stop() { if (current != null && cue != 3) current.cut(); current = null; }
    void update(EaView v) {
        float r = v.releaseAge()-EaClock.WINDUP;
        int next = v.cancelAge() >= 0 ? 4 : r >= EaClock.BURST ? 3 : v.releaseAge() >= 0 ? 2 : v.age() >= EaClock.READY ? 1 : 0;
        Vec3 at = v.origin();
        var listener = Minecraft.getInstance().player;
        if (r >= 4 && listener != null) {
            double s = listener.getEyePosition().subtract(at).dot(v.direction());
            double end = v.length()*Math.min(1,(r-3)/EaGeometry.TRAVEL);
            at = at.add(v.direction().scale(Math.max(0,Math.min(end,s))));
        }
        if (cue == 1 && next == 1 && current != null && !Minecraft.getInstance().getSoundManager().isActive(current)
                && ((int)v.age()) % 40 == 0) cue = -1;
        if (next != cue) {
            // Draw already ends on the hold loop's lead-in. Only listeners
            // joining mid-cast need the soft entrance into that loop.
            boolean fadeIn = next == 1 && (cue != 0 || current == null);
            if (current != null) current.leave();
            current = null;
            cue = next;
            if (next == 0 && v.age() > 4 || next == 2 && v.releaseAge() > 4 || next == 3 && r > EaClock.BURST+4 || next == 4 && v.cancelAge() > 3) return;
            String id = switch (cue) {
                case 0 -> "draw";
                case 1 -> "hold";
                case 2 -> "storm";
                case 3 -> "collapse";
                default -> "cancel";
            };
            current = new Voice(id,at,cue == 1,listener != null && listener.getId() == v.ownerId(),fadeIn);
            Minecraft.getInstance().getSoundManager().play(current);
        }
        if (current != null) current.place(at);
    }
}
