package naifuheart;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import org.lwjgl.system.MemoryUtil;

/** Brings the pictures to the GPU a few megabytes per frame, unpacked on another thread where needed. */
final class Textures {
    private static final int PER_FRAME = 12 << 20;

    /** One level of a picture, first as it is in the file and then as the GPU takes it. */
    private record Part(Object texture, Format from, Format to, int level, int width, int height, ByteBuffer data) {}

    final Object[][] materials;
    final Object[] pictures;
    private final BlockingQueue<Part> ready = new ArrayBlockingQueue<>(3);
    private final Thread worker;
    private volatile boolean closed;
    private int missing;

    Textures(Gpu gpu, Knife knife) {
        materials = new Object[knife.materialCount][4];
        List<Part> parts = new ArrayList<>();
        for (int m = 0; m < knife.materialCount; ++m)
            for (int i = 0; i < 4; ++i) materials[m][i] = add(gpu, "material " + m + "." + i, knife.materials[m][i], Format.RGBA8, parts);
        pictures = new Object[knife.pictures.length];
        for (int i = 0; i < pictures.length; ++i) pictures[i] = add(gpu, "effect " + i, knife.pictures[i], Format.RG8, parts);
        missing = parts.size();
        worker = new Thread(() -> unpack(parts), "NaifuHeart textures");
        worker.setDaemon(true);
        worker.start();
    }

    private static Object add(Gpu gpu, String name, Knife.Picture p, Format plain, List<Part> parts) {
        Format from = p.format();
        Format to = !from.blocks() || gpu.reads(from) ? from : from == Format.BC5 ? Format.RG8 : plain;
        Object texture = gpu.texture(name, to, p.width(), p.height(), p.levels());
        for (int i = 0, at = 0; i < p.levels(); ++i) {
            int width = p.width() >> i, height = p.height() >> i, size = from.bytes(width, height);
            parts.add(new Part(texture, from, to, i, width, height, p.data().slice(at, size).order(p.data().order())));
            at += size;
        }
        return texture;
    }

    private void unpack(List<Part> parts) {
        try {
            for (Part p : parts) {
                if (closed) return;
                if (p.from != p.to) {
                    ByteBuffer data = MemoryUtil.memAlloc(p.to.bytes(p.width, p.height));
                    Blocks.unpack(p.from, p.width, p.height, p.data, p.to, data);
                    if (closed) {
                        MemoryUtil.memFree(data);
                        return;
                    }
                    p = new Part(p.texture, p.from, p.to, p.level, p.width, p.height, data);
                }
                ready.put(p);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Throwable e) {
            if (!closed) Painter.LOG.error("Could not unpack the textures", e);
        }
    }

    /** Uploads some of what is left. Returns whether everything is there. */
    boolean advance(Gpu gpu) {
        for (int bytes = 0; missing > 0 && bytes < PER_FRAME; --missing) {
            Part p = ready.poll();
            if (p == null) return false;
            gpu.upload(p.texture, p.level, p.width, p.height, p.data);
            bytes += p.data.capacity();
            if (p.from != p.to) MemoryUtil.memFree(p.data);
        }
        return missing == 0;
    }

    /** Stops background unpacking and frees GPU textures. Render thread only. */
    void destroy(Gpu gpu) {
        closed = true;
        worker.interrupt();
        for (Part p; (p = ready.poll()) != null;) {
            if (p.from != p.to) MemoryUtil.memFree(p.data);
        }
        for (Object[] group : materials)
            for (Object t : group) if (t != null) gpu.destroy(t);
        for (Object t : pictures) if (t != null) gpu.destroy(t);
    }
}
