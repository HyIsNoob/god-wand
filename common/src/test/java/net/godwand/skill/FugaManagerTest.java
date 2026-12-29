package net.godwand.skill;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class FugaManagerTest {
 @org.junit.jupiter.api.BeforeAll static void bootstrap() { net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap(); }
 @Test void overlappingCratersKeepTheirSharedChunkUntilBothFinish() throws Exception {
  var world = mock(ServerLevel.class);
  var forced = new java.util.concurrent.atomic.AtomicBoolean();
  when(world.setChunkForced(eq(0), eq(0), anyBoolean())).thenAnswer(call -> {
      boolean next = call.getArgument(2);
      return forced.getAndSet(next) != next;
  });
  var force = FugaManager.class.getDeclaredMethod("forceSome", ServerLevel.class, java.util.ArrayDeque.class, java.util.List.class, int.class);
  var release = FugaManager.class.getDeclaredMethod("release", ServerLevel.class, java.util.List.class);
  force.setAccessible(true);
  release.setAccessible(true);
  var first = new java.util.ArrayList<Long>();
  var second = new java.util.ArrayList<Long>();
  try {
      force.invoke(null, world, new java.util.ArrayDeque<>(java.util.List.of(0L)), first, 1);
      force.invoke(null, world, new java.util.ArrayDeque<>(java.util.List.of(0L)), second, 1);
      release.invoke(null, world, first);
      assertTrue(forced.get(), "the second crater still owns the shared chunk");
  } finally {
      release.invoke(null, world, second);
  }
  assertFalse(forced.get(), "the last crater releases the shared chunk");
 }

 @Test void anEarlySecondClickNeitherCancelsNorFires() throws Exception {
  var player=mock(net.minecraft.server.level.ServerPlayer.class);var world=mock(ServerLevel.class);
  var wand=mock(net.minecraft.world.item.ItemStack.class);var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
  when(wand.getItem()).thenReturn(mock(net.godwand.item.GodWandItem.class));
  when(player.getUUID()).thenReturn(java.util.UUID.randomUUID());when(player.serverLevel()).thenReturn(world);
  when(player.isAlive()).thenReturn(true);when(player.position()).thenReturn(Vec3.ZERO);
  when(player.getEyePosition()).thenReturn(Vec3.ZERO);when(player.getLookAngle()).thenReturn(new Vec3(0,0,1));
  when(player.getItemInHand(hand)).thenReturn(wand);
  var type=Class.forName("net.godwand.skill.FugaManager$Task");
  var constructor=type.getDeclaredConstructor(net.minecraft.server.level.ServerPlayer.class,net.minecraft.world.InteractionHand.class);
  constructor.setAccessible(true);
  var field=FugaManager.class.getDeclaredField("TASKS");field.setAccessible(true);
  @SuppressWarnings("unchecked") var tasks=(java.util.Map<java.util.UUID,Object>)field.get(null);
  var phase=type.getDeclaredField("phase");phase.setAccessible(true);
  try(var access=mockStatic(SkillAccess.class);var mode=mockStatic(net.godwand.item.GodWandItem.class);
      var cooldowns=mockStatic(SkillCooldowns.class)) {
   access.when(()->SkillAccess.request(player,net.godwand.item.GodWandItem.MODE_FUGA)).thenReturn(true);
   mode.when(()->net.godwand.item.GodWandItem.getSkillMode(wand)).thenReturn(net.godwand.item.GodWandItem.MODE_FUGA);
   Object task=constructor.newInstance(player,hand);tasks.put(player.getUUID(),task);
   when(world.getGameTime()).thenReturn(1L);
   assertFalse(FugaManager.click(player,hand));
   assertSame(task,tasks.get(player.getUUID()),"an early click keeps the cast");
   assertEquals(net.godwand.network.FugaFxPayload.CHARGE,phase.getInt(task));
   when(world.getGameTime()).thenReturn((long)FugaSequence.CHARGE_TICKS);
   assertTrue(FugaManager.click(player,hand));
   assertEquals(net.godwand.network.FugaFxPayload.FIRE,phase.getInt(task));
  } finally { tasks.clear(); }
 }

 @Test void forcedChunksQueueNearestFirstWithoutDuplicates() {
  var order=FugaManager.forceOrder(new net.minecraft.core.BlockPos(40,70,-20),96);
  assertEquals((2L<<32)|((-2)&0xFFFFFFFFL),order.get(0),"the impact chunk is forced first");
  assertEquals(order.size(),new java.util.HashSet<>(order).size());
  long prev=-1;
  for(long k:order){int dx=(int)(k>>32)-2,dz=(int)k+2;long d=(long)dx*dx+(long)dz*dz;assertTrue(d>=prev);prev=d;}
 }
 @Test void diagonalCannotTunnelThroughANarrowUnloadedChunkCorner() {
  var world=mock(ServerLevel.class);var chunks=mock(ServerChunkCache.class);var chunk=mock(LevelChunk.class);
  when(world.getChunkSource()).thenReturn(chunks);when(world.isInWorldBounds(any())).thenReturn(true);
  when(chunks.getChunkNow(anyInt(),anyInt())).thenAnswer(c->(int)c.getArgument(0)==1 && (int)c.getArgument(1)==0?null:chunk);
  Vec3 from=new Vec3(15,70,14.99999),to=new Vec3(17,70,16.99999);
  Vec3 stop=FugaManager.loadedEndpoint(world,from,to);
  assertEquals(16,stop.x,1e-7);assertTrue(stop.x<16);assertTrue(stop.z<16);
 }
 @Test void arrowStopsAtNearestLoadedBoundaryInBothDirections() {
  var world=mock(ServerLevel.class);var chunks=mock(ServerChunkCache.class);var chunk=mock(LevelChunk.class);
  when(world.getChunkSource()).thenReturn(chunks);when(world.isInWorldBounds(any())).thenReturn(true);
  when(chunks.getChunkNow(anyInt(),anyInt())).thenAnswer(c->(int)c.getArgument(0)==0?chunk:null);
  var positive=FugaManager.loadedEndpoint(world,new Vec3(14,70,5),new Vec3(18,70,5));
  assertEquals(16,positive.x,1e-7);assertTrue(positive.x<16);
  var negative=FugaManager.loadedEndpoint(world,new Vec3(2,70,5),new Vec3(-2,70,5));
  assertEquals(0,negative.x,1e-7);assertTrue(negative.x>=0);
  verify(world,never()).getChunk(anyInt(),anyInt());
 }
}
