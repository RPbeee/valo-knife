package naifuheart;

import static naifuheart.Knife.*;
import static naifuheart.Vec.smooth;

/**
 * Drives which clip plays and blends poses according to a {@link KnifeSpec}.
 * Supports arbitrary attack combo lengths and optional inspect loops (e.g., karambit spins).
 * Times are in seconds.
 */
final class Animator {
    final KnifeSpec spec;
    final KnifeSpec.Clips clips;
    final Knife knife;
    int clip, last, playId;
    double at = -100, lastAt = -100;
    private double clicked = -100;
    private int pending;
    private int altCursor;
    private boolean attackWas, altWas, inspectWas;
    boolean inspectLooping;
    private float[] from;                   // arms to blend from, if any

    Animator(KnifeSpec spec, Knife knife) {
        this.spec = spec;
        this.clips = spec.clips();
        this.knife = knife;
        this.clip = this.last = clips.idle();
    }

    float rawFrame(double t) { return (float) ((t - at) * FRAME_RATE); }

    float frame(double t) {
        float f = rawFrame(t);
        KnifeSpec.InspectLoop loop = clips.inspectLoop();
        if (loop != null && inspectLooping && clip == clips.inspect() && f >= loop.startFrame()) {
            float span = loop.endFrame() - loop.startFrame();
            f = loop.startFrame() + (f - loop.startFrame()) % span;
        }
        return f;
    }

    boolean playing(double t) {
        if (clip == clips.idle() || clip < 0 || clip >= knife.clipCount) return false;
        if (inspectLooping && clip == clips.inspect() && clips.inspectLoop() != null) return true;
        return rawFrame(t) < knife.clips[clip].frames() - 1;
    }

    void play(int next, double start, double t) {
        if (next < 0 || next >= knife.clipCount) return;
        from = null;
        if (next != clips.equip()) {
            Pose now = knife.newPose();
            pose(t, now);
            from = now.arms;
        }
        last = clip;
        lastAt = at;
        clip = next;
        at = start;
        ++playId;
        inspectLooping = next == clips.inspect() && clips.inspectLoop() != null;
    }

    void equip(double t) {
        clip = last = clips.idle();
        at = lastAt = clicked = -100;
        pending = 0;
        altCursor = 0;
        attackWas = altWas = inspectWas = false;
        inspectLooping = false;
        if (clips.equip() >= 0 && clips.equip() < knife.clipCount) play(clips.equip(), t, t);
    }

    void update(double t, boolean attack, boolean alt, boolean inspect) {
        KnifeSpec.InspectLoop loop = clips.inspectLoop();
        if (loop != null && inspectLooping && clip == clips.inspect()) {
            boolean exit = loop.holdToLoop() ? !inspect : (inspect && !inspectWas);
            if (exit) {
                float current = frame(t);
                at = t - current / FRAME_RATE;
                inspectLooping = false;
                if (!loop.holdToLoop()) inspectWas = inspect;
            }
        }

        if (!playing(t)) {
            clip = clips.idle();
            inspectLooping = false;
        }
        if (t > clicked + .32) pending = 0;
        if (attack && !attackWas || alt && !altWas) {
            pending = alt && !altWas ? 2 : 1;
            clicked = t;
        }
        int action = pending != 0 ? pending : alt ? 2 : attack ? 1 : 0;
        float age = rawFrame(t), wait = clips.busy(clip);
        if ((clip == clips.idle() || age >= wait) && (action != 0 || inspect && !inspectWas)) {
            int next = -1;
            if (action == 2 && clips.altAttacks().length > 0) {
                next = clips.altAttacks()[altCursor % clips.altAttacks().length];
                altCursor = (altCursor + 1) % clips.altAttacks().length;
            } else if (action == 1) {
                next = clips.nextAttack(clip, age);
            } else if (inspect && !inspectWas) {
                next = clips.inspect();
            }
            if (next >= 0 && next < knife.clipCount) {
                // Keep the exact rhythm whatever the game's frame rate is.
                double ready = at + wait / FRAME_RATE;
                play(next, clip != clips.idle() && wait > 0 && t - ready < .1 ? ready : t, t);
                pending = 0;
            }
        }
        attackWas = attack;
        altWas = alt;
        inspectWas = inspect;
    }

    void pose(double t, Pose out) {
        int idleClip = clips.idle();
        int idleFrames = Math.max(knife.clips[idleClip].frames() - 1, 1);
        float idle = (float) (Math.max(t, 0) % (idleFrames / (double) FRAME_RATE) * FRAME_RATE);
        if (!playing(t)) {
            knife.sample(idleClip, idle, out);
            return;
        }
        float f = frame(t);
        float blendIn = clips.blendInFrames();
        float blendOut = clips.blendOutFrames();
        knife.sample(clip, f, out);
        // The weapon keeps its place in the hand from the first frame on.
        float raw = rawFrame(t);
        if (from != null && blendIn > 0 && raw < blendIn) {
            float k = smooth(0, blendIn, raw);
            for (int i = 0; i < knife.armsCount; ++i)
                if (i != knife.rightPoint && i != knife.leftPoint)
                    mix(from, i * ARM_KEY, out.arms, i * ARM_KEY, k, out.arms, i * ARM_KEY, ARM_KEY);
        }
        if (!inspectLooping && blendOut > 0) {
            float left = knife.clips[clip].frames() - 1 - f;
            if (left < blendOut) {
                Pose rest = knife.newPose();
                knife.sample(idleClip, idle, rest);
                float k = smooth(0, blendOut, left);
                for (int i = 0; i < knife.armsCount; ++i) mix(rest.arms, i * ARM_KEY, out.arms, i * ARM_KEY, k, out.arms, i * ARM_KEY, ARM_KEY);
                for (int i = 0; i < knife.partsCount; ++i) mixPart(rest.parts, i * PART_KEY, out.parts, i * PART_KEY, k, out.parts, i * PART_KEY);
            }
        }
    }

    Look look(double t, int section) {
        return spec.look(this, t, section);
    }
}
