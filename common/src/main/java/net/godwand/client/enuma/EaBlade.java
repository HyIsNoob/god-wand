package net.godwand.client.enuma;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.ResourceLocation;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Keep the export's smooth normals and double-sided gold filigree. */
public final class EaBlade {
    public interface Sink {
        void vertex(Matrix4f pose, float x, float y, float z, int color);
    }

    private record Part(float y, int direction, int material, float[] xyz, float[] normals,
                        int[] indices, int[] colors) {}
    private final List<Part> parts;
    public static final int TRIANGLES = 20318;

    // This export has tightly packed float VEC3 and unsigned-short index accessors.
    private static ByteBuffer data(ByteBuffer bin, JsonObject root, int id, int type, int stride) {
        var a = root.getAsJsonArray("accessors").get(id).getAsJsonObject();
        var v = root.getAsJsonArray("bufferViews").get(a.get("bufferView").getAsInt()).getAsJsonObject();
        if (a.get("componentType").getAsInt() != type || v.has("byteStride"))
            throw new IllegalArgumentException("Unexpected Ea accessor " + id);
        int start = (v.has("byteOffset") ? v.get("byteOffset").getAsInt() : 0)
                  + (a.has("byteOffset") ? a.get("byteOffset").getAsInt() : 0);
        return bin.slice(start, stride * a.get("count").getAsInt()).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static float[] vectors(ByteBuffer bin, JsonObject root, int id) {
        var values = data(bin, root, id, 5126, 12).asFloatBuffer();
        float[] out = new float[values.remaining()];
        values.get(out);
        return out;
    }

    public EaBlade(ResourceManager resources) throws Exception {
        byte[] bytes;
        try (var stream = resources.open(ResourceLocation.fromNamespaceAndPath("godwand", "enuma/ea.glb"))) {
            bytes = stream.readNBytes(660524);
        }
        // This is a specialized reader for this particular export, not a general GLTF parser.
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!hash.equals("ed0eb4af56afe2a7835baec9d5e8b2f4fa73dae2c578eac63ca80ae2459bd8c4"))
            throw new IOException("Unexpected Ea export");
        ByteBuffer glb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (glb.getInt(0) != 0x46546c67 || glb.getInt(4) != 2)
            throw new IllegalArgumentException("Expected GLB 2");
        int length = glb.getInt(12);
        var root = JsonParser.parseString(new String(bytes, 20, length, StandardCharsets.UTF_8)).getAsJsonObject();
        var bin = glb.slice(28 + length, glb.getInt(20 + length));
        parts = new ArrayList<>();
        for (var node : root.getAsJsonArray("nodes")) {
            var n = node.getAsJsonObject();
            int direction = switch (n.get("name").getAsString()) {
                case "Rotor 1" -> 1;
                case "Rotor 3" -> 3;
                case "Rotor 2" -> -2;
                default -> 0;
            };
            float y = n.has("translation") ? n.getAsJsonArray("translation").get(1).getAsFloat() : 0;
            var mesh = root.getAsJsonArray("meshes").get(n.get("mesh").getAsInt()).getAsJsonObject();
            for (var primitive : mesh.getAsJsonArray("primitives")) {
                var p = primitive.getAsJsonObject();
                var attrs = p.getAsJsonObject("attributes");
                float[] xyz = vectors(bin, root, attrs.get("POSITION").getAsInt());
                float[] normals = vectors(bin, root, attrs.get("NORMAL").getAsInt());
                var ix = data(bin, root, p.get("indices").getAsInt(), 5123, 2).asShortBuffer();
                int[] indices = new int[ix.remaining()];
                for (int i = 0; i < indices.length; i++) indices[i] = Short.toUnsignedInt(ix.get());
                parts.add(new Part(y, direction, p.get("material").getAsInt(), xyz, normals,
                        indices, new int[xyz.length / 3]));
            }
        }
        if (parts.stream().mapToInt(p -> p.indices.length).sum() != TRIANGLES * 3)
            throw new IllegalArgumentException("Unexpected Ea mesh");
    }

    /** Static geometry for an item renderer. Export data stays owned by this reader. */
    public interface ItemSink {
        void begin(int rotor, int material);
        void vertex(float x, float y, float z, float nx, float ny, float nz);
    }

    public void emitItem(ItemSink sink) {
        for (Part p : parts) {
            sink.begin(p.direction,p.material);
            for (int index : p.indices) {
                int i=index*3;
                sink.vertex(p.xyz[i],p.xyz[i+1]+p.y,p.xyz[i+2],
                        p.normals[i],p.normals[i+1],p.normals[i+2]);
            }
        }
    }

    public void emit(Matrix4f pose, Matrix4f camera, EaFrame frame, Sink sink) {
        emit(pose,camera,frame,sink,0);
    }

    public void emit(Matrix4f pose, Matrix4f camera, EaFrame frame, Sink sink, double shutter) {
        if (frame.reveal < .001) return;
        float boundary = (float)(- .46 + frame.reveal * 2.2);
        float[] angles = new float[4];
        for (int rotor = 1; rotor <= 3; rotor++)
            angles[rotor] = (float)((Timing.turns(rotor, frame.age-shutter, frame.release, frame.cancel) % 1) * Math.PI * 2);
        Matrix4f local = new Matrix4f();
        Matrix4f view = new Matrix4f();
        Matrix3f normal = new Matrix3f();
        Vector3f n = new Vector3f(), eye = new Vector3f();
        for (Part p : parts) {
            // Core Spin replaces the default +/-7.5 degree node rotation at frame zero.
            int rotor = Math.abs(p.direction);
            if(shutter>0 && rotor==0) continue;
            float charge = (float)(frame.power * (1 - Timing.ease(88 + net.godwand.enuma.EaView.HOLD_TICKS - 2 * rotor, 109 + net.godwand.enuma.EaView.HOLD_TICKS - 3 * rotor, frame.release)));
            local.set(pose).translate(0, p.y, 0).rotateY(angles[rotor] * Integer.signum(p.direction));
            view.set(camera).mul(local);
            view.normal(normal);
            float lit = (float)(Timing.ease(95, 180, frame.raw) * (1 - Timing.ease(76, 92, frame.release - net.godwand.enuma.EaView.HOLD_TICKS))
                    * (1 - Timing.ease(0, 8, frame.cancel)));
            float[] xyz = p.xyz, ns = p.normals;
            for (int i = 0, j = 0; i < xyz.length; i += 3, j++) {
                normal.transform(n.set(ns[i], ns[i+1], ns[i+2])).normalize();
                view.transformPosition(eye.set(xyz[i], xyz[i+1], xyz[i+2])).negate().normalize();
                p.colors[j] = kindle(shade(p.material, n, eye, charge), p.material, lit, xyz[i+1] + p.y, frame.age);
            }
            for (int k = 0; k < p.indices.length; k += 3) {
                // The reveal travels up the blade. Break the gold edge into small facets.
                float cut = boundary - p.y - xyz[3 * p.indices[k] + 1];
                if (cut < .06f && cut < (((k * 709 + 37) & 255) - 127) * .00033f) continue;
                for (int j = 0; j < 3; j++) {
                    int index = p.indices[k + j], i = index * 3;
                    int color = cut < .075f ? 0xffffde85 : p.colors[index];
                    sink.vertex(local, xyz[i], xyz[i+1], xyz[i+2], color);
                }
            }
        }
    }

    // The charge burns gold-white in the inlay, in pulses that climb to the tip, over darkened steel.
    private static int kindle(int color, int id, float lit, float y, double age) {
        if (lit <= 0 || id < 6) return color;
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
        if (id == 6) return rgb(r * (1 - .45f*lit), g * (1 - .45f*lit), b * (1 - .45f*lit));
        float pulse = .5f + .5f * (float)Math.sin(5.2 * y - age * .42);
        float k = lit * (.42f + .58f * pulse * pulse * pulse) * (id == 8 ? 1 : .4f);
        return rgb(r + (255 - r) * k, g + ((id == 8 ? 232 : 96) - g) * k, b + ((id == 8 ? 168 : 30) - b) * k);
    }

    // View-space key, two reflected strips and a grazing edge. The core lights the
    // gold from underneath; leave the dark rotor panels legible even at full charge.
    private static int shade(int id, Vector3f n, Vector3f eye, float power) {
        float facing = n.dot(eye);
        if (facing < 0) {
            n.negate();
            facing = -facing;
        }
        float rx = 2 * facing * n.x - eye.x;
        float ry = 2 * facing * n.y - eye.y;
        float rz = 2 * facing * n.z - eye.z;
        float rim = 1 - facing;
        rim = rim * rim * rim;
        float key = Math.max(0, -.48f*n.x + .74f*n.y + .47f*n.z);
        float band = Math.max(0, 1 - 4.8f * Math.abs(ry + .35f*rx - .38f));
        float pin = Math.max(0, -.54f*rx + .65f*ry + .535f*rz);
        pin *= pin; pin *= pin; pin *= pin; pin *= pin;
        float shine = .68f*band*band + pin*pin + .56f*rim;
        float fill = .28f + .52f*key + .15f*(n.y + 1) + .16f*rim;
        float bounce = power * (.25f + .75f*Math.max(0, -n.y));
        return switch (id) {
            case 0 -> rgb(270*fill + 149*shine + 55*bounce, 190*fill + 140*shine, 67*fill + 132*shine);
            case 1 -> rgb(22*fill + 70*shine + 45*bounce, 25*fill + 78*shine, 73*fill + 111*shine);
            case 2 -> rgb(282*fill + 153*shine + 39*bounce, 228*fill + 162*shine, 125*fill + 151*shine);
            case 3 -> rgb(145*fill + 128*shine + 62*bounce, 75*fill + 88*shine, 31*fill + 66*shine);
            case 4 -> rgb(47*fill + 67*shine + 37*bounce, 9*fill + 24*shine, 17*fill + 36*shine);
            case 5 -> rgb(81*fill + 112*shine + 65*bounce, 28*fill + 77*shine, 105*fill + 138*shine);
            case 6 -> rgb(25 + 71*fill + 36*shine + 19*power, 3 + 9*shine, 12 + 12*fill + 17*shine);
            case 7 -> rgb(133 + 76*fill + 44*power, 5 + 12*shine + 9*power, 24 + 17*shine + 12*power);
            case 8 -> rgb(255, 29 + 97*power*power + 25*shine, 43 + 67*power*power + 24*shine);
            default -> throw new IllegalArgumentException("Unexpected Ea material " + id);
        };
    }

    private static int rgb(float r, float g, float b) {
        return 0xff000000 | Math.min(255, (int)r) << 16 | Math.min(255, (int)g) << 8 | Math.min(255, (int)b);
    }
}
