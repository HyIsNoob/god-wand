package net.godwand.client.compat;

import net.godwand.neoforge.client.crimson.KiClient;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Models are posed from a render state here, so what the Spirit Bomb asks of a mob travels beside it. */
public final class KiGivers {
    /** How far the limbs are up, the turn towards the sphere in radians, and the sway. */
    public record Gift(float up, float turn, float sway) {}
    private static final Map<EntityRenderState, Gift> GIFTS = Collections.synchronizedMap(new WeakHashMap<>());

    public static void capture(LivingEntity mob, EntityRenderState state, float pt) {
        float up = (float) KiClient.giving(mob, pt);
        if (up <= 0) GIFTS.remove(state);
        else GIFTS.put(state, new Gift(up, (float) Math.toRadians(up * KiClient.turnToSphere(mob, pt)),
                .07f * up * (float) Math.sin((mob.tickCount + pt) * .35f + mob.getId())));
    }

    public static Gift of(EntityRenderState state) { return GIFTS.get(state); }

    /** Lean back by this angle about the hips, then turn. Model.setupAnim resets the root before every use. */
    public static void rear(ModelPart root, float turn, float lean) {
        double c = Math.cos(lean), s = Math.sin(lean), y = 24 - (24 * c + 5.6 * s), z = 5.6 - (5.6 * c - 24 * s);
        root.xRot = -lean;
        root.yRot += turn;
        root.x += (float) (z * Math.sin(turn));
        root.y += (float) y;
        root.z += (float) (z * Math.cos(turn));
    }
    private KiGivers() {}
}
