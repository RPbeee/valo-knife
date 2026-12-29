package naifuheart;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Registry of available knives and the currently selected knife.
 * Thread-safe for registration during startup and switching from the render thread.
 */
public final class KnifeRegistry {
    private static final List<KnifeSpec> KNIVES = new ArrayList<>();
    private static int selected = 0;

    static {
        register(SkymageKnife.INSTANCE);
    }

    private KnifeRegistry() {}

    /** Registers a knife, replacing any existing entry with the same {@link KnifeSpec#id()}. */
    public static synchronized void register(KnifeSpec spec) {
        Objects.requireNonNull(spec, "spec");
        for (int i = 0; i < KNIVES.size(); ++i) {
            if (KNIVES.get(i).id().equals(spec.id())) {
                KNIVES.set(i, spec);
                return;
            }
        }
        KNIVES.add(spec);
    }

    public static synchronized List<KnifeSpec> all() {
        return Collections.unmodifiableList(new ArrayList<>(KNIVES));
    }

    public static synchronized int count() {
        return KNIVES.size();
    }

    public static synchronized KnifeSpec current() {
        if (KNIVES.isEmpty()) throw new IllegalStateException("No knives registered");
        return KNIVES.get(selected);
    }

    /** Selects the knife with the given id. Returns true if the active knife changed. */
    public static synchronized boolean select(String id) {
        for (int i = 0; i < KNIVES.size(); ++i) {
            if (KNIVES.get(i).id().equals(id)) {
                if (selected == i) return false;
                selected = i;
                return true;
            }
        }
        return false;
    }

    /** Cycles to the next registered knife. Returns true if the active knife changed. */
    public static synchronized boolean next() {
        if (KNIVES.size() <= 1) return false;
        selected = (selected + 1) % KNIVES.size();
        return true;
    }
}
