package naifuheart.mc;

import java.util.Arrays;
import naifuheart.Game;
import naifuheart.Gpu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/** The parts of {@link Game} that have the same names in all versions. {@link Version} has the rest. */
public final class ThisGame implements Game {
    public static final ThisGame INSTANCE = new ThisGame();
    // Shown as they are: without Fabric API a mod has no language files.
    private static final KeyMapping TOGGLE = Version.key("NaifuHeart ナイフ切替", Version.TOGGLE);
    private static final KeyMapping INSPECT = Version.key("NaifuHeart インスペクト", Version.INSPECT);
    private static final KeyMapping SWITCH = Version.key("NaifuHeart ナイフ変更", Version.SWITCH);

    private final Minecraft client = Minecraft.getInstance();

    private ThisGame() {}

    /** Adds ours to the key settings. */
    public static KeyMapping[] withKeys(KeyMapping[] keys) {
        if (Arrays.asList(keys).contains(TOGGLE)) return keys;
        KeyMapping[] all = Arrays.copyOf(keys, keys.length + 3);
        all[keys.length] = TOGGLE;
        all[keys.length + 1] = INSPECT;
        all[keys.length + 2] = SWITCH;
        return all;
    }

    @Override public Object player() { return client.player; }
    @Override public int slot() { return client.player == null ? -1 : Version.slot(client.player.getInventory()); }

    @Override public boolean toggled() {
        boolean pressed = false;
        while (TOGGLE.consumeClick()) pressed = !pressed;
        return pressed;
    }

    @Override public boolean switched() {
        boolean pressed = false;
        while (SWITCH.consumeClick()) pressed = true;
        return pressed;
    }

    @Override public boolean attacks() { return client.options.keyAttack.isDown(); }
    @Override public boolean usesAlternate() { return client.options.keyUse.isDown(); }
    @Override public boolean inspects() { return Version.isDown(client, INSPECT); }
    @Override public void notifyKnife(String name) { Version.notify(client, "NaifuHeart: " + name); }
    @Override public float volume() {
        return client.options.getSoundSourceVolume(SoundSource.MASTER) * client.options.getSoundSourceVolume(SoundSource.PLAYERS);
    }
    @Override public Gpu createGpu() { return Version.createGpu(); }
    @Override public Object target() { return Version.target(client); }
    @Override public int width() { return client.getWindow().getWidth(); }
    @Override public int height() { return client.getWindow().getHeight(); }
}
