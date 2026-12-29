package naifuheart.mc.mixin;

import naifuheart.NaifuHeart;
import naifuheart.mc.ThisGame;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class HandMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void naifuheart$replace(CallbackInfo info) {
        if (NaifuHeart.hand(ThisGame.INSTANCE)) info.cancel();
    }
}
