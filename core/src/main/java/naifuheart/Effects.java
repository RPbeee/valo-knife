package naifuheart;

import static naifuheart.Knife.*;
import static naifuheart.Vec.smooth;

import java.nio.ByteBuffer;

/** Trails, flashes and sparks. A function of the clip time only, so it looks the same at any frame rate. */
final class Effects {
    static final int LIMIT = 12000, STRIDE = 28;        // vertices; position, uv, age and kind
    private static final int TRAIL = 0, RIBBON = 1, FLASH = 2, DARK_STAR = 3, STAR = 4, STREAK = 5, FLAME = 6;
    private static final int[] DEALT = {15, 11, 14, 10, 13};

    private final Knife knife;
    private ByteBuffer out;

    Effects(Knife knife) { this.knife = knife; }

    /** Appends triangles to {@code out}, which has room for LIMIT vertices. */
    void build(Animator anim, double t, Pose pose, float[][] bones, ByteBuffer out) {
        this.out = out;
        if (!anim.playing(t)) return;
        float frame = anim.frame(t);
        for (int s = 1; s < SECTIONS; ++s) {
            if (!pose.shows(s)) continue;
            Look look = anim.look(t, s);
            if (look.lit >= 1 && anim.clip == INSPECT && s != Animator.PALM_CARD) hovering(bones, s, look, s);
            else if (knife.sections[s].material() == CARD) trail(anim.clip, s, frame, look);
            else if (look.since < 60) appear(anim.clip, knife.onSection(bones, s, knife.boxes[s].centre()), look.since, anim.clip * 7 + s);
        }
        if (anim.clip == INSPECT) deal(frame);
        Animator.Swing s = Animator.swing(anim.clip);
        if (s != null) burst(knife.onSection(bones, s.section(), knife.boxes[s.section()].centre()), frame - s.from(), 30, 15, 26, anim.clip * 13);
    }

    private static float random(int seed) {
        float x = (float) Math.sin(seed * 12.9898f) * 43758.547f;
        return x - (float) Math.floor(x);
    }

    private void vertex(Vec p, float u, float v, float age, int kind) {
        if (out.remaining() < STRIDE) return;
        out.putFloat(p.x()).putFloat(p.y()).putFloat(p.z()).putFloat(u).putFloat(v).putFloat(age).putFloat(kind);
    }

    /** Two pairs of corners from u = -1 to 1, with a v and an age each. */
    private void quad(Vec a, Vec b, Vec c, Vec d, float v0, float v1, float age0, float age1, int kind) {
        if (out.remaining() < 6 * STRIDE) return;
        vertex(a, -1, v0, age0, kind);
        vertex(b, 1, v0, age0, kind);
        vertex(c, -1, v1, age1, kind);
        vertex(c, -1, v1, age1, kind);
        vertex(b, 1, v0, age0, kind);
        vertex(d, 1, v1, age1, kind);
    }

    private void sprite(Vec centre, float width, float height, float strength, int kind, float turn) {
        float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
        Vec x = new Vec(c * width, s * width, 0), y = new Vec(-s * height, c * height, 0);
        quad(centre.minus(x).minus(y), centre.plus(x).minus(y), centre.minus(x).plus(y), centre.plus(x).plus(y), -1, 1, strength, strength, kind);
    }

    /** A band of {@code count} points, narrowest at the back. */
    private void band(Vec[] point, Vec[] side, float[] strength, int count, int steps, int kind) {
        for (int i = 0; i + 1 < count; ++i)
            quad(point[i].minus(side[i]), point[i].plus(side[i]), point[i + 1].minus(side[i + 1]), point[i + 1].plus(side[i + 1]),
                    (float) i / steps, (float) (i + 1) / steps, strength[i], strength[i + 1], kind);
    }

    /** Small stars thrown outwards. {@code age} in frames. */
    private void burst(Vec centre, float age, float life, float radius, int count, int seed) {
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

    private void trail(int clip, int section, float frame, Look look) {
        Clip c = knife.clips[clip];
        Vec size = knife.boxes[section].high().minus(knife.boxes[section].low());
        float half = .5f * Math.min(size.z(), Math.max(size.x(), size.y()));
        int steps = 18, count = 0;
        Vec[] point = new Vec[steps + 1], side = new Vec[steps + 1];
        for (; count <= steps; ++count) {
            float f = frame - count * .8f;
            int i = (int) Math.floor(f);
            if (i < 0 || (c.shown()[i] >> section & 1) == 0) break;
            int j = Math.min(i + 1, c.frames() - 1);
            if ((c.shown()[j] >> section & 1) == 0) j = i;
            point[count] = c.centres()[i * SECTIONS + section].to(c.centres()[j * SECTIONS + section], f - i);
        }
        if (count < 3) return;
        float[] strength = new float[steps + 1];
        for (int i = 0; i < count; ++i) {
            Vec d = point[Math.max(i - 1, 0)].minus(point[Math.min(i + 1, count - 1)]);
            strength[i] = smooth(.8f, 4, d.length() / 1.6f) * (1 - smooth(24, 34, look.since));
            side[i] = d.cross(point[i]).unit().times(half * .8f * (1 - .7f * i / steps));
        }
        band(point, side, strength, count, steps, TRAIL);
    }

    /** The flash the dagger comes out of. */
    private void appear(int clip, Vec centre, float age, int seed) {
        boolean grand = clip == INSPECT;
        float fade = smooth(-1, 1, age) * (1 - smooth(5, 15, age));
        if (grand && age < 14) sprite(centre.plus(2, 4, 5), 26, 20, .5f * (1 - smooth(1, 14, age)), FLASH, 0);
        if (fade > 0) sprite(centre, 15, 13, fade * (clip == ATTACK_ALT ? .35f : .8f), FLASH, 0);
        if (grand) for (int i = 0; i < 12; ++i) {
            // Long violet rays, most of them slanting down from the cards towards the grip.
            float k = age / (13 + 13 * random(i + 50));
            if (k < 1) sprite(centre.plus((random(i) - .6f) * 46, (random(i + 20) - .4f) * 20, 4), (12 + 20 * random(i + 30)) * (.5f + k),
                    .8f + 3.4f * random(i + 40) * random(i + 41), smooth(-1, 1, age) * (1 - k), STREAK, (random(i + 60) - .75f) * .5f);
        }
        for (int i = 0; i < (grand ? 7 : 5); ++i) {
            float k = (age - 1 - 5 * random(seed + i)) / (10 + 8 * random(seed + i + 9));
            if (k > 0 && k < 1) sprite(centre.plus((random(seed + i + 20) - .5f) * 16, 3 * k + (random(seed + i + 40) - .6f) * 8, 1),
                    1.6f + 1.6f * random(seed + i + 60), 4 + 5 * k, (float) Math.sin(k * Math.PI) * .4f, FLAME, (random(seed + i + 80) - .5f) * .6f);
        }
        Vec front = centre.plus(0, 0, -6);
        if (grand) {
            float star = 1 - smooth(1, 9, age);
            if (age < 1.6f) {
                sprite(front, 26, .9f, 1, DARK_STAR, .72f);
                sprite(front, 26, .9f, 1, DARK_STAR, -.70f);
            }
            if (star > 0) sprite(front, 7 * star + 1, 15 * star + 1, 1, DARK_STAR, 0);
        } else {
            float star = smooth(0, 4, age) * (1 - smooth(7, 15, age));
            if (star > 0) sprite(front, 1.7f * star, 2.7f * star, 1, DARK_STAR, 0);
        }
        burst(centre, age - 3, 40, grand ? 34 : 28, 26, seed);
    }

    /** The ribbon the hand draws from card to card while it deals them in the inspect. */
    private void deal(float frame) {
        Clip c = knife.clips[INSPECT];
        Vec[] at = new Vec[7];
        float[] when = new float[7];
        for (int i = 0; i < 5; ++i) {
            int f = 0;
            while (f + 1 < c.frames() && (c.shown()[f] >> DEALT[i] & 1) == 0) ++f;
            when[i + 1] = f;
            at[i + 1] = c.centres()[f * SECTIONS + DEALT[i]];
        }
        when[0] = when[1] - 5;
        at[0] = at[1].plus(-24, -42, 0);
        when[6] = when[5] + 8;
        at[6] = at[5].plus(4, -20, 0);
        if (frame < when[0] || frame > when[5] + 14) return;
        int steps = 30, count = 0;
        Vec[] point = new Vec[steps + 1], side = new Vec[steps + 1];
        float head = Math.min(frame + 1.5f, when[5]);
        for (; count <= steps; ++count) {
            float f = head - count * .4f;
            if (f < when[0]) break;
            int i = 0;
            while (i < 5 && f > when[i + 1]) ++i;
            point[count] = Vec.catmullRom(at[Math.max(i - 1, 0)], at[i], at[i + 1], at[Math.min(i + 2, 6)], (f - when[i]) / (when[i + 1] - when[i]));
        }
        if (count < 3) return;
        float[] strength = new float[steps + 1];
        java.util.Arrays.fill(strength, (1 - smooth(0, 10, frame - head)) * (1 - .75f * smooth(33, 42, frame)));
        for (int i = 0; i < count; ++i)
            side[i] = point[Math.max(i - 1, 0)].minus(point[Math.min(i + 1, count - 1)]).cross(point[i]).unit().times(6.5f);
        band(point, side, strength, count, steps, RIBBON);
    }

    /** A glint on the upper left corner, and flames from the top once the card burns away. */
    private void hovering(float[][] bones, int section, Look look, int seed) {
        Vec low = knife.boxes[section].low(), high = knife.boxes[section].high(), corner = null, top = null;
        for (int i = 0; i < 8; ++i) {
            Vec p = knife.onSection(bones, section, new Vec((i & 1) != 0 ? high.x() : low.x(), (i & 2) != 0 ? high.y() : low.y(), (i & 4) != 0 ? high.z() : low.z()));
            if (corner == null || p.y() - p.x() > corner.y() - corner.x()) corner = p;
            if (top == null || p.y() + .3f * p.x() > top.y() + .3f * top.x()) top = p;
        }
        float glint = smooth(8, 14, look.since) * (1 - smooth(0, .05f, look.gone));
        if (glint > 0) sprite(corner, 1.1f * glint, 3.4f * glint, 1, STAR, -.95f);
        float flame = smooth(.02f, .12f, look.gone) * (1 - smooth(.5f, 1, look.gone));
        if (flame > 0) for (int i = 0; i < 2; ++i)
            sprite(top.to(corner, .12f + .5f * i * random(seed)).plus(0, 4, 0), 2.4f - i, 6 - 2 * i, flame * .8f, FLAME, -.05f);
    }
}
