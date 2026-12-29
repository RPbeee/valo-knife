package naifuheart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * How something is drawn. All use triangle lists, no culling, and blend premultiplied colours unless noted.
 * The first five draw colour and glow together with a depth test (nearer or equal passes, 1 is far).
 */
public enum Pipe {
    /** The only one that writes depth. */
    MESH("mesh", "mesh", false, "colorMap", "maskMap", "normalMap", "materialMap"),
    DECOR("mesh", "decor", true, "colorMap"),
    SLASH("mesh", "slash", true, "colorMap", "maskMap", "normalMap"),
    WISP("mesh", "wisp", false),
    FX("fx", "fx", false),
    /** Replaces what is there, like BLUR. */
    COPY("full", "copy", false, "colorMap"),
    BLUR("full", "blur", false, "colorMap"),
    OUTPUT("full", "output", false, "colorMap", "maskMap");

    private final String vertex, fragment;
    /** Uses the Layer block. All use Frame. */
    public final boolean layered;
    public final String[] samplers;

    Pipe(String vertex, String fragment, boolean layered, String... samplers) {
        this.vertex = vertex;
        this.fragment = fragment;
        this.layered = layered;
        this.samplers = samplers;
    }

    /** Draws skinned, indexed geometry and uses the Skeleton block. The others read sparks: position, uv, age, kind. */
    public boolean skinned() { return ordinal() <= WISP.ordinal(); }
    public boolean scene() { return ordinal() <= FX.ordinal(); }
    public boolean blends() { return this != COPY && this != BLUR; }

    /** {@code head} holds the version and defines LOC(n), the place of an input or output. */
    public String vertexSource(String head) {
        return head + (this == DECOR ? "#define LAYER\n" : "") + read("common.glsl") + read(vertex + ".vsh");
    }

    public String fragmentSource(String head) {
        return head + read("common.glsl") + (layered ? read("layer.glsl") : "") + read(fragment + ".fsh");
    }

    private static String read(String name) {
        try (InputStream in = Pipe.class.getResourceAsStream("/naifuheart/shaders/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
