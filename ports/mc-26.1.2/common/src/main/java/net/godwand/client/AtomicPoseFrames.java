package net.godwand.client;

import net.godwand.item.GodWandItem;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;

/** Immutable cast identity extracted alongside each humanoid render state. */
public final class AtomicPoseFrames {
    public record Pose(int entityId, boolean rightHand, double age, AtomicRenderer.Frame frame) {}
    private static final Map<HumanoidRenderState,Pose> POSES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<HumanoidRenderState,Integer> IDS=Collections.synchronizedMap(new WeakHashMap<>());
    public static int entityId(HumanoidRenderState state) {return IDS.getOrDefault(state,-1);}
    private static final Map<HumanoidRenderState,Float> PARTIALS=Collections.synchronizedMap(new WeakHashMap<>());
    public static float partial(HumanoidRenderState state) {return PARTIALS.getOrDefault(state,0f);}
    public static void capture(LivingEntity entity,HumanoidRenderState state,float delta) {
        IDS.put(state,entity.getId());
        PARTIALS.put(state,delta);
        var frame = AtomicRenderer.frameFor(entity.getId(),delta);
        if(frame==null) { POSES.remove(state); return; }
        boolean right = (entity.getMainHandItem().getItem() instanceof GodWandItem)
                ==(entity.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT);
        POSES.put(state,new Pose(entity.getId(),right,
                frame.age(),frame));
    }
    public static Pose get(HumanoidRenderState state) { return POSES.get(state); }
}
