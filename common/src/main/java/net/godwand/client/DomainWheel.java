package net.godwand.client;

import net.godwand.item.GodWandItem;
import net.godwand.item.WandSkillLock;
import net.godwand.neoforge.DomainSkills;
import net.godwand.neoforge.client.crimson.CrimsonIcon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Keep original mode IDs for packets, atlas coordinates and independent cooldowns. */
final class DomainWheel {
    private static final ResourceLocation ART=ResourceLocation.fromNamespaceAndPath("godwand","textures/gui/skill_wheel.png");
    static void lock(GuiGraphics g,int x,int y){
        g.fill(x+5,y+5,x+35,y+35,0xb810111b);
        g.fill(x+13,y+9,x+27,y+20,0xffadb6c6);
        g.fill(x+16,y+12,x+24,y+20,0xff171927);
        g.fill(x+10,y+17,x+30,y+30,0xff848fa4);
        g.fill(x+10,y+17,x+30,y+19,0xffd6dce6);
        g.fill(x+18,y+21,x+22,y+25,0xff181b29);
        g.fill(x+19,y+24,x+21,y+28,0xff181b29);
    }
    static int at(ItemStack wand,double x,double y){
        int bits=net.godwand.skill.SkillAccess.clientDomain();
        if(bits==0||x*x+y*y<28*28)return -1;
        int id=Integer.bitCount(bits)==1||x>=0?Integer.numberOfTrailingZeros(bits):31-Integer.numberOfLeadingZeros(bits);
        return (WandSkillLock.disabledMask(wand)&(1<<id))==0?id:-1;
    }
    static void draw(GuiGraphics g,Font font,int width,int height,float scale,ItemStack wand,int hovered,Component key){
        int bits=net.godwand.skill.SkillAccess.clientDomain(),current=GodWandItem.getSkillMode(wand);
        int count=Integer.bitCount(bits);
        int highlight=net.godwand.skill.SkillAccess.clientDomain()==DomainSkills.HORIZON?0xff8bedff:0xffff7061;
        g.fill(0,0,width,height,0x3413091e);
        g.pose().pushPose();
        g.pose().translate(width*.5f,height*.5f,0);
        g.pose().scale(scale,scale,1);
        if(count==0)g.drawCenteredString(font,Component.literal("—"),0,-4,0xffffffff);
        while(bits!=0){
            int id=31-Integer.numberOfLeadingZeros(bits);
            bits&=~(1<<id);
            int x=count==1?0:bits==0?52:-52;
            if((WandSkillLock.disabledMask(wand)&(1<<id))!=0){lock(g,x-20,-20);continue;}
            int row=hovered==id?2:current==id?1:0;
            int tint=row==2?0xffffffff:row==1?highlight:0xffbfbac8;
            g.fill(x-48,-37,x+48,34,row==2?0xe0201c2c:0xc00b0b16);
            g.fill(x-48,33,x+48,34,tint);
            if(id==GodWandItem.MODE_CRIMSON_SHRINE)CrimsonIcon.draw(g,x-20,-32,row);
            else if(id==GodWandItem.MODE_KI)CrimsonIcon.drawKi(g,x-20,-32,row);
            else if(id==GodWandItem.MODE_DISINTEGRATION)net.godwand.neoforge.client.crimson.DisintegrationClient.drawIcon(g,x-20,-32,row);
            else g.blit(ART,x-20,-32,id*40f,row*40f,40,40,480,120);
            int remain=(int)Math.ceil(28*SkillCooldownClient.fraction(id));
            if(remain>0)g.fill(x-14,6,x-14+remain,8,0xffefa842);
            g.drawCenteredString(font,Component.translatable("skill.godwand."+id),x,16,tint);
        }
        g.drawCenteredString(font,Component.translatable("gui.godwand.release",key),0,45,0xffe0d5c8);
        g.pose().popPose();
    }
}
