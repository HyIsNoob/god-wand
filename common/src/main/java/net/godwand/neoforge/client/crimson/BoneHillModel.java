package net.godwand.neoforge.client.crimson;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import java.io.IOException;
import java.lang.Math;
import java.util.*;

final class BoneHillModel implements AutoCloseable {
    private static final ResourceLocation ATLAS=ResourceLocation.fromNamespaceAndPath("godwand","textures/crimson/bone_hill.png");
    private static final int[][] SIDES={{2,3,1,0},{7,6,4,5},{6,2,0,4},{3,7,5,1},{6,7,3,2},{0,1,5,4}};
    private static final String[] NAMES={"north","south","west","east","up","down"};
    private static final float[] SHADE={1,.72f,.7f,.87f,1,.55f};
    private record Pose(Vector3f offset,Quaternionf rotation,boolean visible){}
    private record Part(String name,VertexBuffer mesh,Pose[] opening,Pose[] sinking){}
    private final List<Part> parts=new ArrayList<>();
    private final float[] light=new float[69];
    private static JsonObject read(String name)throws IOException {
        var id=ResourceLocation.fromNamespaceAndPath("godwand","crimson/"+name+".json");
        try(var reader=Minecraft.getInstance().getResourceManager().openAsReader(id)){
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
    private static float num(JsonArray a,int i){return a.get(i).getAsFloat();}
    private static Vector3f vec(JsonArray a){return new Vector3f(num(a,0),num(a,1),num(a,2));}
    private static Pose[] clip(JsonArray frames,String key){
        Pose[] result=new Pose[frames.size()];
        for(int i=0;i<frames.size();i++){
            var p=frames.get(i).getAsJsonObject().getAsJsonObject("parts").getAsJsonObject(key);
            var r=p.getAsJsonArray("left_rotation");
            result[i]=new Pose(vec(p.getAsJsonArray("translation")),
                    new Quaternionf(num(r,0),num(r,1),num(r,2),num(r,3)).normalize(),p.get("visible").getAsBoolean());
        }
        return result;
    }
    void load()throws IOException{
        var spec=read("formation_clips");var clips=spec.getAsJsonObject("clips");
        var formation=clips.getAsJsonObject("formation").getAsJsonArray("frames");
        var despawn=clips.getAsJsonObject("despawn").getAsJsonArray("frames");
        if(formation.size()!=69||despawn.size()!=27)throw new IOException("Unexpected Bone Hill timeline");
        for(int i=0;i<light.length;i++)light[i]=formation.get(i).getAsJsonObject().get("throat_light").getAsFloat();
        int cubes=0;
        for(var entry:spec.getAsJsonObject("parts").entrySet()){
            String name=entry.getKey();
            if(!entry.getValue().getAsString().equals("godwand:crimson/"+name))throw new IOException("Unmapped part");
            var nodes=read(name).getAsJsonArray("elements");
            var a=clip(formation,name);var z=clip(despawn,name);
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(var element:nodes){bake(b,element.getAsJsonObject());cubes++;}
            var mesh=new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh.bind();mesh.upload(b.buildOrThrow());VertexBuffer.unbind();
            parts.add(new Part(name,mesh,a,z));
        }
        BufferUploader.invalidate();
        net.godwand.GodWandMod.LOGGER.info("Bone Hill baked {} cuboids in {} meshes",cubes,parts.size());
    }
    private static void bake(BufferBuilder b,JsonObject cube){
        var lo=vec(cube.getAsJsonArray("from"));var hi=vec(cube.getAsJsonArray("to"));
        var rot=cube.getAsJsonObject("rotation");var pivot=new Vector3f();var q=new Quaternionf();
        if(rot!=null){
            pivot=vec(rot.getAsJsonArray("origin"));
            float a=(float)Math.toRadians(rot.get("angle").getAsFloat());
            switch(rot.get("axis").getAsString()){
                case "x" -> q.rotateX(a);case "y" -> q.rotateY(a);case "z" -> q.rotateZ(a);
            }
        }
        Vector3f[] corners=new Vector3f[8];
        for(int i=0;i<8;i++)corners[i]=new Vector3f((i&1)==0?lo.x:hi.x,(i&2)==0?lo.y:hi.y,(i&4)==0?lo.z:hi.z)
                .sub(pivot).rotate(q).add(pivot).sub(8,0,8).div(16);
        for(int side=0;side<6;side++){
            var face=cube.getAsJsonObject("faces").getAsJsonObject(NAMES[side]);
            if(face==null)continue;
            var uv=face.getAsJsonArray("uv");
            float shade=SHADE[side];
            for(int j=0;j<4;j++){
                var v=corners[SIDES[side][j]];
                float u=num(uv,j==1||j==2?2:0),y=num(uv,j>=2?3:1);
                u+=(num(uv,0)+num(uv,2)-2*u)*.016f;
                y+=(num(uv,1)+num(uv,3)-2*y)*.016f;
                b.addVertex(v.x,v.y,v.z).setUv(u/16,y/16).setColor(shade,shade,shade,1f);
            }
        }
    }
    float throat(double tick){
        int i=(int)Math.clamp(tick,0,light.length-2);
        return light[i]+(light[i+1]-light[i])*(float)Math.clamp(tick-i,0,1);
    }
    void draw(Matrix4f view,Matrix4f projection,Vec3 offset,Vec3 front,double tick,double close,
              boolean mirror,float jaw,float heat){
        if(close>=46||tick<0)return;
        // Retime the existing sinking clip identically in the mirror.
        if(close>=0)close=25.*CrimsonSlash.ease(0,46,close);
        float yaw=(float)Math.atan2(-front.x,-front.z);
        Matrix4f base=new Matrix4f(view).translate((float)offset.x,(float)offset.y,(float)offset.z)
                .rotateY(yaw).scale(20.642f,mirror?-20.642f:20.642f,20.642f);
        RenderSystem.setShaderTexture(0,ATLAS);
        try{
            for(var part:parts){
                Pose[] frames=close>=0?part.sinking:part.opening;
                // Sample the authored clip at 20 Hz for both the object and its reflection.
                double cursor=Math.clamp(close>=0?close:tick,0,frames.length-1);
                int i=(int)cursor;
                var a=frames[i];var c=frames[Math.min(i+1,frames.length-1)];
                if(!a.visible)continue;
                float p=(float)(cursor-i);
                var matrix=new Matrix4f(base).translate(new Vector3f(a.offset).lerp(c.offset,p))
                        .rotate(new Quaternionf(a.rotation).slerp(c.rotation,p));
                if(close<0&&jaw>0&&part.name.endsWith("_jaw")){
                    matrix.translate(0,.731f,0).rotateX((part.name.startsWith("upper")?-.14f:.18f)*jaw).translate(0,-.731f,0);
                }
                if(part.name.equals("embers"))RenderSystem.setShaderColor(1,.5f+heat*.45f,.5f,1);
                else RenderSystem.setShaderColor(1,.90f-heat*.15f,.92f-heat*.21f,1);
                part.mesh.bind();
                part.mesh.drawWithShader(matrix,projection,GameRenderer.getPositionTexColorShader());
            }
        }finally{VertexBuffer.unbind();BufferUploader.invalidate();RenderSystem.setShaderColor(1,1,1,1);}
    }
    public void close(){for(var p:parts)p.mesh.close();parts.clear();}
}
