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
    private float[] fromParts;              // weapon parts to blend from, if any
    private double idleBlendAt = -100;
    private float idleBlendDur;
    private Pose loopStartPose, loopEndPose;

    Animator(KnifeSpec spec, Knife knife) {
        this.spec = spec;
        this.clips = spec.clips();
        this.knife = knife;
        this.clip = this.last = clips.idle();
        KnifeSpec.InspectLoop loop = clips.inspectLoop();
        if (loop != null && clips.inspect() >= 0 && clips.inspect() < knife.clipCount) {
            loopStartPose = knife.newPose();
            loopEndPose = knife.newPose();
            knife.sample(clips.inspect(), loop.startFrame(), loopStartPose);
            knife.sample(clips.inspect(), loop.endFrame(), loopEndPose);
        }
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
        fromParts = null;
        idleBlendAt = -100;
        idleBlendDur = 0;
        if (next != clips.equip()) {
            Pose now = knife.newPose();
            pose(t, now);
            from = now.arms;
            fromParts = now.parts;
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
        at = lastAt = clicked = idleBlendAt = -100;
        idleBlendDur = 0;
        from = null;
        fromParts = null;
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
                boolean hasOutro = loop.endFrame() < knife.clips[clip].frames() - 1;
                if (hasOutro) {
                    float current = frame(t);
                    at = t - current / FRAME_RATE;
                    inspectLooping = false;
                } else {
                    Pose now = knife.newPose();
                    pose(t, now);
                    from = now.arms;
                    fromParts = now.parts;
                    idleBlendAt = t;
                    idleBlendDur = Math.max(clips.blendOutFrames(), 12f);
                    clip = clips.idle();
                    inspectLooping = false;
                }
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
            if (from != null && idleBlendDur > 0) {
                float age = (float) ((t - idleBlendAt) * FRAME_RATE);
                if (age < idleBlendDur) {
                    float k = smooth(0, idleBlendDur, age);
                    for (int i = 0; i < knife.armsCount; ++i)
                        mix(from, i * ARM_KEY, out.arms, i * ARM_KEY, k, out.arms, i * ARM_KEY, ARM_KEY);
                    if (fromParts != null)
                        for (int i = 0; i < knife.partsCount; ++i)
                            mixPart(fromParts, i * PART_KEY, out.parts, i * PART_KEY, k, out.parts, i * PART_KEY);
                } else {
                    from = null;
                    fromParts = null;
                    idleBlendDur = 0;
                }
            }
            return;
        }
        float f = frame(t);
        float blendIn = clips.blendInFrames();
        float blendOut = clips.blendOutFrames();
        knife.sample(clip, f, out);
        // Smoothly close any endpoint mismatch on looping inspect animations over the final frames before wrap.
        KnifeSpec.InspectLoop loop = clips.inspectLoop();
        if (loop != null && inspectLooping && clip == clips.inspect() && loopStartPose != null) {
            float span = loop.endFrame() - loop.startFrame();
            float seam = Math.min(10f, span * .25f);
            if (seam > 0 && f > loop.endFrame() - seam) {
                float alpha = smooth(loop.endFrame() - seam, loop.endFrame(), f);
                closeSeam(out.arms, loopStartPose.arms, loopEndPose.arms, knife.armsCount, ARM_KEY, alpha);
                closeSeam(out.parts, loopStartPose.parts, loopEndPose.parts, knife.partsCount, PART_KEY, alpha);
            }
        }
        float raw = rawFrame(t);
        if (from != null && blendIn > 0 && raw < blendIn) {
            float k = smooth(0, blendIn, raw);
            boolean blendWeapon = spec.blendWeaponIn();
            for (int i = 0; i < knife.armsCount; ++i)
                if (blendWeapon || i != knife.rightPoint && i != knife.leftPoint)
                    mix(from, i * ARM_KEY, out.arms, i * ARM_KEY, k, out.arms, i * ARM_KEY, ARM_KEY);
            if (blendWeapon && fromParts != null)
                for (int i = 0; i < knife.partsCount; ++i)
                    mixPart(fromParts, i * PART_KEY, out.parts, i * PART_KEY, k, out.parts, i * PART_KEY);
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

    /** Applies the residual (start * inv(end))^alpha correction so non-identical loop endpoints wrap seamlessly. */
    private static void closeSeam(float[] keys, float[] start, float[] end, int count, int stride, float alpha) {
        for (int b = 0; b < count; ++b) {
            int o = b * stride;
            float sx = start[o], sy = start[o + 1], sz = start[o + 2], sw = start[o + 3];
            float ex = end[o], ey = end[o + 1], ez = end[o + 2], ew = end[o + 3];
            float dot = sx * ex + sy * ey + sz * ez + sw * ew;
            if (dot < 0) { sx = -sx; sy = -sy; sz = -sz; sw = -sw; }
            // dq = start * conj(end)
            float dqx = sw * (-ex) + sx * ew + sy * (-ez) - sz * (-ey);
            float dqy = sw * (-ey) - sx * (-ez) + sy * ew + sz * (-ex);
            float dqz = sw * (-ez) + sx * (-ey) - sy * (-ex) + sz * ew;
            float dqw = sw * ew - sx * (-ex) - sy * (-ey) - sz * (-ez);
            float dpx = start[o + 4] - end[o + 4], dpy = start[o + 5] - end[o + 5], dpz = start[o + 6] - end[o + 6];
            if (dqw < .999999f) {
                float sin = (float) Math.sqrt(Math.max(0, 1 - dqw * dqw));
                if (sin > 1e-6f) {
                    float half = (float) Math.atan2(sin, dqw) * alpha;
                    float sc = (float) Math.sin(half) / sin, cw = (float) Math.cos(half);
                    float cx = dqx * sc, cy = dqy * sc, cz = dqz * sc;
                    float qx = keys[o], qy = keys[o + 1], qz = keys[o + 2], qw = keys[o + 3];
                    float rx = cw * qx + cx * qw + cy * qz - cz * qy;
                    float ry = cw * qy - cx * qz + cy * qw + cz * qx;
                    float rz = cw * qz + cx * qy - cy * qx + cz * qw;
                    float rw = cw * qw - cx * qx - cy * qy - cz * qz;
                    float inv = 1f / (float) Math.sqrt(rx * rx + ry * ry + rz * rz + rw * rw);
                    keys[o] = rx * inv; keys[o + 1] = ry * inv; keys[o + 2] = rz * inv; keys[o + 3] = rw * inv;
                }
            }
            keys[o + 4] += dpx * alpha;
            keys[o + 5] += dpy * alpha;
            keys[o + 6] += dpz * alpha;
            if (stride == PART_KEY) keys[o + 7] += (start[o + 7] - end[o + 7]) * alpha;
        }
    }

    Look look(double t, int section) {
        return spec.look(this, t, section);
    }
}
