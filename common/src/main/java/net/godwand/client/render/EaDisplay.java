package net.godwand.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.godwand.client.enuma.EaBlade;
import static java.lang.Math.*;

final class EaDisplay {
    static final ResourceLocation ATLAS=ResourceLocation.fromNamespaceAndPath("godwand","textures/item/ea.png");
    // The same authored GLB as the cinematic. Use the game's diffuse lighting
    // instead of camera-locked studio highlights on a sword carried in the world.
    private static final int[] FINISH={
            0xffe5a844,0xff24254e,0xffffd684,0xff965222,0xff37101b,
            0xff8c355c,0xff450c18,0xffa51624,0xffff3034};

    private static EaBlade blade;
    static void draw(ItemDisplayContext mode,PoseStack m, VertexConsumer out,double time,int light,int overlay) {
        if (blade == null) {
            try { blade = new EaBlade(Minecraft.getInstance().getResourceManager()); }
            catch (Exception e) { throw new IllegalStateException("Cannot load Ea",e); }
        }
        m.pushPose();
        m.translate(.5,.5,.5);
        switch(mode) {
            case FIRST_PERSON_RIGHT_HAND,FIRST_PERSON_LEFT_HAND -> {
                int side=mode==ItemDisplayContext.FIRST_PERSON_RIGHT_HAND?1:-1;
                double breath=sin(time*.105);
                m.translate(side*-.145f,.095f+.009f*(float)breath,.03f);
                m.mulPose(Axis.ZP.rotationDegrees((float)(side*(-2+1.4*breath))));
                m.mulPose(Axis.XP.rotationDegrees(-32f));
                m.mulPose(Axis.YP.rotationDegrees((float)(side*(149+2*sin(time*.088)))));
                m.scale(.52f,.52f,.52f);
            }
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
