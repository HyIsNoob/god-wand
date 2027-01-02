package net.godwand.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkillWheelVisualTest {
    @Test void spritesAreSmallPixelArtWithTwelveDistinctSkillsAndThreeStates() throws Exception {
        try(var stream=getClass().getResourceAsStream("/assets/godwand/textures/gui/skill_wheel.png")) {
            assertNotNull(stream);
            var image=ImageIO.read(stream);
            assertEquals(480,image.getWidth());assertEquals(120,image.getHeight());
            Set<Integer> skills=new HashSet<>();
            for(int mode=0;mode<12;mode++) {
                skills.add(Arrays.hashCode(image.getRGB(mode*40+8,8,24,24,null,0,24)));
                assertEquals(0,image.getRGB(mode*40,0)>>>24,"Cut corners stay transparent");
                assertNotEquals(image.getRGB(mode*40+2,10),image.getRGB(mode*40+2,50));
                assertNotEquals(image.getRGB(mode*40+2,50),image.getRGB(mode*40+2,90));
                int opaque=0;
                for(int y=8;y<32;y++)for(int x=8;x<32;x++)if((image.getRGB(mode*40+x,y)>>>24)==255)opaque++;
                assertEquals(24*24,opaque,"Icon backing must remain readable over bright terrain");
            }
            assertEquals(12,skills.size());
        }
    }

    @Test void highlightedPixelSectorsMatchTheActualMouseHitAreasAndLeaveTheCenterClear() throws Exception {
        try(var stream=getClass().getResourceAsStream("/assets/godwand/textures/gui/skill_sectors.png")) {
            assertNotNull(stream);var image=ImageIO.read(stream);
            assertEquals(2464,image.getWidth());assertEquals(224,image.getHeight());
            for(int mode=0;mode<10;mode++) {
                int cells=0;
                assertEquals(0,image.getRGB(mode*224+112,112)>>>24);
                for(int y=0;y<224;y+=2)for(int x=0;x<224;x+=2) {
                    if((image.getRGB(mode*224+x,y)>>>24)==0)continue;
                    assertEquals(SkillWheelSelection.idAt(mode,16),SkillWheelSelection.modeAt(x-111,y-111));
                    double radius=Math.hypot(x-111,y-111);
                    assertTrue(radius>=48&&radius<=112);cells++;
                }
                assertTrue(cells>700,"Each skill must have a generous drag target");
            }
        }
    }

    @Test void wheelUsesTenUnscaledSpritesWithSeparateHoverSelectionAndBoundedCooldown() throws Exception {
        var context=mock(GuiGraphics.class);
        List<int[]> sprites=new ArrayList<>(),fills=new ArrayList<>(),layers=new ArrayList<>();
        doAnswer(call -> {
            int[] args=new int[8];
            for(int i=0;i<8;i++)args[i]=((Number)call.getArgument(i+1)).intValue();
            String path=call.getArgument(0).toString();
            assertTrue(path.equals("godwand:textures/gui/ea_wheel.png")||path.equals("godwand:textures/gui/ki_wheel.png")||path.equals("godwand:textures/gui/crimson_shrine_wheel.png")||path.equals("godwand:textures/gui/disintegration_wheel.png")||path.equals("godwand:textures/gui/skill_wheel.png")||path.equals("godwand:textures/gui/skill_sectors.png"));
            (path.endsWith("skill_sectors.png")?layers:sprites).add(args);return null;
        }).when(context).blit(any(ResourceLocation.class),anyInt(),anyInt(),anyFloat(),anyFloat(),anyInt(),anyInt(),anyInt(),anyInt());
        doAnswer(call -> {
            int[] args=new int[5];for(int i=0;i<5;i++)args[i]=call.getArgument(i);
            fills.add(args);return null;
        }).when(context).fill(anyInt(),anyInt(),anyInt(),anyInt(),anyInt());
        SkillWheelScreen.drawWheel(context,5,1,new float[]{0,.5f,0,0,0,1,0,0,0,0});
        int[][] positions=new int[10][2];
        for(int i=0;i<10;i++){double angle=-Math.PI/2+i*Math.PI*2/10;positions[i][0]=(int)Math.round(Math.cos(angle)*82)-20;positions[i][1]=(int)Math.round(Math.sin(angle)*82)-20;}
        assertEquals(10,sprites.size());
        assertEquals(2,layers.size());
        assertArrayEquals(new int[]{-112,-112,2240,0,224,224,2464,224},layers.get(0));
        assertArrayEquals(new int[]{-112,-112,224,0,224,224,2464,224},layers.get(1));
        for(int mode=0;mode<10;mode++) {
            int[] a=sprites.get(mode);
            assertArrayEquals(new int[]{positions[mode][0],positions[mode][1],mode*40,mode==1?80:mode==5?40:0,40,40,480,120},a);
        }
        assertEquals(4,fills.size(),"Each cooling skill needs its own bar");
        assertTrue(fills.stream().allMatch(a -> a[2]-a[0]<=28&&a[3]-a[1]<=3),"No opaque wheel plate or overflowing cooldown");
        sprites.clear();fills.clear();layers.clear();SkillWheelScreen.drawWheel(context,5,5,new float[]{0,.5f,0,0,0,.35f,0,0,0,0});
        Path path=Path.of("build/previews/skill-wheel-draws.json");Files.createDirectories(path.getParent());
        Files.writeString(path,new com.google.gson.Gson().toJson(Map.of("sprites",sprites,"fills",fills,"layers",layers)));
        // Ice, Purple, Shrine, Ea, Ki and Disintegration share the second page.
        sprites.clear();fills.clear();layers.clear();
        SkillWheelScreen.drawWheel(context,11,11,new float[]{0,0,0,0,0,0,0,0,0,0,0,.25f,0,0,0,0},0,1);
        assertEquals(2,layers.size());
        assertArrayEquals(new int[]{-112,-112,2240,0,224,224,2464,224},layers.get(0));
        assertArrayEquals(new int[]{-112,-112,0,0,224,224,2464,224},layers.get(1));
        assertEquals(6,sprites.size());
        assertArrayEquals(new int[]{positions[3][0],positions[3][1],0,0,40,40,40,120},sprites.get(3));
        assertArrayEquals(new int[]{positions[0][0],positions[0][1],440,80,40,40,480,120},sprites.get(0));
        assertArrayEquals(new int[]{positions[1][0],positions[1][1],320,0,40,40,480,120},sprites.get(1));
        assertArrayEquals(new int[]{positions[2][0],positions[2][1],0,0,40,40,40,120},sprites.get(2));
        assertArrayEquals(new int[]{positions[3][0],positions[3][1],0,0,40,40,40,120},sprites.get(3));
        assertArrayEquals(new int[]{positions[5][0],positions[5][1],0,0,40,40,40,120},sprites.get(5));
        assertEquals(2,fills.size());
    }
}
