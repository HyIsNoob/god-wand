package net.godwand.client;
import net.godwand.mixin.GameRendererMixin;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class IdleFovCompatibilityTest {
 @Test void inactiveEffectsDoNotCancelTheRemainingZoomHooks() throws Exception {
  var method=java.util.Arrays.stream(GameRendererMixin.class.getDeclaredMethods()).filter(m->m.getName().contains("Fov")||m.getName().contains("FOV")).findFirst().orElseThrow();
  method.setAccessible(true);
  try(var cinema=mockStatic(AtomicCinematic.class);var fuga=mockStatic(FugaCinematic.class);var purple=mockStatic(PurpleCinematic.class);var sword=mockStatic(SwordRainCinematic.class);var engine=mockStatic(GodWandCinematicEngine.class)) {
   purple.when(()->PurpleCinematic.fov(anyDouble(),anyFloat())).thenAnswer(c->c.getArgument(0));
   sword.when(()->SwordRainCinematic.fov(anyDouble(),anyFloat())).thenAnswer(c->c.getArgument(0));
   cinema.when(()->AtomicCinematic.fov(anyDouble(),anyFloat())).thenAnswer(c->c.getArgument(0));
   fuga.when(()->FugaCinematic.fov(anyDouble(),anyFloat())).thenAnswer(c->c.getArgument(0));
   engine.when(()->GodWandCinematicEngine.getFovMultiplier(anyFloat())).thenReturn(1d);
   var result=new CallbackInfoReturnable<Double>("getFov",true,30d);
   method.invoke(mock(GameRendererMixin.class),null,0f,true,result);
   assertFalse(result.isCancelled(),"A no-op FOV hook must leave other zoom handlers reachable");
   assertEquals(30d,result.getReturnValue());
  }
 }
 /** Every loader keeps its own FOV mixin. One that always overrides disables scopes from other mods. */
 @Test void everyLoaderLeavesAnUnchangedFovAlone() throws Exception {
  var root=java.nio.file.Path.of("").toAbsolutePath();
  while(root!=null&&!java.nio.file.Files.isDirectory(root.resolve("ports")))root=root.getParent();
  assertNotNull(root);
  int hooks=0;
  var body=java.util.regex.Pattern.compile("@Inject\\([^)]*\"(?:getFov|calculateFov)\".*?\\R    }",java.util.regex.Pattern.DOTALL);
  for(String part:new String[]{"common/src/main","fabric/src/main","fabric-1.20.1/src/main","ports/mc-1.21.11/common/src/main","ports/mc-26.1.2/common/src/main","ports/mc-26.3/common/src/main"})
   try(var files=java.nio.file.Files.walk(root.resolve(part))) {
    for(var file:files.filter(f->f.toString().endsWith(".java")&&f.getParent().endsWith("mixin")).toList()) {
     var found=body.matcher(java.nio.file.Files.readString(file));
     while(found.find()) {
      hooks++;
      assertTrue(found.group().matches("(?s).*if ?\\(\\w+ ?!= ?\\w+\\) ?cir?\\.setReturnValue.*"),file+" always overrides the FOV");
     }
    }
   }
  assertEquals(6,hooks);
 }
}
