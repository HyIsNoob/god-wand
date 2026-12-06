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
 * Alastor Wand — Crimson teardrop cane with a solid 3D vintage microphone capsule (off-white upper dome,
 * matte charcoal-black lower housing), crimson saucer collar & bottom ferrule, slender jet-black shaft,
 * and a sentient coral-red vertical eye with a dark slit pupil on both faces.
 */
public class AlastorWandModel extends Model {
    private final ModelPart root;
    private float animationTime;
    private float charge;

    // Palette matched to Hazbin Hotel Alastor staff reference
    private static final int CRIMSON_MAIN = 0xFFCE2436;
    private static final int CRIMSON_EDGE = 0xFF961624;
    private static final int CRIMSON_DARK = 0xFF5E0C16;
    private static final int SHAFT_BLACK  = 0xFF16161A;
    private static final int MIC_BLACK    = 0xFF1C1A22;
    private static final int MIC_SEAM     = 0xFF121116;
    private static final int MIC_WHITE    = 0xFFEEF0F6;
    private static final int EYE_CORAL    = 0xFFF45662;
    private static final int PUPIL_SLIT   = 0xFF100F14;

    private static final float MIC_RX     = 2.18f;
    private static final float MIC_RZ     = 1.22f;
    private static final float MIC_Y_BOT  = 20.75f;
    private static final float MIC_Y_TOP  = 25.25f;
    private static final float MIC_CAP_RY = 2.22f;
    private static final float EYE_CY     = 21.35f;

    private record FaceQuad(Vector3f[] verts, int color, boolean glossy, boolean emissiveEye) {}

    private static final FaceQuad[] SOLID_FACES = createSolidFaces();
    private static final Vector3f[][] EYE_EMISSIVE_QUADS = createEyeEmissiveQuads();

    public AlastorWandModel(ModelPart root) {
        super(RenderType::entityCutoutNoCull);
        this.root = root;
    }

    public static LayerDefinition getTexturedModelData() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("staff", CubeListBuilder.create(), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    public void setupProceduralAnimations(float time, float chargeRatio, int skillMode) {
        this.animationTime = time;
        this.charge = net.minecraft.util.Mth.clamp(chargeRatio, 0.0f, 1.0f);
    }

    @Override
    public void renderToBuffer(PoseStack matrices, VertexConsumer vertexConsumer, int light, int overlay, int color) {
        for (FaceQuad f : SOLID_FACES) {
            Vector3f[] q = f.verts;
            quad(matrices, vertexConsumer, q[0], q[1], q[2], q[3], light, overlay, f.color, false, f.glossy);
        }
    }

    public void renderWand(PoseStack matrices, Supplier<VertexConsumer> solidBuffer,
                           Supplier<VertexConsumer> emissiveBuffer, int light, int overlay, int coreColor) {
        // PASS 1: All solid opaque staff, crimson cradle, 3D white/black microphone & slit-pupil eye
        VertexConsumer solid = solidBuffer.get();
        for (FaceQuad f : SOLID_FACES) {
            Vector3f[] q = f.verts;
            int col = f.color;
            if (f.emissiveEye && charge > 0.05f) {
                col = brightenCoral(col, charge);
            }
            quad(matrices, solid, q[0], q[1], q[2], q[3], light, overlay, col, false, f.glossy);
        }

        // PASS 2: Subtle sentient coral-crimson eye glow while actively charging a cast
        if (charge > 0.05f) {
            VertexConsumer emissive = emissiveBuffer.get();
            float pulse = 0.85f + 0.15f * (float) Math.sin(animationTime * 0.25f);
            int glowAlpha = Math.min(200, (int) (charge * 175.0f * pulse));
            int glowColor = (glowAlpha << 24) | (EYE_CORAL & 0xFFFFFF);
            for (Vector3f[] q : EYE_EMISSIVE_QUADS) {
                quad(matrices, emissive, q[0], q[1], q[2], q[3], LightTexture.FULL_BRIGHT, overlay, glowColor, true, false);
            }
        }
    }

    private static int brightenCoral(int argb, float ratio) {
        int r = Math.min(255, Math.round(((argb >> 16) & 0xFF) * (1.0f + ratio * 0.22f)));
        int g = Math.min(255, ((argb >> 8) & 0xFF) + Math.round(ratio * 24.0f));
        int b = Math.min(255, (argb & 0xFF) + Math.round(ratio * 28.0f));
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static void quad(PoseStack matrices, VertexConsumer vertices,
                             Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                             int light, int overlay, int color, boolean energy, boolean glossy) {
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
            float spec = (float) Math.pow(Math.max(0, nv.x * -.19f + nv.y * .41f + nv.z * .89f), glossy ? 28 : 10);
            float rim = (1 - nv.z) * (1 - nv.z) * (1 - nv.z);
            float shade = glossy ? (.74f + .34f * diff) : (.80f + .25f * diff);
            float hotMul = glossy ? .72f : .16f;
            float hot = Math.min(0.70f, (0.48f * spec + 0.14f * rim) * hotMul);
            float cr = ((color >> 16) & 0xFF) * shade;
            float cg = ((color >> 8) & 0xFF) * shade;
            float cb = (color & 0xFF) * shade;
            color = (color & 0xFF000000)
                    | Math.min(255, Math.round(cr + (255 - cr) * hot)) << 16
                    | Math.min(255, Math.round(cg + (248 - cg) * hot)) << 8
                    | Math.min(255, Math.round(cb + (242 - cb) * hot));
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

    private static void addQuad(List<FaceQuad> out, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                                int color, boolean glossy, boolean emissiveEye) {
        out.add(new FaceQuad(new Vector3f[]{p0, p1, p2, p3}, color, glossy, emissiveEye));
    }

    private static void addCylinderBand(List<FaceQuad> out, float y0, float y1, float r0, float r1,
                                        int segs, int color, boolean glossy, boolean capBottom) {
        Vector3f[] bot = new Vector3f[segs];
        Vector3f[] top = new Vector3f[segs];
        for (int i = 0; i < segs; i++) {
            double ang = (i / (double) segs) * Math.PI * 2.0;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            bot[i] = pt(cos * r0, y0, sin * r0);
            top[i] = pt(cos * r1, y1, sin * r1);
        }
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % segs;
            addQuad(out, bot[i], bot[j], top[j], top[i], color, glossy, false);
        }
        if (capBottom && r0 > 0.01f) {
            Vector3f center = pt(0.0f, y0, 0.0f);
            for (int i = 0; i < segs; i++) {
                int j = (i + 1) % segs;
                addQuad(out, bot[j], bot[i], center, center, color, glossy, false);
            }
        }
    }

    private static float[] outerContour(double theta) {
        double s = Math.sin(theta);
        double c = Math.cos(theta);
        double t = (1.0 - c) * 0.5;
        double baseRound = Math.pow(Math.sin(t * Math.PI), 0.78);
        double tipPinch = 1.0 - 0.58 * Math.pow(t, 1.32);
        double halfW = 4.20 * baseRound * tipPinch;
        float x = (float) (Math.signum(s) * Math.pow(Math.abs(s), 0.85) * halfW);
        float y = (float) (18.0 + 12.2 * Math.pow(t, 0.92));
        return new float[]{x, y};
    }

    private static float[] innerCradleContour(double theta) {
        double rx = 2.14;
        double yMid = 23.0;
        double ry = 4.42;
        double s = Math.sin(theta);
        double c = Math.cos(theta);
        double vy = -c;
        float x = (float) (s * rx);
        float y = (float) (yMid + Math.signum(vy) * Math.pow(Math.abs(vy), 0.82) * ry);
        return new float[]{x, y};
    }

    private static float micZAt(float x, float y) {
        double scale = 1.0;
        if (y < MIC_Y_BOT) {
            double dy = (MIC_Y_BOT - y) / MIC_CAP_RY;
            scale = Math.sqrt(Math.max(0.02, 1.0 - dy * dy));
        } else if (y > MIC_Y_TOP) {
            double dy = (y - MIC_Y_TOP) / MIC_CAP_RY;
            scale = Math.sqrt(Math.max(0.02, 1.0 - dy * dy));
        }
        double u = Math.min(0.98, Math.abs(x) / Math.max(0.1, MIC_RX * scale));
        return (float) (MIC_RZ * scale * Math.sqrt(Math.max(0.0, 1.0 - u * u)));
    }

    private static float[] eyePetalPoint(double theta, float rx, float ryBot, float ryTop, float cy) {
        double s = Math.sin(theta);
        double c = Math.cos(theta);
        double t = (1.0 - c) * 0.5;
        double halfW = rx * Math.pow(Math.sin(t * Math.PI), 0.78) * (1.0 - 0.42 * Math.pow(t, 1.4));
        return new float[]{(float) (s * halfW), (float) (cy - ryBot + (ryBot + ryTop) * t)};
    }

    @FunctionalInterface
    private interface RingHeightFn {
        float y(double phi);
    }

    private static Vector3f[] micRingAt(int lon, RingHeightFn heightFn, float rxScale, float rzScale) {
        Vector3f[] pts = new Vector3f[lon];
        for (int i = 0; i < lon; i++) {
            double phi = (i / (double) lon) * Math.PI * 2.0;
            float x = (float) (Math.cos(phi) * MIC_RX * rxScale);
            float z = (float) (Math.sin(phi) * MIC_RZ * rzScale);
            pts[i] = pt(x, heightFn.y(phi), z);
        }
        return pts;
    }

    private static void stitchRing(List<FaceQuad> out, Vector3f[] r0, Vector3f[] r1, int color) {
        int lon = r0.length;
        for (int i = 0; i < lon; i++) {
            int j = (i + 1) % lon;
            addQuad(out, r0[i], r0[j], r1[j], r1[i], color, false, false);
        }
    }

    private static float seamY(double phi) {
        return (float) (22.85 + 1.05 * Math.abs(Math.sin(phi)));
    }

    private static FaceQuad[] createSolidFaces() {
        List<FaceQuad> out = new ArrayList<>();

        // 1. Crimson bottom ferrule cap
        addCylinderBand(out, -12.0f, -11.65f, 0.96f, 1.06f, 16, CRIMSON_DARK, false, true);
        addCylinderBand(out, -11.65f, -10.55f, 1.06f, 1.06f, 16, CRIMSON_MAIN, false, false);
        addCylinderBand(out, -10.55f, -10.30f, 1.06f, 0.60f, 16, CRIMSON_EDGE, false, false);

        // 2. Glossy jet-black slender cane shaft
        addCylinderBand(out, -10.30f, 15.75f, 0.54f, 0.54f, 16, SHAFT_BLACK, true, false);

        // 3. Crimson neck bulb
        addCylinderBand(out, 15.75f, 16.25f, 0.62f, 1.22f, 18, CRIMSON_DARK, false, false);
        addCylinderBand(out, 16.25f, 16.90f, 1.22f, 1.30f, 18, CRIMSON_MAIN, false, false);
        addCylinderBand(out, 16.90f, 17.18f, 1.30f, 0.94f, 18, CRIMSON_EDGE, false, false);

        // 4. Flared crimson saucer collar disc
        addCylinderBand(out, 17.12f, 17.40f, 0.94f, 2.40f, 22, CRIMSON_DARK, false, false);
        addCylinderBand(out, 17.40f, 17.64f, 2.40f, 2.40f, 22, CRIMSON_EDGE, false, false);
        addCylinderBand(out, 17.64f, 18.05f, 2.40f, 1.12f, 22, CRIMSON_MAIN, false, false);

        // 5. Sleek crimson pointed-teardrop cradle frame
        int frameSegs = 40;
        float zOut = 0.68f, zBev = 0.52f, zIn = 0.66f;
        for (int i = 0; i < frameSegs; i++) {
            double th0 = (i / (double) frameSegs) * Math.PI * 2.0;
            double th1 = ((i + 1) / (double) frameSegs) * Math.PI * 2.0;
            float[] o0 = outerContour(th0), o1 = outerContour(th1);
            float[] n0 = innerCradleContour(th0), n1 = innerCradleContour(th1);
            float mx0 = o0[0] * 0.96f + n0[0] * 0.04f, my0 = o0[1] * 0.96f + n0[1] * 0.04f;
            float mx1 = o1[0] * 0.96f + n1[0] * 0.04f, my1 = o1[1] * 0.96f + n1[1] * 0.04f;

            addQuad(out, pt(n0[0], n0[1], zOut), pt(mx0, my0, zOut), pt(mx1, my1, zOut), pt(n1[0], n1[1], zOut), CRIMSON_MAIN, false, false);
            addQuad(out, pt(mx0, my0, -zOut), pt(n0[0], n0[1], -zOut), pt(n1[0], n1[1], -zOut), pt(mx1, my1, -zOut), CRIMSON_MAIN, false, false);

            addQuad(out, pt(mx0, my0, zOut), pt(o0[0], o0[1], zBev), pt(o1[0], o1[1], zBev), pt(mx1, my1, zOut), CRIMSON_EDGE, false, false);
            addQuad(out, pt(o0[0], o0[1], -zBev), pt(mx0, my0, -zOut), pt(mx1, my1, -zOut), pt(o1[0], o1[1], -zBev), CRIMSON_EDGE, false, false);
            addQuad(out, pt(o0[0], o0[1], zBev), pt(o0[0], o0[1], -zBev), pt(o1[0], o1[1], -zBev), pt(o1[0], o1[1], zBev), CRIMSON_DARK, false, false);

            addQuad(out, pt(n0[0], n0[1], -zIn), pt(n0[0], n0[1], zIn), pt(n1[0], n1[1], zIn), pt(n1[0], n1[1], -zIn), CRIMSON_DARK, false, false);
        }

        // 6. Solid 3D bulging vintage microphone capsule (lower black + curved seam + upper white dome)
        int lon = 26, capStacks = 6, bodyStacks = 4;
        Vector3f[] prev = null;
        for (int s = 1; s <= capStacks; s++) {
            double alpha = (s / (double) capStacks) * (Math.PI * 0.5);
            float radScale = (float) Math.sin(alpha);
            float yConst = (float) (MIC_Y_BOT - Math.cos(alpha) * MIC_CAP_RY);
            Vector3f[] cur = micRingAt(lon, phi -> yConst, radScale, radScale);
            if (s == 1) {
                Vector3f pole = pt(0.0f, MIC_Y_BOT - MIC_CAP_RY, 0.0f);
                for (int i = 0; i < lon; i++) {
                    int j = (i + 1) % lon;
                    addQuad(out, cur[j], cur[i], pole, pole, MIC_BLACK, false, false);
                }
            } else {
                stitchRing(out, prev, cur, MIC_BLACK);
            }
            prev = cur;
        }
        for (int s = 1; s <= bodyStacks; s++) {
            float f = s / (float) bodyStacks;
            Vector3f[] cur = micRingAt(lon, phi -> MIC_Y_BOT + (seamY(phi) - 0.04f - MIC_Y_BOT) * f, 1.0f, 1.0f);
            stitchRing(out, prev, cur, MIC_BLACK);
            prev = cur;
        }
        Vector3f[] seamTop = micRingAt(lon, phi -> seamY(phi) + 0.05f, 0.992f, 0.992f);
        stitchRing(out, prev, seamTop, MIC_SEAM);
        prev = seamTop;
        for (int s = 1; s <= bodyStacks; s++) {
            float f = s / (float) bodyStacks;
            Vector3f[] cur = micRingAt(lon, phi -> (seamY(phi) + 0.05f) + (MIC_Y_TOP - (seamY(phi) + 0.05f)) * f, 1.0f, 1.0f);
            stitchRing(out, prev, cur, MIC_WHITE);
            prev = cur;
        }
        for (int s = 1; s < capStacks; s++) {
            double alpha = (s / (double) capStacks) * (Math.PI * 0.5);
            float radScale = (float) Math.cos(alpha);
            float yConst = (float) (MIC_Y_TOP + Math.sin(alpha) * MIC_CAP_RY);
            Vector3f[] cur = micRingAt(lon, phi -> yConst, radScale, radScale);
            stitchRing(out, prev, cur, MIC_WHITE);
            prev = cur;
        }
        Vector3f topPole = pt(0.0f, MIC_Y_TOP + MIC_CAP_RY, 0.0f);
        for (int i = 0; i < lon; i++) {
            int j = (i + 1) % lon;
            addQuad(out, prev[i], prev[j], topPole, topPole, MIC_WHITE, false, false);
        }

        // 7. Sentient coral-red eye petal + vertical slit pupil clinging to +Z & -Z curved surfaces
        int eyeSegs = 20;
        float cZ = micZAt(0.0f, EYE_CY) + 0.05f;
        for (int i = 0; i < eyeSegs; i++) {
            double th0 = (i / (double) eyeSegs) * Math.PI * 2.0;
            double th1 = ((i + 1) / (double) eyeSegs) * Math.PI * 2.0;
            float[] e0 = eyePetalPoint(th0, 0.96f, 1.02f, 1.28f, EYE_CY);
            float[] e1 = eyePetalPoint(th1, 0.96f, 1.02f, 1.28f, EYE_CY);
            float z0 = micZAt(e0[0], e0[1]) + 0.05f;
            float z1 = micZAt(e1[0], e1[1]) + 0.05f;
            addQuad(out, pt(0.0f, EYE_CY, cZ), pt(e0[0], e0[1], z0), pt(e1[0], e1[1], z1), pt(0.0f, EYE_CY, cZ), EYE_CORAL, false, true);
            addQuad(out, pt(0.0f, EYE_CY, -cZ), pt(e1[0], e1[1], -z1), pt(e0[0], e0[1], -z0), pt(0.0f, EYE_CY, -cZ), EYE_CORAL, false, true);
        }

        float pw = 0.13f, ph = 0.68f, pcy = EYE_CY - 0.02f;
        float zpBot = micZAt(pw, pcy - ph) + 0.08f;
        float zpMid = micZAt(0.0f, pcy) + 0.08f;
        float zpTop = micZAt(pw, pcy + ph) + 0.08f;
        addQuad(out, pt(-pw, pcy - ph, zpBot), pt(pw, pcy - ph, zpBot), pt(pw, pcy, zpMid), pt(-pw, pcy, zpMid), PUPIL_SLIT, false, false);
        addQuad(out, pt(-pw, pcy, zpMid), pt(pw, pcy, zpMid), pt(pw, pcy + ph, zpTop), pt(-pw, pcy + ph, zpTop), PUPIL_SLIT, false, false);
        addQuad(out, pt(pw, pcy - ph, -zpBot), pt(-pw, pcy - ph, -zpBot), pt(-pw, pcy, -zpMid), pt(pw, pcy, -zpMid), PUPIL_SLIT, false, false);
        addQuad(out, pt(pw, pcy, -zpMid), pt(-pw, pcy, -zpMid), pt(-pw, pcy + ph, -zpTop), pt(pw, pcy + ph, -zpTop), PUPIL_SLIT, false, false);

        return out.toArray(new FaceQuad[0]);
    }

    private static Vector3f[][] createEyeEmissiveQuads() {
        List<Vector3f[]> out = new ArrayList<>();
        int eyeSegs = 20;
        float cZ = micZAt(0.0f, EYE_CY) + 0.065f;
        for (int i = 0; i < eyeSegs; i++) {
            double th0 = (i / (double) eyeSegs) * Math.PI * 2.0;
            double th1 = ((i + 1) / (double) eyeSegs) * Math.PI * 2.0;
            float[] e0 = eyePetalPoint(th0, 1.00f, 1.06f, 1.32f, EYE_CY);
            float[] e1 = eyePetalPoint(th1, 1.00f, 1.06f, 1.32f, EYE_CY);
            float z0 = micZAt(e0[0], e0[1]) + 0.065f;
            float z1 = micZAt(e1[0], e1[1]) + 0.065f;
            out.add(new Vector3f[]{pt(0.0f, EYE_CY, cZ), pt(e0[0], e0[1], z0), pt(e1[0], e1[1], z1), pt(0.0f, EYE_CY, cZ)});
            out.add(new Vector3f[]{pt(0.0f, EYE_CY, -cZ), pt(e1[0], e1[1], -z1), pt(e0[0], e0[1], -z0), pt(0.0f, EYE_CY, -cZ)});
        }
        return out.toArray(new Vector3f[0][]);
    }
}
