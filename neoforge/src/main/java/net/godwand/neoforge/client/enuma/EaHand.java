package net.godwand.neoforge.client.enuma;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.godwand.neoforge.GodWandNeoForgeMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import net.godwand.client.enuma.EaBlade;
import static java.lang.Math.*;

@EventBusSubscriber(modid="godwand", bus=EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class EaHand extends BlockEntityWithoutLevelRenderer {
    static final ResourceLocation ATLAS=ResourceLocation.fromNamespaceAndPath("godwand","textures/item/ea.png");
    // The same authored GLB as the cinematic. Use the game's diffuse lighting
    // instead of camera-locked studio highlights on a sword carried in the world.
    private static final int[] FINISH={
            0xffe5a844,0xff24254e,0xffffd684,0xff965222,0xff37101b,
            0xff8c355c,0xff450c18,0xffa51624,0xffff3034};
    private final Minecraft mc;
    private final EaBlade blade;

    private EaHand(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels());
        this.mc=mc;
        try {
            blade=new EaBlade(mc.getResourceManager());
        } catch(Exception ex) {
            throw new IllegalStateException("Cannot load Ea",ex);
        }
    }

    @SubscribeEvent public static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return instance();
            }
            @Override public boolean applyForgeHandTransform(PoseStack m,LocalPlayer player,HumanoidArm arm,
                    ItemStack stack,float partial,float equip,float swing) {
                transform(m,player,arm,partial,equip,swing);
                return true;
            }
        },GodWandNeoForgeMod.EA.get());
    }
    private static EaHand renderer;

    public static EaHand instance() {
        if (renderer == null) renderer = new EaHand(Minecraft.getInstance());
        return renderer;
    }

    public static void transform(PoseStack m, LocalPlayer player, HumanoidArm arm,
                                 float partial, float equip, float swing) {
        int side=arm==HumanoidArm.RIGHT?1:-1;
        double t=player.tickCount+partial;
        double cut=smooth(.08,.49,swing)*(1-smooth(.52,1,swing));
        double lift=sin(PI*min(1,swing/.34));
        double breath=sin(t*.105);
        m.translate(side*(.415-.60*cut+.055*lift),-.425-.62*equip+.009*breath+.075*lift+.08*cut,-.69-.16*cut);
        m.mulPose(Axis.ZP.rotationDegrees((float)(side*(-2+83*cut-16*lift+1.4*breath))));
        m.mulPose(Axis.XP.rotationDegrees((float)(-32+17*lift-15*cut)));
        m.mulPose(Axis.YP.rotationDegrees((float)(side*(149+24*cut+2*sin(t*.088)))));
    }

    static double smooth(double a,double b,double x) {
        double t=max(0,min(1,(x-a)/(b-a)));
        return t*t*(3-2*t);
    }

    @Override public void renderByItem(ItemStack stack,ItemDisplayContext mode,PoseStack m,
                                      MultiBufferSource buffers,int light,int overlay) {
        float partial=mc.getTimer().getGameTimeDeltaPartialTick(false);
        double time=mc.level==null?0:(mc.level.getGameTime()%24000)+partial;
        m.pushPose();
        m.translate(.5,.5,.5);
        switch(mode) {
            case FIRST_PERSON_RIGHT_HAND,FIRST_PERSON_LEFT_HAND -> m.scale(.52f,.52f,.52f);
            case THIRD_PERSON_RIGHT_HAND,THIRD_PERSON_LEFT_HAND -> {
                m.mulPose(Axis.XP.rotationDegrees((float)(-22+1.4*sin(time*.105))));
                m.mulPose(Axis.YP.rotationDegrees(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND?155:-155));
                m.scale(.93f,.93f,.93f);
            }
            case GROUND -> {
                m.mulPose(Axis.XP.rotationDegrees(90));
                m.scale(.45f,.45f,.45f);
                m.translate(0,-.64,0);
            }
            default -> {
                time=0;
                m.mulPose(Axis.ZP.rotationDegrees(-45));
                m.mulPose(Axis.YP.rotationDegrees(168));
                m.scale(.61f,.61f,.61f);
                m.translate(0,-.64,0);
            }
        }
        VertexConsumer out=ItemRenderer.getFoilBufferDirect(buffers,RenderType.entityCutoutNoCull(ATLAS),true,stack.hasFoil());
        var surface=new Surface(m,out,time,light,overlay);
        try {
            blade.emitItem(surface);
        } finally {
            if(surface.current!=0) m.popPose();
        }
        m.popPose();
    }

    private static final class Surface implements EaBlade.ItemSink {
        private final PoseStack matrices;
        private final VertexConsumer out;
        private final double time;
        private final int light,overlay;
        private PoseStack.Pose pose;
        private int color,lit,corner;
        private int current;

        Surface(PoseStack m,VertexConsumer out,double time,int light,int overlay) {
            this.matrices=m;
            this.out=out;
            this.time=time;
            this.light=light;
            this.overlay=overlay;
            pose=m.last();
        }

        @Override public void begin(int rotor,int material) {
            if (current!=rotor) {
                if(current!=0) matrices.popPose();
                if(rotor!=0) {
                    matrices.pushPose();
                    float speed=rotor==1?1.14f:rotor==-2?-1.485f:1.8f;
                    matrices.mulPose(Axis.YP.rotationDegrees((float)(time*speed+abs(rotor)*27)));
                }
                current=rotor;
                pose=matrices.last();
            }
            color=FINISH[material];
            int floor=material==8?208:material==7?112:0;
            lit=max(light&65535,floor)|(light&0xffff0000);
        }

        @Override public void vertex(float x,float y,float z,float nx,float ny,float nz) {
            put(x,y,z,nx,ny,nz);
            // Vanilla's item/foil buffers take quads. Repeat the final corner
            // to preserve the exact winding of each Blender triangle.
            if (++corner==3) {
                put(x,y,z,nx,ny,nz);
                corner=0;
            }
        }

        private void put(float x,float y,float z,float nx,float ny,float nz) {
            out.addVertex(pose,x,y,z).setColor(color).setUv(.98f,.98f)
                    .setOverlay(overlay).setLight(lit).setNormal(pose,nx,ny,nz);
        }
    }
}
