package naifuheart.mc;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.platform.InputConstants;
import naifuheart.GlGpu;
import naifuheart.Gpu;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;

final class Version {
    static final int TOGGLE = InputConstants.KEY_0, INSPECT = InputConstants.KEY_Y, SWITCH = InputConstants.KEY_MINUS;

    static KeyMapping key(String name, int code) { return new KeyMapping(name, code, KeyMapping.Category.MISC); }
    static int slot(Inventory inventory) { return inventory.getSelectedSlot(); }
    static Gpu createGpu() { return new GlGpu(); }
    static Object target(Minecraft client) { return GlGpu.wrap(((GlTexture) client.getMainRenderTarget().getColorTexture()).glId()); }
}
