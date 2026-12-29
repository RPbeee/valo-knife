package naifuheart;

import java.nio.ByteBuffer;
import java.util.List;

/** What the painter needs from a graphics API. Textures are the implementation's own objects. Render thread only. */
public interface Gpu {
    /** Whether textures may have this block compressed format. */
    boolean reads(Format format);

    Object texture(String name, Format format, int width, int height, int levels);

    void upload(Object texture, int level, int width, int height, ByteBuffer data);

    /** Something to draw into and read from. {@code DEPTH} is only for depth tests. */
    Object target(String name, Format format, int width, int height);

    void destroy(Object texture);

    /** Position, normal and uv as floats; four bones and weights as bytes; 32 bit indices. Replaces any prior geometry. */
    void geometry(ByteBuffer vertices, ByteBuffer indices);

    /** Draws everything. The uniforms start with the skeleton; {@code sparks} are the vertices of the other pipes. */
    void run(ByteBuffer uniforms, ByteBuffer sparks, List<Pass> passes);

    /** One set of targets. {@code glow} and {@code depth} may be null. If {@code clear}, they start as 0 and 1. */
    record Pass(String name, Object color, Object glow, Object depth, boolean clear, int width, int height, List<Draw> draws) {}

    /**
     * @param clamp bit per texture: clamp at the edges, else repeat with the best filtering
     * @param frame where the Frame block starts in the uniforms, and {@code layer} the Layer block
     */
    record Draw(Pipe pipe, Object[] textures, int clamp, int frame, int layer, int first, int count) {}

    /** Maximum bone count supported by 8-bit bone indices and the Skeleton uniform block (256 * 48 = 12288 B < 16 KB). */
    int MAX_BONES = 256;
    int SKELETON_SIZE = MAX_BONES * 48, FRAME_SIZE = 64, LAYER_SIZE = 96, ALIGNMENT = 256;
    int UNIFORMS_SIZE = 1 << 16, SPARK_SIZE = FxBuilder.STRIDE, SPARKS_SIZE = (FxBuilder.LIMIT + 3) * SPARK_SIZE;
}
