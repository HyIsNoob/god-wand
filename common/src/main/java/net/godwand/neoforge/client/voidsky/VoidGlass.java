package net.godwand.neoforge.client.voidsky;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import static java.lang.Math.*;

/** A closed mesh until the fracture wave reaches each facet. No screen-space overlay. */
final class VoidGlass {
    static final int LIFE=43;
    private record Pane(Vec3 a,Vec3 b,Vec3 c,Vec3 center,Vec3 normal,double seed){}
    private static final List<Pane> FULL=mesh(3),LITE=mesh(2);
    private static List<Pane> mesh(int steps){
        var panes=new ArrayList<Pane>();
        for(int x:new int[]{-1,1})for(int y:new int[]{-1,1})for(int z:new int[]{-1,1})
            split(panes,new Vec3(x,0,0),new Vec3(0,y,0),new Vec3(0,0,z),steps);
        return panes;
    }
    // Shared edges must split at the same point regardless of winding.
    private static Vec3 seam(Vec3 a,Vec3 b){
        Vec3 m=a.add(b).normalize();
        return new Vec3(sin(m.z*52),sin(m.x*57),cos(m.y*49))
            .scale(.049*a.distanceTo(b)).add(m).normalize();
    }
    private static void split(List<Pane> out,Vec3 a,Vec3 b,Vec3 c,int depth){
        if(depth>0){
            var x=seam(a,b);var y=seam(b,c);var z=seam(c,a);
            split(out,a,x,z,depth-1);split(out,b,y,x,depth-1);
            split(out,c,z,y,depth-1);split(out,x,y,z,depth-1);
            return;
        }
        Vec3 mid=a.add(b).add(c).scale(1./3);
        double r=VoidDomain.RADIUS;
        out.add(new Pane(a.subtract(mid).scale(r),b.subtract(mid).scale(r),c.subtract(mid).scale(r),
            mid.scale(r),mid.normalize(),abs(sin(out.size()*137.317)*753.21)%1));
    }
    private static void point(BufferBuilder b,Vec3 p,int color){
        b.addVertex((float)p.x,(float)p.y,(float)p.z).setColor(color);
    }
    private static Vec3 spin(Vec3 p,Vec3 center,double scale,float angle){
        return p.xRot(angle).zRot(angle*.61f).scale(scale).add(center);
    }
    static void draw(RenderLevelStageEvent e,Vec3 origin,float age){
        if(age>=LIFE)return;
        var rel=origin.subtract(e.getCamera().getPosition());
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
        for(var f:GodWandConfig.CLIENT.liteVfx?LITE:FULL){
            double seed=f.seed;
            double start=onset(f);
            double u=clamp((age-start)/(LIFE-start),0.,1.);
            double crack=clamp((age-start+2)/2,0.,1.);
            double burst=1-pow(1-u,3);
            // Keep the shell watertight until impact, then dissolve small plates into light.
            double scatter=seed<.57?max(0.,1-u*(6+seed*10)):1.;
            if(scatter==0.)continue;
            double size=scatter*(1-.044*crack)*(1-.30*burst)*(1-pow(u,3));
            float rot=(float)((seed<.5?-1:1)*(4+abs(sin(seed*77))*10)*(u+.3*burst));
            var lateral=new Vec3(cos(seed*93),sin(seed*141),sin(seed*93));
            var center=rel.add(f.center).add(f.normal.scale(burst*(4+seed*10)))
                .add(lateral.scale(burst*5.6)).add(0,burst*(2+5*seed)-u*u*20,0);
            Vec3 a=spin(f.a,center,size,rot),d=spin(f.b,center,size,rot),c=spin(f.c,center,size,rot);
            // The octants have mixed winding. Orient the cross product outward
            // before selecting the visible side of each tumbling black/white shard.
            var normal=d.subtract(a).cross(c.subtract(a));
            boolean outside=normal.dot(center)*f.a.subtract(f.b).cross(f.a.subtract(f.c)).dot(f.normal)<0;
            int alpha=(int)(255*(1-pow(u,4))*(1-clamp((2.8-center.length())/2.3,0.,1.)));
            int edge=(alpha<<24)|0xecfcff;
            int face=(alpha<<24)|(outside||u==0?0x03050a:0xf3faff);
            point(b,a,face);point(b,d,face);point(b,c,face);
            if(crack>0){
                point(b,a,edge);point(b,d,edge);point(b,a.lerp(center,.053*crack),edge);
            }
        }
        submit(e,b,true);
        motes(e,rel,age);
    }
    // One depth-tested batch. Soft radial fans give each pearl a bright core
    // and a much wider, faint halo even without shader-pack bloom.
    private static void motes(RenderLevelStageEvent e,Vec3 rel,float age){
        BufferBuilder b=null;
        var rotation=e.getCamera().rotation();
        Vec3 right=new Vec3(new org.joml.Vector3f(1,0,0).rotate(rotation));
        Vec3 up=new Vec3(new org.joml.Vector3f(0,1,0).rotate(rotation));
        for(var f:GodWandConfig.CLIENT.liteVfx?LITE:FULL){
            double seed=f.seed;
            if(seed>=.57)continue;
            double u=(age-onset(f))/(LIFE-onset(f));
            if(u<=0||u>=1)continue;
            double burst=1-pow(1-u,3);
            Vec3 p=rel.add(f.center).add(f.normal.scale(burst*(6+seed*28)))
                .add(6*burst*cos(seed*130),burst*(7+5*sin(seed*74))-u*u*9,6*burst*sin(seed*130));
            if(p.lengthSqr()<4)continue;
            double energy=min(1,u*14)*(1-u*u)*(.84+.16*sin(seed*415+18*u));
            double r=(.10+.39*pow(seed/.57,2))*(1-.56*u);
            if(b==null)b=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            disc(b,p,right,up,r*8,(int)(49*energy)<<24|0x68baff);
            disc(b,p,right,up,r*3,(int)(119*energy)<<24|0xa7eaff);
            disc(b,p,right,up,r,(int)(255*energy)<<24|0xffffff);
        }
        if(b!=null)submit(e,b,false);
    }
    private static double onset(Pane f){
        return 1.5+3.4*(1-f.normal.y)+f.seed*4;
    }
    private static void disc(BufferBuilder b,Vec3 p,Vec3 right,Vec3 up,double r,int color){
        Vec3 prev=p.add(right.scale(r));
        for(int i=1;i<=10;i++){
            double a=i*PI/5;
            Vec3 next=p.add(right.scale(r*cos(a))).add(up.scale(r*sin(a)));
            point(b,p,color);point(b,prev,color&0xffffff);point(b,next,color&0xffffff);
            prev=next;
        }
    }
    static void submit(RenderLevelStageEvent e,BufferBuilder b,boolean solid){
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try(var buffer=new VertexBuffer(VertexBuffer.Usage.DYNAMIC)){
            RenderSystem.enableDepthTest();RenderSystem.depthMask(solid);RenderSystem.disableCull();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            buffer.bind();buffer.upload(b.buildOrThrow());
            buffer.drawWithShader(e.getModelViewMatrix(),e.getProjectionMatrix(),GameRenderer.getPositionColorShader());
        }finally{
            VertexBuffer.unbind();BufferUploader.invalidate();RenderSystem.depthMask(mask);
            if(!depth)RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();
            if(!blend)RenderSystem.disableBlend();
        }
    }
}
