package net.godwand.iceqa.mixin;
import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** QA runs headless (owner, 2026-12-07): the game window is created hidden; frames come from the main render target, not the screen. */
@Mixin(Window.class)
public abstract class IceQaHiddenMixin {
    @Inject(method="<init>",at=@At(value="INVOKE",target="Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J",remap=false),require=1)
    private void iceQa$hidden(CallbackInfo ci) {
        if(Boolean.getBoolean("godwand.fuga.qa")&&!Boolean.getBoolean("godwand.qa.visible"))GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
    }
}
