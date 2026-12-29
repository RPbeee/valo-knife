package naifuheart;

import static naifuheart.Knife.*;
import static naifuheart.Vec.smooth;

/** Which clip plays, and what it looks like. Times are in seconds. */
final class Animator {
    static final int PALM_CARD = 8;         // the sixth card of the inspect, tossed over the palm

    /** The form an attack starts with and the frames in which it breaks apart, read off reference footage. */
    record Swing(int section, float from, float to) {}
    private static final Swing[] SWINGS = {
        new Swing(2, 27.5f, 42), new Swing(3, 27.5f, 40), new Swing(3, 28, 42), new Swing(4, 26, 42), new Swing(16, 45, 57)};

    final Knife knife;
    int clip = IDLE, last = IDLE;
    double at = -100, lastAt = -100;
    private double clicked = -100;
    private int pending;
    private boolean attackWas, altWas, inspectWas;
    private float[] from;                   // arms to blend from, if any

    Animator(Knife knife) { this.knife = knife; }

    static Swing swing(int clip) { return clip >= ATTACK1 && clip <= ATTACK_ALT ? SWINGS[clip - ATTACK1] : null; }

    /** Frames before the next action may start. The combo repeats every half second. */
    private static float busy(int clip) { return clip == ATTACK_ALT ? 60 : clip == IDLE || clip == INSPECT ? 0 : 30; }

    float frame(double t) { return (float) ((t - at) * FRAME_RATE); }
    boolean playing(double t) { return clip != IDLE && frame(t) < knife.clips[clip].frames() - 1; }

    void play(int next, double start, double t) {
        from = null;
        if (next != EQUIP) {
            Pose now = new Pose();
            pose(t, now);
            from = now.arms;
        }
        last = clip;
        lastAt = at;
        clip = next;
        at = start;
    }

    void equip(double t) {
        clip = last = IDLE;
        at = lastAt = clicked = -100;
        pending = 0;
        attackWas = altWas = inspectWas = false;
        play(EQUIP, t, t);
    }

    void update(double t, boolean attack, boolean alt, boolean inspect) {
        if (!playing(t)) clip = IDLE;
        if (t > clicked + .32) pending = 0;
        if (attack && !attackWas || alt && !altWas) {
            pending = alt && !altWas ? 2 : 1;
            clicked = t;
        }
        int action = pending != 0 ? pending : alt ? 2 : attack ? 1 : 0;
        float age = frame(t), wait = busy(clip);
        if ((clip == IDLE || age >= wait) && (action != 0 || inspect && !inspectWas)) {
            int next = INSPECT;
            if (action == 2) next = ATTACK_ALT;
            else if (action == 1) next = clip >= ATTACK1 && clip < ATTACK4 && age < 60 ? clip + 1 : ATTACK1;
            // Keep the exact rhythm whatever the game's frame rate is.
            double ready = at + wait / FRAME_RATE;
            play(next, clip != IDLE && wait > 0 && t - ready < .1 ? ready : t, t);
            pending = 0;
        }
        attackWas = attack;
        altWas = alt;
        inspectWas = inspect;
    }

    void pose(double t, Pose out) {
        float idle = (float) (Math.max(t, 0) % ((knife.clips[IDLE].frames() - 1) / (double) FRAME_RATE) * FRAME_RATE);
        if (!playing(t)) {
            knife.sample(IDLE, idle, out);
            return;
        }
        float f = frame(t), left = knife.clips[clip].frames() - 1 - f;
        knife.sample(clip, f, out);
        // The weapon keeps its place in the hand from the first frame on.
        if (from != null && f < 6)
            for (int i = 0; i < ARMS; ++i)
                if (i != knife.rightPoint && i != knife.leftPoint)
                    mix(from, i * ARM_KEY, out.arms, i * ARM_KEY, smooth(0, 6, f), out.arms, i * ARM_KEY, ARM_KEY);
        if (left < 12) {
            Pose rest = new Pose();
            knife.sample(IDLE, idle, rest);
            float k = smooth(0, 12, left);
            for (int i = 0; i < ARMS; ++i) mix(rest.arms, i * ARM_KEY, out.arms, i * ARM_KEY, k, out.arms, i * ARM_KEY, ARM_KEY);
            for (int i = 0; i < PARTS; ++i) mixPart(rest.parts, i * PART_KEY, out.parts, i * PART_KEY, k, out.parts, i * PART_KEY);
        }
    }

    Look look(double t, int section) {
        Look l = new Look();
        if (!playing(t)) return l;
        float f = frame(t);
        int[] shown = knife.clips[clip].shown();
        int start = (int) f;
        while (start > 0 && (shown[start - 1] >> section & 1) != 0) --start;
        Swing cut = swing(clip);
        boolean cutting = cut != null && cut.section == section && start < cut.from;     // the form the attack starts with
        if (start > 0 && !cutting) l.since = f - start;
        if (knife.sections[section].material() == CARD) {
            if (clip == INSPECT && section != PALM_CARD) {
                // The five hovering cards flash once as they turn, keep their light, then burn away together.
                float peak = section == 13 ? 6 : 4.4f;
                l.glow = smooth(peak - 2, peak - .5f, l.since) * (1 - smooth(peak + .6f, peak + 2.8f, l.since));
                l.lit = 1;
                l.gone = Vec.clamp((f - 98.5f) / 16);
                l.alpha = l.gone < 1 ? 1 : 0;
            } else if (clip == INSPECT) l.lit = smooth(62, 68, f) * (1 - smooth(86, 92, f)) * .9f;
            else l.lit = clip == ATTACK3 || clip == ATTACK4 ? 0 : .6f * (1 - smooth(8, 24, l.since));
        } else if (l.since < 40) {
            float ahead = 1 - Math.min((l.since + 1) / (clip == INSPECT ? 13 : 22), 1);
            l.reach = ahead > 0 ? 1 - ahead * ahead : 2;
            l.glow = 1 - (clip == INSPECT ? smooth(4, 16, l.since) : smooth(6, 21, l.since));
        }
        if (cutting && f > cut.from) {
            float p = (f - cut.from) / (cut.to - cut.from);
            l.reach = 1 - p;
            l.ragged = .12f;
            if (clip == ATTACK_ALT) {       // the head smoulders from its tip, then the whole sword goes at once
                l.reach = p < .84f ? 1 - .3f * p : Math.max(.8f - .8f * (p - .84f) / .16f, 0);
                l.ragged = p < .84f ? .12f : 1.2f;
                l.glow = smooth(.8f, .9f, p) * .9f;
            }
            l.breaking = true;
        }
        return l;
    }
}
