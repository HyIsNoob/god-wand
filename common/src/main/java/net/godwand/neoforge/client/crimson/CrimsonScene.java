package net.godwand.neoforge.client.crimson;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.godwand.neoforge.crimson.CrimsonNet.Fx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;
import java.util.Random;
import static java.lang.Math.*;
import static net.godwand.neoforge.client.crimson.CrimsonSlash.ease;

final class CrimsonScene {
    // Shader packs may leave a scissor rectangle or a separate read target bound.
    static void copyScene(RenderTarget src, RenderTarget dst, int mask){
        if((mask&GL11.GL_DEPTH_BUFFER_BIT)!=0)net.godwand.client.SceneCopy.matchDepth(src,dst,src.getDepthTextureId(),dst.frameBufferId,dst.getDepthTextureId(),dst.width,dst.height);
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean crop=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean srgb=GL11.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB);
        try{
            if(crop)GL11.glDisable(GL11.GL_SCISSOR_TEST);
            if(srgb)GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,src.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,dst.frameBufferId);
            // Colour and depth apart: if the depth copy is refused, the colour still lands.
            if((mask&GL11.GL_COLOR_BUFFER_BIT)!=0)GL30.glBlitFramebuffer(0,0,src.width,src.height,0,0,dst.width,dst.height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            if((mask&GL11.GL_DEPTH_BUFFER_BIT)!=0)GL30.glBlitFramebuffer(0,0,src.width,src.height,0,0,dst.width,dst.height,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        }finally{
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            if(srgb)GL11.glEnable(GL30.GL_FRAMEBUFFER_SRGB);
            if(crop)GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
    }

    private final Minecraft mc=Minecraft.getInstance();
    private final BoneHillModel model=new BoneHillModel();
    private TextureTarget mirror,copy;
    private ShaderInstance shader,impact,bloom,field;
    private final TextureTarget[] glow=new TextureTarget[4];
    private boolean loaded,failed;
    private BufferBuilder lines;
    private Vec3 eye;
    private Matrix4f view,proj;
    private VertexBuffer strokes;
    void load(){
        if(loaded)return;
        loaded=true;
        try{model.load();}
        catch(Exception ex){net.godwand.GodWandMod.LOGGER.error("Crimson model failed",ex);failed=true;}
        try{field=new ShaderInstance(mc.getResourceManager(),"godwand_crimson_field",DefaultVertexFormat.POSITION_COLOR);}
        catch(Exception ex){net.godwand.GodWandMod.LOGGER.warn("Crimson field disabled",ex);}
        try{impact=new ShaderInstance(mc.getResourceManager(),"godwand_crimson_impact",DefaultVertexFormat.POSITION_TEX_COLOR);}
        catch(Exception ex){net.godwand.GodWandMod.LOGGER.warn("Crimson impact disabled",ex);}
        try{bloom=new ShaderInstance(mc.getResourceManager(),"godwand_crimson_bloom",DefaultVertexFormat.POSITION_TEX_COLOR);}
        catch(Exception ex){net.godwand.GodWandMod.LOGGER.warn("Crimson bloom disabled",ex);}
        try{shader=new ShaderInstance(mc.getResourceManager(),"godwand_crimson_domain",DefaultVertexFormat.POSITION_TEX_COLOR);}
        catch(Exception ex){net.godwand.GodWandMod.LOGGER.warn("Crimson atmosphere disabled",ex);}
    }
    void close(){
        model.close();
        if(field!=null)field.close();
        if(impact!=null)impact.close();
        if(bloom!=null)bloom.close();
        for(var level:glow)if(level!=null)level.destroyBuffers();
        if(mirror!=null)mirror.destroyBuffers();
        if(copy!=null)copy.destroyBuffers();
        if(shader!=null)shader.close();
        if(strokes!=null)strokes.close();
    }
    private void reduceLight(int width,int height){
        TextureTarget input=copy;
        for(int i=0;i<glow.length;i++){
            int w=max(1,width>>(i+1)),h=max(1,height>>(i+1));
            if(glow[i]==null||glow[i].width!=w||glow[i].height!=h){
                if(glow[i]!=null)glow[i].destroyBuffers();
                glow[i]=new TextureTarget(w,h,false,Minecraft.ON_OSX);
                glow[i].setFilterMode(GL11.GL_LINEAR);
            }
            glow[i].bindWrite(true);
            bloom.setSampler("Scene",input.getColorTextureId());
            bloom.safeGetUniform("Step").set(1f/input.width,1f/input.height,i==0?1f:0f,0f);
            RenderSystem.setShader(()->bloom);
            screenQuad();
            input=glow[i];
        }
    }
    void impact(CrimsonMotion m){
        if(m==null||impact==null)return;
        boolean radiate=m.glow>.01&&bloom!=null&&!GodWandConfig.CLIENT.liteVfx;
        if(m.kick<.015&&!radiate&&m.draw<=0)return;
        var target=mc.getMainRenderTarget();
        int w=target.width,h=target.height;
        if(w<=0||h<=0||GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId)return;
        var old=RenderSystem.getShader();
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        try{
            if(copy==null)copy=new TextureTarget(w,h,true,Minecraft.ON_OSX);
            if(copy.width!=w||copy.height!=h)copy.resize(w,h,Minecraft.ON_OSX);
            CrimsonScene.copyScene(target,copy,GL11.GL_COLOR_BUFFER_BIT);
            target.bindWrite(false);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.disableBlend();RenderSystem.disableCull();
            if(radiate){
                reduceLight(w,h);
                target.bindWrite(true);
            }
            impact.setSampler("Scene",copy.getColorTextureId());
            impact.setSampler("NearLight",(radiate?glow[1]:copy).getColorTextureId());
            impact.setSampler("FarLight",(radiate?glow[3]:copy).getColorTextureId());
            impact.safeGetUniform("Radiance").set(radiate?(float)m.glow:0f);
            impact.safeGetUniform("Silver").set((float)m.silver);
            impact.safeGetUniform("Draw").set((float)m.draw);
            impact.safeGetUniform("Hit").set((float)m.kick,(float)m.ink,(float)m.phase,(float)m.style);
            impact.safeGetUniform("Stroke").set((float)cos(m.angle),(float)sin(m.angle),
                    GodWandConfig.CLIENT.cameraShake,GodWandConfig.CLIENT.liteVfx?1f:0f);
            RenderSystem.setShader(()->impact);
            screenQuad();
        }finally{
            target.bindWrite(true);RenderSystem.setShader(()->old);
            RenderSystem.depthMask(write);if(test)RenderSystem.enableDepthTest();
            if(blend)RenderSystem.enableBlend();if(cull)RenderSystem.enableCull();
        }
    }
    private static void screenQuad(){
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        b.addVertex(-1,-1,0).setUv(0,0).setColor(-1);
        b.addVertex(1,-1,0).setUv(1,0).setColor(-1);
        b.addVertex(1,1,0).setUv(1,1).setColor(-1);
        b.addVertex(-1,1,0).setUv(0,1).setColor(-1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
    private void matrices(RenderLevelStageEvent e){
        view=e.getModelViewMatrix();proj=e.getProjectionMatrix();eye=e.getCamera().getPosition();
    }
    void signal(RenderLevelStageEvent event,net.minecraft.world.entity.player.Player actor,double t,float dt,boolean cold){
        matrices(event);
        Vec3 face=actor.getEyePosition(dt).subtract(eye);
        double distance=face.length();
        if(distance>96||distance<.35)return;
        float yaw=net.minecraft.util.Mth.rotLerp(dt,actor.yHeadRotO,actor.yHeadRot);
        Vec3 f=Vec3.directionFromRotation(cold?actor.getViewXRot(dt):0,yaw);
        Vec3 side=Vec3.directionFromRotation(0,yaw+90);
        Vec3 up=f.cross(side).reverse();
        double alpha=ease(1,7,t)*(1-ease(22,36,t));
        double radius=clamp(.042+distance*.002,.042,.094);
        face=face.add(f.scale(.34)).add(up.scale(cold?0:-.05));
        int color=cold?0x329bff:0xff1a0a;
        begin();
        for(int sign:new int[]{-1,1}){
            Vec3 dot=face.add(side.scale(sign*(.12+radius*.3)));
            Vec3 x=dot.normalize().cross(up).normalize().scale(radius);
            Vec3 y=x.cross(dot.normalize());
            for(int i=0;i<12;i++){
                double a=i*PI/6,b=(i+1)*PI/6;
                Vec3 v=x.scale(cos(a)).add(y.scale(sin(a))),w=x.scale(cos(b)).add(y.scale(sin(b)));
                for(int j=0;j<3;j++){
                    double size=j==0?3.5:j==1?1.7:.78;
                    int ink=j==2?0xffffff:color;
                    vertex(dot,tint(ink,alpha));vertex(dot.add(v.scale(size)),tint(ink,0));
                    vertex(dot.add(w.scale(size)),tint(ink,0));vertex(dot,tint(ink,alpha));
                }
            }
            spark(dot,dot.add(x.scale(sign*3.6)),radius*.16,color,alpha);
        }
        finish();
    }
    void domain(RenderLevelStageEvent e,CrimsonClient.Cue cue,double t,double close,boolean primary,boolean established,boolean local,CrimsonClient.Cue charge,double fieldWeight){
        matrices(e);
        var target=mc.getMainRenderTarget();
        if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId||close>=CrimsonNet.DISSOLVE)return;
        Fx f=cue.f;
        Vec3 center=f.pos().subtract(eye),base=center.subtract(f.look().scale(33));
        if(center.lengthSqr()>90000)return;
        load();
        var old=RenderSystem.getShader();
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        boolean post=primary&&GodWandConfig.CLIENT.postEffects&&shader!=null;
        float strength=(float)(ease(0,28,t)*(close>=0?1-ease(16,CrimsonNet.DISSOLVE,close):1));
        float jaw=(float)(close<0&&charge!=null?ease(0,9,charge.age(e.partial())):0);
        var fire=net.godwand.client.FugaRenderer.frameFor(f.source(),e.partial());
        float heat=fire==null?0:1;
        // One expanding sphere. Its intersection with the lake drives the spray.
        Vec3 mouth=base.add(f.look().scale(12)).add(0,15,0);
        double blast=clamp((t-CrimsonNet.ACTIVE)/32.,0.,1.);
        double radius=close<0 && blast<1 ? 69*blast*(1.46-.46*blast) : 0;
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int tex=RenderSystem.getShaderTexture(0);
        try{
            RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.disableBlend();RenderSystem.disableCull();
            // Outside the reflected mesh frustum the shader still uses the local depth trace.
            boolean reflect=!lite&&post&&t>=45&&close<46&&!failed;
            boolean mirrorVisible=reflect&&visible(base.add(0,-11,0),35);
            if(mirrorVisible){
                int w=max(1,target.width/2),h=max(1,target.height/2);
                if(mirror==null)mirror=new TextureTarget(w,h,true,Minecraft.ON_OSX);
                if(mirror.width!=w||mirror.height!=h)mirror.resize(w,h,Minecraft.ON_OSX);
                mirror.setClearColor(0,0,0,0);mirror.clear(Minecraft.ON_OSX);mirror.bindWrite(true);
                model.draw(view,proj,base,f.look(),t-45,close,true,jaw,heat);
                target.bindWrite(true);
            }
            if(!failed)model.draw(view,proj,base,f.look(),t-45,close,false,jaw,heat);
            if(post){
                int w=target.width,h=target.height;
                if(copy==null)copy=new TextureTarget(w,h,true,Minecraft.ON_OSX);
                if(copy.width!=w||copy.height!=h)copy.resize(w,h,Minecraft.ON_OSX);
                CrimsonScene.copyScene(target,copy,GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT);
                target.bindWrite(true);
                RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
                shader.setSampler("Scene",copy.getColorTextureId());
                // Fabulous clears main depth when compositing transparency. The translucent
                // target still holds the opaque world and living entities from this frame.
                var opaque=Minecraft.useShaderTransparency()&&!net.godwand.client.BlueRedRenderer.shaderPackDeferred()
                        ?mc.levelRenderer.getTranslucentTarget():null;
                shader.setSampler("Depth",opaque!=null&&opaque.width==copy.width&&opaque.height==copy.height
                        ?opaque.getDepthTextureId():copy.getDepthTextureId());
                shader.setSampler("Mirror",mirrorVisible?mirror.getColorTextureId():copy.getColorTextureId());
                Matrix4f clip=new Matrix4f(proj).mul(view);
                shader.safeGetUniform("Clip").set(clip);
                shader.safeGetUniform("Unclip").set(clip.invert());
                for(int i=0;i<4;i++){
                    Vec3 p=cue.steps[i];
                    double k=(t-cue.birth[i])/16.;
                    if(p==null||k>=1||close>=0)shader.safeGetUniform("Step"+i).set(0f,0f,0f,0f);
                    else shader.safeGetUniform("Step"+i).set((float)(p.x-f.pos().x),(float)(p.z-f.pos().z),(float)k,0f);
                }
                for(int j=0;j<cue.field.scars.length;j++){
                    var scar=cue.field.scars[j];
                    var uniform=shader.safeGetUniform("Scar"+j);
                    if(scar==null)uniform.set(0f,0f,0f,-1f);
                    else uniform.set((float)cos(scar.angle()),(float)sin(scar.angle()),(float)scar.offset(),(float)(t-scar.born()));
                }
                uniform("Front",mouth,(float)radius);
                uniform("Center",center,f.width());uniform("Base",base,established?1f:strength);
                shader.safeGetUniform("Beat").set((float)t,close<0?min(.86f,model.throat(t-45)+jaw):0f,(float)close,local&&GodWandConfig.CLIENT.crimsonCutscene?(GodWandConfig.CLIENT.impactFrames?2f:1f):0f);
                float ice=net.godwand.client.IceDomainCinematic.timeHeldAt(f.pos())?1:0;
                shader.safeGetUniform("Style").set(mirrorVisible?1f:reflect?.5f:0f,heat,ice,local?1f:0f);
                var sun=f.look().reverse().add(0,.78,0).add(CrimsonNet.axis(f.look(),0).scale(.56)).normalize();
                uniform("Sun",sun,(float)((1-ease(f.width()*.88,f.width()+9,center.horizontalDistance()))*
                        (1-ease(50,58,center.y))*(1-ease(100,112,-center.y))));
                RenderSystem.setShader(()->shader);
                screenQuad();
            }
        }finally{
            target.bindWrite(true);RenderSystem.setShader(()->old);RenderSystem.setShaderTexture(0,tex);
            RenderSystem.depthMask(write);
            if(!test)RenderSystem.disableDepthTest();else RenderSystem.enableDepthTest();
            if(blend)RenderSystem.enableBlend();if(cull)RenderSystem.enableCull();
        }
        begin();
        Random random=new Random(f.source()*131L);
        int count=primary?(lite?98:370):0;
        boolean frozen=net.godwand.client.IceDomainCinematic.timeHeldAt(f.pos());
        boolean submerged=mc.level.getFluidState(net.minecraft.core.BlockPos.containing(f.pos().add(0,1,0))).is(net.minecraft.tags.FluidTags.WATER);
        if(t<48&&close<0)count=0;
        double drift=frozen?0:t;
        boolean explosion=fire!=null&&fire.phase()==2;
        for(int i=0;i<count;i++){
            double angle=random.nextDouble()*2*PI;
            double life=(random.nextDouble()+drift*(.003+.008*random.nextDouble()))%1;
            double r=(.65+random.nextDouble()*min(50,f.width()))*(1-.8*life*ease(20,50,t)*(1-ease(83,105,t)));
            double y=life*(5+19*ease(38,67,t));
            Vec3 point=center.add(r*cos(angle),y,r*sin(angle));
            if(fire!=null&&i%3==0)point=point.lerp(fire.arrowPosition().subtract(eye),life);
            if(submerged)point=point.lerp(base.add(0,13,0).add(f.look().scale(10)),life);
            if(explosion)point=point.add(cos(angle)*life*14,life*3,sin(angle)*life*14);
            double size=(.016+.055*random.nextDouble())*sin(life*PI)*strength;
            if(!visible(point,3.))continue;
            double swirl=angle+life*4.8;
            double curl=drift*.047+angle*3.71;
            point=point.add(life*(1.83*sin(curl)+.54*sin(2.51*curl)),life*.52*sin(.73*curl),life*1.53*cos(1.13*curl));
            point=point.add(.61*sin(swirl),.2*cos(2*swirl),.64*cos(swirl));
            int color=submerged||frozen?0xffd6edff:i%5==0?0xffffc2a5:i%3==0?0xff130815:0xffdb2536;
            flake(point,swirl*1.8,size*.81,color,.78);
            if(i%13==0)star(point,size*5.6,.29*sin(curl),1.31,.78*flash((drift*.044+i*.73)%1,.64));
            if(i%23==0)fragment(point,size*(t>=CrimsonNet.ACTIVE?3.15*fieldWeight:1.41),swirl*2,false);
            if(i%11==0&&t>=CrimsonNet.ACTIVE)flake(point,curl,size*3.42,color,fieldWeight*.84);
        }
        if(close>=0){
            // Embers peel off the sinking roof and fall into the moving shoreline.
            double wave=ease(3,52,close)*(f.width()+47);
            for(int i=0;i<(lite?36:98);i++){
                double a=i*2.39996,k=(close-(i%29))/23;
                if(k<=0||k>=1)continue;
                double r=4+10*abs(sin(i*3.7))+k*9;
                Vec3 p=base.add(r*cos(a),(1-k*k)*(6+17*abs(cos(i*1.7))),r*sin(a));
                if(!visible(p,3))continue;
                double fade=sin(PI*k);
                flake(p,a+5*k,.14*fade,0xffff785e,fade);
                if(i%5==1)puff(p,1.1+k*2.6,a+k,.64*fade,0xff120611);
            }
            if(wave>.2)for(int i=0;i<(lite?38:94);i++){
                double a=i*2.39996,k=(close*.084+i*.381)%1;
                Vec3 p=base.add(cos(a)*(wave-2*k),.18+1.52*sin(PI*k),sin(a)*(wave-2*k));
                if(visible(p,3)&&p.distanceTo(center)<f.width())
                    puff(p,1.6+1.31*k,a,.43*sin(PI*k)*strength,0xff511724);
            }
        }
        // The bead and its reflection share the same point of contact as the crown.
        if(close<0&&t>=29&&t<55){
            Vec3 foot=center.add(f.look().scale(1.2));
            double q=clamp((t-29)/15.,0,1);
            if(!post&&t<44){
                Vec3 bead=foot.add(0,.079+1.96*(1-q*q),0);
                puff(bead,.105,0,.95,0xffd5e7ff);
                spark(bead.add(0,.14,0),bead,.03,0xfff8ffff,.88);
            }
            if(t>=44)for(int i=0;i<(lite?14:32);i++){
                double a=i*2.39996,k=(t-44-.45*(i%4))/(6.4+1.5*sin(a));
                if(k<=0||k>=1)continue;
                double r=.04+(.51+.24*sin(a*7))*k;
                double height=(.55+.26*sin(a*5))*k*(1-k);
                Vec3 p=foot.add(r*cos(a),height+.012,r*sin(a));
                Vec3 tail=p.subtract(.055*cos(a),.094*(1-2*k),.055*sin(a));
                spark(tail,p,.013,0xffffe6f6,sin(PI*k));
                flake(p,a,.011*sin(PI*k),0xfffcced9,.85);
            }
        }
        if(t>=50&&t<90)eject(base.add(f.look().scale(11)),t-50,lite?48:156,1.8);
        if(primary&&t>=47&&t<CrimsonNet.ACTIVE&&close<0){
            Vec3 side=CrimsonNet.axis(f.look(),0);
            Vec3 throat=base.add(f.look().scale(12)).add(0,15,0);
            surge(base,f.look(),t,lite);
            double rupture=flash(t-48,25);
            // The break travels out from the foundation. Both fronts accelerate at the split.
            for(int i=-1;i<=1;i+=2){
                Vec3 foot=base.add(f.look().scale(10)).add(0,.31,0);
                Vec3 edge=foot.add(side.scale(i*(.3+28*ease(48,70,t))));
                if(rupture>.01){
                    stroke(foot,edge,.37,0xffed001a,rupture*.79);
                    stroke(foot,edge,.086,0xfffff1d0,rupture);
                    star(edge,2.7*rupture,i*.16,1.54,rupture);
                }
                for(int j=0;j<5;j++){
                    double k=flash(t-(57+j*5),11);
                    Vec3 p=base.add(f.look().scale(9)).add(side.scale(i*(17-j*1.9))).add(0,1.5+j*4.4,0);
                    star(p,k*1.94,.13*i,1.47,k);
                }
            }
            if(t>=84)gather(throat,t,10,flash(t-84,15),lite?14:35);
        }
        if(t>=CrimsonNet.ACTIVE&&t<f.end()&&close<0){
            finish();
            begin();
            double gain=fieldWeight*strength*(heat>0?.39:1)*(primary?1:.38);
            if(local&&GodWandConfig.CLIENT.crimsonCutscene)gain*=.18+.82*ease(113,135,t);
            // The actual terrain breaks on the bite, ahead of the foreground slash ramp.
            if(primary && heat<=0)breakClouds(cue.field,t,fieldWeight*strength);
            fieldCuts(cue.field,t,gain,primary,frozen,heat>0,center.y-49.9);
            finish(field);
            begin();
        }
        if(charge!=null&&charge.f.width()>80){
            Vec3 muzzle=base.add(f.look().scale(13)).add(0,14,0);
            gather(muzzle,t,3.1,jaw*.7,lite?10:23);
            sigil(muzzle,.46*jaw,0,false,false,jaw);
        }
        if(fire!=null&&fire.phase()==1){
            Vec3 end=fire.arrowPosition().subtract(eye);
            stroke(fire.origin().subtract(eye),end,.07,0xffff7517,.86);
        }
        if(t>=50&&t<CrimsonNet.ACTIVE)ring(base,t-50,32);
        if(primary && radius>0)pressureWake(mouth,radius,blast,lite);
        finish();
    }
    private void uniform(String key,Vec3 p,float w){shader.safeGetUniform(key).set((float)p.x,(float)p.y,(float)p.z,w);}
    // Ki kit (1.12.0): world-space colour quads through this scene's own buffer and finish().
    interface Painter { void paint(CrimsonScene scene); }
    private boolean additive;
    Vec3 eye(){return eye;}
    void kit(RenderLevelStageEvent e,boolean glow,Painter body){
        matrices(e);begin();body.paint(this);
        additive=glow;
        try{finish();}finally{additive=false;}
    }
    void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int ca,int cb,int cc,int cd){
        vertex(a.subtract(eye),ca);vertex(b.subtract(eye),cb);vertex(c.subtract(eye),cc);vertex(d.subtract(eye),cd);
    }
    private void begin(){lines=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);}
    private void stroke(Vec3 a,Vec3 b,double radius,int rgb,double alpha){
        if(alpha<.003||radius<=0)return;
        Vec3 v=b.subtract(a).cross(a).normalize().scale(radius);
        int col=((int)(255*min(alpha,1))<<24)|(rgb&0xffffff);
        vertex(a.subtract(v),col);vertex(a.add(v),col);vertex(b.add(v),col);vertex(b.subtract(v),col);
    }
    private static int tint(int rgb,double alpha){
        return ((int)(255*min(alpha,1))<<24)|(rgb&0xffffff);
    }
    // Face the thin edge of a tapered spark toward the eye. Zero width at both ends.
    private void spark(Vec3 tail,Vec3 head,double radius,int color,double alpha){
        if(alpha<.02||head.lengthSqr()<.19)return;
        Vec3 w=head.subtract(tail).cross(head).normalize().scale(radius);
        Vec3 neck=tail.lerp(head,.78);
        int c=tint(color,alpha);
        vertex(tail,tint(0xc11026,0));vertex(neck.add(w),c);
        vertex(head,tint(0xffefe1,alpha));vertex(neck.subtract(w),c);
    }
    private void flake(Vec3 p,double a,double size,int color,double alpha){
        if(size<.002||alpha<.025||p.lengthSqr()<.36)return;
        Vec3 n=p.normalize(),right=n.cross(new Vec3(0,1,0)).normalize(),up=right.cross(n);
        Vec3 u=right.scale(cos(a)*size).add(up.scale(sin(a)*size));
        Vec3 v=u.cross(n).scale(.38+.62*abs(cos(1.32*a)));
        int c=tint(color,alpha);
        vertex(p.add(u).add(v),c);vertex(p.subtract(u).add(v),c);
        vertex(p.subtract(u).subtract(v),c);vertex(p.add(u).subtract(v),c);
    }
    private void face(Vec3 p,Vec3 u,Vec3 v,int c){
        vertex(p,c);vertex(p.add(u),c);vertex(p.add(u).add(v),c);vertex(p.add(v),c);
    }
    private void fragment(Vec3 p,double size,double a,boolean hot){
        if(size<.003||p.lengthSqr()<.6)return;
        // Three visible faces of a freely tumbling, chipped voxel.
        Vec3 u=new Vec3(cos(a),sin(a),0),v=new Vec3(-sin(a)*cos(a*.7),cos(a)*cos(a*.7),sin(a*.7));
        Vec3 w=u.cross(v).scale(size*.57);
        u=u.scale(size);v=v.scale(size*.71);
        if(u.dot(p)>0)u=u.reverse();
        if(v.dot(p)>0)v=v.reverse();
        if(w.dot(p)>0)w=w.reverse();
        Vec3 near=p.add(u).add(v).add(w);
        u=u.scale(-2);v=v.scale(-2);w=w.scale(-2);
        face(near,u,v,hot?0xff62091b:0xff24161f);
        face(near,v,w,hot?0xfff23820:0xff6b3b3a);
        face(near,u,w,0xff110912);
    }
    private void vertex(Vec3 p,int color){lines.addVertex((float)p.x,(float)p.y,(float)p.z).setColor(color);}
    private void finish(){finish(null);}
    private void finish(ShaderInstance program){
        var mesh=lines.build();if(mesh==null)return;
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        RenderSystem.disableCull();RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        if(additive)RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        else RenderSystem.defaultBlendFunc();
        if(strokes==null)strokes=new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        try{
            strokes.bind();strokes.upload(mesh);
            strokes.drawWithShader(view,proj,program==null?GameRenderer.getPositionColorShader():program);
        }finally{
            VertexBuffer.unbind();BufferUploader.invalidate();
            if(additive)RenderSystem.defaultBlendFunc();
            if(!blend)RenderSystem.disableBlend();if(cull)RenderSystem.enableCull();
            if(!test)RenderSystem.disableDepthTest();RenderSystem.depthMask(write);
        }
    }
    // Bursts have fixed world-space seeds. Each stroke writes its own short-lived
    // black incision, hot lip, white leading point and a split trail of fragments.
    // Widths are relative to the same projected half-width. Never re-roll a live stroke.
    private enum Ink {
        THREAD(.46,.16,0xffffd9c4), VERMILION(1,.28,0xffff1129),
        PAPER(1.65,.68,0xffffffff), SOOT(2.05,.12,0xff000000),
        RAZOR(.86,.26,0xffffffff), EMBER(1.54,.57,0xffff3924),
        ABYSS(2.55,.105,0xffeb0019);
        final double size,lip;
        final int rim;
        Ink(double size,double lip,int rim){this.size=size;this.lip=lip;this.rim=rim;}
        boolean mono(){return this==PAPER||this==SOOT||this==RAZOR;}
    }
    private static final Ink[] INKS={Ink.VERMILION, Ink.THREAD, Ink.RAZOR, Ink.EMBER,
            Ink.SOOT, Ink.VERMILION, Ink.THREAD, Ink.PAPER, Ink.RAZOR, Ink.ABYSS,
            Ink.THREAD, Ink.VERMILION, Ink.SOOT, Ink.THREAD, Ink.EMBER, Ink.PAPER};
    private void incision(Vec3 p,Vec3 u,double length,double w,double time,double strength,Ink ink){
        if(time<=0||time>=1||strength<.02)return;
        double front=1-pow(1-min(1,time*3.4),3);
        double tail=ease(.37,1,time);
        double a=strength*(1-ease(.28,1,time));
        Vec3 across=u.cross(p).normalize();
        Vec3 start=p.add(u.scale(length*(tail*2-1))),end=p.add(u.scale(length*(front*2-1)));
        boolean mono=ink.mono();
        w*=ink.size;
        double size=w*(.17+.83*sin(PI*min(.99,time*1.68)));
        int black=mono?0xff000000:0xff0c020e, white=mono?0xffffffff:0xfffff4de;
        if(!mono)stroke(start,end,w*3.7,0xffef0016,.17*a);
        if(ink==Ink.PAPER){
            stroke(start,end,size*1.36,black,a);
            stroke(start,end,size,white,a);
            Vec3 border=across.scale(size*.61);
            stroke(start.subtract(border),end.subtract(border),size*.094,black,a);
        }else{
            stroke(start,end,size*(mono?1.19:1.62),ink.rim,a);
            stroke(start,end,size,black,a);
            Vec3 offset=across.scale(size*(ink==Ink.EMBER?.29:.72));
            stroke(start.add(offset),end.add(offset),size*ink.lip,white,a);
            if(ink==Ink.ABYSS||ink==Ink.SOOT){
                Vec3 rail=across.scale(size*1.13);
                stroke(start.subtract(rail),end.subtract(rail),size*.047,white,a*.88);
            }
        }
        if(!mono&&(ink==Ink.EMBER||ink==Ink.ABYSS))
            star(end,w*(5+3*flash(time,.48)),.27,1.3,a);
        if(time<.39){
            stroke(end.subtract(u.scale(.18*length)),end,w*.64,white,a);
            stroke(end.subtract(across.scale(w*4)),end.add(across.scale(w*4)),w*.24,mono?white:0xffff9c84,a);
        }
        if(ink==Ink.THREAD||ink==Ink.RAZOR)return;
        for(int i=0;i<3;i++){
            Vec3 chip=start.lerp(end,.22+i*.29).add(across.scale((i%2==0?1:-1)*w*(3+i+time*16)));
            int color=mono?(i==1?white:black):(i==1?0xffffaa7a:0xffff0827);
            spark(chip,chip.add(u.scale(length*(.13+.03*i))),w*.21,color,.87*a);
        }
    }
    // A short-lived, air-shearing wake travels away from the palm along the chosen plane.
    // The wide black fault stays straight. This is only the pressure and edge light.
    void shear(RenderLevelStageEvent e,Fx f,double t){
        matrices(e);
        Vec3 dir=f.look(),p=f.pos().subtract(eye);
        if(p.lengthSqr()>144*144)return;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        Vec3 axis=CrimsonNet.axis(dir,f.angle()),normal=axis.cross(dir);
        begin();
        // Lift two banks of debris perpendicular to the split. The wave travels
        // into depth, leaving a slower dust wake after the cut has vanished.
        for(int i=0;i<(lite?22:72);i++){
            double a=i*2.399963,depth=3.3+22*abs(sin(13.7*a));
            double life=(t-2.2-depth*.19)/(11+4*abs(sin(a)));
            if(life<=0||life>=1)continue;
            double side=i%2==0?1:-1,force=life*(2-life);
            double span=(.38+.43*abs(sin(a*.54)))*depth;
            Vec3 root=p.add(dir.scale(depth+3*life)).add(axis.scale(side*span));
            Vec3 head=root.add(normal.scale((i%4<2?1:-1)*(.46+force*depth*(.16+.23*abs(cos(a))))))
                .add(axis.scale(side*force*2.63)).add(0,-2.39*life*life,0);
            double fade=flash(life,1);
            if(i%3==0)puff(head,depth*(.034+.079*life),a+life*2.4,.42*fade,i%2==0?0xff2c303a:0xffe8eef5);
            else fragment(head,(.035+.09*abs(sin(a)))*fade,a+life*5,false);
            if(i%4==1)needle(head,head.add(axis.scale(side*fade*1.9)),.031*fade,0xfffff1e5,fade);
        }
        // Roll belongs to the cutting plane. The air is ejected left/right even on
        // steep casts. Reserve an angular corridor for the target at every depth.
        Vec3 right=CrimsonNet.axis(dir,0),vertical=right.cross(dir);
        for(int sign=-1;sign<=1;sign+=2){
            Vec3 out=right.scale(sign);
            for(int i=0;i<(lite?15:34);i++){
                double seed=i*2.39996+sign*.26;
                double lag=.28*(i%5)+.21*(1+sin(seed));
                double life=(t-lag)/(9.5+2.3*cos(seed*1.37));
                if(life<=0||life>=1)continue;
                double jet=1-pow(1-life,6),roll=life*(2-life);
                double depth=3.8+(i%5)*1.51+roll*(3.1+2.4*cos(2*seed));
                double r=(.63+.41*abs(sin(seed*2.73)))*(.32+roll*2.63);
                double distance=.29*depth+1.3*r+jet*(.74+9.1*pow(sin(seed*1.28),2));
                double height=(.6+roll*2.52)*sin(seed+life*3.3)+life*life*1.14;
                Vec3 at=p.add(dir.scale(depth)).add(out.scale(distance)).add(vertical.scale(height));
                double power=ease(0,.052,life)*(1-ease(.12,.92,life));
                puff(at,r*1.21,seed+life*4.5,.69*power,0xffc4d7e5);
                puff(at.add(out.scale(.24*r)).add(vertical.scale(.23*r)),r,seed-life*5.7,.94*power,0xffffffff);
                if(i%3==0){
                    Vec3 tail=at.subtract(out.scale(min(.41*distance,2.74*(1-life))));
                    needle(tail,at.add(out.scale(1.6*r)),.062*power,0xfff7fcff,power);
                    if(!lite)wind(at,out,vertical,r,seed+life,1.8,.16*r,.73*power);
                }
            }
            // The fast leading arcs break outwards across the flanks, leaving
            // a thinner trail of torn white streamers at the edge of the plume.
            for(int j=0;j<(lite?3:5);j++){
                double u=(t-.36*j)/(5.83+.54*j);
                if(u<=0||u>=1)continue;
                double jet=1-pow(1-u,3),r=.33+jet*(3.1+j*.81);
                double depth=3.65+j*1.38+jet*2.1;
                Vec3 hub=p.add(dir.scale(depth)).add(out.scale(.31*depth+jet*1.38));
                wind(hub,out,vertical,r,-1.37+.19*sin(j*5.1),2.59,.35*(1-u)+.045,.96*flash(u,1));
            }
        }
        for(int i=0;i<(lite?21:65);i++){
            double age=(t-4-4.1*abs(sin(i*2.713)))/16;
            if(age<=0||age>=1)continue;
            double side=i%2==0?1:-1,split=age*(2-age);
            Vec3 a=p.add(dir.scale(5.1+abs(cos(2.578*i))*13+age*4))
                .add(axis.scale(side*(.5+split*(4+16*abs(sin(i*2.658))))))
                .add(normal.scale((i%3==0?-1:1)*(.18+split*(.16+1.85*abs(cos(1.37*i))))));
            Vec3 tail=a.subtract(axis.scale(side*(1-age)*(1+1.8*abs(sin(i*.948)))));
            needle(tail,a,.043*(1-age),0xff14030a,flash(age,1));
            needle(tail,a,.018*(1-age),i%3==0?0xffcde3ff:0xffffffff,flash(age,1));
        }
        finish();
    }
    // The core, border and glow all converge to a point at the same depth.
    private void ribbon(Vec3 a,Vec3 b,Vec3 width,int inner,int outer){
        Vec3 left=a.lerp(b,.13),right=a.lerp(b,.87);
        if(inner==outer){
            Vec3 l=left.subtract(width),r=right.subtract(width);
            Vec3 u=left.add(width),v=right.add(width);
            vertex(a,inner);vertex(l,inner);vertex(u,inner);vertex(a,inner);
            vertex(l,inner);vertex(r,inner);vertex(v,inner);vertex(u,inner);
            vertex(r,inner);vertex(b,inner);vertex(b,inner);vertex(v,inner);
            return;
        }
        // Feather along the length as well as across the blade. The tip
        // receives zero alpha even on the degenerate edge of the end cap.
        for(int sign=-1;sign<=1;sign+=2){
            Vec3 cross=width.scale(sign);
            vertex(a,outer);vertex(left,inner);vertex(left.add(cross),outer);vertex(a,outer);
            edgeStrip(left,right,cross,cross,inner,outer);
            vertex(right,inner);vertex(b,outer);vertex(b,outer);vertex(right.add(cross),outer);
        }
    }
    private void fieldEdge(Vec3 a,Vec3 b,double w,int rgb,double alpha){
        if(w<=0||alpha<.01)return;
        int color=tint(rgb,alpha);
        ribbon(a,b,b.subtract(a).cross(a).normalize().scale(w),color,color);
    }
    private void groundWake(CrimsonField.Cut cut,double t,double gain){
        double life=(t-cut.born())/30;
        if(life<0||life>=1)return;
        Vec3 a=cut.a().subtract(eye),b=cut.b().subtract(eye);
        Vec3 axis=b.subtract(a).normalize(),side=new Vec3(-axis.z,0,axis.x);
        double opacity=gain*(1-ease(.35,1,life));
        double heat=opacity*(1-ease(.08,.66,life));
        int ash=tint(0x030005,opacity),lip=tint(0xff5734,heat);
        // Split the reflective plane. Each irregular plate has a black face and a hot lip.
        Vec3 prev=a;
        for(int j=1;j<=28;j++){
            double q=j/28.,seed=cut.born()*3.1+j*2.43;
            Vec3 next=a.lerp(b,q).add(side.scale(.17*sin(seed)));
            double w=(.23+.31*abs(cos(seed*1.67)))*(1-life)*sin(PI*q);
            for(int sign=-1;sign<=1;sign+=2){
                Vec3 rise=side.scale(sign*w).add(0,w*(.29+.61*heat),0);
                Vec3 u=prev.add(rise.scale(.64)),v=next.add(rise);
                vertex(prev,ash);vertex(next,ash);vertex(v,tint(0x831024,opacity));vertex(u,ash);
                fieldEdge(u,v,(.028+.037*heat)*(1-life),0xff643b,opacity);
                if(j%3==0)needle(u,v,.047*heat,0xfff8d6,heat);
            }
            prev=next;
        }
        ribbon(a,b,side.scale(.31*(1-life)),ash,ash);
        ribbon(a,b,side.scale(.093*(1-life)),lip,lip);
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        for(int i=0;i<(lite?7:17);i++){
            double seed=i*2.4+cut.born()*1.1,sign=i%2==0?1:-1;
            Vec3 root=a.lerp(b,.5+.43*sin(seed));
            double r=.89+.66*cos(seed*5.1);
            Vec3 elbow=root.add(side.scale(sign*r)).add(axis.scale(.41));
            Vec3 end=elbow.add(side.scale(sign*r*.47)).add(axis.scale(1.37*r));
            ribbon(root,elbow,axis.scale(.09),ash,ash);
            ribbon(elbow,end,side.scale(.055),lip,lip);
            double u=life*(1.48+.66*r);
            if(u>=1)continue;
            Vec3 p=root.add(side.scale(sign*(.1+2.3*r*u))).add(0,(.84+1.84*r)*4*u*(1-u),0);
            double size=(.115+.24*r)*sqrt(gain)*(1-ease(.69,1,u));
            fragment(p,size,seed+6*u,i%3==0);
            if(i%3==0){
                puff(root.add(side.scale(sign*r*u)).add(0,.3+1.82*u,0),
                    .35+1.6*u,seed+2*u,opacity*.67*flash(u,1),0xffb59c9d);
            }
        }
    }
    // Backlit dust rises more slowly than the dark shards crossing its face.
    private void breakClouds(CrimsonField field,double t,double gain){
        var sites=field.breaks;
        while(!sites.isEmpty() && t-sites.getFirst().born()>=26)sites.removeFirst();
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        int left=lite?5:13;
        for(var it=sites.descendingIterator();it.hasNext() && left>0;){
            var site=it.next();
            Vec3 origin=site.at().subtract(eye);
            if(!visible(origin,9.) || origin.lengthSqr()<2.)continue;
            left--;
            double age=t-site.born();
            double u=clamp(age/26.,0.,1.);
            double seed=(site.seed()&65535)*.017;
            double opacity=gain*(1-ease(.38,1.,u))*ease(1.5,6.,origin.length());
            double rise=u*(2-u);
            Vec3 billow=origin.add(cos(seed)*rise,3.6*rise,sin(seed)*rise);
            puff(billow,.75+rise*3.6,seed+u,opacity*.91,0xff23040e);
            if(!lite){
                Vec3 lip=billow.add(-1.6*sin(seed)*rise,1.55*rise,1.6*cos(seed)*rise);
                puff(lip,.52+rise*2.46,seed+2*u,opacity*.62,0xffff714a);
                puff(lip.add(0,-.68,0),.4+rise*2.,seed+u,opacity*.88,0xff440719);
            }
            puff(billow.add(.4,1.13*rise,0),.65+rise*2.7,seed-u,opacity*.68,0xffbe3931);
            if(!lite)puff(origin.add(0,.7*rise,0),1.+4.*rise,seed+rise,opacity*.64,0xff0c0308);
            if(age>=18)continue;
            u=clamp(age/18.,0.,1.);
            rise=u*(2-u);
            opacity*=1.-ease(.65,1.,u);
            // A single cut plane per confirmed break site. Chips separate along
            // its normal, then tumble under gravity through the slower dust.
            Vec3 along=new Vec3(cos(seed),.52*sin(2.7*seed),sin(seed)).normalize();
            Vec3 normal=new Vec3(-sin(seed),0,cos(seed));
            if(age<4){
                Vec3 span=along.scale(1.45+.78*ease(0,2,age));
                double heat=opacity*(1-ease(.5,4,age));
                needle(origin.subtract(span),origin.add(span),.16,0xffef3016,.54*heat);
                needle(origin.subtract(span),origin.add(span),.034,0xffffedce,heat);
            }
            for(int i=0;i<(lite?5:14);i++){
                double a=seed+2.4*i, k=.5+.5*sin(a*5.31);
                double sign=i%2==0?1:-1;
                Vec3 seam=origin.add(along.scale(.88*sin(a*1.63)));
                Vec3 drift=normal.scale(sign*(1.4+3.6*k)).add(along.scale(1.9*cos(a)));
                double y=u*(6.5+6.2*abs(cos(3.72*a))-13*u);
                Vec3 p=seam.add(drift.scale(rise)).add(0,y,0);
                double size=(.064+.19*k*k)*opacity;
                if(i<2)fragment(p,(.27+.085*k)*opacity,a+sign*u*6,u<.23);
                else if(i%3==0)fragment(p,size,a+u*8,false);
                else flake(p,a+u*(6+k*8),size*.72,0xff10030a,opacity);
                if(i%3==1 && u<.46)spark(p.subtract(drift.scale(.13)).add(0,-.39,0),p,.029,0xffff843d,opacity*(1-u/.46));
            }
        }
    }
    private void inkWake(CrimsonField.Cut cut,double t,double strength){
        double life=(t-cut.born())*.1;
        if(life<=0||life>=1)return;
        boolean floor=cut.layer()==CrimsonField.Layer.FLOOR;
        boolean graze=cut.layer()==CrimsonField.Layer.GRAZE;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        Vec3 a=cut.a().subtract(eye),b=cut.b().subtract(eye);
        Vec3 axis=b.subtract(a).normalize();
        Vec3 outward=floor?new Vec3(0,1,0):axis.cross(a).normalize();
        double alpha=strength*flash(life,1);
        int n=graze?(lite?6:15):floor?(lite?5:13):(lite?3:8);
        for(int i=0;i<n;i++){
            double seed=cut.born()*1.57+i*7.13+cut.ink()*.53;
            Vec3 root=a.lerp(b,.5+(graze?.21:.42)*sin(seed));
            double dir=floor||i%2==0?1:-1;
            double size=clamp(root.length()*.077,.16,.87);
            double push=(.35+.65*abs(sin(seed*1.82)))*life*(2-life);
            Vec3 p=root.add(outward.scale(dir*push*size*1.37)).add(0,life*life*.51,0)
                    .add(axis.scale(sin(seed*1.71)*push*.32));
            if(p.lengthSqr()<1.5)continue;
            if(!visible(p,size*3))continue;
            double r=size*(.43+life*1.86);
            if(graze){
                // Two pressure wakes peel away from the blade, leaving a clear centre.
                p=p.add(outward.scale(dir*size*(.52+3.1*push)));
                double mist=alpha*(1-life);
                puff(p,r*1.94,seed+push*dir*2.6,mist*.59,i%2==0?0xfffbe1da:0xff350615);
                if(!lite){
                    Vec3 chip=p.add(axis.scale(.17*sin(seed))).add(0,-life*life*.67,0);
                    spark(chip,chip.add(outward.scale(dir*.17*(1-life))),.013,
                        i%3==0?0xffff132e:0xfffff2de,mist);
                }
            }
            if(!floor&&i%3==1)fragment(p,size*.26*alpha,seed+life*6,i%2==0);
            puff(p,r*1.13,seed+life*2.2,alpha*(floor?.54:.72),i%3==0?0xff8a2531:0xff040107);
            if(!lite&&i%2==0){
                puff(p.add(0,r*.39,0),r*.87,seed-life*2,alpha*.36,0xffdcbdc4);
                puff(p.add(axis.scale(.31*r)),r*.66,seed+.52,alpha*.63,0xff080108);
            }
            if(i%2==0){
                Vec3 s=axis.scale(size*(.51+1.3*(1-life)));
                needle(p.subtract(s),p.add(s),size*.116*(1-life),0xff040107,alpha);
            }
            if(i%3==1)flake(p,seed+life*5,size*.11*(1-life),0xff090109,alpha);
        }
    }
    // All layers appear at full length. Only the cross section and opacity collapse.
    private double depth(Vec3 v){
        return -(view.m02()*v.x+view.m12()*v.y+view.m22()*v.z+view.m32());
    }
    private boolean visible(Vec3 point,double radius){
        double d=depth(point);
        if(d<-radius)return false;
        double x=view.m00()*point.x+view.m10()*point.y+view.m20()*point.z+view.m30();
        double y=view.m01()*point.x+view.m11()*point.y+view.m21()*point.z+view.m31();
        return abs(x)*abs(proj.m00())<d+3*radius&&abs(y)*abs(proj.m11())<d+3*radius;
    }
    // Long, flat decals would bridge holes. Keep the depth-projected scar
    // on uneven ground, reserving the extra mesh for supported spans.
    private boolean supported(CrimsonField.Cut cut){
        for(int i=0;i<=12;i++){
            Vec3 p=cut.a().lerp(cut.b(),i/12.);
            var pos=net.minecraft.core.BlockPos.containing(p.x,p.y-.18,p.z);
            if(!mc.level.hasChunkAt(pos)||mc.level.getBlockState(pos).isAir())return false;
        }
        return true;
    }
    private void fieldCuts(CrimsonField field,double t,double gain,boolean primary,boolean frozen,boolean hot,double water){
        if(primary&&!hot&&gain>.08)for(var cut:field.smoke){
            if(!visible(cut.a().lerp(cut.b(),.5).subtract(eye),cut.a().distanceTo(cut.b())*.5+6))continue;
            if(cut.layer()==CrimsonField.Layer.FLOOR){
                if(!supported(cut))continue;
                groundWake(cut,t,gain);
            }
            inkWake(cut,t,gain);
        }
        for(var cut:field.cuts){
            double age=cut.age(t);
            if(age<0||age>=1)continue;
            var layer=cut.layer();
            boolean floor=layer==CrimsonField.Layer.FLOOR;
            boolean graze=layer==CrimsonField.Layer.GRAZE;
            boolean near=graze||layer==CrimsonField.Layer.FLANK;
            if((floor&&(hot||!supported(cut)))||(!primary&&layer!=CrimsonField.Layer.SKY))continue;
            Vec3 a=cut.a().subtract(eye),b=cut.b().subtract(eye);
            // Trim the centreline before building the bevel. A depth-clipped
            // wide quad would leave a flat stump at the lake or near plane.
            if(!floor){
                if(a.y<water&&b.y<water)continue;
                if(a.y<water)a=a.lerp(b,(water-a.y)/(b.y-a.y));
                if(b.y<water)b=b.lerp(a,(water-b.y)/(a.y-b.y));
            }
            double da=depth(a),db=depth(b),front=near?.95:1.4;
            if(da<front&&db<front)continue;
            if(da<front)a=a.lerp(b,(front-da)/(db-da));
            if(db<front)b=b.lerp(a,(front-db)/(da-db));
            double length=a.distanceTo(b);
            if(length<(floor?.47:near?2.4:5.2)||!visible(a.lerp(b,.5),length*.5+1.))continue;
            // Reject short foreshortened head-on stubs after water and near-plane clipping.
            if(!floor&&a.normalize().dot(b.normalize())>.992)continue;
            double pixels=max(front,min(da,db))*2/max(1.,abs(proj.m11())*mc.getMainRenderTarget().height);
            // Full-length strike, then a variable, softer release on the bevel.
            double release=.17+.19*((cut.ink()*7+cut.born())&7)/7.;
            double alpha=gain*(1-ease(release,1,age));
            if(alpha<.015)continue;
            double snap=1-ease(.035,.64,age);
            if(layer==CrimsonField.Layer.THREAD){
                int i=cut.ink(),color=frozen||i%5==0?0xfffff8ef:i%4==0?0xff080310:0xffff0c26;
                fieldEdge(a,b,max(pixels*.88,cut.width()*(.74+.86*snap)),color,alpha*(.61+.28*snap));
                continue;
            }
            if(cut.ink()==5||cut.ink()==11){
                // Same nib and bevel as Cleave Shot. Alternate ivory and crimson with a dry wake.
                Vec3 axis=b.subtract(a).normalize(),mid=a.lerp(b,.5);
                double dist=axis.cross(a).length();
                double width=cut.width()*(near?3.1:2.38)*(.29+.71*ease(1,6,dist))*(.38+.83*snap);
                width=min(min(length*.023,pixels*(near?11.4:8.6)),max(width,pixels*1.53));
                talon(mid,axis,.5*length,width,alpha,snap,cut.ink()==5,.54);
                if(primary&&snap>.04){
                    Vec3 normal=axis.cross(mid).normalize();
                    for(int j=-1;j<=1;j+=2){
                        Vec3 root=mid.add(normal.scale(j*width*(2.5+3*age)));
                        Vec3 end=root.add(axis.scale(j*width*15));
                        needle(root,end,width*.32,0xff030106,alpha);
                        spark(root,end,width*.113,0xffffe8df,snap*alpha);
                    }
                }
                continue;
            }
            Ink ink=INKS[cut.ink()];
            Vec3 axis=b.subtract(a).normalize(),normal=axis.cross(a).normalize();
            double d=axis.cross(a).length();
            double w=cut.width()*ink.size*(near||floor?1:.31+.69*ease(1,8,d));
            if(!near&&!floor)w=max(w,pixels*(1.42+.28*(cut.ink()%3)));
            w=min(w,.020*length);
            boolean broad=ink==Ink.ABYSS||ink==Ink.SOOT||ink==Ink.PAPER;
            double size=w*(.28+.36*(1-age)+.76*snap)*(near&&broad?1.44:1.);
            // Cap only oversized projected accents. Thin and distant strokes keep their profile.
            size=min(size,pixels*(near?9.5:8.0));
            if(broad&&(near||floor||d>8)){
                Vec3 off=normal.scale(-w*(2.2+.86*age));
                needle(a.lerp(b,.04).add(off),a.lerp(b,.67).add(off),w*.46,0xff010005,alpha*.92);
            }
            boolean mono=ink.mono();
            int black=mono?0xff000000:0xff0c0009,white=mono?0xffffffff:0xfffff5de;
            int rim=mono?white:0xffff0326;
            double bloom=GodWandConfig.CLIENT.bloomStrength;
            if(bloom>0&&snap>.015&&(graze||near||broad)){
                double energy=alpha*snap*bloom;
                Vec3 light=normal.scale(size*(graze?10:near?7:4.6));
                ribbon(a,b,light,tint(rim,energy*(graze?.38:.20)),tint(rim,0));
                if(graze&&d<6){
                    Vec3 contact=cut.closest(eye).subtract(eye);
                    double power=energy*CrimsonField.proximity(d);
                    softLight(contact,1.83,cut.born(),power*.47,rim);
                    softLight(contact,.73,cut.born(),power*.64,white);
                    if(GodWandConfig.CLIENT.impactFrames)
                        softLight(contact,4.3,cut.born(),power*.24*(1-ease(.05,.39,age)),white);
                }
            }
            // Outer pressure light peaks at birth. The black split is left behind.
            if(snap>.02){
                Vec3 halo=normal.scale(size*(near?5.9:3.7));
                int glow=tint(rim,alpha*snap*(near?.52:.33)),clear=tint(rim,0);
                ribbon(a,b,halo.scale(1.43),tint(rim,alpha*snap*.16),clear);
                ribbon(a,b,halo.scale(.57),glow,clear);
            }
            if(ink==Ink.PAPER){
                fieldEdge(a,b,size*1.47,black,alpha);
                fieldEdge(a,b,size,white,alpha);
                fieldEdge(a,b,size*.26,black,(1-snap)*alpha);
            }else{
                fieldEdge(a,b,size*(mono?1.21:1.64),rim,alpha);
                fieldEdge(a,b,size,black,alpha);
                // Both lips converge to the same point as the black core.
                Vec3 n=normal.scale(size);
                bevel(a,b,n,.79-ink.lip,.79+ink.lip,white,alpha);
                if(near||floor||ink==Ink.ABYSS)bevel(a,b,n,-.9,-.68,white,alpha*.92);
                if(snap>.01&&ink!=Ink.SOOT&&ink!=Ink.ABYSS)
                    fieldEdge(a,b,size*.82,white,alpha*snap*.94);
            }
            if(!near&&!floor)continue;
            Vec3 p=a.lerp(b,.5);
            if(near&&snap>.03){
                // The glint is fixed to the break, never to a travelling tip.
                Vec3 cross=normal.scale(w*(4+5*snap));
                needle(p.subtract(cross),p.add(cross),w*.44,white,alpha*snap);
            }
            // Fracture chips leave opposite edges simultaneously, across the slit.
            Vec3 away=floor?new Vec3(0,1,0):normal;
            int n=floor?16:9;
            for(int i=0;i<n;i++){
                double seed=i*7.36+cut.born()*2.39;
                Vec3 source=a.lerp(b,.5+.44*sin(seed));
                double sign=floor||i%2==0?1:-1;
                double radius=(floor?1.4:cut.width()*12)*(.4+.6*abs(cos(seed)));
                Vec3 impulse=away.scale(sign*radius).add(axis.scale(.25*radius*sin(1.73*seed)));
                double travel=.09+age*(2-age);
                Vec3 head=source.add(impulse.scale(travel));
                spark(head.subtract(impulse.scale(.37*(1-age))),head,.41*cut.width(),
                    i%3==0?white:rim,alpha);
            }
        }
        // Draw last so the wider ink blades never erase their own four points.
        if(primary&&gain>.12)for(var cut:field.cuts){
            boolean near=cut.layer()==CrimsonField.Layer.FLANK;
            if(!near&&(cut.layer()!=CrimsonField.Layer.SKY||cut.ink()%4!=1))continue;
            double age=cut.age(t);
            if(age<0||age>=1)continue;
            double seed=cut.born()*1.72+cut.ink()*4.13;
            Vec3 point=cut.a().lerp(cut.b(),.5+.24*sin(seed)).subtract(eye);
            if(point.lengthSqr()<2.25||point.y<water||!visible(point,4))continue;
            double pulse=1-ease(.32,.96,age);
            // Lock size, enamel and shape to the cut for its whole life.
            double scale=.64+.96*pow(abs(sin(4.31*seed)),3);
            double r=clamp(point.length()*(near?.089:.065)*scale,.16,5.1)*(.64+.36*pulse);
            double power=gain*pulse,tilt=.33*sin(seed);
            int variant=(int)floor(6*(.5+.499*sin(seed*2.73)));
            if(variant==0)star(point,r*1.23,tilt,1.19,power);
            else if(variant==1)sigil(point,r,tilt,true,true,power);
            else enamel(point,r,tilt,power,variant);
        }
    }
    private void surge(Vec3 base,Vec3 dir,double t,boolean lite){
        Vec3 side=CrimsonNet.axis(dir,0);
        for(int j=0;j<(lite?24:64);j++){
            double k=(t-49-(j%9)*1.23)/34.;
            if(k<=0||k>=1)continue;
            double s=j%2==0?1:-1;
            double lane=4.8+13.4*abs(cos(j*1.73));
            double rise=(4+12*abs(sin(j*2.17)))*4*k*(1-k);
            Vec3 launch=base.add(dir.scale(9+sin(j*.65)*5)).add(side.scale(s*lane)).add(0,.16,0);
            Vec3 top=launch.add(side.scale(s*k*7.6)).add(0,rise,0).add(dir.scale(k*3));
            double gain=flash(k,1);
            Vec3 baseMist=launch.add(side.scale(s*k*8.6)).add(0,k*1.7,0);
            puff(baseMist,1.4+2.38*k,j+k*2,.36*gain);
            double dy=(1-2*k)*3.2;
            Vec3 tail=top.add(side.scale(-s*.66)).add(0,-dy,0);
            needle(tail,top,.082,0xfff11024,gain);
            needle(tail,top,.026,0xffffb294,gain);
            if(j%3==0)fragment(top,.18*gain,k*5+j,true);
        }
    }
    private void eject(Vec3 center,double t,int count,double size){
        if(t<0||t>35)return;
        Random r=new Random(682);
        for(int i=0;i<count;i++){
            double a=r.nextDouble()*PI*2;
            double k=t-r.nextDouble()*5;
            double s=(.035+.16*r.nextDouble())*size;
            double v=.22+r.nextDouble()*.76;
            double speed=.22+r.nextDouble()*.77;
            if(k<0)continue;
            double h=k*(v-.035*k);
            if(h<0)continue;
            double d=1+k*speed;
            var p=center.add(cos(a)*d,h+.16,sin(a)*d);
            double fade=1-ease(.55,1,k*.035/v);
            fragment(p,s*fade,a+k*.23,i%4==0);
            if(i%4==0)spark(p.add(-cos(a)*speed,-v+.07*k,-sin(a)*speed),p,s*.12,0xffff4519,.74*fade);
        }
    }
    private void pressureWake(Vec3 mouth,double radius,double phase,boolean lite){
        double strength=ease(0,.055,phase)*(1-ease(.49,1,phase));
        if(radius>15){
            double shore=sqrt(radius*radius-225);
            Vec3 foot=mouth.add(0,-14.84,0);
            int n=lite?28:76;
            for(int i=0;i<n;i++){
                double a=i*2*PI/n+.024*sin(i*13.9);
                double k=.5+.5*sin(i*37.13);
                Vec3 dir=new Vec3(cos(a),0,sin(a));
                Vec3 p=foot.add(dir.scale(shore*(.68+.31*k)));
                if(!visible(p,6)||p.lengthSqr()<4)continue;
                double height=min(1.,shore*.14)*(1.+3.1*k)*strength;
                puff(p.add(0,height*.36,0),height*1.35,a+phase*2,strength*.63,
                        i%3==0?0xff530816:0xfff3836e);
                spark(p.add(dir.scale(-min(shore*.2,4.))).add(0,.06,0),
                      p.add(0,height*.48,0),.049,0xffffc1a0,strength*.86);
            }
        }
        // Each streak keeps its launch direction, even during the camera turn.
        int n=lite?36:108;
        for(int i=0;i<n;i++){
            double a=i*2.399963, y=.72*sin(9.38*i+.4), side=sqrt(1-y*y);
            Vec3 dir=new Vec3(side*cos(a),y,side*sin(a));
            double run=radius*(.79+.2*sin(3.7*i));
            Vec3 tip=mouth.add(dir.scale(run));
            if(run*y< -14.8 || tip.lengthSqr()<3 || !visible(tip,7))continue;
            spark(tip.subtract(dir.scale(min(8,run*.34))),tip,.035+.044*abs(y),
                    i%4==0?0xffffe5c6:0xffff3721,strength*.86);
            if(i%3==1)flake(tip,a+phase*7,.12*strength,0xff190108,strength);
        }
    }
    private void ring(Vec3 at,double age,double reach){
        double k=min(1,age/28),r=reach*k*(2-k);
        for(int i=0;i<96;i++){
            double a=i*PI/48,b=(i+1)*PI/48;
            stroke(at.add(cos(a)*r,.14,sin(a)*r),at.add(cos(b)*r,.14,sin(b)*r),.09,0xffff4e44,1-k);
        }
    }
    // A concave four-point silhouette, with a soft falloff even when post FX are off.
    private void star(Vec3 p,double radius,double tilt,double stretch,double alpha){
        if(alpha<.022||radius<.004||p.lengthSqr()<.105)return;
        Vec3 n=p.normalize(),x=CrimsonNet.axis(n,toDegrees(tilt)),y=x.cross(n);
        radius=min(radius,p.length()*.47);
        Vec3 u=x.scale(radius*stretch),v=y.scale(radius);
        Vec3 left=u.reverse(),down=v.reverse();
        int hot=tint(0xff1129,alpha*.35),clear=0x00ff0019;
        Vec3 prev=x.scale(radius*.79);
        for(int i=1;i<=12;i++){
            double a=i*PI/6;
            Vec3 next=x.scale(radius*.79*cos(a)).add(y.scale(radius*.79*sin(a)));
            vertex(p,hot);vertex(p.add(prev),clear);vertex(p.add(next),clear);vertex(p,hot);
            prev=next;
        }
        for(int pass=0;pass<2;pass++){
            double w=pass==0?.236:.107;
            int core=tint(pass==0?0xff2308:0xfffdf7,alpha);
            int rim=tint(pass==0?0xff0023:0xfff4d4,alpha*(pass==0?.14:.83));
            petal(p,u,v,w,core,rim);petal(p,left,v,w,core,rim);
            petal(p,v,u,w/stretch,core,rim);petal(p,down,u,w/stretch,core,rim);
        }
    }
    private void petal(Vec3 p,Vec3 longAxis,Vec3 shortAxis,double w,int center,int rim){
        Vec3 shoulder=p.add(longAxis.scale(.105)),side=shortAxis.scale(w);
        vertex(p,center);vertex(shoulder.add(side),rim);
        vertex(p.add(longAxis),rim);vertex(shoulder.subtract(side),rim);
    }
    private static double flash(double t,double duration){
        if(t<=0||t>=duration)return 0;
        return ease(0,.16,t/duration)*(1-ease(.16,1,t/duration));
    }
    // Independent accelerated paths. The head and tail sample the same path at different times.
    private Vec3 converge(Vec3 target,Vec3 offset,Vec3 drift,double k){
        return target.add(offset.scale(1-k*k)).add(drift.scale(4*k*(1-k)));
    }
    private void gather(Vec3 target,double t,double radius,double gain,int count){
        if(gain<.01)return;
        Random rng=new Random(1397);
        for(int i=0;i<count;i++){
            double clock=rng.nextDouble()+t/(11+21*rng.nextDouble());
            int birth=(int)floor(clock);
            double k=clock-birth;
            double a=i*2.39996+birth*3.85;
            double r=radius*(.28+.72*rng.nextDouble());
            Vec3 offset=new Vec3(r*cos(a),radius*(rng.nextDouble()*1.38-.68),r*sin(a));
            Vec3 drift=new Vec3(.19*sin(a*2.3),.22*cos(a*3.7),.16*cos(a*2.9)).scale(radius);
            Vec3 p=converge(target,offset,drift,k);
            double alpha=gain*sin(PI*k);
            double width=(.006+rng.nextDouble()*.012)*sqrt(radius);
            if(i%5==0)star(p,width*(4+7*k)*min(1.,radius*.52),sin(a)*.44,1.34,alpha);
            else if(i%3==0)flake(p,a+3*k,width*(1.1-k*.4),0xffff6a45,alpha);
            else{
                Vec3 tail=converge(target,offset,drift,max(0,k-.052));
                spark(tail,p,width,i%4==0?0xffffedd6:0xffff0017,alpha);
            }
        }
    }
    private void enamel(Vec3 p,double r,double tilt,double alpha,int variant){
        if(alpha<.02)return;
        Vec3 n=p.normalize(),x=CrimsonNet.axis(n,toDegrees(tilt)),y=x.cross(n);
        double aspect=variant==4?1.5:variant==3?.72:1.;
        int ink=0x030208,white=0xfffffa,red=0xff102a;
        int rim=variant==2?ink:variant==5?red:white;
        int lip=variant==2?white:variant==3?ink:variant==4?red:white;
        int core=variant==2?white:ink;
        for(int i=0;i<3;i++){
            double s=i==0?1.13:i==1?.96:.74;
            double w=i==0?.26:i==1?.196:.124;
            Vec3 u=x.scale(r*s*aspect),v=y.scale(r*s);
            int col=tint(i==0?rim:i==1?lip:core,alpha);
            petal(p,u,v,w,col,col);petal(p,u.reverse(),v,w,col,col);
            petal(p,v,u,w/aspect,col,col);petal(p,v.reverse(),u,w/aspect,col,col);
        }
    }
    // Inward-curved points with a solid ink outline, a hot enamel edge and a hollow core.
    private void sigil(Vec3 p,double r,double tilt,boolean red,boolean hollow,double alpha){
        if(r<.009||alpha<.02||p.lengthSqr()<.13)return;
        Vec3 eyeDir=p.normalize(),u=CrimsonNet.axis(eyeDir,toDegrees(tilt)),v=u.cross(eyeDir);
        r=min(r,p.length()*.35);
        int ink=0xff09030b,lip=red?0xffff1023:0xfffdfeff;
        Vec3 previous=null;
        for(int i=0;i<=12;i++){
            double angle=i*PI/6;
            Vec3 next=p.add(u.scale(cos(angle)*r*.94)).add(v.scale(sin(angle)*r*.94));
            if(previous!=null){
                vertex(p,tint(lip,alpha*.51));vertex(previous,tint(lip,0));vertex(next,tint(lip,0));vertex(p,tint(lip,0));
            }
            previous=next;
        }
        for(int pass=0;pass<4;pass++){
            double reach=r*switch(pass){case 0->1.1;case 1->1.;case 2->.81;default->.58;};
            double shoulder=r*switch(pass){case 0->.196;case 1->.148;case 2->.1;default->.069;};
            int color=tint(switch(pass){case 0->ink;case 1->lip;case 2->0xfffffcfa;default->red?0xff500013:ink;},alpha);
            if(pass==3&&!hollow)break;
            for(int j=0;j<4;j++){
                double x=j<2?1:-1,y=j%2==0?1:-1;
                vertex(p,color);
                vertex(p.add(u.scale(x*reach*.72)),color);
                vertex(p.add(u.scale(x*shoulder)).add(v.scale(y*shoulder*1.16)),color);
                vertex(p.add(v.scale(y*reach*1.32)),color);
            }
        }
    }
    // Hand rendering uses camera space. Split the draw and sweep so a rolled
    // plane never moves the star off the fist as the charge turns into a cast.
    private static Vec3 nearPalm(Vec3 root,Vec3 dir,Vec3 plane,double hand,double pull,double sweep){
        Vec3 right=CrimsonNet.axis(dir,0),up=right.cross(dir);
        return root.add(dir.scale(1.18-.1*pull+.17*sweep))
                .add(right.scale(hand*(.53+.14*pull-.18*sweep)))
                .add(up.scale(-.17-.12*pull+.17*sweep+.12*sin(PI*sweep)))
                .subtract(plane.scale(.91*sweep));
    }
    private Vec3 worldPalm(Vec3 origin,Vec3 forward,Vec3 lateral,double pull,double sweep){
        double a=CrimsonClient.sweepAngle(pull,sweep);
        return origin.add(lateral.scale(.29+.81*sin(a)))
                .add(forward.scale(.81*cos(a)-.12*pull)).add(0,-.25-.12*pull+.24*sweep,0);
    }
    // A fan swept by the wrist, followed by a flying, torn sheet of ink.
    // Only the wake bends in depth. Every point on the cutting front lies on
    // the selected hit plane. There is no stationary bar at the split.
    void worldStroke(RenderLevelStageEvent e,Fx f,double t,boolean composited){
        if(t>(composited?8:12))return;
        matrices(e);
        Vec3 root=f.pos().subtract(eye),dir=f.look();
        if(root.lengthSqr()>180*180)return;
        var caster=mc.level.getEntity(f.source());
        double hand=caster instanceof net.minecraft.world.entity.LivingEntity living&&living.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT?-1:1;
        boolean first=caster==mc.player&&root.lengthSqr()<.64;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        Vec3 axis=CrimsonNet.axis(dir,f.angle()).scale(hand),up=axis.cross(dir).scale(hand);
        double sweep=CrimsonClient.worldSweep(t);
        Vec3 palm=first?nearPalm(root,dir,axis,hand,1,sweep):worldPalm(root,dir,axis,1,sweep);
        begin();
        double pin=1-ease(.91,2.21,t);
        chargeLight(palm,.25*pin,t,pin,0xffeaf7ff);
        // A short exposure of the hand path. Discard the oldest arc first.
        double fan=ease(.46,1.63,t)*(1-ease(2.28,4.7,t));
        if(fan>.005){
            Vec3 prev=null,rim=null;
            int segments=lite?14:29;
            for(int i=0;i<=segments;i++){
                double q=i/(double)segments;
                double sample=max(0,t-2.11*(1-q)),a=CrimsonClient.worldSweep(sample);
                Vec3 at=first?nearPalm(root,dir,axis,hand,1,a):worldPalm(root,dir,axis,1,a);
                double arc=CrimsonClient.sweepAngle(1,a);
                Vec3 radial=dir.scale(cos(arc)).add(axis.scale(sin(arc)));
                Vec3 tip=at.add(radial.scale((first?.65:1.63)*(.21+.79*q)*fan))
                        .add(up.scale(.24*sin(PI*q)*fan));
                if(i>0){
                    int fade=tint(0xdceaff,.047*q*fan),light=tint(0xffffff,.71*q*fan);
                    vertex(prev,fade);vertex(at,fade);vertex(tip,light);vertex(rim,light);
                    needle(rim,tip,.053*fan,0xffffff,q*fan);
                }
                prev=at;rim=tip;
            }
        }
        double age=t-1.53;
        if(age>0){
            double k=ease(0,1.54,age),drive=max(0,age-.79);
            double z=.86+drive*(4.82+drive*1.76);
            double half=min(f.width()*.5,.3+k*5.4+drive*10.3);
            double fade=k*(1-ease(composited?3.54:5.6,composited?6.4:10,age));
            Vec3 center=root.add(dir.scale(z)).add(0,-.21*(1-k),0);
            // One unbroken leading edge, with long fine splinters shed from its
            // trailing face. The cut is straight even as it accelerates away.
            // Detached pressure jets diverge along the selected cutting plane.
            for(int side=-1;side<=1;side+=2){
                for(int j=0;j<(lite?3:7);j++){
                    double life=(age-.55-j*.23)/5.4;
                    if(life<=0||life>=1)continue;
                    double spread=life*(2-life),seed=j*2.4+side;
                    Vec3 jet=root.add(dir.scale(2.4+life*(3.2+j*.48)))
                        .add(axis.scale(side*(.86+spread*(3.8+.58*j))))
                        .add(up.scale(.19*sin(seed)+life*.71*cos(seed)));
                    double strength=flash(life,1);
                    puff(jet,.17+spread*(.42+.18*sin(seed)),seed+life*2,.45*strength,0xffeaf6ff);
                    spark(jet.subtract(axis.scale(side*(.43+life))),jet,.026*(1-life),0xffeffaff,strength);
                }
            }
            double w=fade*(first?.044:.067)*(.83+drive*.42);
            Vec3 left=center.subtract(axis.scale(half)),right=center.add(axis.scale(half));
            Vec3 lip=up.scale(w*.64);
            needle(left,right,w*4.2,0xffd7ecff,.28*fade);
            needle(left,right,w*1.61,0xff04050b,fade);
            needle(left.add(lip),right.add(lip),w*.89,0xfff9fcff,fade);
            for(int i=0;i<(lite?4:9);i++){
                double seed=i*2.4,drift=drive*(.11+.42*abs(cos(seed)));
                Vec3 at=center.subtract(dir.scale(drift)).add(up.scale((i%2==0?1:-1)*(w+drift*.64)));
                double x=.68*sin(seed);
                needle(at.add(axis.scale(half*x)),at.add(axis.scale(half*(x+.56*cos(seed)))),
                    w*.21,i%3==0?0xff000006:0xffeffaff,fade);
            }
        }
        finish();
    }
    void charge(RenderLevelStageEvent e,Fx f,double t,double angle){
        matrices(e);
        var entity=mc.level.getEntity(f.source());
        double u=t/max(1,f.data()),power=ease(0,1,u);
        double sign=entity instanceof net.minecraft.world.entity.LivingEntity l&&l.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT?-1:1;
        Vec3 dir=entity==null?f.look():entity.getViewVector(e.partial());
        Vec3 up=CrimsonNet.axis(dir,0).cross(dir);
        Vec3 center=f.pos().subtract(eye);
        if(center.lengthSqr()>128*128)return;
        Vec3 plane=CrimsonNet.axis(dir,angle).scale(sign);
        double pull=CrimsonClient.drawBack(u);
        Vec3 palm=worldPalm(center.add(0,1.62,0),dir,plane,pull,0);
        // In first person without the shoulder camera keep the focus in front of the lens.
        if(entity==mc.player){
            double detach=ease(.28,1.46,center.add(0,1.62,0).length());
            palm=nearPalm(Vec3.ZERO,dir,plane,sign,pull,0).lerp(palm,detach);
        }
        double gain=ease(0,6,t), lock=ease(.44,1,u);
        Vec3 normal=plane.cross(dir).scale(sign);
        double focus=flash(t-f.data()+2.1,6.1);
        double breath=.5+.5*sin(.23*t);
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        // The entire draw lives in the same moving frame as the fist. Start
        // with long slow wisps. Shorten their path as the luminous knot locks.
        double size=.36+.46*ease(.9,2.65,palm.length());
        double twist=toRadians(angle);
        begin();
        for(int i=0;i<(lite?9:21);i++){
            double cycle=t/(15+i%9)+i*.618;
            double k=cycle-floor(cycle),q=k*k*(.63+.37*k);
            double seed=i*2.39996+floor(cycle)*.79;
            Vec3 sideRay=plane.scale(cos(seed)).add(normal.scale(sin(seed)*(.78-.49*lock)));
            Vec3 start=sideRay.scale((.87+.47*sin(4*seed))*size*(1.7-.49*lock))
                    .add(dir.scale(.83+.47*sin(seed*3)));
            Vec3 bend=up.scale((.22+.19*cos(3*seed))*size);
            Vec3 tip=converge(palm,start,bend,k);
            Vec3 tail=converge(palm,start,bend,max(0,k-.034-.067*q));
            double amp=gain*sin(PI*k)*(.46+.47*lock);
            spark(tail,tip,.016*size,0xffeffaff,amp);
            if(i%4==0)sigil(tip,(.037+.033*lock)*size,twist,false,false,amp);
            if(i%3==1)puff(tip,.36*size*(1-.69*q),seed+.84*k,.20*amp,0xffc9e2ff);
        }
        double beat=CrimsonMotion.chargeBeat(u);
        // Stagger short, independent flashes in palm space. Each one holds its
        // location until it has gone dark, even at a different render FPS.
        double clock=t+min(t,f.data())*power*.32;
        for(int i=0;i<(lite?16:43);i++){
            double phase=clock/(2.65+.54*(i%6))+i*.618034;
            double cycle=floor(phase),k=phase-cycle;
            double seed=sin(i*73.73+cycle*139.17+f.source())*43758.5453;
            double h=seed-floor(seed);
            double blink=ease(0,.071,k)*(1-ease(.12,.30+.31*h,k));
            if(blink<.025)continue;
            double a=2*PI*h+i*2.4;
            double reach=size*(.33+.96*abs(sin(seed)))*(1-.16*k);
            Vec3 point=palm.add(plane.scale(cos(a)*reach))
                    .add(normal.scale(sin(a)*reach*.83)).add(dir.scale(size*.31*cos(seed*3)));
            double r=size*(.065+.155*pow(abs(cos(seed*2)),5))*(.8+.33*power+.33*beat)*sqrt(blink);
            double intensity=gain*blink*(.91+.09*power);
            int hue=chargeHue(a);
            chargeLight(point,(2.90+.48*beat)*r,a,(.85+.14*beat)*intensity,hue);
            if(!lite)chargeLight(point,.78*r,a,intensity,0xfffaffff);
            if(h>.21)sigil(point,r*1.12,twist+.6*sin(seed),false,h>.92,intensity);
            else chargeLight(point,r,a,intensity,0xffffffff);
        }
        // Overlap drifting pools of colour, without a fixed star or crossing beams.
        double bright=gain*(.56+.19*lock+.09*breath+.16*beat);
        for(int i=0;i<(lite?3:6);i++){
            double a=i*2.4+.49*sin(t*.73+i);
            double spread=size*(.12+.13*sin(t*.63+3*i)+.07*beat);
            Vec3 wisp=palm.add(plane.scale(spread*cos(a))).add(normal.scale(spread*sin(a)));
            double flicker=.5+.5*sin(1.32*t+4*i+sin(.71*t+i));
            chargeLight(wisp,size*(.23+.29*flicker+.25*beat+.13*focus),a,
                    bright*(.19+.43*flicker),chargeHue(i*1.57));
        }
        chargeLight(palm,size*(.19+.16*lock+.22*beat),t*.62,bright,0xfff8fcff);
        finish();
    }

    private void edgeStrip(Vec3 a,Vec3 b,Vec3 u,Vec3 v,int inner,int outer){
        vertex(a,inner);vertex(b,inner);vertex(b.add(v),outer);vertex(a.add(u),outer);
    }
    // A constant-width incision, with only the final four percent bevelled at each end.
    private void talon(Vec3 p,Vec3 axis,double half,double w,double gain,double heat,boolean red){
        talon(p,axis,half,w,gain,heat,red,.92);
    }
    private void talon(Vec3 p,Vec3 axis,double half,double w,double gain,double heat,boolean red,double shoulder){
        if(gain<.012||half<.02)return;
        Vec3 normal=axis.cross(p).normalize();
        int ink=tint(0x050209,gain),white=tint(0xfff9ee,gain);
        int color=red?0xff1128:0xffefe3;
        int rim=tint(color,gain),glow=tint(color,gain*(.29+.29*heat)),clear=tint(color,0);
        Vec3 prev=p.subtract(axis.scale(half)),last=Vec3.ZERO;
        for(int i=0;i<3;i++){
            Vec3 at=p.add(axis.scale(half*(i==0?-shoulder:i==1?shoulder:1)));
            Vec3 cross=i==2?Vec3.ZERO:normal.scale(w);
            for(int sign=-1;sign<=1;sign+=2){
                Vec3 a=last.scale(sign),b=cross.scale(sign);
                edgeStrip(prev,at,a.scale(3.6),b.scale(3.6),glow,clear);
                edgeStrip(prev,at,a.scale(1.66),b.scale(1.66),rim,rim);
                edgeStrip(prev,at,a.scale(1.31),b.scale(1.31),white,white);
                edgeStrip(prev,at,a.scale(.87),b.scale(.87),ink,ink);
            }
            last=cross;prev=at;
        }
        if(heat>.03)ribbon(p.subtract(axis.scale(half)),p.add(axis.scale(half)),normal.scale(7*w),
                tint(color,gain*heat*.19),clear);
        Vec3 seam=axis.scale(.93*half);
        if(heat>.01)stroke(p.subtract(seam),p.add(seam),w*.097,red?0xffff3441:0xfffff7ee,heat*gain);
    }
    void cleaveShot(RenderLevelStageEvent e,Fx f,double t){
        matrices(e);
        Vec3 start=f.pos().subtract(eye),dir=f.look();
        if(start.lengthSqr()>112*112)return;
        double flight=t-CrimsonNet.CLEAVE_LAUNCH;
        double k=clamp(flight/max(1,f.data()),0.,1.);
        double release=flash(flight+.41,4.4);
        double arrival=flight-f.data();
        double impact=flash(arrival+.37,4.2);
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        Vec3 side=CrimsonNet.axis(dir,0),up=side.cross(dir);
        double from=min(.86,f.width());
        double depth=from+(f.width()-from)*k*(.64+.36*k);
        Vec3 p=start.add(dir.scale(depth)).add(up.scale(.52*(1-k)));
        begin();
        // The launch blows dust out from the feet. A second, lower gust follows the landing.
        for(int i=0;i<(lite?7:19);i++){
            double b=(t-(i%3==0?10.6:1.25)-.76*abs(sin(i*4.12)))/9.;
            if(b<=0||b>=1)continue;
            double a=i*2.4,dist=.36+(1.9+.54*sin(i))*b*(2-b);
            Vec3 at=start.add(dist*cos(a),-1.36+.61*b*b,dist*sin(a));
            puff(at,.44+.68*b,i+t*.22,flash(b,1)*.47);
            if(i%2==0)fragment(at.add(0,b*(1-b)*3.1,0),.07*(1-b),i+b*4,false);
        }
        double flip=ease(.32,6.5,t);
        for(int i=0;i<(lite?1:3);i++){
            double life=(t-.4*i)/8.8;
            if(life<=0||life>=1)continue;
            wind(start.add(0,.31,0),side,up,1.13+i*.21+.54*flip,
                 -1.84+flip*3.77+i*2.04,1.65+.45*i,.38,flash(life,1)*.93);
        }
        // The blades snap open in succession. They share the projectile's fixed aiming plane.
        for(int i=0;i<2;i++){
            int sign=i==0?1:-1;
            double form=ease(1.65+i*1.32,4.03+i*1.14,t);
            double fade=1-ease(.14,3.15,arrival);
            double energy=form*fade;
            if(energy<.01)continue;
            double tilt=sign*(53-15*k+7*impact);
            Vec3 axis=CrimsonNet.axis(dir,tilt),cross=axis.cross(dir);
            Vec3 mid=p.add(cross.scale(sign*(1-form)*1.85));
            double span=(.42+2.73*form+1.04*k+1.32*release+1.52*impact)*(1-.12*i);
            double width=(.031+.033*form+.013*release+.019*impact)*min(1,.54*mid.length());
            // Two broken, trailing razor edges show speed without dragging a solid X behind it.
            for(int j=0;j<(lite?1:2);j++){
                int h=(j%2==0?1:-1);
                Vec3 shift=cross.scale(h*(.12+.12*j+.23*release));
                Vec3 point=mid.add(shift).add(axis.scale(span*(j==0?.16:-.19)));
                double length=span*(.94-.15*j);
                Vec3 reach=axis.scale(length);
                needle(point.subtract(reach),point.add(reach),width*(j==0?.21:.11),
                        j==1?0xff0a0006:0xffffede4,energy*(.55+.35*release));
            }
            if(k>0&&k<1){
                for(int h=-1;h<=1;h+=2){
                    Vec3 head=mid.add(axis.scale(h*span*.72));
                    Vec3 tail=head.subtract(dir.scale(min(depth-from,3.37))).add(cross.scale(h*.19));
                    needle(tail,head,.052,0xffff142e,energy*.91);
                    needle(tail,head,.021,0xffffffff,energy);
                }
            }
            // A pair of glints runs down each straight blade before launch.
            double travel=ease(1.92+i,6.65+i,t);
            if(travel>0&&travel<1)for(int edge=-1;edge<=1;edge+=2){
                double glint=sin(PI*travel)*energy;
                Vec3 tip=mid.add(axis.scale(edge*span*(.12+.82*travel)));
                star(tip,.19*glint,tilt*PI/180,1.38,glint);
                needle(tip.subtract(axis.scale(edge*span*.34)),tip,width*.53,0xfff9fcff,glint);
            }
            talon(mid,axis,span,width,energy,.33+.67*max(release,impact),i==1);
            if(!lite){
                Vec3 tip=mid.add(axis.scale(span*.76*sign));
                sigil(tip,.11+.16*release,.18*sign,i==1,false,energy);
            }
        }
        // Narrow release flash, widening pressure rings and streaks peel away from the shot.
        if(release>.01||impact>.01){
            double blast=max(release,impact);
            Vec3 seam=side.scale((impact>release?5.9:3.7)*blast);
            needle(p.subtract(seam),p.add(seam),.16,0xffe00021,blast);
            needle(p.subtract(seam),p.add(seam),.048,0xfffff4ec,blast);
            sigil(p,.44*blast,.05,true,false,blast);
        }
        for(int i=0;i<(lite?2:5);i++){
            double life=(flight-i*.58)/6.7;
            if(life<=0||life>=1)continue;
            Vec3 center=start.add(dir.scale(min(f.width(),.7+life*life*6.4)));
            wind(center,side,up,.39+3.07*life*(2-life),i*2.41+.27*life,
                    1.04+.13*i,.16+.56*(1-life),flash(life,1));
        }
        for(int i=0;i<(lite?10:31);i++){
            double life=(flight-.43*(i%5))/6;
            if(life<=0||life>=1)continue;
            double a=2.4*i;
            Vec3 radial=side.scale(cos(a)).add(up.scale(sin(a)));
            Vec3 point=start.add(radial.scale(.52+life*(1.39+.74*cos(i*3.47))))
                    .add(dir.scale(.85+life*(3.7+2.3*sin(i*1.15))));
            Vec3 velocity=radial.scale(.68).add(dir.scale(1.2));
            spark(point.subtract(velocity.scale(1-life)),point,.033,i%4==0?0xffff152e:0xfffff5ec,flash(life,1));
        }
        finish();
    }
    // A hairline image left on the near side of the path, separate from the travelling edge.
    void rendWake(RenderLevelStageEvent e,Fx f,double t,double range){
        if(t<1.5||t>12||range<1.7)return;
        matrices(e);
        boolean end=f.data()%10==4;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        double k=(t-1.5)/(end?10.5:8.5);
        if(k>=1||f.pos().distanceToSqr(eye)>112*112)return;
        Vec3 d=f.look(),axis=CrimsonNet.axis(d,f.angle()),v=axis.cross(d);
        Vec3 p=f.pos().subtract(eye).add(d.scale(min(range-.22,6.12+k*2.64)));
        double length=f.width()*(.49+.07*k)*(1+.42*(1-ease(5.5,14,range)));
        double strength=flash(k,1);
        begin();
        for(int i=-1;i<=1;i+=2){
            Vec3 at=p.add(v.scale(i*(.046+.27*k)));
            // Two sparks chase opposite ends of the wake. Keep the middle clear.
            double run=k*(2-k);
            Vec3 tip=at.add(axis.scale(i*length*(.11+.82*run)));
            double hot=flash(k,.72);
            if(hot>.01){
                star(tip,(end?.36:.18)*hot,toRadians(f.angle()),1.68,hot);
                needle(tip.subtract(axis.scale(i*length*.48)),tip,.041*hot,0xffffffff,hot);
                if(!lite)for(int j=0;j<4;j++){
                    double seed=j*2.4+f.angle();
                    Vec3 delta=axis.scale(i*.38*cos(seed)).add(v.scale(i*(.17+.46*sin(seed))));
                    Vec3 chip=tip.add(delta.scale(run)).add(0,-.63*k*k,0);
                    spark(chip.subtract(axis.scale(i*.36*(1-k))),chip,.017*(1-k),j==0?0xfffe1434:0xfff4fbff,hot);
                }
            }
            Vec3 extent=axis.scale(length*(i==1?1:.77));
            needle(at.subtract(extent),at.add(extent),.049*strength,0xff08010a,.76*strength);
            needle(at.subtract(extent),at.add(extent),.026*strength,
                    i==1||f.data()%10==1?0xfffcfafd:0xffff0e29,.93*strength);
        }
        finish();
    }
    // White bevels around a dark slit. Each straight edge has a travelling tip and a tapered heel.
    private void needle(Vec3 a,Vec3 b,double width,int color,double alpha){
        if(alpha<=.012||width<.0002)return;
        Vec3 normal=b.subtract(a).cross(a).normalize().scale(width);
        Vec3 shoulder=a.lerp(b,.61);
        int c=tint(color,alpha);
        vertex(a,c);vertex(shoulder.add(normal),c);vertex(b,c);vertex(shoulder.subtract(normal),c);
    }
    private void fracture(Vec3 p,Vec3 d,double span,double w,double age,double energy,boolean hero){
        if(age<=0||age>=1)return;
        double cut=1-pow(1-min(1,age*3.8),3);
        double erase=ease(.35,1,age),k=energy*(1-ease(.32,1,age));
        Vec3 a=p.add(d.scale(span*(2*erase-1))),b=p.add(d.scale(span*(2*cut-1)));
        w*=.45+.55*flash(age,.88);
        needle(a,b,w*3.9,0xffc5deff,.14*k);
        needle(a,b,w*1.28,0xfff5ffff,k);
        if(!hero)needle(a,b,w*.64,0xff0b0c17,k*.98);
        else needle(a,b,w*.76,0xffffffff,k);
        if(age<.42){
            Vec3 n=d.cross(p).normalize().scale(w*(hero?6:3.4));
            needle(b.subtract(n),b.add(n),w*.47,0xffffffff,k);
        }
    }
    private void wind(Vec3 p,Vec3 u,Vec3 v,double r,double from,double length,double width,double alpha){
        if(alpha<.015)return;
        Vec3 old=null,edge=null;
        int count=GodWandConfig.CLIENT.liteVfx?10:19;
        for(int j=0;j<=count;j++){
            double q=(double)j/count,a=from+length*q;
            double taper=sin(PI*q);
            Vec3 radial=u.scale(cos(a)).add(v.scale(sin(a)));
            Vec3 next=p.add(radial.scale(r*(.91+.11*q+.021*sin(10*a))));
            Vec3 rim=next.add(radial.scale(width*taper*(.73+.27*sin(13*a))));
            if(j>0){
                int c=tint(0xfff2fcff,alpha*taper);
                vertex(old,c);vertex(next,c);vertex(rim,0x00dbedff);vertex(edge,0x00dbedff);
                if(j>count/2)stroke(old,next,width*.067*taper,0xffeffaff,alpha*.81);
            }
            old=next;edge=rim;
        }
    }
    // Soft, uneven billows use continuous radial opacity. The outer contour never has a hard edge.
    private void puff(Vec3 p,double r,double phase,double gain){puff(p,r,phase,gain,0xffd8d7de);}
    private static int chargeHue(double a){
        return cos(a)>.45?0xff70eaff:cos(a)<-.45?0xffff819c:sin(a)>0?0xffbd9aff:0xffffd9a5;
    }
    private void chargeLight(Vec3 p,double r,double phase,double gain,int color){
        if(p.lengthSqr()<.09)return;
        softLight(p,min(r,p.length()*.64),phase,gain,color);
    }
    private void puff(Vec3 p,double r,double phase,double gain,int color){
        if(p.lengthSqr()>=.6)softLight(p,r,phase,gain,color);
    }
    private void softLight(Vec3 p,double r,double phase,double gain,int color){
        if(gain<.015||r<.01)return;
        Vec3 n=p.normalize(),u=CrimsonNet.axis(n,0),v=u.cross(n);
        Vec3 prev=null;
        int count=GodWandConfig.CLIENT.liteVfx?8:13;
        int core=tint(color,gain),clear=tint(color,0);
        for(int i=0;i<=count;i++){
            double a=2*PI*i/count;
            double scale=r*(.84+.13*sin(3*a+phase)+.09*sin(5*a-phase*.65));
            Vec3 next=p.add(u.scale(cos(a)*scale)).add(v.scale(sin(a)*scale*.88));
            if(prev!=null){
                vertex(p,core);vertex(prev,clear);vertex(next,clear);vertex(p,core);
            }
            prev=next;
        }
    }
    // A constant-width run between two short points keeps the thin bevel intact
    // after knockback. Fade the tips instead of rasterising subpixel triangles
    // along most of the edge.
    private void bevel(Vec3 a,Vec3 b,Vec3 n,double lo,double hi,int color,double alpha){
        if(alpha<=.012)return;
        Vec3 root=a.lerp(b,.16),end=a.lerp(b,.89);
        Vec3 low=n.scale(lo),high=n.scale(hi);
        Vec3 r0=root.add(low),r1=root.add(high),e0=end.add(low),e1=end.add(high);
        int solid=tint(color,alpha),tip=tint(color,.24*alpha);
        vertex(a,tip);vertex(a,tip);vertex(r1,solid);vertex(r0,solid);
        vertex(r0,solid);vertex(r1,solid);vertex(e1,solid);vertex(e0,solid);
        vertex(e0,solid);vertex(e1,solid);vertex(b,tip);vertex(b,tip);
    }
    // One server-confirmed hit. Sub-cuts follow the moving body, then leave a wake at contact.
    void barrage(RenderLevelStageEvent e,Fx f,double t,float partial){
        matrices(e);
        var target=mc.level.getEntity(f.data());
        boolean pursuit=f.kind()==CrimsonNet.Kind.PURSUIT;
        if(pursuit&&(target==null||!target.isAlive()))return;
        Vec3 body=f.pos().subtract(eye);
        if(target!=null){
            if(target==mc.player&&mc.options.getCameraType().isFirstPerson())return;
            body=target.getPosition(partial).add(0,target.getBbHeight()*.5,0).subtract(eye);
        }
        if(body.lengthSqr()<.7)return;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        Vec3 dir=body.normalize(),right=CrimsonNet.axis(dir,0),up=right.cross(dir);
        double size=min(f.width(),body.length()*.42);
        double depth=target==null?.31*size:min(size*.47,target.getBbWidth()*.56);
        Vec3 focus=body.subtract(dir.scale(depth+.09));
        begin();
        if(pursuit){
            // Dismantle contrast: a black spine and a single white cutting edge.
            double pixel=2*focus.length()/max(1,abs(proj.m11())*mc.getMainRenderTarget().height);
            int count=lite?16:24;
            for(int j=0;j<count;j++){
                double seed=f.angle()+j*2.4,age=t-j*9.5/count;
                if(age<0||age>2.47)continue;
                double fade=1-ease(.53,2.47,age),flash=1-ease(.13,1.38,age);
                Vec3 axis=CrimsonNet.axis(dir,f.angle()+j*113+18*sin(seed));
                Vec3 n=axis.cross(dir);
                Vec3 point=focus.add(up.scale(size*.31*sin(seed))).add(right.scale(size*.14*cos(4*seed)));
                double span=size*(1.08+.69*abs(cos(seed)));
                Vec3 a=point.subtract(axis.scale(span)),b=point.add(axis.scale(span*(.82+.22*sin(seed))));
                double w=max(size*(.010+.006*abs(sin(2*seed))),pixel*1.21);
                Vec3 normal=n.scale(w);
                bevel(a,b,normal,-1.16,1.43,0xffdef0ff,.27*fade);
                bevel(a,b,normal,-.93,.49,0xff010105,fade);
                bevel(a,b,normal,.49,1.42,0xfff4fbff,fade*(.79+.21*flash));
                needle(a,b,w*.66,0xffffffff,.66*flash);
                if(j%3==0){
                    int side=j%2==0?1:-1;
                    Vec3 tip=point.add(axis.scale(side*span*.48));
                    star(tip,size*.16*flash,seed,1.72,flash);
                    for(int i=0;i<(lite?2:5);i++){
                        Vec3 impulse=axis.scale(side*(.15+.084*i)).add(n.scale(.29*sin(i*2.4+seed)));
                        Vec3 ash=tip.add(impulse.scale(size*age)).add(0,-.04*age*age,0);
                        spark(ash.subtract(impulse.scale(.34*size)),ash,w*.69,i%2==0?0xff050408:0xfff5fbff,fade);
                    }
                }
            }
            finish();return;
        }
        for(int j=0;j<6;j++){
            double seed=f.angle()*1.17+j*2.4;
            double age=t-(j==0?0:j*1.63+.42*sin(seed));
            if(age<0||age>4.9)continue;
            double k=age/4.9,pulse=1-ease(.16,2.63,age);
            Vec3 axis=CrimsonNet.axis(dir,f.angle()+j*107+sin(seed)*21);
            Vec3 side=axis.cross(dir);
            Vec3 point=focus.add(up.scale(size*.26*sin(seed))).add(right.scale(size*.15*cos(seed*3)));
            boolean strong=j==0||j==3;
            double half=size*(strong?1.19:.59+.27*abs(cos(seed)));
            if(pulse>.01){
                talon(point,axis,half,size*(strong?.031:.019)*(.38+.62*pulse),pulse,pulse,j%3!=1);
                if(strong)star(point,size*.21*pulse,seed,1.75,pulse);
            }
            // Short ragged jets and drifting ash, rather than a stationary grid.
            double travel=k*(2-k);
            for(int i=0;i<(lite?3:8);i++){
                double a=seed+i*2.4;
                Vec3 impulse=axis.scale(sin(a)*half).add(side.scale(cos(a)*size*.43));
                Vec3 tip=point.add(impulse.scale(travel)).add(0,-.23*k*k,0);
                spark(tip.subtract(impulse.scale(.34*(1-k))),tip,.018*size*(1-k),
                       i%3==0?0xfffff5ec:i%2==0?0xffff0924:0xff030108,1-k);
                if(i==0)puff(tip,size*(.21+.33*k),a+k,.61*(1-k),0xff17070d);
            }
        }
        finish();
    }
    void contact(RenderLevelStageEvent e,CrimsonClient.Cue cue,double t,boolean heavy){
        if(t<0||t>24)return;
        matrices(e);
        Fx f=cue.f;
        Vec3 p=f.pos().subtract(eye),d=f.look();
        if(p.lengthSqr()>96*96||p.lengthSqr()<.36)return;
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        double size=min(1.64,max(.76,f.width()*.9));
        double scale=size*min(1,p.length()*.242);
        double near=heavy?0:1-ease(5.5,14,p.length());
        Vec3 right=CrimsonNet.axis(d,0),up=right.cross(d);
        Vec3 center=p.subtract(d.scale(min(.42*size,p.length()*.20)));
        begin();
        if(t<10){
            double beat=flash(t+.24,heavy?5:3.7);
            var main=CrimsonNet.axis(d,f.angle());
            fracture(center,main,scale*(heavy?3.6:3.15+1.63*near),.093*scale*(1-.53*near),(t+.19)/6.1,1,true);
            Random random=new Random(7103L*f.data()+Float.floatToIntBits(f.angle()));
            int count=lite?(heavy?11:7):(heavy?25:16);
            for(int i=0;i<count;i++){
                double a=f.angle()+(i%2==0?1:-1)*(18+random.nextDouble()*126);
                Vec3 axis=CrimsonNet.axis(d,a),across=axis.cross(d);
                double delay=i<3?0:i%3*.91+random.nextDouble()*1.13;
                double life=(t+.08-delay)/(3.4+random.nextDouble()*3.1);
                double span=scale*(.72+random.nextDouble()*2.13)*(1+.37*near);
                double width=scale*(.012+random.nextDouble()*.031)*(1-.46*near);
                Vec3 origin=center.add(across.scale((random.nextDouble()-.5)*scale*1.42))
                    .add(d.scale((random.nextDouble()-.67)*scale*1.11));
                fracture(origin,axis,span,width,life,.95,i%6==0);
            }
            // A handful of sparks leave the plane with drag and a gravity arc.
            for(int j=0;j<(lite?9:27);j++){
                double a=j*2.39996+f.angle()*.053;
                double life=(t-.28*(j%6))/(6+j%4);
                if(life<=0||life>=1)continue;
                Vec3 axis=right.scale(cos(a)).add(up.scale(sin(a)*.81));
                Vec3 velocity=axis.scale(scale*(1.8+1.1*sin(j*3.1))).subtract(d.scale(.71+.65*sin(a*3)));
                Vec3 point=center.add(velocity.scale(life*(2-life))).add(0,-life*life*.96,0);
                Vec3 tail=point.subtract(velocity.scale(.14*(1-life))).add(0,life*.14,0);
                spark(tail,point,.021*scale,j%5==1?0xfff11325:0xfff5feff,1-life);
            }
            if(beat>.01){
                Vec3 flashPos=center.subtract(d.scale(.23*scale));
                needle(flashPos.add(up.scale(.68*scale)),flashPos.subtract(up.scale(.68*scale)),.083*scale,0xffffffff,beat);
                needle(flashPos.add(right.scale(.94*scale)),flashPos.subtract(right.scale(.94*scale)),.095*scale,0xffffffff,beat);
            }
            // Two open arcs peel off in opposite directions. Only the pressure wave bends.
            for(int j=0;j<(lite?2:4);j++){
                double k=(t-.61*j)/7.9;
                if(k<=0||k>=1)continue;
                Vec3 loc=center.subtract(d.scale(k*min(2.6,p.length()*.6)));
                double r=scale*(.23+1.91*(1-pow(1-k,2.7)))*(1+.091*j);
                wind(loc,right,up,r,j*2.75+.59*k,1.52+.48*j,.23*scale*(1-k),.84*flash(k,1));
            }
        }
        if(cue.floor!=null){
            Vec3 foot=cue.floor.subtract(eye);
            Vec3 lateral=CrimsonNet.axis(d,0),along=lateral.cross(new Vec3(0,1,0)).reverse();
            Random r=new Random(f.data()*583L+61);
            for(int j=0;j<(lite?12:31);j++){
                double k=t-(j%6)*.58;
                double a=j*2.4,s=.14+.37*r.nextDouble(),v=.14+.29*r.nextDouble();
                Vec3 drift=lateral.scale(cos(a)).add(along.scale(.34+sin(a)*.78));
                double chip=.035+.069*r.nextDouble();
                if(k<=0)continue;
                double dist=s*k/(1+.057*k);
                Vec3 moving=foot.add(drift.scale(dist)).add(0,.09,0);
                if(j%3!=0){
                    double age=k/(15+j%6);
                    puff(moving.add(0,.09+age*(1.49+.31*sin(a))+.13*sin(k*.49+a),0),
                        (.28+1.12*ease(0,1,age))*(.86+chip*3),a+k*.15,.51*flash(age,1));
                }
                double y=k*(v-.031*k);
                if(y>=0)fragment(moving.add(0,y,0),chip*(1-ease(.68,1,k*.031/v)),a+k*.43,false);
            }
        }
        finish();
    }
    void burst(RenderLevelStageEvent e,Vec3 center,Vec3 facing,float angle,double t,double scale,boolean grid){
        matrices(e);begin();
        var pos=center.subtract(eye);
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        int n=grid?(lite?12:32):(lite?17:44);
        Random rng=new Random(5714);
        for(int i=0;i<n;i++){
            double life=(t-rng.nextDouble()*3)/(grid?8:12);
            Vec3 dir=CrimsonNet.axis(facing,angle+360*rng.nextDouble());
            double d=(.55+rng.nextDouble()*1.5)*scale;
            double z=rng.nextDouble()*.96;
            if(life<0||life>=1)continue;
            double k=1-pow(1-life,3);
            var p=pos.add(dir.scale(k*d)).add(facing.scale(-k*z*scale*.44));
            var tail=p.subtract(dir.scale(d*(1-k)*.78));
            spark(tail,p,.038*scale,0xff0b030a,1-life);
            spark(tail,p,.018*scale,i%3==0?0xfffff4d7:0xffff0022,1-life);
        }
        double contact=flash(t,grid?6:8);
        star(pos,scale*.61*contact,.12,1.76,contact);
        if(grid){
            for(int i=0;i<3;i++){
                var dir=CrimsonNet.axis(facing,angle+i*67);
                incision(pos,dir,scale*1.52,.056*scale,(t-i*1.35)/6.3,1,i==0?Ink.PAPER:i==1?Ink.SOOT:Ink.VERMILION);
            }
        }else if(t<12){
            for(int i=0;i<4;i++){
                var dir=CrimsonNet.axis(facing,angle+(i%2==0?-1:1)*(3+i*2));
                incision(pos.add(0,.35*i-.57,0),dir,scale*(3+i*.7),.09,(t-i*.67)/8,.78,INKS[i*3+1]);
            }
        }
        finish();
    }

}
