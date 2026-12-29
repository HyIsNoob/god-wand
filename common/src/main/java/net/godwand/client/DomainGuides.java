package net.godwand.client;

import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.godwand.neoforge.DomainSkills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public final class DomainGuides {
    private static String label(String id){
        return Component.translatable("guide.godwand."+id).getString();
    }
    private static void box(GuiGraphics g,Minecraft mc,int clearance,String[][] rows){
        int keys=0,desc=0;
        for(var row:rows){
            keys=Math.max(keys,mc.font.width(row[0]));
            desc=Math.max(desc,mc.font.width(row[1]));
        }
        // Match BlockDominionHud's scale/padding. Reserve the hotbar, offhand and survival hearts.
        int free=g.guiWidth()/2-94-(mc.player.getOffhandItem().isEmpty()?0:30);
        if((keys+desc+20)*.66f>free)
            clearance=Math.max(clearance,mc.gameMode.canHurtPlayer()?53:25);
        g.pose().pushPose();
        g.pose().translate(0,-clearance,0);
        BlockDominionHud.drawGuideBox(g,mc,rows);
        g.pose().popPose();
    }
    public static void draw(GuiGraphics g,Minecraft mc,int clearance){
        if(!GodWandConfig.CLIENT.dominionGuide||mc.player.isSpectator()||IceDomainCinematic.active()
            ||AtomicCinematic.active()||FugaCinematic.active()||SilentGateCinematic.active()
            ||SwordRainCinematic.active()||SwordRainCinematic.quietHud())return;
        var stack=mc.player.getMainHandItem();
        if(!(stack.getItem() instanceof GodWandItem))return;
        int mode=GodWandItem.getSkillMode(stack);
        if(!net.godwand.skill.SkillAccess.allows(mc.player,mode))return;
        if(mode==GodWandItem.MODE_ICE_DOMAIN){
            String[] toggle={"§bShift + RMB",label("ice")};
            box(g,mc,0,IceDomainCinematic.ownDomainLive()?new String[][]{
                {"§bLMB",Component.translatable("skill.godwand.ice_dive").getString()},
                {"§3"+label("hold")+" RMB",label("aura")},
                {"§fRMB + LMB",label("slash")},toggle
            }:new String[][]{toggle});
        }else if(mode==GodWandItem.MODE_CRIMSON_SHRINE){
            box(g,mc,clearance,new String[][]{
                {"§c"+label("hold")+" RMB",label("rend")},
                {"§fLMB",label("cleave")},
                {"§d"+label("hold")+" LMB + RMB",label("world")},
                {"§6Shift + RMB",label("shrine")}
            });
        }else if(mode==GodWandItem.MODE_DISINTEGRATION){
            boolean aiming=net.godwand.neoforge.client.crimson.DisintegrationClient.localAiming();
            box(g,mc,clearance,aiming?new String[][]{
                {"§6RMB",label("disintegration.fire")}
            }:new String[][]{
                {"§6RMB",label("disintegration.aim")}
            });
        }else if(mode==GodWandItem.MODE_KI){
            int now=net.godwand.neoforge.client.crimson.KiClient.guide();
            String[] step={"§b"+label("hold")+" LMB",label("ki.step")},wave={"§3"+label("hold")+" RMB",label("ki.wave")},
                sphere={"§9Shift + RMB",label("ki.sphere")},sense={"§fLMB + RMB",label(now==2?"ki.off":"ki.sense")};
            if(now==3)box(g,mc,clearance,new String[][]{
                {"§bW + Ctrl",label("ki.boost")},
                {"§9W + Ctrl ↓",label("ki.dive")},
                {"§3Space / Shift",label("ki.height")},
                {"§f2x Space",label("ki.land")}
            });
            else if(now==2)box(g,mc,clearance,new String[][]{step,wave,sphere,{"§b2x Space",label("ki.fly")},sense});
            else if(now==1)box(g,mc,clearance,new String[][]{step,wave,sense,sphere});
        }
    }
}
