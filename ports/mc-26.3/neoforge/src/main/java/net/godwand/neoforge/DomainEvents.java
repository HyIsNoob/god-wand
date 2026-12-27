package net.godwand.neoforge;

import net.godwand.neoforge.crimson.CrimsonNet.*;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.neoforge.voidsky.VoidDomain.*;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.*;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class DomainEvents {
    static void install(){
        CrimsonConfig.install();
        DomainSkills.data=net.minecraft.world.entity.Entity::getPersistentData;
        DomainSkills.breakCheck=(level,pos,state,player)->
            !NeoForge.EVENT_BUS.post(new BreakBlockEvent(level,pos,state,player)).isCanceled();
        net.godwand.skill.SkillAccess.domainSource(DomainSkills::mask);
        NeoForge.EVENT_BUS.register(DomainEvents.class);
    }
    static void register(PayloadRegistrar r){
        r.playToServer(Input.ID,Input.CODEC,(i,c)->c.enqueueWork(()->{
            if(c.player() instanceof ServerPlayer p)CrimsonServer.input(p,i.keys(),i.scroll());
        }));
        r.playToServer(Cast.ID,Cast.CODEC,(x,c)->c.enqueueWork(()->{
            if(c.player() instanceof ServerPlayer p)VoidDomain.cast(p);
        }));
        r.playToClient(Stasis.ID,Stasis.CODEC,(s,c)->c.enqueueWork(()->net.godwand.neoforge.client.voidsky.VoidClient.stasis(s.active())));
        r.versioned("duration-1").playToClient(Sky.ID,Sky.CODEC,(x,c)->c.enqueueWork(()->net.godwand.neoforge.client.voidsky.VoidClient.receive(x)));
        r.versioned("duration-1").playToClient(Fx.ID,Fx.CODEC,(x,c)->c.enqueueWork(()->net.godwand.neoforge.client.crimson.CrimsonClient.receive(x)));
    }
    @SubscribeEvent public static void post(ServerTickEvent.Post e){DomainSkills.tick(e.getServer());}
    @SubscribeEvent public static void stopping(ServerStoppingEvent e){VoidDomain.stopping();}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){DomainSkills.stop();}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer player)DomainSkills.logout(player);
    }
    /** Set by the client, which predicts hits too and would bounce a dodged arrow off the body. */
    public static java.util.function.Predicate<net.minecraft.world.entity.Entity> evading=e->false;
    @SubscribeEvent public static void projectile(ProjectileImpactEvent e){
        if(e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit
                &&(e.getProjectile().level().isClientSide()?evading.test(hit.getEntity())
                    :hit.getEntity() instanceof ServerPlayer player&&net.godwand.skill.KiServer.miss(player,e.getProjectile())))e.setCanceled(true);
    }
    @SubscribeEvent public static void damage(LivingIncomingDamageEvent e){
        if(CrimsonServer.damage(e.getEntity(),e.getSource())||VoidDomain.attack(e.getEntity(),e.getSource()))e.setCanceled(true);
    }
    @SubscribeEvent public static void impulse(LivingKnockBackEvent e){
        if(CrimsonServer.preventImpulse(e.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent public static void before(EntityTickEvent.Pre e){
        if(VoidDomain.before(e.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent public static void teleport(EntityTeleportEvent e){
        if(VoidDomain.locked(e.getEntity())||VoidDomain.blocked(e.getEntity(),e.getTarget()))e.setCanceled(true);
    }
    @SubscribeEvent public static void travel(EntityTravelToDimensionEvent e){
        if(HorizonRoom.denyTravel(e.getEntity(),e.getDimension()))e.setCanceled(true);
    }
    @SubscribeEvent public static void place(BlockEvent.EntityPlaceEvent e){
        if(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level&&level.dimension()==HorizonRoom.KEY)e.setCanceled(true);
    }
    @SubscribeEvent public static void breakBlock(BreakBlockEvent e){
        if(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level&&level.dimension()==HorizonRoom.KEY)e.setCanceled(true);
    }
}
