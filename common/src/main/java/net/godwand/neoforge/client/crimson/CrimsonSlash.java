package net.godwand.neoforge.client.crimson;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.godwand.config.GodWandConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.*;
import java.io.IOException;
import java.util.Random;
import static java.lang.Math.*;

final class CrimsonSlash {
    enum Shot { MESH, MATERIAL, LIGHT, FULL, CLEAVE, WORLD, IMPACT, FALLBACK }
    record Path(Vec3 start,Vec3 direction,float angle,float span,double range,boolean post,boolean hit) {}
    private Path path;
    enum Finish { RED, WHITE, BLACK, MONO }
    private Finish finish;
    private ShaderInstance edge,scene;
    private VertexBuffer fallback;
    private TextureTarget copy;
    private boolean broken;
    private BufferBuilder b;
    private boolean plain;
    private Vec3 origin,axis,normal,eye;
    private boolean stationary,wide,splitScreen;
    private Vec3 forward;
    private double width,age,alpha,thick,progress;
    private Matrix4f clip,view,projection;
    int quads;
    static double sat(double v){return max(0,min(1,v));}
    static double ease(double a,double z,double x){double k=sat((x-a)/(z-a));return k*k*(3-2*k);}
    private static int rgba(int rgb,double a){return ((int)round(sat(a)*255)<<24)|rgb;}
    void load(){
        if(edge!=null||broken)return;
        var rm=Minecraft.getInstance().getResourceManager();
        try {
            edge=new ShaderInstance(rm,"godwand_crimson_edge",DefaultVertexFormat.POSITION_TEX_COLOR);
            scene=new ShaderInstance(rm,"godwand_crimson_scene",DefaultVertexFormat.POSITION_TEX_COLOR);
            net.godwand.GodWandMod.LOGGER.debug("Crimson slash shaders linked");
        } catch(IOException|RuntimeException ex){
            broken=true;
            net.godwand.GodWandMod.LOGGER.warn("Using fallback slash mesh",ex);
            close();
        }
    }
    void close(){
        if(fallback!=null){fallback.close();fallback=null;}
        if(edge!=null)edge.close();
        if(scene!=null)scene.close();
        if(copy!=null)copy.destroyBuffers();
        edge=scene=null;copy=null;
    }
    private void begin(){
        b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,plain?DefaultVertexFormat.POSITION_COLOR:DefaultVertexFormat.POSITION_TEX_COLOR);
    }
    private void draw(){
        var data=b.build();
        if(data==null)return;
        if(plain){
            if(fallback==null)fallback=new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            try{
                fallback.bind();
                fallback.upload(data);
                fallback.drawWithShader(view,projection,GameRenderer.getPositionColorShader());
            } finally{VertexBuffer.unbind();BufferUploader.invalidate();}
        } else BufferUploader.drawWithShader(data);
    }
    private void vertex(Vec3 p,double u,double v,int color){
        b.addVertex((float)p.x,(float)p.y,(float)p.z);
        if(!plain)b.setUv((float)u,(float)v);
        b.setColor(color);
    }
    private void patch(Vec3 a,Vec3 c,Vec3 d,Vec3 e,int pass,int color,double u,double v){
        vertex(a,u,pass+.001,color);vertex(c,v,pass+.001,color);
        vertex(d,v,pass+.999,color);vertex(e,u,pass+.999,color);
        quads++;
    }
    private Vec3 lineAt(double t){
        double x=2*t-1;
        return origin.add(axis.scale(width*x));
    }
    private double profile(double t){
        return pow(max(0,4*t*(1-t)),.83)*(.83+.17*t);
    }
    private Vec3 side(double t){return normal;}
    private void blade(boolean glow,boolean material){
        // The cross section is a diamond. Its ridge and back are visible when turning past an edge.
        int count=84;
        for(int i=0;i<count;i++){
            double u=i*progress/count,v=(i+1)*progress/count;
            Vec3 a=lineAt(u),c=lineAt(v);
            double r=profile(u)*thick,s=profile(v)*thick;
            double cap=.095*(1-ease(.87,1,progress));
            if(cap>1e-6){
                r*=sqrt(sat((progress-u)/cap));
                s*=sqrt(sat((progress-v)/cap));
            }
            Vec3 h=side(u).scale(r),k=side(v).scale(s);
            if(glow){
                double spark=alpha*(1-ease(.18,.47,age));
                if(spark>.01){
                    Vec3 lo=h.scale(.89),hi=k.scale(.89);
                    patch(a.subtract(lo),c.subtract(hi),c.subtract(hi.scale(.88)),a.subtract(lo.scale(.88)),3,rgba(0xffe7ca,spark),u,v);
                    patch(a.add(lo),c.add(hi),c.add(hi.scale(.91)),a.add(lo.scale(.91)),3,rgba(0xffdbbd,spark),u,v);
                }
                patch(a.subtract(h.scale(3.8)),c.subtract(k.scale(3.8)),c.add(k.scale(3.8)),a.add(h.scale(3.8)),1,rgba(0xff0417,.16*alpha),u,v);
                patch(a.add(h.scale(.22)),c.add(k.scale(.22)),c.add(k.scale(.80)),a.add(h.scale(.80)),1,rgba(0xff5042,.34*alpha),u,v);
            }else{
                for(int sign:new int[]{1,-1}){
                    Vec3 ar=a.add(forward.scale(r*sign*.65)),cr=c.add(forward.scale(s*sign*.65));
                    // Pass zero encodes the blade material in the vertex color, without changing render state.
                    int col=rgba(switch(finish){
                        case WHITE -> 0xffffff;
                        case BLACK -> 0x000000;
                        case MONO -> material?0xff0000:0x000000;
                        default -> material?0x00ff00:0x0c020d;
                    },alpha);
                    vertex(a.subtract(h),u,.001,col);vertex(c.subtract(k),v,.001,col);
                    vertex(cr,v,.5,col);vertex(ar,u,.5,col);
                    vertex(ar,u,.5,col);vertex(cr,v,.5,col);
                    vertex(c.add(k),v,.999,col);vertex(a.add(h),u,.999,col);
                    quads+=2;
                }
                if(!material){
                    patch(a.add(h.scale(.75)),c.add(k.scale(.75)),c.add(k.scale(1.13)),a.add(h.scale(1.13)),3,rgba(finish==Finish.MONO?0xffffff:finish==Finish.WHITE?0x160209:0xd30025,alpha),u,v);
                    patch(a.add(h.scale(.44)).add(forward.scale(-r*.55)),c.add(k.scale(.44)).add(forward.scale(-s*.55)),
                            c.add(k.scale(.60)).add(forward.scale(-s*.55)),a.add(h.scale(.60)).add(forward.scale(-r*.55)),3,rgba(0xffefdf,alpha),u,v);
                }
            }
        }
    }
    private void filament(Random rng,int n){
        for(int j=0;j<n;j++){
            double spread=(j%2==0?-1:1)*(.22+rng.nextDouble()*.56);
            double drift=rng.nextDouble()*1.45, phase=rng.nextDouble()*6;
            double start=max(0,rng.nextDouble()*.94-.28+age*.17);
            double radius=.008+rng.nextDouble()*.032;
            double end=min(progress,start+.11+rng.nextDouble()*.32);
            if(end<=start)continue;
            Vec3 last=null,offset=null;
            for(int i=0;i<=22;i++){
                double rel=i/22.,u=start+(end-start)*rel;
                double pulse=sin(rel*PI);
                Vec3 p=lineAt(u).add(side(u).scale(spread*(.46+.04*sin(phase-age*5)+age*.51)))
                    .add(forward.scale(-drift*(.12+age*.88)*(1.32-rel)));
                Vec3 off=side(u).scale(radius*pulse);
                if(i>0)patch(last.subtract(offset),p.subtract(off),p.add(off),last.add(offset),2,
                    rgba(j%7==0?0xffae85:0xff0022,alpha*.93),(i-1)/22.,rel);
                last=p;offset=off;
            }
        }
    }
    private Vec3 launched(double t,double birth){
        if(stationary)return lineAt(t);
        double k=ease(.0,.34,birth),x=2*t-1;
        return path.start.subtract(eye).add(forward.scale(flight(birth))).add(axis.scale(radius(k)*x));
    }
    private double nearRend(double depth){
        return 1-ease(5.5,14,depth);
    }
    private double radius(double k){
        double depth=min(path.range,1.8+(path.range-1.8)*k);
        return path.span*(.31+.19*k)*(1+.47*nearRend(depth));
    }
    private double flight(double t){
        double f=sat(t/.34);
        double a=min(1.8,path.range*.4);
        return a+(path.range-a)*f*(.55+.45*f);
    }
    // Trails spawn in world space. Once detached, nothing is pulled along by the next frame's arc.
    private void contact(boolean glow,int n){
        double hit=age-.34;
        if(hit<=0||!path.hit)return;
        Vec3 focus=path.start.add(forward.scale(path.range)).subtract(eye);
        Random r=new Random(601);
        for(int i=0;i<n;i++){
            double a=r.nextDouble()*PI*2,s=3+r.nextDouble()*13;
            double t=hit-r.nextDouble()*.09;
            double size=.015+r.nextDouble()*.075;
            Vec3 vel=axis.scale(cos(a)*s).add(normal.scale(sin(a)*s*.72+1)).add(forward.scale(-1.5-r.nextDouble()*7.6));
            if(t<0)continue;
            double life=1-ease(.09,.75,t);
            if(life<=0)continue;
            Vec3 p=focus.add(vel.scale(t/(1+.95*t))).add(0,-5*t*t,0);
            if(i%3!=0){
                if(glow){
                    Vec3 off=axis.scale(-sin(a)).add(normal.scale(cos(a))).scale(.023*life);
                    Vec3 tail=p.subtract(vel.scale(.046*life));
                    Vec3 head=p.lerp(tail,.24);
                    patch(tail,head.add(off),p,head.subtract(off),3,rgba(i%4==0?0xff132a:0xffdac2,life),0,1);
                }
            }else if(!glow){
                double b=a+hit*8;
                Vec3 u=new Vec3(cos(b),sin(b),0).scale(size*life);
                Vec3 v=new Vec3(-sin(b),cos(b),0).scale(size*life);
                Vec3 f=forward.scale(size*life*.84);
                patch(p.subtract(u),p.add(v),p.add(u),p.subtract(v),3,rgba(0x1c1119,life),0,1);
                patch(p.add(v),p.add(u),p.add(u).add(f),p.add(v).add(f),3,rgba(0xff1929,life),0,1);
                patch(p.subtract(v),p.add(u),p.add(u).add(f),p.subtract(v).add(f),3,rgba(0x693139,life),0,1);
            }
        }
        double fade=ease(.04,.095,hit)*(1-ease(.26,1.22,hit));
        if(fade<=0)return;
        Vec3 a=focus.subtract(axis.scale(1.57)), b=focus.add(axis.scale(1.57));
        if(glow&&hit<.24){
            double pulse=1-ease(.045,.24,hit);
            Vec3 v=normal.scale(1.56*pulse);
            seam(focus.subtract(v),focus.add(v),axis,.073*pulse,rgba(0xffebed,pulse),true);
            seam(a,b,normal,.33*pulse,rgba(0xff4336,.8*pulse),true);
            seam(a,b,normal,.022*pulse,rgba(0xfff8f4,pulse),false);
        }
        if(!glow)seam(a,b,normal,.044*fade,rgba(0x100513,fade),false);
        else{
            seam(a,b,normal,.154*fade,rgba(0xf60314,fade*.82),true);
            seam(a,b,normal,.012*fade,rgba(hit<.15?0xfffddd:0xf9000b,fade),false);
        }
    }
    private void fractures(){
        Random r=new Random(712);
        for(int i=0;i<(GodWandConfig.CLIENT.liteVfx?32:93);i++){
            double t=.25+.5*r.nextDouble(),life=age-.25-r.nextDouble()*.32;
            int sign=i%2==0?-1:1;
            double l=.1+r.nextDouble()*.92;
            double speed=.23+4.7*r.nextDouble();
            if(life<0||life>.64)continue;
            double a=alpha*sin(PI*life/.64);
            Vec3 p=lineAt(t).add(normal.scale(sign*(thick+life*speed))).add(forward.scale(-life*.6));
            Vec3 q=p.add(axis.scale(l*a)).add(normal.scale(sign*.034));
            seam(p,q,normal,.013*a,rgba(i%6==0?0xffffff:0x9eafc9,a),false);
        }
    }
    private void fault(boolean glow){
        // Detached angular plates drift outwards at different depths, leaving a clean central fissure.
        var rng=new Random(1964);
        for(int i=0;i<(GodWandConfig.CLIENT.liteVfx?11:33);i++){
            double u=.24+.52*rng.nextDouble(),k=age-.21-rng.nextDouble()*.28;
            double speed=.6+rng.nextDouble()*5.4,length=.26+rng.nextDouble()*2.6;
            double spin=rng.nextDouble()*6.28;
            if(k<=0||k>1.08)continue;
            double power=ease(0,.08,k)*(1-ease(.42,1.08,k));
            int side=i%2==0?1:-1;
            Vec3 p=lineAt(u).add(normal.scale(side*(thick+k*speed))).add(forward.scale(sin(spin)*k*5));
            Vec3 tip=p.add(axis.scale(length)).add(normal.scale(k*cos(spin)*.84));
            Vec3 rise=normal.scale(power*side*.076*length).add(forward.scale(.24*k));
            if(glow)seam(p,tip,normal,.022*power,rgba(i%4==0?0xffffff:0x96a8bb,power),false);
            else patch(p,tip,tip.add(rise.scale(.23)),p.add(rise),3,rgba(0x09020a,power),0,1);
        }
    }
    boolean composited(){return splitScreen;}
    private void shards(int n,boolean glow){
        Random rng=new Random(5089);
        for(int i=0;i<n;i++){
            double t=rng.nextDouble(), dt=age-.18*(.5+asin(2*t-1)/PI)-rng.nextDouble()*.26;
            double speed=.75+rng.nextDouble()*2.5, spin=rng.nextDouble()*12;
            Vec3 vel=axis.scale(speed).add(normal.scale(rng.nextGaussian()*1.45)).add(forward.scale(-rng.nextDouble()*3.5));
            double scale=.017+rng.nextDouble()*.055;
            if(t>progress||dt<=0||dt>.92)continue;
            double life=ease(0,.04,dt)*(1-ease(.22,.92,dt));
            Vec3 p=launched(t,age-dt).add(vel.scale(dt)).add(0,-dt*dt*2.4,0);
            if(p.lengthSqr()<1.4*1.4)continue;
            Vec3 a=axis.scale(cos(spin+dt*7)).add(normal.scale(sin(spin+dt*7))).scale(scale*life);
            Vec3 c=side(t).scale(scale*.68*life);
            if(glow){
                Vec3 trail=p.subtract(vel.scale(.027*life));
                patch(trail,p.lerp(trail,.23).subtract(c.scale(.47)),p,p.lerp(trail,.23).add(c.scale(.47)),3,
                    rgba(i%4==0?0xffdaba:0xff1333,life),0,1);
            }else if(i%3==0){
                Vec3 d=p.add(0,0,scale);
                patch(p.subtract(a),p.add(c),p.add(a),p.subtract(c),3,rgba(0x130916,life),0,1);
                patch(p.add(c),p.add(a),d,d,3,rgba(0xb3001a,life),0,1);
            }
        }
    }
    private void seam(Vec3 a, Vec3 c,Vec3 dir,double size,int color,boolean glow){
        Vec3 s=dir.scale(size);
        patch(a.subtract(s),c.subtract(s),c.add(s),a.add(s),glow?1:3,color,0,1);
    }
    private void lattice(boolean glow){
        Vec3 mid=origin;
        double unit=width/1.5;
        for(int j=0;j<2;j++) for(int i=-2;i<=2;i++){
            double t=age-.012*(i+3)-.058*j;
            double e=ease(0,.085,t),life=1-ease(path.hit?.18:.26,path.hit?.48:.615,t);
            if(e==0||life<=0)continue;
            Vec3 x=j==0?axis:normal,n=j==0?normal:axis;
            Vec3 o=n.scale(i*.48*unit);
            double lo=-width,hi=width;
            // Wrap the lattice back at the sides of a moving target.
            boolean wrap=path.hit;
            int steps=wrap?10:1;
            double line=(wrap?.73:1)*min(1.4,max(.42,unit))*(i==0?1.38:abs(i)==1?.66:1);
            Vec3 prev=null;
            for(int k=0;k<=steps;k++){
                Vec3 local=o.add(x.scale(lo+(hi-lo)*e*k/steps));
                double across=local.dot(new Vec3(forward.z,0,-forward.x))/max(.1,width);
                Vec3 point=mid.add(local);
                if(wrap)point=point.add(forward.scale(width*.51*across*across));
                if(prev!=null){
                    if(!glow)seam(prev,point,n,.083*life*line,rgba(0x150109,life),false);
                    else{
                        seam(prev,point,n,.244*life*line,rgba(0xf60017,life*(wrap?.54:.77)),true);
                        if(k==steps&&e<1)seam(point.subtract(n.scale(.36*line)),point.add(n.scale(.36*line)),x,.045*line,rgba(0xfff4e2,life),true);
                        seam(prev,point,n,(j==0&&i==0?.063:i==1?.013:.027)*life*line,rgba(0xffdcd6,life),false);
                    }
                }
                prev=point;
            }
        }
    }

    private Vector4f project(Vec3 p){
        Vector4f a=clip.transform(new Vector4f((float)p.x,(float)p.y,(float)p.z,1));
        return a.div(max(.001f,a.w));
    }
    private void composite(RenderTarget main,Shot mode,double split){
        int w=main.width,h=main.height;
        if(copy==null)copy=new TextureTarget(w,h,true,Minecraft.ON_OSX);
        if(w!=copy.width||h!=copy.height)copy.resize(w,h,Minecraft.ON_OSX);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
        GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        main.bindWrite(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(false);
        scene.setSampler("Scene",copy.getColorTextureId());
        scene.setSampler("Depth",copy.getDepthTextureId());
        scene.safeGetUniform("Forward").set((float)forward.x,(float)forward.y,(float)forward.z);
        scene.safeGetUniform("Axis").set((float)axis.x,(float)axis.y,(float)axis.z);
        scene.safeGetUniform("Unclip").set(new Matrix4f(clip).invert());
        Vector4f mid=project(origin), tip=project(origin.add(axis.scale(width)));
        float x=(tip.x-mid.x)*w/h*.5f,y=(tip.y-mid.y)*.5f;
        float size=max(.001f,(float)hypot(x,y));
        scene.safeGetUniform("Plane").set(x/size,y/size,mid.x*.5f+.5f,mid.y*.5f+.5f);
        scene.safeGetUniform("Beat").set((float)alpha,(float)split,mode==Shot.WORLD?1f:0f,(float)age);
        scene.safeGetUniform("Emitter").set((float)origin.x,(float)origin.y,(float)origin.z,(float)width);
        scene.safeGetUniform("Params").set((float)progress,size,mode==Shot.LIGHT||mode==Shot.CLEAVE?0f:(float)alpha,mode==Shot.CLEAVE?.25f:1f);
        RenderSystem.setShader(()->scene);
        begin();
        vertex(new Vec3(-1,-1,0),0,0,-1);vertex(new Vec3(1,-1,0),1,0,-1);
        vertex(new Vec3(1,1,0),1,1,-1);vertex(new Vec3(-1,1,0),0,1,-1);
        draw();
    }
    void render(RenderLevelStageEvent e,Shot mode,double seconds,Path cut){
        render(e,mode,seconds,cut,Finish.RED);
    }
    void render(RenderLevelStageEvent e,Shot mode,double seconds,Path cut,Finish finish){
        this.finish=finish;
        quads=0;splitScreen=false;
        path=cut;
        forward=cut.direction;
        if(forward.lengthSqr()<.9)return;
        load();
        boolean lite=GodWandConfig.CLIENT.liteVfx;
        boolean big=mode==Shot.WORLD;
        boolean grid=mode==Shot.CLEAVE;
        stationary=big||grid;
        wide=cut.span>10;
        boolean angled=!cut.post||forward.dot(cut.start.subtract(e.getCamera().getPosition()))+cut.range<.4;
        double t=seconds;
        // Local visual hold at contact only. Server and game clocks continue.
        double hold=mode==Shot.IMPACT?.048:grid&&cut.hit&&cut.post?.05:0;
        double contactTime=grid?.12:.34;
        age=t-hold*ease(contactTime-.04,contactTime+.14,t);
        if(age<0||age>1.8)return;
        if(!stationary&&age>1.75)return;
        axis=net.godwand.neoforge.crimson.CrimsonNet.axis(forward,cut.angle);
        normal=axis.cross(forward);
        double k=ease(.0,.34,age);
        progress=big?1:ease(0,.112,age);
        width=stationary?cut.span*.5:radius(k);
        alpha=big?1-ease(.59,1.19,age):ease(0,.09,age)*(1-ease(.505,.68,age));
        double split=big?ease(.128,.244,age)*(1-ease(.48,.98,age)):0;
        thick=(big?.053+.056*(1-ease(0,.19,age))+.069*split:(wide?1.7:1.08)*(.175+.072*sin(k*PI)))*sqrt(alpha);
        if(!stationary)thick*=(1-.54*nearRend(flight(age)))*switch(finish){case WHITE -> 1.32;case BLACK -> 1.52;case MONO -> .72;default -> 1.;};
        eye=e.getCamera().getPosition();
        origin=cut.start.add(forward.scale(stationary?cut.range:flight(age))).subtract(eye);
        
        view=e.getModelViewMatrix();projection=e.getProjectionMatrix();
        clip=new Matrix4f(projection).mul(view);
        plain=edge==null||mode==Shot.MESH||mode==Shot.FALLBACK;
        var main=Minecraft.getInstance().getMainRenderTarget();
        var old=RenderSystem.getShader();
        if(main.width<=0||main.height<=0||GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=main.frameBufferId)return;
        int oldSrc=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),oldDst=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int oldA=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),oldB=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND), test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        try {
            RenderSystem.disableCull();
            splitScreen=!plain&&!angled&&!lite&&GodWandConfig.CLIENT.postEffects&&mode!=Shot.MATERIAL&&alpha>.001;
            if(splitScreen)composite(main,mode,split);
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            if(!plain){
                edge.safeGetUniform("Clip").set(clip);
                edge.safeGetUniform("Age").set((float)age);
                RenderSystem.setShader(()->edge);
            }
            boolean particles=!big&&mode!=Shot.MESH&&mode!=Shot.MATERIAL&&mode!=Shot.LIGHT;
            int n=lite||plain?50:156;
            begin();
            if(grid)lattice(false);else if(big)fault(false);else if(alpha>.001)blade(false,!plain);
            if(particles){shards(n,false);if(!stationary)contact(false,lite||plain?33:115);}
            draw();
            RenderSystem.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE);
            begin();
            if(grid)lattice(true);else if(big){fault(true);if(alpha>.001)fractures();}
            else if(alpha>.001){
                if(!plain&&finish!=Finish.MONO)blade(true,true);
                if(particles&&finish!=Finish.MONO) filament(new Random(274),lite||plain?4:11);
            }
            if(particles){shards(n,true);if(!stationary)contact(true,lite||plain?33:115);}
            draw();
        } finally {
            main.bindWrite(false);
            RenderSystem.setShader(()->old);
            RenderSystem.depthMask(write);
            RenderSystem.blendFuncSeparate(oldSrc,oldDst,oldA,oldB);
            if(!test)RenderSystem.disableDepthTest();
            if(!blend)RenderSystem.disableBlend();
            if(cull)RenderSystem.enableCull();
        }
    }
}
