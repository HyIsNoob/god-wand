package net.godwand.forge;

import net.godwand.neoforge.DomainSkills;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.*;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

final class DomainEvents {
    static void install(){
        CrimsonConfig.install();
        DomainSkills.data=net.minecraft.world.entity.Entity::getPersistentData;
        DomainSkills.breakCheck=(level,pos,state,player)->
            !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,state,player));
        net.godwand.skill.SkillAccess.domainSource(DomainSkills::mask);
        MinecraftForge.EVENT_BUS.register(DomainEvents.class);
    }
    @SubscribeEvent public static void post(ServerTickEvent e){if(e.phase==net.minecraftforge.event.TickEvent.Phase.END)DomainSkills.tick(e.getServer());}
    @SubscribeEvent public static void stopping(ServerStoppingEvent e){VoidDomain.stopping();}
    @SubscribeEvent public static void projectile(net.minecraftforge.event.entity.ProjectileImpactEvent e){
        if(e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit
                &&hit.getEntity() instanceof net.minecraft.server.level.ServerPlayer player&&net.godwand.skill.KiServer.miss(player,e.getProjectile()))
            e.setImpactResult(net.minecraftforge.event.entity.ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){DomainSkills.stop();}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer player)DomainSkills.logout(player);
    }
    @SubscribeEvent public static void damage(LivingAttackEvent e){
        if(CrimsonServer.damage(e.getEntity(),e.getSource())||VoidDomain.attack(e.getEntity(),e.getSource()))e.setCanceled(true);
    }
    @SubscribeEvent public static void impulse(LivingKnockBackEvent e){
        if(CrimsonServer.preventImpulse(e.getEntity()))e.setCanceled(true);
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
    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent e){
        if(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level&&level.dimension()==HorizonRoom.KEY)e.setCanceled(true);
    }
}
