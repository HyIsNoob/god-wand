package net.godwand.neoforge.client.voidsky;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.voidsky.VoidDomain.Sky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

final class VoidSky {
    private final WaterSteps steps = new WaterSteps();
    private static final String[] STEP_NAMES = {"Step0","Step1","Step2","Step3","Step4","Step5","Step6","Step7","Step8","Step9","Step10","Step11"};
    private TextureTarget copy;
    private VertexBuffer shell;
    // The wall is gameplay information even when post effects are turned off.
    private void shell(RenderLevelStageEvent e,Sky sky,float age,float weight){
        var center=sky.center().subtract(e.getCamera().getPosition());
        if(age<=38||weight<.01||center.length()<=net.godwand.neoforge.voidsky.VoidDomain.RADIUS)return;
        float radius=net.godwand.neoforge.voidsky.VoidDomain.RADIUS*VoidClient.smooth((age-38)/(net.godwand.neoforge.voidsky.VoidDomain.OPEN-38))*weight;
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try{
            RenderSystem.enableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
            if(shell==null){
                shell=new VertexBuffer(VertexBuffer.Usage.STATIC);
                var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
                for(int i=0;i<48;i++)for(int j=0;j<24;j++)for(int k=0;k<4;k++){
                    double u=(i+(k==1||k==2?1:0))*Math.PI/24;
                    double v=(j+(k>=2?1:0))*Math.PI/24-Math.PI/2;
                    b.addVertex((float)(Math.cos(u)*Math.cos(v)),(float)Math.sin(v),(float)(Math.sin(u)*Math.cos(v)))
                        .setColor(0xff02060b);
                }
                shell.bind();shell.upload(b.buildOrThrow());
            }
            shell.bind();
            Matrix4f view=new Matrix4f(e.getModelViewMatrix()).translate((float)center.x,(float)center.y,(float)center.z).scale(radius);
            shell.drawWithShader(view,e.getProjectionMatrix(),net.minecraft.client.renderer.GameRenderer.getPositionColorShader());
        }finally{
            VertexBuffer.unbind();BufferUploader.invalidate();RenderSystem.depthMask(write);
            if(!depth)RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();
        }
    }
    private ShaderInstance shader;
    void preparePortrait(){
        if(shader==null||GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=Minecraft.getInstance().getMainRenderTarget().frameBufferId)return;
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.depthMask(true);
        // Distant Horizons leaves its own clear depth of 0 bound, which hid the caster (owner's report, 2026-12-16).
        double clear=GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE);
        GL11.glClearDepth(1);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glClearDepth(clear);
        RenderSystem.depthMask(write);
    }
    // NeoForge owns and retires the shader on resource reload.
    void register(RegisterShadersEvent e){
        try{
            e.registerShader(new ShaderInstance(e.getResourceProvider(),"godwand_horizon",
                DefaultVertexFormat.POSITION_TEX_COLOR),value->shader=value);
        }catch(Exception ex){
            shader=null;
            net.godwand.GodWandMod.LOGGER.error("Void sky disabled",ex);
        }
    }
    void close(){
        if(copy!=null)copy.destroyBuffers();
        copy=null;
        if(shell!=null){shell.close();shell=null;}
    }
    private void drawQuad(){
        // Keep the same moving glints across the dimension swap, even when ticks stop.
        shader.safeGetUniform("TransitClock").set((net.minecraft.Util.getMillis()%64000L)*.00009817477f);
        RenderSystem.setShader(()->shader);
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        b.addVertex(-1,-1,0).setUv(0,0).setColor(-1);
        b.addVertex(1,-1,0).setUv(1,0).setColor(-1);
        b.addVertex(1,1,0).setUv(1,1).setColor(-1);
        b.addVertex(-1,1,0).setUv(0,1).setColor(-1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
    boolean crossing(){
        if(shader==null||copy==null)return false;
        var mc=Minecraft.getInstance();
        var target=mc.getMainRenderTarget();
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        var previous=RenderSystem.getShader();
        try{
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableBlend();
            shader.setSampler("Scene",copy.getColorTextureId());
            // Fabulous clears main depth when compositing transparency. The translucent
            // target still holds the opaque world and living entities from this frame.
            var opaque=Minecraft.useShaderTransparency()&&!net.godwand.client.BlueRedRenderer.shaderPackDeferred()
                    ?mc.levelRenderer.getTranslucentTarget():null;
            shader.setSampler("Depth",opaque!=null&&opaque.width==copy.width&&opaque.height==copy.height
                    ?opaque.getDepthTextureId():copy.getDepthTextureId());
            shader.safeGetUniform("Time").set(-1f,0f,0f,target.width/(float)Math.max(1,target.height));
            drawQuad();
            return true;
        }finally{
            RenderSystem.setShader(()->previous);
            RenderSystem.depthMask(mask);
            if(depth)RenderSystem.enableDepthTest();
            if(blend)RenderSystem.enableBlend();
        }
    }
    void render(RenderLevelStageEvent e,Sky sky,float t,float weight,boolean intro,boolean portrait){
        var cfg=GodWandConfig.CLIENT;
        var mc=Minecraft.getInstance();
        var target=mc.getMainRenderTarget();
        if(shader==null||!cfg.postEffects){shell(e,sky,t,weight);return;}
        if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId)return;
        int w=target.width,h=target.height;
        boolean z=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        var old=RenderSystem.getShader();
        try{
            if(copy==null)copy=new TextureTarget(w,h,true,Minecraft.ON_OSX);
            if(copy.width!=w||copy.height!=h)copy.resize(w,h,Minecraft.ON_OSX);
            net.godwand.client.SceneCopy.matchDepth(target,copy,target.getDepthTextureId(),copy.frameBufferId,copy.getDepthTextureId(),w,h);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
            // Colour and depth apart: if the depth copy is refused, the colour still lands.
            GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
            target.bindWrite(true);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.disableBlend();
            // The close-up follows a moving or sneaking caster. The sky stays fixed at the cast point.
            float dt=e.partial();
            var player=mc.player;
            var center=(portrait?player.getEyePosition(dt):sky.center()).subtract(e.getCamera().getPosition());
            var axis=portrait?net.minecraft.world.phys.Vec3.directionFromRotation(0,player.getViewYRot(dt)):sky.axis();
            shader.setSampler("Scene",copy.getColorTextureId());
            // Fabulous clears main depth when compositing transparency. The translucent
            // target still holds the opaque world and living entities from this frame.
            var opaque=Minecraft.useShaderTransparency()&&!net.godwand.client.BlueRedRenderer.shaderPackDeferred()
                    ?mc.levelRenderer.getTranslucentTarget():null;
            shader.setSampler("Depth",opaque!=null&&opaque.width==copy.width&&opaque.height==copy.height
                    ?opaque.getDepthTextureId():copy.getDepthTextureId());
            shader.safeGetUniform("Unclip").set(new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert());
            shader.safeGetUniform("Origin").set((float)center.x,(float)center.y,(float)center.z,weight);
            var caster=mc.level.getEntity(sky.owner());
            var feet=caster==null?net.minecraft.world.phys.Vec3.ZERO:caster.getPosition(dt).subtract(sky.center());
            boolean room = mc.level.dimension() == net.godwand.neoforge.voidsky.HorizonRoom.KEY;
            steps.update(room && caster != null ? caster.getId() : -1, feet, room && caster != null && Math.abs(feet.y) < .065, t);
            for (int i=0; i<WaterSteps.COUNT; i++) {
                var step = steps.recent(i);
                var uniform = shader.safeGetUniform(STEP_NAMES[i]);
                if (step==null) uniform.set(0f,0f,0f,0f);
                else uniform.set(step.x(),step.z(),(t-step.tick())/WaterSteps.LIFE,step.strength());
            }
            shader.safeGetUniform("Axis").set((float)axis.x,(float)axis.z,portrait?(float)(player.getEyePosition(dt).y-player.getPosition(dt).y):mc.level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY?-1f:0f,intro?1f:0f);
            shader.safeGetUniform("Time").set(t,cfg.liteVfx?1f:0f,cfg.impactFrames?1f:0f,portrait?(float)Math.toRadians(player.getViewXRot(dt)):VoidClient.entryVeil());
            drawQuad();
            VoidClient.skyDrawn();
        }finally{
            target.bindWrite(true);RenderSystem.setShader(()->old);RenderSystem.depthMask(write);
            if(z)RenderSystem.enableDepthTest();
            if(cull)RenderSystem.enableCull();
            if(blend)RenderSystem.enableBlend();
        }
        if(mc.level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY && t>124)
            VoidRipples.draw(e,sky.center(),t,e.partial(),
                weight*Math.min(1f,(t-124)/8f),cfg.liteVfx);
    }
}
