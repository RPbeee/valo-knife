package naifuheart;

/** What the mod needs from Minecraft, provided once per range of game versions. Render thread only. */
public interface Game {
    /** The local player, or null. A new one after joining or respawning. */
    Object player();

    /** The selected hotbar slot. */
    int slot();

    /** Whether the equip toggle key was pressed since the last call. */
    boolean toggled();

    /** Whether the knife-switch key was pressed since the last call. */
    default boolean switched() { return false; }

    /** Optional feedback hook when the active knife changes (e.g., action bar message). */
    default void notifyKnife(String name) {}

    boolean attacks();
    boolean usesAlternate();
    boolean inspects();

    /** How loud the player's own sounds shall be by the game's settings, 0..1. */
    float volume();

    Gpu createGpu();

    /** The picture the world was drawn into, as the Gpu's texture. */
    Object target();
    int width();
    int height();
}
