package naifuheart;

import static naifuheart.FxBuilder.*;
import static naifuheart.Vec.smooth;

import java.util.Arrays;

/**
 * Skymage Lv2 (purple) knife specification, preserving its exact original animations, shading, and custom effects.
 */
public final class SkymageKnife implements KnifeSpec {
    public static final SkymageKnife INSTANCE = new SkymageKnife();

    static final int IDLE = 0, EQUIP = 1, ATTACK1 = 2, ATTACK2 = 3, ATTACK3 = 4, ATTACK4 = 5, ATTACK_ALT = 6, INSPECT = 7, CLIPS = 8;
    static final int DAGGER = 1, SWORD = 3, CARD = 4, MATERIALS = 5;
    static final int PALM_CARD = 8;         // the sixth card of the inspect, tossed over the palm
    private static final int[] DEALT = {15, 11, 14, 10, 13};

    /** The form an attack starts with and the frames in which it breaks apart, read off reference footage. */
    record Swing(int section, float from, float to) {}
    private static final Swing[] SWINGS = {
        new Swing(2, 27.5f, 42), new Swing(3, 27.5f, 40), new Swing(3, 28, 42), new Swing(4, 26, 42), new Swing(16, 45, 57)};

    private static final Clips CLIP_CONFIG = new Clips(
            IDLE,
            EQUIP,
            new int[] {ATTACK1, ATTACK2, ATTACK3, ATTACK4},
            new int[] {ATTACK_ALT},
            INSPECT,
            null,
            new float[] {0, 30, 30, 30, 30, 30, 60, 0},
            60,
            6,
            12);

    private SkymageKnife() {}

    static Swing swing(int clip) { return clip >= ATTACK1 && clip <= ATTACK_ALT ? SWINGS[clip - ATTACK1] : null; }

    @Override public String id() { return "skymage"; }
    @Override public String displayName() { return "Skymage"; }
    @Override public String modelResource() { return "/naifuheart/skymage.bin"; }
    @Override public String soundResource() { return "/naifuheart/sounds.bin"; }
    @Override public int legacyMaterials() { return MATERIALS; }
    @Override public int legacyClips() { return CLIPS; }
    @Override public Clips clips() { return CLIP_CONFIG; }
    @Override public boolean blendWeaponIn() { return false; }

    @Override public int shaderMode(Knife knife, int section) {
        int mat = knife.sections[section].material();
        if (mat == 0) return ShaderMode.ARMS;
        if (mat == CARD) return ShaderMode.SKYMAGE_CARD;
        return ShaderMode.SKYMAGE_WEAPON;
    }

    @Override public Look armLook(Animator anim, double t) {
        Look arms = new Look();
        if (anim.playing(t) && anim.clip == INSPECT) {
            float frame = anim.frame(t);
            arms.glow = .6f * smooth(98, 100, frame) * (1 - smooth(105, 116, frame));
        }
        return arms;
    }

    @Override public float sheen(Animator anim, double t) {
        return anim.playing(t) && anim.clip == INSPECT ? -30 + (anim.frame(t) - 118) * 4 : 1000;
    }

    @Override public float grip(Knife knife, int section, Look look) {
        int material = knife.sections[section].material();
        float low = knife.boxes[section].low().z(), high = knife.boxes[section].high().z();
        float grip = material == DAGGER ? (low + high) / 2 : Math.max(low, Math.min(high, 0));
        if (look.breaking) grip = material == SWORD ? low : Math.max(low, -4);
        return grip;
    }

    @Override public Look look(Animator anim, double t, int section) {
        Look l = new Look();
        if (!anim.playing(t)) return l;
        float f = anim.frame(t);
        Knife.Clip clip = anim.knife.clips[anim.clip];
        int start = Math.min(Math.max((int) f, 0), clip.frames() - 1);
        while (start > 0 && clip.shows(start - 1, section)) --start;
        Swing cut = swing(anim.clip);
        boolean cutting = cut != null && cut.section == section && start < cut.from;     // the form the attack starts with
        if (start > 0 && !cutting) l.since = f - start;
        if (anim.knife.sections[section].material() == CARD) {
            if (anim.clip == INSPECT && section != PALM_CARD) {
                // The five hovering cards flash once as they turn, keep their light, then burn away together.
                float peak = section == 13 ? 6 : 4.4f;
                l.glow = smooth(peak - 2, peak - .5f, l.since) * (1 - smooth(peak + .6f, peak + 2.8f, l.since));
                l.lit = 1;
                l.gone = Vec.clamp((f - 98.5f) / 16);
                l.alpha = l.gone < 1 ? 1 : 0;
            } else if (anim.clip == INSPECT) l.lit = smooth(62, 68, f) * (1 - smooth(86, 92, f)) * .9f;
            else l.lit = anim.clip == ATTACK3 || anim.clip == ATTACK4 ? 0 : .6f * (1 - smooth(8, 24, l.since));
        } else if (l.since < 40) {
            float ahead = 1 - Math.min((l.since + 1) / (anim.clip == INSPECT ? 13 : 22), 1);
            l.reach = ahead > 0 ? 1 - ahead * ahead : 2;
            l.glow = 1 - (anim.clip == INSPECT ? smooth(4, 16, l.since) : smooth(6, 21, l.since));
        }
        if (cutting && f > cut.from) {
            float p = (f - cut.from) / (cut.to - cut.from);
            l.reach = 1 - p;
            l.ragged = .12f;
            if (anim.clip == ATTACK_ALT) {       // the head smoulders from its tip, then the whole sword goes at once
                l.reach = p < .84f ? 1 - .3f * p : Math.max(.8f - .8f * (p - .84f) / .16f, 0);
                l.ragged = p < .84f ? .12f : 1.2f;
                l.glow = smooth(.8f, .9f, p) * .9f;
            }
            l.breaking = true;
        }
        return l;
    }

    @Override public Look wispLook(Animator anim, double t, int section, Look base) {
        if (base == null || base.reach > 1.5f) return null;
        Look wisp = look(anim, t, section);
        wisp.alpha = wisp.breaking ? .45f * (1 - smooth(.7f, 1, 1 - wisp.reach)) : smooth(3, 6, wisp.since);
        return wisp.alpha > 0 ? wisp : null;
    }

    @Override public void buildEffects(Animator anim, double t, Knife.Pose pose, float[][] bones, FxBuilder fx) {
        if (!anim.playing(t)) return;
        Knife knife = anim.knife;
        float frame = anim.frame(t);
        for (int s = 1; s < knife.sectionCount; ++s) {
            if (!pose.shows(s)) continue;
            Look look = anim.look(t, s);
            if (look.lit >= 1 && anim.clip == INSPECT && s != PALM_CARD) hovering(fx, knife, bones, s, look, s);
            else if (knife.sections[s].material() == CARD) fx.sectionTrail(anim.clip, s, frame, 1 - smooth(24, 34, look.since), 18, .8f, .8f, TRAIL);
            else if (look.since < 60) appear(fx, anim.clip, knife.onSection(bones, s, knife.boxes[s].centre()), look.since, anim.clip * 7 + s);
        }
        if (anim.clip == INSPECT) deal(fx, knife, frame);
        Swing s = swing(anim.clip);
        if (s != null) fx.burst(knife.onSection(bones, s.section(), knife.boxes[s.section()].centre()), frame - s.from(), 30, 15, 26, anim.clip * 13);
    }

    /** The flash the dagger comes out of. */
    private static void appear(FxBuilder fx, int clip, Vec centre, float age, int seed) {
        boolean grand = clip == INSPECT;
        float fade = smooth(-1, 1, age) * (1 - smooth(5, 15, age));
        if (grand && age < 14) fx.sprite(centre.plus(2, 4, 5), 26, 20, .5f * (1 - smooth(1, 14, age)), FLASH, 0);
        if (fade > 0) fx.sprite(centre, 15, 13, fade * (clip == ATTACK_ALT ? .35f : .8f), FLASH, 0);
        if (grand) for (int i = 0; i < 12; ++i) {
            // Long violet rays, most of them slanting down from the cards towards the grip.
            float k = age / (13 + 13 * random(i + 50));
            if (k < 1) fx.sprite(centre.plus((random(i) - .6f) * 46, (random(i + 20) - .4f) * 20, 4), (12 + 20 * random(i + 30)) * (.5f + k),
                    .8f + 3.4f * random(i + 40) * random(i + 41), smooth(-1, 1, age) * (1 - k), STREAK, (random(i + 60) - .75f) * .5f);
        }
        for (int i = 0; i < (grand ? 7 : 5); ++i) {
            float k = (age - 1 - 5 * random(seed + i)) / (10 + 8 * random(seed + i + 9));
            if (k > 0 && k < 1) fx.sprite(centre.plus((random(seed + i + 20) - .5f) * 16, 3 * k + (random(seed + i + 40) - .6f) * 8, 1),
                    1.6f + 1.6f * random(seed + i + 60), 4 + 5 * k, (float) Math.sin(k * Math.PI) * .4f, FLAME, (random(seed + i + 80) - .5f) * .6f);
        }
        Vec front = centre.plus(0, 0, -6);
        if (grand) {
            float star = 1 - smooth(1, 9, age);
            if (age < 1.6f) {
                fx.sprite(front, 26, .9f, 1, DARK_STAR, .72f);
                fx.sprite(front, 26, .9f, 1, DARK_STAR, -.70f);
            }
            if (star > 0) fx.sprite(front, 7 * star + 1, 15 * star + 1, 1, DARK_STAR, 0);
        } else {
            float star = smooth(0, 4, age) * (1 - smooth(7, 15, age));
            if (star > 0) fx.sprite(front, 1.7f * star, 2.7f * star, 1, DARK_STAR, 0);
        }
        fx.burst(centre, age - 3, 40, grand ? 34 : 28, 26, seed);
    }

    /** The ribbon the hand draws from card to card while it deals them in the inspect. */
    private static void deal(FxBuilder fx, Knife knife, float frame) {
        Knife.Clip c = knife.clips[INSPECT];
        Vec[] at = new Vec[7];
        float[] when = new float[7];
        for (int i = 0; i < 5; ++i) {
            int f = 0;
            while (f + 1 < c.frames() && !c.shows(f, DEALT[i])) ++f;
            when[i + 1] = f;
            at[i + 1] = c.centre(f, DEALT[i], knife.sectionCount);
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
        Arrays.fill(strength, (1 - smooth(0, 10, frame - head)) * (1 - .75f * smooth(33, 42, frame)));
        for (int i = 0; i < count; ++i)
            side[i] = point[Math.max(i - 1, 0)].minus(point[Math.min(i + 1, count - 1)]).cross(point[i]).unit().times(6.5f);
        fx.band(point, side, strength, count, steps, RIBBON);
    }

    /** A glint on the upper left corner, and flames from the top once the card burns away. */
    private static void hovering(FxBuilder fx, Knife knife, float[][] bones, int section, Look look, int seed) {
        Vec low = knife.boxes[section].low(), high = knife.boxes[section].high(), corner = null, top = null;
        for (int i = 0; i < 8; ++i) {
            Vec p = knife.onSection(bones, section, new Vec((i & 1) != 0 ? high.x() : low.x(), (i & 2) != 0 ? high.y() : low.y(), (i & 4) != 0 ? high.z() : low.z()));
            if (corner == null || p.y() - p.x() > corner.y() - corner.x()) corner = p;
            if (top == null || p.y() + .3f * p.x() > top.y() + .3f * top.x()) top = p;
        }
        float glint = smooth(8, 14, look.since) * (1 - smooth(0, .05f, look.gone));
        if (glint > 0) fx.sprite(corner, 1.1f * glint, 3.4f * glint, 1, STAR, -.95f);
        float flame = smooth(.02f, .12f, look.gone) * (1 - smooth(.5f, 1, look.gone));
        if (flame > 0) for (int i = 0; i < 2; ++i)
            fx.sprite(top.to(corner, .12f + .5f * i * random(seed)).plus(0, 4, 0), 2.4f - i, 6 - 2 * i, flame * .8f, FLAME, -.05f);
    }
}
