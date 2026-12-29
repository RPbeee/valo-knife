package naifuheart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/** Decides when the knife is in the hand. The version specific parts call {@link #hand} and {@link #frame}. */
public final class NaifuHeart {
    private static final int FILE_SIZE = 63_427_076;
    private static final Object LOCK = new Object();

    private static Knife knife;             // both set by the loading thread
    private static ByteBuffer file;
    private static volatile Sounds sounds;

    private static Painter painter;
    private static Animator animator;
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

    /** Reads the data in the background. Call once, early. */
    public static void load() {
        Thread thread = new Thread(() -> {
            try {
                double start = seconds();
                ByteBuffer data = read();
                Knife loaded = new Knife(data);
                synchronized (LOCK) {
                    knife = loaded;
                    file = data;
                }
                Painter.LOG.info("Knife loaded in {} ms", Math.round((seconds() - start) * 1000));
            } catch (Throwable e) {
                Painter.LOG.error("Could not load the knife", e);
                return;
            }
            try {
                sounds = Sounds.load();
            } catch (Throwable e) {
                Painter.LOG.error("Could not load the sounds; the knife stays silent", e);
            }
        }, "NaifuHeart loader");
        thread.setDaemon(true);
        thread.start();
    }

    static ByteBuffer read() throws IOException {
        ByteBuffer data = MemoryUtil.memAlloc(FILE_SIZE);
        try (InputStream in = NaifuHeart.class.getResourceAsStream("/naifuheart/skymage.bin")) {
            byte[] chunk = new byte[1 << 16];
            for (int n; (n = in.read(chunk)) > 0;) data.put(chunk, 0, n);
        }
        return data.flip();
    }

    static double seconds() { return System.nanoTime() / 1e9; }

    /** Call where the game is about to draw the first-person hands. Returns whether the knife replaces them. */
    public static boolean hand(Game game) {
        wanted = true;
        boolean active = TOGGLE.update(game.toggled(), true, game.slot(), game.player());
        if (!active || !ready || broken) return false;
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
            if (!hand) TOGGLE.update(game.toggled(), false, game.slot(), game.player());
            if (!ready) prepare(game);
            else {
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

    private static void prepare(Game game) {
        if (painter == null) {
            synchronized (LOCK) {
                if (knife == null) return;
                animator = new Animator(knife);
                painter = new Painter(knife, file, game.createGpu());
            }
        }
        ready = painter.ready();
        if (ready) Painter.LOG.info("Knife ready");
    }
}
