package net.godwand.config;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
class CooldownMigrationTest {
 @TempDir Path dir;
 @Test void oldDefaultsUpgradeWhileCustomCooldownsDamageAndUnknownKeysStay() throws Exception {
  Path file=dir.resolve("server.json");Files.writeString(file,"{\"atomicCooldownTicks\":600,\"supernovaCooldownTicks\":123,\"singularityCooldownTicks\":[20,20,20],\"earthDrillCooldownTicks\":[1,2,3,4],\"atomicDamage\":8888,\"packOption\":true}");
  var first=GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
  assertEquals(1200,first.atomicCooldownTicks);assertEquals(123,first.supernovaCooldownTicks);assertArrayEquals(new int[]{60,120,200},first.singularityCooldownTicks);assertArrayEquals(new int[]{1,2,3,4},first.earthDrillCooldownTicks);assertEquals(8888,first.atomicDamage);
  String saved=Files.readString(file);assertTrue(saved.contains("packOption"));
  GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());assertEquals(saved,Files.readString(file),"Migration runs once");
 }
 @Test void readyBlueHangUpgradesFromTheTestBuildsButAChosenValueStays() throws Exception {
  Path file=dir.resolve("blue.json");Files.writeString(file,"{\"cooldownDefaultsVersion\":1,\"blueAnchorTicks\":300,\"atomicCooldownTicks\":600}");
  var s=GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server());
  assertEquals(160,s.blueAnchorTicks);assertEquals(600,s.atomicCooldownTicks,"version 1 files keep their cooldowns");
  Files.writeString(file,"{\"cooldownDefaultsVersion\":2,\"blueAnchorTicks\":100}");
  assertEquals(160,GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server()).blueAnchorTicks,"the 5 s test build too");
  Files.writeString(file,"{\"cooldownDefaultsVersion\":1,\"blueAnchorTicks\":240}");
  assertEquals(240,GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server()).blueAnchorTicks);
 }
 @Test void iceDomainRadiusWidensFromTheOldDefaultButAChosenValueStays() throws Exception {
  Path file=dir.resolve("ice.json");Files.writeString(file,"{\"cooldownDefaultsVersion\":3,\"iceDomainRadiusBlocks\":96}");
  assertEquals(160,GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server()).iceDomainRadiusBlocks);
  Files.writeString(file,"{\"cooldownDefaultsVersion\":3,\"iceDomainRadiusBlocks\":120}");
  assertEquals(120,GodWandConfig.read(file,GodWandConfig.Server.class,new GodWandConfig.Server()).iceDomainRadiusBlocks);
 }
 @Test void fullChargeDefaultsHaveLongerCooldownsAndDamageStaysUnchanged() {
  var s=new GodWandConfig.Server();for(int[] tiers:new int[][]{s.singularityCooldownTicks,s.earthDrillCooldownTicks,s.stoneCannonCooldownTicks})for(int i=1;i<tiers.length;i++)assertTrue(tiers[i]>tiers[i-1]);
  assertEquals(9999,s.atomicDamage);assertEquals(15,s.atomicShockwaveDamage);assertEquals(900,s.supernovaCooldownTicks);assertEquals(1200,s.atomicCooldownTicks);
 }
}
