package naifuheart;

import static org.lwjgl.opengl.GL32C.*;

import java.nio.ByteBuffer;
import java.util.List;
import org.lwjgl.opengl.EXTTextureCompressionS3TC;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GLCapabilities;

/** Plain OpenGL 3.2. The game shares the context and remembers its state, so everything touched is put back. */
public final class GlGpu implements Gpu {
    private static final String HEAD = "#version 150\n#define LOC(n)\n";
    private static final int[] SWITCHES = {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_COLOR_LOGIC_OP, GL_POLYGON_OFFSET_FILL, GL_FRAMEBUFFER_SRGB};
    private static final int[] PIXEL_STORE = {GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS};
    private static final int BLOCKS = 3, UNITS = 4;

    private final GLCapabilities caps = GL.getCapabilities();
    private final boolean samplers = caps.OpenGL33 || caps.GL_ARB_sampler_objects;
    private final int[] programs = new int[Pipe.values().length];
    private final int framebuffer, meshArray, sparkArray, sparkBuffer, uniformBuffer;
    private int meshVertexBuffer, meshIndexBuffer;
    private boolean checked;

    public GlGpu() {
        State state = new State();
        try {
            for (Pipe pipe : Pipe.values()) programs[pipe.ordinal()] = program(pipe);
            framebuffer = glGenFramebuffers();
            uniformBuffer = glGenBuffers();
            meshArray = glGenVertexArrays();
            sparkArray = glGenVertexArrays();
            sparkBuffer = glGenBuffers();
            glBindVertexArray(sparkArray);
            glBindBuffer(GL_ARRAY_BUFFER, sparkBuffer);
            attribute(0, 3, GL_FLOAT, SPARK_SIZE, 0);
            attribute(1, 2, GL_FLOAT, SPARK_SIZE, 12);
            attribute(2, 1, GL_FLOAT, SPARK_SIZE, 20);
            attribute(3, 1, GL_FLOAT, SPARK_SIZE, 24);
        } finally {
            state.restore();
        }
    }

    /** A texture of the game, to be used as a target. */
    public static Object wrap(int texture) { return texture; }

    private static void attribute(int index, int size, int type, int stride, long offset) {
        glVertexAttribPointer(index, size, type, type == GL_UNSIGNED_BYTE, stride, offset);
        glEnableVertexAttribArray(index);
    }

    private static int program(Pipe pipe) {
        int program = glCreateProgram();
        int vertex = shader(program, GL_VERTEX_SHADER, pipe.vertexSource(HEAD), pipe), fragment = shader(program, GL_FRAGMENT_SHADER, pipe.fragmentSource(HEAD), pipe);
        String[] inputs = pipe.skinned() ? new String[] {"Position", "Normal", "UV", "Bones", "Weights"} : new String[] {"Position", "UV", "Age", "Kind"};
        for (int i = 0; i < inputs.length; ++i) glBindAttribLocation(program, i, inputs[i]);
        glBindFragDataLocation(program, 0, "color");
        if (pipe.scene()) glBindFragDataLocation(program, 1, "glow");
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(pipe + ": " + glGetProgramInfoLog(program));
        glDeleteShader(vertex);
        glDeleteShader(fragment);
        glUseProgram(program);
        for (int i = 0; i < pipe.samplers.length; ++i) glUniform1i(glGetUniformLocation(program, pipe.samplers[i]), i);
        String[] blocks = {"Frame", "Skeleton", "Layer"};
        for (int i = 0; i < BLOCKS; ++i) {
            int index = glGetUniformBlockIndex(program, blocks[i]);
            if (index != GL_INVALID_INDEX) glUniformBlockBinding(program, index, i);
        }
        return program;
    }

    private static int shader(int program, int type, String source, Pipe pipe) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(pipe + ": " + glGetShaderInfoLog(shader));
        glAttachShader(program, shader);
        return shader;
    }

    @Override public boolean reads(Format format) {
        return switch (format) {
            case BC1 -> caps.GL_EXT_texture_compression_s3tc;
            case BC5 -> true;
            case BC7 -> caps.OpenGL42 || caps.GL_ARB_texture_compression_bptc;
            default -> false;
        };
    }

    private static int code(Format format) {
        return switch (format) {
            case BC1 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGB_S3TC_DXT1_EXT;
            case BC5 -> GL_COMPRESSED_RG_RGTC2;
            case BC7 -> GL42C.GL_COMPRESSED_RGBA_BPTC_UNORM;
            case RG8 -> GL_RG8;
            case RGBA8 -> GL_RGBA8;
            case DEPTH -> GL_DEPTH_COMPONENT32F;
        };
    }

    private record Texture(int id, Format format) {}

    @Override public Object texture(String name, Format format, int width, int height, int levels) {
        State state = new State();
        try {
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, levels - 1);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            if (caps.GL_EXT_texture_filter_anisotropic)
                glTexParameterf(GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                        Math.min(16, glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
            return new Texture(id, format);
        } finally {
            state.restore();
        }
    }

    @Override public void upload(Object texture, int level, int width, int height, ByteBuffer data) {
        State state = new State();
        try {
            Texture t = (Texture) texture;
            glBindTexture(GL_TEXTURE_2D, t.id);
            if (t.format.blocks()) glCompressedTexImage2D(GL_TEXTURE_2D, level, code(t.format), width, height, 0, data);
            else glTexImage2D(GL_TEXTURE_2D, level, code(t.format), width, height, 0, t.format == Format.RG8 ? GL_RG : GL_RGBA, GL_UNSIGNED_BYTE, data);
        } finally {
            state.restore();
        }
    }

    @Override public Object target(String name, Format format, int width, int height) {
        State state = new State();
        try {
            int id = glGenTextures();
            boolean depth = format == Format.DEPTH;
            glBindTexture(GL_TEXTURE_2D, id);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, depth ? GL_NEAREST : GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, depth ? GL_NEAREST : GL_LINEAR);
            glTexImage2D(GL_TEXTURE_2D, 0, code(format), width, height, 0, depth ? GL_DEPTH_COMPONENT : GL_RGBA, depth ? GL_FLOAT : GL_UNSIGNED_BYTE, (ByteBuffer) null);
            return id;
        } finally {
            state.restore();
        }
    }

    @Override public void destroy(Object texture) { glDeleteTextures(id(texture)); }

    private static int id(Object texture) { return texture == null ? 0 : texture instanceof Texture t ? t.id : (Integer) texture; }

    @Override public void geometry(ByteBuffer vertices, ByteBuffer indices) {
        State state = new State();
        try {
            if (meshVertexBuffer != 0) glDeleteBuffers(meshVertexBuffer);
            if (meshIndexBuffer != 0) glDeleteBuffers(meshIndexBuffer);
            glBindVertexArray(meshArray);
            meshVertexBuffer = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, meshVertexBuffer);
            glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
            attribute(0, 3, GL_FLOAT, 40, 0);
            attribute(1, 3, GL_FLOAT, 40, 12);
            attribute(2, 2, GL_FLOAT, 40, 24);
            attribute(3, 4, GL_UNSIGNED_BYTE, 40, 32);
            attribute(4, 4, GL_UNSIGNED_BYTE, 40, 36);
            meshIndexBuffer = glGenBuffers();
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, meshIndexBuffer);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        } finally {
            state.restore();
        }
    }

    @Override public void run(ByteBuffer uniforms, ByteBuffer sparks, List<Pass> passes) {
        State state = new State();
        try {
            for (int s : SWITCHES) glDisable(s);
            glColorMask(true, true, true, true);
            glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glDepthFunc(GL_LEQUAL);
            glBindBuffer(GL_ARRAY_BUFFER, sparkBuffer);
            glBufferData(GL_ARRAY_BUFFER, sparks, GL_STREAM_DRAW);
            glBindBuffer(GL_UNIFORM_BUFFER, uniformBuffer);
            glBufferData(GL_UNIFORM_BUFFER, uniforms, GL_STREAM_DRAW);
            glBindBufferRange(GL_UNIFORM_BUFFER, 1, uniformBuffer, 0, SKELETON_SIZE);
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            for (Pass pass : passes) run(pass);
            checked = true;
            attach(null, null, null);       // keep no texture of the game alive
        } finally {
            state.restore();
        }
    }

    private static void attach(Object color, Object glow, Object depth) {
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, id(color), 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, id(glow), 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, id(depth), 0);
    }

    private void run(Pass pass) {
        attach(pass.color(), pass.glow(), pass.depth());
        glDrawBuffers(pass.glow() == null ? new int[] {GL_COLOR_ATTACHMENT0} : new int[] {GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        if (!checked) {
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException(pass.name() + ": framebuffer " + status);
        }
        glViewport(0, 0, pass.width(), pass.height());
        if (pass.clear()) {
            glDepthMask(true);
            float[] zero = new float[4];
            glClearBufferfv(GL_COLOR, 0, zero);
            if (pass.glow() != null) glClearBufferfv(GL_COLOR, 1, zero);
            if (pass.depth() != null) glClearBufferfv(GL_DEPTH, 0, new float[] {1});
        }
        Pipe last = null;
        for (Draw draw : pass.draws()) {
            Pipe pipe = draw.pipe();
            if (pipe != last) {
                last = pipe;
                glUseProgram(programs[pipe.ordinal()]);
                glBindVertexArray(pipe.skinned() ? meshArray : sparkArray);
                set(GL_BLEND, pipe.blends());
                set(GL_DEPTH_TEST, pipe.scene());
                glDepthMask(pipe == Pipe.MESH);
            }
            for (int i = 0; i < draw.textures().length; ++i) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, id(draw.textures()[i]));
                int wrap = (draw.clamp() >> i & 1) != 0 ? GL_CLAMP_TO_EDGE : GL_REPEAT;
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap);
            }
            glBindBufferRange(GL_UNIFORM_BUFFER, 0, uniformBuffer, draw.frame(), FRAME_SIZE);
            if (pipe.layered) glBindBufferRange(GL_UNIFORM_BUFFER, 2, uniformBuffer, draw.layer(), LAYER_SIZE);
            if (pipe.skinned()) glDrawElements(GL_TRIANGLES, draw.count(), GL_UNSIGNED_INT, draw.first() * 4L);
            else glDrawArrays(GL_TRIANGLES, draw.first(), draw.count());
        }
    }

    private static void set(int what, boolean on) {
        if (on) glEnable(what);
        else glDisable(what);
    }

    /** Remembers the game's state and prepares ours for uploads: no pixel buffer, tightly packed, first texture unit. */
    private final class State {
        private final int program = glGetInteger(GL_CURRENT_PROGRAM), array = glGetInteger(GL_VERTEX_ARRAY_BINDING), buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int uniform = glGetInteger(GL_UNIFORM_BUFFER_BINDING), pixels = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        private final int drawTo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), readFrom = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        private final int depthFunction = glGetInteger(GL_DEPTH_FUNC), unit = glGetInteger(GL_ACTIVE_TEXTURE);
        private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int[] viewport = new int[4], colorMask = new int[4], polygon = new int[2];
        private final int[] blend = {glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB), glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA),
            glGetInteger(GL_BLEND_EQUATION_RGB), glGetInteger(GL_BLEND_EQUATION_ALPHA)};
        private final boolean[] switches = new boolean[SWITCHES.length];
        private final int[] store = new int[PIXEL_STORE.length], textures = new int[UNITS], sampler = new int[UNITS], blocks = new int[BLOCKS];
        private final long[] starts = new long[BLOCKS], sizes = new long[BLOCKS];

        State() {
            glGetIntegerv(GL_VIEWPORT, viewport);
            glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);
            glGetIntegerv(GL_POLYGON_MODE, polygon);
            for (int i = 0; i < SWITCHES.length; ++i) switches[i] = glIsEnabled(SWITCHES[i]);
            for (int i = 0; i < store.length; ++i) {
                store[i] = glGetInteger(PIXEL_STORE[i]);
                glPixelStorei(PIXEL_STORE[i], i == 0 ? 1 : 0);
            }
            for (int i = 0; i < BLOCKS; ++i) {
                blocks[i] = glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, i);
                starts[i] = glGetInteger64i(GL_UNIFORM_BUFFER_START, i);
                sizes[i] = glGetInteger64i(GL_UNIFORM_BUFFER_SIZE, i);
            }
            for (int i = UNITS; i-- > 0;) {
                glActiveTexture(GL_TEXTURE0 + i);
                textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
                if (samplers) {
                    sampler[i] = glGetInteger(GL33C.GL_SAMPLER_BINDING);
                    GL33C.glBindSampler(i, 0);
                }
            }
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        }

        void restore() {
            for (int i = 0; i < UNITS; ++i) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, textures[i]);
                if (samplers) GL33C.glBindSampler(i, sampler[i]);
            }
            glActiveTexture(unit);
            for (int i = 0; i < BLOCKS; ++i) {
                if (sizes[i] > 0) glBindBufferRange(GL_UNIFORM_BUFFER, i, blocks[i], starts[i], sizes[i]);
                else glBindBufferBase(GL_UNIFORM_BUFFER, i, blocks[i]);
            }
            for (int i = 0; i < store.length; ++i) glPixelStorei(PIXEL_STORE[i], store[i]);
            for (int i = 0; i < SWITCHES.length; ++i) set(SWITCHES[i], switches[i]);
            glPolygonMode(GL_FRONT_AND_BACK, polygon[0]);
            glColorMask(colorMask[0] != 0, colorMask[1] != 0, colorMask[2] != 0, colorMask[3] != 0);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            glBlendEquationSeparate(blend[4], blend[5]);
            glBlendFuncSeparate(blend[0], blend[1], blend[2], blend[3]);
            glDepthMask(depthMask);
            glDepthFunc(depthFunction);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawTo);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFrom);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pixels);
            glBindBuffer(GL_UNIFORM_BUFFER, uniform);
            glBindVertexArray(array);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glUseProgram(program);
        }
    }
}
