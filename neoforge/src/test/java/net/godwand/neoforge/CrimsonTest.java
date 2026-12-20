package net.godwand.neoforge;

import net.godwand.item.GodWandItem;
import net.godwand.skill.SkillCooldownState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CrimsonTest {
    @Test void slotLayoutPreservesIceAndSeparatesRed(){
        assertEquals(11,GodWandItem.MODE_ICE_DOMAIN);
        assertEquals(12,GodWandItem.MODE_CRIMSON_SHRINE);
        assertEquals(14,GodWandItem.TOTAL_MODES);
        assertEquals(14,SkillCooldownState.RED_SLOT);
        var timers=new SkillCooldownState();
        timers.set(12,3600,3600,400);
        timers.set(SkillCooldownState.RED_SLOT,50,50,400);
        assertEquals(3549,timers.remaining(12,451));
        assertEquals(0,timers.remaining(SkillCooldownState.RED_SLOT,451));
    }
    @Test void localResourcesMatchManifest()throws Exception{
        try(var f=getClass().getResourceAsStream("/assets/godwand/crimson/formation_clips.json")){
            assertNotNull(f);
            var obj=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(f)).getAsJsonObject();
            var clips=obj.getAsJsonObject("clips");
            assertEquals(69,clips.getAsJsonObject("formation").getAsJsonArray("frames").size());
            assertEquals(27,clips.getAsJsonObject("despawn").getAsJsonArray("frames").size());
            var parts=obj.getAsJsonObject("parts");
            assertEquals(19,parts.size());
            for(var clip:clips.entrySet()){
                for(var frame:clip.getValue().getAsJsonObject().getAsJsonArray("frames")){
                    var keys=frame.getAsJsonObject().getAsJsonObject("parts");
                    assertEquals(parts.keySet(),keys.keySet());
                    for(var key:keys.entrySet()){
                        var pose=key.getValue().getAsJsonObject();
                        assertEquals(3,pose.getAsJsonArray("translation").size());
                        var q=pose.getAsJsonArray("left_rotation");
                        assertEquals(4,q.size());
                        double norm=0;
                        for(var v:q)norm+=v.getAsDouble()*v.getAsDouble();
                        assertEquals(1,norm,.00001);
                    }
                }
            }
            int count=0;
            for(var e:obj.getAsJsonObject("parts").entrySet()){
                assertEquals("godwand:crimson/"+e.getKey(),e.getValue().getAsString());
                try(var json=getClass().getResourceAsStream("/assets/godwand/crimson/"+e.getKey()+".json")){
                    assertNotNull(json);
                    var part=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(json)).getAsJsonObject();
                    assertEquals("godwand:crimson/bone_hill",part.getAsJsonObject("textures").get("atlas").getAsString());
                    count+=part.getAsJsonArray("elements").size();
                }
            }
            assertEquals(1273,count);
            assertNotNull(getClass().getResource("/assets/godwand/textures/crimson/bone_hill.png"));
        }
    }
}
