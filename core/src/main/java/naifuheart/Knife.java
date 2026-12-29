package naifuheart;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * The converted knife (skymage.bin) and the poses of its clips. No drawing here.
 *
 * <p>Transforms are three rows of four floats for column vectors, the layout the shaders read.
 */
final class Knife {
    static final int ARMS = 115, RIGHT = 15, LEFT = 13, PARTS = RIGHT + LEFT, BONES = ARMS + PARTS, SECTIONS = 17;
    static final int ARM_KEY = 7, PART_KEY = 8;     // rotation, position and, for a part, scale
    static final float FRAME_RATE = 60;

    // Same order as in the converter.
    static final int IDLE = 0, EQUIP = 1, ATTACK1 = 2, ATTACK3 = 4, ATTACK4 = 5, ATTACK_ALT = 6, INSPECT = 7, CLIPS = 8;
    static final int DAGGER = 1, SWORD = 3, CARD = 4, MATERIALS = 5;
    /** Kinds of effect layers: a glowing skin on a weapon, or part of a slash fixed to the camera. */
    static final int DECORATION = 0, STREAKS = 2, ARC = 5;

    record Section(int first, int count, int material, int bone) {}
    record Picture(Format format, int width, int height, int levels, ByteBuffer data) {}
    /** Decorates a section, or belongs to a slash if {@code section} is -1. */
    record Layer(int first, int count, int clip, int section, int kind, int[] pictures, float delay, float life,
                 float[] constants, float[] slide, float[] second, float[] fade) {}
    /** {@code shown} has a bit per section; {@code centres} follow the sections through the clip. */
    record Clip(int frames, float[] arms, float[] parts, int[] shown, Vec[] centres) {}
    record Box(Vec low, Vec high) {
        Vec centre() { return low.plus(high).times(.5f); }
    }

    static final class Pose {
        final float[] arms = new float[ARMS * ARM_KEY], parts = new float[PARTS * PART_KEY];
        int shown;

        boolean shows(int section) { return (shown >> section & 1) != 0; }
    }

    final int[] parents = new int[ARMS];
    final float[][] inverse = new float[BONES][12];
    final int camera, rightPoint, leftPoint, vertexCount;
    final ByteBuffer vertices, influences, indices;     // position, normal and uv; four bones and weights; 32 bit
    final Section[] sections = new Section[SECTIONS];
    final Box[] boxes = new Box[SECTIONS];
    final Layer[] layers;
    final Clip[] clips = new Clip[CLIPS];
    final Picture[][] materials = new Picture[MATERIALS][4];
    final Picture[] pictures;

    /** Keeps slices of {@code file} for the geometry and the pictures. */
    Knife(ByteBuffer file) {
        file.order(ByteOrder.LITTLE_ENDIAN);
        require(file.getInt() == 0x3741484e && file.getInt() == ARMS && file.getInt() == RIGHT && file.getInt() == LEFT, "header");
        camera = file.getInt();
        rightPoint = file.getInt();
        leftPoint = file.getInt();
        for (int i = 0; i < ARMS; ++i) {
            parents[i] = file.getInt();
            require(parents[i] >= -1 && parents[i] < i, "bones");
        }
        for (float[] m : inverse) read(file, m);
        vertexCount = file.getInt();
        int indexCount = file.getInt();
        require(file.getInt() == SECTIONS, "sections");
        vertices = take(file, vertexCount * 32);
        influences = take(file, vertexCount * 8);
        indices = take(file, indexCount * 4);
        for (int i = 0; i < SECTIONS; ++i) {
            int first = file.getInt(), count = file.getInt(), material = file.getInt();
            file.getInt();      // which mesh it came from
            sections[i] = new Section(first, count, material, file.getInt());
            require(first >= 0 && count > 0 && first + count <= indexCount && material < MATERIALS && sections[i].bone < BONES, "section");
            boxes[i] = box(sections[i]);
        }
        layers = new Layer[file.getInt()];
        for (int i = 0; i < layers.length; ++i) {
            layers[i] = new Layer(file.getInt(), file.getInt(), file.getInt(), file.getInt(), file.getInt(),
                    new int[] {file.getInt(), file.getInt(), file.getInt()}, file.getFloat(), file.getFloat(),
                    read(file, new float[20]), read(file, new float[16]), read(file, new float[16]), read(file, new float[16]));
        }
        for (int c = 0; c < CLIPS; ++c) {
            int frames = file.getInt();
            require(frames > 1 && frames < 1000, "clip");
            clips[c] = new Clip(frames, read(file, new float[frames * ARMS * ARM_KEY]), read(file, new float[frames * PARTS * PART_KEY]),
                    new int[frames], new Vec[frames * SECTIONS]);
            for (int f = 0; f < frames; ++f) clips[c].shown[f] = file.getInt();
        }
        for (Picture[] material : materials) for (int i = 0; i < 4; ++i) material[i] = picture(file);
        pictures = new Picture[file.getInt()];
        for (int i = 0; i < pictures.length; ++i) pictures[i] = picture(file);
        require(!file.hasRemaining(), "end");

        Pose pose = new Pose();
        for (int c = 0; c < CLIPS; ++c) {
            for (int f = 0; f < clips[c].frames; ++f) {
                sample(c, f, pose);
                float[][] bones = place(pose);
                for (int s = 0; s < SECTIONS; ++s) clips[c].centres[f * SECTIONS + s] = onSection(bones, s, boxes[s].centre());
            }
        }
    }

    void sample(int clip, float frame, Pose out) {
        Clip c = clips[clip];
        int i = Math.min((int) Math.max(frame, 0), c.frames - 1), j = Math.min(i + 1, c.frames - 1);
        float t = Vec.clamp(frame - i);
        for (int b = 0; b < ARMS; ++b)
            mix(c.arms, (i * ARMS + b) * ARM_KEY, c.arms, (j * ARMS + b) * ARM_KEY, t, out.arms, b * ARM_KEY, ARM_KEY);
        for (int b = 0; b < PARTS; ++b)
            mixPart(c.parts, (i * PARTS + b) * PART_KEY, c.parts, (j * PARTS + b) * PART_KEY, t, out.parts, b * PART_KEY);
        out.shown = c.shown[i];
    }

    /** Bones in view space. */
    float[][] place(Pose pose) {
        float[][] out = new float[BONES][];
        for (int i = 0; i < ARMS; ++i) {
            out[i] = matrix(pose.arms, i * ARM_KEY, 1);
            if (parents[i] >= 0) out[i] = times(out[parents[i]], out[i]);
        }
        // Unreal has X forward, Y right and Z up.
        float[] m = out[camera];
        float[] view = {
            m[1], m[5], m[9], -(m[1] * m[3] + m[5] * m[7] + m[9] * m[11]),
            m[2], m[6], m[10], -(m[2] * m[3] + m[6] * m[7] + m[10] * m[11]),
            m[0], m[4], m[8], -(m[0] * m[3] + m[4] * m[7] + m[8] * m[11])};
        for (int i = 0; i < ARMS; ++i) out[i] = times(view, out[i]);
        for (int i = 0; i < PARTS; ++i)
            out[ARMS + i] = times(out[i < RIGHT ? rightPoint : leftPoint], matrix(pose.parts, i * PART_KEY, pose.parts[i * PART_KEY + 7]));
        return out;
    }

    Vec onSection(float[][] bones, int section, Vec p) {
        int bone = sections[section].bone;
        float[] m = times(bones[bone], inverse[bone]);
        return new Vec(m[0] * p.x() + m[1] * p.y() + m[2] * p.z() + m[3],
                       m[4] * p.x() + m[5] * p.y() + m[6] * p.z() + m[7],
                       m[8] * p.x() + m[9] * p.y() + m[10] * p.z() + m[11]);
    }

    static float[] times(float[] a, float[] b) {
        float[] m = new float[12];
        for (int r = 0; r < 12; r += 4) {
            for (int c = 0; c < 4; ++c) m[r + c] = a[r] * b[c] + a[r + 1] * b[4 + c] + a[r + 2] * b[8 + c];
            m[r + 3] += a[r + 3];
        }
        return m;
    }

    private static float[] matrix(float[] key, int at, float s) {
        float x = key[at], y = key[at + 1], z = key[at + 2], w = key[at + 3];
        return new float[] {
            s * (1 - 2 * (y * y + z * z)), s * 2 * (x * y - z * w), s * 2 * (x * z + y * w), key[at + 4],
            s * 2 * (x * y + z * w), s * (1 - 2 * (x * x + z * z)), s * 2 * (y * z - x * w), key[at + 5],
            s * 2 * (x * z - y * w), s * 2 * (y * z + x * w), s * (1 - 2 * (x * x + y * y)), key[at + 6]};
    }

    /** Hidden parts are parked far away. Never sweep one across the screen between two frames. */
    static void mixPart(float[] a, int i, float[] b, int j, float t, float[] out, int at) {
        float x = a[i + 4] - b[j + 4], y = a[i + 5] - b[j + 5], z = a[i + 6] - b[j + 6];
        if (x * x + y * y + z * z > 100 * 100) System.arraycopy(a, i, out, at, PART_KEY);
        else mix(a, i, b, j, t, out, at, PART_KEY);
    }

    /** Blends two keys of {@code size} floats. {@code out} may be one of the inputs. */
    static void mix(float[] a, int i, float[] b, int j, float t, float[] out, int at, int size) {
        float cos = a[i] * b[j] + a[i + 1] * b[j + 1] + a[i + 2] * b[j + 2] + a[i + 3] * b[j + 3];
        float sign = cos < 0 ? -1 : 1, s = 1 - t, u = t;
        cos *= sign;
        if (cos < 1 - 1e-5f) {
            double sin = Math.sqrt(1 - cos * cos), angle = Math.atan2(sin, cos);
            s = (float) (Math.sin(s * angle) / sin);
            u = (float) (Math.sin(u * angle) / sin);
        }
        u *= sign;
        float x = a[i] * s + b[j] * u, y = a[i + 1] * s + b[j + 1] * u, z = a[i + 2] * s + b[j + 2] * u, w = a[i + 3] * s + b[j + 3] * u;
        float l = 1 / (float) Math.sqrt(x * x + y * y + z * z + w * w);
        for (int k = 4; k < size; ++k) out[at + k] = a[i + k] + (b[j + k] - a[i + k]) * t;
        out[at] = x * l;
        out[at + 1] = y * l;
        out[at + 2] = z * l;
        out[at + 3] = w * l;
    }

    private Box box(Section section) {
        float[] low = new float[3], high = new float[3];
        Arrays.fill(low, 1e9f);
        Arrays.fill(high, -1e9f);
        for (int i = 0; i < section.count; ++i) {
            int vertex = indices.getInt((section.first + i) * 4);
            require(vertex >= 0 && vertex < vertexCount, "index");
            for (int k = 0; k < 3; ++k) {
                float x = vertices.getFloat(vertex * 32 + k * 4);
                low[k] = Math.min(low[k], x);
                high[k] = Math.max(high[k], x);
            }
        }
        return new Box(new Vec(low[0], low[1], low[2]), new Vec(high[0], high[1], high[2]));
    }

    private static Picture picture(ByteBuffer file) {
        Format format = Format.of(file.getInt());
        int width = file.getInt(), height = file.getInt(), levels = file.getInt(), size = 0;
        for (int i = 0; i < levels; ++i) size += format.bytes(width >> i, height >> i);
        require(file.getInt() == size, "picture");
        return new Picture(format, width, height, levels, take(file, size));
    }

    private static ByteBuffer take(ByteBuffer file, int size) {
        ByteBuffer part = file.slice(file.position(), size).order(ByteOrder.LITTLE_ENDIAN);
        file.position(file.position() + size);
        return part;
    }

    private static float[] read(ByteBuffer file, float[] out) {
        file.asFloatBuffer().get(out);
        file.position(file.position() + out.length * 4);
        return out;
    }

    private static void require(boolean condition, String what) {
        if (!condition) throw new IllegalArgumentException("skymage.bin is damaged: " + what);
    }
}
