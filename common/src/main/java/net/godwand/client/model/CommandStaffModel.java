package net.godwand.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Command Staff — Alan Becker-inspired burgundy metallic staff with a right-side open C-bracket cradle holding
 * a tilted real-textured Minecraft Command Block (animated vanilla front & side textures).
 * Requested by PiuPiu2097.
 */
public class CommandStaffModel extends Model {
    private final ModelPart root, commandCore;
    private float animationTime;
    private float charge;

    // Burgundy / dark plum-magenta metallic shaft palette (matched to Alan Becker reference)
    private static final int METAL_MAIN = 0xFF8C2D52;
    private static final int METAL_BRIGHT = 0xFFB85278;
    private static final int METAL_DARK = 0xFF471229;

    // Charge-pulse indicator colors (subtle emissive overlay only while charging)
    private static final int[] BUTTON_COLORS = {
            0xFFE23C3C, // Redstone red
            0xFF4CD95E, // Emerald green
            0xFF46D2EA, // Aqua cyan
            0xFFF2B632, // Amber gold
            0xFF6B6B72  // Idle slate
    };

    // Mirrored so the C-bracket spine sits on the RIGHT side in 1st-person and 3rd-person views
    private static final float CORE_X = 0.25f;
    private static final float CORE_Y = 22.3f;
    private static final float CORE_HALF = 2.98f;

    private static final Vector3f[][] METAL_MAIN_QUADS = createMetalMainQuads();
    private static final Vector3f[][] METAL_BRIGHT_QUADS = createMetalBrightQuads();
    private static final Vector3f[][] METAL_DARK_QUADS = createMetalDarkQuads();

    // Real vanilla Command Block faces: Front/Back (-Z/+Z) use command_block_front.png; 4 sides use command_block_side.png
    private static final Vector3f[][] CMD_FRONT_QUADS = createCommandFrontQuads();
    private static final Vector3f[][] CMD_SIDE_QUADS = createCommandSideQuads();
    // 9 button groups (3x3 across front/back faces) for subtle emissive glow while charging
    private static final Vector3f[][][] BUTTON_QUADS = createButtonQuads();

    public CommandStaffModel(ModelPart root) {
        super(RenderType::entityCutoutNoCull);
        this.root = root;
        this.commandCore = root.getChild("command_core");
    }

    public static LayerDefinition getTexturedModelData() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("command_core", CubeListBuilder.create(), PartPose.offset(CORE_X, CORE_Y, 0.0f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public void setupProceduralAnimations(float time, float chargeRatio, int skillMode) {
        this.animationTime = time;
        this.charge = net.minecraft.util.Mth.clamp(chargeRatio, 0.0f, 1.0f);

        this.commandCore.x = CORE_X;
        this.commandCore.y = CORE_Y;
        this.commandCore.z = 0.0f;
        // Classic subtle iconic tilt leaning slightly open on the left inside the right-hand C-bracket
        float idleTilt = (float) Math.toRadians(-6.5);
        float wobble = (float) Math.sin(time * 0.055f) * (0.014f + this.charge * 0.032f);
        this.commandCore.zRot = idleTilt + wobble;
        this.commandCore.xRot = (float) Math.cos(time * 0.045f) * (0.010f + this.charge * 0.028f);
        this.commandCore.yRot = (float) Math.sin(time * 0.035f) * (0.018f + this.charge * 0.040f);
    }

    @Override
    public void renderToBuffer(PoseStack matrices, VertexConsumer vertexConsumer, int light, int overlay, int color) {
        renderQuads(matrices, vertexConsumer, METAL_MAIN_QUADS, light, overlay, METAL_MAIN, false);
        renderQuads(matrices, vertexConsumer, METAL_BRIGHT_QUADS, light, overlay, METAL_BRIGHT, false);
        renderQuads(matrices, vertexConsumer, METAL_DARK_QUADS, light, overlay, METAL_DARK, false);
        matrices.pushPose();
        commandCore.translateAndRotate(matrices);
        renderSpriteQuads(matrices, vertexConsumer, CMD_FRONT_QUADS, light, overlay, 0.0f, 0.0f, 1.0f, 1.0f);
        renderSpriteQuads(matrices, vertexConsumer, CMD_SIDE_QUADS, light, overlay, 0.0f, 0.0f, 1.0f, 1.0f);
        matrices.popPose();
    }

    public void renderWand(PoseStack matrices, Supplier<VertexConsumer> solidBuffer,
                           Supplier<VertexConsumer> emissiveBuffer, int light, int overlay, int coreColor) {
        renderWand(matrices, solidBuffer, emissiveBuffer, solidBuffer,
                0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, light, overlay, coreColor);
    }

    public void renderWand(PoseStack matrices, Supplier<VertexConsumer> solidBuffer,
                           Supplier<VertexConsumer> emissiveBuffer,
                           Supplier<VertexConsumer> blockAtlasBuffer,
                           float fU0, float fV0, float fU1, float fV1,
                           float sU0, float sV0, float sU1, float sV1,
                           int light, int overlay, int coreColor) {
        // PASS 1: Solid metallic staff shaft, right-side C-bracket cradle, and finial nub
        VertexConsumer solid = solidBuffer.get();
        renderQuads(matrices, solid, METAL_MAIN_QUADS, light, overlay, METAL_MAIN, false);
        renderQuads(matrices, solid, METAL_BRIGHT_QUADS, light, overlay, METAL_BRIGHT, false);
        renderQuads(matrices, solid, METAL_DARK_QUADS, light, overlay, METAL_DARK, false);

        // PASS 2: Real live animated Minecraft Command Block sprites straight from TextureAtlas.LOCATION_BLOCKS!
        float pulseScale = 1.0f + charge * 0.07f;
        matrices.pushPose();
        commandCore.translateAndRotate(matrices);
        matrices.scale(pulseScale, pulseScale, pulseScale);

        VertexConsumer atlasBuf = blockAtlasBuffer.get();
        renderSpriteQuads(matrices, atlasBuf, CMD_FRONT_QUADS, light, overlay, fU0, fV0, fU1, fV1);
        renderSpriteQuads(matrices, atlasBuf, CMD_SIDE_QUADS, light, overlay, sU0, sV0, sU1, sV1);
        matrices.popPose();

        // PASS 3: Subtle emissive button glow when actively charging a cast (unobstructed at rest!)
        if (charge > 0.05f) {
            VertexConsumer emissive = emissiveBuffer.get();
            matrices.pushPose();
            commandCore.translateAndRotate(matrices);
            matrices.scale(pulseScale * 1.004f, pulseScale * 1.004f, pulseScale * 1.004f);
            int phaseStep = (int) (animationTime * (0.18f + charge * 0.28f));
            int glowAlpha = Math.min(220, (int) (charge * 210));
            for (int b = 0; b < 9; b++) {
                int btnCol = buttonColor(b, phaseStep);
                if (btnCol == BUTTON_COLORS[4]) continue;
                int glow = (glowAlpha << 24) | (btnCol & 0xFFFFFF);
                renderQuads(matrices, emissive, BUTTON_QUADS[b], LightTexture.FULL_BRIGHT, overlay, glow, true);
            }
            matrices.popPose();
        }
    }

    private static int buttonColor(int index, int step) {
        int hash = (index * 7 + step + (index % 3) * 3) & 15;
        if (hash < 3) return BUTTON_COLORS[0];
        if (hash < 6) return BUTTON_COLORS[1];
        if (hash < 8) return BUTTON_COLORS[2];
        if (hash < 10) return BUTTON_COLORS[3];
        return BUTTON_COLORS[4];
    }

    private static void renderQuads(PoseStack matrices, VertexConsumer vertices, Vector3f[][] quads,
                                    int light, int overlay, int color, boolean energy) {
        for (Vector3f[] q : quads) {
            quad(matrices, vertices, q[0], q[1], q[2], q[3], light, overlay, color, energy);
        }
    }

    private static void renderSpriteQuads(PoseStack matrices, VertexConsumer vertices, Vector3f[][] quads,
                                          int light, int overlay, float u0, float v0, float u1, float v1) {
        float du = (u1 - u0) * 0.002f;
        float dv = (v1 - v0) * 0.002f;
        for (Vector3f[] q : quads) {
            texturedBlockQuad(matrices, vertices, q[0], q[1], q[2], q[3],
                    u0 + du, v0 + dv, u1 - du, v1 - dv, light, overlay);
        }
    }

    private static void texturedBlockQuad(PoseStack matrices, VertexConsumer vertices,
                                          Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                                          float u0, float v0, float u1, float v1,
                                          int light, int overlay) {
        PoseStack.Pose entry = matrices.last();
        var pose = entry.pose();

        float v1x = p1.x() - p0.x(), v1y = p1.y() - p0.y(), v1z = p1.z() - p0.z();
        float v2x = p2.x() - p0.x(), v2y = p2.y() - p0.y(), v2z = p2.z() - p0.z();
        float nx = v1y * v2z - v1z * v2y;
        float ny = v1z * v2x - v1x * v2z;
        float nz = v1x * v2y - v1y * v2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-5f) {
            nx /= len; ny /= len; nz /= len;
        } else {
            ny = 1.0f;
        }

        // Authentic crisp Minecraft stepped block face shading (no glossy plastic washout)
        float shade = ny > 0.5f ? 1.0f : (ny < -0.5f ? 0.78f : (Math.abs(nz) > 0.5f ? 0.96f : 0.87f));
        int c = Math.min(255, Math.round(255.0f * shade));
        emitQuad(pose, entry, vertices, p0, p1, p2, p3, u0, v1, u1, v1, u1, v0, u0, v0, c, c, c, 255, overlay, light, nx, ny, nz);
    }

    private static void quad(PoseStack matrices, VertexConsumer vertices,
                             Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                             int light, int overlay, int color, boolean energy) {
        PoseStack.Pose entry = matrices.last();
        var pose = entry.pose();

        float v1x = p1.x() - p0.x(), v1y = p1.y() - p0.y(), v1z = p1.z() - p0.z();
        float v2x = p2.x() - p0.x(), v2y = p2.y() - p0.y(), v2z = p2.z() - p0.z();
        float nx = v1y * v2z - v1z * v2y;
        float ny = v1z * v2x - v1x * v2z;
        float nz = v1x * v2y - v1y * v2x;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-5f) {
            nx /= len; ny /= len; nz /= len;
        } else {
            ny = 1.0f;
        }

        float u0 = energy ? 0.52f : 0.745f, v0 = u0, u1 = energy ? 0.98f : 0.755f, v1 = u1;
        if (!energy) {
            Vector3f nv = entry.normal().transform(new Vector3f(nx, ny, nz));
            float nl = nv.length();
            if (nl > 1e-5f) nv.div(nl);
            if (nv.z < 0) nv.negate();
            float diff = Math.max(0, nv.x * -.33f + nv.y * .72f + nv.z * .61f);
            float spec = (float) Math.pow(Math.max(0, nv.x * -.19f + nv.y * .41f + nv.z * .89f), 16);
            float rim = (1 - nv.z) * (1 - nv.z) * (1 - nv.z);
            float shade = .78f + .32f * diff;
            float hot = Math.min(0.65f, 0.55f * spec + 0.18f * rim);
            float cr = ((color >> 16) & 0xFF) * shade;
            float cg = ((color >> 8) & 0xFF) * shade;
            float cb = (color & 0xFF) * shade;
            color = (color & 0xFF000000)
                    | Math.min(255, Math.round(cr + (255 - cr) * hot)) << 16
                    | Math.min(255, Math.round(cg + (248 - cg) * hot)) << 8
                    | Math.min(255, Math.round(cb + (236 - cb) * hot));
        }

        int a = (color >>> 24) & 0xFF;
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        emitQuad(pose, entry, vertices, p0, p1, p2, p3, u0, v0, u0, v1, u1, v1, u1, v0, r, g, b, a, overlay, light, nx, ny, nz);
    }

    private static void emitQuad(org.joml.Matrix4f pose, PoseStack.Pose entry, VertexConsumer vertices,
                                 Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                                 float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
                                 int r, int g, int b, int a, int overlay, int light,
                                 float nx, float ny, float nz) {
        vertices.addVertex(pose, p0.x(), p0.y(), p0.z()).setColor(r, g, b, a).setUv(u0, v0)
                .setOverlay(overlay).setLight(light).setNormal(entry, nx, ny, nz);
        vertices.addVertex(pose, p1.x(), p1.y(), p1.z()).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(overlay).setLight(light).setNormal(entry, nx, ny, nz);
        vertices.addVertex(pose, p2.x(), p2.y(), p2.z()).setColor(r, g, b, a).setUv(u2, v2)
                .setOverlay(overlay).setLight(light).setNormal(entry, nx, ny, nz);
        vertices.addVertex(pose, p3.x(), p3.y(), p3.z()).setColor(r, g, b, a).setUv(u3, v3)
                .setOverlay(overlay).setLight(light).setNormal(entry, nx, ny, nz);
    }

    private static Vector3f pt(float x, float y, float z) {
        return new Vector3f(x / 16.0f, y / 16.0f, z / 16.0f);
    }

    private static void addBox(List<Vector3f[]> out, float x0, float y0, float z0, float x1, float y1, float z1) {
        // Front (+Z)
        out.add(new Vector3f[]{pt(x0, y0, z1), pt(x1, y0, z1), pt(x1, y1, z1), pt(x0, y1, z1)});
        // Back (-Z)
        out.add(new Vector3f[]{pt(x1, y0, z0), pt(x0, y0, z0), pt(x0, y1, z0), pt(x1, y1, z0)});
        // Right (+X)
        out.add(new Vector3f[]{pt(x1, y0, z1), pt(x1, y0, z0), pt(x1, y1, z0), pt(x1, y1, z1)});
        // Left (-X)
        out.add(new Vector3f[]{pt(x0, y0, z0), pt(x0, y0, z1), pt(x0, y1, z1), pt(x0, y1, z0)});
        // Top (+Y)
        out.add(new Vector3f[]{pt(x0, y1, z1), pt(x1, y1, z1), pt(x1, y1, z0), pt(x0, y1, z0)});
        // Bottom (-Y)
        out.add(new Vector3f[]{pt(x0, y0, z0), pt(x1, y0, z0), pt(x1, y0, z1), pt(x0, y0, z1)});
    }

    private static Vector3f[][] createCommandFrontQuads() {
        List<Vector3f[]> list = new ArrayList<>();
        float h = CORE_HALF;
        // -Z face (primary 1st-person view facing player): bottom-left (+X,-Y), bottom-right (-X,-Y), top-right (-X,+Y), top-left (+X,+Y)
        list.add(new Vector3f[]{pt(h, -h, -h), pt(-h, -h, -h), pt(-h, h, -h), pt(h, h, -h)});
        // +Z face (primary 3rd-person view facing viewer): bottom-left (-X,-Y), bottom-right (+X,-Y), top-right (+X,+Y), top-left (-X,+Y)
        list.add(new Vector3f[]{pt(-h, -h, h), pt(h, -h, h), pt(h, h, h), pt(-h, h, h)});
        return list.toArray(new Vector3f[0][]);
    }

    private static Vector3f[][] createCommandSideQuads() {
        List<Vector3f[]> list = new ArrayList<>();
        float h = CORE_HALF;
        // +X face (open left side in 1st-person)
        list.add(new Vector3f[]{pt(h, -h, h), pt(h, -h, -h), pt(h, h, -h), pt(h, h, h)});
        // -X face (bracketed right side in 1st-person)
        list.add(new Vector3f[]{pt(-h, -h, -h), pt(-h, -h, h), pt(-h, h, h), pt(-h, h, -h)});
        // +Y face (top)
        list.add(new Vector3f[]{pt(-h, h, h), pt(h, h, h), pt(h, h, -h), pt(-h, h, -h)});
        // -Y face (bottom)
        list.add(new Vector3f[]{pt(-h, -h, -h), pt(h, -h, -h), pt(h, -h, h), pt(-h, -h, h)});
        return list.toArray(new Vector3f[0][]);
    }

    private static Vector3f[][] createMetalMainQuads() {
        List<Vector3f[]> list = new ArrayList<>();
        // Main long staff shaft
        addBox(list, -0.76f, -11.4f, -0.76f, 0.76f, 17.0f, 0.76f);
        // Open rectangular C-bracket cradle flipped to -X so the hook/spine sits on the RIGHT side in 1st/3rd-person!
        addBox(list, -4.40f, 17.0f, -1.05f, 0.95f, 18.35f, 1.05f);
        addBox(list, -4.40f, 17.0f, -1.05f, -3.12f, 27.6f, 1.05f);
        addBox(list, -4.40f, 26.25f, -1.05f, 0.95f, 27.6f, 1.05f);
        // Top finial cap nub aligned with the main shaft
        addBox(list, -0.80f, 27.6f, -0.80f, 0.80f, 30.2f, 0.80f);
        return list.toArray(new Vector3f[0][]);
    }

    private static Vector3f[][] createMetalBrightQuads() {
        List<Vector3f[]> list = new ArrayList<>();
        // Crisp center metallic highlight strip running down shaft and outer right-side C-bracket spine
        addBox(list, -0.30f, -11.35f, -0.82f, 0.30f, 14.1f, 0.82f);
        addBox(list, -4.05f, 17.35f, -1.11f, -3.50f, 27.25f, 1.11f);
        // Collar separator rings between dark bands
        addBox(list, -0.86f, 15.15f, -0.86f, 0.86f, 15.60f, 0.86f);
        addBox(list, -0.86f, 16.15f, -0.86f, 0.86f, 16.55f, 0.86f);
        addBox(list, -0.86f, -9.45f, -0.86f, 0.86f, -9.00f, 0.86f);
        addBox(list, -0.86f, 28.55f, -0.86f, 0.86f, 29.05f, 0.86f);
        return list.toArray(new Vector3f[0][]);
    }

    private static Vector3f[][] createMetalDarkQuads() {
        List<Vector3f[]> list = new ArrayList<>();
        // Bottom grip dark bands + end cap
        addBox(list, -0.84f, -11.55f, -0.84f, 0.84f, -10.85f, 0.84f);
        addBox(list, -0.84f, -10.05f, -0.84f, 0.84f, -9.45f, 0.84f);
        addBox(list, -0.84f, -9.00f, -0.84f, 0.84f, -8.45f, 0.84f);
        // Upper neck stacked dark bands right below the C-bracket (iconic Alan Becker detail)
        addBox(list, -0.88f, 14.20f, -0.88f, 0.88f, 14.65f, 0.88f);
        addBox(list, -0.88f, 14.80f, -0.88f, 0.88f, 15.15f, 0.88f);
        addBox(list, -0.88f, 15.60f, -0.88f, 0.88f, 16.15f, 0.88f);
        addBox(list, -0.88f, 16.55f, -0.88f, 0.88f, 17.05f, 0.88f);
        // Top finial dark bands + cap
        addBox(list, -0.86f, 28.10f, -0.86f, 0.86f, 28.55f, 0.86f);
        addBox(list, -0.86f, 29.05f, -0.86f, 0.86f, 29.50f, 0.86f);
        addBox(list, -0.84f, 29.95f, -0.84f, 0.84f, 30.35f, 0.84f);
        // Inner C-bracket bevel shadow trim (mirrored to -X)
        addBox(list, -3.18f, 18.25f, -0.98f, 0.95f, 18.45f, 0.98f);
        addBox(list, -3.18f, 26.15f, -0.98f, 0.95f, 26.35f, 0.98f);
        addBox(list, -3.20f, 18.30f, -0.98f, -3.02f, 26.30f, 0.98f);
        return list.toArray(new Vector3f[0][]);
    }

    private static Vector3f[][][] createButtonQuads() {
        // Aligned precisely to vanilla 16x16 command_block_front.png 3x3 pixel buttons (px 5, 7.5, 10 -> -0.75, 0, +0.75 in cube units)
        Vector3f[][][] groups = new Vector3f[9][][];
        float[] centers = {-0.75f, 0.0f, 0.75f};
        float halfBtn = 0.19f;
        float h = CORE_HALF + 0.03f;
        int idx = 0;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                List<Vector3f[]> list = new ArrayList<>();
                float cx = centers[col];
                float cy = centers[2 - row];
                // +Z face
                list.add(new Vector3f[]{pt(cx - halfBtn, cy - halfBtn, h), pt(cx + halfBtn, cy - halfBtn, h),
                        pt(cx + halfBtn, cy + halfBtn, h), pt(cx - halfBtn, cy + halfBtn, h)});
                // -Z face
                list.add(new Vector3f[]{pt(-cx + halfBtn, cy - halfBtn, -h), pt(-cx - halfBtn, cy - halfBtn, -h),
                        pt(-cx - halfBtn, cy + halfBtn, -h), pt(-cx + halfBtn, cy + halfBtn, -h)});
                groups[idx++] = list.toArray(new Vector3f[0][]);
            }
        }
        return groups;
    }
}
