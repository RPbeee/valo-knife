package naifuheart.mc;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.platform.InputConstants;
import naifuheart.GlGpu;
import naifuheart.Gpu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

final class Version {
    static final int TOGGLE = InputConstants.KEY_0, INSPECT = InputConstants.KEY_Y, SWITCH = InputConstants.KEY_MINUS;
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath("naifuheart", "keys"));

    static KeyMapping key(String name, int code) { return new KeyMapping(name, code, CATEGORY); }
    static int slot(Inventory inventory) { return inventory.getSelectedSlot(); }
    static Gpu createGpu() { return new GlGpu(); }
    static Object target(Minecraft client) { return GlGpu.wrap(((GlTexture) client.getMainRenderTarget().getColorTexture()).glId()); }

    static boolean isDown(Minecraft client, KeyMapping mapping) {
        if (mapping.isDown()) return true;
        if (client.screen != null) return false;
        InputConstants.Key k = InputConstants.getKey(mapping.saveString());
        long h = client.getWindow().handle();
        if (k.getType() == InputConstants.Type.KEYSYM) return k.getValue() >= 0 && GLFW.glfwGetKey(h, k.getValue()) == GLFW.GLFW_PRESS;
        if (k.getType() == InputConstants.Type.MOUSE) return k.getValue() >= 0 && GLFW.glfwGetMouseButton(h, k.getValue()) == GLFW.GLFW_PRESS;
        return false;
    }

    static void notify(Minecraft client, String text) {
        if (client.player != null) client.player.displayClientMessage(Component.literal(text), true);
    }
}
