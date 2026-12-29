package naifuheart;

import java.util.Arrays;
import java.util.Objects;

/**
 * Declarative {@link KnifeSpec} for standard PBR knives such as karambits, daggers, butterflies, and swords.
 *
 * <p>Example for a karambit with a 2-hit combo and looping inspect spin:
 * <pre>{@code
 * KnifeRegistry.register(StandardKnife.builder("reaver_karambit", "Reaver Karambit", "/naifuheart/reaver_karambit.bin")
 *     .soundResource("/naifuheart/reaver_karambit_sounds.bin")
 *     .attacks(2, 3)
 *     .altAttacks(4)
 *     .inspect(5)
 *     .inspectLoop(24, 84, false)
 *     .trailSections(1)
 *     .build());
 * }</pre>
 */
public final class StandardKnife implements KnifeSpec {
    private final String id;
    private final String displayName;
    private final String modelResource;
    private final String soundResource;
    private final int legacyMaterials;
    private final int legacyClips;
    private final Clips clips;
    private final int armSection;
    private final float emissiveBoost;
    private final int[] trailSections;

    private StandardKnife(Builder b) {
        this.id = Objects.requireNonNull(b.id, "id");
        this.displayName = Objects.requireNonNull(b.displayName, "displayName");
        this.modelResource = Objects.requireNonNull(b.modelResource, "modelResource");
        this.soundResource = b.soundResource;
        this.legacyMaterials = b.legacyMaterials;
        this.legacyClips = b.legacyClips;
        this.clips = new Clips(
                b.idle, b.equip, b.attacks, b.altAttacks, b.inspect,
                b.inspectLoop, b.busyFrames, b.comboWindowFrames, b.blendInFrames, b.blendOutFrames);
        this.armSection = b.armSection;
        this.emissiveBoost = b.emissiveBoost;
        this.trailSections = Arrays.copyOf(b.trailSections, b.trailSections.length);
    }

    public static Builder builder(String id, String displayName, String modelResource) {
        return new Builder(id, displayName, modelResource);
    }

    @Override public String id() { return id; }
    @Override public String displayName() { return displayName; }
    @Override public String modelResource() { return modelResource; }
    @Override public String soundResource() { return soundResource; }
    @Override public int legacyMaterials() { return legacyMaterials; }
    @Override public int legacyClips() { return legacyClips; }
    @Override public Clips clips() { return clips; }
    @Override public int armSection() { return armSection; }

    @Override public Look look(Animator anim, double t, int section) {
        Look look = new Look();
        look.glow = emissiveBoost;
        return look;
    }

    @Override public void buildEffects(Animator anim, double t, Knife.Pose pose, float[][] bones, FxBuilder fx) {
        if (trailSections.length == 0 || !anim.playing(t)) return;
        float frame = anim.frame(t);
        for (int section : trailSections) {
            if (section >= 0 && section < anim.knife.sectionCount && pose.shows(section)) {
                fx.sectionTrail(anim.clip, section, frame, 1, 14, .75f, .6f, FxBuilder.TRAIL);
            }
        }
    }

    public static final class Builder {
        private final String id;
        private final String displayName;
        private final String modelResource;
        private String soundResource;
        private int legacyMaterials = 2;
        private int legacyClips = 6;
        private int idle = 0;
        private int equip = 1;
        private int[] attacks = {2, 3};
        private int[] altAttacks = {4};
        private int inspect = 5;
        private InspectLoop inspectLoop;
        private float[] busyFrames = {};
        private float comboWindowFrames = 60;
        private float blendInFrames = 6;
        private float blendOutFrames = 12;
        private int armSection = 0;
        private float emissiveBoost = 0;
        private int[] trailSections = {};

        private Builder(String id, String displayName, String modelResource) {
            this.id = id;
            this.displayName = displayName;
            this.modelResource = modelResource;
        }

        public Builder soundResource(String path) { this.soundResource = path; return this; }
        public Builder legacyLayout(int materials, int clips) { this.legacyMaterials = materials; this.legacyClips = clips; return this; }
        public Builder idle(int clip) { this.idle = clip; return this; }
        public Builder equip(int clip) { this.equip = clip; return this; }
        public Builder attacks(int... clips) { this.attacks = clips; return this; }
        public Builder altAttacks(int... clips) { this.altAttacks = clips; return this; }
        public Builder inspect(int clip) { this.inspect = clip; return this; }
        public Builder inspectLoop(float startFrame, float endFrame, boolean holdToLoop) {
            this.inspectLoop = new InspectLoop(startFrame, endFrame, holdToLoop);
            return this;
        }
        public Builder busyFrames(float... frames) { this.busyFrames = frames; return this; }
        public Builder comboWindowFrames(float frames) { this.comboWindowFrames = frames; return this; }
        public Builder blend(float inFrames, float outFrames) { this.blendInFrames = inFrames; this.blendOutFrames = outFrames; return this; }
        public Builder armSection(int section) { this.armSection = section; return this; }
        public Builder emissiveBoost(float boost) { this.emissiveBoost = boost; return this; }
        public Builder trailSections(int... sections) { this.trailSections = sections; return this; }

        public StandardKnife build() { return new StandardKnife(this); }
    }
}
