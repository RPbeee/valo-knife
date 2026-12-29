package naifuheart.mc;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.Optional;
import java.util.OptionalDouble;
import naifuheart.Pipe;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;
import org.joml.Vector4fc;

final class GameGpu extends PearlGpu {
    private static final VertexFormat VERTEX = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Normal", GpuFormat.RGB32_FLOAT).addAttribute("UV", GpuFormat.RG32_FLOAT)
            .addAttribute("Bones", GpuFormat.RGBA8_UNORM).addAttribute("Weights", GpuFormat.RGBA8_UNORM).build();
    private static final VertexFormat SPARK = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("UV", GpuFormat.RG32_FLOAT).addAttribute("Age", GpuFormat.R32_FLOAT).addAttribute("Kind", GpuFormat.R32_FLOAT).build();
    private static final ShaderSource SHADERS = new ShaderSource() {
        @Override public String getShader(Identifier id, ShaderType type) { return shader(id, type); }
        @Override public CachedIncludeSource getInclude(Identifier id) { return null; }
        @Override public void close() {}
    };

    @Override protected CompiledRenderPipeline compile(Pipe pipe) {
        ColorTargetState state = new ColorTargetState(pipe.blends() ? Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA) : Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL);
        RenderPipeline.Builder builder = RenderPipeline.builder().withLocation(id(pipe)).withVertexShader(id(pipe)).withFragmentShader(id(pipe)).withBindGroupLayout(inputs(pipe))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false).withColorTargetState(0, state).withVertexBinding(0, pipe.skinned() ? VERTEX : SPARK);
        if (pipe.scene()) builder.withColorTargetState(1, state).withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, pipe == Pipe.MESH));
        return device.compilePipeline(builder.build(), SHADERS, Runnable::run).join().finishCompile();
    }

    @Override protected RenderPassDescriptor describe(Pass pass) {
        Optional<Vector4fc> clear = pass.clear() ? Optional.of(new Vector4f(0)) : Optional.empty();
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(pass::name).withRenderArea(new RenderPass.RenderArea(0, 0, pass.width(), pass.height()));
        builder.withColorAttachment((GpuTextureView) pass.color(), clear);
        if (pass.glow() != null) builder.withColorAttachment((GpuTextureView) pass.glow(), clear);
        if (pass.depth() != null) builder.withDepthAttachment((GpuTextureView) pass.depth(), pass.clear() ? OptionalDouble.of(1) : OptionalDouble.empty());
        return builder.build();
    }
}
