package net.godwand.neoforge.client.crimson;
import net.godwand.client.DomainEvents.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.crimson.CrimsonNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.*;
import static net.godwand.neoforge.crimson.CrimsonNet.*;
import static net.godwand.neoforge.crimson.CrimsonNet.Kind.*;
import static java.lang.Math.*;

public final class CrimsonClient {
    private static final Minecraft mc=Minecraft.getInstance();
    private static final List<Cue> cues=new ArrayList<>();
    private static final Map<Integer,Cue> domains=new LinkedHashMap<>(),charges=new HashMap<>();
    private static final Map<Integer,Cue> poses=new HashMap<>();
    private static CrimsonSlash slash;
    private static Cue lastContact;
    private static int lastAccent=-100,lastFlurry=-100,flurryIndex;
    private static final String[] REND_SOUNDS={"rend","rend_b","rend_c","rend_d","rend_end"};
    private static final String[] FLURRIES={"wave","wave_b","wave_c"};
    private static CrimsonScene scene;
    private static boolean detached,skipShoulder;
    private static Object world;
    private static boolean shiftWasDown;
    private static int angleKey,repeatAt;
    private static int frameTick,sent,scroll,angle=0,tap;
    private static double ease(double a,double b,double t){return CrimsonSlash.ease(a,b,t);}
    static final class Cue {
        final Fx f;
        final int start;
        int close=-1;
        boolean token,loopStarted,closePlayed;
        int plane;
        double oldPlane;
        int turned=-100;
        double tilt(float delta){
            return oldPlane+(plane-oldPlane)*ease(0,3.5,frameTick-turned+delta);
        }
        double range;
        Vec3 floor;
        // Fixed positions for ripples and nearby cuts. Do not drag them with the view.
        final Vec3[] steps;
        final CrimsonField field;
        Vec3 lastFoot;
        final int[] birth;
        int step;
        void footprint(Vec3 p,int tick){
            if(p.y-f.pos().y>12||p.y-f.pos().y< -50||p.distanceToSqr(f.pos())>f.width()*f.width())return;
            if(lastFoot!=null&&lastFoot.distanceToSqr(p)<.49)return;
            steps[step]=lastFoot=p;birth[step]=tick;step=(step+1)%4;
        }
        Cue(Fx fx){
            f=fx;plane=(int)fx.angle();start=frameTick-f.age();token=fx.kind()==OPEN||fx.data()!=0;
            boolean shrine=f.kind()==OPEN||f.kind()==SYNC;
            steps=shrine?new Vec3[4]:null;
            field=shrine?new CrimsonField(31*fx.source()+fx.pos().hashCode()):null;
            birth=shrine?new int[4]:null;
            if((f.kind()==CONTACT||f.kind()==CLEAVE&&f.data()>=0)&&mc!=null&&mc.level!=null&&mc.player!=null&&mc.player.distanceToSqr(f.pos())<64*64){
                var ground=mc.level.clip(new ClipContext(f.pos(),f.pos().add(0,-3.6,0),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
                if(ground.getType()==HitResult.Type.BLOCK)floor=ground.getLocation();
            }
            if(f.kind()==REND&&mc!=null&&mc.level!=null&&mc.player!=null){
                double length=rendRange(f.data());
                var r=mc.level.clip(new ClipContext(f.pos(),f.pos().add(f.look().scale(length)),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
                range=max(.2,r.getLocation().distanceTo(f.pos())-.05);
            }
        }
        double age(float partial){return frameTick-start+partial;}
    }
    private static void reset(){
        beginFrame();
        motion=null;lens=1;detached=false;armDomain=null;lastEye=null;world=mc==null?null:mc.level;frameTick=sent=scroll=tap=0;
        lastContact=null;lastAccent=lastFlurry=-100;flurryIndex=0;domains.clear();charges.clear();poses.clear();cues.clear();
        reload();
    }
    public static void disconnect(){net.godwand.client.EaPortable.disconnect();KiClient.reset();DisintegrationClient.reset();reset();world=null;}
    public static void reload(){
        net.godwand.client.EaPortable.release();
        if(KiClient.light!=null)KiClient.light.close();
        if(slash!=null)slash.close();
        if(scene!=null)scene.close();
        slash=null;scene=null;
    }
    private static boolean mine(Fx f){return mc.player!=null&&f.source()==mc.player.getId();}
    // A track belongs to a cast, not just its caster. Replacing the cue,
    // leaving the level or cancelling a cast drains the previous voice.
    private static final class Voice extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
        final Cue owner;
        final boolean charge,tail;
        final float level;
        Voice(Cue owner,String name,float level,boolean charge,boolean loop,boolean tail){
            super(SoundEvent.createVariableRangeEvent(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "godwand","crimson."+name)),SoundSource.PLAYERS,net.minecraft.util.RandomSource.create());
            this.owner=owner;this.level=level;this.charge=charge;this.tail=tail;
            looping=loop;delay=0;relative=true;attenuation=Attenuation.NONE;
            volume=loop?.001f:gain();
        }
        private float gain(){
            if(mc.player==null)return 0;
            double range=charge?48:owner.f.width()+16.;
            double distance=mc.player.position().distanceTo(owner.f.pos());
            return (float)(level*GodWandConfig.CLIENT.soundVolume*(1-ease(range*.7,range,distance)));
        }
        @Override public void tick(){
            if(mc.level==null||world!=mc.level||mc.player==null){stop();return;}
            boolean live=(charge?charges:domains).get(owner.f.source())==owner
                    &&(charge||tail||!owner.closePlayed&&owner.close<0);
            if(!live){
                volume-=charge?.52f:.24f;
                if(volume<=0)stop();
            }else{
                float target=gain();
                volume+=Math.clamp(target-volume,-.15f,.13f);
            }
        }
    }
    private static void voice(Cue c,String name,float gain,boolean charge,boolean loop,boolean tail){
        var track=new Voice(c,name,gain,charge,loop,tail);
        if(track.gain()>0)mc.getSoundManager().play(track);
    }
    private static void closeSound(Cue c){
        if(c.closePlayed)return;
        c.closePlayed=true;
        voice(c,"shrine_close",.87f,false,false,true);
    }
    private static void accent(Vec3 pos,String id,float volume,float pitch){
        float gain=volume*GodWandConfig.CLIENT.soundVolume;
        if(gain<=0||mc.player==null||pos.distanceToSqr(mc.player.position())>4096)return;
        var key=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand","crimson."+id);
        mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(SoundEvent.createVariableRangeEvent(key),
                SoundSource.PLAYERS,gain,pitch,net.minecraft.util.RandomSource.create(),pos.x,pos.y,pos.z));
    }
    private static void add(Cue c){
        if(cues.size()>=96)cues.removeFirst();
        cues.add(c);
    }
    public static void receive(Fx f){
        if(world!=mc.level)reset();
        if(mc.level==null||mc.player==null)return;
        if(f.kind().ordinal()>=DISINTEGRATION_AIM.ordinal()){DisintegrationClient.receive(f);return;}
        if(f.kind().ordinal()>=KI_TELEPORT.ordinal()){KiClient.receive(f);return;}
        int id=f.source();
        var d=domains.get(id);
        if(f.kind()==FRACTURE){
            if(d!=null && d.close<0)d.field.fracture(f,d.age(0));
            return;
        }
        Cue c=new Cue(f);
        switch(f.kind()){
            case OPEN,SYNC -> {
                if(d==null||f.kind()==OPEN)domains.put(id,c);else d.token=f.data()!=0;
                if(f.kind()==OPEN||f.age()<ACTIVE&&d==null){
                    poses.put(id,c);
                    if(f.age()<6)voice(c,"shrine_open",.95f,false,false,false);
                }
            }
            case CHARGE -> {
                charges.put(id,c);poses.put(id,c);
                if(mine(f)){angle=c.plane;skipShoulder=false;}
                voice(c,f.data()==worldCharge(true)?"world_short":"world_charge",.69f,true,false,false);
            }
            case READY -> {} // The charge track already cues the release.
            case AIM -> {
                var cast=charges.get(id);
                if(cast!=null){cast.oldPlane=cast.tilt(0);cast.turned=frameTick;cast.plane=f.data();}
                if(mine(f))angle=f.data();
            }
            case COOLDOWN -> {} // Reserved wire ID. SkillCooldownPayload owns all timers.
            case CANCEL -> {charges.remove(id);poses.remove(id);if(mine(f))detached=false;}
            case CLEAR -> {
                domains.remove(id);charges.remove(id);poses.remove(id);
                if(mine(f)){lastContact=null;detached=false;}
                cues.removeIf(x->x.f.source()==id);
            }
            case CLOSE -> {if(d!=null&&d.close<0){d.close=frameTick;closeSound(d);if(mine(f)&&d.age(0)<ACTIVE+48)detached=false;}}
            case RELEASE -> {
                charges.remove(id);poses.put(id,c);add(c);
                if(d!=null&&f.data()==1)d.token=false;
                accent(f.pos(),"world",1.22f,1);
            }
            case REND -> {
                poses.put(id,c);add(c);
                int step=f.data()%10;
                accent(f.pos(),REND_SOUNDS[step%REND_SOUNDS.length],step==4?1:.84f,1);
            }
            case CONTACT -> {
                add(c);
                if(mine(f))lastContact=c;
                if(frameTick-lastAccent>=3&&mc.player.distanceToSqr(f.pos())<30*30){
                    lastAccent=frameTick;
                    accent(f.pos(),"cleave",.58f,1.31f);
                }
            }
            case TARGET -> add(c);
            case BARRAGE -> add(c);
            case PURSUIT -> {
                add(c);
                if(frameTick-lastFlurry>=4&&f.pos().distanceToSqr(mc.player.position())<24*24){
                    // Each half-second packet carries a cluster of overlapping cuts.
                    // Limit nearby mobs as a group, independent of Rend contacts.
                    lastFlurry=frameTick;
                    accent(f.pos(),FLURRIES[flurryIndex],.70f,1);
                    flurryIndex=(flurryIndex+1)%FLURRIES.length;
                }
            }
            case CLEAVE_SHOT -> {
                poses.put(id,c);add(c);
                accent(f.pos(),"draw",.85f,1);
            }
            case CLEAVE -> {
                if(mine(f))lastContact=c;
                add(c);
                accent(f.pos(),"cleave",1,1);
            }
        }
    }
    private static boolean selected(){return mc.player!=null&&(CrimsonServer.equipped(mc.player)&&net.godwand.skill.SkillAccess.allows(mc.player,CrimsonServer.MODE)
            ||net.godwand.skill.KiServer.equipped(mc.player)&&net.godwand.skill.SkillAccess.allows(mc.player,net.godwand.skill.KiServer.MODE)
            ||net.godwand.skill.DisintegrationServer.equipped(mc.player)&&net.godwand.skill.SkillAccess.allows(mc.player,net.godwand.skill.DisintegrationServer.MODE));}
    public static void interact(InputEvent e){
        boolean ki=mc.player!=null&&net.godwand.skill.KiServer.equipped(mc.player);
        boolean dis=mc.player!=null&&net.godwand.skill.DisintegrationServer.equipped(mc.player);
        if(mc.player!=null&&(CrimsonServer.equipped(mc.player)||ki||dis)&&(e.isAttack()||e.isUseItem())){
            int mode=dis?net.godwand.skill.DisintegrationServer.MODE:ki?net.godwand.skill.KiServer.MODE:CrimsonServer.MODE;
            if(!net.godwand.skill.SkillAccess.request(mc.player,mode)){
                e.setCanceled(true);return;
            }
            if(dis&&e.isAttack())return;
            e.setCanceled(true);
            if(mc.screen==null)tap|=e.isAttack()?2:1;
        }
    }
    public static void wheel(InputEvent e){
        if(selected()&&mc.screen==null&&(charges.containsKey(mc.player.getId())||(sent&3)==3)){
            e.setCanceled(true);scroll=clamp(scroll+(int)signum(e.getScrollDeltaY()),-6,6);
        }
    }
    private static Vec3 openingAxis(int id){
        var d=domains.get(id);
        if(d!=null&&d.close<0&&d.age(0)<ACTIVE)return d.f.look();
        return net.godwand.neoforge.client.voidsky.VoidClient.openingAxis(id);
    }
    public static boolean casting(){
        return mc.player!=null&&mc.level==world&&openingAxis(mc.player.getId())!=null;
    }
    private static void align(Player p,Vec3 axis){
        float yaw=(float)toDegrees(atan2(-axis.x,axis.z));
        p.yBodyRotO=p.yBodyRot=p.yHeadRotO=p.yHeadRot=yaw;
        p.yRotO=yaw;p.setYRot(yaw);
        p.xRotO=0;p.setXRot(0);
    }
    public static void alignModel(RenderPlayerEvent event){
        var actor=event.getEntity();
        Vec3 axis=openingAxis(actor.getId());
        if(axis!=null)align(actor,axis);
    }
    public static void tick(){
        if(world!=mc.level)reset();
        if(mc.player==null||mc.level==null)return;
        if(!mc.player.isAlive()){
            domains.remove(mc.player.getId());charges.remove(mc.player.getId());poses.remove(mc.player.getId());
            detached=false;sent=0;
        }
        boolean shift=mc.options.keyShift.isDown();
        if(casting()){
            align(mc.player,openingAxis(mc.player.getId()));
            if(shift&&!shiftWasDown&&mc.screen==null&&!mc.isPaused())
                net.godwand.platform.Services.NETWORK.sendToServer(new Input(domains.containsKey(mc.player.getId())?9:10,0));
        }
        shiftWasDown=shift;
        boolean live=selected()&&mc.player.isAlive()&&mc.screen==null&&mc.isWindowActive()&&!mc.isPaused();
        int keys=live?tap|(mc.options.keyUse.isDown()?1:0)|(mc.options.keyAttack.isDown()?2:0):0;
        if(keys!=0&&mc.options.keyShift.isDown())keys|=4;
        tap=0;
        int direction=live&&(keys&3)==3&&charges.containsKey(mc.player.getId())
                ?(mc.options.keyUp.isDown()?1:0)-(mc.options.keyDown.isDown()?1:0):0;
        if(direction!=0&&(direction!=angleKey||frameTick>=repeatAt)){
            scroll=clamp(scroll+direction,-6,6);
            repeatAt=frameTick+(direction==angleKey?3:6);
        }
        angleKey=direction;
        if((selected()||sent!=0)&&(keys!=sent||scroll!=0||keys!=0&&frameTick%5==0)){
            net.godwand.platform.Services.NETWORK.sendToServer(new Input(!live&&sent!=0?8:keys,scroll));
        }
        sent=keys;scroll=0;
        KiClient.tick();
        DisintegrationClient.tick();
        if(mc.isPaused())return;
        frameTick++;
        if(lastContact!=null&&(!mc.player.isAlive()||lastContact.age(0)>9))lastContact=null;
        if(frameTick>30&&selected()&&scene==null){
            scene=new CrimsonScene();scene.load();
            if(slash==null)slash=new CrimsonSlash();
            slash.load();
        }
        cues.removeIf(c->c.age(0)>(c.f.kind()==BARRAGE||c.f.kind()==PURSUIT?10:38));
        charges.values().removeIf(c->c.age(0)>185);
        poses.values().removeIf(c->c.age(0)>switch(c.f.kind()){case OPEN -> ACTIVE-1; case CHARGE -> 185; default -> 16;});
        if(mc.level!=null){
            poses.entrySet().removeIf(e->{var ent=mc.level.getEntity(e.getKey());return ent!=null&&!ent.isAlive();});
            charges.entrySet().removeIf(e->{var ent=mc.level.getEntity(e.getKey());return ent!=null&&!ent.isAlive();});
        }
        domains.values().removeIf(d->d.age(0)>d.f.end()+DISSOLVE||d.close>=0&&frameTick-d.close>=DISSOLVE);
        Cue closest=primaryDomain();
        if(closest!=null&&closest.close<0&&closest.age(0)<closest.f.end()
                &&CrimsonNet.inside(mc.player.position(),closest.f.pos(),closest.f.width()))
            net.godwand.neoforge.client.DomainMusic.request(false,closest.f.source(),frameTick-closest.start,false);
        for(var d:domains.values()){
            if(d.close>=0)continue;
            int t=frameTick-d.start;
            if(t>=d.f.end()){closeSound(d);continue;}
            if(t>=ACTIVE&&!d.loopStarted&&GodWandConfig.CLIENT.soundVolume>0&&
                    mc.player.distanceToSqr(d.f.pos())<pow(d.f.width()+16.,2)){
                d.loopStarted=true;
                voice(d,"shrine_loop",.61f,false,true,false);
            }
            if(t>=ACTIVE&&t<d.f.end()){
                Vec3 focus=mc.player.position();
                if(t>=ACTIVE&&t%4==0&&mc.player.onGround())d.footprint(focus,t);
                boolean inside=d==closest&&CrimsonNet.inside(focus,d.f.pos(),d.f.width());
                d.field.tick(d.f,t,GodWandConfig.CLIENT.liteVfx,mc.player.getEyePosition(),mc.player.getLookAngle(),inside,mc.level.players());

            }
        }
    }
    // Use the same field for visible foreground cuts, audio and proximity recoil.
    // Other clients see the seal on the caster, with normal depth testing and their own camera.
    private static RenderLevelStageEvent pendingFrame;
    private static boolean afterComposite;

    public static void beginFrame(){
        pendingFrame=null;
        afterComposite=false;
    }

    public static void composite(){
        afterComposite=true;
        net.godwand.client.EaPortable.composite();
        var frame=pendingFrame;
        pendingFrame=null;
        if(frame==null||mc.level==null||mc.level!=world||mc.player==null)return;
        mc.getMainRenderTarget().bindWrite(true);
        drawFrame(frame);
        drawSignal(frame);
    }

    public static void signal(RenderLevelStageEvent e){
        if(!net.godwand.client.BlueRedRenderer.shaderPackDeferred())drawSignal(e);
    }
    private static void drawSignal(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||mc.level==null||mc.player==null)return;
        if(domains.isEmpty()&&!net.godwand.neoforge.client.voidsky.VoidClient.present())return;
        float dt=e.partial();
        for(var p:mc.level.players()){
            if(p==mc.player||!p.isAlive()||p.isInvisibleTo(mc.player)||p.isSpectator())continue;
            var d=domains.get(p.getId());
            double red=d!=null&&d.close<0?d.age(dt):-1;
            double blue=net.godwand.neoforge.client.voidsky.VoidClient.signal(p.getId(),dt);
            boolean cold=blue>=0&&blue<36;
            double age=cold?blue:red;
            if(age<0||age>=36)continue;
            if(scene==null)scene=new CrimsonScene();
            scene.signal(e,p,age,dt,cold);
        }
    }
    /** True when the shrine replaces the local viewer's sky. */
    public static boolean hidesWorldClouds() {
        if (!GodWandConfig.CLIENT.postEffects || mc.player == null || mc.level != world) return false;
        if (KiClient.replacesSky()) return true;
        Cue domain = primaryDomain();
        if (domain == null || !CrimsonNet.inside(mc.player.position(), domain.f.pos(), domain.f.width())) return false;
        double age = domain.age(0);
        double closingAge = domain.close >= 0 ? frameTick - domain.close : age - domain.f.end();
        return coversSky(age, closingAge, mine(domain.f) && GodWandConfig.CLIENT.crimsonCutscene);
    }

    static boolean coversSky(double age, double closingAge, boolean localCutscene) {
        // The caster sees a black backdrop before the shared sky appears.
        return age >= (localCutscene ? 0 : 39) && closingAge < CrimsonNet.DISSOLVE;
    }

    static boolean showShoulderBody(double distanceSquared) {
        // Keep the lens moving, but stop rendering the head before it fills the view.
        return distanceSquared > 1.45 * 1.45;
    }

    private static Cue primaryDomain(){
        Cue primary=null;
        double best=Double.POSITIVE_INFINITY;
        for(var d:domains.values()){
            double score=d.f.pos().distanceToSqr(mc.player.position())/max(1,d.f.width()*d.f.width());
            if(mine(d.f)&&score<=1)score=-1;
            if(d.close>=0)score+=100;
            if(score<best){primary=d;best=score;}
        }
        return primary;
    }
    // Fuga composites its own color and depth at AFTER_TRANSLUCENT_BLOCKS.
    // Draw the shrine behind it, once, while world depth is still available.
    public static void render(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL)net.godwand.client.EaPortable.render(e);
        if(mc.level!=world||mc.player==null)return;
        boolean early=e.getStage()==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        if(!early&&e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        if(net.godwand.client.BlueRedRenderer.shaderPackDeferred()){
            if(!afterComposite&&(KiClient.active()||!domains.isEmpty()||!charges.isEmpty()||!cues.isEmpty()
                    ||net.godwand.neoforge.client.voidsky.VoidClient.present())){
                pendingFrame=new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL,e.getCamera(),
                        new org.joml.Matrix4f(e.getModelViewMatrix()),new org.joml.Matrix4f(e.getProjectionMatrix()),e.partial());
            }
            return;
        }
        drawFrame(e);
    }
    private static void drawFrame(RenderLevelStageEvent e){
        boolean early=e.getStage()==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        if(!early&&KiClient.active()){if(scene==null)scene=new CrimsonScene();KiClient.render(e,scene);}
        if(!early&&DisintegrationClient.active()){DisintegrationClient.render(e);}
        if(domains.isEmpty()&&charges.isEmpty()&&cues.isEmpty())return;
        if(slash==null)slash=new CrimsonSlash();
        if(scene==null)scene=new CrimsonScene();
        scene.load();
        float partial=e.partial();
        boolean fire=false;
        for(int owner:domains.keySet()){
            if(net.godwand.client.FugaRenderer.frameFor(owner,partial)!=null){fire=true;break;}
        }
        if(!afterComposite&&early!=fire)return;
        // Pick a single environment from the viewer's position, independent of packet order.
        // Render the other meshes first so depth, flashes and grading include both shrines.
        Cue primary=primaryDomain();
        boolean established=false;
        for(var d:domains.values()){
            if(d.age(partial)>39&&d.close<0&&CrimsonNet.inside(mc.player.position(),d.f.pos(),d.f.width())){
                established=true;
                break;
            }
        }
        for(var d:domains.values())if(d!=primary)drawDomain(e,d,partial,false,false);
        if(primary!=null)drawDomain(e,primary,partial,true,established);
        for(var c:charges.values())scene.charge(e,c.f,c.age(partial),c.tilt(partial));
        int draws=0,impacts=0;
        boolean post=true;
        for(int i=cues.size()-1;i>=0&&draws<(GodWandConfig.CLIENT.liteVfx?8:18);i--){
            Cue c=cues.get(i);Fx f=c.f;
            double t=c.age(partial);
            if(f.kind()==CLEAVE_SHOT){
                if(t<CLEAVE_LAUNCH+f.data()+5)scene.cleaveShot(e,f,t);
                continue;
            }
            if(f.kind()==PURSUIT){
                if(t<PURSUIT_PERIOD&&impacts<(GodWandConfig.CLIENT.liteVfx?3:8)
                        &&f.pos().distanceToSqr(e.getCamera().getPosition())<96*96){
                    scene.barrage(e,f,t,partial);
                    impacts++;
                }
                continue;
            }
            if(f.kind()==BARRAGE){
                var domain=domains.get(f.source());
                if(domain!=null&&domain.close<0&&t<10&&impacts<(GodWandConfig.CLIENT.liteVfx?3:8)
                        &&f.pos().distanceToSqr(e.getCamera().getPosition())<96*96){
                    scene.barrage(e,f,t,partial);
                    impacts++;
                }
                continue;
            }
            if(f.kind()==CONTACT){
                if(t<24&&f.pos().distanceToSqr(e.getCamera().getPosition())<96*96&&impacts<(GodWandConfig.CLIENT.liteVfx?2:6)){
                    scene.contact(e,c,t,false);
                    impacts++;
                }
                continue;
            }
            if(f.kind()==CLEAVE&&f.data()>=0&&t<24)scene.contact(e,c,t-.64,true);
            boolean big=f.kind()==RELEASE,grid=f.kind()==CLEAVE||f.kind()==TARGET;
            if(big){
                if(t<CrimsonMotion.CUT){
                    scene.worldStroke(e,f,t,false);
                    continue;
                }
                t-=CrimsonMotion.CUT;
                if(t<25)scene.shear(e,f,t);
            }
            if(big&&t>29)continue;
            var start=f.pos();var dir=f.look();
            float span=f.width();
            double range=big?9:grid?-.07:c.range;
            boolean hit=grid?f.data()>=0:c.range<rendRange(f.data())-.1;
            if(grid&&f.data()>=0){
                span*=1.3f;
                var target=mc.level.getEntity(f.data());
                if(target!=null){
                    start=target.getPosition(partial).add(0,target.getBbHeight()*.5,0);
                    range=-target.getBbWidth()*.55;
                    span=max(span,target.getBbHeight()*1.21f);
                }
            }
            if(start.distanceToSqr(e.getCamera().getPosition())>65536)continue;
            boolean screen=post&&(big||mine(f)&&f.kind()!=TARGET)&&t<30;
            var type=big?CrimsonSlash.Shot.WORLD:grid?CrimsonSlash.Shot.CLEAVE:
                    f.data()%10==4?CrimsonSlash.Shot.IMPACT:CrimsonSlash.Shot.FULL;
            var path=new CrimsonSlash.Path(start,dir,f.angle(),span,range,screen,hit);
            var material=f.kind()!=REND?CrimsonSlash.Finish.RED:switch(f.data()%10){
                case 1 -> CrimsonSlash.Finish.MONO;
                case 2 -> CrimsonSlash.Finish.WHITE;
                case 3 -> CrimsonSlash.Finish.BLACK;
                default -> CrimsonSlash.Finish.RED;
            };
            // Keep the first three ticks sharp. Stretch only the afterimage after contact.
            double rendAge=min(3,t)/9.+max(0,t-3)/(f.data()%10==4?23.:19.);
            slash.render(e,type,big?t/20.:grid?t/17.:rendAge,path,material);
            if(big)scene.worldStroke(e,f,t+CrimsonMotion.CUT,slash.composited());
            if(f.kind()==REND&&GodWandConfig.CLIENT.postEffects)scene.rendWake(e,f,t,c.range);
            if(t<18&&f.kind()==CLEAVE&&f.data()<0)
                scene.burst(e,start.add(dir.scale(range-.08)),dir,f.angle(),t-1,min(2.6,span*.62),true);
            if(t<18&&f.kind()==REND&&f.data()%10==4&&hit)
                scene.burst(e,start.add(dir.scale(range-.12)),dir,f.angle(),t-3,2.2,false);
            if(screen&&slash.quads>0)post=false;
            draws++;
            if(!grid&&!big&&(f.data()>=10||f.data()%10>=3)){
                int count=f.data()>=10?3:2;
                for(int j=1;j<=count&&t>j*1.5;j++){
                    var extra=new CrimsonSlash.Path(start,dir,f.angle()+j*54,f.width()*.78f,range,false,false);
                    slash.render(e,CrimsonSlash.Shot.FULL,(t-j*1.5)/12.,extra);
                }
            }
        }
        if(!fire)scene.impact(motion);
    }

    private static double fieldWeight(float partial){
        double weight=1;
        var charge=charges.get(mc.player.getId());
        if(charge!=null)weight=1-.83*ease(0,6,charge.age(partial));
        for(var c:cues)if(c.f.kind()==RELEASE&&mine(c.f))
            weight=min(weight,.035+.965*ease(15,25,c.age(partial)));
        return weight;
    }
    // Retimed visual keys. Preserve the authoritative bite, input and damage ticks.
    static double stage(double t){
        if(t<29||t>=BITE)return t;
        if(t<39)return key((t-29)/10,29,44,.64,1.13);
        if(t<51)return key((t-39)/12,44,48,1.17,1.26);
        if(t<86)return key((t-51)/35,48,84,.41,.73);
        return key((t-86)/13,84,BITE,.65,1.37);
    }
    // Integral of a smooth speed ramp, with a constant-rate centre and zero
    // acceleration at both joins. Avoid a speed spike halfway around the player.
    private static double returnTurn(double t){
        double u=clamp((t-16)/32,0.,1.);
        double edge=.24,x=min(u,1-u),k=x/edge;
        double angle=(x<edge?edge*k*k*k*(1-.5*k):x-.5*edge)/(1-edge);
        return u<.5?angle:1-angle;
    }
    private static double key(double u,double from,double to,double enter,double exit){
        return from+(to-from)*u*(enter+u*(3-2*enter-exit+u*(enter+exit-2)));
    }
    private static void drawDomain(RenderLevelStageEvent e,Cue d,float partial,boolean primary,boolean established){
        double t=d.age(partial);
        double close=d.close>=0?frameTick-d.close+partial:max(-1,t-d.f.end());
        scene.domain(e,d,stage(t),close,primary,established,mine(d.f),charges.get(d.f.source()),fieldWeight(partial));
    }

    // Do not let the local model obscure the falling bead and the circular crest.
    // Reveal it with the scenery when the camera tilts up. Other viewers keep the pose.
    public static void waterInsert(RenderPlayerEvent e){
        if(e.getEntity()!=mc.player||!framing())return;
        var cue=domains.get(mc.player.getId());
        double age=cue.age(e.getPartialTick());
        if(age>=29&&age<51)e.setCanceled(true);
    }
    public static boolean framing(){
        if(mc.player==null||!detached||!GodWandConfig.CLIENT.crimsonCutscene)return false;
        Cue d=domains.get(mc.player.getId());
        return d!=null&&d.close<0&&d.age(0)<ACTIVE+48;
    }
    public static void cinematic(Cancel e){
        if(framing() || net.godwand.client.EaPortable.hideHud())e.setCanceled(true);
    }
    public static void hud(net.minecraft.client.gui.GuiGraphics graphics){
        KiClient.hud(graphics);
        DisintegrationClient.hud(graphics);
        if(mc.player==null||mc.options.hideGui||
                !GodWandConfig.CLIENT.skillHud)return;
        int id=mc.player.getId();var c=charges.get(id);var d=domains.get(id);
        if(d!=null&&d.age(0)<ACTIVE)return;
        var g=graphics;int x=g.guiWidth()/2,y=max(18,g.guiHeight()-54);
        int worldLeft=net.godwand.client.SkillCooldownClient.remaining(net.godwand.skill.SkillCooldownState.WORLD_SLOT);
        if(c!=null){
            int ticks=frameTick-c.start;
            g.fill(x-39,y,x+39,y+4,0xd00e050b);
            int fill=min(76,76*ticks/c.f.data());
            g.fill(x-38,y+1,x-38+fill,y+3,ticks>=c.f.data()?0xfffffaf6:0xffec1437);
            g.fill(x-39+fill,y,x-37+fill,y+4,0xfffff6ed);
            String caption="World Slash   "+(angle>0?"+":"")+angle+"°";
            g.fill(x-74,y-16,x+75,y-4,0xad100611);
            g.drawCenteredString(mc.font,caption,x,y-14,0xfffff0dc);
            g.drawCenteredString(mc.font,"W / S or Scroll 15°   + Shift 5°",x,y+7,0xffffb4ac);
            double a=toRadians(angle);
            for(int k=-11;k<=11;k++){
                int px=x+57+(int)round(k*cos(a)),py=y-9-(int)round(k*sin(a));
                g.fill(px,py,px+2,py+2,0xffff6666);
            }
        }else if(selected()&&(d==null||!d.token)&&worldLeft>0)g.drawString(mc.font,"World Slash  "+((worldLeft+19)/20)+"s",7,g.guiHeight()-31,0xffff8b83);
        int clearance=0;
        if(selected()&&c==null){
            int rend=net.godwand.client.SkillCooldownClient.remaining(net.godwand.skill.SkillCooldownState.REND_SLOT);
            int cleave=net.godwand.client.SkillCooldownClient.remaining(net.godwand.skill.SkillCooldownState.CLEAVE_SLOT);
            if(rend>0||cleave>0)clearance=44;
            if(rend>0||cleave>0)g.drawString(mc.font,(rend>0?"Rend  "+((rend+19)/20)+"s   ":"")+
                    (cleave>0?"Cleave  "+((cleave+19)/20)+"s":""),7,g.guiHeight()-44,0xffffb5aa);
        }
        int cd=net.godwand.client.SkillCooldownClient.remaining(CrimsonServer.MODE);
        if(selected()&&c==null&&d==null&&cd>0)g.drawString(mc.font,"Shrine  "+((cd+19)/20)+"s",7,g.guiHeight()-18,0xfff3c898);
        if(c==null){
            if(clearance==0)clearance=worldLeft>0&&(d==null||!d.token)?31:cd>0&&d==null?18:0;
            net.godwand.client.DomainGuides.draw(g,mc,clearance);
        }
        if(d!=null&&d.close<0)g.drawCenteredString(mc.font,(int)ceil(max(0,d.f.end()-max(ACTIVE,d.age(0)))/20.)+"s"+(d.token?"  ✦":""),x,20,0xffff666d);
    }
    private static CrimsonMotion motion;
    static double lens=1;
    private static double lastArm,armTick;
    private static Cue armDomain;
    private static Vec3 lastEye;
    private static boolean armMirror;
    // Shorten immediately on impact. Ease back out only along the unobstructed vanilla ray.
    private static Vec3 follow(Cue local,Vec3 eye,Vec3 vanilla,double tick){
        boolean mirror=mc.options.getCameraType().isMirrored();
        double dt=tick-armTick;
        double radius=vanilla.distanceTo(eye);
        if(local!=armDomain||lastEye==null||lastEye.distanceToSqr(eye)>16||dt<0||dt>2||mirror!=armMirror)
            lastArm=radius;
        else if(radius<=lastArm)lastArm=radius;
        else lastArm+=(radius-lastArm)*(1-exp(-dt*.38));
        armDomain=local;armTick=tick;armMirror=mirror;lastEye=eye;
        return radius<1.e-5?vanilla:eye.lerp(vanilla,lastArm/radius);
    }
    public record View(Vec3 pos,float yaw,float pitch,float roll,boolean detached){}

    public static double lens(double fov,boolean configured){
        if(configured)fov=net.godwand.client.EaPortable.lens(fov);
        if(configured&&lens!=1&&world==mc.level&&mc.player==mc.getCameraEntity())
            return Math.clamp(fov*lens,min(12.,fov),max(125.,fov));
        return fov;
    }

    public static View camera(Entity entity,float delta,Vec3 vanilla,float yaw,float pitch,float roll){
        detached=false;lens=1;motion=null;
        var ea=net.godwand.client.EaPortable.camera(entity,delta,vanilla,yaw,pitch,roll);
        if(ea!=null)return ea;
        var dis=DisintegrationClient.camera(entity,delta);
        if(dis!=null){detached=dis.detached();return dis;}
        var ki=KiClient.camera(entity,delta,vanilla,yaw,pitch,roll);
        KiClient.filmedFrom=ki;
        if(ki!=null){detached=ki.detached();return ki;}
        if(mc.player!=entity||mc.level==null||world!=mc.level||!entity.isAlive())return null;
        var cue=poses.get(entity.getId());
        if(cue==null&&domains.isEmpty()&&lastContact==null)return null;
        var fx=motion=new CrimsonMotion();
        if(cue!=null)fx.action(cue,delta);
        if(lastContact!=null)fx.contact(lastContact,delta);
        Cue local=primaryDomain();
        if(local!=null&&local.close<0&&local.age(delta)<local.f.end()){
            double time=local.age(delta);
            double dist=local.f.pos().distanceTo(entity.position())/max(1,local.f.width());
            double weight=(mine(local.f)?1:.48)*(1-ease(.54,1,dist));
            if(time>=ACTIVE+48&&mc.player.getAbilities().flying)weight*=.09;
            if(time>=ACTIVE||mine(local.f))fx.shrine(time,local.f.end(),weight*fieldWeight(delta),local.field.hit,local.field.pressure);
        }
        fx.clamp();
        boolean thirdField=local!=null&&local.age(delta)>=ACTIVE&&!mc.options.getCameraType().isFirstPerson();
        lens=cue==null&&(thirdField||mc.player.getAbilities().flying)?1:1+fx.zoom;
        var cfg=GodWandConfig.CLIENT;
        Vec3 eye=entity.getEyePosition(delta),pos=vanilla;
        // Cut on the bite, then carry the pullback around the shoulder and into
        // the live camera. A new action still takes priority over the establishing shot.
        if(!thirdField&&cue==null&&cfg.crimsonCutscene&&local!=null&&local.f.kind()==OPEN
                &&mine(local.f)&&local.close<0&&local.age(delta)>=ACTIVE&&local.age(delta)<ACTIVE+48){
            double elapsed=local.age(delta)-ACTIVE;
            // Stretch the frontal pullback by eight ticks. Retain the shoulder exit.
            double u=elapsed<20?key(elapsed/20.,0,12,.95,1.6666667):elapsed-8;
            double turn=returnTurn(elapsed),home=ease(32,48,elapsed);
            Vec3 facing=local.f.look();
            double base=toDegrees(atan2(-facing.x,facing.z));
            double adjust=net.minecraft.util.Mth.wrapDegrees(yaw-base);
            double angle=base+180+180*turn+adjust*turn;
            Vec3 back=Vec3.directionFromRotation(0,(float)angle).reverse();
            // Measure the available front distance once along the same axis even
            // when the full shot is obstructed. The short version still pulls away.
            Vec3 limit=local.f.pos().add(facing.scale(15)).add(0,.84,0);
            var wall=mc.level.clip(new ClipContext(eye,limit,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,entity));
            double room=wall.getType()==HitResult.Type.MISS?15:max(0,eye.distanceTo(wall.getLocation())-.47);
            double span=room*(.76+.082*(1-exp(-u*.53))+.008*u);
            double radius=span+(3.68-span)*ease(17,39,elapsed);
            Vec3 pivot=local.f.pos().add(0,.62+.014*u,0).lerp(eye.add(0,.55,0),turn);
            Vec3 wide=pivot.add(back.scale(radius)).lerp(vanilla,home);
            // Skim the shoulder so the head leaves the frame before first person
            // takes over. Converge sideways only after the lens has passed the back.
            boolean firstPerson=mc.options.getCameraType().isFirstPerson();
            if(firstPerson){
                double glide=ease(29,39,elapsed)*(1-ease(39,48,elapsed));
                Vec3 shoulder=Vec3.directionFromRotation(0,(float)(base+adjust*turn+90));
                wide=wide.add(shoulder.scale(1.75*glide)).add(0,.32*glide,0);
            }
            var block=mc.level.clip(new ClipContext(eye,wide,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,entity));
            if(block.getType()!=HitResult.Type.MISS)wide=block.getLocation().lerp(eye,.10);
            if(room>1.8){
                pos=wide;
                detached=!firstPerson||wide.distanceToSqr(eye)>.48;
                yaw=(float)angle;
                double low=-toDegrees(atan2(10.8-(.62+.014*u),22+span));
                pitch=(float)((low+(7.5-low)*turn)*(1-home)+pitch*home);
                roll+=1.65*sin(PI*turn)*cfg.cameraShake;
            }
        }
        if(cue!=null){
            double t=cue.age(delta);
            Vec3 f=cue.f.look(),side=CrimsonNet.axis(f,0);
            Vec3 at=null,aim=null;
            double framing=1;
            if(cue.f.kind()==OPEN&&cfg.crimsonCutscene&&t<ACTIVE){
                // Cut on black twice. The first lens sees only the hands, the
                // second follows the fall down to the level of the pool.
                if(t>=4&&t<29){
                    double reveal=ease(10,19,t),push=ease(19,28,t);
                    double z=2.01+.91*reveal-.25*push-.20*ease(3,18,t)-.08*ease(18,29,t);
                    double high=1.39-.07*reveal+.08*push;
                    at=cue.f.pos().add(f.scale(z)).add(side.scale(.14*(1-reveal))).add(0,high,0);
                    aim=cue.f.pos().add(f.scale(.53-.36*reveal)).add(0,1.54+.13*reveal+.04*push,0);
                    framing=.71+.06*reveal-.035*push;
                }else if(t>=29){
                    t=stage(t);
                    double q=clamp((t-29)/15.,0,1),fall=q*q;
                    double hill=ease(47,71,t),roof=ease(54,88,t),bite=ease(82,101,t);
                    double bank=ease(44,49,t);
                    double z=2.44+.21*q+1.40*bank+2.74*hill+2.47*roof-9.7*bite;
                    double x=.14*(1-q)+.61*bank+3.86*hill-1.38*roof-3.09*bite;
                    double high=1.89-1.56*fall+.67*bank+4.67*hill+6.1*roof+2.1*bite;
                    double focus=1.2-20.96*hill-5*roof+4*bite;
                    double height=1.79-1.56*fall-.10*bank+4.89*hill+10.5*roof-.45*bite;
                    framing=.50+.09*q+.16*bank+.18*hill+.15*roof-.41*bite;
                    // Follow the splash from above. Keep the optical axis on the
                    // impact centre until the outer ring has cleared the frame.
                    double overhead=ease(38,44.8,t)*(1-ease(46.7,66,t));
                    double lift=ease(43,51,t);
                    high+=(2.34+3.72*lift-high)*overhead;
                    height+=(.075-height)*overhead;
                    focus+=(1.2-focus)*overhead;
                    z+=(1.54+.58*lift-z)*overhead;
                    x*=1-overhead;
                    framing+=(.83+.12*lift-framing)*overhead;
                    at=cue.f.pos().add(f.scale(z)).add(side.scale(x)).add(0,high,0);
                    aim=cue.f.pos().add(f.scale(focus)).add(0,height,0);
                    // Interpolate viewing angle directly. A moving target near the
                    // lens otherwise whips the camera up as it crosses the water.
                    if(t>44&&t<68){
                        Vec3 direction=aim.subtract(at);
                        double mix=ease(44,46.6,t)*(1-ease(61,68,t));
                        double tilt=toRadians(81.5-72*ease(46.5,66,t));
                        double desiredY=-direction.horizontalDistance()*tan(tilt);
                        aim=aim.add(0,(desiredY-direction.y)*mix,0);
                    }
                }
            }else if(cue.f.kind()==CLEAVE_SHOT&&cfg.cleaveShoulder&&mc.options.getCameraType().isFirstPerson()){
                double k=ease(0,3.95,t)*(1-ease(9.25,15.4,t));
                f=entity.getViewVector(delta);
                side=CrimsonNet.axis(f,0);
                double hand=mc.player.getMainArm()==HumanoidArm.LEFT?-1:1;
                double track=ease(3.2,9.1,t);
                double follow=flashHand(t-CLEAVE_LAUNCH,5.8);
                at=vanilla.subtract(f.scale((4.86-.84*track)*k)).add(side.scale(hand*(1.22+1.24*track)*k))
                        .add(0,(-.24+.88*track)*k,0);
                aim=eye.add(f.scale(3.9+4.6*track)).add(0,(.03-.51*track)*k,0);
                framing=1-.047*k+.077*follow;
            }else if((cue.f.kind()==CHARGE||cue.f.kind()==RELEASE)&&cfg.crimsonShoulder&&!skipShoulder){
                boolean release=cue.f.kind()==RELEASE;
                double u=release?1:min(1,t/cue.f.data());
                double k=release?1-ease(6.38,11.9,t):ease(0,min(14,cue.f.data()*.48),t);
                f=entity.getViewVector(delta);side=CrimsonNet.axis(f,0);
                double pull=release?1:drawBack(u);
                double sweep=release?worldSweep(t):0;
                double thrust=release?ease(1.73,3.29,t):0;
                double recoil=release?flashHand(t-2.07,4.68):0;
                double radius=3.21-.65*pull+2.93*thrust+1.46*recoil;
                double offset=(1.04+.94*pull-.98*thrust)*(entity instanceof LivingEntity l&&l.getMainArm()==HumanoidArm.LEFT?-1:1);
                double rise=.04-.50*pull+.92*thrust;
                framing=1+(.023-.205*pull+.28*thrust+.145*recoil)*k;
                at=eye.add(side.scale(offset)).subtract(f.scale(radius)).add(0,rise,0);
                at=vanilla.lerp(at,k);
                aim=eye.add(f.scale(5-1.4*pull+8*sweep)).add(side.scale(offset*.29*k)).add(0,-.2*k,0);
            }
            if(at!=null){
                var ray=mc.level.clip(new ClipContext(eye,at,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,entity));
                if(ray.getType()!=HitResult.Type.MISS)at=ray.getLocation().lerp(eye,.12);
                double minDistance=cue.f.kind()==OPEN?1.05:.37;
                if(at.distanceToSqr(eye)>minDistance*minDistance){
                    pos=at;
                    detached=cue.f.kind()!=CLEAVE_SHOT||showShoulderBody(at.distanceToSqr(eye));
                    lens*=framing;
                    Vec3 look=aim.subtract(at);
                    yaw=(float)toDegrees(atan2(-look.x,look.z));
                    pitch=(float)-toDegrees(atan2(look.y,look.horizontalDistance()));
                }
            }
        }
        if(thirdField&&cue==null){
            // Keep vanilla F5 collision distance and framing. Recoil is angular only.
            return new View(follow(local,eye,vanilla,frameTick+delta),(float)(yaw+.28*fx.yaw),(float)(pitch+.28*fx.pitch),(float)(roll+.42*fx.roll),false);
        }
        if(!detached&&pos==vanilla&&fx.yaw==0&&fx.pitch==0&&fx.roll==0)return null;
        return new View(pos,(float)(yaw+fx.yaw),(float)(pitch+fx.pitch),(float)(roll+fx.roll),detached);
    }
    // Rotate the model, armour and item together about the hips. Leave physics and aim alone.
    public static void flip(AbstractClientPlayer p,PoseStack stack,float partial){
        KiClient.flip(p,stack,partial);
        Cue c=poses.get(p.getId());
        if(c==null||c.f.kind()!=CLEAVE_SHOT||p.isPassenger()||p.isFallFlying()||p.isSwimming()
                ||!p.isAlive()||net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(p))return;
        double t=c.age(partial);
        if(t<=0||t>=13.5)return;
        double side=p.getMainArm()==HumanoidArm.LEFT?-1:1;
        // Follow a shallow takeoff, tuck at the apex, then open the hips into the landing.
        double rise=ease(.45,CLEAVE_LAUNCH,t),land=ease(CLEAVE_LAUNCH,13.5,t);
        double spin=180*(rise+land)-17*sin(PI*min(1,t/2.6));
        double k=t/13.5,lift=4*k*(1-k);
        double pivot=p.getBbHeight()*.5;
        double bank=sin((rise+land)*PI);
        stack.translate(side*.34*bank,pivot+1.11*lift,0);
        stack.mulPose(Axis.YP.rotationDegrees((float)(side*(21*bank-13*lift))));
        stack.mulPose(Axis.ZP.rotationDegrees((float)(side*spin)));
        stack.mulPose(Axis.XP.rotationDegrees((float)(lift*(12+21*bank))));
        stack.translate(0,-pivot,0);
    }
    // Ease into the backswing, accelerate through the target, follow through across the chest.
    static double drawBack(double progress){
        // Set the shoulder early and let the last part of the pull settle progressively.
        return .53*ease(0,.52,progress)+.47*ease(.15,1,progress);
    }
    static double worldSweep(double t){return .046*ease(0,1.36,t)+.945*ease(1.36,2.32,t)+.24*ease(2.18,3.51,t)-.231*ease(3.51,7.45,t);}
    static double sweepAngle(double pull,double sweep){return .31+2.07*pull-3.62*sweep;}
    public static void pose(PlayerModel<?> m,LivingEntity entity,float partial){
        if(net.godwand.client.EaPortable.pose(m.head,m.body,m.rightArm,m.leftArm,m.rightLeg,m.leftLeg,m,entity,partial))return;
        KiClient.pose(m,entity,partial);
        var c=poses.get(entity.getId());
        if(c==null||net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(entity))return;
        double t=c.age(partial);
        float sign=entity.getMainArm()==HumanoidArm.RIGHT?1:-1;
        var arm=sign>0?m.rightArm:m.leftArm;
        double twist=0,bend=0,stance=0;
        if(c.f.kind()==OPEN){
            double close=ease(6,17,t),hold=close*(1-ease(93,98,t));
            double gather=1-close;
            double spread=ease(93,98,t)*(1-ease(98,100,t));
            double lift=ease(12,21,t)*(1-ease(84,101,t));
            m.head.xRot=(float)(.35*hold-.45*spread-.35*lift);
            // Vanilla upper arms pivot five pixels from the spine. Bring their inner faces together.
            float raised=(float)(-2.68*gather-1.60*hold+.10*ease(14,17,t)*(1-ease(17,21,t))-.87*spread);
            float inward=(float)(.32*gather-.432*hold+.82*spread);
            float open=(float)(-.12*gather+.035*hold+1.12*spread);
            m.rightArm.xRot=m.leftArm.xRot=raised;
            m.rightArm.yRot=inward;m.leftArm.yRot=-inward;
            m.rightArm.zRot=open;m.leftArm.zRot=-open;
            bend=.12*hold-.24*spread;stance=.24*(hold+spread);
        }else if(c.f.kind()==CLEAVE_SHOT){
            double tuck=ease(0,3.7,t)*(1-ease(4.1,6.6,t));
            double kick=ease(4.15,6,t)*(1-ease(7.7,12.7,t));
            double land=flashHand(t-9,6);
            arm.xRot=(float)(-1.04*tuck-1.71*kick+.33*land);
            arm.yRot=(float)(sign*(.73*tuck-.31*kick));
            arm.zRot=(float)(sign*(-1.38*tuck+.37*kick));
            m.head.xRot+=.27f*tuck-.16f*kick;
            twist=sign*(-.51*tuck+.39*kick);
            bend=.31*tuck-.16*kick+.24*land;
            stance=.91*tuck+.55*kick+.29*land;
        }else if(c.f.kind()==CHARGE||c.f.kind()==RELEASE){
            boolean charge=c.f.kind()==CHARGE;
            double k=charge?ease(0,min(7,c.f.data()*.3),t):1-ease(8.6,15.6,t);
            double pull=charge?drawBack(t/c.f.data()):1,sweep=charge?0:worldSweep(t);
            double plane=toRadians(c.tilt(partial));
            double arc=sweepAngle(pull,sweep);
            double high=sin(plane)*sin(arc);
            arm.xRot=(float)((-1.42+.59*m.head.xRot-1.14*high+.27*pull-.39*sweep)*k);
            arm.yRot=(float)(sign*arc*(1-.84*abs(sin(plane)))*k);
            arm.zRot=(float)(sign*(-.15+.42*pull-.58*sweep+.55*high)*k);
            double drive=charge?0:ease(.29,2.37,t);
            twist=sign*(1.04*pull-1.87*drive)*k;
            var brace=sign>0?m.leftArm:m.rightArm;
            brace.xRot=(float)((-.81*pull+1.35*drive)*k);
            brace.yRot=0;
            brace.zRot=(float)(sign*(.43*pull+.28*drive)*k);
            bend=(-.24*pull+.81*drive-.17*sweep)*k;
            stance=(.27+.42*pull-.21*drive)*k;
        }else{
            int index=c.f.data()%10;
            double k=1-ease(4.6,7.8,t);
            double swing=(index%2==0?1:-1)*(ease(.55,2.4,t)*2.43-1.18);
            double plane=toRadians(c.f.angle());
            arm.xRot=(float)((-1.5+.68*m.head.xRot+.72*swing*sin(plane))*k);
            arm.yRot=(float)(sign*swing*(.52+.54*abs(cos(plane)))*k);
            arm.zRot=(float)(sign*(-.18+sin(plane)*.82)*k);
            twist=-sign*swing*.42*k;
            bend=.07*k;stance=.19*k;
        }
        m.body.yRot=(float)twist;m.body.xRot=(float)bend;
        m.head.yRot-=twist*.28f;
        m.leftLeg.xRot+=stance;m.rightLeg.xRot-=stance;
        m.leftLeg.zRot+=(float)(stance*.39);m.rightLeg.zRot-=(float)(stance*.39);
        m.leftArm.x=(float)(5*cos(twist));m.leftArm.z=(float)(-5*sin(twist));
        m.rightArm.x=-m.leftArm.x;m.rightArm.z=-m.leftArm.z;
        m.leftPants.copyFrom(m.leftLeg);m.rightPants.copyFrom(m.rightLeg);
        m.rightSleeve.copyFrom(m.rightArm);m.leftSleeve.copyFrom(m.leftArm);m.hat.copyFrom(m.head);m.jacket.copyFrom(m.body);
    }
    private static double flashHand(double t,double duration){
        return ease(0,duration*.22,t)*(1-ease(duration*.22,duration,t));
    }
    private record HandMotion(double dx,double dy,double dz,double twist,double tilt){}
    private static HandMotion handMotion(Cue c,float partial){
        double t=c==null?100:c.age(partial);
        double dx=0,dy=0,dz=0,twist=0,tilt=0;
        if(c!=null){
            if(c.f.kind()==OPEN){
                double seal=ease(8,19,t)*(1-ease(93,98,t));
                double spread=ease(93,98,t)*(1-ease(98,100,t));
                double lift=ease(17,31,t)*(1-ease(84,101,t));
                double gather=flashHand(t,18);
                dx=.08*gather-.336*seal+.29*spread;
                dy=.14*gather+.19*seal+.11*lift+.15*spread;
                dz=-.18*seal-.26*spread;
                twist=-16*seal+43*spread;tilt=9*lift;
            }else if(c.f.kind()==CHARGE||c.f.kind()==RELEASE){
                boolean charge=c.f.kind()==CHARGE;
                double q=charge?ease(0,6,t):1-ease(8.6,15.6,t);
                double pull=charge?drawBack(t/c.f.data()):1,sweep=charge?0:worldSweep(t);
                // Keep the drawn-back fist in frame even without the shoulder camera.
                double a=toRadians(c.tilt(partial)),snap=sin(PI*sweep);
                dx=(.075*pull-(.21+.64*cos(a))*sweep)*q;
                dy=(.19-.11*pull+.21*snap+.25*sweep+(.08*pull-.31*sweep)*sin(a))*q;
                dz=(-.16+.26*pull-.57*sweep-.19*snap)*q;
                twist=(12+9*pull-65*sweep-13*sin(a))*q;tilt=(-9*pull+25*sweep)*q;
            }else if(c.f.kind()==CLEAVE_SHOT){
                double cock=ease(0,4.2,t)*(1-ease(4.8,6.3,t));
                double throwX=ease(4.8,6.15,t)*(1-ease(7.3,12.6,t));
                dx=.16*cock-.39*throwX;dy=.29*cock+.13*throwX;dz=.22*cock-.51*throwX;
                twist=59*cock-32*throwX;tilt=16*cock-9*throwX;
            }else if(c.f.kind()==REND){
                int index=c.f.data()%10;
                boolean heavy=index==4;
                double sign=(index%2==0?1:-1);
                double extend=ease(0,1.82,t);
                double release=ease(heavy?3.94:3.09,heavy?9.1:c.f.data()>=10?5.96:7.59,t);
                double drive=extend*(1-release);
                double pull=sin(PI*extend)*(1-release);
                double recoil=flashHand(t-2.92,heavy?4.8:3.1);
                double a=toRadians(c.f.angle());
                double follow=sign*ease(1.6,4.3,t)*(1-release);
                double flick=flashHand(t-1.28,heavy?5.41:3.66);
                dx=.085*pull-.32*drive-.143*follow*abs(cos(a))+.059*recoil;
                dy=.184*drive+.092*pull-.101*follow*sin(a)+.069*recoil;
                dz=.11*pull-(heavy?.55:.41)*drive+.18*recoil;
                twist=sign*(12*pull-16*drive-13*flick+11*recoil);
                tilt=7*pull+10*drive-9*recoil;
            }
        }
        return new HandMotion(dx,dy,dz,twist,tilt);
    }
    public static boolean singleHand(){
        if(mc==null||mc.player==null||detached||!selected()||!GodWandConfig.CLIENT.bareHand||mc.player.isInvisible())return false;
        var c=poses.get(mc.player.getId());
        return c==null||c.f.kind()!=OPEN;
    }
    public static void animateHand(com.mojang.blaze3d.vertex.PoseStack stack,float partial){
        var c=poses.get(mc.player.getId());
        if(c==null)return;
        var m=handMotion(c,partial);
        int side=mc.player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        stack.translate(side*m.dx,m.dy,m.dz);
        stack.mulPose(Axis.ZP.rotationDegrees((float)(side*m.twist)));
        stack.mulPose(Axis.XP.rotationDegrees((float)m.tilt));
    }
    public static void hand(RenderHandEvent e){
        if(net.godwand.client.EaPortable.hidesHand()){
            e.setCanceled(true);
            if(e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND && mc.player!=null){
                var m=net.godwand.client.EaPortable.firstPersonArmMatrix(mc.player,e.getPartialTick());
                if(m!=null && mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer){
                    drawEaArm(e,renderer,mc.player.getMainArm()==HumanoidArm.RIGHT?1:-1,m);
                }
            }
            return;
        }
        if(detached||KiClient.smeared(mc.player)){e.setCanceled(true);return;}
        if(!selected()||!GodWandConfig.CLIENT.bareHand||mc.player.isInvisible())return;
        var c=poses.get(mc.player.getId());
        boolean shrine=c!=null&&c.f.kind()==OPEN;
        if(KiClient.castingWave() && !shrine){
            e.setCanceled(true);
            if(e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return;
            if(!(mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer arms))return;
            double gather=KiClient.wavePose(e.getPartialTick()), thrust=KiClient.thrust(e.getPartialTick());
            // Lift only the block light on the two palms as the charge builds.
            int block=Math.max(e.getPackedLight() & 240, (int)(15*gather)<<4);
            var palms=new RenderHandEvent(e.getHand(),e.getPoseStack(),e.getMultiBufferSource(),
                    (e.getPackedLight() & ~240) | block,e.getPartialTick());
            double draw=gather-thrust, pull=KiClient.wavePull(e.getPartialTick());
            for(int side : new int[]{-1,1}){
                double reach=side*(.055*draw+.219*pull);
                drawArm(palms,arms,side,-.17*gather-.091*draw+reach+side*.07*pull,.26*gather-.149*thrust-.09*draw-.19*pull-side*.039*draw,
                        -.24*gather-.17*thrust+.04*pull,9*draw+12*thrust-side*6*pull,5*gather);
            }
            return;
        }
        if(!shrine)return;
        if(e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND){
            if(shrine)e.setCanceled(true);
            return;
        }
        if(!(mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer))return;
        e.setCanceled(true);
        int s=mc.player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        var m=handMotion(c,e.getPartialTick());
        double dx=m.dx,dy=m.dy,dz=m.dz,twist=m.twist,tilt=m.tilt;
        if(shrine)drawArm(e,renderer,-s,dx,dy,dz,twist,tilt);
        drawArm(e,renderer,s,dx,dy,dz,twist,tilt);
    }
    private static void drawArm(RenderHandEvent e,net.minecraft.client.renderer.entity.player.PlayerRenderer renderer,
                                int s,double dx,double dy,double dz,double twist,double tilt){
        var stack=e.getPoseStack();
        stack.pushPose();
        stack.translate(s*(.57+dx),-.53+dy,-.68+dz);
        stack.mulPose(Axis.ZP.rotationDegrees((float)(s*twist)));
        stack.mulPose(Axis.XP.rotationDegrees((float)tilt));
        stack.mulPose(Axis.YP.rotationDegrees((float)(s*(45-12*dx))));
        stack.translate(-s,3.6,3.5);
        stack.mulPose(Axis.ZP.rotationDegrees(s*120));stack.mulPose(Axis.XP.rotationDegrees(200));
        stack.mulPose(Axis.YP.rotationDegrees(s*-135));stack.translate(s*5.6,0,0);
        if(s>0)renderer.renderRightHand(stack,e.getMultiBufferSource(),e.getPackedLight(),mc.player);
        else renderer.renderLeftHand(stack,e.getMultiBufferSource(),e.getPackedLight(),mc.player);
        stack.popPose();
    }
    private static void drawEaArm(RenderHandEvent e,net.minecraft.client.renderer.entity.player.PlayerRenderer renderer,
                                  int s,org.joml.Matrix4f m){
        var stack=e.getPoseStack();
        stack.pushPose();
        stack.last().pose().mul(m);
        stack.last().normal().mul(new org.joml.Matrix3f(m));
        if(s>0)renderer.renderRightHand(stack,e.getMultiBufferSource(),e.getPackedLight(),mc.player);
        else renderer.renderLeftHand(stack,e.getMultiBufferSource(),e.getPackedLight(),mc.player);
        stack.popPose();
    }
    private static boolean localLive(){
        return mc!=null&&mc.player!=null&&mc.level!=null&&world==mc.level&&mc.player.isAlive();
    }
    public static boolean isOpeningCameraActive(){
        if(!localLive()||!GodWandConfig.CLIENT.crimsonCutscene)return false;
        int id=mc.player.getId();
        Cue c=poses.get(id);
        Cue d=domains.get(id);
        if(c!=null&&c.f.kind()==OPEN&&d!=null&&d.close<0){
            double t=c.age(0);
            return t>=4.0&&t<ACTIVE;
        }
        if(c==null&&d!=null&&d.f.kind()==OPEN&&d.close<0){
            double t=d.age(0);
            boolean thirdField=t>=ACTIVE&&mc.options!=null&&!mc.options.getCameraType().isFirstPerson();
            return !thirdField&&t>=ACTIVE&&t<ACTIVE+48;
        }
        return false;
    }
    public static boolean isCleaveCameraActive(){
        if(!localLive()||!GodWandConfig.CLIENT.cleaveShoulder||mc.options==null||!mc.options.getCameraType().isFirstPerson())return false;
        Cue c=poses.get(mc.player.getId());
        return c!=null&&c.f.kind()==CLEAVE_SHOT&&c.age(0)>=0&&c.age(0)<15.4;
    }
    public static boolean escapeShoulder(){
        if(!isWorldSlashCameraActive())return false;
        skipShoulder=true;
        detached=false;
        lens=1;
        return true;
    }
    public static boolean isWorldSlashCameraActive(){
        if(skipShoulder||!localLive()||!GodWandConfig.CLIENT.crimsonShoulder)return false;
        int id=mc.player.getId();
        Cue c=poses.get(id);
        if(c==null)return false;
        if(c.f.kind()==CHARGE)return charges.containsKey(id)&&c.age(0)>=0&&c.age(0)<=185.0;
        if(c.f.kind()==RELEASE)return c.age(0)>=0&&c.age(0)<11.9;
        return false;
    }
    public static boolean isCameraHijacked(){
        return isOpeningCameraActive()||isCleaveCameraActive()||isWorldSlashCameraActive();
    }
    public static boolean isMovementLocked(){
        if(!localLive())return false;
        int id=mc.player.getId();
        Cue d=domains.get(id);
        return (d!=null&&d.close<0&&d.age(0)<ACTIVE)||charges.containsKey(id);
    }
    public static boolean isRotationLocked(){
        return isOpeningCameraActive();
    }
    public static boolean shouldHideFirstPersonBody(){
        return isCameraHijacked();
    }
    public static boolean hidesFirstPersonHand(){
        if(!localLive())return false;
        if(isCameraHijacked()||detached||KiClient.smeared(mc.player))return true;
        if(selected()&&GodWandConfig.CLIENT.bareHand&&!mc.player.isInvisible()){
            return poses.get(mc.player.getId())!=null||KiClient.castingWave();
        }
        return false;
    }
    public static boolean isHandSealActive(int entityId){
        if(mc!=null&&mc.level!=null&&world!=mc.level)return false;
        Cue c=poses.get(entityId);
        if(c==null||c.f.kind()!=OPEN)return false;
        Cue d=domains.get(entityId);
        if(d!=null&&d.close>=0)return false;
        double t=c.age(0);
        return t>=0.0&&t<ACTIVE;
    }
    public static net.godwand.api.client.GodWandClientApi.EntityCastState entityCastState(int id,float partialTick,boolean isLocal){
        if(mc!=null&&mc.level!=null&&world!=mc.level)return null;
        Cue c=poses.get(id);
        if(c==null)return null;
        double t=c.age(partialTick);
        if(t<0.0)t=0.0;
        var kind=c.f.kind();
        if(kind==OPEN){
            Cue d=domains.get(id);
            if((d!=null&&d.close>=0)||t>=ACTIVE)return null;
            int phase=t<17.0?0:(t<93.0?1:2);
            boolean cam=isLocal&&isOpeningCameraActive();
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.CRIMSON_SHRINE,
                    net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_OPEN,
                    phase,(float)t,true,cam);
        }
        if(kind==REND){
            int step=c.f.data()%10;
            double maxAge=step==4?11.0:9.0;
            if(t>maxAge)return null;
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.CRIMSON_SHRINE,
                    net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK,
                    0,(float)t,true,false);
        }
        if(kind==CLEAVE_SHOT){
            if(t>15.5)return null;
            boolean cam=isLocal&&isCleaveCameraActive();
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.CRIMSON_SHRINE,
                    net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK,
                    1,(float)t,true,cam);
        }
        if(kind==CHARGE){
            if(!charges.containsKey(id)||t>185.0)return null;
            boolean cam=isLocal&&isWorldSlashCameraActive();
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.CRIMSON_SHRINE,
                    net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK,
                    2,(float)t,true,cam);
        }
        if(kind==RELEASE){
            if(t>15.8)return null;
            boolean cam=isLocal&&isWorldSlashCameraActive();
            return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                    net.godwand.api.GodWandSkill.CRIMSON_SHRINE,
                    net.godwand.api.client.GodWandClientApi.CastPose.CRIMSON_SHRINE_ATTACK,
                    3,(float)t,true,cam);
        }
        return null;
    }
    public static net.godwand.api.client.GodWandClientApi.CameraPose activeCameraPose(float partialTick){
        View ki=KiClient.filmedFrom;
        if(ki!=null&&ki.detached()&&KiClient.cutscene())return new net.godwand.api.client.GodWandClientApi.CameraPose(ki.pos(),ki.yaw(),ki.pitch());
        if(!isCameraHijacked())return null;
        boolean prevDetached=detached;
        double prevLens=lens;
        CrimsonMotion prevMotion=motion;
        try{
            Vec3 eye=mc.player.getEyePosition(partialTick);
            View v=camera(mc.player,partialTick,eye,mc.player.getViewYRot(partialTick),mc.player.getViewXRot(partialTick),0f);
            return v!=null&&v.detached()?new net.godwand.api.client.GodWandClientApi.CameraPose(v.pos(),v.yaw(),v.pitch()):null;
        }finally{
            detached=prevDetached;
            lens=prevLens;
            motion=prevMotion;
        }
    }
    // Deterministic headless test helpers (package/test-only state inspection without needing a live GL window).
    public static void testReset(){
        reset();
    }
    public static void testSeed(Fx fx,int tick){
        frameTick=tick;
        Cue c=new Cue(fx);
        int id=fx.source();
        switch(fx.kind()){
            case OPEN -> {domains.put(id,c);poses.put(id,c);}
            case CHARGE -> {charges.put(id,c);poses.put(id,c);}
            case RELEASE -> {charges.remove(id);poses.put(id,c);}
            case REND,CLEAVE_SHOT -> poses.put(id,c);
            case CANCEL -> {charges.remove(id);poses.remove(id);detached=false;}
            case CLEAR -> {domains.remove(id);charges.remove(id);poses.remove(id);detached=false;}
            case CLOSE -> {var d=domains.get(id);if(d!=null&&d.close<0)d.close=tick;detached=false;}
            default -> {}
        }
    }
    public static void testAdvanceTick(int tick){
        frameTick=tick;
        charges.values().removeIf(c->c.age(0)>185);
        poses.values().removeIf(c->c.age(0)>switch(c.f.kind()){case OPEN -> ACTIVE-1; case CHARGE -> 185; default -> 16;});
        domains.values().removeIf(d->d.age(0)>d.f.end()+DISSOLVE||d.close>=0&&frameTick-d.close>=DISSOLVE);
    }
}
