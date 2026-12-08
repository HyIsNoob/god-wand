package net.godwand.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.godwand.GodWandMod;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * A small mesh made in Blender (owner, 2026-12-08: the ice katana and its sheath), read from a GLB in the mod's resources: triangles with a
 * flat colour per material, drawn flat-shaded through GateDraw so it sits in the domain's toon look on every loader.
 * shortcut: reads only what the export brief asks for (one mesh, applied transforms, base colours, no textures); upgrade if a GLB needs more.
 */
final class IceMesh {
    final float[] pos;    // 9 per triangle, mesh space
    final float[] normal; // 3 per triangle, mesh space
    final int[] color;    // sRGB per triangle
    final int tris;

    private IceMesh(float[] pos, float[] normal, int[] color) {
        this.pos = pos;
        this.normal = normal;
        this.color = color;
        this.tris = color.length;
    }

    /** {@code assets/godwand/models/ice/<name>}, or null (logged) if it cannot be read: callers fall back to their drawn shapes. */
    static IceMesh load(String name) {
        try (InputStream in = IceMesh.class.getResourceAsStream("/assets/godwand/models/ice/" + name)) {
            if (in == null) throw new IllegalStateException("missing");
            return parse(in.readAllBytes());
        } catch (Exception e) {
            GodWandMod.LOGGER.warn("Ice mesh {} not loaded: {}", name, e.toString());
            return null;
        }
    }

    static IceMesh parse(byte[] glb) {
        ByteBuffer b = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) != 0x46546C67) throw new IllegalStateException("not a GLB");
        int jsonLen = b.getInt(12);
        JsonObject j = JsonParser.parseString(new String(glb, 20, jsonLen, StandardCharsets.UTF_8)).getAsJsonObject();
        int bin = 20 + jsonLen + 8;
        JsonArray acc = j.getAsJsonArray("accessors"), views = j.getAsJsonArray("bufferViews"), mats = j.getAsJsonArray("materials");
        java.util.List<float[]> ps = new java.util.ArrayList<>();
        java.util.List<Integer> cs = new java.util.ArrayList<>();
        for (var mesh : j.getAsJsonArray("meshes")) {
            for (var pe : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                JsonObject p = pe.getAsJsonObject();
                if (p.has("mode") && p.get("mode").getAsInt() != 4) continue;   // triangles only
                JsonObject pa = acc.get(p.getAsJsonObject("attributes").get("POSITION").getAsInt()).getAsJsonObject();
                int pOff = bin + offset(views, pa), pStride = stride(views, pa, 12), n = pa.get("count").getAsInt();
                int col = p.has("material") ? srgb(mats.get(p.get("material").getAsInt()).getAsJsonObject()) : 0xFFFFFF;
                JsonObject ia = acc.get(p.get("indices").getAsInt()).getAsJsonObject();
                int iOff = bin + offset(views, ia), ic = ia.get("count").getAsInt(), type = ia.get("componentType").getAsInt();
                for (int t = 0; t + 2 < ic; t += 3) {
                    float[] tri = new float[9];
                    for (int k = 0; k < 3; k++) {
                        int idx = type == 5125 ? b.getInt(iOff + 4 * (t + k)) : type == 5123 ? b.getShort(iOff + 2 * (t + k)) & 0xFFFF : b.get(iOff + t + k) & 0xFF;
                        if (idx >= n) throw new IllegalStateException("index out of range");
                        for (int a = 0; a < 3; a++) tri[3 * k + a] = b.getFloat(pOff + pStride * idx + 4 * a);
                    }
                    ps.add(tri);
                    cs.add(col);
                }
            }
        }
        float[] pos = new float[9 * ps.size()], nrm = new float[3 * ps.size()];
        int[] color = new int[ps.size()];
        for (int i = 0; i < ps.size(); i++) {
            float[] t = ps.get(i);
            System.arraycopy(t, 0, pos, 9 * i, 9);
            Vec3 a = new Vec3(t[0], t[1], t[2]), u = new Vec3(t[3], t[4], t[5]).subtract(a), v = new Vec3(t[6], t[7], t[8]).subtract(a);
            Vec3 f = u.cross(v);
            f = f.lengthSqr() < 1e-14 ? new Vec3(0, 1, 0) : f.normalize();
            nrm[3 * i] = (float) f.x; nrm[3 * i + 1] = (float) f.y; nrm[3 * i + 2] = (float) f.z;
            color[i] = cs.get(i);
        }
        return new IceMesh(pos, nrm, color);
    }

    private static int offset(JsonArray views, JsonObject a) {
        JsonObject v = views.get(a.get("bufferView").getAsInt()).getAsJsonObject();
        return (v.has("byteOffset") ? v.get("byteOffset").getAsInt() : 0) + (a.has("byteOffset") ? a.get("byteOffset").getAsInt() : 0);
    }

    private static int stride(JsonArray views, JsonObject a, int tight) {
        JsonObject v = views.get(a.get("bufferView").getAsInt()).getAsJsonObject();
        return v.has("byteStride") ? v.get("byteStride").getAsInt() : tight;
    }

    /** glTF base colours are linear; vertex colours want sRGB. */
    private static int srgb(JsonObject m) {
        JsonArray f = m.has("pbrMetallicRoughness") && m.getAsJsonObject("pbrMetallicRoughness").has("baseColorFactor")
                ? m.getAsJsonObject("pbrMetallicRoughness").getAsJsonArray("baseColorFactor") : null;
        if (f == null) return 0xFFFFFF;
        int rgb = 0;
        for (int i = 0; i < 3; i++) {
            double l = f.get(i).getAsDouble(), s = l <= 0.0031308 ? 12.92 * l : 1.055 * Math.pow(l, 1 / 2.4) - 0.055;
            rgb = (rgb << 8) | (int) Math.round(Math.max(0, Math.min(1, s)) * 255);
        }
        return rgb;
    }

    /**
     * Draws it at {@code at}, its x, y, z axes along {@code ax}, {@code ay}, {@code az} (unit), {@code scale} blocks a unit, its y stretched
     * by {@code yScale}: faces turned from the eye are skipped, the rest lit by a fixed cold light from above.
     */
    void draw(GateDraw.Ctx c, Vec3 at, Vec3 ax, Vec3 ay, Vec3 az, double scale, double yScale, double alpha) {
        if (alpha <= 0.01) return;
        Vec3 light = new Vec3(0.35, 1.0, 0.25).normalize();
        Vec3[] w = new Vec3[3];
        for (int i = 0; i < tris; i++) {
            for (int k = 0; k < 3; k++) {
                int o = 9 * i + 3 * k;
                w[k] = at.add(ax.scale(pos[o] * scale)).add(ay.scale(pos[o + 1] * scale * yScale)).add(az.scale(pos[o + 2] * scale));
            }
            Vec3 nw = ax.scale(normal[3 * i]).add(ay.scale(normal[3 * i + 1])).add(az.scale(normal[3 * i + 2]));
            if (nw.dot(w[0].subtract(c.eye)) > 0) continue;   // back face
            // (r130: it sank into the domain's night) lit well over its base colour, and a little frost mixed in so the dark fittings still read
            double lit = 0.9 + 0.6 * Math.max(0.0, nw.dot(light));
            int col = color[i];
            int r = (int) Math.min(255, (((col >> 16) & 255) * 0.82 + 0.18 * 170) * lit), g = (int) Math.min(255, (((col >> 8) & 255) * 0.82 + 0.18 * 215) * lit),
                    bl = (int) Math.min(255, ((col & 255) * 0.82 + 0.18 * 245) * lit);
            GateDraw.quad(c, w[0], w[1], w[2], w[2], (r << 16) | (g << 8) | bl, alpha);
        }
    }
}
