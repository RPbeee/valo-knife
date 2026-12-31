package naifuheart;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

final class GeneralizationTest {

    @Test
    void loadsLegacySkymageAssetAndRunsCombo() throws IOException {
        byte[] bytes;
        try (InputStream in = Knife.class.getResourceAsStream(SkymageKnife.INSTANCE.modelResource())) {
            assertNotNull(in, "skymage.bin should be present");
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.allocateDirect(bytes.length).put(bytes).flip();
        Knife knife = new Knife(buf, SkymageKnife.INSTANCE);

        assertEquals(115, knife.armsCount);
        assertEquals(15, knife.rightCount);
        assertEquals(13, knife.leftCount);
        assertEquals(143, knife.boneCount);
        assertEquals(17, knife.sectionCount);
        assertEquals(5, knife.materialCount);
        assertEquals(8, knife.clipCount);

        Animator anim = new Animator(SkymageKnife.INSTANCE, knife);
        anim.equip(1.0);
        assertEquals(SkymageKnife.EQUIP, anim.clip);

        // 4-hit combo cadence (30 frames = 0.5s busy)
        anim.update(1.5, true, false, false);
        assertEquals(SkymageKnife.ATTACK1, anim.clip);
        anim.update(1.6, false, false, false);
        anim.update(2.0, true, false, false);
        assertEquals(SkymageKnife.ATTACK2, anim.clip);
        anim.update(2.1, false, false, false);
        anim.update(2.5, true, false, false);
        assertEquals(SkymageKnife.ATTACK3, anim.clip);
        anim.update(2.6, false, false, false);
        anim.update(3.0, true, false, false);
        assertEquals(SkymageKnife.ATTACK4, anim.clip);
        anim.update(3.1, false, false, false);
        anim.update(3.5, true, false, false);
        assertEquals(SkymageKnife.ATTACK1, anim.clip);

        // Pose, shader modes, looks, and Skymage effects
        Knife.Pose pose = knife.newPose();
        anim.pose(3.6, pose);
        float[][] bones = knife.place(pose);
        assertEquals(143, bones.length);
        assertEquals(KnifeSpec.ShaderMode.ARMS, SkymageKnife.INSTANCE.shaderMode(knife, 0));
        assertEquals(KnifeSpec.ShaderMode.SKYMAGE_WEAPON, SkymageKnife.INSTANCE.shaderMode(knife, 2));
        assertEquals(KnifeSpec.ShaderMode.SKYMAGE_CARD, SkymageKnife.INSTANCE.shaderMode(knife, 8));

        ByteBuffer sparks = ByteBuffer.allocateDirect(Gpu.SPARKS_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        FxBuilder fx = new FxBuilder(knife);
        fx.reset(sparks);
        SkymageKnife.INSTANCE.buildEffects(anim, 3.6, pose, bones, fx);
        assertTrue(sparks.position() >= 0);
    }

    @Test
    void loadsNha8KarambitWithPartHierarchyAndInspectLoops() {
        StandardKnife karambit = StandardKnife.builder("test_karambit", "Test Karambit", "/unused.bin")
                .attacks(2, 3)
                .altAttacks(4)
                .inspect(5)
                .inspectLoop(10, 30, false)
                .trailSections(1)
                .build();

        ByteBuffer nha8 = buildSyntheticKarambitNha8();
        Knife knife = new Knife(nha8, karambit);

        assertEquals(2, knife.armsCount);
        assertEquals(2, knife.rightCount);
        assertEquals(0, knife.leftCount);
        assertEquals(4, knife.boneCount);
        assertEquals(2, knife.sectionCount);
        assertEquals(2, knife.materialCount);
        assertEquals(6, knife.clipCount);
        assertEquals(-1, knife.partParents[0]);
        assertEquals(0, knife.partParents[1]);

        assertEquals(KnifeSpec.ShaderMode.ARMS, karambit.shaderMode(knife, 0));
        assertEquals(KnifeSpec.ShaderMode.STANDARD, karambit.shaderMode(knife, 1));

        // Verify hierarchical part transform: arm root (0) -> rightPoint (1) -> ring (part 0, +10 X) -> blade (part 1, +5 X)
        Knife.Pose pose = knife.newPose();
        knife.sample(0, 0, pose);
        float[][] bones = knife.place(pose);
        // Camera is at arm bone 0 with identity transform, Unreal X forward -> view Z forward.
        // RightPoint at (0,0,0), ring at (+10, 0, 0) in Unreal -> view Z = 10; blade child at (+5, 0, 0) -> view Z = 15.
        assertEquals(10f, bones[2][11], 1e-3f);
        assertEquals(15f, bones[3][11], 1e-3f);

        // 2-hit combo: 2 -> 3 -> 2
        Animator anim = new Animator(karambit, knife);
        anim.update(0.0, true, false, false);
        assertEquals(2, anim.clip);
        anim.update(0.1, false, false, false);
        anim.update(0.5, true, false, false);
        assertEquals(3, anim.clip);
        anim.update(0.6, false, false, false);
        anim.update(1.0, true, false, false);
        assertEquals(2, anim.clip);

        // Infinite inspect spin loop (frames 10..30)
        anim.update(2.0, false, false, false); // past clip end -> idle
        assertEquals(0, anim.clip);
        anim.update(2.1, false, false, true);
        assertEquals(5, anim.clip);
        anim.update(2.2, false, false, false);
        // After 1.0s (60 frames), raw frame 60 wraps into [10, 30): 10 + (60 - 10) % 20 = 20
        assertTrue(anim.playing(3.1));
        assertEquals(20f, anim.frame(3.1), 1e-2f);

        // Pressing inspect again exits loop and finishes outro without changing playId
        int inspectPlayId = anim.playId;
        anim.update(3.1, false, false, true);
        assertEquals(inspectPlayId, anim.playId);
        assertFalse(anim.inspectLooping);
        assertTrue(anim.playing(3.15));
        anim.update(5.0, false, false, false);
        assertEquals(0, anim.clip);

        // Hold-to-loop variant
        StandardKnife holdKarambit = StandardKnife.builder("hold_karambit", "Hold Karambit", "/unused.bin")
                .attacks(2, 3)
                .altAttacks(4)
                .inspect(5)
                .inspectLoop(10, 30, true)
                .build();
        Animator holdAnim = new Animator(holdKarambit, knife);
        holdAnim.update(1.0, false, false, true);
        assertEquals(5, holdAnim.clip);
        holdAnim.update(2.0, false, false, true); // still holding -> still looping
        assertTrue(holdAnim.playing(2.0));
        assertEquals(20f, holdAnim.frame(2.0), 1e-2f);
        holdAnim.update(2.0, false, false, false); // released -> exits after remaining outro frames
        holdAnim.update(4.0, false, false, false);
        assertEquals(0, holdAnim.clip);
    }

    @Test
    void registryRegistersSelectsAndCycles() {
        assertTrue(KnifeRegistry.count() >= 6);
        assertTrue(KnifeRegistry.select("skymage") || KnifeRegistry.current().id().equals("skymage"));
        assertEquals("skymage", KnifeRegistry.current().id());

        int before = KnifeRegistry.count();
        StandardKnife k = StandardKnife.builder("sample_karambit", "Sample Karambit", "/naifuheart/sample.bin").build();
        KnifeRegistry.register(k);
        assertEquals(before + 1, KnifeRegistry.count());
        assertTrue(KnifeRegistry.select("sample_karambit"));
        assertEquals("sample_karambit", KnifeRegistry.current().id());
        assertFalse(KnifeRegistry.select("sample_karambit"));

        assertTrue(KnifeRegistry.next());
        assertEquals("skymage", KnifeRegistry.current().id());
    }

    @Test
    void loadsAllBundledKnivesAndSoundHeaders() throws IOException {
        for (String id : new String[] {"skymage", "prime_karambit", "rgx_karambit", "vct25_karambit", "blackmarket_butterfly", "recon_balisong"}) {
            KnifeSpec spec = KnifeRegistry.all().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
            byte[] bytes;
            try (InputStream in = Knife.class.getResourceAsStream(spec.modelResource())) {
                assertNotNull(in, "Missing model for " + id);
                bytes = in.readAllBytes();
            }
            Knife knife = new Knife(ByteBuffer.allocateDirect(bytes.length).put(bytes).flip(), spec);
            assertTrue(knife.boneCount > 115 && knife.boneCount <= Gpu.MAX_BONES, id + " boneCount");
            assertTrue(knife.sectionCount >= 2, id + " sectionCount");

            Animator anim = new Animator(spec, knife);
            anim.equip(0.0);
            Knife.Pose pose = knife.newPose();
            anim.pose(0.5, pose);
            float[][] bones = knife.place(pose);
            assertEquals(knife.boneCount, bones.length);

            if (spec.soundResource() != null) {
                byte[] soundBytes;
                try (InputStream in = Knife.class.getResourceAsStream(spec.soundResource())) {
                    assertNotNull(in, "Missing sounds for " + id);
                    soundBytes = in.readAllBytes();
                }
                ByteBuffer sb = ByteBuffer.wrap(soundBytes).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(0x3153484E, sb.getInt(), "Invalid NHS1 header for " + id);
                int clipMarks = sb.getInt();
                assertTrue(clipMarks >= knife.clipCount, id + " marks count");
                for (int c = 0; c < clipMarks; ++c) {
                    int mc = sb.getInt();
                    sb.position(sb.position() + mc * 4);
                }
                int takeCount = sb.getInt();
                assertTrue(takeCount > 0, "No takes for " + id);
                KnifeSpec.InspectLoop loop = spec.clips().inspectLoop();
                int loopClip = spec.clips().inspect() + 1;
                int loopPeriodSamples = loop == null ? 0 : Math.round((loop.endFrame() - loop.startFrame()) / Knife.FRAME_RATE * Sounds.RATE);
                boolean foundLoop = false;
                for (int i = 0; i < takeCount; ++i) {
                    int tc = sb.getInt();
                    int first = sb.getInt();
                    int count = sb.getInt();
                    assertTrue(first >= 0 && count > 0, id + " invalid take bounds");
                    if (loop != null && tc == loopClip) {
                        foundLoop = true;
                        assertEquals(0, count % loopPeriodSamples,
                                id + " loop take samples (" + count + ") must be exact multiple of animation loop period (" + loopPeriodSamples + ")");
                    }
                }
                if (loop != null) assertTrue(foundLoop, id + " missing seamless inspect loop take at clip " + loopClip);
                int oggSize = sb.getInt();
                assertEquals(oggSize, sb.remaining(), id + " Ogg payload size mismatch");
                assertEquals(0x5367674F, sb.getInt(), id + " missing OggS magic");
            }

            // Verify smooth inspect loop wrap & exit continuity on looping knives
            KnifeSpec.InspectLoop loop = spec.clips().inspectLoop();
            if (loop != null) {
                Animator loopAnim = new Animator(spec, knife);
                loopAnim.update(0.0, false, false, true);
                loopAnim.update(0.05, false, false, false);
                double wrapT = loop.endFrame() / Knife.FRAME_RATE;
                Knife.Pose beforeWrap = knife.newPose(), afterWrap = knife.newPose();
                loopAnim.pose(wrapT - 0.0005, beforeWrap);
                loopAnim.pose(wrapT + 0.0005, afterWrap);
                for (int b = 0; b < knife.armsCount; ++b) {
                    int o = b * Knife.ARM_KEY;
                    double dot = Math.abs(beforeWrap.arms[o] * afterWrap.arms[o] + beforeWrap.arms[o + 1] * afterWrap.arms[o + 1]
                            + beforeWrap.arms[o + 2] * afterWrap.arms[o + 2] + beforeWrap.arms[o + 3] * afterWrap.arms[o + 3]);
                    double deg = 2.0 * Math.toDegrees(Math.acos(Math.min(1.0, dot)));
                    assertTrue(deg < 3.0, id + " loop wrap jump on arm bone " + b + ": " + deg + " deg");
                }

                // Exit inspect loop mid-spin -> must blend smoothly without teleporting
                double exitT = wrapT + 0.08;
                Knife.Pose beforeExit = knife.newPose(), rightAfterExit = knife.newPose();
                loopAnim.pose(exitT, beforeExit);
                int pid = loopAnim.playId;
                loopAnim.update(exitT, false, false, true);
                assertEquals(pid, loopAnim.playId, id + " exit must not increment playId");
                loopAnim.pose(exitT + 0.001, rightAfterExit);
                int rpo = knife.rightPoint * Knife.ARM_KEY;
                double dot = Math.abs(beforeExit.arms[rpo] * rightAfterExit.arms[rpo] + beforeExit.arms[rpo + 1] * rightAfterExit.arms[rpo + 1]
                        + beforeExit.arms[rpo + 2] * rightAfterExit.arms[rpo + 2] + beforeExit.arms[rpo + 3] * rightAfterExit.arms[rpo + 3]);
                double exitDeg = 2.0 * Math.toDegrees(Math.acos(Math.min(1.0, dot)));
                assertTrue(exitDeg < 2.0, id + " loop exit snapped R_WeaponPoint by " + exitDeg + " deg");
            }
        }
    }

    private static ByteBuffer buildSyntheticKarambitNha8() {
        ByteBuffer b = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
        int arms = 2, right = 2, left = 0, parts = 2, bones = 4;
        int materials = 2, clips = 6, sections = 2;
        int verts = 6, indices = 6;

        // Header
        b.putInt(Knife.MAGIC_V8);
        b.putInt(arms).putInt(right).putInt(left);
        b.putInt(materials).putInt(clips).putInt(0);
        b.putInt(0).putInt(1).putInt(-1); // camera=0, rightPoint=1, leftPoint=-1

        // Arm parents & weapon partParents (blade -> ring)
        b.putInt(-1).putInt(0);
        b.putInt(-1).putInt(0);

        // Inverse bind matrices (identity 3x4)
        for (int i = 0; i < bones; ++i) {
            putIdentity3x4(b);
        }

        // Geometry: 2 triangles (one arm section, one blade section)
        b.putInt(verts).putInt(indices).putInt(sections);
        for (int v = 0; v < verts; ++v) {
            float x = (v % 3 == 1) ? 1 : 0;
            float y = (v % 3 == 2) ? 1 : 0;
            float z = v >= 3 ? 2 : 0;
            b.putFloat(x).putFloat(y).putFloat(z); // pos
            b.putFloat(0).putFloat(0).putFloat(1); // normal
            b.putFloat(x).putFloat(y);             // uv
        }
        for (int v = 0; v < verts; ++v) {
            byte bone = (byte) (v < 3 ? 1 : 3);
            b.put(bone).put((byte) 0).put((byte) 0).put((byte) 0);
            b.put((byte) 255).put((byte) 0).put((byte) 0).put((byte) 0);
        }
        for (int i = 0; i < indices; ++i) b.putInt(i);

        // Sections
        b.putInt(0).putInt(3).putInt(0).putInt(0).putInt(1); // arm
        b.putInt(3).putInt(3).putInt(1).putInt(1).putInt(3); // blade

        // 0 layers
        b.putInt(0);

        // 6 clips, 45 frames each
        int frames = 45;
        for (int c = 0; c < clips; ++c) {
            b.putInt(frames);
            for (int f = 0; f < frames; ++f) {
                // arm 0 (camera) and arm 1 (rightPoint): identity quat (0,0,0,1), pos (0,0,0)
                for (int a = 0; a < arms; ++a) {
                    b.putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(0).putFloat(0).putFloat(0);
                }
            }
            for (int f = 0; f < frames; ++f) {
                // part 0 (ring): +10 X, scale 1; part 1 (blade child of ring): +5 X, scale 1
                b.putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(10).putFloat(0).putFloat(0).putFloat(1);
                b.putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(5).putFloat(0).putFloat(0).putFloat(1);
            }
            for (int f = 0; f < frames; ++f) b.putInt(0b11);
        }

        // Materials: mat 0 uses uncompressed 1x1 RGBA8; mat 1 omits all 4 slots (fallback 1x1)
        for (int slot = 0; slot < 4; ++slot) {
            b.putInt(28).putInt(1).putInt(1).putInt(1).putInt(4);
            b.put((byte) 200).put((byte) 150).put((byte) 100).put((byte) 255);
        }
        for (int slot = 0; slot < 4; ++slot) {
            b.putInt(0).putInt(0).putInt(0).putInt(0).putInt(0);
        }

        // 0 effect pictures
        b.putInt(0);
        return b.flip();
    }

    private static void putIdentity3x4(ByteBuffer b) {
        b.putFloat(1).putFloat(0).putFloat(0).putFloat(0);
        b.putFloat(0).putFloat(1).putFloat(0).putFloat(0);
        b.putFloat(0).putFloat(0).putFloat(1).putFloat(0);
    }
}
