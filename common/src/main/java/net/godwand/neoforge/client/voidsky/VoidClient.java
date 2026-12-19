package net.godwand.neoforge.client.voidsky;
import net.godwand.client.DomainEvents.*;

import java.util.*;
import net.godwand.client.PurpleCinematic;
import net.godwand.config.GodWandConfig;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.neoforge.voidsky.VoidDomain.Sky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import static java.lang.Math.*;
import static net.godwand.neoforge.voidsky.VoidDomain.*;

public final class VoidClient {
    private static final Minecraft mc=Minecraft.getInstance();
    private static final Map<Integer,Image> images=new HashMap<>();
    private static Object level;
    private static int clock,until;
    public static void stasis(boolean active){
        world();
        until=active?clock+25:0;
    }
    public static boolean heldStill(){
        return level==mc.level&&clock<until&&mc.player!=null&&mc.player.isAlive()&&!mc.player.isSpectator();
    }
    public static boolean stop(Entity p,Vec3 delta){
        if(p.isSpectator()||mc.level!=level||images.isEmpty())return false;
        for(var i:images.values())if(i.closed<0&&live((long)i.age(0),i.data.end())&&
            crosses(p.position(),p.position().add(delta),i.data.center()))return true;
        return false;
    }
    public static void movement(MovementInputUpdateEvent e){
        if(!heldStill()&&!net.godwand.neoforge.client.crimson.KiClient.frozen())return;
        var in=e.getInput();
        in.leftImpulse=in.forwardImpulse=0;
        in.up=in.down=in.left=in.right=in.jumping=in.shiftKeyDown=false;
    }
    private static boolean held,portrait,normalUse;
    private static final VoidSky sky=new VoidSky();
    private VoidClient(){}
    private static final class Image{
        final Sky data;
        final int born;
        int closed=-1;
        Image(Sky s){data=s;born=clock-s.age();}
        float age(float dt){return clock-born+dt;}
        float fade(float dt){
            return closed < 0 ? expiryOpacity(age(dt), data.end(), inRoom)
                    : 1-smooth((clock-closed+dt)/FADE);
        }
    }
    static float smooth(float k){k=max(0,min(1,k));return k*k*(3-2*k);}
    public static void reload(){sky.close();}
    public static void register(RegisterShadersEvent event){sky.register(event);}
    private static long transferUntil;
    private static long revealStart=-1;
    private static long lastRevealFrame,arrivalMillis;
    private static boolean arenaDrawn;
    // Start the opening wave only when a frame of the destination actually exists.
    static float entryVeil(){
        if(!inRoom)return 0;
        long now=net.minecraft.Util.getMillis();
        if(revealStart<0){
            if(now>=transferUntil)return 0;
            revealStart=lastRevealFrame=now;
            HorizonSound.arrive(true);
            arrivalMillis=0;
        }
        // Keep the first sky and water fronts visible through a slow chunk upload.
        arrivalMillis+=Math.clamp(now-lastRevealFrame,0L,48L);
        lastRevealFrame=now;
        return Math.max(0f,1-arrivalMillis/1000f);
    }
    public static boolean hideToasts(){
        long now=net.minecraft.Util.getMillis();
        return framing()||(inRoom&&(revealStart<0 ? now<transferUntil : now-revealStart<1150));
    }
    private static boolean revealing(){
        return inRoom&&revealStart>=0&&arrivalMillis<820 && net.minecraft.Util.getMillis()-revealStart<1800;
    }
    // Camera impulses follow the same presentation clock as the expanding shell.
    public static void arrivalShake(ViewportEvent e){
        if(!inRoom || revealStart<0 || arrivalMillis>=960 || mc.level!=level)return;
        double t=arrivalMillis*.001;
        double hit=max(0.,t-.075), seal=max(0.,t-.545);
        double envelope=(1.-smooth((float)((t-.72)/.24)))*GodWandConfig.CLIENT.cameraShake;
        double kick=envelope*(sin(hit*43)*exp(-hit*8)+.58*sin(seal*50)*exp(-seal*10));
        double rumble=envelope*sin(PI*min(1.,t/.83));
        e.setPitch(e.getPitch()+(float)(-2.45*kick+.32*rumble*sin(t*91)));
        e.setYaw(e.getYaw()+(float)(.38*rumble*sin(t*67)+.7*kick));
        e.setRoll(e.getRoll()+(float)(.85*kick+.19*rumble*cos(t*82)));
    }
    static void skyDrawn(){arenaDrawn=inRoom;}
    private static RenderLevelStageEvent pending;
    private static boolean composited;
    private record Burst(net.minecraft.world.phys.Vec3 center,int start){}
    private static final List<Burst> bursts=new ArrayList<>();
    public static void beginFrame(){net.godwand.neoforge.client.crimson.CrimsonClient.beginFrame();arenaDrawn=false;pending=null;composited=false;}
    public static void composite(){
        composited=true;
        var frame=pending;
        pending=null;
        if(frame==null||mc.level!=level||mc.player==null)return;
        mc.getMainRenderTarget().bindWrite(true);
        render(frame,false,true);
    }
    private static boolean inRoom;
    private static void world(){
        if(level!=mc.level&&mc.level!=null){
            boolean next=mc.level.dimension()==net.godwand.neoforge.voidsky.HorizonRoom.KEY;
            if(next!=inRoom)transferUntil=net.minecraft.Util.getMillis()+2500L;
            revealStart=-1;
            inRoom=next;
        }
        if(level!=mc.level){HorizonSound.reset();level=mc.level;images.clear();bursts.clear();pending=null;portrait=held=normalUse=false;clock=until=0;}
    }
    public static void disconnect(){
        if(mc!=null)HorizonSound.reset();
        inRoom=false;transferUntil=0;revealStart=-1;
        level=null;images.clear();bursts.clear();pending=null;portrait=held=normalUse=false;clock=until=0;
        net.godwand.neoforge.client.crimson.CrimsonClient.disconnect();
        net.godwand.skill.SkillAccess.receive(null);
    }
    // Minecraft renders once before assigning mc.level. Select the screen from
    // the dimension pair and keep vanilla tick, readiness and timeout behavior.
    public static final class Crossing extends net.minecraft.client.gui.screens.ReceivingLevelScreen{
        final boolean entering;
        final long start=net.minecraft.Util.getMillis();
        public Crossing(java.util.function.BooleanSupplier ready,Reason reason,boolean entering){
            super(ready,reason);this.entering=entering;
        }
        @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float dt){
            long elapsed=net.minecraft.Util.getMillis()-start;
            if(elapsed>5000){super.render(g,x,y,dt);return;}
            if(entering&&arenaDrawn&&inRoom)return;
            if(entering&&GodWandConfig.CLIENT.postEffects){
                g.flush();
                if(sky.crossing())return;
            }
            int color=!entering&&GodWandConfig.CLIENT.impactFrames?0xffedfaff:0xff030712;
            g.fill(0,0,width,height,color);
        }
    }
    public static boolean intercept(){
        world();
        if(mc.player==null||mc.screen!=null||mc.player.isSpectator()||!selected(mc.player))return false;
        if(!net.godwand.skill.SkillAccess.request(mc.player,net.godwand.item.GodWandItem.MODE_BLUE_RED))return true;
        if(held)return true;
        if(normalUse)return false;
        if(!mc.player.isShiftKeyDown()&&!mc.options.keyShift.isDown()){
            normalUse=true;
            return false;
        }
        held=true;
        if(!mc.player.isUsingItem()&&!PurpleCinematic.active())net.godwand.platform.Services.NETWORK.sendToServer(new Cast());
        return true;
    }
    public static void receive(Sky s){
        world();
        if(level==null)return;
        var image=images.get(s.owner());
        if(s.age()<0){
            HorizonSound.cancel(s.owner());
            images.remove(s.owner());
            if(s.age()==-2&&!inRoom&&mc.player!=null&&mc.player.distanceToSqr(s.center())<192*192){
                if(bursts.size()>=6)bursts.remove(0);
                HorizonSound.shatter(s.center());
                bursts.add(new Burst(s.center(),clock));
            }
        }else if(s.age()==0||image==null||image.closed>=0||abs(image.age(0)-s.age())>6){
            if(!inRoom&&s.age()==0)HorizonSound.open(s.owner(),s.center());
            // Match universe()'s pole once at arrival. Never steer during gameplay.
            if(inRoom&&image==null&&s.age()==OPEN&&mc.player!=null&&s.owner()==mc.player.getId()
                    &&GodWandConfig.CLIENT.purpleCutscene&&GodWandConfig.CLIENT.postEffects){
                var player=mc.player;
                float yaw=(float)toDegrees(atan2(-s.axis().x,s.axis().z)+atan(.326));
                float pitch=(float)-toDegrees(atan2(.253,hypot(1.,.326)));
                player.setYRot(yaw);player.yRotO=yaw;
                player.setXRot(pitch);player.xRotO=pitch;
                player.yHeadRot=player.yHeadRotO=player.yBodyRot=player.yBodyRotO=yaw;
            }
            images.put(s.owner(),new Image(s));
        }
    }
    public static void tick(){
        world();
        if(!mc.options.keyUse.isDown())held=normalUse=false;
        if(level==null||mc.isPaused())return;
        clock++;
        if(mc.player!=null){
            for(var i:images.values()){
                int age=clock-i.born;
                if(i.closed<0&&age<i.data.end()&&(inRoom||age<OPEN)&&inside(mc.player.position(),i.data.center()))
                    net.godwand.neoforge.client.DomainMusic.request(true,i.data.owner(),age,inRoom);
            }
        }
        // Without the sky shader there is no reveal frame. Start ambience on the room sync.
        if(inRoom&&!images.isEmpty()&&revealStart<0&&(!GodWandConfig.CLIENT.postEffects||
                net.minecraft.Util.getMillis()>=transferUntil))HorizonSound.arrive(false);
        bursts.removeIf(b->clock-b.start>=VoidGlass.LIFE);
        // Visible even on the no-post path. Each player simulates the sparks locally.
        if(!images.isEmpty()&&mc.player!=null){
            boolean lite=GodWandConfig.CLIENT.liteVfx;
            for(var i:images.values()){
                if(i.closed>=0||i.age(0)<OPEN||i.age(0)>=i.data.end()||!inside(mc.player.position(),i.data.center()))continue;
                var rand=mc.level.random;
                Vec3 eye=mc.player.getEyePosition();
                for(int j=0;j<(lite?1:3);j++){
                    double a=rand.nextDouble()*2*PI,dist=3+rand.nextDouble()*15;
                    Vec3 p=eye.add(cos(a)*dist,rand.nextDouble()*8-1.5,sin(a)*dist);
                    if(inside(p,i.data.center()))mc.level.addParticle(j==0?net.minecraft.core.particles.ParticleTypes.END_ROD:
                        net.minecraft.core.particles.ParticleTypes.WHITE_ASH,p.x,p.y,p.z,-.013*sin(a),.019,.013*cos(a));
                }
                break;
            }
        }
        images.values().removeIf(i->i.fade(0)<=0);
        if(mc.player!=null&&!mc.player.isAlive()){
            images.remove(mc.player.getId());
            portrait=false;
        }
        if(mc.level!=null){
            images.entrySet().removeIf(e->{var ent=mc.level.getEntity(e.getKey());return ent!=null&&!ent.isAlive();});
        }
    }
    public static Vec3 openingAxis(int id){
        var image=images.get(id);
        return level==mc.level&&image!=null&&image.closed<0&&image.age(0)<OPEN?image.data.axis():null;
    }
    private static Image own(){
        return mc.player==null?null:images.get(mc.player.getId());
    }
    public record View(Vec3 pos,float yaw,float pitch,float roll){}
    public static View portrait(Entity entity,float dt){
        portrait=false;
        Image i=own();
        if(i==null||entity!=mc.player||i.closed>=0||!GodWandConfig.CLIENT.purpleCutscene||PurpleCinematic.active())return null;
        float t=i.age(dt);
        if(t<4||t>=OPEN-2)return null;
        // The camera first follows the raised wrist, then rolls out along the stream.
        var cfg=GodWandConfig.CLIENT;
        float yaw=entity.getViewYRot(dt);
        Vec3 f=Vec3.directionFromRotation(0,yaw),side=new Vec3(-f.z,0,f.x),eye=entity.getEyePosition(dt);
        double hand=smooth((t-4)/17),face=smooth((t-16)/18),widen=smooth((t-33)/25);
        // Pan from the front, never orbit behind the player. Keep travelling down
        // the cast axis. The shader continues the flight past obstructing blocks.
        double turn=smooth((t-56)/27),flight=max(0.,(t-78)/32.);
        double angle=-.22+.26*hand+.18*smooth((t-6)/56);
        double surge=smooth((t-49)/6)-smooth((t-55)/15);
        double radius=1.71-.46*hand-.30*face+1.91*widen+.32*surge+1.95*turn;
        Vec3 offset=f.scale(radius*cos(angle)+.008*t+6.65*flight*flight*flight)
            .add(side.scale(radius*sin(angle)*(1-turn)))
            .add(0,-.33+.34*hand+.07*face-.75*widen+.52*turn,0);
        var hit=mc.level.clip(new ClipContext(eye,eye.add(offset),ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,entity));
        if(hit.getType()!=HitResult.Type.MISS){
            double room=eye.distanceTo(hit.getLocation())-.16;
            if(room<.61)return null;
            offset=offset.normalize().scale(room);
        }
        Vec3 pos=eye.add(offset);
        Vec3 d=eye.add(0,-.23+.16*hand+.046*face-.52*widen,0)
            .add(side.scale(.14*(1-hand))).subtract(pos);
        double lead=sin(PI*turn);
        double pan=yaw+(180+net.minecraft.util.Mth.wrapDegrees(toDegrees(atan2(-d.x,d.z))-yaw-180))*(1-turn);
        double tilt=-toDegrees(atan2(d.y,d.horizontalDistance()))*(1-turn)-5*lead;
        double rush=smooth((t-91)/13);
        double drive=(1+ rush*(.73+.54*sin(t*1.21)*sin(t*1.21)))*cfg.cameraShake*smooth((t-43)/10)*(1-smooth((t-104)/6));
        double kick=impulse(t-52)+.63*impulse(t-61)+.88*impulse(t-74)+1.12*impulse(t-85)+.76*impulse(t-95)+2.12*impulse(t-102);
        double beat=.45*sin(t*1.69)+.31*sin(t*2.76+.5)+1.9*kick;
        double bank=-6.3*lead+1.53*sin(PI*widen)-.72*sin(PI*face);
        shotPos=pos;shotEye=eye;shotFeet=entity.getPosition(dt);
        portrait=true;
        return new View(pos,(float)(pan+drive*beat*.68),
            (float)(tilt+drive*(.46*sin(2.13*t)+.23*sin(1.29*t)-2.37*kick)),
            (float)(bank+drive*beat*.97));
    }
    private static Vec3 shotPos,shotEye,shotFeet;
    // Directed close-up only: skip entities between the cinematic camera and the caster, so a mob in
    // front (or a surrounding crowd) cannot hide the face and the raised arm. Gameplay view is untouched.
    public static boolean hidesFromPortrait(Entity e){
        var p=mc.player;
        if(!portrait||p==null||shotPos==null||e==p||e.level()!=p.level()||p.hasPassenger(e)||e.hasPassenger(p))return false;
        var box=e.getBoundingBox().inflate(.25);
        if(box.contains(shotPos))return true;
        Vec3 side=new Vec3(shotEye.z-shotPos.z,0,shotPos.x-shotEye.x).normalize().scale(.45);
        Vec3 mid=shotFeet.add(shotEye).scale(.5);
        for(Vec3 to:new Vec3[]{shotEye.add(0,.25,0),mid,shotFeet,mid.add(side),mid.subtract(side)})
            if(box.clip(shotPos,to).isPresent())return true;
        return false;
    }
    private static double impulse(double ticks){
        return ticks<0?0:sin(ticks*1.54)*exp(-ticks*.28);
    }
    public static void pose(PlayerModel<?> model,LivingEntity actor,float dt){
        var i=images.get(actor.getId());
        if(i==null||i.closed>=0||i.age(dt)>OPEN||PurpleCinematic.active())return;
        if(net.godwand.api.client.GodWandClientApi.shouldSuppressVanillaPose(actor))return;
        float k=smooth((i.age(dt)-3)/13)*(1-smooth((i.age(dt)-78)/24));
        boolean right=actor.getMainArm()==HumanoidArm.RIGHT;
        var arm=right?model.rightArm:model.leftArm;
        arm.xRot+=(-1.805f-arm.xRot)*k;
        arm.yRot+=((right?-.53f:.53f)-arm.yRot)*k;
        arm.zRot*=1-k;
        (right?model.rightSleeve:model.leftSleeve).copyFrom(arm);
    }
    // Compose against terrain depth before God Wand renders translucent abilities.
    // A late full-screen replacement would erase spells over the sky and reflected floor.
    public static void draw(RenderLevelStageEvent e){
        // During the isolated portrait the shader replaces all scenery. Discard
        // cutout depth before drawing the actor so grass cannot mask the boots.
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS && portrait
                && mc.player!=null && level==mc.level && framing() && GodWandConfig.CLIENT.postEffects){
            sky.preparePortrait();
        }
        boolean early=e.getStage()==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        boolean late=e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        boolean particles=e.getStage()==RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if(!early&&!late&&!particles)return;
        if(mc.player==null||(images.isEmpty()&&bursts.isEmpty())||level!=mc.level||PurpleCinematic.active())return;
        if(net.godwand.client.BlueRedRenderer.shaderPackDeferred()){
            // Some loaders dispatch both stages before Iris finishes. Only the final hook drains the frame.
            if(!composited)pending=e;
            return;
        }
        // Fabulous finishes its transparency composite after the translucent stage.
        // Draw at level end while entity depth is still available, before the hand pass.
        if(net.minecraft.client.Minecraft.useShaderTransparency()){
            if(late)render(e,false,true);
            return;
        }
        if(!particles)render(e,early,false);
    }
    // The timer can reach zero before the server's dimension change arrives.
    static float expiryOpacity(float age,int end,boolean pocket){
        return pocket ? 1f : 1-smooth((age-end)/FADE);
    }

    private static void render(RenderLevelStageEvent e,boolean early,boolean deferred){
        if(!early&&!bursts.isEmpty()){
            float partial=e.partial();
            for(var burst:bursts)VoidGlass.draw(e,burst.center,clock-burst.start+partial);
        }
        float dt=e.partial();
        Image nearest=null;
        double best=Double.MAX_VALUE;
        for(var i:images.values()){
            double distance=i.data.center().distanceTo(mc.player.position());
            if(distance<best){best=distance;nearest=i;}
        }
        var me=own();
        if(me!=null&&me.closed<0){nearest=me;best=me.data.center().distanceTo(mc.player.position());}
        if(nearest==null||best>=192)return;
        float t=nearest.age(dt);
        // Keep the opaque outer shell and directed portrait late, so particles behind
        // the barrier cannot leak through. Only the live interior is a background pass.
        boolean inner=inside(mc.player.position(),nearest.data.center());
        boolean movie=nearest==me&&GodWandConfig.CLIENT.purpleCutscene&&nearest.closed<0;
        if(!deferred&&early!=(inner&&!(movie&&t<OPEN-2)))return;
        float weight=nearest.fade(dt)*(1-smooth((float)(best-160)/32));
        if(weight>0)sky.render(e,nearest.data,t,weight,movie,movie&&portrait);
    }
    /** The pocket has its own sky and should never inherit the Overworld's cloud layer. */
    public static boolean hidesWorldClouds() {
        return GodWandConfig.CLIENT.postEffects && mc.level != null && mc.player != null
                && mc.level.dimension() == net.godwand.neoforge.voidsky.HorizonRoom.KEY;
    }

    public static boolean present(){return !images.isEmpty();}
    public static float signal(int id,float dt){
        var image=images.get(id);
        return image!=null&&image.closed<0&&level==mc.level?image.age(dt):-1;
    }
    public static boolean framing(){
        var i=own();
        return i!=null&&i.closed<0&&i.age(0)<OPEN+2&&GodWandConfig.CLIENT.purpleCutscene&&!PurpleCinematic.active();
    }
    public static void hand(RenderHandEvent e){
        if(framing()||revealing())e.setCanceled(true);
    }
    public static void hud(Cancel e){
        if(framing()||revealing())e.setCanceled(true);
    }
    public static void counter(net.minecraft.client.gui.GuiGraphics graphics){
        if(heldStill()&&!mc.options.hideGui&&GodWandConfig.CLIENT.skillHud){
            var gui=graphics;
            gui.drawCenteredString(mc.font,Component.literal("\u2726  Stasis"),gui.guiWidth()/2,19,0xffb5ecff);
        }
        var i=own();
        if(i==null&&mc.player!=null&&selected(mc.player)&&!mc.options.hideGui&&GodWandConfig.CLIENT.skillHud&&!PurpleCinematic.active()){
            int cd=net.godwand.client.SkillCooldownClient.remaining(net.godwand.skill.SkillCooldownState.HORIZON_SLOT);
            if(cd>0)graphics.drawString(mc.font,"Event Horizon  "+((cd+19)/20)+"s",7,graphics.guiHeight()-74,0xff99deff);
        }
        if(i==null||i.closed>=0||i.age(0)>=i.data.end()||mc.options.hideGui||!GodWandConfig.CLIENT.skillHud||framing()||PurpleCinematic.active())return;
        var g=graphics;
        int left=(i.data.end()-max(OPEN,(int)i.age(0))+19)/20;
        g.drawCenteredString(mc.font,Component.literal("\u2726  Event Horizon  "+left+"s"),g.guiWidth()/2,19,0xff9feaff);
    }
    public static void hint(ItemTooltipEvent e){
        var stack=e.getItemStack();
        if(stack.getItem() instanceof net.godwand.item.GodWandItem&&net.godwand.item.GodWandItem.getSkillMode(stack)==8)
            e.getToolTip().add(Component.literal("\u00A7bShift + RMB  \u00A7fEvent Horizon"));
    }
    private static boolean localLive(){
        return mc!=null&&mc.player!=null&&mc.level!=null&&level==mc.level&&mc.player.isAlive();
    }
    public static boolean isCameraHijacked(){
        if(!localLive())return false;
        Image i=own();
        if(i==null||i.closed>=0||!GodWandConfig.CLIENT.purpleCutscene||PurpleCinematic.active())return false;
        float t=i.age(0);
        return t>=4f&&t<OPEN-2;
    }
    public static boolean isMovementLocked(){
        if(!localLive())return false;
        if(heldStill())return true;
        Image i=own();
        return i!=null&&i.closed<0&&i.age(0)<OPEN;
    }
    public static boolean isRotationLocked(){
        return isCameraHijacked()||heldStill();
    }
    public static boolean shouldHideFirstPersonBody(){
        return isCameraHijacked()||revealing();
    }
    public static boolean hidesFirstPersonHand(){
        if(mc==null||mc.player==null||mc.level==null||level!=mc.level)return false;
        return framing()||revealing();
    }
    public static boolean isHandSealActive(int entityId){
        if(mc!=null&&mc.level!=null&&level!=mc.level)return false;
        Image i=images.get(entityId);
        if(i==null||i.closed>=0||PurpleCinematic.active())return false;
        float t=i.age(0);
        return t>=0f&&t<OPEN;
    }
    public static net.godwand.api.client.GodWandClientApi.EntityCastState entityCastState(int id,float partialTick,boolean isLocal){
        if(mc!=null&&mc.level!=null&&level!=mc.level)return null;
        Image i=images.get(id);
        if(i==null||i.closed>=0||PurpleCinematic.active())return null;
        float t=i.age(partialTick);
        if(t<0f||t>=OPEN)return null;
        int phase=t<16f?0:(t<78f?1:2);
        boolean cam=isLocal&&isCameraHijacked();
        return new net.godwand.api.client.GodWandClientApi.EntityCastState(
                net.godwand.api.GodWandSkill.PURPLE,
                net.godwand.api.client.GodWandClientApi.CastPose.EVENT_HORIZON_OPEN,
                phase,t,true,cam);
    }
    public static net.godwand.api.client.GodWandClientApi.CameraPose activeCameraPose(float partialTick){
        if(!isCameraHijacked())return null;
        boolean prevPortrait=portrait;
        try{
            View v=portrait(mc.player,partialTick);
            return v==null?null:new net.godwand.api.client.GodWandClientApi.CameraPose(v.pos(),v.yaw(),v.pitch());
        }finally{
            portrait=prevPortrait;
        }
    }
    // Deterministic headless test helpers.
    public static void testReset(){
        level=null;inRoom=false;transferUntil=0;revealStart=-1;
        images.clear();bursts.clear();pending=null;portrait=held=normalUse=false;clock=until=0;
    }
    public static void testSeed(Sky skyPacket,int tick){
        clock=tick;
        if(skyPacket.age()<0)images.remove(skyPacket.owner());
        else images.put(skyPacket.owner(),new Image(skyPacket));
    }
    public static void testAdvanceTick(int tick){
        clock=tick;
        images.values().removeIf(i->i.fade(0)<=0);
    }
}
