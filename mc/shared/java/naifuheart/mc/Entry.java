package naifuheart.mc;

import naifuheart.NaifuHeart;
import net.fabricmc.api.ClientModInitializer;

public final class Entry implements ClientModInitializer {
    @Override public void onInitializeClient() { NaifuHeart.load(); }
}
