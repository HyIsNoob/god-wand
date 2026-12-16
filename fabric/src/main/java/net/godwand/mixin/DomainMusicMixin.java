package net.godwand.mixin;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.godwand.neoforge.client.DomainMusic;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;

// Fabric owns SoundEngine's stream redirect. Resume only our score on dimension change.
@Mixin(value=DomainMusic.class, remap=false)
abstract class DomainMusicMixin implements FabricSoundInstance {
    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary buffers, ResourceLocation id, boolean loop) {
        DomainMusic music = (DomainMusic)(Object)this;
        return music.getStream(buffers, music.getSound(), loop);
    }
}
