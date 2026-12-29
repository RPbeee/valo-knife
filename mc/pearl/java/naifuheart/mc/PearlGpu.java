package naifuheart.mc;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import naifuheart.Format;
import naifuheart.Gpu;
import naifuheart.Pipe;
import net.minecraft.resources.Identifier;

/**
 * Draws through the game's own graphics API, which is backed by OpenGL or Vulkan. Textures are {@link GpuTextureView}s.
 * How pipelines and passes are described changed with 26.4 and is left to the adapters.
 */
abstract class PearlGpu implements Gpu {
    private static final String HEAD = "#version 330\n#extension GL_ARB_separate_shader_objects : require\n#define LOC(n) layout(location = n)\n";

    protected final GpuDevice device = RenderSystem.getDevice();
    private final Map<Pipe, CompiledRenderPipeline> pipelines = new EnumMap<>(Pipe.class);
    private final GpuSampler repeat = sampler(AddressMode.REPEAT, Math.min(16, device.getDeviceInfo().limits().maxAnisotropy())), clamp = sampler(AddressMode.CLAMP_TO_EDGE, 1);
    private GpuBuffer vertices, indices;

    /** Draws into RGBA8 like the game. Null if the shaders don't compile, which the game has then logged. */
    protected abstract CompiledRenderPipeline compile(Pipe pipe);
    protected abstract RenderPassDescriptor describe(Pass pass);

    protected static Identifier id(Pipe pipe) { return Identifier.fromNamespaceAndPath("naifuheart", pipe.name().toLowerCase(Locale.ROOT)); }

    protected static String shader(Identifier id, ShaderType type) {
        Pipe pipe = Pipe.valueOf(id.getPath().toUpperCase(Locale.ROOT));
        return type == ShaderType.VERTEX ? pipe.vertexSource(HEAD) : pipe.fragmentSource(HEAD);
    }

    protected static BindGroupLayout inputs(Pipe pipe) {
        BindGroupLayout.Builder inputs = BindGroupLayout.builder().withUniform("Frame", UniformType.UNIFORM_BUFFER);
        if (pipe.skinned()) inputs.withUniform("Skeleton", UniformType.UNIFORM_BUFFER);
        if (pipe.layered) inputs.withUniform("Layer", UniformType.UNIFORM_BUFFER);
        for (String sampler : pipe.samplers) inputs.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
        return inputs.build();
    }

    private GpuSampler sampler(AddressMode mode, int anisotropy) {
        return device.createSampler(mode, mode, FilterMode.LINEAR, FilterMode.LINEAR, anisotropy, OptionalDouble.empty());
    }

    @Override public boolean reads(Format format) { return false; }

    @Override public Object texture(String name, Format format, int width, int height, int levels) {
        return device.createTextureView(device.createTexture("NaifuHeart " + name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, code(format), width, height, 1, levels));
    }

    @Override public Object target(String name, Format format, int width, int height) {
        int usage = format == Format.DEPTH ? GpuTexture.USAGE_RENDER_ATTACHMENT : GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
        return device.createTextureView(device.createTexture("NaifuHeart " + name, usage, code(format), width, height, 1, 1));
    }

    private static GpuFormat code(Format format) {
        return switch (format) {
            case RG8 -> GpuFormat.RG8_UNORM;
            case RGBA8 -> GpuFormat.RGBA8_UNORM;
            case DEPTH -> GpuFormat.D32_FLOAT;
            default -> throw new IllegalArgumentException(format.name());
        };
    }

    @Override public void upload(Object texture, int level, int width, int height, ByteBuffer data) {
        device.createCommandEncoder().writeToTexture(((GpuTextureView) texture).texture(), data, level, 0, 0, 0, width, height);
    }

    @Override public void destroy(Object texture) {
        GpuTextureView view = (GpuTextureView) texture;
        view.close();
        view.texture().close();
    }

    @Override public void geometry(ByteBuffer vertices, ByteBuffer indices) {
        if (this.vertices != null) this.vertices.close();
        if (this.indices != null) this.indices.close();
        this.vertices = device.createBuffer(() -> "NaifuHeart vertices", GpuBuffer.USAGE_VERTEX, vertices);
        this.indices = device.createBuffer(() -> "NaifuHeart indices", GpuBuffer.USAGE_INDEX, indices);
        // Now, so that the first use does not stutter.
        if (pipelines.isEmpty()) {
            for (Pipe pipe : Pipe.values()) {
                CompiledRenderPipeline made = compile(pipe);
                if (made == null) throw new IllegalStateException("No pipeline for " + pipe);
                pipelines.put(pipe, made);
            }
        }
    }

    @Override public void run(ByteBuffer uniforms, ByteBuffer sparks, List<Pass> passes) {
        CommandEncoder encoder = device.createCommandEncoder();
        TransientMemory memory = encoder.transientMemory();
        GpuBufferSlice blocks = memory.uploadGpu(uniforms, ALIGNMENT, GpuBuffer.USAGE_UNIFORM), points = memory.uploadGpu(sparks, 4, GpuBuffer.USAGE_VERTEX);
        for (Pass pass : passes) {
            try (RenderPass out = encoder.createRenderPass(describe(pass))) {
                Pipe last = null;
                for (Draw draw : pass.draws()) {
                    if (draw.pipe() != last) {
                        last = draw.pipe();
                        out.setPipeline(pipelines.get(last));
                        out.setVertexBuffer(0, last.skinned() ? vertices.slice() : points);
                        if (last.skinned()) {
                            out.setIndexBuffer(indices, IndexType.INT);
                            out.setUniform("Skeleton", blocks.slice(0, SKELETON_SIZE));
                        }
                    }
                    out.setUniform("Frame", blocks.slice(draw.frame(), FRAME_SIZE));
                    if (last.layered) out.setUniform("Layer", blocks.slice(draw.layer(), LAYER_SIZE));
                    for (int i = 0; i < last.samplers.length; ++i)
                        out.setUniform(last.samplers[i], (GpuTextureView) draw.textures()[i], (draw.clamp() >> i & 1) != 0 ? clamp : repeat);
                    if (last.skinned()) out.drawIndexed(draw.count(), 1, draw.first(), 0, 0);
                    else out.draw(draw.count(), 1, draw.first(), 0);
                }
            }
        }
    }
}
