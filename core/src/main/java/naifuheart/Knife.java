package naifuheart;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * A converted knife model (.bin) and the poses of its clips. No drawing here.
 *
 * <p>Supports both the legacy {@code NHA7} format (used by {@code skymage.bin}) and the generalized {@code NHA8}
 * format (variable material/clip counts, hierarchical weapon {@code partParents}, uncompressed textures, and optional
 * fallback material slots).
 *
 * <p>Transforms are three rows of four floats for column vectors, the layout the shaders read.
 */
final class Knife {
    static final int MAGIC_V7 = 0x3741484e;         // "NHA7"
    static final int MAGIC_V8 = 0x3841484e;         // "NHA8"
    static final int ARM_KEY = 7, PART_KEY = 8;     // rotation, position and, for a part, scale
    static final float FRAME_RATE = 60;
    static final int MAX_SECTIONS = 64;

    /** Kinds of effect layers: a glowing skin on a weapon, or part of a slash fixed to the camera. */
    static final int DECORATION = 0, STREAKS = 2, ARC = 5;

    record Section(int first, int count, int material, int bone) {}
    record Picture(Format format, int width, int height, int levels, ByteBuffer data) {}
    /** Decorates a section, or belongs to a slash if {@code section} is -1. */
    record Layer(int first, int count, int clip, int section, int kind, int[] pictures, float delay, float life,
                 float[] constants, float[] slide, float[] second, float[] fade) {}
    /** {@code shown} has a bit per section; {@code centres} follow the sections through the clip. */
    record Clip(int frames, float[] arms, float[] parts, long[] shown, Vec[] centres) {
        boolean shows(int frame, int section) { return (shown[frame] >>> section & 1L) != 0; }
        Vec centre(int frame, int section, int sectionCount) { return centres[frame * sectionCount + section]; }
    }
    record Box(Vec low, Vec high) {
        Vec centre() { return low.plus(high).times(.5f); }
    }

    static final class Pose {
        final float[] arms, parts;
        long shown;

        Pose(int armsCount, int partsCount) {
            this.arms = new float[armsCount * ARM_KEY];
            this.parts = new float[partsCount * PART_KEY];
        }

        boolean shows(int section) { return (shown >>> section & 1L) != 0; }
    }

    final int armsCount, rightCount, leftCount, partsCount, boneCount, sectionCount, materialCount, clipCount;
    final int[] parents;
    final int[] partParents;
    final float[][] inverse;
    final int camera, rightPoint, leftPoint, vertexCount;
    final ByteBuffer vertices, influences, indices;     // position, normal and uv; four bones and weights; 32 bit
    final Section[] sections;
    final Box[] boxes;
    final Layer[] layers;
    final Clip[] clips;
    final Picture[][] materials;
    final Picture[] pictures;

    Knife(ByteBuffer file) {
        this(file, SkymageKnife.INSTANCE);
    }

    /** Keeps slices of {@code file} for the geometry and the pictures. */
    Knife(ByteBuffer file, KnifeSpec spec) {
        file.order(ByteOrder.LITTLE_ENDIAN);
        int magic = file.getInt();
        boolean v8;
        if (magic == MAGIC_V7) v8 = false;
        else if (magic == MAGIC_V8) v8 = true;
        else throw new IllegalArgumentException("Model file is damaged: header 0x" + Integer.toHexString(magic));

        armsCount = file.getInt();
        rightCount = file.getInt();
        leftCount = file.getInt();
        partsCount = rightCount + leftCount;
        boneCount = armsCount + partsCount;
        require(armsCount >= 0 && rightCount >= 0 && leftCount >= 0 && boneCount > 0 && boneCount <= Gpu.MAX_BONES, "bone counts");

        if (v8) {
            materialCount = file.getInt();
            clipCount = file.getInt();
            file.getInt();      // reserved flags
        } else {
            materialCount = spec.legacyMaterials();
            clipCount = spec.legacyClips();
        }
        require(materialCount >= 0 && clipCount > 0, "layout counts");

        camera = file.getInt();
        rightPoint = file.getInt();
        leftPoint = file.getInt();
        require(camera >= -1 && camera < armsCount, "camera");
        require(rightPoint >= -1 && rightPoint < armsCount, "rightPoint");
        require(leftPoint >= -1 && leftPoint < armsCount, "leftPoint");

        parents = new int[armsCount];
        for (int i = 0; i < armsCount; ++i) {
            parents[i] = file.getInt();
            require(parents[i] >= -1 && parents[i] < i, "bones");
        }
        partParents = new int[partsCount];
        if (v8) {
            for (int i = 0; i < partsCount; ++i) {
                partParents[i] = file.getInt();
                require(partParents[i] >= -1 && partParents[i] < i, "part bones");
            }
        } else {
            Arrays.fill(partParents, -1);
        }

        inverse = new float[boneCount][12];
        for (float[] m : inverse) read(file, m);

        vertexCount = file.getInt();
        int indexCount = file.getInt();
        sectionCount = file.getInt();
        require(vertexCount > 0 && indexCount > 0 && sectionCount >= 0 && sectionCount <= MAX_SECTIONS, "geometry");
        vertices = take(file, vertexCount * 32);
        influences = take(file, vertexCount * 8);
        indices = take(file, indexCount * 4);

        sections = new Section[sectionCount];
        boxes = new Box[sectionCount];
        for (int i = 0; i < sectionCount; ++i) {
            int first = file.getInt(), count = file.getInt(), material = file.getInt();
            file.getInt();      // which mesh it came from
            sections[i] = new Section(first, count, material, file.getInt());
            require(first >= 0 && count > 0 && first + count <= indexCount && material >= 0 && material < materialCount
                    && sections[i].bone >= 0 && sections[i].bone < boneCount, "section");
            boxes[i] = box(sections[i]);
        }

        layers = new Layer[file.getInt()];
        for (int i = 0; i < layers.length; ++i) {
            layers[i] = new Layer(file.getInt(), file.getInt(), file.getInt(), file.getInt(), file.getInt(),
                    new int[] {file.getInt(), file.getInt(), file.getInt()}, file.getFloat(), file.getFloat(),
                    read(file, new float[20]), read(file, new float[16]), read(file, new float[16]), read(file, new float[16]));
        }

        clips = new Clip[clipCount];
        for (int c = 0; c < clipCount; ++c) {
            int frames = file.getInt();
            require(frames > 1 && frames < 10000, "clip");
            clips[c] = new Clip(frames, read(file, new float[frames * armsCount * ARM_KEY]),
                    read(file, new float[frames * partsCount * PART_KEY]), new long[frames], new Vec[frames * sectionCount]);
            for (int f = 0; f < frames; ++f) {
                clips[c].shown[f] = v8 && sectionCount > 32 ? file.getLong() : Integer.toUnsignedLong(file.getInt());
            }
        }

        materials = new Picture[materialCount][4];
        for (int m = 0; m < materialCount; ++m) {
            for (int i = 0; i < 4; ++i) materials[m][i] = picture(file, v8, i);
        }
        pictures = new Picture[file.getInt()];
        for (int i = 0; i < pictures.length; ++i) pictures[i] = picture(file, v8, -1);
        require(!file.hasRemaining(), "end");

        Pose pose = newPose();
        for (int c = 0; c < clipCount; ++c) {
            for (int f = 0; f < clips[c].frames; ++f) {
                sample(c, f, pose);
                float[][] bones = place(pose);
                for (int s = 0; s < sectionCount; ++s) clips[c].centres[f * sectionCount + s] = onSection(bones, s, boxes[s].centre());
            }
        }
    }

    Pose newPose() { return new Pose(armsCount, partsCount); }

    void sample(int clip, float frame, Pose out) {
        Clip c = clips[clip];
        int i = Math.min((int) Math.max(frame, 0), c.frames - 1), j = Math.min(i + 1, c.frames - 1);
        float t = Vec.clamp(frame - i);
        for (int b = 0; b < armsCount; ++b)
            mix(c.arms, (i * armsCount + b) * ARM_KEY, c.arms, (j * armsCount + b) * ARM_KEY, t, out.arms, b * ARM_KEY, ARM_KEY);
        for (int b = 0; b < partsCount; ++b)
            mixPart(c.parts, (i * partsCount + b) * PART_KEY, c.parts, (j * partsCount + b) * PART_KEY, t, out.parts, b * PART_KEY);
        out.shown = c.shown[i];
    }

    /** Bones in view space. */
    float[][] place(Pose pose) {
        float[][] out = new float[boneCount][];
        for (int i = 0; i < armsCount; ++i) {
            out[i] = matrix(pose.arms, i * ARM_KEY, 1);
            if (parents[i] >= 0) out[i] = times(out[parents[i]], out[i]);
        }
        if (camera >= 0) {
            // Unreal has X forward, Y right and Z up.
            float[] m = out[camera];
            float[] view = {
                m[1], m[5], m[9], -(m[1] * m[3] + m[5] * m[7] + m[9] * m[11]),
                m[2], m[6], m[10], -(m[2] * m[3] + m[6] * m[7] + m[10] * m[11]),
                m[0], m[4], m[8], -(m[0] * m[3] + m[4] * m[7] + m[8] * m[11])};
            for (int i = 0; i < armsCount; ++i) out[i] = times(view, out[i]);
        }
        for (int i = 0; i < partsCount; ++i) {
            int parent = partParents[i] >= 0 ? armsCount + partParents[i] : (i < rightCount ? rightPoint : leftPoint);
            float[] local = matrix(pose.parts, i * PART_KEY, pose.parts[i * PART_KEY + 7]);
            out[armsCount + i] = parent >= 0 ? times(out[parent], local) : local;
        }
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

    private static Picture picture(ByteBuffer file, boolean v8, int materialSlot) {
        int code = file.getInt();
        int width = file.getInt(), height = file.getInt(), levels = file.getInt(), byteSize = file.getInt();
        if (v8 && code == 0 && width == 0 && height == 0 && levels == 0 && byteSize == 0) {
            return fallbackPicture(materialSlot);
        }
        Format format = Format.of(code);
        int size = 0;
        for (int i = 0; i < levels; ++i) size += format.bytes(width >> i, height >> i);
        require(byteSize == size, "picture");
        return new Picture(format, width, height, levels, take(file, size));
    }

    /** 1x1 fallback texture when an NHA8 material slot is omitted. */
    private static Picture fallbackPicture(int slot) {
        byte[] px = switch (slot) {
            case 0 -> new byte[] {(byte) 255, (byte) 255, (byte) 255, (byte) 255};   // color: white
            case 1 -> new byte[] {(byte) 255, 0, 0, (byte) 255};                      // mask: AO=1, no emissive
            case 2 -> new byte[] {(byte) 128, (byte) 128, (byte) 255, (byte) 255};    // normal: flat +Z
            case 3 -> new byte[] {0, (byte) 128, (byte) 128, (byte) 255};             // material: metal=0, rough=0.5, spec=0.5
            default -> new byte[] {0, 0, 0, 0};                                       // effect picture
        };
        ByteBuffer buf = ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN);
        buf.put(px).flip();
        return new Picture(Format.RGBA8, 1, 1, 1, buf);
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
        if (!condition) throw new IllegalArgumentException("Model file is damaged: " + what);
    }
}
