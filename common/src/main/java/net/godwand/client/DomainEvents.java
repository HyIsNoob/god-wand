package net.godwand.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.player.Input;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import java.util.List;
import java.util.function.Consumer;

/** Small loader-neutral frame snapshots. Cancellation is propagated by the platform hooks. */
public final class DomainEvents {
    private DomainEvents() {}
    public static class Cancel {
        public boolean canceled;
        public void setCanceled(boolean value){canceled=value;}
    }
    public record RenderLevelStageEvent(Stage getStage, Camera getCamera, Matrix4f getModelViewMatrix, Matrix4f getProjectionMatrix, float partial){
        public enum Stage { AFTER_CUTOUT_BLOCKS, AFTER_TRANSLUCENT_BLOCKS, AFTER_PARTICLES, AFTER_LEVEL }
    }
    public record MovementInputUpdateEvent(Input getInput){}
    public record ItemTooltipEvent(ItemStack getItemStack,List<Component> getToolTip){}
    public record RegisterShadersEvent(ResourceProvider getResourceProvider,java.util.function.BiConsumer<ShaderInstance,Consumer<ShaderInstance>> registrar){
        public void registerShader(ShaderInstance shader, Consumer<ShaderInstance> target){registrar.accept(shader,target);}
    }
    public static final class RenderPlayerEvent extends Cancel {
        private final Player player;
        private final float partial;
        public RenderPlayerEvent(Player player,float partial){this.player=player;this.partial=partial;}
        public Player getEntity(){return player;}
        public float getPartialTick(){return partial;}
    }
    public static final class RenderHandEvent extends Cancel {
        private final InteractionHand hand;
        private final PoseStack pose;
        private final MultiBufferSource buffers;
        private final int light;
        private final float partial;
        public RenderHandEvent(InteractionHand hand, PoseStack pose, MultiBufferSource buffers,int light,float partial){
            this.hand=hand;this.pose=pose;this.buffers=buffers;this.light=light;this.partial=partial;
        }
        public InteractionHand getHand(){return hand;}
        public PoseStack getPoseStack(){return pose;}
        public MultiBufferSource getMultiBufferSource(){return buffers;}
        public int getPackedLight(){return light;}
        public float getPartialTick(){return partial;}
    }
    public static final class InputEvent extends Cancel {
        public final boolean attack;
        public final double scroll;
        public InputEvent(boolean attack,double scroll){this.attack=attack;this.scroll=scroll;}
        public boolean isAttack(){return attack;}
        public boolean isUseItem(){return !attack;}
        public double getScrollDeltaY(){return scroll;}
    }
    public static final class ViewportEvent {
        public float yaw,pitch,roll;
        public ViewportEvent(float yaw,float pitch,float roll){this.yaw=yaw;this.pitch=pitch;this.roll=roll;}
        public float getYaw(){return yaw;}
        public float getPitch(){return pitch;}
        public float getRoll(){return roll;}
        public void setYaw(float value){yaw=value;}
        public void setPitch(float value){pitch=value;}
        public void setRoll(float value){roll=value;}
    }
}
