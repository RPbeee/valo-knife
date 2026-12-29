package naifuheart.mc.mixin;

import naifuheart.NaifuHeart;
import naifuheart.mc.ThisGame;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class WorldMixin {
    /** The world and the hands are drawn, the HUD is not. The parameters differ within a range of versions, so name none. */
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void naifuheart$frame(CallbackInfo info) { NaifuHeart.frame(ThisGame.INSTANCE); }
}
