package naifuheart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Decides when the active knife is in the hand and manages asynchronous loading and switching between registered knives.
 * The version-specific adapters call {@link #hand} and {@link #frame}.
 */
public final class NaifuHeart {
    private static final Object LOCK = new Object();

    private static int generation;
    private static KnifeSpec pendingSpec;       // set by the loading thread
    private static Knife pendingKnife;
    private static ByteBuffer pendingFile;
    private static Sounds pendingSounds;
    private static boolean pendingSoundsDone;

    private static Gpu gpu;
    private static KnifeSpec activeSpec;
    private static Painter painter;
    private static Animator animator;
    private static Sounds sounds;
    private static boolean ready, broken, wanted;
    private static double lastShown = -100;
    static final Toggle TOGGLE = new Toggle();

    private NaifuHeart() {}

    /** Equipped by one press until the next, or until another slot is selected. */
    static final class Toggle {
        boolean active;
        private int slot;
        private Object player;

        /** {@code visible}: the hand is on screen, else the key does nothing. */
        boolean update(boolean pressed, boolean visible, int slot, Object player) {
            if (active && (slot != this.slot || player != this.player)) active = false;
            if (pressed && visible) {
                active = !active;
                this.slot = slot;
                this.player = player;
            }
            return active;
        }
    }

    /** Reads the currently selected knife in the background. Call once, early. */
    public static void load() {
        load(KnifeRegistry.current());
    }

    /** Cycles to the next registered knife and begins loading it if more than one is registered. */
    public static boolean switchKnife() {
        if (!KnifeRegistry.next()) return false;
        KnifeSpec next = KnifeRegistry.current();
        Painter.LOG.info("Switching knife to {}", next.displayName());
        load(next);
        return true;
    }

    /** Selects a registered knife by id and begins loading it if it differs from the current selection. */
    public static boolean selectKnife(String id) {
        if (!KnifeRegistry.select(id)) return false;
        KnifeSpec next = KnifeRegistry.current();
        Painter.LOG.info("Selecting knife {}", next.displayName());
        load(next);
        return true;
    }

    private static void load(KnifeSpec spec) {
        final int gen;
        synchronized (LOCK) {
            gen = ++generation;
            if (pendingFile != null) {
                MemoryUtil.memFree(pendingFile);
                pendingFile = null;
            }
            if (pendingSounds != null) {
                pendingSounds.close();
                pendingSounds = null;
            }
            pendingSpec = null;
            pendingKnife = null;
            pendingSoundsDone = false;
        }
        Thread thread = new Thread(() -> {
            ByteBuffer data = null;
            try {
                double start = seconds();
                data = read(spec.modelResource());
                Knife loaded = new Knife(data, spec);
                synchronized (LOCK) {
                    if (gen != generation) {
                        MemoryUtil.memFree(data);
                        return;
                    }
                    pendingSpec = spec;
                    pendingKnife = loaded;
                    pendingFile = data;
                    data = null;
                }
                Painter.LOG.info("Knife '{}' loaded in {} ms", spec.displayName(), Math.round((seconds() - start) * 1000));
            } catch (Throwable e) {
                if (data != null) MemoryUtil.memFree(data);
                Painter.LOG.error("Could not load knife '{}'", spec.displayName(), e);
                return;
            }
            Sounds loadedSounds = null;
            try {
                loadedSounds = Sounds.load(spec);
            } catch (Throwable e) {
                Painter.LOG.error("Could not load sounds for '{}'; the knife stays silent", spec.displayName(), e);
            }
            synchronized (LOCK) {
                if (gen != generation) {
                    if (loadedSounds != null) loadedSounds.close();
                    return;
                }
                pendingSounds = loadedSounds;
                pendingSoundsDone = true;
            }
        }, "NaifuHeart loader (" + spec.id() + ")");
        thread.setDaemon(true);
        thread.start();
    }

    static ByteBuffer read(String resource) throws IOException {
        byte[] bytes;
        try (InputStream in = NaifuHeart.class.getResourceAsStream(resource)) {
            if (in == null) throw new IOException("Missing model resource: " + resource);
            bytes = in.readAllBytes();
        }
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        return data.put(bytes).flip();
    }

    static double seconds() { return System.nanoTime() / 1e9; }

    /** Call where the game is about to draw the first-person hands. Returns whether the knife replaces them. */
    public static boolean hand(Game game) {
        wanted = true;
        if (game.switched() && switchKnife()) game.notifyKnife(KnifeRegistry.current().displayName());
        boolean active = TOGGLE.update(game.toggled(), true, game.slot(), game.player());
        if (!active || !ready || broken || animator == null) return false;
        double t = seconds();
        if (t - lastShown > .3) animator.equip(t);
        lastShown = t;
        animator.update(t, game.attacks(), game.usesAlternate(), game.inspects());
        return true;
    }

    /** Call once per frame when the world and the hands are drawn, but not the HUD. */
    public static void frame(Game game) {
        boolean hand = wanted;
        wanted = false;
        if (broken) return;
        try {
            if (!hand) {
                if (game.switched() && switchKnife()) game.notifyKnife(KnifeRegistry.current().displayName());
                TOGGLE.update(game.toggled(), false, game.slot(), game.player());
            }
            adoptPending(game);
            if (!ready) {
                if (painter != null) {
                    ready = painter.ready();
                    if (ready) Painter.LOG.info("Knife '{}' ready", activeSpec.displayName());
                }
            } else {
                boolean held = hand && TOGGLE.active;
                double t = seconds();
                if (sounds != null) sounds.update(animator, held, t, game.volume());
                if (held) painter.draw(animator, t, game.target(), game.width(), game.height());
            }
        } catch (Throwable e) {
            broken = true;
            Painter.LOG.error("Drawing failed; the normal hand stays", e);
        }
    }

    private static void adoptPending(Game game) {
        KnifeSpec nextSpec = null;
        Knife nextKnife = null;
        ByteBuffer nextFile = null;
        Sounds nextSounds = null;
        boolean adoptSounds = false;

        synchronized (LOCK) {
            if (pendingKnife != null) {
                nextSpec = pendingSpec;
                nextKnife = pendingKnife;
                nextFile = pendingFile;
                pendingSpec = null;
                pendingKnife = null;
                pendingFile = null;
            }
            if (pendingSoundsDone && (nextSpec != null || activeSpec != null)) {
                nextSounds = pendingSounds;
                pendingSounds = null;
                pendingSoundsDone = false;
                adoptSounds = true;
            }
        }

        if (nextKnife != null) {
            if (painter != null) painter.destroy();
            if (sounds != null) {
                sounds.close();
                sounds = null;
            }
            if (gpu == null) gpu = game.createGpu();
            activeSpec = nextSpec;
            animator = new Animator(nextSpec, nextKnife);
            painter = new Painter(nextSpec, nextKnife, nextFile, gpu);
            ready = false;
            lastShown = -100;
        }
        if (adoptSounds) {
            if (sounds != null) sounds.close();
            sounds = nextSounds;
        }
    }
}
