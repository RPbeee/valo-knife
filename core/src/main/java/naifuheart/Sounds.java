package naifuheart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.Random;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

/**
 * Plays the sounds of a clip along with its animation. Every take is all that is heard during one whole clip,
 * so its timing cannot drift. Uses the audio output that Minecraft has opened. Render thread only.
 */
final class Sounds {
    static final int RATE = 48000;
    private static final float LEVEL = .7f;                 // as loud as the game's own attack sounds
    private static final float MARK = 4242.5f;              // tells our sources from others after the game reopened the output
    private static final double CROSS = .03, FADE = .12;    // seconds
    private static final double IN_COMBO = .55;

    /** What is heard during one clip: a part of the decoded audio. */
    record Take(int clip, int first, int count) {}

    private final KnifeSpec.Clips clips;
    final float[][] marks;                  // when a clip's sounds begin, in seconds
    final Take[] takes;
    ShortBuffer audio;                      // stereo
    private final int[] buffers;
    private final Voice[] voices = {new Voice(), new Voice(), new Voice(), new Voice()};
    private final Random random = new Random();
    private Voice current;
    private Voice loopVoice;
    private boolean pendingLoop;
    private double loopStart;
    private int heardPlayId = -1;           // playId of the clip that `current` belongs to
    private int lastTake = -1;
    private boolean broken;

    static final class Voice {
        int source, clip;
        double start, end, fade;            // the fade is over at the end
        boolean active;

        float gain(double t) { return LEVEL * (float) Math.max(Math.min((end - t) / fade, 1), 0); }

        /** Lets it go silent until {@code age} seconds after its start. */
        void stop(double age, double t) {
            if (start + age >= end) return;
            end = start + age;
            fade = Math.min(FADE, Math.max(end - t, CROSS));
        }
    }

    Sounds(ByteBuffer file, KnifeSpec spec) throws IOException {
        this.clips = spec.clips();
        file.order(ByteOrder.LITTLE_ENDIAN);
        if (file.getInt() != 0x3153484E) throw new IOException("Not a sound file");
        marks = new float[file.getInt()][];
        for (int c = 0; c < marks.length; ++c) {
            marks[c] = new float[file.getInt()];
            for (int i = 0; i < marks[c].length; ++i) marks[c][i] = file.getFloat();
        }
        takes = new Take[file.getInt()];
        for (int i = 0; i < takes.length; ++i) takes[i] = new Take(file.getInt(), file.getInt(), file.getInt());
        buffers = new int[takes.length];
        int size = file.getInt();
        if (size != file.remaining()) throw new IOException("Damaged sound file");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channels = stack.mallocInt(1), rate = stack.mallocInt(1);
            audio = STBVorbis.stb_vorbis_decode_memory(file, channels, rate);
            if (audio == null || channels.get(0) != 2 || rate.get(0) != RATE) throw new IOException("Unexpected audio format");
        }
    }

    static Sounds load(KnifeSpec spec) throws IOException {
        String resource = spec.soundResource();
        if (resource == null) return null;
        byte[] data;
        try (InputStream in = Sounds.class.getResourceAsStream(resource)) {
            if (in == null) throw new IOException("Missing sound resource: " + resource);
            data = in.readAllBytes();
        }
        ByteBuffer file = MemoryUtil.memAlloc(data.length);
        try {
            return new Sounds(file.put(data).flip(), spec);
        } finally {
            MemoryUtil.memFree(file);
        }
    }

    /** Stops playback and releases OpenAL and decoded audio resources. Render thread only. */
    void close() {
        if (ALC10.alcGetCurrentContext() != 0) {
            for (Voice v : voices) {
                if (v.source != 0 && AL10.alIsSource(v.source)) {
                    AL10.alSourceStop(v.source);
                    AL10.alDeleteSources(v.source);
                }
                v.source = 0;
                v.active = false;
            }
            for (int i = 0; i < buffers.length; ++i) {
                if (buffers[i] != 0 && AL10.alIsBuffer(buffers[i])) AL10.alDeleteBuffers(buffers[i]);
                buffers[i] = 0;
            }
        }
        current = null;
        loopVoice = null;
        pendingLoop = false;
        if (audio != null) {
            LibCStdlib.free(audio);
            audio = null;
        }
    }

    /** Call every frame. {@code held}: the knife is on screen. {@code volume}: what the game's settings ask for. */
    void update(Animator animator, boolean held, double t, float volume) {
        if (broken || audio == null) return;
        try {
            boolean begins = held && animator.clip != clips.idle() && animator.playId != heardPlayId, active = pendingLoop;
            for (Voice v : voices) active |= v.active;
            if (!begins && !active) return;
            if (!open()) {
                if (begins) heardPlayId = animator.playId;
                return;
            }
            // Older versions of the game give the master volume to the listener, newer ones to every source.
            float listener = AL10.alGetListenerf(AL10.AL_GAIN);
            volume = listener > 0 ? volume / listener : 0;
            if (begins) {
                heardPlayId = animator.playId;
                if (loopVoice != null) {
                    loopVoice.stop(t - loopVoice.start + FADE, t);
                    loopVoice = null;
                }
                pendingLoop = false;
                play(animator.clip, animator.at, t, volume);
                if (animator.clip == clips.inspect() && clips.inspectLoop() != null && hasTakes(clips.inspect() + 1)) {
                    pendingLoop = true;
                    loopStart = animator.at + clips.inspectLoop().startFrame() / (double) Knife.FRAME_RATE;
                }
            } else if (!held && current != null) {
                current.stop(end(current.clip, t - current.start, false), t);
                current = null;
            }
            boolean inLoop = held && animator.inspectLooping && animator.clip == clips.inspect() && animator.playId == heardPlayId;
            if (pendingLoop) {
                if (!inLoop) pendingLoop = false;
                else if (t >= loopStart) {
                    playLoop(clips.inspect() + 1, loopStart, t, volume);
                    pendingLoop = false;
                }
            }
            if (loopVoice != null && !inLoop) {
                loopVoice.stop(t - loopVoice.start + FADE, t);
                loopVoice = null;
            }
            for (Voice v : voices) {
                if (!v.active) continue;
                if (t >= v.end) {
                    AL10.alSourceStop(v.source);
                    v.active = false;
                } else AL10.alSourcef(v.source, AL10.AL_GAIN, v.gain(t) * volume);
            }
        } catch (Throwable e) {
            broken = true;
            Painter.LOG.error("Sound failed; the knife stays silent", e);
        }
    }

    /**
     * When a clip that is given up at {@code age} falls silent. The game lets sounds that have begun ring on but starts
     * no more, so that is just before the next would begin. The takes of the later combo attacks contain the end of
     * the attack before, which must not be heard twice.
     */
    double end(int clip, double age, boolean combo) {
        if (combo && age < IN_COMBO) return age + CROSS;
        if (clip >= 0 && clip < marks.length) {
            for (float mark : marks[clip]) if (mark > age) return Math.max(mark, age + CROSS);
        }
        return 100;
    }

    private void play(int clip, double start, double t, float volume) {
        if (current != null) {
            boolean combo = clips.isComboStep(current.clip, clip);
            current.stop(end(current.clip, t - current.start, combo), t);
            current = null;
        }
        int take = choose(clip);
        if (take < 0) return;
        Voice voice = voices[0];
        for (Voice v : voices) {
            if (!v.active) {
                voice = v;
                break;
            }
            if (v.start < voice.start) voice = v;
        }
        AL10.alSourceStop(voice.source);
        if (buffers[take] == 0) {
            Take part = takes[take];
            buffers[take] = AL10.alGenBuffers();
            AL10.alBufferData(buffers[take], AL10.AL_FORMAT_STEREO16, audio.slice(part.first * 2, part.count * 2), RATE);
        }
        voice.clip = clip;
        voice.start = start;
        voice.end = start + (double) takes[take].count / RATE;
        voice.fade = CROSS;
        voice.active = true;
        AL10.alSourcei(voice.source, AL10.AL_BUFFER, buffers[take]);
        AL10.alSourcei(voice.source, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSourcef(voice.source, AL10.AL_GAIN, LEVEL * volume);
        // Only catch up after a hitch: the first milliseconds are the punch of the swing.
        if (t - start > .05) AL10.alSourcef(voice.source, AL11.AL_SEC_OFFSET, (float) Math.min(t - start, voice.end - start - .01));
        AL10.alSourcePlay(voice.source);
        current = voice;
        int error = AL10.alGetError();
        if (error != 0) Painter.LOG.warn("OpenAL error {} while playing", Integer.toHexString(error));
    }

    private void playLoop(int clip, double start, double t, float volume) {
        int take = choose(clip);
        if (take < 0) return;
        Voice voice = voices[0];
        for (Voice v : voices) {
            if (!v.active) {
                voice = v;
                break;
            }
            if (v != current && (voice == current || v.start < voice.start)) voice = v;
        }
        AL10.alSourceStop(voice.source);
        if (buffers[take] == 0) {
            Take part = takes[take];
            buffers[take] = AL10.alGenBuffers();
            AL10.alBufferData(buffers[take], AL10.AL_FORMAT_STEREO16, audio.slice(part.first * 2, part.count * 2), RATE);
        }
        voice.clip = clip;
        voice.start = start;
        voice.end = Double.POSITIVE_INFINITY;
        voice.fade = FADE;
        voice.active = true;
        AL10.alSourcei(voice.source, AL10.AL_BUFFER, buffers[take]);
        AL10.alSourcei(voice.source, AL10.AL_LOOPING, AL10.AL_TRUE);
        AL10.alSourcef(voice.source, AL10.AL_GAIN, LEVEL * volume);
        double dur = (double) takes[take].count / RATE;
        double offset = dur > 0 ? Math.max(t - start, 0) % dur : 0;
        if (offset > .005) AL10.alSourcef(voice.source, AL11.AL_SEC_OFFSET, (float) offset);
        AL10.alSourcePlay(voice.source);
        loopVoice = voice;
        int error = AL10.alGetError();
        if (error != 0) Painter.LOG.warn("OpenAL error {} while playing loop", Integer.toHexString(error));
    }

    private boolean hasTakes(int clip) {
        for (Take t : takes) if (t.clip == clip) return true;
        return false;
    }

    /** One of the takes of this clip, avoiding the same twice in a row when alternatives exist. */
    private int choose(int clip) {
        int count = 0, pick = -1, fallback = -1;
        for (int i = 0; i < takes.length; ++i) {
            if (takes[i].clip != clip) continue;
            fallback = i;
            if (i != lastTake && random.nextInt(++count) == 0) pick = i;
        }
        return lastTake = pick >= 0 ? pick : fallback;
    }

    /** Whether there is an output. The game closes it and opens another when the device or the resources change. */
    private boolean open() {
        if (ALC10.alcGetCurrentContext() == 0) return false;
        int first = voices[0].source;
        if (first != 0 && AL10.alIsSource(first) && AL10.alGetSourcef(first, AL10.AL_REFERENCE_DISTANCE) == MARK) return true;
        Arrays.fill(buffers, 0);
        current = null;
        loopVoice = null;
        pendingLoop = false;
        AL10.alGetError();
        for (Voice v : voices) {
            v.active = false;
            v.source = AL10.alGenSources();
            if (AL10.alGetError() != 0) {
                voices[0].source = 0;
                return false;
            }
            AL10.alSourcei(v.source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            AL10.alSourcef(v.source, AL10.AL_REFERENCE_DISTANCE, MARK);
            AL10.alSourcef(v.source, AL10.AL_ROLLOFF_FACTOR, 0);
        }
        Painter.LOG.info("Sound ready");
        return true;
    }
}
