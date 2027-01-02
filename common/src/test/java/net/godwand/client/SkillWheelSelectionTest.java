package net.godwand.client;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SkillWheelSelectionTest {
 private static final int[] ORDER={0,1,2,4,3,5,6,7,10,9,11,8,12,13,14,15};
 @Test void tenCentersAndTheirBoundariesStaySelectable() {
  for(int mode=0;mode<10;mode++) {
   double a=-Math.PI/2+mode*Math.PI*2/10;
   assertEquals(ORDER[mode],SkillWheelSelection.modeAt(Math.cos(a)*80,Math.sin(a)*80));
   assertEquals(ORDER[mode],SkillWheelSelection.modeAt(Math.cos(a)*800,Math.sin(a)*800));
   for(double edge:new double[]{-.29,.29})assertEquals(ORDER[mode],SkillWheelSelection.modeAt(Math.cos(a+edge)*80,Math.sin(a+edge)*80));
  }
 }
 @Test void centerKeepsCurrentSkillAndTopSeamStaysValid() {
  assertEquals(-1,SkillWheelSelection.modeAt(0,0));assertEquals(-1,SkillWheelSelection.modeAt(30,30));
  assertEquals(1,SkillWheelSelection.modeAt(80*Math.sin(Math.PI/5),-80*Math.cos(Math.PI/5)));
  assertEquals(0,SkillWheelSelection.modeAt(0,-48));assertEquals(0,SkillWheelSelection.modeAt(-.01,-80));
 }
 @Test void paginationSplitsTenPerPageAndLeavesEmptyPageTwoSlotsUnselectable() {
  assertEquals(1,SkillWheelSelection.pageCount(10));
  assertEquals(2,SkillWheelSelection.pageCount(11));
  assertEquals(2,SkillWheelSelection.pageCount(20));
  assertEquals(3,SkillWheelSelection.pageCount(21));
  assertEquals(0,SkillWheelSelection.pageOf(0));
  assertEquals(0,SkillWheelSelection.pageOf(9));
  assertEquals(0,SkillWheelSelection.pageOf(10));
  for(int i=0;i<ORDER.length;i++){
   assertEquals(i/10,SkillWheelSelection.pageOf(ORDER[i]));
   double a=-Math.PI/2+i*Math.PI/5;
   assertEquals(ORDER[i],SkillWheelSelection.modeAt(Math.cos(a)*80,Math.sin(a)*80,i/10));
  }
  assertEquals(1,SkillWheelSelection.stepPage(0,1,11));
  assertEquals(0,SkillWheelSelection.stepPage(1,1,11));
  assertEquals(1,SkillWheelSelection.stepPage(0,-1,11));
  // With 11 skills, skill 10 sits at slot 0 (12 o'clock) on page 2 and slots 1..9 are empty.
  assertEquals(10,SkillWheelSelection.modeAt(0,-80,1,11));
  for(int slot=1;slot<10;slot++) {
   double a=-Math.PI/2+slot*Math.PI*2/10;
   assertEquals(-1,SkillWheelSelection.modeAt(Math.cos(a)*80,Math.sin(a)*80,1,11));
  }
  // Center page arrows sit cleanly inside the deadzone (r < 48).
  assertEquals(-1,SkillWheelSelection.pageArrowAt(-26,12));
  assertEquals(1,SkillWheelSelection.pageArrowAt(26,12));
  assertEquals(0,SkillWheelSelection.pageArrowAt(0,12));
  assertEquals(-1,SkillWheelSelection.slotAt(-38,22));
  assertEquals(-1,SkillWheelSelection.slotAt(38,22));
 }
 @Test void cycleWrapsAndSkipsDisabledSkills() {
  for(int i=0;i<ORDER.length;i++){
   assertEquals(ORDER[(i+1)%ORDER.length],SkillWheelSelection.cycle(ORDER[i],1,0));
   assertEquals(ORDER[(i+ORDER.length-1)%ORDER.length],SkillWheelSelection.cycle(ORDER[i],-1,0));
  }
  assertEquals(2,SkillWheelSelection.cycle(0,2,0));
  assertEquals(4,SkillWheelSelection.cycle(0,1,0b110));
  assertEquals(0,SkillWheelSelection.cycle(4,-1,0b110));
  assertEquals(1,SkillWheelSelection.cycle(7,1,0b1111111110000001));
  assertEquals(4,SkillWheelSelection.cycle(4,1,~(1<<4)));
  assertEquals(4,SkillWheelSelection.cycle(4,-3,~(1<<4)));
  assertEquals(5,SkillWheelSelection.cycle(4,1,~(1<<5)));
  assertEquals(5,SkillWheelSelection.cycle(4,-1,~(1<<5)));
 }
}
