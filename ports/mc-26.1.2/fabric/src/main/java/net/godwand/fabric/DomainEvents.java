package net.godwand.fabric;

import net.godwand.neoforge.DomainSkills;
import net.godwand.neoforge.crimson.CrimsonNet.*;
import net.godwand.neoforge.crimson.CrimsonServer;
import net.godwand.neoforge.voidsky.VoidDomain;
import net.godwand.neoforge.voidsky.VoidDomain.*;
import net.godwand.neoforge.voidsky.HorizonRoom;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.*;

public final class DomainEvents {
    /** Set by the client, which predicts hits too and would bounce a dodged arrow off the body. */
    public static java.util.function.Predicate<net.minecraft.world.entity.Entity> evading=e->false;
    public static boolean dodged(net.minecraft.world.entity.projectile.Projectile shot,net.minecraft.world.entity.Entity target){
        return shot.level().isClientSide()?evading.test(target)
            :target instanceof net.minecraft.server.level.ServerPlayer player&&net.godwand.skill.KiServer.miss(player,shot);
    }
    public interface Data { net.minecraft.nbt.CompoundTag godwand$domainData(); }
    static void install(){
        ServerLifecycleEvents.SERVER_STARTING.register(server->
            net.godwand.neoforge.crimson.CrimsonRules.loadProperties(net.fabricmc.loader.api.FabricLoader.getInstance()
                .getConfigDir().resolve("godwand-crimson-server.properties")));
        DomainSkills.data=entity->((Data)entity).godwand$domainData();
        DomainSkills.breakCheck=(level,pos,state,player)->
            PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level,player,pos,state,level.getBlockEntity(pos));
        net.godwand.skill.SkillAccess.domainSource(DomainSkills::mask);
        ServerTickEvents.END_SERVER_TICK.register(DomainSkills::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server->VoidDomain.stopping());
        ServerLifecycleEvents.SERVER_STOPPED.register(server->DomainSkills.stop());
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->DomainSkills.logout(handler.player));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->
            !CrimsonServer.damage(entity,source)&&!VoidDomain.attack(entity,source));
        PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->level.dimension()!=HorizonRoom.KEY);
        PayloadTypeRegistry.serverboundPlay().register(Input.ID,Input.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Cast.ID,Cast.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Fx.ID,Fx.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Sky.ID,Sky.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Stasis.ID,Stasis.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Input.ID,(i,c)->c.server().execute(()->CrimsonServer.input(c.player(),i.keys(),i.scroll())));
        ServerPlayNetworking.registerGlobalReceiver(Cast.ID,(x,c)->c.server().execute(()->VoidDomain.cast(c.player())));
    }
}
