package naifuheart;

import static naifuheart.Vec.smooth;

import java.nio.ByteBuffer;

/**
 * Reusable builder for view-space trails, ribbons, flashes, and sparks.
 * Knife implementations call these primitives from {@link KnifeSpec#buildEffects}.
 */
public final class FxBuilder {
    public static final int LIMIT = 12000, STRIDE = 28;        // vertices; position, uv, age and kind
    public static final int TRAIL = 0, RIBBON = 1, FLASH = 2, DARK_STAR = 3, STAR = 4, STREAK = 5, FLAME = 6;

    private final Knife knife;
    private ByteBuffer out;

    FxBuilder(Knife knife) { this.knife = knife; }

    void reset(ByteBuffer out) { this.out = out; }

    public Knife knife() { return knife; }

    public static float random(int seed) {
        float x = (float) Math.sin(seed * 12.9898f) * 43758.547f;
        return x - (float) Math.floor(x);
    }

    public void vertex(Vec p, float u, float v, float age, int kind) {
        if (out.remaining() < STRIDE) return;
        out.putFloat(p.x()).putFloat(p.y()).putFloat(p.z()).putFloat(u).putFloat(v).putFloat(age).putFloat(kind);
    }

    /** Two pairs of corners from u = -1 to 1, with a v and an age each. */
    public void quad(Vec a, Vec b, Vec c, Vec d, float v0, float v1, float age0, float age1, int kind) {
        if (out.remaining() < 6 * STRIDE) return;
        vertex(a, -1, v0, age0, kind);
        vertex(b, 1, v0, age0, kind);
        vertex(c, -1, v1, age1, kind);
        vertex(c, -1, v1, age1, kind);
        vertex(b, 1, v0, age0, kind);
        vertex(d, 1, v1, age1, kind);
    }

    public void sprite(Vec centre, float width, float height, float strength, int kind, float turn) {
        float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
        Vec x = new Vec(c * width, s * width, 0), y = new Vec(-s * height, c * height, 0);
        quad(centre.minus(x).minus(y), centre.plus(x).minus(y), centre.minus(x).plus(y), centre.plus(x).plus(y), -1, 1, strength, strength, kind);
    }

    /** A band of {@code count} points, narrowest at the back. */
    public void band(Vec[] point, Vec[] side, float[] strength, int count, int steps, int kind) {
        for (int i = 0; i + 1 < count; ++i)
            quad(point[i].minus(side[i]), point[i].plus(side[i]), point[i + 1].minus(side[i + 1]), point[i + 1].plus(side[i + 1]),
                    (float) i / steps, (float) (i + 1) / steps, strength[i], strength[i + 1], kind);
    }

    /** Small stars thrown outwards. {@code age} in frames. */
    public void burst(Vec centre, float age, float life, float radius, int count, int seed) {
        for (int i = 0; i < count; ++i) {
            int s = seed * 131 + i * 17;
            float mine = life * (.45f + .55f * random(s)), k = age / mine;
            if (k < 0 || k > 1) continue;
            float angle = random(s + 1) * (float) (2 * Math.PI), reach = radius * (.25f + .75f * random(s + 2)) * (1 - (1 - k) * (1 - k));
            Vec p = centre.plus((float) Math.cos(angle) * reach, (float) Math.sin(angle) * reach + k * 2, (random(s + 3) - .5f) * reach);
            float size = (.3f + .7f * random(s + 4) * random(s + 6)) * centre.z() * .011f;
            sprite(p, size, size * 1.25f, 1 - k * k, random(s + 5) < .62f ? DARK_STAR : STAR, 0);
        }
    }

    /** Motion trail behind a section's center across recent clip frames. */
    public void sectionTrail(int clip, int section, float frame, float fade, int steps, float stepFrames, float widthScale, int kind) {
        if (clip < 0 || clip >= knife.clipCount || section < 0 || section >= knife.sectionCount) return;
        Knife.Clip c = knife.clips[clip];
        Vec size = knife.boxes[section].high().minus(knife.boxes[section].low());
        float half = .5f * Math.min(size.z(), Math.max(size.x(), size.y()));
        int count = 0;
        Vec[] point = new Vec[steps + 1], side = new Vec[steps + 1];
        for (; count <= steps; ++count) {
            float f = frame - count * stepFrames;
            int i = (int) Math.floor(f);
            if (i < 0 || i >= c.frames() || !c.shows(i, section)) break;
            int j = Math.min(i + 1, c.frames() - 1);
            if (!c.shows(j, section)) j = i;
            point[count] = c.centre(i, section, knife.sectionCount).to(c.centre(j, section, knife.sectionCount), f - i);
        }
        if (count < 3) return;
        float[] strength = new float[steps + 1];
        for (int i = 0; i < count; ++i) {
            Vec d = point[Math.max(i - 1, 0)].minus(point[Math.min(i + 1, count - 1)]);
            strength[i] = smooth(.8f, 4, d.length() / (stepFrames * 2)) * fade;
            side[i] = d.cross(point[i]).unit().times(half * widthScale * (1 - .7f * i / steps));
        }
        band(point, side, strength, count, steps, kind);
    }
}
