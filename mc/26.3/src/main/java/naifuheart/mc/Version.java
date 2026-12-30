package naifuheart.mc;

import com.mojang.blaze3d.platform.InputConstants;
import naifuheart.Gpu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class Version {
    static final int TOGGLE = InputConstants.KEY_0, INSPECT = InputConstants.KEY_Y, SWITCH = InputConstants.KEY_MINUS;
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("naifuheart", "keys"));

    static KeyMapping key(String name, int code) { return new KeyMapping(name, code, CATEGORY); }
    static int slot(Inventory inventory) { return inventory.getSelectedSlot(); }
    static Gpu createGpu() { return new GameGpu(); }
    static Object target(Minecraft client) { return client.gameRenderer.mainRenderTarget().getColorTextureView(); }

    static boolean isDown(Minecraft client, KeyMapping mapping) {
        if (mapping.isDown()) return true;
        if (!client.mouseHandler.isMouseGrabbed()) return false;
        InputConstants.Key k = InputConstants.getKey(mapping.saveString());
        return k.getType() == InputConstants.Type.KEYBOARD && k.getValue() >= 0 && InputConstants.isKeyDown(k.getValue());
    }

    static void notify(Minecraft client, String text) {
        if (client.player != null) client.player.sendOverlayMessage(Component.literal(text));
    }
}
