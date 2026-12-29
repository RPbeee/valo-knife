package naifuheart.mc;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.TransientMemory;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import naifuheart.Format;
import naifuheart.Gpu;
import naifuheart.Pipe;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

/** Draws through the game's own graphics API, which is backed by OpenGL or Vulkan. Textures are {@link GpuTextureView}s. */
final class GameGpu implements Gpu {
    private static final String HEAD = "#version 330\n#extension GL_ARB_separate_shader_objects : require\n#define LOC(n) layout(location = n)\n";
    private static final VertexFormat VERTEX = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Normal", GpuFormat.RGB32_FLOAT).addAttribute("UV", GpuFormat.RG32_FLOAT)
            .addAttribute("Bones", GpuFormat.RGBA8_UNORM).addAttribute("Weights", GpuFormat.RGBA8_UNORM).build();
    private static final VertexFormat SPARK = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("UV", GpuFormat.RG32_FLOAT).addAttribute("Age", GpuFormat.R32_FLOAT).addAttribute("Kind", GpuFormat.R32_FLOAT).build();
    private static final ShaderSource SHADERS = (id, type) -> {
        Pipe pipe = Pipe.valueOf(id.getPath().toUpperCase(Locale.ROOT));
        return type == ShaderType.VERTEX ? pipe.vertexSource(HEAD) : pipe.fragmentSource(HEAD);
    };

    private final GpuDevice device = RenderSystem.getDevice();
    private final Map<Pipe, RenderPipeline> pipelines = new EnumMap<>(Pipe.class);
    private final GpuSampler repeat = sampler(AddressMode.REPEAT, Math.min(16, device.getDeviceInfo().limits().maxAnisotropy())), clamp = sampler(AddressMode.CLAMP_TO_EDGE, 1);
    private GpuBuffer vertices, indices;

    private GpuSampler sampler(AddressMode mode, int anisotropy) {
        return device.createSampler(mode, mode, FilterMode.LINEAR, FilterMode.LINEAR, anisotropy, OptionalDouble.empty());
    }

    private static RenderPipeline pipeline(Pipe pipe) {
        Identifier id = Identifier.fromNamespaceAndPath("naifuheart", pipe.name().toLowerCase(Locale.ROOT));
        BindGroupLayout.Builder inputs = BindGroupLayout.builder().withUniform("Frame", UniformType.UNIFORM_BUFFER);
        if (pipe.skinned()) inputs.withUniform("Skeleton", UniformType.UNIFORM_BUFFER);
        if (pipe.layered) inputs.withUniform("Layer", UniformType.UNIFORM_BUFFER);
        for (String sampler : pipe.samplers) inputs.withSampler(sampler);
        ColorTargetState state = new ColorTargetState(pipe.blends() ? Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA) : Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL);
        RenderPipeline.Builder builder = RenderPipeline.builder().withLocation(id).withVertexShader(id).withFragmentShader(id).withBindGroupLayout(inputs.build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false).withColorTargetState(0, state).withVertexBinding(0, pipe.skinned() ? VERTEX : SPARK);
        if (pipe.scene()) builder.withColorTargetState(1, state).withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, pipe == Pipe.MESH));
        return builder.build();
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
        if (pipelines.isEmpty()) {
            for (Pipe pipe : Pipe.values()) pipelines.put(pipe, pipeline(pipe));
            compile();      // now, so that the first use does not stutter
        }
    }

    /** Does nothing for those that are compiled. Reloading resources drops them all, and the game knows nothing of our shaders. */
    private void compile() {
        for (RenderPipeline pipeline : pipelines.values())
            if (!device.precompilePipeline(pipeline, SHADERS).isValid()) throw new IllegalStateException("No pipeline for " + pipeline);
    }

    @Override public void run(ByteBuffer uniforms, ByteBuffer sparks, List<Pass> passes) {
        compile();
        CommandEncoder encoder = device.createCommandEncoder();
        TransientMemory memory = encoder.transientMemory();
        GpuBufferSlice blocks = memory.uploadGpu(uniforms, ALIGNMENT, GpuBuffer.USAGE_UNIFORM), points = memory.uploadGpu(sparks, 4, GpuBuffer.USAGE_VERTEX);
        for (Pass pass : passes) {
            GpuTextureView color = (GpuTextureView) pass.color();
            RenderPassDescriptor descriptor = RenderPassDescriptor.create(pass::name).withRenderArea(new RenderPass.RenderArea(0, 0, pass.width(), pass.height()));
            descriptor.withColorAttachment(color, pass.clear() ? Optional.of(new Vector4f(0)) : Optional.empty());
            if (pass.glow() != null) descriptor.withColorAttachment((GpuTextureView) pass.glow(), pass.clear() ? Optional.of(new Vector4f(0)) : Optional.empty());
            if (pass.depth() != null) descriptor.withDepthAttachment((GpuTextureView) pass.depth(), pass.clear() ? OptionalDouble.of(1) : OptionalDouble.empty());
            try (RenderPass out = encoder.createRenderPass(descriptor)) {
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
                        out.bindTexture(last.samplers[i], (GpuTextureView) draw.textures()[i], (draw.clamp() >> i & 1) != 0 ? clamp : repeat);
                    if (last.skinned()) out.drawIndexed(draw.count(), 1, draw.first(), 0, 0);
                    else out.draw(draw.count(), 1, draw.first(), 0);
                }
            }
        }
    }
}
