package net.godwand.neoforge.client.enuma;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.client.enuma.EaBlade;
import net.godwand.client.enuma.EaFrame;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

final class EaModel {
    private final EaBlade blade;
    EaModel(ResourceManager resources) throws Exception {
        blade = new EaBlade(resources);
    }

    void draw(Matrix4f pose, EaFrame frame) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            var b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            // The three nodes share a spindle. Their translation along its local Y
            // identifies the rotor before the node rotation, including left-hand poses.
            float ax = pose.m10(), ay = pose.m11(), az = pose.m12();
            float inv = 1f / (ax*ax+ay*ay+az*az);
            float[] heat = new float[3];
            for (int i=0;i<3;i++) {
                double t = frame.heldAge-22.25-i*.84;
                heat[i] = (float)((.58*EaThreads.bridgeLight(frame.raw,i)
                        + net.godwand.client.enuma.Timing.ease(0,5,t)
                        - .54*net.godwand.client.enuma.Timing.ease(5,12,t)) *
                        (1-net.godwand.client.enuma.Timing.ease(4,16,frame.release))*frame.opacity);
            }
            // Fades to black with the world in the dip between the draw and the solo shot.
            float lit = (float)(1-EaDirector.dip(frame));
            blade.emit(pose, RenderSystem.getModelViewMatrix(), frame, (local,x,y,z,color) -> {
                float centre = ((local.m30()-pose.m30())*ax+(local.m31()-pose.m31())*ay+(local.m32()-pose.m32())*az)*inv;
                if (centre>.4f) {
                    int r = color>>16 & 255, g = color>>8 & 255, blue = color&255;
                    if (r > 125 && r > 1.9f*g && r>2*blue) {
                        float h = heat[centre<.715f?0:centre<1.17f?1:2];
                        float hot = h*h*(r>234 ? 1 : .25f);
                        color = 0xff000000 | Math.min(255,r+(int)(h*60))<<16
                                | Math.min(255,g+(int)(hot*132))<<8 | Math.min(255,blue+(int)(hot*78));
                    }
                }
                if (lit < 1) color = 0xff000000 | (int)((color>>16&255)*lit)<<16 | (int)((color>>8&255)*lit)<<8 | (int)((color&255)*lit);
                b.addVertex(local,x,y,z).setColor(color);
            });
            var mesh = b.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
            if (frame.mine && frame.raw>112 && frame.raw<262 && frame.cancel<0
                    && net.godwand.config.GodWandConfig.CLIENT.enumaCamera
                    && !net.godwand.config.GodWandConfig.CLIENT.liteVfx) {
                // Sub-frame exposure follows each rotor in its own direction.
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.depthMask(false);
                // Grows with the spin through the solo shot, so the rotors smear into a blur.
                double strength=net.godwand.client.enuma.Timing.ease(112,190,frame.raw)*(1-net.godwand.client.enuma.Timing.ease(236,262,frame.raw));
                var blur=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
                for(int i=1;i<=3;i++){
                    // Short exposure only on the glowing inlay. Do not draw ghost
                    // copies of the opaque fins across the gaps between drums.
                    int alpha=(int)((57-12*i)*strength)<<24;
                    blade.emit(pose,RenderSystem.getModelViewMatrix(),frame,(local,x,y,z,color)->
                        {
                            if ((color>>16&255)==255)
                                blur.addVertex(local,x,y,z).setColor(alpha|(color&0xffffff));
                        },i*.055);
                }
                var trails=blur.build();
                if(trails!=null) BufferUploader.drawWithShader(trails);
                RenderSystem.depthMask(true);
                RenderSystem.disableBlend();
            }
        } finally {
            RenderSystem.enableCull();
        }
    }
}
