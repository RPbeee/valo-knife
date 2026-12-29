package naifuheart;

import static naifuheart.Knife.*;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Decides what is drawn, in which order and with which numbers. The {@link Gpu} does the drawing. */
final class Painter {
    static final Logger LOG = LoggerFactory.getLogger("NaifuHeart");
    private static final int BLOOM = 270;           // height of the blurred glow
    private static final Object[] NONE = {};

    private final KnifeSpec spec;
    private final Knife knife;
    private final Gpu gpu;
    private final FxBuilder fx;
    private final Textures textures;
    private ByteBuffer file;
    private ByteBuffer uniforms = MemoryUtil.memAlloc(Gpu.UNIFORMS_SIZE), sparks = MemoryUtil.memAlloc(Gpu.SPARKS_SIZE);

    private int width, height, sceneWidth, sceneHeight, bloomWidth;
    private Object color, glow, depth;
    private final List<Object> halves = new ArrayList<>();      // of the glow, each half as large as the one before
    private final Object[] bloom = new Object[2];
    private float time;

    /** Frees {@code file}, which the knife reads from, as soon as everything is on the GPU. */
    Painter(KnifeSpec spec, Knife knife, ByteBuffer file, Gpu gpu) {
        this.spec = spec;
        this.knife = knife;
        this.file = file;
        this.gpu = gpu;
        this.fx = new FxBuilder(knife);
        ByteBuffer vertices = MemoryUtil.memAlloc(knife.vertexCount * 40);
        for (int i = 0; i < knife.vertexCount; ++i) vertices.put(knife.vertices.slice(i * 32, 32)).put(knife.influences.slice(i * 8, 8));
        gpu.geometry(vertices.flip(), knife.indices);
        MemoryUtil.memFree(vertices);
        textures = new Textures(gpu, knife);
    }

    /** Call once per frame until it returns true; then the knife can be drawn. */
    boolean ready() {
        if (file == null) return true;
        if (!textures.advance(gpu)) return false;
        MemoryUtil.memFree(file);
        file = null;
        return true;
    }

    /** Releases GPU textures, render targets, and native buffers owned by this painter. Render thread only. */
    void destroy() {
        textures.destroy(gpu);
        for (Object o : new Object[] {color, glow, depth, bloom[0], bloom[1]}) if (o != null) gpu.destroy(o);
        color = glow = depth = bloom[0] = bloom[1] = null;
        halves.forEach(gpu::destroy);
        halves.clear();
        if (file != null) {
            MemoryUtil.memFree(file);
            file = null;
        }
        if (uniforms != null) {
            MemoryUtil.memFree(uniforms);
            uniforms = null;
        }
        if (sparks != null) {
            MemoryUtil.memFree(sparks);
            sparks = null;
        }
    }

    private void resize(int width, int height) {
        if (this.width == width && this.height == height) return;
        for (Object o : new Object[] {color, glow, depth, bloom[0], bloom[1]}) if (o != null) gpu.destroy(o);
        halves.forEach(gpu::destroy);
        halves.clear();
        this.width = width;
        this.height = height;
        // Drawn larger and shrunk, which smooths the effects and highlights along with the edges.
        double pixels = (double) width * height, scale = pixels <= 2560 * 1440 ? 2 : pixels <= 3840 * 2160 ? 1.5 : 1;
        sceneWidth = (int) (width * scale);
        sceneHeight = (int) (height * scale);
        color = gpu.target("knife", Format.RGBA8, sceneWidth, sceneHeight);
        glow = gpu.target("knife glow", Format.RGBA8, sceneWidth, sceneHeight);
        depth = gpu.target("knife depth", Format.DEPTH, sceneWidth, sceneHeight);
        for (int w = sceneWidth / 2, h = sceneHeight / 2; h >= BLOOM && w > 0; w /= 2, h /= 2) halves.add(gpu.target("knife glow " + h, Format.RGBA8, w, h));
        bloomWidth = Math.max(1, Math.round((float) BLOOM * width / height));
        for (int i = 0; i < 2; ++i) bloom[i] = gpu.target("knife bloom " + i, Format.RGBA8, bloomWidth, BLOOM);
    }

    /** Draws the knife over {@code target}, one of the GPU implementation's textures. */
    void draw(Animator anim, double t, Object target, int width, int height) {
        resize(width, height);
        time = (float) (t % 1000);
        uniforms.clear();
        sparks.clear();
        // One triangle that covers everything comes first.
        for (float[] p : new float[][] {{-1, -1}, {3, -1}, {-1, 3}}) sparks.putFloat(p[0]).putFloat(p[1]).putFloat(0).putFloat(0).putFloat(0).putFloat(0).putFloat(0);

        List<Gpu.Pass> passes = new ArrayList<>();
        passes.add(new Gpu.Pass("knife", color, glow, depth, true, sceneWidth, sceneHeight, scene(anim, t)));
        Object from = glow;
        int plain = frame(0, 0, 0, 0);
        for (int i = 0, w = sceneWidth / 2, h = sceneHeight / 2; i < halves.size(); ++i, w /= 2, h /= 2) {
            passes.add(full("knife glow", halves.get(i), w, h, Pipe.COPY, plain, from));
            from = halves.get(i);
        }
        passes.add(full("knife bloom", bloom[0], bloomWidth, BLOOM, Pipe.BLUR, frame(0, 1f / bloomWidth, 0, 0), from));
        passes.add(full("knife bloom", bloom[1], bloomWidth, BLOOM, Pipe.BLUR, frame(0, 0, 1f / BLOOM, 0), bloom[0]));
        passes.add(full("knife output", target, width, height, Pipe.OUTPUT, plain, color, bloom[1]));
        gpu.run(uniforms.flip(), sparks.flip(), passes);
    }

    private static Gpu.Pass full(String name, Object target, int width, int height, Pipe pipe, int frame, Object... textures) {
        return new Gpu.Pass(name, target, null, null, false, width, height, List.of(new Gpu.Draw(pipe, textures, 3, frame, 0, 0, 3)));
    }

    private List<Gpu.Draw> scene(Animator anim, double t) {
        Pose pose = knife.newPose();
        anim.pose(t, pose);
        float[][] bones = knife.place(pose);
        for (int i = 0; i < knife.boneCount; ++i) for (float x : times(bones[i], knife.inverse[i])) uniforms.putFloat(x);
        uniforms.position(Gpu.SKELETON_SIZE);

        List<Gpu.Draw> draws = new ArrayList<>();
        float frame = anim.frame(t), sheen = spec.sheen(anim, t);
        int armSection = spec.armSection();
        if (armSection >= 0 && armSection < knife.sectionCount) {
            section(draws, Pipe.MESH, armSection, spec.armLook(anim, t), 1000);
        }

        Look[] looks = new Look[knife.sectionCount];
        for (int s = 0; s < knife.sectionCount; ++s) {
            if (s != armSection && pose.shows(s)) looks[s] = anim.look(t, s);
        }
        // Fading sections (e.g., burning cards) last.
        for (boolean late : new boolean[] {false, true})
            for (int s = 0; s < knife.sectionCount; ++s)
                if (looks[s] != null && looks[s].alpha > 0 && looks[s].reach > 0 && looks[s].gone > 0 == late) section(draws, Pipe.MESH, s, looks[s], sheen);

        for (Layer l : knife.layers)
            if (l.section() >= 0 && l.section() < knife.sectionCount && looks[l.section()] != null && looks[l.section()].reach > 0)
                layer(draws, Pipe.DECOR, l, 0, 0, frame(l.section(), looks[l.section()], 1000));
        // A slash outlives the combo step that made it.
        slash(draws, anim.last, (float) ((t - anim.lastAt) * FRAME_RATE));
        if (anim.playing(t)) slash(draws, anim.clip, frame);
        for (int s = 0; s < knife.sectionCount; ++s) {
            if (looks[s] == null) continue;
            Look wisp = spec.wispLook(anim, t, s, looks[s]);
            if (wisp != null && wisp.alpha > 0) section(draws, Pipe.WISP, s, wisp, 1000);
        }
        fx.reset(sparks);
        spec.buildEffects(anim, t, pose, bones, fx);
        int count = sparks.position() / Gpu.SPARK_SIZE - 3;
        if (count > 0) draws.add(new Gpu.Draw(Pipe.FX, NONE, 0, frame(0, 0, 0, 0), 0, 3, count));
        return draws;
    }

    private void section(List<Gpu.Draw> draws, Pipe pipe, int index, Look look, float sheen) {
        Section s = knife.sections[index];
        draws.add(new Gpu.Draw(pipe, pipe == Pipe.MESH ? textures.materials[s.material()] : NONE, 0, frame(index, look, sheen), 0, s.first(), s.count()));
    }

    private void slash(List<Gpu.Draw> draws, int clip, float frame) {
        for (Layer l : knife.layers) {
            float age = (frame / FRAME_RATE - l.delay()) / Math.max(l.life(), .01f);
            // The streaks repeat along the band, everything else ends with it.
            if (l.section() < 0 && l.clip() == clip && age >= 0 && age < 1) layer(draws, Pipe.SLASH, l, age, l.kind() == STREAKS ? 5 : 7, frame(0, 0, 0, 0));
        }
    }

    private void layer(List<Gpu.Draw> draws, Pipe pipe, Layer l, float age, int clamp, int frame) {
        int at = block();
        for (int i = 0; i < 19; ++i) uniforms.putFloat(l.constants()[i]);
        uniforms.putFloat(l.kind() == DECORATION ? l.constants()[19] : l.kind());
        uniforms.putFloat(at(l.slide(), age)).putFloat(at(l.second(), age)).putFloat(at(l.fade(), age)).putFloat(age);
        Object[] maps = new Object[pipe.samplers.length];
        for (int i = 0; i < maps.length; ++i) maps[i] = textures.pictures[l.pictures()[i]];
        draws.add(new Gpu.Draw(pipe, maps, clamp, frame, at, l.first(), l.count()));
    }

    private static float at(float[] keys, float age) {
        float x = Vec.clamp(age) * (keys.length - 1);
        int i = Math.min((int) x, keys.length - 2);
        return keys[i] + (keys[i + 1] - keys[i]) * (x - i);
    }

    private int block() {
        int at = (uniforms.position() + Gpu.ALIGNMENT - 1) / Gpu.ALIGNMENT * Gpu.ALIGNMENT;
        uniforms.position(at);
        return at;
    }

    /** The Frame block of a section. */
    private int frame(int index, Look look, float sheen) {
        int mode = spec.shaderMode(knife, index);
        float low = knife.boxes[index].low().z(), high = knife.boxes[index].high().z();
        float grip = spec.grip(knife, index, look);
        return frame(new float[] {mode, look.reach, look.glow, look.alpha, low - .01f, grip, high + .01f, sheen}, time, look.ragged, look.lit, look.gone);
    }

    private int frame(float x, float y, float z, float w) { return frame(new float[8], time + x, y, z, w); }

    private int frame(float[] section, float x, float y, float z, float w) {
        // The reference uses a fixed vertical field of view of 42 degrees. Near 1 cm, far 10 m.
        final float lens = 2.6034f, near = 1, far = 1000;
        int at = block();
        uniforms.putFloat(lens * height / width).putFloat(lens).putFloat(far / (far - near)).putFloat(-near * far / (far - near));
        for (float f : section) uniforms.putFloat(f);
        uniforms.putFloat(x).putFloat(y).putFloat(z).putFloat(w);
        return at;
    }
}
