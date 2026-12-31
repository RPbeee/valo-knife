package naifuheart;

import java.util.Arrays;

/**
 * Defines a knife: where its assets live, how its clips behave, how its sections are shaded, and any custom effects.
 * Implement this directly for heavily customized knives (see {@link SkymageKnife}), or use {@link StandardKnife} for
 * standard/karambit-style knives.
 */
public interface KnifeSpec {
    /** Shader modes passed via {@code Frame.look.x} to {@code mesh.fsh}. */
    final class ShaderMode {
        public static final int ARMS = 0;
        public static final int STANDARD = 1;
        public static final int SKYMAGE_WEAPON = 2;
        public static final int SKYMAGE_CARD = 3;

        private ShaderMode() {}
    }

    /**
     * Optional looping region inside an inspect clip (e.g., karambit spin loops).
     *
     * @param startFrame inclusive loop start frame
     * @param endFrame exclusive loop wrap frame (must be > startFrame and within the clip)
     * @param holdToLoop if true, loops while the inspect key is held and plays out once released; if false, loops until interrupted
     */
    record InspectLoop(float startFrame, float endFrame, boolean holdToLoop) {
        public InspectLoop {
            if (endFrame <= startFrame) throw new IllegalArgumentException("endFrame must be > startFrame");
        }
    }

    /**
     * Declarative animation clip mapping and timing rules.
     *
     * @param idle looping idle clip index
     * @param equip draw/equip clip index (-1 if none)
     * @param attacks ordered left-click combo clips (may be empty)
     * @param altAttacks right-click heavy attack clips (cycled if multiple; may be empty)
     * @param inspect inspect clip index (-1 if none)
     * @param inspectLoop optional loop range inside the inspect clip
     * @param busyFrames per-clip busy frames before the next action may start (optional; defaults apply if null/short)
     * @param comboWindowFrames frames from clip start during which a follow-up attack continues the combo
     * @param blendInFrames frames to blend arms from the previous pose when transitioning
     * @param blendOutFrames frames at the end of a clip to blend back into idle
     */
    record Clips(
            int idle,
            int equip,
            int[] attacks,
            int[] altAttacks,
            int inspect,
            InspectLoop inspectLoop,
            float[] busyFrames,
            float comboWindowFrames,
            float blendInFrames,
            float blendOutFrames) {

        public Clips {
            attacks = attacks == null ? new int[0] : Arrays.copyOf(attacks, attacks.length);
            altAttacks = altAttacks == null ? new int[0] : Arrays.copyOf(altAttacks, altAttacks.length);
            busyFrames = busyFrames == null ? new float[0] : Arrays.copyOf(busyFrames, busyFrames.length);
        }

        public float busy(int clip) {
            if (clip >= 0 && clip < busyFrames.length && busyFrames[clip] >= 0) return busyFrames[clip];
            if (clip == idle || clip == inspect) return 0;
            for (int alt : altAttacks) if (clip == alt) return 60;
            return 30;
        }

        public int attackIndex(int clip) {
            for (int i = 0; i < attacks.length; ++i) if (attacks[i] == clip) return i;
            return -1;
        }

        public int nextAttack(int currentClip, float age) {
            if (attacks.length == 0) return -1;
            int idx = attackIndex(currentClip);
            if (idx >= 0 && idx + 1 < attacks.length && age < comboWindowFrames) return attacks[idx + 1];
            return attacks[0];
        }

        public boolean isComboStep(int previousClip, int nextClip) {
            int prev = attackIndex(previousClip);
            return prev >= 0 && prev + 1 < attacks.length && attacks[prev + 1] == nextClip;
        }
    }

    /** Unique stable identifier (e.g., "skymage", "reaver_karambit"). */
    String id();

    /** Human-readable display name. */
    String displayName();

    /** Classpath resource path for the binary model (.bin). */
    String modelResource();

    /** Classpath resource path for the sound bank (.bin), or null for silent knives. */
    default String soundResource() { return null; }

    /** Material count for legacy NHA7 files (ignored for NHA8 files, which store it in the header). */
    default int legacyMaterials() { return 5; }

    /** Clip count for legacy NHA7 files (ignored for NHA8 files, which store it in the header). */
    default int legacyClips() { return 8; }

    /** Clip layout and timing rules. */
    Clips clips();

    /** Section index rendered as first-person arms, or -1 if the model has no separate arm section. */
    default int armSection() { return 0; }

    /** Shader mode for a section (see {@link ShaderMode}). */
    default int shaderMode(Knife knife, int section) {
        return section == armSection() ? ShaderMode.ARMS : ShaderMode.STANDARD;
    }

    /** Per-frame visual state of the arm section. */
    default Look armLook(Animator anim, double t) { return new Look(); }

    /** Per-frame visual state of a non-arm section. */
    default Look look(Animator anim, double t, int section) { return new Look(); }

    /** Local Z coordinate of the passing sheen sweep, or a large value (e.g., 1000) to disable. */
    default float sheen(Animator anim, double t) { return 1000; }

    /** Origin Z coordinate for grow/break effects along a section. */
    default float grip(Knife knife, int section, Look look) {
        float low = knife.boxes[section].low().z(), high = knife.boxes[section].high().z();
        return Math.max(low, Math.min(high, 0));
    }

    /** Optional wisp look for a partially formed/breaking section; return null to skip the wisp pass. */
    default Look wispLook(Animator anim, double t, int section, Look base) { return null; }

    /** Whether clip-to-clip blend-in also smoothly blends the weapon grip bones and weapon parts. */
    default boolean blendWeaponIn() { return true; }

    /** Emits any custom view-space sparks/trails/flashes for this frame. */
    default void buildEffects(Animator anim, double t, Knife.Pose pose, float[][] bones, FxBuilder fx) {}
}
