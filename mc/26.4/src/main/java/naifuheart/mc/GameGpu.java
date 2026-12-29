package naifuheart.mc;

import com.mojang.blaze3d.pipeline.PipelineBuilder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import naifuheart.Pipe;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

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

    private static final RenderPassLayout SCENE = RenderPassLayout.simple("NaifuHeart scene", GpuFormat.RGBA8_UNORM, 2, GpuFormat.D32_FLOAT);
    private static final RenderPassLayout IMAGE = RenderPassLayout.simple("NaifuHeart image", GpuFormat.RGBA8_UNORM);

    @Override protected CompiledRenderPipeline compile(Pipe pipe) {
        ColorTargetState state = new ColorTargetState(pipe.blends() ? Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA) : Optional.empty(), ColorTargetState.WRITE_ALL);
        RenderPipeline.Builder builder = RenderPipeline.builder().withLocation(id(pipe)).withVertexShader(id(pipe)).withFragmentShader(id(pipe)).withBindGroupLayout(inputs(pipe))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false).withColorTargetState(0, state).withVertexBinding(0, pipe.skinned() ? VERTEX : SPARK);
        if (pipe.scene()) builder.withColorTargetState(1, state).withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, pipe == Pipe.MESH));
        try (PipelineBuilder compiler = new PipelineBuilder(device)) {
            return compiler.compilePipeline(builder.build(), (pipe.scene() ? SCENE : IMAGE).subpass(0), SHADERS).finishCompile();
        }
    }

    @Override protected RenderPassDescriptor describe(Pass pass) {
        GpuTextureView color = (GpuTextureView) pass.color(), glow = (GpuTextureView) pass.glow(), depth = (GpuTextureView) pass.depth();
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(pass::name, depth != null ? SCENE : IMAGE);
        if (pass.clear()) {
            builder.withAttachment(color, new Vector4f(0));
            if (glow != null) builder.withAttachment(glow, new Vector4f(0));
            if (depth != null) builder.withAttachment(depth, 1f);
        } else {
            builder.withAttachment(color);
            if (glow != null) builder.withAttachment(glow);
            if (depth != null) builder.withAttachment(depth);
        }
        return builder.build(new RenderPass.RenderArea(0, 0, pass.width(), pass.height()));
    }
}
